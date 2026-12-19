package com.trading.riskledger.trace;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 【職責】TRACE-001：code-trace.json 精確 tip 結構＋反射防漂移（對齊 TradingProtection／EOS 機制 4）。
 */
@DisplayName("code-trace.json 反射對照")
class CodeTraceMapTest {

    @Test
    @DisplayName("TRACE-001: traces 物件＋FQCN 可反射＋entries／methods 無孤兒")
    void trace001_wellFormedAndMethodsResolve() throws Exception {
        JsonNode root = new ObjectMapper().readTree(new ClassPathResource("static/code-trace.json").getInputStream());
        JsonNode entries = root.path("entries");
        JsonNode methods = root.path("methods");
        JsonNode traces = root.path("traces");
        assertThat(entries.isObject()).isTrue();
        assertThat(methods.isObject()).isTrue();
        assertThat(traces.isObject()).isTrue();

        Set<String> usedEntries = new LinkedHashSet<>();
        Set<String> usedMethods = new LinkedHashSet<>();

        Iterator<String> keys = traces.propertyNames().iterator();
        while (keys.hasNext()) {
            String key = keys.next();
            JsonNode t = traces.get(key);
            assertThat(t.isObject()).as(key + " 不可為純陣列").isTrue();
            assertThat(t.path("zh").asText()).as(key).isNotBlank();
            JsonNode entry = t.path("entry");
            String kind = entry.path("kind").asText();
            assertThat(kind).as(key + " entry.kind").isNotBlank();
            if ("NONE".equals(kind)) {
                assertThat(t.path("chain")).as(key + " NONE chain 空").isEmpty();
            } else {
                String ek = entryKey(entry);
                assertThat(ek).as(key + " entryKey").isNotBlank();
                usedEntries.add(ek);
                assertThat(t.path("chain")).as(key + " chain").isNotEmpty();
            }
            for (JsonNode n : t.path("chain")) {
                usedMethods.add(n.asText());
            }
        }

        for (String ref : usedMethods) {
            String[] parts = ref.split("#");
            assertThat(parts).as(ref).hasSize(2);
            Class<?> clazz = Class.forName(parts[0]);
            boolean found = false;
            for (Method m : clazz.getDeclaredMethods()) {
                if (m.getName().equals(parts[1]) && !m.isSynthetic()) {
                    found = true;
                    break;
                }
            }
            assertThat(found).as("unresolved " + ref).isTrue();
            assertThat(methods.path(ref).asText()).as("methods 缺 " + ref).isNotBlank();
        }

        for (String ek : usedEntries) {
            assertThat(entries.path(ek).asText()).as("entries 缺 " + ek).isNotBlank();
        }

        Set<String> entryKeys = new HashSet<>();
        entries.propertyNames().iterator().forEachRemaining(entryKeys::add);
        assertThat(entryKeys).as("entries 孤兒").isSubsetOf(usedEntries);

        Set<String> methodKeys = new HashSet<>();
        methods.propertyNames().iterator().forEachRemaining(methodKeys::add);
        assertThat(methodKeys).as("methods 孤兒").isSubsetOf(usedMethods);
    }

    private static String entryKey(JsonNode entry) {
        String kind = entry.path("kind").asText(null);
        if (kind == null || "NONE".equals(kind)) {
            return null;
        }
        if ("KAFKA".equals(kind)) {
            return kind + " " + entry.path("topic").asText();
        }
        if ("SCHEDULED".equals(kind)) {
            String p = entry.hasNonNull("property") ? entry.get("property").asText() : entry.path("every").asText(null);
            return kind + " " + p;
        }
        String method = entry.path("method").asText(null);
        String path = entry.path("path").asText(null);
        String detail = ((method == null ? "" : method + " ") + (path == null ? "" : path)).trim();
        return detail.isBlank() ? null : kind + " " + detail;
    }
}
