package de.thonktank.autosecretary;

import android.Manifest;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.CalendarContract;

import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowContentResolver;

import java.util.ArrayList;
import java.util.List;

public final class RecordingCalendarProvider extends ContentProvider {
    final List<Object[]> rows = new ArrayList<>();
    private long nextEventId = 1;
    public int queries;
    String selection;
    String[] selectionArgs;
    public boolean returnNull;
    RuntimeException failure;
    Runnable afterSnapshot;

    public static RecordingCalendarProvider install(Context context) {
        RecordingCalendarProvider provider = new RecordingCalendarProvider();
        ProviderInfo info = new ProviderInfo();
        info.authority = CalendarContract.AUTHORITY;
        provider.attachInfo(context, info);
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, provider);
        ShadowApplication app = Shadow.extract(context);
        app.grantPermissions(Manifest.permission.READ_CALENDAR);
        return provider;
    }

    public void add(String title, long begin, boolean allDay) {
        rows.add(new Object[]{1L, nextEventId++, title, begin, allDay ? 1 : 0});
    }

    public void addWithoutIds(String title, long begin, boolean allDay) {
        rows.add(new Object[]{0L, 0L, title, begin, allDay ? 1 : 0});
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        queries++;
        this.selection = selection;
        this.selectionArgs = selectionArgs;
        RuntimeException capturedFailure = failure;
        boolean unavailable = returnNull;
        MatrixCursor cursor = new MatrixCursor(new String[]{CalendarContract.Instances.CALENDAR_ID,
                CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY});
        for (Object[] row : rows) cursor.addRow(row);
        Runnable pause = afterSnapshot;
        afterSnapshot = null;
        if (pause != null) pause.run();
        if (capturedFailure != null || unavailable) {
            cursor.close();
            if (capturedFailure != null) throw capturedFailure;
            return null;
        }
        return cursor;
    }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection,
                                String[] selectionArgs) { return 0; }
}
