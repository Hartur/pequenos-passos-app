package app.pequenos.passos.api.habit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "habit_goal_history", schema = "app")
public class HabitGoalHistory {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "habit_id", nullable = false)
    private Habit habit;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal goal;

    @Column(length = 40)
    private String unit;

    @Column(name = "valid_from", nullable = false)
    private Instant validFrom;

    @Column(name = "valid_until")
    private Instant validUntil;

    protected HabitGoalHistory() { }

    public HabitGoalHistory(UUID id, Habit habit, UUID accountId, BigDecimal goal, String unit, Instant validFrom) {
        this.id = id;
        this.habit = habit;
        this.accountId = accountId;
        this.goal = goal;
        this.unit = unit;
        this.validFrom = validFrom;
    }

    public UUID getId() { return id; }
    public Habit getHabit() { return habit; }
    public UUID getAccountId() { return accountId; }
    public BigDecimal getGoal() { return goal; }
    public String getUnit() { return unit; }
    public Instant getValidFrom() { return validFrom; }
    public Instant getValidUntil() { return validUntil; }
}
