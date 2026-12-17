package com.dailyciney.tools;

import java.sql.Blob;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * One-off move of everything in the PC's H2 database file into the Postgres database in DATABASE_URL (Neon), used
 * by move-to-neon.cmd. It runs before anything else at startup (Hibernate has created the tables by then), replaces
 * whatever the Postgres tables held, and then ends the program, so the normal startup work never runs.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnProperty(name = "dailyciney.copy.from-h2")
public class H2ToPostgresCopier implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(H2ToPostgresCopier.class);
    private static final int BATCH = 500;

    private final DataSource target;
    private final ConfigurableApplicationContext context;
    private final String h2Path;
    private final String makeAdmin;

    public H2ToPostgresCopier(DataSource target, ConfigurableApplicationContext context,
                              @Value("${dailyciney.copy.from-h2}") String h2Path,
                              @Value("${dailyciney.copy.make-admin:}") String makeAdmin) {
        this.target = target;
        this.context = context;
        this.h2Path = h2Path;
        this.makeAdmin = makeAdmin == null ? "" : makeAdmin.trim();
    }

    @Override
    public void run(ApplicationArguments args) {
        int code = 0;
        try {
            copy();
        } catch (Exception e) {
            log.error("Copying the database failed: {}", e.getMessage(), e);
            System.out.println();
            System.out.println("COPY FAILED: " + e.getMessage());
            code = 1;
        }
        int exit = code;
        System.exit(SpringApplication.exit(context, () -> exit));
    }

    void copy() throws Exception {
        try (Connection to = target.getConnection();
             Connection from = DriverManager.getConnection(
                     "jdbc:h2:file:" + h2Path + ";ACCESS_MODE_DATA=r;IFEXISTS=TRUE", "sa", "")) {
            String product = to.getMetaData().getDatabaseProductName();
            if (!product.toLowerCase(Locale.ROOT).contains("postgres")) {
                throw new IllegalStateException("The target database is " + product
                        + ", not Postgres. Set DATABASE_URL to the Neon connection string.");
            }
            System.out.println("Copying " + h2Path + " into " + to.getMetaData().getURL().replaceAll("\\?.*", ""));

            Map<String, List<String>> targetColumns = tables(to.getMetaData(), "public", false);
            Map<String, List<String>> sourceColumns = tables(from.getMetaData(), "PUBLIC", true);
            List<String> order = insertOrder(to.getMetaData(), targetColumns.keySet());

            to.setAutoCommit(false);
            try (Statement st = to.createStatement()) {
                st.execute("TRUNCATE TABLE " + String.join(", ", order) + " RESTART IDENTITY CASCADE");
            }
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (String table : order) {
                List<String> source = sourceColumns.get(table);
                if (source == null) {
                    counts.put(table, 0);
                    continue;
                }
                List<String> columns = new ArrayList<>(targetColumns.get(table));
                columns.retainAll(source);
                counts.put(table, copyTable(from, to, table, columns));
            }
            resetIdentities(to, order, targetColumns);
            String adminNote = makeAdmin(to);
            to.commit();

            System.out.println();
            System.out.println("Copied:");
            counts.forEach((t, n) -> System.out.printf("  %-20s %6d rows%n", t, n));
            if (adminNote != null) System.out.println(adminNote);
            System.out.println("COPY FINISHED");
        }
    }

    /** Table name (lower case) to its column names (lower case), for one schema. */
    private static Map<String, List<String>> tables(DatabaseMetaData md, String schema, boolean upper)
            throws Exception {
        Map<String, List<String>> out = new LinkedHashMap<>();
        try (ResultSet rs = md.getTables(null, schema, "%", new String[]{"TABLE", "BASE TABLE"})) {
            while (rs.next()) out.put(rs.getString("TABLE_NAME").toLowerCase(Locale.ROOT), new ArrayList<>());
        }
        for (Map.Entry<String, List<String>> e : out.entrySet()) {
            String name = upper ? e.getKey().toUpperCase(Locale.ROOT) : e.getKey();
            try (ResultSet rs = md.getColumns(null, schema, name, "%")) {
                while (rs.next()) e.getValue().add(rs.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    /** Tables ordered so every table comes after the tables its foreign keys point to. */
    private static List<String> insertOrder(DatabaseMetaData md, Set<String> tables) throws Exception {
        Map<String, Set<String>> deps = new LinkedHashMap<>();
        for (String t : tables) {
            Set<String> d = new LinkedHashSet<>();
            try (ResultSet rs = md.getImportedKeys(null, "public", t)) {
                while (rs.next()) {
                    String parent = rs.getString("PKTABLE_NAME").toLowerCase(Locale.ROOT);
                    if (!parent.equals(t) && tables.contains(parent)) d.add(parent);
                }
            }
            deps.put(t, d);
        }
        List<String> order = new ArrayList<>();
        Set<String> done = new LinkedHashSet<>();
        while (order.size() < tables.size()) {
            boolean progressed = false;
            for (String t : tables) {
                if (done.contains(t) || !done.containsAll(deps.get(t))) continue;
                order.add(t);
                done.add(t);
                progressed = true;
            }
            if (!progressed) throw new IllegalStateException("Foreign keys form a loop: " + deps);
        }
        return order;
    }

    private static int copyTable(Connection from, Connection to, String table, List<String> columns)
            throws Exception {
        if (columns.isEmpty()) return 0;
        String select = "SELECT " + String.join(", ", columns.stream().map(c -> "\"" + c.toUpperCase(Locale.ROOT) + "\"").toList())
                + " FROM \"" + table.toUpperCase(Locale.ROOT) + "\"";
        String insert = "INSERT INTO " + table + " (" + String.join(", ", columns.stream().map(c -> "\"" + c + "\"").toList())
                + ") VALUES (" + String.join(", ", columns.stream().map(c -> "?").toList()) + ")";
        int rows = 0;
        try (Statement read = from.createStatement();
             ResultSet rs = read.executeQuery(select);
             PreparedStatement write = to.prepareStatement(insert)) {
            int n = columns.size();
            while (rs.next()) {
                for (int i = 1; i <= n; i++) write.setObject(i, value(rs.getObject(i)));
                write.addBatch();
                if (++rows % BATCH == 0) write.executeBatch();
            }
            if (rows % BATCH != 0) write.executeBatch();
        }
        return rows;
    }

    private static Object value(Object v) throws Exception {
        if (v instanceof Clob clob) return clob.getSubString(1, (int) clob.length());
        if (v instanceof Blob blob) return blob.getBytes(1, (int) blob.length());
        if (v instanceof Byte b) return b.shortValue();
        return v;
    }

    /** After rows were inserted with their own ids, new rows must get ids above them. */
    private static void resetIdentities(Connection to, List<String> tables, Map<String, List<String>> columns)
            throws Exception {
        for (String t : tables) {
            if (!columns.getOrDefault(t, List.of()).contains("id")) continue;
            String seq = null;
            try (PreparedStatement ps = to.prepareStatement("SELECT pg_get_serial_sequence(?, 'id')")) {
                ps.setString(1, t);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) seq = rs.getString(1);
                }
            }
            if (seq == null) continue;
            try (Statement st = to.createStatement()) {
                st.execute("SELECT setval('" + seq + "', COALESCE((SELECT MAX(id) FROM " + t + "), 0) + 1, false)");
            }
        }
    }

    private String makeAdmin(Connection to) throws Exception {
        if (makeAdmin.isEmpty()) return null;
        try (PreparedStatement ps = to.prepareStatement(
                "UPDATE app_users SET site_admin = true WHERE lower(username) = lower(?)")) {
            ps.setString(1, makeAdmin.startsWith("@") ? makeAdmin.substring(1) : makeAdmin);
            int n = ps.executeUpdate();
            if (n > 0) return "Made " + makeAdmin + " an admin, so you can change data sources online.";
        }
        List<String> names = new ArrayList<>();
        try (Statement st = to.createStatement(); ResultSet rs = st.executeQuery("SELECT username FROM app_users ORDER BY id")) {
            while (rs.next()) names.add(rs.getString(1));
        }
        return "No member is called " + makeAdmin + ", so nobody was made an admin. Members: " + names;
    }
}
