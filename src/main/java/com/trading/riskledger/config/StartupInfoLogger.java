package com.trading.riskledger.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 【職責】bootRun 就緒後列印 Console 入口框線（對齊 FinTechDemo／EOS StartupInfoLogger）。
 * 【技巧】同埠靜態首頁 + Swagger + Prometheus + UI Smoke Runner。
 */
@Component
public class StartupInfoLogger {

    private static final Logger log = LoggerFactory.getLogger(StartupInfoLogger.class);

    @Value("${server.port:8096}")
    private int port;

    @Value("${startup.info.enabled:true}")
    private boolean enabled;

    @Value("${startup.info.project-name:PreTradeRiskEngine}")
    private String projectName;

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        if (!enabled) {
            return;
        }
        String base = "http://localhost:" + port;
        log.info("""
                
                ============================================================
                  {} READY
                  Home     : {}/
                  Swagger  : {}/swagger-ui.html
                  Health   : {}/actuator/health
                  Metrics  : {}/actuator/prometheus
                  UI Smoke : {}/test/runner.html
                  Orders   : POST {}/api/v1/orders  (X-Idempotency-Key)
                ============================================================
                """, projectName, base, base, base, base, base, base);
    }
}
