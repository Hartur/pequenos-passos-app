package app.pequenos.passos.api.habitlog;

import app.pequenos.passos.api.domain.habitlog.HabitLogSource;
import app.pequenos.passos.api.domain.habitlog.HabitLogStatus;
import app.pequenos.passos.api.habit.Habit;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "habit_log", schema = "app")
public class HabitLog {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "habit_id", nullable = false)
    private Habit habit;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "record_date", nullable = false)
    private LocalDate recordDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private HabitLogStatus status;

    @Column(precision = 12, scale = 3)
    private BigDecimal quantity;

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    @Column(length = 1000)
    private String observation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private HabitLogSource source;

    @Column(name = "declared_at", nullable = false)
    private Instant declaredAt;

    @Column(name = "occurred_at")
    private Instant occurredAt;

    @Column(nullable = false)
    private long version;

    @Column(name = "change_seq", nullable = false)
    private long changeSeq;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected HabitLog() { }

    public HabitLog(UUID id, UUID accountId, Habit habit, LocalDate recordDate, HabitLogStatus status,
            BigDecimal quantity, Integer durationMinutes, String observation, HabitLogSource source,
            Instant declaredAt, Instant occurredAt) {
        this.id = id;
        this.accountId = accountId;
        this.habit = habit;
        // The declaration moment is fixed at creation: corrections must not reorder the day's declarations.
        this.declaredAt = declaredAt;
        this.createdAt = declaredAt;
        // The origin is the one of the creation: corrections never change it.
        this.source = source;
        update(recordDate, status, quantity, durationMinutes, observation, occurredAt, declaredAt);
    }

    /** Corrects the log; only {@code updatedAt} moves, {@code declaredAt} and {@code createdAt} are kept. */
    public void update(LocalDate recordDate, HabitLogStatus status, BigDecimal quantity, Integer durationMinutes,
            String observation, Instant occurredAt, Instant updatedAt) {
        this.recordDate = recordDate;
        this.status = status;
        this.quantity = quantity;
        this.durationMinutes = durationMinutes;
        this.observation = observation;
        this.occurredAt = occurredAt;
        this.updatedAt = updatedAt;
    }

    /** Records an accepted change: bumps the version and stores the account's change number. */
    public void registerChange(long changeSeq) {
        this.version++;
        this.changeSeq = changeSeq;
    }

    public UUID getId() { return id; }
    public long getVersion() { return version; }
    public long getChangeSeq() { return changeSeq; }
    public Habit getHabit() { return habit; }
    public UUID getAccountId() { return accountId; }
    public LocalDate getRecordDate() { return recordDate; }
    public HabitLogStatus getStatus() { return status; }
    public BigDecimal getQuantity() { return quantity; }
    public Integer getDurationMinutes() { return durationMinutes; }
    public String getObservation() { return observation; }
    public HabitLogSource getSource() { return source; }
    public Instant getDeclaredAt() { return declaredAt; }
    public Instant getOccurredAt() { return occurredAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
