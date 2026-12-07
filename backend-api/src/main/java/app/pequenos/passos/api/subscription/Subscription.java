package app.pequenos.passos.api.subscription;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.domain.subscription.SubscriptionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "subscription", schema = "app")
public class Subscription {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private UserAccount account;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SubscriptionStatus status;

    @Column(nullable = false, length = 32)
    private String provider;

    @Column(name = "period_start_at", nullable = false)
    private Instant periodStartAt;

    @Column(name = "period_end_at", nullable = false)
    private Instant periodEndAt;

    @Column(name = "cancel_at_period_end", nullable = false)
    private boolean cancelAtPeriodEnd;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Subscription() { }

    public Subscription(UUID id, UserAccount account, String provider, Instant periodStartAt, Instant periodEndAt) {
        this.id = id;
        this.account = account;
        this.provider = provider;
        this.periodStartAt = periodStartAt;
        this.periodEndAt = periodEndAt;
        this.status = SubscriptionStatus.ACTIVE;
        this.createdAt = periodStartAt;
        this.updatedAt = periodStartAt;
    }

    public void cancelAtPeriodEnd(Instant now) {
        status = SubscriptionStatus.CANCELED;
        cancelAtPeriodEnd = true;
        updatedAt = now;
    }

    public void resume(Instant now) {
        status = SubscriptionStatus.ACTIVE;
        cancelAtPeriodEnd = false;
        updatedAt = now;
    }

    public void renew(Instant newPeriodStart, Instant newPeriodEnd, Instant now) {
        periodStartAt = newPeriodStart;
        periodEndAt = newPeriodEnd;
        updatedAt = now;
    }

    public void expire(Instant now) {
        status = SubscriptionStatus.EXPIRED;
        cancelAtPeriodEnd = false;
        updatedAt = now;
    }

    public UUID getId() { return id; }
    public UserAccount getAccount() { return account; }
    public SubscriptionStatus getStatus() { return status; }
    public String getProvider() { return provider; }
    public Instant getPeriodStartAt() { return periodStartAt; }
    public Instant getPeriodEndAt() { return periodEndAt; }
    public boolean isCancelAtPeriodEnd() { return cancelAtPeriodEnd; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
