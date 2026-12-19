package com.evalora.backend.controller;

import com.evalora.backend.dto.ApproveHrRegistrationRequest;
import com.evalora.backend.dto.HrRegistrationStatusResponse;
import com.evalora.backend.dto.HrRegistrationSummaryResponse;
import com.evalora.backend.dto.RejectHrRegistrationRequest;
import com.evalora.backend.dto.RegisterHrRequest;
import com.evalora.backend.dto.ResendHrVerificationRequest;
import com.evalora.backend.dto.VerifyHrEmailRequest;
import com.evalora.backend.entity.enums.HrRegistrationStatus;
import com.evalora.backend.exception.HrApiException;
import com.evalora.backend.exception.RateLimitExceededException;
import com.evalora.backend.security.EvaloraPrincipal;
import com.evalora.backend.security.SecurityErrorResponse;
import com.evalora.backend.service.EmailDeliveryException;
import com.evalora.backend.service.HrRegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Public HR registration endpoints and ADMIN-only review endpoints.
 *
 * <p>The public endpoints live under {@code /api/auth/hr-registration/**} and
 * are explicitly permitted in {@code SecurityConfig} for POST only. The review
 * endpoints live under {@code /api/admin/hr-registrations/**}, which is already
 * restricted to {@code ROLE_ADMIN}.</p>
 */
@RestController
@RequestMapping("/api")
public class HrRegistrationController {

    private final HrRegistrationService registrationService;
    private final boolean trustForwardedFor;

    public HrRegistrationController(
            HrRegistrationService registrationService,
            @Value("${evalora.http.trust-forwarded-for:false}") boolean trustForwardedFor) {
        this.registrationService = registrationService;
        this.trustForwardedFor = trustForwardedFor;
    }

    // ------------------------------------------------------------- public flow

    @PostMapping("/auth/hr-registration/register")
    public ResponseEntity<HrRegistrationStatusResponse> register(
            @Valid @RequestBody RegisterHrRequest request,
            HttpServletRequest httpRequest) {
        HrRegistrationSummaryResponse saved =
                registrationService.register(request, resolveClientIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new HrRegistrationStatusResponse(
                        saved.status(), HrRegistrationService.REGISTER_MESSAGE));
    }

    @PostMapping("/auth/hr-registration/verify")
    public ResponseEntity<HrRegistrationStatusResponse> verify(
            @Valid @RequestBody VerifyHrEmailRequest request) {
        HrRegistrationSummaryResponse verified = registrationService.verifyEmail(request.token());
        return ResponseEntity.ok(new HrRegistrationStatusResponse(
                verified.status(), HrRegistrationService.VERIFY_MESSAGE));
    }

    @PostMapping("/auth/hr-registration/resend")
    public ResponseEntity<HrRegistrationStatusResponse> resend(
            @Valid @RequestBody ResendHrVerificationRequest request,
            HttpServletRequest httpRequest) {
        registrationService.resendVerificationEmail(
                request.workEmail(), resolveClientIp(httpRequest));
        return ResponseEntity.ok(new HrRegistrationStatusResponse(
                HrRegistrationStatus.PENDING_EMAIL_VERIFICATION.name(),
                HrRegistrationService.RESEND_MESSAGE));
    }

    // -------------------------------------------------------------- HR review

    @GetMapping("/admin/hr-registrations")
    public List<HrRegistrationSummaryResponse> list(
            @RequestParam(required = false) HrRegistrationStatus status) {
        return registrationService.list(status);
    }

    @PostMapping("/admin/hr-registrations/{registrationId}/approve")
    public HrRegistrationSummaryResponse approve(
            @PathVariable Long registrationId,
            @Valid @RequestBody(required = false) ApproveHrRegistrationRequest request,
            @AuthenticationPrincipal EvaloraPrincipal principal) {
        return registrationService.approve(registrationId, request, principal.getUserId());
    }

    @PostMapping("/admin/hr-registrations/{registrationId}/reject")
    public HrRegistrationSummaryResponse reject(
            @PathVariable Long registrationId,
            @Valid @RequestBody(required = false) RejectHrRegistrationRequest request,
            @AuthenticationPrincipal EvaloraPrincipal principal) {
        return registrationService.reject(registrationId,
                request == null ? null : request.reason(), principal.getUserId());
    }

    // ----------------------------------------------------------- error mapping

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

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<SecurityErrorResponse> handleValidation(MethodArgumentNotValidException ex,
                                                                  HttpServletRequest request) {
        FieldError fieldError = ex.getBindingResult().getFieldErrors().stream().findFirst().orElse(null);
        String message = fieldError == null ? "Invalid request." : fieldError.getDefaultMessage();
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message, request.getRequestURI());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<SecurityErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                                    HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
                "Invalid value for parameter '" + ex.getName() + "'.", request.getRequestURI());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<SecurityErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex,
                                                                      HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
                "Malformed request body.", request.getRequestURI());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<SecurityErrorResponse> handleConflict(DataIntegrityViolationException ex,
                                                                HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "CONFLICT",
                "The operation conflicts with existing data.", request.getRequestURI());
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<SecurityErrorResponse> handleRateLimit(RateLimitExceededException ex,
                                                                 HttpServletRequest request) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        long retryAfter = ex.getRetryAfterSeconds();
        SecurityErrorResponse body = new SecurityErrorResponse(
                now.toString(),
                HttpStatus.TOO_MANY_REQUESTS.value(),
                "TOO_MANY_REQUESTS",
                ex.getMessage(),
                request.getRequestURI(),
                now.plusSeconds(retryAfter).toEpochSecond(),
                retryAfter);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter))
                .body(body);
    }

    @ExceptionHandler(EmailDeliveryException.class)
    public ResponseEntity<SecurityErrorResponse> handleEmailFailure(EmailDeliveryException ex,
                                                                    HttpServletRequest request) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_DELIVERY_FAILED",
                "Email delivery is currently unavailable. Please try again later.",
                request.getRequestURI());
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (trustForwardedFor) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String[] parts = forwarded.split(",");
                String candidate = parts[0].trim();
                if (!candidate.isEmpty()) {
                    return candidate;
                }
            }
        }
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr == null || remoteAddr.isBlank() ? "unknown" : remoteAddr.trim();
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
