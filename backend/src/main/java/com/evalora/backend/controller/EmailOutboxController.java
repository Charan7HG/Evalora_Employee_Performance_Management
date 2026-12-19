package com.evalora.backend.controller;

import com.evalora.backend.dto.EmailOutboxSummaryResponse;
import com.evalora.backend.entity.enums.EmailOutboxStatus;
import com.evalora.backend.exception.HrApiException;
import com.evalora.backend.security.SecurityErrorResponse;
import com.evalora.backend.service.EmailOutboxService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * ADMIN-only operational endpoints for inspecting and retrying outbound HR
 * registration emails.
 */
@RestController
@RequestMapping("/api/admin/email-outbox")
public class EmailOutboxController {

    private final EmailOutboxService outboxService;

    public EmailOutboxController(EmailOutboxService outboxService) {
        this.outboxService = outboxService;
    }

    @GetMapping
    public List<EmailOutboxSummaryResponse> list(
            @RequestParam(required = false) EmailOutboxStatus status) {
        return outboxService.list(status);
    }

    @PostMapping("/{messageId}/retry")
    public EmailOutboxSummaryResponse retry(@PathVariable Long messageId) {
        return outboxService.retry(messageId);
    }

    @ExceptionHandler(HrApiException.class)
    public ResponseEntity<SecurityErrorResponse> handleHrFailure(HrApiException ex,
                                                                 HttpServletRequest request) {
        HttpStatus status = switch (ex.getType()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
        };
        return error(status, status.name(), ex.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<SecurityErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
                "Invalid value for parameter '" + ex.getName() + "'.", request.getRequestURI());
    }

    private static ResponseEntity<SecurityErrorResponse> error(HttpStatus status,
                                                               String error,
                                                               String message,
                                                               String path) {
        SecurityErrorResponse body = new SecurityErrorResponse(
                OffsetDateTime.now(ZoneOffset.UTC).toString(),
                status.value(), error, message, path);
        return ResponseEntity.status(status).body(body);
    }
}
