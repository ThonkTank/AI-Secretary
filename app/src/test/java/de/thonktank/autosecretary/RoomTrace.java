package de.thonktank.autosecretary;

import androidx.room.RoomDatabase;
import androidx.sqlite.db.SimpleSQLiteQuery;

import de.thonktank.autosecretary.data.local.CatalogDao;
import de.thonktank.autosecretary.data.local.FlowOfferDao;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.regex.Matcher;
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
        // Only the statement prefix is relevant. Quoted tokens and comments must not supply a verb.
        private static final Pattern TOKEN = Pattern.compile(
                "(?s)--[^\\r\\n]*|/\\*.*?\\*/|'(?:''|[^'])*'|\"(?:\"\"|[^\"])*\"|`(?:``|[^`])*`|\\[[^]]*\\]|[\\p{L}\\p{N}_$]+|[^\\s]");

        public Statement {
            sql = sql.trim();
            // SQL NULL is a legitimate binding. Room may reuse its argument list.
            args = Collections.unmodifiableList(new ArrayList<>(args));
        }

        private static String nextToken(Matcher tokens) {
            while (tokens.find()) {
                String token = tokens.group();
                if (!token.startsWith("--") && !token.startsWith("/*")) return token;
            }
            return "";
        }

        /** Find the outer command, not the contents of a CTE, literal or comment. */
        private static String operation(Matcher tokens) {
            String verb = nextToken(tokens).toUpperCase(Locale.ROOT);
            if (!verb.equals("WITH")) return verb;
            int depth = 0;
            boolean body = false;
            for (String token; !(token = nextToken(tokens)).isEmpty();) {
                if (token.equals("(")) depth++;
                else if (token.equals(")")) { if (--depth == 0) body = true; }
                else if (depth == 0) {
                    if (token.equals(",")) body = false;
                    else if (body) {
                        verb = token.toUpperCase(Locale.ROOT);
                        if (switch (verb) {
                            case "SELECT", "VALUES", "INSERT", "REPLACE", "UPDATE", "DELETE" -> true;
                            default -> false;
                        }) return verb;
                    }
                }
            }
            return "";
        }

        public boolean isRead() {
            if (sql.contains("room_table_modification_log")) return false;
            String verb = operation(TOKEN.matcher(sql));
            return verb.equals("SELECT") || verb.equals("VALUES");
        }

        private String writeTarget() {
            var tokens = TOKEN.matcher(sql);
            String verb = operation(tokens);
            if (!switch (verb) {
                case "INSERT", "REPLACE", "UPDATE", "DELETE" -> true;
                default -> false;
            }) return null;
            String table = nextToken(tokens);
            if (table.equalsIgnoreCase("OR")) {
                nextToken(tokens);
                table = nextToken(tokens);
            }
            if (!verb.equals("UPDATE")) {
                if (!table.equalsIgnoreCase(verb.equals("DELETE") ? "FROM" : "INTO")) return null;
                table = nextToken(tokens);
            }
            if (nextToken(tokens).equals(".")) table = nextToken(tokens);
            if (table.isEmpty()) return null;
            char quote = table.charAt(0);
            if (quote == '[') return table.substring(1, table.length() - 1);
            if (quote == '"' || quote == '`' || quote == '\'') {
                String mark = String.valueOf(quote);
                return table.substring(1, table.length() - 1).replace(mark + mark, mark);
            }
            return table;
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
