package app.pequenos.passos.api.habit;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.domain.habit.HabitFrequency;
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
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "habit", schema = "app")
public class Habit {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private UserAccount account;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(length = 40)
    private String category;

    @Column(length = 40)
    private String unit;

    @Column(precision = 12, scale = 3)
    private BigDecimal goal;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private HabitFrequency frequency;

    @Column(name = "days_of_week_mask", nullable = false)
    private short daysOfWeekMask;

    @Column(length = 500)
    private String context;

    @Column(name = "preferred_time")
    private LocalTime preferredTime;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "hidden_at")
    private Instant hiddenAt;

    @Column(name = "hidden_reason", length = 32)
    private String hiddenReason;

    @Column(name = "removal_scheduled_at")
    private Instant removalScheduledAt;

    @Column(nullable = false)
    private long version;

    @Column(name = "change_seq", nullable = false)
    private long changeSeq;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Habit() { }

    public Habit(UUID id, UserAccount account, String name, String description, String category, String unit,
            BigDecimal goal, HabitFrequency frequency, short daysOfWeekMask, String context,
            LocalTime preferredTime, LocalDate startDate) {
        this.id = id;
        this.account = account;
        this.createdAt = Instant.now();
        update(name, description, category, unit, goal, frequency, daysOfWeekMask, context, preferredTime, startDate);
    }

    public void update(String name, String description, String category, String unit, BigDecimal goal,
            HabitFrequency frequency, short daysOfWeekMask, String context, LocalTime preferredTime,
            LocalDate startDate) {
        this.name = name;
        this.description = description;
        this.category = category;
        this.unit = unit;
        this.goal = goal;
        this.frequency = frequency;
        this.daysOfWeekMask = daysOfWeekMask;
        this.context = context;
        this.preferredTime = preferredTime;
        this.startDate = startDate;
        this.updatedAt = Instant.now();
    }

    public void archive(Instant at) {
        if (archivedAt == null) {
            archivedAt = at;
            updatedAt = at;
        }
    }

    public void unarchive(Instant at) {
        if (archivedAt != null) {
            archivedAt = null;
            updatedAt = at;
        }
    }

    public void scheduleRemoval(Instant at) {
        removalScheduledAt = at;
        updatedAt = Instant.now();
    }

    public void hideForPlanDowngrade(Instant at) {
        hiddenAt = at;
        hiddenReason = "PLAN_DOWNGRADE";
        updatedAt = at;
    }

    public void keepAfterPlanDowngrade() {
        hiddenAt = null;
        hiddenReason = null;
        removalScheduledAt = null;
        archivedAt = null;
        updatedAt = Instant.now();
    }

    public void restoreAfterPlanUpgrade(Instant at) {
        if (hiddenAt != null) {
            hiddenAt = null;
            hiddenReason = null;
            removalScheduledAt = null;
            if (archivedAt == null) archivedAt = at;
            updatedAt = at;
        } else {
            removalScheduledAt = null;
        }
    }

    /** Records an accepted change: bumps the version and stores the account's change number. */
    public void registerChange(long changeSeq) {
        this.version++;
        this.changeSeq = changeSeq;
    }

    public UUID getId() { return id; }
    public long getVersion() { return version; }
    public long getChangeSeq() { return changeSeq; }
    public UserAccount getAccount() { return account; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getCategory() { return category; }
    public String getUnit() { return unit; }
    public BigDecimal getGoal() { return goal; }
    public HabitFrequency getFrequency() { return frequency; }
    public short getDaysOfWeekMask() { return daysOfWeekMask; }
    public String getContext() { return context; }
    public LocalTime getPreferredTime() { return preferredTime; }
    public LocalDate getStartDate() { return startDate; }
    public Instant getArchivedAt() { return archivedAt; }
    public Instant getHiddenAt() { return hiddenAt; }
    public String getHiddenReason() { return hiddenReason; }
    public Instant getRemovalScheduledAt() { return removalScheduledAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public boolean isArchived() { return archivedAt != null; }
    public boolean isHidden() { return hiddenAt != null; }
}
