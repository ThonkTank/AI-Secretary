package de.thonktank.autosecretary;

import androidx.room.RoomDatabase;
import androidx.sqlite.db.SimpleSQLiteQuery;

import de.thonktank.autosecretary.data.local.CatalogDao;
import de.thonktank.autosecretary.data.local.FlowOfferDao;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** Attach with Runnable::run so the callback sees the caller and the original bindings. */
public final class RoomTrace implements RoomDatabase.QueryCallback {
    // Room binds each occurrence of the date separately. Match the DAO, even when projections share a prefix.
    private static final String DASHBOARD = CatalogDao.DASHBOARD_EXTRAS.replace(":day", "?");
    private static final String SHEETS = FlowOfferDao.SHEET_TASKS.replace(":day", "?");

    public static boolean isDashboardCatalog(String sql) { return DASHBOARD.equalsIgnoreCase(sql); }
    public static boolean isSheetCatalog(String sql) { return SHEETS.equalsIgnoreCase(sql); }

    private final List<Statement> statements = new ArrayList<>();
    private final boolean allThreads;
    private Thread caller;

    private RoomTrace(boolean allThreads) { this.allThreads = allThreads; }

    /** Record one synchronous command at a time. Fixture setup and later verification stay out. */
    public static RoomTrace scoped() { return new RoomTrace(false); }

    /** Continuous recording, including background workers. Take a snapshot after the worker finishes. */
    public static RoomTrace allThreads() { return new RoomTrace(true); }

    @Override public synchronized void onQuery(String sql, List<?> args) {
        if (allThreads || caller == Thread.currentThread()) statements.add(new Statement(sql, args));
    }

    public <T> T measure(Supplier<T> command) {
        synchronized (this) {
            if (allThreads || caller != null) throw new IllegalStateException("Recording already active");
            clear();
            caller = Thread.currentThread();
        }
        try {
            return command.get();
        } finally {
            synchronized (this) { caller = null; }
        }
    }

    public void run(Runnable command) {
        measure(() -> { command.run(); return null; });
    }

    public synchronized void clear() { statements.clear(); }
    public synchronized List<Statement> snapshot() { return List.copyOf(statements); }

    public List<Statement> reads() {
        return snapshot().stream().filter(Statement::isRead).toList();
    }

    public List<Statement> writesTo(String table) {
        return snapshot().stream().filter(q -> table.equalsIgnoreCase(q.writeTarget())).toList();
    }

    public List<String> readSql() {
        return reads().stream().map(Statement::sql).toList();
    }

    public List<Integer> bindCounts(String prefix) {
        return snapshot().stream().filter(q -> q.sql.startsWith(prefix)).map(Statement::bindCount).toList();
    }

    public List<?> bindings(String prefix) {
        return snapshot().stream().filter(q -> q.sql.startsWith(prefix)).flatMap(q -> q.args.stream()).toList();
    }

    public record Statement(String sql, List<?> args) {
        // Room emits SELECT or WITH for reads. SQLite fixture CTEs also seed rows via INSERT ... SELECT.
        private static final Pattern WRITE = Pattern.compile(
                "(?i)\\b(?:(?:INSERT(?:\\s+OR\\s+\\w+)?|REPLACE)\\s+INTO|UPDATE(?:\\s+OR\\s+\\w+)?|DELETE\\s+FROM)\\s+`?(\\w+)");

        public Statement {
            sql = sql.trim();
            // SQL NULL is a legitimate binding. Room may reuse its argument list.
            args = Collections.unmodifiableList(new ArrayList<>(args));
        }

        public boolean isRead() {
            if (sql.contains("room_table_modification_log")) return false;
            return sql.regionMatches(true, 0, "SELECT", 0, 6)
                    || (sql.regionMatches(true, 0, "WITH", 0, 4) && writeTarget() == null);
        }

        // Match the DAO and fixture forms above, including a write following the final CTE.
        private String writeTarget() {
            var match = WRITE.matcher(sql);
            boolean found = sql.regionMatches(true, 0, "WITH", 0, 4) ? match.find() : match.lookingAt();
            return found ? match.group(1) : null;
        }

        public int bindCount() { return args.size(); }

        public SimpleSQLiteQuery query() { return new SimpleSQLiteQuery(sql, args.toArray()); }

        public List<String> plan(RoomDatabase database) {
            var result = new ArrayList<String>();
            var explain = new SimpleSQLiteQuery("EXPLAIN QUERY PLAN " + sql, args.toArray());
            try (var cursor = database.getOpenHelper().getReadableDatabase().query(explain)) {
                while (cursor.moveToNext()) result.add(cursor.getString(3));
            }
            return result;
        }
    }
}
