package app.pequenos.passos.api.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class SmtpEmailConfirmationEmailSender implements EmailConfirmationEmailSender {
    private final JavaMailSender mailSender;
    private final String from;
    public SmtpEmailConfirmationEmailSender(JavaMailSender mailSender, @Value("${app.mail.from:no-reply@pequenos-passos.app}") String from) {
        this.mailSender = mailSender; this.from = from;
    }
    @Override public void send(String email, String code, String confirmationUrl) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from); message.setTo(email); message.setSubject("Confirme seu e-mail");
        message.setText("Seu código de confirmação: " + code + "\n\nDigite o código na tela do Pequenos Passos ou abra este link para continuar: " + confirmationUrl +
                "\n\nO código vale por 30 minutos." +
                "\n\nSe você não criou esta conta, ignore esta mensagem.");
        mailSender.send(message);
    }
}
