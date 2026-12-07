package org.eam.tinybank.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;

/**
 * Represents account history entry, as details of any account operation.
 */
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter
@EqualsAndHashCode
public class HistoryEntity {

    /**
     * Hibernate takes ids from the sequence 50 at a time, so it can insert records in batches, see the V3 migration.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "history_entity_seq")
    @SequenceGenerator(name = "history_entity_seq", sequenceName = "history_entity_seq") // uses default size of 50
    private Long id;
    @NonNull
    private String email;
    @NonNull
    private Long timestamp;
    @NonNull
    private String description;
    @NonNull
    @Enumerated(EnumType.STRING)
    private OperationType type;
    @NonNull
    private BigDecimal amount;


    public static HistoryEntity deposit(@NonNull String email, @NonNull BigDecimal amount) {
        return new HistoryEntity(null, email, System.currentTimeMillis(),
                                 "Deposit: %s".formatted(amount), OperationType.DEPOSIT, amount);
    }

    public static HistoryEntity withdraw(@NonNull String email, @NonNull BigDecimal amount) {
        return new HistoryEntity(null, email, System.currentTimeMillis(),
                                 "Withdraw: %s".formatted(amount), OperationType.WITHDRAW, amount);
    }

    public static HistoryEntity transferTo(@NonNull String email, @NonNull String emailTo, @NonNull BigDecimal amount) {
        return new HistoryEntity(null, email, System.currentTimeMillis(),
                                 "Transfer to %s".formatted(emailTo), OperationType.TRANSFER_TO, amount);
    }

    public static HistoryEntity receiveFrom(@NonNull String email,
                                            @NonNull String emailFrom,
                                            @NonNull BigDecimal amount) {
        return new HistoryEntity(null, email, System.currentTimeMillis(),
                                 "Receive from %s".formatted(emailFrom), OperationType.RECEIVE_FROM, amount);
    }

    public String asString() {
        return "description=%s, amount=%s".formatted(description, amount);
    }

}