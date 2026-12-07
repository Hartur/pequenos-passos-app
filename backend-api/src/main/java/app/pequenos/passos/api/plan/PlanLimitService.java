package app.pequenos.passos.api.plan;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.plan.AccountPlan;
import app.pequenos.passos.api.domain.plan.PlanLimitPolicy;
import app.pequenos.passos.api.domain.plan.PlanLimitViolation;
import app.pequenos.passos.api.error.ApiException;
import java.util.UUID;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlanLimitService {
    private final UserAccountRepository accountRepository;
    private final PlanLimitPolicy policy = new PlanLimitPolicy();

    public PlanLimitService(UserAccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    /**
     * Locks the account row for the caller's whole write transaction. Habit and log use cases
     * must acquire this lock before reading their current counts, then call the corresponding
     * validation method before inserting. This serializes limit checks per account.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AccountPlan lockPlanForLimitCheck(UUID accountId) {
        return accountRepository.findByIdForUpdate(accountId)
                .map(UserAccount::getPlan)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "INVALID_CREDENTIALS", "As credenciais informadas são inválidas."));
    }

    public void requireActiveHabitCapacity(AccountPlan plan, long currentActiveHabitCount) {
        try {
            policy.requireActiveHabitCapacity(plan, currentActiveHabitCount);
        } catch (PlanLimitViolation violation) {
            throw conflict(violation);
        }
    }

    public void requireDailyLogCapacity(AccountPlan plan, long existingLogsForHabitAndDate) {
        try {
            policy.requireDailyLogCapacity(plan, existingLogsForHabitAndDate);
        } catch (PlanLimitViolation violation) {
            throw conflict(violation);
        }
    }

    private ApiException conflict(PlanLimitViolation violation) {
        return new ApiException(HttpStatus.CONFLICT, violation.code(),
                "O limite deste plano foi atingido. Limite atual: " + violation.limit() + ".",
                Map.of("limit", violation.limit()));
    }
}
