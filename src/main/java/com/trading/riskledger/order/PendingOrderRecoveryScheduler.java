package com.trading.riskledger.order;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 【職責】觸發逾時 PENDING 回收：應用就緒時跑一次（收拾上次崩潰的殘局），之後每 {@code risk.recovery.sweep-interval} 跑一次。
 * <p>【技巧】{@code risk.recovery.enabled=false} 時整個類別不載入（連 {@code @EnableScheduling} 一起關），
 * 測試改為手動呼叫 {@link PendingOrderRecoveryService}，不會被背景排程搶先。
 * <p>【概念】回收本身可重複、可併發，多個實例同時清掃也安全（列鎖＋憑證只兌現一次）；
 * 啟動時那一輪只會收掉已逾時的單，剛重啟時仍在門檻內的 PENDING 由之後的定時輪處理。
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "risk.recovery", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PendingOrderRecoveryScheduler {

    private final PendingOrderRecoveryService recoveryService;

    public PendingOrderRecoveryScheduler(PendingOrderRecoveryService recoveryService) {
        this.recoveryService = recoveryService;
    }

    /** 應用就緒後立即清掃一次。 */
    @EventListener(ApplicationReadyEvent.class)
    public void sweepOnStartup() {
        recoveryService.recoverStalePending();
    }

    /** 固定間隔清掃（上一輪結束後再等一個間隔）。 */
    @Scheduled(initialDelayString = "${risk.recovery.sweep-interval:PT30S}",
            fixedDelayString = "${risk.recovery.sweep-interval:PT30S}")
    public void sweepPeriodically() {
        recoveryService.recoverStalePending();
    }
}
