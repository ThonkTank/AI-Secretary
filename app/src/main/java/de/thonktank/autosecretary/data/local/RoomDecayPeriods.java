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

    static List<ComboDecayPeriod> pending(RewardDao dao, List<ComboDecayPeriod> periods) {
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
                        next = LocalDate.parse(rows.getString(2)).plusDays(1);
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
        // A receipt is unique by owner and day, including zero-point receipts. A dense run
        // therefore needs only its two endpoints. Keep exact days for fragmented histories.
        return new SimpleSQLiteQuery("WITH requested(pos,owner,lo,hi) AS (VALUES " + values + "), "
                + "coverage AS (SELECT pos,owner,MIN(eventOn) AS firstDay,MAX(eventOn) AS lastDay, "
                + "CASE WHEN COUNT(*)=julianday(MAX(eventOn))-julianday(MIN(eventOn))+1 "
                + "THEN 1 ELSE 0 END AS dense FROM requested CROSS JOIN combo_decay_events "
                + "WHERE ownerId=owner AND eventOn BETWEEN lo AND hi GROUP BY pos,owner) "
                + "SELECT pos,firstDay,lastDay FROM coverage WHERE dense=1 "
                + "UNION ALL SELECT pos,eventOn,eventOn FROM coverage CROSS JOIN combo_decay_events "
                + "WHERE dense=0 "
                + "AND ownerId=owner AND eventOn BETWEEN firstDay AND lastDay ORDER BY 1,2", args.toArray());
    }
}
