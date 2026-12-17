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
class EmailConfirmationMailListener {
    private static final Logger logger = LoggerFactory.getLogger(EmailConfirmationMailListener.class);
    private final EmailConfirmationEmailSender emailSender;
    private final TaskExecutor executor;

    EmailConfirmationMailListener(EmailConfirmationEmailSender emailSender, @Qualifier("mailExecutor") TaskExecutor executor) {
        this.emailSender = emailSender; this.executor = executor;
    }

    /** Runs after commit and hands the send to the mail executor, so the response time does not depend on SMTP. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void send(EmailConfirmationRequested event) {
        try {
            executor.execute(() -> deliver(event));
        } catch (TaskRejectedException exception) {
            // The code is already stored; the user can ask for a new email. Never log the address or the code.
            logger.warn("Envio de e-mail de confirmação recusado pela fila: {}", exception.getClass().getName());
        }
    }

    private void deliver(EmailConfirmationRequested event) {
        try {
            emailSender.send(event.email(), event.code(), event.confirmationUrl());
        } catch (RuntimeException exception) {
            // The code is already stored; the user can ask for a new email. Never log the address or the code.
            logger.warn("Falha ao enviar e-mail de confirmação: {}", exception.getClass().getName());
        }
    }
}
