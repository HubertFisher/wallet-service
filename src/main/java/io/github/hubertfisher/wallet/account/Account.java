package io.github.hubertfisher.wallet.account;

import io.github.hubertfisher.wallet.common.error.ApiException;
import io.github.hubertfisher.wallet.common.error.ErrorCode;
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
@Table(name = "accounts")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID clientId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** Required by JPA. */
    protected Account() {
    }

    private Account(UUID clientId) {
        this.clientId = clientId;
        this.balance = new BigDecimal("0.00");
        this.status = AccountStatus.ACTIVE;
        // Matches the microsecond precision of PostgreSQL timestamps
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public static Account open(UUID clientId) {
        return new Account(clientId);
    }

    public void deposit(BigDecimal amount) {
        balance = balance.add(amount);
    }

    /**
     * Withdraws the amount from the balance.
     *
     * @throws ApiException with {@link ErrorCode#INSUFFICIENT_FUNDS} if the balance is lower than the amount
     */
    public void withdraw(BigDecimal amount) {
        if (balance.compareTo(amount) < 0) {
            throw new ApiException(ErrorCode.INSUFFICIENT_FUNDS);
        }
        balance = balance.subtract(amount);
    }

    public UUID getId() {
        return id;
    }

    public UUID getClientId() {
        return clientId;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
