package com.trading.riskledger.order.validation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Case VAL-001：標的格式（對齊 FinTechDemo SymbolValidator）。
 */
class SymbolValidatorTest {

    private final SymbolValidator validator = new SymbolValidator();

    @Test
    void acceptsAlphanumericSymbols() {
        assertTrue(validator.isValid("AAPL", null));
        assertTrue(validator.isValid("2330", null));
        assertTrue(validator.isValid("FUND", null));
    }

    @Test
    void rejectsInvalid() {
        assertFalse(validator.isValid("TOO_LONG_SYMBOL", null));
        assertFalse(validator.isValid("AA-PL", null));
    }
}
