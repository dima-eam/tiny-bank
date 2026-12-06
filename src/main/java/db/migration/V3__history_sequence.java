package db.migration;

import java.sql.SQLException;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Replaces the identity of history ids with a sequence. With identity, the database assigns the id on insert, so
 * Hibernate inserts each record at once to read its id, and cannot batch inserts. With a sequence, Hibernate takes ids
 * in advance, 50 per database call, and inserts records in JDBC batches on flush.
 * <p>
 * This migration is dome via Java only to support both PostgreSQL and H2. Without H2 the migration would be a regular
 * SQL script.
 * <p>
 * Hibernate takes a sequence value as the last id of a block, and uses the 49 ids before it too, see
 * {@code org.hibernate.id.enhanced.PooledOptimizer}. So the sequence starts at the largest id plus 50, and the first
 * block starts right after the existing ids.
 * <p>
 * The id column gets no default from the sequence, because a row inserted with {@code nextval} as its id would take an
 * id from a block that Hibernate uses. Only Hibernate inserts history.
 */
@SuppressWarnings("unused")
public class V3__history_sequence extends BaseJavaMigration {

    /**
     * Must match {@code allocationSize} of {@code HistoryEntity}, otherwise Hibernate fails on start.
     */
    private static final int INCREMENT = 50;

    @Override
    public void migrate(Context context) throws SQLException {
        try (var statement = context.getConnection().createStatement()) {
            long maxId;
            try (var result = statement.executeQuery("SELECT COALESCE(MAX(ID), 0) FROM HISTORY_ENTITY")) {
                result.next();
                maxId = result.getLong(1);
            }

            statement.execute("ALTER TABLE HISTORY_ENTITY ALTER COLUMN ID DROP IDENTITY");
            statement.execute("CREATE SEQUENCE HISTORY_ENTITY_SEQ START WITH %d INCREMENT BY %d"
                                  .formatted(maxId + INCREMENT, INCREMENT));
        }
    }

}