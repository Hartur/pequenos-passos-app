package app.pequenos.passos.api.auth;

public interface PasswordResetEmailSender {
    void send(String email, String code, String resetUrl);
}
