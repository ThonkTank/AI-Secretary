package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.today.CalendarEventSnapshot;
import de.thonktank.autosecretary.agent.AgentConversationStore.Message;
import de.thonktank.autosecretary.presentation.secretary.SecretaryScreenState;

import de.thonktank.autosecretary.ui.today.HeaderView;

import de.thonktank.autosecretary.presentation.management.TaskManagementUiState;
import de.thonktank.autosecretary.presentation.management.TaskManagementScreenState;
import de.thonktank.autosecretary.presentation.options.OptionsScreenState;
import de.thonktank.autosecretary.presentation.shell.AppShellScreenState;
import de.thonktank.autosecretary.data.preferences.FocusStepLimit;
import de.thonktank.autosecretary.data.preferences.UiThemeMode;
import de.thonktank.autosecretary.update.presentation.UpdateUiState;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.presentation.today.TodayFeatureState;
import de.thonktank.autosecretary.presentation.today.TodayScreenState;
import de.thonktank.autosecretary.timer.TimerManager;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.activity.EdgeToEdge;
import androidx.activity.ComponentActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.data.preferences.UiThemeMode;
import de.thonktank.autosecretary.update.presentation.UpdateUiState;
import de.thonktank.autosecretary.widget.WidgetPresenter;
import de.thonktank.autosecretary.widget.WidgetDashboardUiModel;
import de.thonktank.autosecretary.widget.WidgetUiModel;

/** Debug-only deterministic gallery for the ten supplied visual reference states. */
public final class HomescreenPreviewActivity extends ComponentActivity {
    private WidgetForestCache widgetCache;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String preview = getIntent().getStringExtra("preview");
        if (preview == null) preview = "full";
        if (preview.startsWith("widget-")) showWidget(preview.substring(7));
        else showPhone(preview);
    }

    private void showPhone(String preview) {
        EdgeToEdge.enable(this);
        LocalTime time = "empty".equals(preview) || "night".equals(preview)
                ? LocalTime.of(23, 50)
                : "evening".equals(preview) ? LocalTime.of(19, 35)
                : "journal-overview".equals(preview) ? LocalTime.of(13, 0) : LocalTime.of(9, 40);
        DayPalette palette = DayPalette.at(time, DayPalette.Mode.AUTO);
        FooterNavigationView.styleSystemBars(getWindow(), palette);
        FrameLayout root = new FrameLayout(this);
        ForestBackdropView forest = ForestBackdropView.forJournal(this);
        forest.setPalette(palette);
        root.addView(forest, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout screen = new LinearLayout(this);
        screen.setId(R.id.dashboard_screen);
        screen.setOrientation(LinearLayout.VERTICAL);
        root.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        HeaderView header = new HeaderView(this, () -> { });
        TodayUiModel dashboard = DebugPreviewFixtures.reference(preview);
        int day = switch (preview) {
            case "journal-overview" -> 30;
            case "journal-open" -> 28;
            default -> 18;
        };
        header.bindOverview(java.time.LocalDate.of(2026, 11, day), palette, dashboard.xpProgress);
        screen.addView(header, new LinearLayout.LayoutParams(-1,
                getResources().getDimensionPixelSize(R.dimen.header_height)));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        FooterNavigationView footer = new FooterNavigationView(this, ignored -> { });
        boolean chat = preview.startsWith("assistant");
        NavigationDestination tab = chat ? NavigationDestination.ASSISTANT : NavigationDestination.TODAY;
        header.setVisibility(chat ? View.GONE : View.VISIBLE);
        footer.bind(tab, palette);
        screen.addView(footer, new LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT));
        DashboardRenderer renderer = new DashboardRenderer(this, scroll, content,
                action -> { }, action -> { }, "preview",
                new RewardAnchorRegistry(),
                action -> { }, (filter, order) -> { });
        java.util.List<CalendarEventSnapshot> events = DebugPreviewFixtures.referenceCalendar(preview);
        TodayUiModel today = TodayUiModel.compose(dashboard, events);
        renderer.render(new AppShellScreenState(tab, palette),
                new TodayScreenState(TodayFeatureState.idle(today), false,
                        Collections.emptySet(), RepetitionInputState.idle(),
                        FocusStepLimit.AUTO, TimerManager.Snapshot.empty(),
                        new RewardEffectQueue().snapshot(), Collections.emptyList()),
                new TaskManagementScreenState(TaskManagementUiState.empty(), java.util.List.of()), new OptionsScreenState(palette, UiThemeMode.AUTO,
                        FocusStepLimit.AUTO, 60, CalendarPermissionStatus.GRANTED,
                        CalendarUiState.from(new CalendarResult.Success(events)),
                        UpdateUiState.idle(), Collections.emptyList()));
        if (chat) {
            boolean hasConversation = preview.equals("assistant-conversation");
            List<Message> messages = hasConversation ? List.of(
                    new Message("1", 1, "user", "Was ist heute noch offen?", 1),
                    new Message("2", 2, "assistant", "Zur Morgenroutine gehören noch Haare waschen und Anziehen.", 2))
                    : List.of();
            renderer.assistant().bind(new SecretaryScreenState(messages, null, false, ""),
                    palette, null, "routine", "Morgenroutine");
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            screen.setPadding(bars.left, bars.top, bars.right, 0);
            footer.setBottomInset(bars.bottom);
            return insets;
        });
        setContentView(root);
        ViewCompat.requestApplyInsets(root);
    }

    private void showWidget(String name) {
        WidgetSizeClassifier.Size size = WidgetSizeClassifier.Size.valueOf(name.toUpperCase());
        // The gallery shows a single morning agenda in the approved design variants.
        DayPaletteAnchor style = switch (size) {
            case LARGE -> DayPaletteAnchor.NIGHT;
            case TALL -> DayPaletteAnchor.AFTERNOON;
            default -> DayPaletteAnchor.MORNING;
        };
        WidgetDashboardUiModel dashboard = DebugPreviewFixtures.widgetReference();
        CalendarResult calendar = new CalendarResult.Success(DebugPreviewFixtures.referenceCalendar("full"));
        WidgetPresenter presenter = new WidgetPresenter(this);
        WidgetUiModel model = presenter.present(new WidgetPresenter.CycleData(dashboard, calendar,
                new DayPaletteInterpolator().atAnchor(style), java.time.Instant.parse("2026-11-30T09:40:00Z")), size);
        widgetCache = new WidgetForestCache();
        View widget = new WidgetRemoteViewsFactory(this, widgetCache).create(model)
                .apply(this, new FrameLayout(this));
        int width = dp(size == WidgetSizeClassifier.Size.SMALL ? 160
                : size == WidgetSizeClassifier.Size.TALL ? 280 : 344);
        int height = dp(size == WidgetSizeClassifier.Size.SMALL || size == WidgetSizeClassifier.Size.WIDE
                ? 160 : 344);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xffdde2d8);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height, Gravity.CENTER);
        root.addView(widget, params);
        setContentView(root);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (widgetCache != null) widgetCache.clear();
        widgetCache = null;
    }
}
