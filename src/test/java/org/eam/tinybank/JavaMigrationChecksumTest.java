package org.eam.tinybank;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.CoreMigrationType;
import org.junit.jupiter.api.Test;

/**
 * Checks that every Java migration has its own checksum, and that it is the one written down here. Flyway compares
 * checksums only with databases where the migration was applied, and test databases are always new, so a changed
 * migration passes all other tests.
 * <p>
 * A new Java migration fails here until its checksum is added. A changed migration fails too, so the change must be a
 * new migration instead.
 */
class JavaMigrationChecksumTest {

    /**
     * Checksums by migration version. {@code Map.of} does not take null, so a migration without a checksum can't be
     * added here.
     */
    private static final Map<String, Integer> CHECKSUMS = Map.of("3", -903620260);

    @Test
    void shouldKeepChecksumsOfJavaMigrations() {
        var flyway = Flyway.configure().dataSource("jdbc:h2:mem:checksums", "sa", "").load();
        var checksums = new HashMap<String, Integer>(); // not Collectors.toMap, because it fails on null
        for (var migration : flyway.info().all()) {
            if (migration.getType() == CoreMigrationType.JDBC) {
                checksums.put(migration.getVersion().getVersion(), migration.getChecksum());
            }
        }

        assertEquals(CHECKSUMS, checksums);
        assertEquals(CHECKSUMS.size(), Set.copyOf(CHECKSUMS.values()).size(), "Checksums must be different");
    }

}