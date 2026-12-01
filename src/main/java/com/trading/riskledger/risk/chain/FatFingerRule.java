package com.trading.riskledger.risk.chain;

import com.trading.riskledger.config.RiskProperties;
import com.trading.riskledger.risk.RiskContext;
import com.trading.riskledger.risk.RiskRejectedException;
import com.trading.riskledger.risk.RiskRule;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 【職責】肥手指防護：委託價偏離基準市價超過 ±10% 直接擋掉；並檢核單筆名目上限。
 * 【技巧】偏離度 = |price - ref| / ref；無基準價亦拒（避免靜默放行）。
 * 【概念】事前風控必須低延遲、零妥協——異常單不能進撮合與帳本。
 */
@Component
@Order(2)
public class FatFingerRule implements RiskRule {

    public static final String CODE = "R_FAT_FINGER";
    public static final String CODE_NOTIONAL = "R_MAX_NOTIONAL";

    private final RiskProperties properties;

    public FatFingerRule(RiskProperties properties) {
        this.properties = properties;
    }

    @Override
    public void check(RiskContext context) {
        if (context.notional().compareTo(properties.getMaxNotional()) > 0) {
            throw new RiskRejectedException(CODE_NOTIONAL,
                    "notional exceeds max " + properties.getMaxNotional());
        }
        BigDecimal ref = properties.getRefPrices().get(context.symbol());
        if (ref == null || ref.signum() <= 0) {
            throw new RiskRejectedException(CODE, "no reference price for symbol " + context.symbol());
        }
        BigDecimal deviation = context.price().subtract(ref).abs()
                .divide(ref, 8, RoundingMode.HALF_UP);
        if (deviation.compareTo(properties.getFatFinger().getMaxDeviationPct()) > 0) {
            throw new RiskRejectedException(CODE,
                    "price deviation " + deviation + " exceeds ±"
                            + properties.getFatFinger().getMaxDeviationPct());
        }
    }
}
