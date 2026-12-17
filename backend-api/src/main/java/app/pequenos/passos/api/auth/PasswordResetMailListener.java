package app.pequenos.passos.api.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class PasswordResetMailListener {
    private static final Logger logger = LoggerFactory.getLogger(PasswordResetMailListener.class);
    private final PasswordResetEmailSender emailSender;
    private final TaskExecutor executor;

    PasswordResetMailListener(PasswordResetEmailSender emailSender, @Qualifier("mailExecutor") TaskExecutor executor) {
        this.emailSender = emailSender; this.executor = executor;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void send(PasswordResetRequested event) {
        try {
            executor.execute(() -> deliver(event));
        } catch (TaskRejectedException exception) {
            // The code is already stored; the user can ask again. Never log the address or the code.
            logger.warn("Envio de e-mail de redefinição de senha recusado pela fila: {}", exception.getClass().getName());
        }
    }

    private void deliver(PasswordResetRequested event) {
        try {
            emailSender.send(event.email(), event.code(), event.resetUrl());
        } catch (RuntimeException exception) {
            // Never log the address or the code.
            logger.warn("Falha ao enviar e-mail de redefinição de senha: {}", exception.getClass().getName());
        }
    }
}
