package com.trading.riskledger.order.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.regex.Pattern;

/**
 * 【職責】{@link ValidSymbol} 實作（對齊 FinTechDemo SymbolValidator 寫法）。
 * 【技巧】Pattern 預先編譯；null／blank 交由 {@code @NotBlank} 處理故回 true。
 * 【概念】驗證層擋格式；風控層擋偏離與白名單。
 */
public class SymbolValidator implements ConstraintValidator<ValidSymbol, String> {

    private static final Pattern SYMBOL = Pattern.compile("^[A-Za-z0-9]{1,8}$");

    @Override
    public boolean isValid(String value, ConstraintValidatorContext ctx) {
        if (value == null || value.isBlank()) {
            return true;
        }
        return SYMBOL.matcher(value).matches();
    }
}
