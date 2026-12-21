package com.trading.riskledger.order;

import com.trading.riskledger.config.RiskProperties;
import com.trading.riskledger.hold.AtomicHoldService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

/**
 * 【職責】逾時 PENDING 回收：程序在「佔鍵提交後、終態提交前」崩潰留下的訂單，退回其預扣並標成
 * REJECTED（{@value #TIMEOUT_CODE}），讓可用額度歸位、同鍵重送拿到 422 而不是永遠 409。
 * <p>【技巧】
 * <ul>
 *   <li><b>先掃候選、再逐筆鎖列重驗</b>：掃描只是名單；每筆另開短交易 {@code SELECT … FOR UPDATE}，
 *       鎖到後重讀「仍是 PENDING 且建立時間早於門檻」才動手。下單第二段與失敗補償也鎖同一列，
 *       正常流程若正在處理，回收會等它提交後看到 FILLED／REJECTED 而跳過。</li>
 *   <li><b>退回憑證＝冪等鍵</b>：{@link AtomicHoldService#releaseHold} 每張憑證只兌現一次；
 *       崩潰發生在預扣前（沒有憑證）只改狀態、不多退；多個回收者同時跑也只會有一個退到錢。</li>
 *   <li><b>逐筆獨立交易</b>：單筆失敗（鎖逾時、Redis 暫斷）只記 log、下輪再試，不拖垮整批。</li>
 * </ul>
 * <p>【概念】{@code risk.recovery.pending-timeout} 只決定「多久之後才放人」，正確性靠列鎖＋狀態條件；
 * 門檻要大於正常下單最長耗時（含同鍵輪詢約 5 秒），否則會把還在等鎖的慢單提早收掉（錢仍不會錯，但使用者會看到逾時拒單）。
 * 觸發點見 {@code PendingOrderRecoveryScheduler}（啟動時一次＋固定間隔）。
 */
@Service
public class PendingOrderRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(PendingOrderRecoveryService.class);

    /** 逾時回收寫入的拒絕碼。 */
    public static final String TIMEOUT_CODE = "R_PENDING_TIMEOUT";

    private final OrderRecordRepository orderRecordRepository;
    private final AtomicHoldService atomicHoldService;
    private final RiskProperties riskProperties;
    private final TransactionTemplate transactionTemplate;

    public PendingOrderRecoveryService(OrderRecordRepository orderRecordRepository,
                                       AtomicHoldService atomicHoldService,
                                       RiskProperties riskProperties,
                                       PlatformTransactionManager transactionManager) {
        this.orderRecordRepository = orderRecordRepository;
        this.atomicHoldService = atomicHoldService;
        this.riskProperties = riskProperties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 跑一輪回收（可重複、可併發呼叫）。
     *
     * @return 本輪真的被收成 REJECTED 的筆數
     */
    public int recoverStalePending() {
        RiskProperties.Recovery cfg = riskProperties.getRecovery();
        // 步驟 1：算門檻、撈一批候選（舊→新，筆數上限 batch-size）
        Instant cutoff = Instant.now().minus(cfg.getPendingTimeout());
        List<Long> candidates = orderRecordRepository
                .findByStatusAndCreatedAtBeforeOrderByIdAsc(OrderStatus.PENDING, cutoff, PageRequest.of(0, cfg.getBatchSize()))
                .stream()
                .map(OrderRecord::getId)
                .toList();

        // 步驟 2：逐筆獨立交易鎖列重驗＋退回＋改狀態
        int recovered = 0;
        for (Long id : candidates) {
            try {
                if (Boolean.TRUE.equals(transactionTemplate.execute(status -> recoverOne(id, cutoff)))) {
                    recovered++;
                }
            } catch (RuntimeException ex) {
                log.warn("stale PENDING recovery skipped this round: orderId={}", id, ex);
            }
        }
        if (recovered > 0) {
            log.info("recovered {} stale PENDING order(s) older than {}", recovered, cfg.getPendingTimeout());
        }
        return recovered;
    }

    /**
     * 單筆回收（在呼叫端開的交易內執行）。
     *
     * @return 這次真的收掉 → true；鎖到時已非 PENDING 或尚未逾時 → false
     */
    private boolean recoverOne(Long orderId, Instant cutoff) {
        // (a) 鎖列重讀：正常流程或其他回收者若持有鎖，這裡等到對方提交後讀到最新狀態
        OrderRecord order = orderRecordRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.PENDING || !order.getCreatedAt().isBefore(cutoff)) {
            return false;
        }
        // (b) 憑冪等鍵退回預扣（沒扣過／已退過 → 空操作）；退回失敗丟例外 → 本交易回滾、單仍 PENDING、下輪重試
        boolean released = atomicHoldService.releaseHold(order.getTradingAccountId(), order.getIdempotencyKey());
        // (c) 收成終態（dirty checking 於交易提交時寫回）
        order.markRejected(TIMEOUT_CODE, "order stuck in PENDING beyond " + riskProperties.getRecovery().getPendingTimeout()
                + (released ? "; hold released" : "; no hold to release"));
        return true;
    }
}
