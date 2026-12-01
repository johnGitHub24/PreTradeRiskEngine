package com.trading.riskledger.order;

import com.trading.riskledger.account.TradingAccountRepository;
import com.trading.riskledger.config.OrderMetrics;
import com.trading.riskledger.config.RiskProperties;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 【職責】下單編排：冪等短路 → 風控鏈 → 模擬撮合 → 雙式記帳過帳。
 * 【技巧】風控拒絕仍落庫；成功回傳 demoTrace（對齊 FinTechDemo）；Micrometer 計數。
 * 【概念】Modular Monolith 內同步完成「事前守門 + 帳本不變量」。
 */
@Service
public class OrderService {

    private final TradingAccountRepository tradingAccountRepository;
    private final OrderRecordRepository orderRecordRepository;
    private final RiskRejectLogRepository riskRejectLogRepository;
    private final PreTradeRiskGuard riskGuard;
    private final SimulatedMatchingEngine matchingEngine;
    private final LedgerPostingService ledgerPostingService;
    private final OrderMetrics orderMetrics;
    private final RiskProperties riskProperties;

    public OrderService(TradingAccountRepository tradingAccountRepository,
                        OrderRecordRepository orderRecordRepository,
                        RiskRejectLogRepository riskRejectLogRepository,
                        PreTradeRiskGuard riskGuard,
                        SimulatedMatchingEngine matchingEngine,
                        LedgerPostingService ledgerPostingService,
                        OrderMetrics orderMetrics,
                        RiskProperties riskProperties) {
        this.tradingAccountRepository = tradingAccountRepository;
        this.orderRecordRepository = orderRecordRepository;
        this.riskRejectLogRepository = riskRejectLogRepository;
        this.riskGuard = riskGuard;
        this.matchingEngine = matchingEngine;
        this.ledgerPostingService = ledgerPostingService;
        this.orderMetrics = orderMetrics;
        this.riskProperties = riskProperties;
    }

    /**
     * 建立訂單（含冪等）。風控拒絕仍需落庫稽核，故 noRollbackFor。
     */
    @Transactional(noRollbackFor = RiskRejectedException.class)
    public OrderResponse placeOrder(OrderRequest request, String idempotencyKey) {
        tradingAccountRepository.findById(request.tradingAccountId())
                .orElseThrow(() -> new IllegalArgumentException("trading account not found: " + request.tradingAccountId()));

        return orderRecordRepository.findByIdempotencyKey(idempotencyKey)
                .map(this::toResponse)
                .orElseGet(() -> createNew(request, idempotencyKey));
    }

    /**
     * 依帳戶列出訂單（新→舊）。
     */
    @Transactional(readOnly = true)
    public List<OrderResponse> listByAccount(Long tradingAccountId) {
        return orderRecordRepository.findByTradingAccountIdOrderByIdDesc(tradingAccountId).stream()
                .map(this::toResponse)
                .toList();
    }

    private OrderResponse createNew(OrderRequest request, String idempotencyKey) {
        BigDecimal notional = request.quantity().multiply(request.price()).setScale(4, RoundingMode.HALF_UP);
        RiskContext ctx = new RiskContext(
                request.tradingAccountId(),
                idempotencyKey,
                request.symbol(),
                request.side(),
                request.quantity(),
                request.price(),
                notional);

        try {
            riskGuard.evaluate(ctx);
        } catch (RiskRejectedException ex) {
            orderRecordRepository.save(OrderRecord.rejected(
                    request.tradingAccountId(), idempotencyKey, request.symbol(), request.side(),
                    request.quantity(), request.price(), notional, ex.getRuleCode(), ex.getMessage()));
            riskRejectLogRepository.save(new RiskRejectLog(
                    idempotencyKey, request.tradingAccountId(), ex.getRuleCode(), ex.getMessage()));
            orderMetrics.incrementRejected();
            throw ex;
        }

        SimulatedMatchingEngine.FillEvent fill = matchingEngine.match(
                request.symbol(), request.side(), request.quantity(), request.price());

        OrderRecord filled = orderRecordRepository.save(OrderRecord.filled(
                request.tradingAccountId(), idempotencyKey, request.symbol(), request.side(),
                request.quantity(), request.price(), fill.notional()));

        Long journalId = ledgerPostingService.postBuyFill(
                filled.getId(), request.tradingAccountId(), fill.notional(), request.symbol());
        orderMetrics.incrementFilled();

        DemoTrace trace = DemoTraceFactory.forFilled(filled.getId(), riskProperties.getHold().getMode());
        return toResponse(filled, journalId, trace);
    }

    private OrderResponse toResponse(OrderRecord record) {
        return toResponse(record, null, null);
    }

    private OrderResponse toResponse(OrderRecord record, Long journalEntryId, DemoTrace demoTrace) {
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
                demoTrace);
    }
}
