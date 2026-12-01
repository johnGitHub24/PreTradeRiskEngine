package com.trading.riskledger.risk.chain;

import com.trading.riskledger.risk.RiskContext;
import com.trading.riskledger.risk.RiskRejectedException;
import com.trading.riskledger.risk.RiskRule;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 【職責】冪等鍵必填檢查。
 * 【技巧】已存在的鍵由 OrderService 在進鏈前短路回傳原結果；此規則擋空白鍵。
 * 【概念】X-Idempotency-Key 是金融寫入 API 的基本防重放。
 */
@Component
@Order(1)
public class IdempotencyRule implements RiskRule {

    public static final String CODE = "R_IDEMPOTENCY";

    @Override
    public void check(RiskContext context) {
        if (!StringUtils.hasText(context.idempotencyKey())) {
            throw new RiskRejectedException(CODE, "X-Idempotency-Key is required");
        }
    }
}
