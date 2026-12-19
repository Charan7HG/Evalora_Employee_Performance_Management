package com.evalora.backend.service;

public interface EmailService {
    String REJECTION = "Your Evalora HR access request was declined. Contact your company if you believe this was a mistake.";
    void sendRejection(String email, String name);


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
     * Sends the notification that the platform administrator approved the
     * registration and the HR account is ready to use.
     */
    void sendHrRegistrationApprovedEmail(String recipientEmail, String recipientName,
                                         String loginUrl);
}
