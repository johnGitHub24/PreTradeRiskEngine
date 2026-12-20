package com.trading.riskledger.support;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 【職責】從 {@code docs/test-data/{domain}/{caseId}.json} 載入風險情境測試素材。
 * <p>【技巧】路徑相對專案根（Gradle 測試工作目錄）；單元與整合層共用同一份 JSON（EOS {@code testing.md} §Fixture）。
 * <p>【概念】Case ID 與檔名對齊：金額、執行緒數、預期筆數改 JSON 即可，不動測試程式。
 */
public final class RiskTestFixtures {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private RiskTestFixtures() {
    }

    /**
     * 載入指定 domain 與 Case ID 的 JSON 樹。
     *
     * @param domain 子目錄（hold／order）
     * @param caseId 不含副檔名的案例檔名（如 CONC-002）
     */
    public static JsonNode load(String domain, String caseId) {
        Path path = Paths.get("docs", "test-data", domain, caseId + ".json");
        try {
            return MAPPER.readTree(Files.readString(path));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load fixture: " + domain + "/" + caseId, e);
        }
    }

    /**
     * 讀取金額欄位。
     * <p>【技巧】JSON 裡金額一律寫成字串（{@code "10000.0000"}）保留尾數 0 與精度；
     * Jackson 3 對字串節點呼叫 {@code decimalValue()} 會丟例外，所以統一從文字轉 {@link BigDecimal}。
     */
    public static BigDecimal decimal(JsonNode fx, String field) {
        JsonNode node = fx.get(field);
        if (node == null) {
            throw new IllegalArgumentException("fixture field missing: " + field);
        }
        return new BigDecimal(node.asText());
    }
}
