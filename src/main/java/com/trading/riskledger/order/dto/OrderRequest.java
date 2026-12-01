package com.trading.riskledger.order.dto;

import com.trading.riskledger.order.OrderSide;
import com.trading.riskledger.order.validation.ValidSymbol;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * 【職責】下單請求 DTO（對齊 FinTechDemo：格式驗證＋業務風控分層）。
 */
public record OrderRequest(
        @NotNull Long tradingAccountId,
        @NotBlank @ValidSymbol String symbol,
        @NotNull OrderSide side,
        @NotNull @DecimalMin("0.0001") BigDecimal quantity,
        @NotNull @DecimalMin("0.0001") BigDecimal price
) {
}
