package com.trading.riskledger.market;

import com.trading.riskledger.config.RiskProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 【職責】市場標的／基準價查詢（對齊 FinTechDemo 前台下拉選單資料源）。
 */
@RestController
@RequestMapping("/api/v1/market")
public class MarketController {

    private final RiskProperties riskProperties;

    public MarketController(RiskProperties riskProperties) {
        this.riskProperties = riskProperties;
    }

    /**
     * 回傳可下單標的與基準價。
     */
    @GetMapping("/symbols")
    public List<Map<String, Object>> symbols() {
        return riskProperties.getRefPrices().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> Map.<String, Object>of("symbol", e.getKey(), "refPrice", e.getValue()))
                .toList();
    }
}
