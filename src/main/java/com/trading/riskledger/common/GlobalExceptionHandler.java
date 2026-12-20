package com.trading.riskledger.common;

import com.trading.riskledger.order.IdempotencyInProgressException;
import com.trading.riskledger.order.demo.DemoTraceFactory;
import com.trading.riskledger.risk.RiskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

/**
 * 【職責】統一 REST 錯誤回應（風控拒絕 422、驗證 400、冪等鍵處理中 409）。
 * 【技巧】422 附 ruleCode + demoTrace，前台可畫 PROCESS FLOW（對齊 FinTechDemo）。
 * 【概念】事前風控失敗不是 5xx；用 422 表達業務不可接受。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(RiskRejectedException.class)
    public ProblemDetail handleRisk(RiskRejectedException ex) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        detail.setTitle("Risk Rejected");
        detail.setProperty("ruleCode", ex.getRuleCode());
        detail.setProperty("demoTrace", DemoTraceFactory.forRejected(ex.getRuleCode(), ex.getMessage()));
        return detail;
    }

    /**
     * 同冪等鍵的第一筆仍在處理（等待逾時）→ 409，用戶端以同一鍵重送即可。
     */
    @ExceptionHandler(IdempotencyInProgressException.class)
    public ProblemDetail handleIdempotencyInProgress(IdempotencyInProgressException ex) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        detail.setTitle("Idempotency Key In Progress");
        return detail;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining("; "));
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, msg);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegal(IllegalArgumentException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }
}
