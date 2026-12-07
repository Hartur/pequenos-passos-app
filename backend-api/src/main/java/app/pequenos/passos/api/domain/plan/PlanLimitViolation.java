package app.pequenos.passos.api.domain.plan;

public final class PlanLimitViolation extends RuntimeException {
    private final String code;
    private final int limit;

    public PlanLimitViolation(String code, int limit) {
        super(code);
        this.code = code;
        this.limit = limit;
    }

    public String code() {
        return code;
    }

    public int limit() {
        return limit;
    }
}
