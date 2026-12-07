package app.pequenos.passos.api.domain.plan;

public final class PlanLimitPolicy {
    public void requireActiveHabitCapacity(AccountPlan plan, long activeHabitCount) {
        int limit = plan.limits().activeHabits();
        if (activeHabitCount >= limit) {
            throw new PlanLimitViolation("PLAN_LIMIT_ACTIVE_HABITS", limit);
        }
    }

    public void requireDailyLogCapacity(AccountPlan plan, long existingLogsForHabitAndDate) {
        int limit = plan.limits().dailyLogsPerHabit();
        if (existingLogsForHabitAndDate >= limit) {
            throw new PlanLimitViolation("PLAN_LIMIT_DAILY_LOGS", limit);
        }
    }
}
