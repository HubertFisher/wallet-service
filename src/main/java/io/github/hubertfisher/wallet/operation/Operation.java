package io.github.hubertfisher.wallet.operation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "operations")
public class Operation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID clientId;

    @Column(nullable = false, length = 100, updatable = false)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private OperationType type;

    @Column(updatable = false)
    private UUID fromAccountId;

    @Column(nullable = false, updatable = false)
    private UUID toAccountId;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** Required by JPA. */
    protected Operation() {
    }

    private Operation(
            UUID clientId,
            String idempotencyKey,
            OperationType type,
            UUID fromAccountId,
            UUID toAccountId,
            BigDecimal amount) {
        this.clientId = clientId;
        this.idempotencyKey = idempotencyKey;
        this.type = type;
        this.fromAccountId = fromAccountId;
        this.toAccountId = toAccountId;
        this.amount = amount;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public static Operation deposit(UUID clientId, String idempotencyKey, UUID toAccountId, BigDecimal amount) {
        return new Operation(clientId, idempotencyKey, OperationType.DEPOSIT, null, toAccountId, amount);
    }

    public static Operation transfer(
            UUID clientId, String idempotencyKey, UUID fromAccountId, UUID toAccountId, BigDecimal amount) {
        return new Operation(clientId, idempotencyKey, OperationType.TRANSFER, fromAccountId, toAccountId, amount);
    }

    public UUID getId() {
        return id;
    }

    public UUID getClientId() {
        return clientId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public OperationType getType() {
        return type;
    }

    public UUID getFromAccountId() {
        return fromAccountId;
    }

    public UUID getToAccountId() {
        return toAccountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
