package io.github.hubertfisher.wallet.operation;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OperationRepository extends JpaRepository<Operation, UUID> {

    Optional<Operation> findByClientIdAndIdempotencyKey(UUID clientId, String idempotencyKey);

    @Query("select o from Operation o where o.fromAccountId = :accountId or o.toAccountId = :accountId")
    Page<Operation> findByAccountId(UUID accountId, Pageable pageable);

    /**
     * Serializes requests with the same idempotency key by acquiring an advisory lock that is held
     * until the current transaction ends. The key must include the client id.
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:key, 0))", nativeQuery = true)
    int lockIdempotencyKey(String key);
}
