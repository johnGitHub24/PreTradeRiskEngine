package com.trading.riskledger.risk.chain;

import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.risk.RiskContext;
import com.trading.riskledger.risk.RiskRejectedException;
import com.trading.riskledger.risk.RiskRule;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 【職責】餘額原子預扣（Hold）——規則鏈最後一關。
 * 【技巧】委派 AtomicHoldService（memory 或 Redis Lua），失敗即拒單；以冪等鍵為預扣憑證，
 * 之後過帳失敗的補償或逾時回收都能憑同一把鍵退回、且只退一次。
 * 【概念】通過後名目金額已從可用額度扣除，後續過帳不得再「先查後扣」。
 */
@Component
@Order(4)
public class AtomicHoldRule implements RiskRule {

    public static final String CODE = "R_INSUFFICIENT_FUNDS";

    private final AtomicHoldService atomicHoldService;

    public AtomicHoldRule(AtomicHoldService atomicHoldService) {
        this.atomicHoldService = atomicHoldService;
    }

    @Override
    public void check(RiskContext context) {
        boolean held = atomicHoldService.tryHold(
                context.tradingAccountId(), context.idempotencyKey(), context.notional());
        if (!held) {
            throw new RiskRejectedException(CODE,
                    "insufficient available funds for notional " + context.notional());
        }
    }
}
