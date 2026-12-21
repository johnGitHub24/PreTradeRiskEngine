package com.trading.riskledger.order;

import com.trading.riskledger.account.TradingAccountRepository;
import com.trading.riskledger.config.OrderMetrics;
import com.trading.riskledger.config.RiskProperties;
import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.ledger.JournalEntry;
import com.trading.riskledger.ledger.JournalEntryRepository;
import com.trading.riskledger.ledger.LedgerPostingService;
import com.trading.riskledger.matching.SimulatedMatchingEngine;
import com.trading.riskledger.order.demo.DemoTraceFactory;
import com.trading.riskledger.order.dto.DemoTrace;
import com.trading.riskledger.order.dto.OrderRequest;
import com.trading.riskledger.order.dto.OrderResponse;
import com.trading.riskledger.risk.PreTradeRiskGuard;
import com.trading.riskledger.risk.RiskContext;
import com.trading.riskledger.risk.RiskRejectLog;
import com.trading.riskledger.risk.RiskRejectLogRepository;
import com.trading.riskledger.risk.RiskRejectedException;
import com.trading.riskledger.risk.chain.IdempotencyRule;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * 【職責】下單編排：冪等短路 → 佔冪等鍵 → 風控鏈（含原子預扣）→ 模擬撮合 → 雙式記帳過帳。
 * 【技巧】
 * <ul>
 *   <li><b>先佔鍵再預扣</b>：先用一個只做 {@code saveAndFlush(PENDING)} 的短交易佔住冪等鍵並立即提交，
 *       靠 {@code idempotency_key} 唯一索引讓同鍵的其他請求在「動到錢之前」就被擋下（IDEM-002）。</li>
 *   <li><b>佔鍵交易要短</b>：曾把佔鍵與風控／過帳放同一個長交易，同鍵 8 條併發時 H2 在「等另一交易未提交的同鍵列」
 *       上空轉卡死（CPU 滿載、測試逾時）；拆成兩段後，後到者撞的是已提交列，立刻拿到唯一衝突。</li>
 *   <li><b>撞索引走新查詢回查</b>：衝突在交易外接住（交易由 {@link TransactionTemplate} 自己開，不會被標 rollback-only），
 *       再輪詢到第一筆離開 PENDING 後回傳它。</li>
 *   <li><b>拒單也要提交</b>：風控拒絕不在交易內往外丟例外（會回滾稽核紀錄），而是把佔位單改成 REJECTED、
 *       寫 risk_reject_log、提交後才丟 {@link RiskRejectedException}（HTTP 422）。</li>
 *   <li><b>預扣不在交易內，失敗要補償</b>：第二個交易一律先鎖佔位單；過帳等非業務失敗時另開交易鎖列、
 *       憑冪等鍵退回預扣、再標 {@code R_INTERNAL_ERROR}（LEDGER-002）。程序直接崩潰來不及補償的 PENDING，
 *       由 {@link PendingOrderRecoveryService} 逾時回收（HOLD-005）；三條路對同一列互斥。</li>
 * </ul>
 * 【概念】冪等＝同一個業務意圖重送 N 次，帳上只發生一次。重送拿到的是第一次的結果（成交回 201、拒單回 422），
 * 預扣額度、訂單、分錄都只有一份；回應帶 {@code replayed=true} 讓前台分辨。
 */
@Service
public class OrderService {

    /** 撞冪等鍵後等待第一筆提交的輪詢間隔與次數（合計約 5 秒）。 */
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private static final Duration REPLAY_POLL_INTERVAL = Duration.ofMillis(50);
    private static final int REPLAY_POLL_ATTEMPTS = 100;
    /** 佔位單處理中遇到非業務例外時寫入的拒絕碼。 */
    public static final String INTERNAL_ERROR_CODE = "R_INTERNAL_ERROR";

    private final TradingAccountRepository tradingAccountRepository;
    private final OrderRecordRepository orderRecordRepository;
    private final RiskRejectLogRepository riskRejectLogRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final PreTradeRiskGuard riskGuard;
    private final SimulatedMatchingEngine matchingEngine;
    private final LedgerPostingService ledgerPostingService;
    private final OrderMetrics orderMetrics;
    private final RiskProperties riskProperties;
    private final AtomicHoldService atomicHoldService;
    private final TransactionTemplate transactionTemplate;
    private final EntityManager entityManager;

    public OrderService(TradingAccountRepository tradingAccountRepository,
                        OrderRecordRepository orderRecordRepository,
                        RiskRejectLogRepository riskRejectLogRepository,
                        JournalEntryRepository journalEntryRepository,
                        PreTradeRiskGuard riskGuard,
                        SimulatedMatchingEngine matchingEngine,
                        LedgerPostingService ledgerPostingService,
                        OrderMetrics orderMetrics,
                        RiskProperties riskProperties,
                        AtomicHoldService atomicHoldService,
                        PlatformTransactionManager transactionManager,
                        EntityManager entityManager) {
        this.tradingAccountRepository = tradingAccountRepository;
        this.orderRecordRepository = orderRecordRepository;
        this.riskRejectLogRepository = riskRejectLogRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.riskGuard = riskGuard;
        this.matchingEngine = matchingEngine;
        this.ledgerPostingService = ledgerPostingService;
        this.orderMetrics = orderMetrics;
        this.riskProperties = riskProperties;
        this.atomicHoldService = atomicHoldService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.entityManager = entityManager;
    }

    /**
     * 建立訂單（含冪等）。
     * <p>本方法刻意<b>不</b>標 {@code @Transactional}：佔鍵與 {@link #settle} 各用一個 TransactionTemplate 交易，
     * 才能在交易外接住「撞冪等鍵」再開新查詢（見類別【技巧】）。
     *
     * @return 新成交的訂單；或同鍵第一筆的結果（{@code replayed=true}）
     * @throws RiskRejectedException 風控拒絕（含同鍵第一筆已被拒的重送）
     */
    public OrderResponse placeOrder(OrderRequest request, String idempotencyKey) {
        if (!StringUtils.hasText(idempotencyKey)) {
            throw new RiskRejectedException(IdempotencyRule.CODE, "X-Idempotency-Key is required");
        }
        tradingAccountRepository.findById(request.tradingAccountId())
                .orElseThrow(() -> new IllegalArgumentException("trading account not found: " + request.tradingAccountId()));

        // 步驟 1：這個鍵已經有單 → 回第一次的結果（循序重送，IDEM-001）；還在 PENDING 就等它處理完
        Optional<OrderRecord> existing = orderRecordRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get().getStatus() == OrderStatus.PENDING
                    ? awaitSettled(idempotencyKey)
                    : existing.get());
        }

        // 步驟 2：獨立短交易佔鍵（INSERT PENDING 立即提交）；同鍵併發的後到者撞唯一索引，在動到錢之前就離開（IDEM-002）
        BigDecimal notional = request.quantity().multiply(request.price()).setScale(4, RoundingMode.HALF_UP);
        Long orderId;
        try {
            orderId = transactionTemplate.execute(status -> orderRecordRepository.saveAndFlush(OrderRecord.pending(
                    request.tradingAccountId(), idempotencyKey, request.symbol(), request.side(),
                    request.quantity(), request.price(), notional)).getId());
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException duplicateKey) {
            // 唯一衝突（或等同鍵列的鎖逾時）都代表鍵已被別的請求佔走：改用新查詢等它的結果
            return replay(awaitSettled(idempotencyKey));
        }

        // 步驟 3：第二個交易「鎖佔位單 → 風控（含預扣）→ 撮合 → 過帳」，把佔位單改成終態
        PlacementOutcome outcome;
        try {
            outcome = transactionTemplate.execute(status -> settle(orderId, request, idempotencyKey, notional));
        } catch (RuntimeException unexpected) {
            // 非業務失敗（例：過帳中途失敗）：DB 已回滾但預扣不在交易內 → 退回預扣並把佔位單收成拒絕，再把原例外往外丟
            compensateFailure(orderId, unexpected);
            throw unexpected;
        }

        // 步驟 4：拒單在交易提交後才拋出，稽核紀錄不會被回滾
        if (outcome.rejection() != null) {
            throw outcome.rejection();
        }
        // 步驟 5：成交已提交 → 預扣憑證結清（錢已花掉，不可再被退回）；失敗只留下一張不會被用到的憑證
        settleHoldQuietly(request.tradingAccountId(), idempotencyKey);
        return outcome.response();
    }

    /**
     * 依帳戶列出訂單（新→舊）。
     */
    @Transactional(readOnly = true)
    public List<OrderResponse> listByAccount(Long tradingAccountId) {
        return orderRecordRepository.findByTradingAccountIdOrderByIdDesc(tradingAccountId).stream()
                .map(r -> toResponse(r, null, null, false))
                .toList();
    }

    /**
     * 第二個交易：已佔到鍵的請求才會進來。回傳結果物件而不是丟例外，讓拒單與成交都能正常提交。
     */
    private PlacementOutcome settle(Long orderId, OrderRequest request, String idempotencyKey, BigDecimal notional) {
        // (a) 鎖住佔位單（SELECT … FOR UPDATE，持有到本交易結束）；後面改狀態靠 dirty checking 寫回。
        //     逾時回收也鎖同一列：它若先收掉這張單，這裡看到的就不是 PENDING，直接回它的拒絕結果、不預扣
        OrderRecord order = orderRecordRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new IllegalStateException("claimed order vanished: " + orderId));
        if (order.getStatus() != OrderStatus.PENDING) {
            return PlacementOutcome.rejected(new RiskRejectedException(order.getRejectCode(), order.getRejectReason()));
        }

        // (b) 風控責任鏈（最後一關 AtomicHoldRule 會原子預扣可用額度）
        RiskContext ctx = new RiskContext(
                request.tradingAccountId(), idempotencyKey, request.symbol(), request.side(),
                request.quantity(), request.price(), notional);
        try {
            riskGuard.evaluate(ctx);
        } catch (RiskRejectedException ex) {
            order.markRejected(ex.getRuleCode(), ex.getMessage());
            riskRejectLogRepository.save(new RiskRejectLog(
                    idempotencyKey, request.tradingAccountId(), ex.getRuleCode(), ex.getMessage()));
            orderMetrics.incrementRejected();
            return PlacementOutcome.rejected(ex);
        }

        // (c) 撮合 → 佔位單改 FILLED → 同交易過帳（借貸不平會丟例外，整筆回滾）
        SimulatedMatchingEngine.FillEvent fill = matchingEngine.match(
                request.symbol(), request.side(), request.quantity(), request.price());
        order.markFilled(fill.notional());
        Long journalId = ledgerPostingService.postBuyFill(
                order.getId(), request.tradingAccountId(), fill.notional(), request.symbol());
        orderMetrics.incrementFilled();

        DemoTrace trace = DemoTraceFactory.forFilled(order.getId(), riskProperties.getHold().getMode());
        return PlacementOutcome.filled(toResponse(order, journalId, trace, false));
    }

    /**
     * 失敗補償：第二個交易丟出非業務例外（例：過帳寫到一半失敗）後，退回預扣並把佔位單收成 REJECTED（R_INTERNAL_ERROR）。
     * <p>【技巧】
     * <ul>
     *   <li>另開交易並先鎖列，與逾時回收互斥；只有鎖到時仍是 PENDING 才動作，已被回收（或已成交）就什麼都不做。</li>
     *   <li>退回在改狀態<b>之前</b>、且在同一交易內：退回失敗（例：Redis 斷線）→ 交易回滾、單維持 PENDING，
     *       交給逾時回收重試；改狀態提交失敗 → 錢已退、單仍 PENDING，回收時退回是空操作，只補改狀態。</li>
     *   <li>退回憑證＝冪等鍵；例外若發生在預扣之前（風控規則本身出錯），沒有憑證，退回是空操作，不會多退。</li>
     * </ul>
     * <p>【概念】預扣在 DB 交易之外（記憶體／Redis），DB 回滾撤不掉它；不補償，可用額度會永久少一筆（LEDGER-002）。
     * 補償本身再失敗只附加到原例外，呼叫端仍拿到最初的失敗原因。
     */
    private void compensateFailure(Long orderId, RuntimeException cause) {
        try {
            transactionTemplate.executeWithoutResult(status -> {
                // (a) 鎖列重讀：回收已先收掉（REJECTED）或狀態不明時不重複處理
                OrderRecord order = orderRecordRepository.findByIdForUpdate(orderId).orElse(null);
                if (order == null || order.getStatus() != OrderStatus.PENDING) {
                    return;
                }
                // (b) 憑冪等鍵退回預扣（冪等：沒扣過或已退過都回 false）
                atomicHoldService.releaseHold(order.getTradingAccountId(), order.getIdempotencyKey());
                // (c) 收成終態，同鍵重送拿到 422 而不是無限等待
                order.markRejected(INTERNAL_ERROR_CODE, "order processing failed: " + cause.getClass().getSimpleName());
            });
        } catch (RuntimeException suppressed) {
            cause.addSuppressed(suppressed);
        }
    }

    /**
     * 成交提交後結清預扣憑證。失敗不影響已成交的結果：憑證只會被 PENDING 的補償／回收拿來退錢，FILLED 單永遠用不到它。
     */
    private void settleHoldQuietly(Long tradingAccountId, String idempotencyKey) {
        try {
            atomicHoldService.settleHold(tradingAccountId, idempotencyKey);
        } catch (RuntimeException ex) {
            log.warn("settle hold ref failed (harmless, order already FILLED): key={}", idempotencyKey, ex);
        }
    }

    /**
     * 同鍵已被佔：輪詢到第一筆離開 PENDING（成交或拒絕）再讀它。
     * <p>【技巧】每次 {@code findByIdempotencyKey} 都是獨立短交易、只讀已提交資料；逾時丟 409 讓用戶端稍後重送。
     */
    private OrderRecord awaitSettled(String idempotencyKey) {
        for (int i = 0; i < REPLAY_POLL_ATTEMPTS; i++) {
            OrderRecord settled = transactionTemplate.execute(status -> orderRecordRepository
                    .findByIdempotencyKey(idempotencyKey)
                    .map(this::reloaded)
                    .filter(o -> o.getStatus() != OrderStatus.PENDING)
                    .orElse(null));
            if (settled != null) {
                return settled;
            }
            try {
                Thread.sleep(REPLAY_POLL_INTERVAL);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        throw new IdempotencyInProgressException(idempotencyKey);
    }

    /**
     * 強制從 DB 重讀實體。
     * <p>【技巧】若執行緒綁著 Open-EntityManager-in-View（測試設定預設開），同一請求的 EntityManager 會快取
     * 第一次讀到的 PENDING 實體，之後同一查詢都回這個舊物件；不 refresh 就會一直等到逾時（IDEM-002 曾因此回 409）。
     */
    private OrderRecord reloaded(OrderRecord record) {
        entityManager.refresh(record);
        return record;
    }

    /**
     * 重送回第一次的結果：成交 → 原單（附原憑證 ID、{@code replayed=true}）；拒單 → 同樣的 422。
     * 不再跑風控、不再預扣、不再寫 risk_reject_log。
     */
    private OrderResponse replay(OrderRecord record) {
        if (record.getStatus() == OrderStatus.REJECTED) {
            throw new RiskRejectedException(record.getRejectCode(), record.getRejectReason());
        }
        Long journalId = journalEntryRepository.findFirstByOrderId(record.getId())
                .map(JournalEntry::getId)
                .orElse(null);
        return toResponse(record, journalId, null, true);
    }

    private OrderResponse toResponse(OrderRecord record, Long journalEntryId, DemoTrace demoTrace, boolean replayed) {
        return new OrderResponse(
                record.getId(),
                record.getTradingAccountId(),
                record.getIdempotencyKey(),
                record.getSymbol(),
                record.getSide(),
                record.getQuantity(),
                record.getPrice(),
                record.getNotional(),
                record.getStatus(),
                record.getRejectCode(),
                record.getRejectReason(),
                journalEntryId,
                demoTrace,
                replayed);
    }

    /** 交易內結果：成交回應或待交易提交後才拋出的拒單例外（二擇一）。 */
    private record PlacementOutcome(OrderResponse response, RiskRejectedException rejection) {
        static PlacementOutcome filled(OrderResponse response) {
            return new PlacementOutcome(response, null);
        }

        static PlacementOutcome rejected(RiskRejectedException rejection) {
            return new PlacementOutcome(null, rejection);
        }
    }
}
