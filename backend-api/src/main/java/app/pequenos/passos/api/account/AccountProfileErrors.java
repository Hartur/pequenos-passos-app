package app.pequenos.passos.api.account;

import app.pequenos.passos.api.domain.account.AccountProfileViolation;
import app.pequenos.passos.api.error.ApiException;
import org.springframework.http.HttpStatus;

/** Maps profile rule violations to the API errors shared by registration and profile updates. */
public final class AccountProfileErrors {
    private AccountProfileErrors() { }

    public static ApiException toApiException(AccountProfileViolation violation) {
        String message = switch (violation.code()) {
            case AccountProfileViolation.INVALID_DISPLAY_NAME -> "O nome de exibição não pode ficar vazio.";
            case AccountProfileViolation.INVALID_TIMEZONE -> "O fuso horário informado é inválido.";
            default -> throw new IllegalStateException("Unknown profile violation: " + violation.code(), violation);
        };
        return new ApiException(HttpStatus.BAD_REQUEST, violation.code(), message);
    }
}
