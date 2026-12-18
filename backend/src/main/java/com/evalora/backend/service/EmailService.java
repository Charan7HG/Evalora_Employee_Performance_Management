package com.evalora.backend.service;

public interface EmailService {

    boolean isEmailEnabled();

    void sendActivationEmail(String recipientEmail, String recipientName,
                             Long userId, String activationUrl, String templateType);

    void sendOtpEmail(String recipientEmail, String recipientName, String otp);

    /**
     * Sends the self-service HR registration verification link. The link is
     * single-use, expires in 24 hours, and verifying it only moves the request
     * to pending approval - it never creates an account.
     */
    void sendHrEmailVerificationEmail(String recipientEmail, String recipientName,
                                      String verificationUrl, String organizationName);

    /**
     * Sends the notification that an existing HR administrator approved the
     * registration and the HR account is ready to use.
     */
    void sendHrRegistrationApprovedEmail(String recipientEmail, String recipientName,
                                         String loginUrl);
}
