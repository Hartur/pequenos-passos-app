package app.pequenos.passos.api.auth;

import app.pequenos.passos.api.account.UserAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "password_reset_token", schema = "app")
public class PasswordResetToken {
    @Id private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private UserAccount account;
    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;
    @Column(name = "expires_at", nullable = false) private Instant expiresAt;
    @Column(name = "used_at") private Instant usedAt;
    @Column(name = "failed_attempts", nullable = false) private int failedAttempts;
    @Column(name = "created_at", nullable = false) private Instant createdAt;

    protected PasswordResetToken() { }
    public PasswordResetToken(UUID id, UserAccount account, String tokenHash, Instant expiresAt) {
        this.id = id; this.account = account; this.tokenHash = tokenHash; this.expiresAt = expiresAt; this.createdAt = Instant.now();
    }
    public boolean isUsableAt(Instant now) { return usedAt == null && expiresAt.isAfter(now); }
    public void markUsed(Instant now) { usedAt = now; }
    /** Counts a wrong code; the last allowed attempt invalidates the token. */
    public void registerFailedAttempt(Instant now) {
        failedAttempts++;
        if (failedAttempts >= VerificationCodes.MAX_FAILED_ATTEMPTS) usedAt = now;
    }
    public Instant getCreatedAt() { return createdAt; }
    public UUID getId() { return id; }
    public String getTokenHash() { return tokenHash; }
    public UserAccount getAccount() { return account; }
}
