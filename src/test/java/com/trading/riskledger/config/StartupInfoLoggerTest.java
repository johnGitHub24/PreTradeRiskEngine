package com.trading.riskledger.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/**
 * Case BOOT-001：StartupInfoLogger 在 disabled 時不拋錯。
 */
class StartupInfoLoggerTest {

    @Test
    void onReadyWhenDisabledIsNoOp() {
        StartupInfoLogger logger = new StartupInfoLogger();
        ReflectionTestUtils.setField(logger, "enabled", false);
        assertDoesNotThrow(logger::onReady);
    }
}
