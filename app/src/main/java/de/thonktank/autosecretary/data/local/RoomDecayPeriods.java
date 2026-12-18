package de.thonktank.autosecretary.data.local;

import android.database.Cursor;

import androidx.sqlite.db.SimpleSQLiteQuery;

import de.thonktank.autosecretary.domain.model.ComboDecayPeriod;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/** Read the (ownerId, eventOn) index in requested ranges. Only gaps leave the adapter. */
final class RoomDecayPeriods {
    private static final int BATCH = RoomIdQueries.LIMIT / 3;

    static List<ComboDecayPeriod> pending(TodayDao dao, List<ComboDecayPeriod> periods) {
        List<ComboDecayPeriod> result = new ArrayList<>();
        for (int start = 0; start < periods.size(); start += BATCH) {
            List<ComboDecayPeriod> batch = periods.subList(start, Math.min(start + BATCH, periods.size()));
            try (Cursor rows = dao.decayReceipts(query(batch))) {
                boolean more = rows.moveToFirst();
                for (int i = 0; i < batch.size(); i++) {
                    ComboDecayPeriod period = batch.get(i);
                    LocalDate next = period.first;
                    while (more && rows.getInt(0) == i) {
                        LocalDate receipt = LocalDate.parse(rows.getString(1));
                        if (next.isBefore(receipt))
                            result.add(new ComboDecayPeriod(period.ownerId, next, receipt.minusDays(1)));
                        next = receipt.plusDays(1);
                        more = rows.moveToNext();
                    }
                    if (!next.isAfter(period.last))
                        result.add(new ComboDecayPeriod(period.ownerId, next, period.last));
                }
            }
        }
        return result;
    }

    private static SimpleSQLiteQuery query(List<ComboDecayPeriod> batch) {
        StringJoiner values = new StringJoiner(",");
        List<String> args = new ArrayList<>();
        for (int i = 0; i < batch.size(); i++) {
            ComboDecayPeriod period = batch.get(i);
            values.add("(" + i + ",?,?,?)");
            args.add(period.ownerId);
            args.add(period.first.toString());
            args.add(period.last.toString());
        }
        return new SimpleSQLiteQuery("WITH requested(pos,owner,lo,hi) AS (VALUES " + values + ") "
                + "SELECT pos, eventOn FROM requested CROSS JOIN combo_decay_events "
                + "WHERE ownerId=owner AND eventOn BETWEEN lo AND hi ORDER BY pos,eventOn", args.toArray());
    }
}
