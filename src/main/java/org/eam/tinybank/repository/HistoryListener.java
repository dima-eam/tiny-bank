package org.eam.tinybank.repository;

import lombok.AllArgsConstructor;
import lombok.NonNull;
import org.eam.tinybank.domain.HistoryEntity;
import org.eam.tinybank.domain.WithHistory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves history records that entities publish when they are saved, see {@link WithHistory}.
 * <p>
 * It is a plain event listener, so it runs during the save call, in the same thread and transaction, and an error here
 * rolls back the change too. A transactional event listener that runs after commit would save the change even when the
 * history fails. The listener requires an existing transaction, so the history is never saved in a transaction of its
 * own.
 */
@Component
@AllArgsConstructor
public class HistoryListener {

    private final HistoryRepository historyRepository;

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY) // requires an existing transaction
    public void recorded(@NonNull HistoryEntity entry) {
        historyRepository.save(entry);
    }

}