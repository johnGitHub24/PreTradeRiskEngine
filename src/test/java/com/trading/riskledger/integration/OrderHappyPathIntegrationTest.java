package com.trading.riskledger.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.trading.riskledger.account.TradingAccount;
import com.trading.riskledger.account.TradingAccountRepository;
import com.trading.riskledger.config.DemoDataSeeder;
import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.ledger.LedgerLineRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Case ORDER-001：Happy Path 下單成交並保持借貸平衡。
 * Case ORDER-002：肥手指拒絕回 422。
 * Case ORDER-003：冪等鍵重送回傳同一筆。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Tag("integration")
class OrderHappyPathIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TradingAccountRepository tradingAccountRepository;
    @Autowired
    private AtomicHoldService atomicHoldService;
    @Autowired
    private LedgerLineRepository ledgerLineRepository;

    @Test
    void order001_happyPathFillsAndKeepsLedgerBalanced() throws Exception {
        TradingAccount demo = tradingAccountRepository.findByAccountCode(DemoDataSeeder.DEMO_ACCOUNT_CODE).orElseThrow();
        BigDecimal before = atomicHoldService.getAvailable(demo.getId());

        mockMvc.perform(post("/api/v1/orders")
                        .header("X-Idempotency-Key", "happy-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tradingAccountId":%d,"symbol":"AAPL","side":"BUY","quantity":1,"price":180}
                                """.formatted(demo.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FILLED"))
                .andExpect(jsonPath("$.demoTrace.hops").isArray())
                .andExpect(jsonPath("$.demoTrace.action").value("PLACE_ORDER"));

        assertEquals(0, before.subtract(new BigDecimal("180")).compareTo(atomicHoldService.getAvailable(demo.getId())));
        assertEquals(0, ledgerLineRepository.sumAllDebits().compareTo(ledgerLineRepository.sumAllCredits()));

        mockMvc.perform(get("/api/v1/accounts/" + demo.getId() + "/snapshot"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ledgerBalanced").value(true));
    }

    @Test
    void order002_fatFingerRejectedWith422() throws Exception {
        TradingAccount demo = tradingAccountRepository.findByAccountCode(DemoDataSeeder.DEMO_ACCOUNT_CODE).orElseThrow();

        mockMvc.perform(post("/api/v1/orders")
                        .header("X-Idempotency-Key", "fat-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tradingAccountId":%d,"symbol":"AAPL","side":"BUY","quantity":1,"price":250}
                                """.formatted(demo.getId())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.ruleCode").value("R_FAT_FINGER"));
    }

    @Test
    void order003_idempotentReplayReturnsSameOrder() throws Exception {
        TradingAccount demo = tradingAccountRepository.findByAccountCode(DemoDataSeeder.DEMO_ACCOUNT_CODE).orElseThrow();
        String body = """
                {"tradingAccountId":%d,"symbol":"AAPL","side":"BUY","quantity":1,"price":180}
                """.formatted(demo.getId());

        MvcResult first = mockMvc.perform(post("/api/v1/orders")
                        .header("X-Idempotency-Key", "idem-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        MvcResult second = mockMvc.perform(post("/api/v1/orders")
                        .header("X-Idempotency-Key", "idem-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode a = objectMapper.readTree(first.getResponse().getContentAsString());
        JsonNode b = objectMapper.readTree(second.getResponse().getContentAsString());
        assertEquals(a.get("orderId").asLong(), b.get("orderId").asLong());
        assertTrue(a.get("status").asText().equals("FILLED"));
    }
}
