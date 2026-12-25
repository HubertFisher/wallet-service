package io.github.hubertfisher.wallet.account;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    List<Account> findAllByClientIdOrderByCreatedAtAscIdAsc(UUID clientId);

    Optional<Account> findByIdAndClientId(UUID id, UUID clientId);

    long countByClientId(UUID clientId);

    /**
     * Serializes account opening per client by acquiring an advisory lock that is held until the
     * current transaction ends. Row locks do not help here: a new client has no rows to lock.
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:clientId, 0))", nativeQuery = true)
    int lockAccountOpening(String clientId);

    /** Returns the client's account and holds a row lock on it until the current transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id and a.clientId = :clientId")
    Optional<Account> findForUpdate(UUID id, UUID clientId);

    /**
     * Returns the accounts that exist among the given ids and holds row locks on them until the
     * current transaction ends. Rows are locked in id order, otherwise two opposite transfers
     * between the same accounts could deadlock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id in :ids order by a.id")
    List<Account> findAllForUpdate(Collection<UUID> ids);
}
