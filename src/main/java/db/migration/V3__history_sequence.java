package db.migration;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.zip.CRC32;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Replaces the identity of history ids with a sequence. With identity, the database assigns the id on insert, so
 * Hibernate inserts each record at once to read its id, and cannot batch inserts. With a sequence, Hibernate takes ids
 * in advance, 50 per database call, and inserts records in JDBC batches on flush.
 * <p>
 * This migration is done via Java only to support both PostgreSQL and H2. Without H2 the migration would be a regular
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
    private static final String MAX_ID = "SELECT COALESCE(MAX(ID), 0) FROM HISTORY_ENTITY";
    private static final String DROP_IDENTITY = "ALTER TABLE HISTORY_ENTITY ALTER COLUMN ID DROP IDENTITY";
    private static final String CREATE_SEQUENCE = "CREATE SEQUENCE HISTORY_ENTITY_SEQ START WITH %d INCREMENT BY %d";

    @Override
    public void migrate(Context context) throws SQLException {
        try (var statement = context.getConnection().createStatement()) {
            long maxId;
            try (var result = statement.executeQuery(MAX_ID)) {
                result.next();
                maxId = result.getLong(1);
            }

            statement.execute(DROP_IDENTITY);
            statement.execute(CREATE_SEQUENCE.formatted(maxId + INCREMENT, INCREMENT));
        }
    }

    /**
     * Flyway saves the checksum when it applies a migration, and checks on each start that it is the same, to catch a
     * migration changed after it was applied. Java migrations have no checksum by default, so such a change is not
     * caught.
     * <p>
     * The checksum is computed from the statements and the increment, not from the class file, because the class file
     * changes when only comments change, or with another compiler. So a change of the code around the statements is
     * not caught, e.g. of how the start value is computed.
     */
    @Override
    public Integer getChecksum() {
        var crc = new CRC32();
        crc.update(String.join("\n", MAX_ID, DROP_IDENTITY, CREATE_SEQUENCE, String.valueOf(INCREMENT))
                       .getBytes(StandardCharsets.UTF_8));

        return (int) crc.getValue(); // long represents uint, so no data loss
    }

}