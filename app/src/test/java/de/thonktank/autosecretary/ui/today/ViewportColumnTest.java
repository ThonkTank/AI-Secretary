package de.thonktank.autosecretary.ui.today;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class ViewportColumnTest {
    @Test public void selectedLeafRemainsAttachedAndMeasuredRowsKeepTheirViewportAnchor() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ScrollView scroll = new ScrollView(activity);
        ViewportColumn column = new ViewportColumn(activity);
        activity.setContentView(scroll);
        scroll.addView(column);
        int[] extraHeight = {0};
        var keys = java.util.stream.IntStream.range(0, 300).mapToObj(Integer::toString).toList();
        var keyReads = new AtomicInteger();
        ViewportColumn.Rows rows = new ViewportColumn.Rows() {
            public java.util.List<?> order() { return keys; }
            public String key(int i) { keyReads.incrementAndGet(); return keys.get(i); }
            public View bind(int i, View previous) {
                View view = previous == null ? new View(activity) : previous;
                view.setFocusableInTouchMode(true);
                view.setLayoutParams(new LinearLayout.LayoutParams(-1, 55 + (i % 3) * 25
                        + (i == 4 ? extraHeight[0] : 0)));
                return view;
            }
        };
        column.submit(rows, "100");
        layout(scroll);
        View selected = column.row("100");
        assertTrue(selected.isAttachedToWindow());
        var detached = new AtomicInteger();
        selected.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {}
            public void onViewDetachedFromWindow(View v) { detached.incrementAndGet(); }
        });

        scroll.scrollTo(0, 410);
        column.submit(rows, "100");
        layout(scroll);
        ViewportColumn.Anchor before = column.anchor();
        assertNotNull(before);
        extraHeight[0] = 95;
        column.submit(rows, "100");
        layout(scroll);
        assertEquals(before.key, column.anchor().key);
        assertEquals(before.offset, column.anchor().offset);

        assertTrue(selected.requestFocus());
        scroll.scrollTo(0, column.getHeight() - scroll.getHeight());
        column.submit(rows, "100");
        layout(scroll);
        assertSame(selected, column.row("100"));
        assertEquals(0, detached.get());
        assertTrue(selected.hasFocus());
        assertTrue(column.getChildCount() < 40);
        column.submit(rows, "200");
        assertNotNull(column.row("200"));
        assertNull(column.row("100"));
        assertEquals(keys.size(), keyReads.get());
    }

    private static void layout(ScrollView view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(350, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(550, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 350, 550);
    }
}
