package app.pequenos.passos.api.auth;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmailConfirmationTokenRepository extends JpaRepository<EmailConfirmationToken, UUID> {
    /** The latest unused token of the account; callers lock the account first, which serializes attempts. */
    Optional<EmailConfirmationToken> findFirstByAccountIdAndUsedAtIsNullOrderByCreatedAtDesc(UUID accountId);

    /** Enough history to pick the wait before the next code. */
    List<EmailConfirmationToken> findTop4ByAccountIdOrderByCreatedAtDesc(UUID accountId);

    long countByAccountIdAndCreatedAtAfter(UUID accountId, Instant since);

    @Modifying
    @Query("update EmailConfirmationToken token set token.usedAt = :now where token.account.id = :accountId and token.usedAt is null")
    int invalidateUnusedForAccount(@Param("accountId") UUID accountId, @Param("now") Instant now);
}
