package app.pequenos.passos.api.domain.account;

public final class AccountProfileViolation extends RuntimeException {
    public static final String INVALID_DISPLAY_NAME = "INVALID_DISPLAY_NAME";
    public static final String INVALID_TIMEZONE = "INVALID_TIMEZONE";

    private final String code;

    public AccountProfileViolation(String code) {
        super(code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
