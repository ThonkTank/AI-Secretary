package de.thonktank.autosecretary;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.database.sqlite.SQLiteDatabase;

import androidx.test.platform.app.InstrumentationRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;

/** Exercise the release runner's database checks against isolated SQLite databases. */
public final class UpgradeExpectationInstrumentationTest {
    @Test public void installedDatabaseWithUnexpectedVersionIsRejected() throws Exception {
        int expected = DatabaseContract.VERSION;
        int installed = expected + 1;
        File path = File.createTempFile("upgrade-version", ".db",
                InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir());
        try {
            try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(path, null)) {
                db.setVersion(installed);
            }
            AssertionError wrongVersion = assertThrows(AssertionError.class,
                    () -> UpgradePersistenceProbe.awaitDatabaseVersion(
                            path, expected, SQLiteDatabase.OPEN_READONLY, "product"));
            assertTrue(wrongVersion.getMessage().contains("Unexpected future database version " + installed));
        } finally {
            SQLiteDatabase.deleteDatabase(path);
        }
    }

    @Test public void absenceRejectsExistingRowsAndPreservesValueChecks() throws Exception {
        try (SQLiteDatabase db = SQLiteDatabase.create(null)) {
            db.execSQL("CREATE TABLE snapshots(id TEXT, note TEXT)");
            db.execSQL("INSERT INTO snapshots VALUES ('kept', NULL), ('duplicate', 'a'), ('duplicate', 'b')");
            verify(db, "{table:'snapshots',where:{id:'missing'},absent:true}");
            verify(db, "{table:'snapshots',where:{id:'kept'},values:{note:null}}");
            rejected(db, "{table:'snapshots',where:{id:'kept'},absent:true}");
            rejected(db, "{table:'snapshots',where:{note:null},absent:true}");
            rejected(db, "{table:'snapshots',where:{id:'missing'},values:{note:null}}");
            rejected(db, "{table:'snapshots',where:{id:'kept'},values:{note:'changed'}}");
            rejected(db, "{table:'snapshots',where:{id:'duplicate'},values:{note:'a'}}");
        }
    }

    @Test public void malformedExpectationsCannotSkipVerification() throws Exception {
        try (SQLiteDatabase db = SQLiteDatabase.create(null)) {
            db.execSQL("CREATE TABLE snapshots(id TEXT, note TEXT)");
            for (String entry : new String[]{
                    "{table:'snapshots',where:{id:'missing'},absent:false}",
                    "{table:'snapshots',where:{id:'missing'},absent:'true'}",
                    "{table:'snapshots',where:{id:'missing'},absent:1}",
                    "{table:'snapshots',where:{},absent:true}",
                    "{table:'snapshots',where:{id:'missing'},absent:true,values:{note:null}}",
                    "{table:'snapshots',where:{id:'missing'},absent:true,unknown:true}",
                    "{table:'snapshots',where:{id:'missing'}}",
                    "{table:'snapshots',where:{id:'missing'},values:{}}"
            }) rejected(db, entry);
        }
    }

    private static void verify(SQLiteDatabase db, String expectation) throws Exception {
        UpgradePersistenceProbe.verifyRows(db, new JSONObject().put("id", "isolated-contract")
                .put("expectedTarget", new JSONArray().put(new JSONObject(expectation))));
    }

    private static void rejected(SQLiteDatabase db, String expectation) {
        assertThrows(AssertionError.class, () -> verify(db, expectation));
    }
}
