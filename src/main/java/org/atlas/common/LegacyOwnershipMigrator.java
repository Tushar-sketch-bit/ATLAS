package org.atlas.common;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Idempotent pre-Hibernate migration that upgrades single-user ATLAS databases
 * to multi-user ownership without deleting existing data:
 * 1. Adds nullable user_id column if missing on ngo_profile, answer, action_item.
 * 2. Assigns any existing rows with NULL user_id to the earliest existing app_user.
 * 3. Drops legacy single-column UNIQUE constraints on answer(question_id) and action_item(area)
 *    so Hibernate ddl-auto=update can create composite (user_id, ...) unique constraints.
 * 4. Marks user_id NOT NULL once no NULL rows remain.
 */
@Configuration
public class LegacyOwnershipMigrator {

    private static final Logger log = LoggerFactory.getLogger(LegacyOwnershipMigrator.class);

    @Bean
    public static BeanFactoryPostProcessor entityManagerDependsOnOwnershipMigration() {
        return (ConfigurableListableBeanFactory beanFactory) -> {
            if (beanFactory.containsBeanDefinition("entityManagerFactory")) {
                String[] deps = beanFactory.getBeanDefinition("entityManagerFactory").getDependsOn();
                List<String> updated = new ArrayList<>();
                if (deps != null) {
                    for (String dep : deps) {
                        updated.add(dep);
                    }
                }
                updated.add("ownershipMigrationRunner");
                beanFactory.getBeanDefinition("entityManagerFactory")
                        .setDependsOn(updated.toArray(new String[0]));
            }
        };
    }

    @Bean(name = "ownershipMigrationRunner")
    public OwnershipMigrationRunner ownershipMigrationRunner(DataSource dataSource) {
        return new OwnershipMigrationRunner(dataSource);
    }

    public static class OwnershipMigrationRunner {

        public OwnershipMigrationRunner(DataSource dataSource) {
            migrate(dataSource);
        }

        private void migrate(DataSource dataSource) {
            try (Connection conn = dataSource.getConnection()) {
                boolean prevAutoCommit = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try {
                    if (!tableExists(conn, "app_user")) {
                        conn.commit();
                        return;
                    }

                    // PostgreSQL deployments already ship with the multi-user schema; avoid unnecessary DDL checks.
                    String product = conn.getMetaData().getDatabaseProductName();
                    if (product != null && product.toLowerCase(Locale.ROOT).contains("postgres")
                            && columnExists(conn, "ngo_profile", "user_id")
                            && columnExists(conn, "answer", "user_id")
                            && columnExists(conn, "action_item", "user_id")) {
                        conn.commit();
                        return;
                    }

                    Long ownerId = findEarliestUserId(conn);
                    boolean migratedAny = false;
                    migratedAny |= migrateTable(conn, "ngo_profile", ownerId, null);
                    migratedAny |= migrateTable(conn, "answer", ownerId, "question_id");
                    migratedAny |= migrateTable(conn, "action_item", ownerId, "area");

                    conn.commit();
                    if (migratedAny) {
                        log.info("Legacy single-user database migrated to multi-user ownership.");
                    }
                } catch (SQLException ex) {
                    conn.rollback();
                    throw ex;
                } finally {
                    conn.setAutoCommit(prevAutoCommit);
                }
            } catch (SQLException ex) {
                throw new IllegalStateException("Failed to migrate database schema for multi-user ownership.", ex);
            }
        }

        private boolean migrateTable(Connection conn,
                                     String table,
                                     Long earliestUserId,
                                     String legacyUniqueColumn) throws SQLException {
            if (!tableExists(conn, table)) {
                return false;
            }
            boolean changed = false;

            if (!columnExists(conn, table, "user_id")) {
                try (Statement st = conn.createStatement()) {
                    st.execute("ALTER TABLE " + table + " ADD COLUMN user_id BIGINT");
                }
                changed = true;
            }

            long nullOwners = countNullOwners(conn, table);
            if (nullOwners > 0 && earliestUserId != null) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE " + table + " SET user_id = ? WHERE user_id IS NULL")) {
                    ps.setLong(1, earliestUserId);
                    int updated = ps.executeUpdate();
                    if (updated > 0) {
                        log.info("Assigned {} existing row(s) in '{}' to legacy owner account.", updated, table);
                        changed = true;
                    }
                }
                nullOwners = countNullOwners(conn, table);
            }

            if (legacyUniqueColumn != null) {
                for (String constraintName : findSingleColumnUniqueConstraints(conn, table, legacyUniqueColumn)) {
                    try (Statement st = conn.createStatement()) {
                        st.execute("ALTER TABLE " + table + " DROP CONSTRAINT \"" + constraintName + "\"");
                    }
                    log.info("Dropped legacy single-column unique constraint on '{}({})'.", table, legacyUniqueColumn);
                    changed = true;
                }
            }

            if (nullOwners == 0) {
                if (isColumnNullable(conn, table, "user_id")) {
                    try (Statement st = conn.createStatement()) {
                        st.execute("ALTER TABLE " + table + " ALTER COLUMN user_id SET NOT NULL");
                    }
                    changed = true;
                }
            } else {
                log.warn("Table '{}' still has rows without an owner because no user account exists yet.", table);
            }

            return changed;
        }

        private Long findEarliestUserId(Connection conn) throws SQLException {
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT id FROM app_user ORDER BY id ASC LIMIT 1")) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }

        private long countNullOwners(Connection conn, String table) throws SQLException {
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table + " WHERE user_id IS NULL")) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }

        private boolean tableExists(Connection conn, String table) throws SQLException {
            DatabaseMetaData meta = conn.getMetaData();
            return hasResult(meta.getTables(null, null, table, new String[] {"TABLE"}))
                    || hasResult(meta.getTables(null, null, table.toUpperCase(Locale.ROOT), new String[] {"TABLE"}));
        }

        private boolean columnExists(Connection conn, String table, String column) throws SQLException {
            DatabaseMetaData meta = conn.getMetaData();
            return hasResult(meta.getColumns(null, null, table, column))
                    || hasResult(meta.getColumns(null, null, table.toUpperCase(Locale.ROOT), column.toUpperCase(Locale.ROOT)));
        }

        private boolean isColumnNullable(Connection conn, String table, String column) throws SQLException {
            DatabaseMetaData meta = conn.getMetaData();
            for (String[] pair : new String[][] {
                    {table, column},
                    {table.toUpperCase(Locale.ROOT), column.toUpperCase(Locale.ROOT)}
            }) {
                try (ResultSet rs = meta.getColumns(null, null, pair[0], pair[1])) {
                    if (rs.next()) {
                        return rs.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls;
                    }
                }
            }
            return true;
        }

        private List<String> findSingleColumnUniqueConstraints(Connection conn,
                                                               String table,
                                                               String targetColumn) throws SQLException {
            List<String> toDrop = new ArrayList<>();
            String sql = """
                    SELECT tc.CONSTRAINT_NAME, kcu.COLUMN_NAME
                    FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
                    JOIN INFORMATION_SCHEMA.KEY_COLUMN_USAGE kcu
                      ON tc.CONSTRAINT_NAME = kcu.CONSTRAINT_NAME
                     AND tc.TABLE_SCHEMA = kcu.TABLE_SCHEMA
                     AND tc.TABLE_NAME = kcu.TABLE_NAME
                    WHERE UPPER(tc.TABLE_NAME) = ?
                      AND tc.CONSTRAINT_TYPE = 'UNIQUE'
                    """;
            java.util.Map<String, List<String>> colsByConstraint = new java.util.LinkedHashMap<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, table.toUpperCase(Locale.ROOT));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String name = rs.getString("CONSTRAINT_NAME");
                        String col = rs.getString("COLUMN_NAME");
                        colsByConstraint.computeIfAbsent(name, k -> new ArrayList<>())
                                .add(col == null ? "" : col.toLowerCase(Locale.ROOT));
                    }
                }
            }
            for (var entry : colsByConstraint.entrySet()) {
                List<String> cols = entry.getValue();
                if (cols.size() == 1 && targetColumn.toLowerCase(Locale.ROOT).equals(cols.get(0))) {
                    toDrop.add(entry.getKey());
                }
            }
            return toDrop;
        }

        private boolean hasResult(ResultSet rs) throws SQLException {
            try (rs) {
                return rs.next();
            }
        }
    }
}
