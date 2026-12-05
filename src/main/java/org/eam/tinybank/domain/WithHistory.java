package org.eam.tinybank.domain;

import org.springframework.data.domain.DomainEvents;

/**
 * Entity whose changes are written to the history table. Domain methods of the entity add a history record, and Spring
 * Data publishes it as an event when the entity is passed to a repository save method. The listener saves it in the
 * same transaction, so the change and its history are saved or rolled back together, and a service cannot forget to
 * write history.
 * <p>
 * The entity creates the records itself, because only it knows what happened, e.g. a transfer and to whom. A hook on
 * the save call sees only the new balance. JPA entity listeners are not used, because JPA does not allow calling the
 * entity manager from them. Envers is not used, because it stores row versions, not operations.
 * <p>
 * Spring Data finds the annotation below on the implementing method too. Changes made without a save call publish
 * nothing, so repositories of these entities should not offer them, e.g. modifying queries or {@code deleteById}, see
 * {@code AccountRepository}. Entities should have no setters, so a loaded entity cannot be changed and saved by
 * Hibernate without a save call.
 */
public interface WithHistory {

    /**
     * Returns the history record of the change that is not saved yet, or null if the entity is not changed, e.g. loaded
     * or just created. Spring Data publishes nothing for null, so a change method that forgets the record is not caught
     * here or by the listener, only by tests of the entity.
     * <p>
     * The record is not cleared after it is published, so saving the same entity twice writes it twice. Services save
     * each changed entity once, and the entity returned by save has no record, because the id is assigned, so save
     * merges the entity into the loaded one and returns that.
     */
    @DomainEvents
    HistoryEntity history();

}