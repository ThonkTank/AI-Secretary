package de.thonktank.autosecretary;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Product-upgrade assertions shared by the ordinary JUnit test and the release-safe runner. */
final class UpgradePersistenceProbe {
    private static final String DATABASE = "auto_secretary.db";
    private static final long DATABASE_READY_TIMEOUT_MILLIS = 15_000L;
    private static final String PROBE_PREFERENCES = "upgrade_e2e_probe";
    private static final String PREVIOUS_VERSION = "previous_version";
    private static final String PREVIOUS_DATABASE_VERSION = "previous_database_version";
    private static final String EXPECTED_LAST_CHECK = "expected_last_check";
    private static final String SELECTED_FIXTURE_ID = "selected_fixture_id";
    private static final long SEEDED_POSTPONED_CODE = 987_654L;
    private static final long SEEDED_POSTPONED_AT = 123_450_000L;
    private static final Pattern FIXTURE_ID = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final Pattern SQL_IDENTIFIER = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");

    private UpgradePersistenceProbe() {}

    static void seed(Context targetContext, Context testContext,
                     Instrumentation instrumentation, String fixtureId) throws Exception {
        long previousVersion = installedVersion(targetContext);
        long expectedLastCheck = System.currentTimeMillis();
        JSONObject fixture = fixture(testContext, fixtureId);
        JSONObject source = fixture.getJSONObject("source");
        int sourceDatabaseVersion = source.getInt("databaseVersion");
        equal(source.getLong("versionCode"), previousVersion,
                "Installed source version differs from fixture " + fixtureId);
        equal(source.getString("packageName"), targetContext.getPackageName(),
                "Installed source package differs from fixture " + fixtureId);
        check(targetContext.getSharedPreferences("forest_updates", Context.MODE_PRIVATE).edit()
                .putLong("last_update_check", expectedLastCheck)
                .putLong("postponed_update_code", SEEDED_POSTPONED_CODE)
                .putLong("postponed_update_at", SEEDED_POSTPONED_AT)
                .commit(), "Could not prepare dedicated update preferences");

        Activity activity = startMainActivity(targetContext, instrumentation);
        try (SQLiteDatabase database = awaitDatabaseVersion(targetContext.getDatabasePath(DATABASE),
                sourceDatabaseVersion, SQLiteDatabase.OPEN_READWRITE, "previous app")) {
            equal(sourceDatabaseVersion, database.getVersion(),
                    "The rolling fixture must run against its declared source schema");
            database.beginTransaction();
            try {
                seedFixture(database, fixture);
                database.setTransactionSuccessful();
            } finally {
                database.endTransaction();
            }
        } finally {
            finish(activity, instrumentation);
        }

        check(targetContext.getSharedPreferences("forest_ui", Context.MODE_PRIVATE).edit()
                .putString("theme_mode", "DARK")
                .putString("calendar_policy", "GOOGLE_ONLY")
                .commit(), "Could not seed display preferences");
        check(targetContext.getSharedPreferences("forest_updates", Context.MODE_PRIVATE).edit()
                .putLong("last_update_check", expectedLastCheck)
                .putLong("postponed_update_code", SEEDED_POSTPONED_CODE)
                .putLong("postponed_update_at", SEEDED_POSTPONED_AT)
                .commit(), "Could not seed dedicated update preferences");
        check(targetContext.getSharedPreferences(PROBE_PREFERENCES, Context.MODE_PRIVATE).edit()
                .putLong(PREVIOUS_VERSION, previousVersion)
                .putInt(PREVIOUS_DATABASE_VERSION, sourceDatabaseVersion)
                .putLong(EXPECTED_LAST_CHECK, expectedLastCheck)
                .putString(SELECTED_FIXTURE_ID, fixtureId)
                .commit(), "Could not seed the previous-version marker");
    }

    static void verify(Context context, Context testContext,
                       Instrumentation instrumentation, String fixtureId) throws Exception {
        SharedPreferences probe = context.getSharedPreferences(
                PROBE_PREFERENCES, Context.MODE_PRIVATE);
        long previousVersion = probe.getLong(PREVIOUS_VERSION, -1L);
        check(previousVersion > 0L, "The previous-version marker is missing");
        long expectedLastCheck = probe.getLong(EXPECTED_LAST_CHECK, -1L);
        check(expectedLastCheck > 0L, "The update-check marker is missing");
        int previousDatabaseVersion = probe.getInt(PREVIOUS_DATABASE_VERSION, -1);
        check(previousDatabaseVersion > 0, "The previous database version is missing");
        equal(fixtureId, probe.getString(SELECTED_FIXTURE_ID, ""),
                "Seed and verify fixture IDs differ");
        JSONObject fixture = fixture(testContext, fixtureId);
        int targetDatabaseVersion = fixture.getInt("targetDatabaseVersion");
        equal(fixture.getJSONObject("source").getInt("databaseVersion"), previousDatabaseVersion,
                "Source schema marker differs from pinned fixture");
        equal(fixture.getJSONObject("source").getLong("versionCode"), previousVersion,
                "Source version marker differs from pinned fixture");
        check(targetDatabaseVersion >= previousDatabaseVersion,
                "The fixture target violates its declared upgrade contract");
        check(installedVersion(context) > previousVersion,
                "adb install -r did not install a newer version");
        Activity activity = startMainActivity(context, instrumentation);
        try {
            try (SQLiteDatabase database = awaitDatabaseVersion(context.getDatabasePath(DATABASE),
                    targetDatabaseVersion, SQLiteDatabase.OPEN_READONLY, "product")) {
                long deadline = SystemClock.uptimeMillis() + DATABASE_READY_TIMEOUT_MILLIS;
                while (DatabaseUtils.longForQuery(database,
                        "SELECT COUNT(*) FROM timer_sessions WHERE id='diagnostic-timer'", null) != 0
                        && SystemClock.uptimeMillis() < deadline) Thread.sleep(50);
                verifyRows(database, fixture);
            }
            verifyPreferencesAfterActivityStart(context, expectedLastCheck);
        } finally {
            finish(activity, instrumentation);
        }
    }

    /** Cross the wait and task resumption using real startup and a delivered widget command. */
    static void resume(Context context, Context testContext, Instrumentation instrumentation,
                       String fixtureId, boolean retry) throws Exception {
        JSONObject fixture = fixture(testContext, fixtureId);
        SharedPreferences evidence = context.getSharedPreferences(PROBE_PREFERENCES, Context.MODE_PRIVATE);
        equal(fixtureId, evidence.getString(SELECTED_FIXTURE_ID, ""));
        Activity activity = startMainActivity(context, instrumentation);
        try (SQLiteDatabase database = awaitDatabaseVersion(context.getDatabasePath(DATABASE),
                fixture.getInt("targetDatabaseVersion"), SQLiteDatabase.OPEN_READONLY, "candidate")) {
            String offers = " FROM occurrences o JOIN occurrence_steps s ON s.occurrenceId=o.id "
                    + "WHERE o.flowRunId='upgrade-run' AND o.state='OPEN'";
            long deadline = SystemClock.uptimeMillis() + DATABASE_READY_TIMEOUT_MILLIS;
            while (DatabaseUtils.longForQuery(database, "SELECT count(*)" + offers, null) < 2
                    && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50);
            equal(2L, DatabaseUtils.longForQuery(database, "SELECT count(*)" + offers, null));
            StringBuilder branchIds = new StringBuilder();
            for (String id : new String[]{"hang-run-step", "clean-run-step"}) {
                branchIds.append(DatabaseUtils.stringForQuery(database,
                        "SELECT o.id || '/' || s.id" + offers + " AND s.flowRunStepId=?", new String[]{id}))
                        .append(';');
            }
            equal("RELEASED", DatabaseUtils.stringForQuery(database,
                    "SELECT state FROM flow_run_resources WHERE id='upgrade-held' AND runId='upgrade-run'", null));
            equal(retry ? "COMPLETED" : "OPEN", DatabaseUtils.stringForQuery(database,
                    "SELECT state FROM occurrences WHERE id='upgrade-deferred' AND taskId='upgrade-deferred-task'", null));
            sendCompletion(context);
            equal("COMPLETED", DatabaseUtils.stringForQuery(database,
                    "SELECT o.state FROM occurrences o JOIN occurrence_steps s ON s.occurrenceId=o.id "
                    + "WHERE o.id='upgrade-deferred' AND s.id='upgrade-deferred-step' AND s.done=1", null));
            equal(0L, DatabaseUtils.longForQuery(database,
                    "SELECT COUNT(*) FROM timer_sessions WHERE id='upgrade-paused-timer'", null));
            String ledger = DatabaseUtils.stringForQuery(database,
                    "SELECT group_concat(id || '/' || xpDelta) FROM (SELECT id,xpDelta FROM reward_bookings "
                    + "WHERE effectiveOccurrenceId='upgrade-deferred' ORDER BY id)", null);
            check(ledger != null && !ledger.isEmpty(), "Resumed occurrence has no reward bookings");
            if (retry) {
                equal(evidence.getString("resumedBranches", null), branchIds.toString());
                equal(evidence.getString("resumedLedger", null), ledger);
            } else {
                check(evidence.edit().putString("resumedBranches", branchIds.toString())
                        .putString("resumedLedger", ledger).commit(), "Could not retain first continuation");
            }
        } finally {
            finish(activity, instrumentation);
        }
    }

    private static void sendCompletion(Context context) throws InterruptedException {
        Intent complete = new Intent("de.thonktank.autosecretary.COMPLETE")
                .setClassName(context.getPackageName(), "de.thonktank.autosecretary.TaskActionReceiver")
                .putExtra("occurrence_id", "upgrade-deferred");
        CountDownLatch delivered = new CountDownLatch(1);
        context.sendOrderedBroadcast(complete, null, new BroadcastReceiver() {
            @Override public void onReceive(Context ignored, Intent intent) { delivered.countDown(); }
        }, null, 0, null, null);
        check(delivered.await(10, TimeUnit.SECONDS), "Widget completion was not delivered");
    }

    private static Activity startMainActivity(Context context,
                                              Instrumentation instrumentation) {
        Intent launch = new Intent()
                .setClassName(context.getPackageName(), context.getPackageName() + ".MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity = instrumentation.startActivitySync(launch);
        notNull(activity);
        equal(context.getPackageName() + ".MainActivity", activity.getClass().getName());
        instrumentation.waitForIdleSync();
        return activity;
    }

    private static void finish(Activity activity, Instrumentation instrumentation) {
        instrumentation.runOnMainSync(activity::finish);
        instrumentation.waitForIdleSync();
    }

    static SQLiteDatabase awaitDatabaseVersion(File path, int expectedVersion, int openFlags,
                                                String owner) throws InterruptedException {
        long deadline = SystemClock.uptimeMillis() + DATABASE_READY_TIMEOUT_MILLIS;
        int observedVersion = -1;
        RuntimeException lastFailure = null;
        while (SystemClock.uptimeMillis() < deadline) {
            try {
                SQLiteDatabase database = SQLiteDatabase.openDatabase(
                        path.getAbsolutePath(), null, openFlags);
                observedVersion = database.getVersion();
                if (observedVersion == expectedVersion) return database;
                database.close();
                if (observedVersion > expectedVersion) {
                    throw new AssertionError("Unexpected future database version "
                            + observedVersion);
                }
            } catch (RuntimeException failure) {
                lastFailure = failure;
            }
            Thread.sleep(100L);
        }
        AssertionError timeout = new AssertionError("The " + owner
                + " did not open its database at version " + expectedVersion
                + "; last observed version was " + observedVersion);
        if (lastFailure != null) timeout.initCause(lastFailure);
        throw timeout;
    }

    static void verifyRows(SQLiteDatabase database, JSONObject fixture) throws Exception {
        JSONArray expectations = fixture.getJSONArray("expectedTarget");
        for (int index = 0; index < expectations.length(); index++) {
            JSONObject expectation = expectations.getJSONObject(index);
            boolean absent = expectation.has("absent");
            check(expectation.length() == 3 && expectation.has("table") && expectation.has("where")
                    && (absent ? !expectation.has("values") && Boolean.TRUE.equals(expectation.get("absent"))
                    : expectation.has("values")), "Invalid target expectation: " + expectation);
            String table = identifier(expectation.getString("table"));
            JSONObject where = expectation.getJSONObject("where");
            check(where.length() > 0, "Target selector is empty");
            JSONObject values = absent ? null : expectation.getJSONObject("values");
            check(absent || values.length() > 0, "Target values are empty");
            String[] columns = absent ? null : keys(values);
            List<String> clauses = new ArrayList<>();
            List<String> arguments = new ArrayList<>();
            for (Iterator<String> names = where.keys(); names.hasNext();) {
                String column = identifier(names.next());
                Object value = where.get(column);
                if (value == JSONObject.NULL) {
                    clauses.add(column + " IS NULL");
                } else {
                    clauses.add(column + " = ?");
                    arguments.add(String.valueOf(value));
                }
            }
            Cursor row = database.query(table, columns, String.join(" AND ", clauses),
                    arguments.toArray(new String[0]), null, null, null);
            try {
                if (absent) {
                    equal(0L, (long) row.getCount(), "Expected no " + table + " row for " + where);
                    continue;
                }
                if (row.getCount() != 1 || !row.moveToFirst()) {
                    throw new AssertionError("Expected exactly one " + table
                            + " row for fixture " + fixture.getString("id")
                            + ", found " + row.getCount());
                }
                for (String column : columns) {
                    Object expected = values.get(column);
                    int position = row.getColumnIndexOrThrow(column);
                    String detail = table + " " + where + "." + column + " differs: expected="
                            + expected + ", actual=" + (row.isNull(position) ? "NULL" : row.getString(position));
                    if (expected == JSONObject.NULL) {
                        check(row.isNull(position), detail);
                    } else if (expected instanceof Number) {
                        equal(((Number) expected).longValue(), row.getLong(position),
                                detail);
                    } else if (expected instanceof Boolean) {
                        equal((Boolean) expected ? 1L : 0L, row.getLong(position),
                                detail);
                    } else {
                        equal(expected, row.getString(position),
                                detail);
                    }
                }
            } finally {
                row.close();
            }
        }
    }

    private static void verifyPreferencesAfterActivityStart(Context context,
                                                            long expectedLastCheck) {
        SharedPreferences ui = context.getSharedPreferences("forest_ui", Context.MODE_PRIVATE);
        equal("DARK", ui.getString("theme_mode", ""));
        equal("GOOGLE_ONLY", ui.getString("calendar_policy", ""));
        SharedPreferences updates = context.getSharedPreferences(
                "forest_updates", Context.MODE_PRIVATE);
        equal(expectedLastCheck, updates.getLong("last_update_check", -1L));
        equal(SEEDED_POSTPONED_CODE, updates.getLong("postponed_update_code", -1L));
        equal(SEEDED_POSTPONED_AT, updates.getLong("postponed_update_at", -1L));
    }

    @SuppressWarnings("deprecation")
    private static long installedVersion(Context context) throws Exception {
        PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        // Product version codes are deliberately within the legacy 32-bit field on every
        // supported release. Reading it directly keeps this API-26 probe free of support code.
        return info.versionCode;
    }

    private static void seedFixture(SQLiteDatabase database, JSONObject fixture) throws Exception {
        JSONArray seed = fixture.getJSONArray("seed");
        for (int entryIndex = 0; entryIndex < seed.length(); entryIndex++) {
            JSONObject entry = seed.getJSONObject(entryIndex);
            String table = identifier(entry.getString("table"));
            int conflict = "REPLACE".equals(entry.getString("conflict"))
                    ? SQLiteDatabase.CONFLICT_REPLACE : SQLiteDatabase.CONFLICT_ABORT;
            JSONArray rows = entry.getJSONArray("rows");
            for (int rowIndex = 0; rowIndex < rows.length(); rowIndex++) {
                insert(database, table, values(rows.getJSONObject(rowIndex)), conflict);
            }
        }
    }

    private static void insert(SQLiteDatabase database, String table,
                               ContentValues values, int conflict) {
        long row = database.insertWithOnConflict(table, null, values, conflict);
        if (row == -1L) throw new AssertionError("Could not seed fixture table " + table);
    }

    private static JSONObject fixture(Context testContext, String fixtureId) throws Exception {
        check(fixtureId != null && FIXTURE_ID.matcher(fixtureId).matches(),
                "Missing or invalid upgrade fixture ID");
        try (InputStream stream = testContext.getAssets().open(fixtureId + ".json")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = stream.read(buffer)) != -1) bytes.write(buffer, 0, count);
            JSONObject fixture = new JSONObject(bytes.toString(StandardCharsets.UTF_8.name()));
            equal(fixtureId, fixture.getString("id"), "Loaded upgrade fixture ID differs");
            check(currentSmoke(fixture),
                    "Unsupported upgrade fixture contract");
            int sourceSchema = fixture.getJSONObject("source").getInt("databaseVersion");
            int targetSchema = fixture.getInt("targetDatabaseVersion");
            check(targetSchema >= sourceSchema,
                    "Unsupported source/target schema pair");
            return fixture;
        }
    }

    private static boolean currentSmoke(JSONObject fixture) {
        return fixture.optInt("contractVersion") == 2
                && "current-smoke".equals(fixture.optString("kind"))
                && ("current-production".equals(fixture.optString("id"))
                    || "baseline-production".equals(fixture.optString("id")));
    }

    private static String[] keys(JSONObject object) {
        List<String> result = new ArrayList<>();
        object.keys().forEachRemaining(key -> result.add(identifier(key)));
        return result.toArray(new String[0]);
    }

    private static String identifier(String value) {
        check(value != null && SQL_IDENTIFIER.matcher(value).matches(),
                "Invalid SQL identifier in upgrade fixture: " + value);
        return value;
    }

    private static ContentValues values(JSONObject source) throws Exception {
        ContentValues result = new ContentValues();
        for (Iterator<String> keys = source.keys(); keys.hasNext();) {
            String key = identifier(keys.next());
            Object value = source.get(key);
            if (value == JSONObject.NULL) result.putNull(key);
            else if (value instanceof Integer) result.put(key, (Integer) value);
            else if (value instanceof Long) result.put(key, (Long) value);
            else if (value instanceof Boolean) result.put(key, (Boolean) value);
            else if (value instanceof String) result.put(key, (String) value);
            else throw new AssertionError("Unsupported fixture value for " + key);
        }
        return result;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void notNull(Object value) {
        if (value == null) throw new AssertionError("Expected a non-null value");
    }

    private static void equal(Object expected, Object actual) {
        equal(expected, actual, "Expected <" + expected + "> but was <" + actual + ">");
    }

    private static void equal(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message);
        }
    }
}
