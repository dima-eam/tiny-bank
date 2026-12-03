package org.eam.tinybank.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import lombok.NonNull;

/**
 * Encapsulates data required for funds transfer, from one account to another.
 */
public record TransferRequest(@NonNull String emailFrom, @NonNull String emailTo, @NonNull BigDecimal amount) implements
    UserValidateSupport, AmountValidateSupport {

    /**
     * {@inheritDoc}
     */
    @Override
    public Set<String> emailsToCheck() {
        return Set.copyOf(List.of(emailFrom, emailTo));
    }

    /**
     * Returns 'true' if both emails point to the same account, which is not a valid transfer.
     */
    public boolean sameAccount() {
        return emailFrom.equals(emailTo);
    }

}