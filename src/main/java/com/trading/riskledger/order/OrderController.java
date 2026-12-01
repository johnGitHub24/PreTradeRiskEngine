package com.trading.riskledger.order;

import com.trading.riskledger.order.dto.OrderRequest;
import com.trading.riskledger.order.dto.OrderResponse;
import com.trading.riskledger.risk.RiskRejectedException;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 【職責】下單／查單 REST（對齊 FinTechDemo：Controller 只做 HTTP 轉換）。
 * 【技巧】冪等鍵走 Header；列表以 tradingAccountId 過濾。
 */
@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /**
     * 下單；通過則 201 + FILLED，風控拒絕 422。
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse place(
            @Valid @RequestBody OrderRequest request,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new RiskRejectedException("R_IDEMPOTENCY", "X-Idempotency-Key is required");
        }
        return orderService.placeOrder(request, idempotencyKey);
    }

    /**
     * 依帳戶查訂單列表。
     */
    @GetMapping
    public List<OrderResponse> list(@RequestParam Long tradingAccountId) {
        return orderService.listByAccount(tradingAccountId);
    }
}
