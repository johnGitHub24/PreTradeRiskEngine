package com.trading.riskledger.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * 【職責】風控與預扣相關可調參數（肥手指、名目上限、頻率、基準價）。
 * 【技巧】基準價以 Map 注入，單元測試可覆寫；docker／本機共用同一契約。
 * 【概念】事前風控規則應可配置，避免硬編碼進規則鏈類別。
 */
@ConfigurationProperties(prefix = "risk")
public class RiskProperties {

    private Hold hold = new Hold();
    private FatFinger fatFinger = new FatFinger();
    private BigDecimal maxNotional = new BigDecimal("1000000");
    private RateLimit rateLimit = new RateLimit();
    private Map<String, BigDecimal> refPrices = new HashMap<>();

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
