package app.pequenos.passos.api.domain.plan;

public enum AccountPlan {
    FREE(new PlanLimits(1, 1)),
    PREMIUM(new PlanLimits(30, 5));

    private final PlanLimits limits;

    AccountPlan(PlanLimits limits) {
        this.limits = limits;
    }

    public PlanLimits limits() {
        return limits;
    }
}
