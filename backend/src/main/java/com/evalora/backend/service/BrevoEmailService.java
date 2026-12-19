package com.evalora.backend.service;

import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Brevo transactional API delivery.
 *
 * <p>Still the provider for {@code prod} (without {@code gmail}) and for local
 * development. E2E tests keep using the capture provider, and Gmail takes over
 * when the {@code gmail} profile is active.</p>
 *
 * <p>Provider failures are no longer swallowed: they are wrapped in
 * {@link EmailDeliveryException} so callers cannot report a successful delivery
 * when Brevo rejected the request.</p>
 */
@Service
@Profile("!gmail & !smtp & !e2e-capture")
public class BrevoEmailService implements EmailService {

    private final EmailSettings settings;
    private final RestClient restClient;
    private static final Logger log =
        LoggerFactory.getLogger(BrevoEmailService.class);

    public BrevoEmailService(Environment environment) {
        this.settings = EmailSettings.from(environment);

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        String apiKey = environment.getProperty("BREVO_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            apiKey = environment.getProperty("evalora.brevo.api-key", "");
        }
        this.restClient = RestClient.builder()
                .baseUrl("https://api.brevo.com/v3/smtp/email")
                .requestFactory(requestFactory)
                .defaultHeader("api-key", apiKey.trim())
                .defaultHeader("accept", "application/json")
                .defaultHeader("content-type", "application/json")
                .build();
    }

    @Override
    public boolean isEmailEnabled() {
        return settings.enabled();
    }

    @Override
    public void sendActivationEmail(String recipientEmail, String recipientName,
                                    Long userId, String activationUrl, String templateType) {
        if (!settings.enabled()) {
            return;
        }

        String url = EmailTemplates.requireValidActivationUrl(activationUrl);
        send(recipientEmail, recipientName,
                EmailTemplates.activationSubject(templateType),
                EmailTemplates.activationHtml(recipientName, url, recipientEmail),
                EmailTemplates.activationText(recipientName, url, recipientEmail));
    }

    @Override
    public void sendOtpEmail(String recipientEmail, String recipientName, String otp) {
        if (!settings.enabled()) {
            return;
        }

        send(recipientEmail, recipientName,
                "Your Evalora OTP code",
                EmailTemplates.otpHtml(recipientName, otp),
                EmailTemplates.otpText(recipientName, otp));
    }

    @Override
    public void sendHrEmailVerificationEmail(String recipientEmail, String recipientName,
                                             String verificationUrl, String organizationName) {
        if (!settings.enabled()) {
            return;
        }

        String url = EmailTemplates.requireValidActivationUrl(verificationUrl);
        send(recipientEmail, recipientName,
                EmailTemplates.hrVerificationSubject(),
                EmailTemplates.hrVerificationHtml(recipientName, url, recipientEmail, organizationName),
                EmailTemplates.hrVerificationText(recipientName, url, recipientEmail, organizationName));
    }

    @Override
    public void sendHrRegistrationApprovedEmail(String recipientEmail, String recipientName,
                                                String loginUrl) {
        if (!settings.enabled()) {
            return;
        }

        String url = EmailTemplates.requireValidActivationUrl(loginUrl);
        send(recipientEmail, recipientName,
                EmailTemplates.hrRegistrationApprovedSubject(),
                EmailTemplates.hrRegistrationApprovedHtml(recipientName, url, recipientEmail),
                EmailTemplates.hrRegistrationApprovedText(recipientName, url, recipientEmail));
    }

    private void send(String recipientEmail, String recipientName, String subject,
                      String htmlContent, String plainTextContent) {
        String recipient = EmailTemplates.requireValidRecipientEmail(recipientEmail);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sender", Map.of("name", settings.fromName(), "email", settings.fromAddress()));
        // Brevo's API expects "to" to be an array of recipient objects.
        body.put("to", List.of(Map.of(
                "email", recipient,
                "name", recipientName == null ? "" : recipientName.trim())));
        body.put("subject", subject);
        body.put("htmlContent", htmlContent);
        body.put("textContent", plainTextContent);

        try {
            restClient.post()
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
                } catch (RestClientResponseException ex) {
            String providerResponse = ex.getResponseBodyAsString();

            // Redact email addresses before writing provider errors to logs.
            providerResponse = providerResponse.replaceAll(
                    "(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}",
                    "[redacted-email]"
            );

            // Keep log output bounded.
            if (providerResponse.length() > 500) {
                providerResponse = providerResponse.substring(0, 500);
            }

            log.warn(
                    "Brevo rejected email request. HTTP status: {}. Response: {}",
                    ex.getStatusCode().value(),
                    providerResponse
            );

            throw new EmailDeliveryException(
                    "Brevo email delivery failed.", ex
            );

        } catch (RestClientException ex) {
            log.warn(
                    "Brevo email transport failure ({})",
                    ex.getClass().getSimpleName()
            );

            throw new EmailDeliveryException(
                    "Brevo email delivery failed.", ex
            );
        }
    }
    @Override
    public void sendRejection(String email, String name) {
        if (isEmailEnabled()) send(email, name, "Evalora HR access decision", "<p>" + REJECTION + "</p>", REJECTION);
    }
}
