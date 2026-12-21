package app.pequenos.passos.api.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import app.pequenos.passos.api.domain.plan.AccountPlan;

@Entity
@Table(name = "user_account", schema = "app")
public class UserAccount {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "display_name", length = 80)
    private String displayName;

    @Column(nullable = false, length = 64)
    private String timezone;

    @Column(name = "email_confirmed", nullable = false)
    private boolean emailConfirmed;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan", nullable = false, length = 16)
    private AccountPlan plan;

    @Column(name = "active_habit_choice_pending", nullable = false)
    private boolean activeHabitChoicePending;

    @Column(name = "terms_version", length = 32)
    private String termsVersion;

    @Column(name = "terms_accepted_at")
    private Instant termsAcceptedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserAccount() { }

    public UserAccount(UUID id, String email, String passwordHash, String displayName, String timezone) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.timezone = timezone;
        this.emailConfirmed = false;
        this.plan = AccountPlan.FREE;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void updateProfile(String displayName, String timezone) {
        this.displayName = displayName;
        this.timezone = timezone;
        this.updatedAt = Instant.now();
    }

    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
        this.updatedAt = Instant.now();
    }

    public void confirmEmail() {
        this.emailConfirmed = true;
        this.updatedAt = Instant.now();
    }

    public void changePlan(AccountPlan plan) {
        this.plan = plan;
        this.updatedAt = Instant.now();
    }

    public void setActiveHabitChoicePending(boolean pending) {
        this.activeHabitChoicePending = pending;
        this.updatedAt = Instant.now();
    }

    /** Records which version of the terms the person accepted and when, as proof of consent. */
    public void acceptTerms(String version, Instant acceptedAt) {
        this.termsVersion = version;
        this.termsAcceptedAt = acceptedAt;
        this.updatedAt = acceptedAt;
    }

    public void finishActiveHabitChoice() {
        this.activeHabitChoicePending = false;
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getDisplayName() { return displayName; }
    public String getTimezone() { return timezone; }
    public boolean isEmailConfirmed() { return emailConfirmed; }
    public AccountPlan getPlan() { return plan; }
    public boolean isActiveHabitChoicePending() { return activeHabitChoicePending; }
    public String getTermsVersion() { return termsVersion; }
    public Instant getTermsAcceptedAt() { return termsAcceptedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
