package app.pequenos.passos.api.auth;

public interface EmailConfirmationEmailSender {
    void send(String email, String token, String confirmationUrl);
}
