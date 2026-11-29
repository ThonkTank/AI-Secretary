package de.thonktank.autosecretary.ui.today;

import de.thonktank.autosecretary.*;

import de.thonktank.autosecretary.ui.leaf.WoodGrainView;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.animation.ValueAnimator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

import java.time.LocalTime;
import java.util.Arrays;

import de.thonktank.autosecretary.domain.model.XpProgress;
import de.thonktank.autosecretary.ui.leaf.GrainSpec;
import de.thonktank.autosecretary.ui.leaf.GrainOcclusion;
import de.thonktank.autosecretary.ui.leaf.LeafShape;
import de.thonktank.autosecretary.ui.leaf.LeafSurface;

@SuppressLint("ViewConstructor")
public final class HeaderView extends FrameLayout {
    private final UiStyle style;
    private static final LeafShape SHAPE = new LeafShape(16, 5, 15, 5);
    private final LeafSurface leaf;
    private final TextView greeting;
    private final TextView date;
    private final LinearLayout status;
    private final TextView level;
    private final TextView progress;
    private final TextView add;
    private final View glint;
    private final View afterglow;

    public HeaderView(Context context, Runnable onAdd) {
        super(context); style = new UiStyle(context);
        setPadding(style.dp(60), style.dp(12), style.dp(22), 0);
        LinearLayout row = new LinearLayout(context); row.setGravity(Gravity.CENTER_VERTICAL);
        leaf = new LeafSurface(context, SHAPE); leaf.setRotation(1.1f);
        leaf.setId(R.id.header_reward_anchor);
        status = new LinearLayout(context); status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding(style.dp(22), style.dp(10), style.dp(24), style.dp(13));
        greeting = style.serif("", 16, 0, true, 300);
        LinearLayout heading = new LinearLayout(context);
        heading.setOrientation(LinearLayout.VERTICAL);
        date = style.journalText("", 12);
        date.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        date.setLetterSpacing(.025f);
        date.setSingleLine();
        date.setEllipsize(android.text.TextUtils.TruncateAt.END);
        date.setVisibility(GONE);
        row.addView(date, new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(greeting);
        status.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout values = new LinearLayout(context); values.setOrientation(LinearLayout.VERTICAL);
        values.setGravity(Gravity.END);
        level = style.serif("", 20, 0, false, 400); progress = style.sans("", 14, 0, false);
        values.addView(level); values.addView(progress); status.addView(values);
        leaf.front().addView(status, new LayoutParams(-1, -1));
        glint = new View(context); glint.setVisibility(INVISIBLE);
        leaf.front().addView(glint, new LayoutParams(style.dp(64), -1));
        afterglow = new View(context); afterglow.setVisibility(INVISIBLE);
        leaf.front().addView(afterglow, new LayoutParams(-1, -1));
        row.addView(leaf, new LinearLayout.LayoutParams(0, style.dp(69), 1));

        FrameLayout addTarget = new FrameLayout(context);
        addTarget.setId(R.id.header_add_task);
        addTarget.setContentDescription(context.getString(R.string.content_add_task));
        addTarget.setOnClickListener(view -> onAdd.run());
        add = style.sans("＋", 23, 0, false); add.setGravity(Gravity.CENTER);
        add.setId(R.id.header_add_task_visual);
        addTarget.addView(add, new LayoutParams(style.dp(40), style.dp(40), Gravity.CENTER));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(style.dp(48), style.dp(48));
        addParams.leftMargin = style.dp(10); row.addView(addTarget, addParams);
        addView(row, new LayoutParams(-1, -1));
    }

    public void bind(LocalTime time, DayPalette palette, XpProgress value) {
        setPadding(style.dp(60), style.dp(12), style.dp(22), 0);
        setBackgroundColor(Color.TRANSPARENT);
        sizeLeaf(true);
        greeting.setVisibility(VISIBLE);
        greeting.setText(DayPalette.greetingRes(time));
        greeting.setTextSize(16);
        date.setVisibility(GONE);
        ((LinearLayout) leaf.getParent()).bringChildToFront((View) add.getParent());
        bindLevel(palette, value);
    }

    public void bindOverview(java.time.LocalDate today, DayPalette palette, XpProgress value) {
        setPadding(style.dp(22), style.dp(4), style.dp(20), 0);
        setBackgroundColor(Color.TRANSPARENT);
        greeting.setVisibility(GONE);
        date.setVisibility(VISIBLE);
        ((LinearLayout) leaf.getParent()).bringChildToFront(leaf);
        String pattern = getResources().getConfiguration().screenWidthDp < 365
                ? "EEE, d. MMM" : "EEEE, d. MMMM";
        date.setText(today.format(java.time.format.DateTimeFormatter.ofPattern(pattern,
                java.util.Locale.GERMANY)));
        date.setTextColor(JournalColors.CREAM);
        bindLevel(palette, value);
        sizeLeaf(false);
    }

    private void sizeLeaf(boolean full) {
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) leaf.getLayoutParams();
        int width = full ? 0 : style.dp(24) + (int) Math.ceil(Math.max(
                level.getPaint().measureText(level.getText().toString()),
                progress.getPaint().measureText(progress.getText().toString())));
        if (params.width != width) {
            params.width = width;
            params.weight = full ? 1 : 0;
            params.height = style.dp(full ? 69 : 51);
            status.setLayoutParams(new LayoutParams(full ? -1 : -2, -1, Gravity.END));
            leaf.setLayoutParams(params);
        }
        int gap = full || getResources().getConfiguration().screenWidthDp < 365 ? 0 : style.dp(28);
        if (params.leftMargin != gap) {
            params.leftMargin = gap;
            leaf.setLayoutParams(params);
        }
        int side = style.dp(full ? 22 : 12);
        status.setPadding(side, 0, side, 0);
    }

    private void bindLevel(DayPalette palette, XpProgress value) {
        boolean overview = date.getVisibility() == VISIBLE;
        int face = overview ? JournalColors.CANOPY : palette.leaf2;
        level.setTypeface(overview ? Typeface.SERIF : style.serif);
        level.setTextSize(overview ? 17 : 20);
        progress.setTextSize(overview ? 11 : 14);
        greeting.setTextColor(palette.ink2);
        level.setText(getContext().getString(R.string.xp_level, value.level)); level.setTextColor(overview ? JournalColors.CREAM : palette.ink2);
        progress.setText(getContext().getString(overview ? R.string.journal_level_progress : R.string.xp_progress, value.inLevel, value.required));
        progress.setTextColor(overview ? JournalColors.LICHEN : palette.muted);
        WoodGrainView.applyTextHalo(greeting, palette.leaf2);
        WoodGrainView.applyTextHalo(level, face);
        WoodGrainView.applyTextHalo(progress, face);
        leaf.setRotation(overview ? 0 : 1.1f);
        leaf.bindSurface(palette, face, overview ? 0xff8ba08a : palette.leaf2Edge, overview ? 0 : 7, .7f);
        add.setTextColor(overview ? JournalColors.CREAM : palette.lightText);
        add.setBackground(style.pill(overview ? 0x80223e35 : palette.light, 24));
        leaf.setGrainSpec(overview ? null : GrainSpec.corner(LeafShape.Corner.TOP_RIGHT, value.ratio,
                Arrays.asList(GrainOcclusion.text(greeting),
                        GrainOcclusion.text(level),
                        GrainOcclusion.text(progress))));
    }

    public void playRewardGlint(DayPalette palette) {
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        GradientDrawable light = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.TRANSPARENT, UiStyle.alpha(palette.light, .38f), Color.TRANSPARENT});
        glint.setBackground(light); glint.setTranslationX(-style.dp(64)); glint.setVisibility(VISIBLE);
        glint.animate().translationX(Math.max(leaf.getWidth(), style.dp(260)))
                .setDuration(palette.motion.glintDurationMs)
                .setInterpolator(new android.view.animation.PathInterpolator(.2f, .7f, .3f, 1f))
                .withEndAction(() -> glint.setVisibility(INVISIBLE));
        GradientDrawable edge = SHAPE.drawable(getContext(), Color.TRANSPARENT,
                palette.light, 2);
        edge.setStroke(style.dp(2), UiStyle.alpha(palette.light, .58f));
        afterglow.animate().cancel();
        afterglow.setBackground(edge); afterglow.setAlpha(1f); afterglow.setVisibility(VISIBLE);
        afterglow.animate().alpha(0f).setDuration(palette.motion.headerAfterglowDurationMs)
                .withEndAction(() -> afterglow.setVisibility(INVISIBLE));
    }

    public boolean isGlintVisible() { return glint.getVisibility() == VISIBLE; }
    public View rewardAnchor() { return leaf; }
}
