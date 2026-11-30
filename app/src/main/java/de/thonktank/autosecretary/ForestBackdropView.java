package de.thonktank.autosecretary;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/** Cached three-depth forest derived from the approved handoff silhouettes. */
final class ForestBackdropView extends View {
    private final ForestArtworkRenderer artwork;
    private DayPalette palette;
    private ValueAnimator breathing;

    static ForestBackdropView forJournal(Context context) {
        return new ForestBackdropView(context, android.graphics.BitmapFactory.decodeResource(
                context.getResources(), R.drawable.journal_woodland));
    }

    ForestBackdropView(Context context) {
        this(context, null);
    }

    private ForestBackdropView(Context context, android.graphics.Bitmap silhouettes) {
        super(context);
        artwork = new ForestArtworkRenderer(silhouettes);
        setWillNotDraw(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setPalette(DayPalette palette) {
        this.palette = palette;
        artwork.setPalette(palette);
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateBreathing();
    }

    @Override protected void onDetachedFromWindow() {
        stopBreathing();
        super.onDetachedFromWindow();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (isAttachedToWindow()) updateBreathing();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        artwork.setSize(width, height);
    }

    @Override protected void onDraw(Canvas canvas) {
        artwork.draw(canvas);
    }

    private void updateBreathing() {
        stopBreathing();
        if (!isShown() || !ValueAnimator.areAnimatorsEnabled()) {
            artwork.setSunBreathOffset(0f, 0f);
            invalidate();
            return;
        }
        MotionTokens motion = palette == null ? MotionTokens.standard() : palette.motion;
        breathing = ValueAnimator.ofFloat(0f, 1f);
        breathing.setDuration(motion.forestBreathDurationMs);
        breathing.setRepeatCount(ValueAnimator.INFINITE);
        breathing.setRepeatMode(ValueAnimator.REVERSE);
        breathing.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        breathing.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            artwork.setSunBreathOffset(-styleDp(motion.forestBreathDistanceDp) * progress,
                    styleDp(motion.forestBreathVerticalDp) * progress);
            invalidate();
        });
        breathing.start();
    }

    private void stopBreathing() {
        if (breathing != null) {
            breathing.cancel();
            breathing = null;
        }
        artwork.setSunBreathOffset(0f, 0f);
        invalidate();
    }

    boolean isBreathing() {
        return breathing != null && breathing.isStarted();
    }

    private float styleDp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
