package com.trading.riskledger.order.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 【職責】標的代號格式約束（對齊 FinTechDemo {@code @ValidSymbol}）。
 * 【技巧】允許英數 1～8（含 2330／FUND）；白名單基準價另由 FatFingerRule 把關。
 */
@Documented
@Constraint(validatedBy = SymbolValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidSymbol {

    String message() default "symbol must be 1-8 alphanumeric characters";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
