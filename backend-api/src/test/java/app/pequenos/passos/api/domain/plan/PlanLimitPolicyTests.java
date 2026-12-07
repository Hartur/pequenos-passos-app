package app.pequenos.passos.api.domain.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PlanLimitPolicyTests {
    private final PlanLimitPolicy policy = new PlanLimitPolicy();

    @Test
    void freePlanAllowsOneActiveHabitAndRejectsTheNext() {
        policy.requireActiveHabitCapacity(AccountPlan.FREE, 0);

        assertThatThrownBy(() -> policy.requireActiveHabitCapacity(AccountPlan.FREE, 1))
                .isInstanceOf(PlanLimitViolation.class)
                .satisfies(error -> {
                    PlanLimitViolation violation = (PlanLimitViolation) error;
                    assertThat(violation.code()).isEqualTo("PLAN_LIMIT_ACTIVE_HABITS");
                    assertThat(violation.limit()).isEqualTo(1);
                });
    }

    @Test
    void premiumPlanAllowsThirtyActiveHabits() {
        policy.requireActiveHabitCapacity(AccountPlan.PREMIUM, 29);

        assertThatThrownBy(() -> policy.requireActiveHabitCapacity(AccountPlan.PREMIUM, 30))
                .isInstanceOf(PlanLimitViolation.class)
                .extracting(error -> ((PlanLimitViolation) error).limit())
                .isEqualTo(30);
    }

    @Test
    void freeAndPremiumPlansEnforceDailyLogLimitsPerHabitAndDate() {
        policy.requireDailyLogCapacity(AccountPlan.FREE, 0);
        policy.requireDailyLogCapacity(AccountPlan.PREMIUM, 4);

        assertThatThrownBy(() -> policy.requireDailyLogCapacity(AccountPlan.FREE, 1))
                .isInstanceOf(PlanLimitViolation.class)
                .extracting(error -> ((PlanLimitViolation) error).code())
                .isEqualTo("PLAN_LIMIT_DAILY_LOGS");
        assertThatThrownBy(() -> policy.requireDailyLogCapacity(AccountPlan.PREMIUM, 5))
                .isInstanceOf(PlanLimitViolation.class)
                .extracting(error -> ((PlanLimitViolation) error).limit())
                .isEqualTo(5);
    }
}
