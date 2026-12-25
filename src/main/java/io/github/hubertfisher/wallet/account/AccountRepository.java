package io.github.hubertfisher.wallet.account;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
