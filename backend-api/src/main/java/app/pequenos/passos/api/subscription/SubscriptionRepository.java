package app.pequenos.passos.api.subscription;

import app.pequenos.passos.api.domain.subscription.SubscriptionStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {
    List<Subscription> findByAccount_IdOrderByCreatedAtAsc(UUID accountId);

    long countByAccountId(UUID accountId);

    Optional<Subscription> findFirstByAccountIdOrderByCreatedAtDesc(UUID accountId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select subscription from Subscription subscription join fetch subscription.account where subscription.id = :id")
    Optional<Subscription> findByIdForUpdate(@Param("id") UUID id);

    @Query("select subscription.account.id from Subscription subscription where subscription.id = :id")
    Optional<UUID> findAccountIdById(@Param("id") UUID id);

    @Query("select subscription.id from Subscription subscription where subscription.status in :statuses and subscription.periodEndAt <= :now order by subscription.periodEndAt")
    List<UUID> findDueIds(@Param("statuses") List<SubscriptionStatus> statuses, @Param("now") Instant now);
}
