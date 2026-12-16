package app.pequenos.passos.api.auth;

import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmailConfirmationTokenRepository extends JpaRepository<EmailConfirmationToken, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select token from EmailConfirmationToken token join fetch token.account where token.tokenHash = :hash")
    Optional<EmailConfirmationToken> findForUpdateByTokenHash(@Param("hash") String hash);
}
