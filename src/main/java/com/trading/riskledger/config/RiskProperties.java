package com.trading.riskledger.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * 【職責】風控與預扣相關可調參數（肥手指、名目上限、頻率、基準價、逾時 PENDING 回收）。
 * 【技巧】基準價以 Map 注入，單元測試可覆寫；docker／本機共用同一契約。
 * 【概念】事前風控規則應可配置，避免硬編碼進規則鏈類別。
 */
@ConfigurationProperties(prefix = "risk")
public class RiskProperties {

    private Hold hold = new Hold();
    private FatFinger fatFinger = new FatFinger();
    private BigDecimal maxNotional = new BigDecimal("1000000");
    private RateLimit rateLimit = new RateLimit();
    private Recovery recovery = new Recovery();
    private Map<String, BigDecimal> refPrices = new HashMap<>();

    public Recovery getRecovery() {
        return recovery;
    }

    public void setRecovery(Recovery recovery) {
        this.recovery = recovery;
    }

    public Hold getHold() {
        return hold;
    }

    public void setHold(Hold hold) {
        this.hold = hold;
    }

    public FatFinger getFatFinger() {
        return fatFinger;
    }

    public void setFatFinger(FatFinger fatFinger) {
        this.fatFinger = fatFinger;
    }

    public BigDecimal getMaxNotional() {
        return maxNotional;
    }

    public void setMaxNotional(BigDecimal maxNotional) {
        this.maxNotional = maxNotional;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public void setRateLimit(RateLimit rateLimit) {
        this.rateLimit = rateLimit;
    }

    public Map<String, BigDecimal> getRefPrices() {
        return refPrices;
    }

    public void setRefPrices(Map<String, BigDecimal> refPrices) {
        this.refPrices = refPrices;
    }

    public static class Hold {
        /** memory＝本機／測試；redis＝Lua 原子預扣 */
        private String mode = "memory";

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public boolean useRedis() {
            return "redis".equalsIgnoreCase(mode);
        }
    }

    /**
     * 逾時 PENDING 回收（{@code risk.recovery.*}）。
     * <p>【概念】{@code pendingTimeout} 是「多久沒處理完就視為卡死」的門檻，要大於正常下單最長耗時
     * （含同鍵輪詢約 5 秒）；回收靠列鎖與狀態條件保證不誤收處理中的單，門檻只決定多快放人。
     */
    public static class Recovery {
        /** 是否啟用啟動時＋定時清掃（關掉後仍可手動呼叫回收服務）。 */
        private boolean enabled = true;
        /** PENDING 超過此時間才回收。 */
        private Duration pendingTimeout = Duration.ofMinutes(2);
        /** 定時清掃間隔。 */
        private Duration sweepInterval = Duration.ofSeconds(30);
        /** 每輪最多處理幾筆，避免一次鎖太多列。 */
        private int batchSize = 100;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public Duration getPendingTimeout() {
            return pendingTimeout;
        }

        public void setPendingTimeout(Duration pendingTimeout) {
            this.pendingTimeout = pendingTimeout;
        }

        public Duration getSweepInterval() {
            return sweepInterval;
        }

        public void setSweepInterval(Duration sweepInterval) {
            this.sweepInterval = sweepInterval;
        }

        public int getBatchSize() {
            return batchSize;
        }

        public void setBatchSize(int batchSize) {
            this.batchSize = batchSize;
        }
    }

    public static class FatFinger {
        private BigDecimal maxDeviationPct = new BigDecimal("0.10");

        public BigDecimal getMaxDeviationPct() {
            return maxDeviationPct;
        }

        public void setMaxDeviationPct(BigDecimal maxDeviationPct) {
            this.maxDeviationPct = maxDeviationPct;
        }
    }

    public static class RateLimit {
        private int perSecond = 100;

        public int getPerSecond() {
            return perSecond;
        }

        public void setPerSecond(int perSecond) {
            this.perSecond = perSecond;
        }
    }
}
