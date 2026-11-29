package de.thonktank.autosecretary;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.view.View;

/** Cached three-depth forest derived from the approved handoff silhouettes. */
final class ForestBackdropView extends View {
    private final ForestArtworkRenderer artwork;
    private DayPalette palette;
    private boolean journal;
    private Bitmap woodland;
    private final Paint landscape = new Paint(Paint.FILTER_BITMAP_FLAG
            | Paint.ANTI_ALIAS_FLAG);
    private final Rect destination = new Rect();
    private Shader sky;
    private Shader sunlight;
    private float breath;

    void setJournal(boolean value) {
        if (journal == value) return;
        journal = value;
        if (journal && woodland == null) woodland = BitmapFactory.decodeResource(
                getResources(), R.drawable.journal_woodland);
        invalidate();
    }

    private ValueAnimator breathing;

    ForestBackdropView(Context context) {
        super(context);
        artwork = new ForestArtworkRenderer();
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
        destination.set(0, 0, width, height);
        if (width > 0 && height > 0) {
            sky = new LinearGradient(0, 0, width * .3f, height,
                    new int[]{0xff223c36, 0xff527467, 0xff688b78}, new float[]{0, .62f, 1},
                    Shader.TileMode.CLAMP);
            sunlight = new RadialGradient(0, 0, width * .41f, 0xbad0cb9c, 0x00d0cb9c,
                    Shader.TileMode.CLAMP);
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (!journal || sky == null) {
            artwork.draw(canvas);
            return;
        }
        landscape.setColor(Color.WHITE);
        landscape.setShader(sky);
        canvas.drawRect(destination, landscape);
        int save = canvas.save();
        canvas.translate(getWidth() * .72f + breath, getHeight() * .097f);
        landscape.setShader(sunlight);
        canvas.drawCircle(0, 0, getWidth() * .41f, landscape);
        landscape.setShader(null);
        landscape.setColor(0xd4d0cb9c);
        canvas.drawCircle(0, 0, getWidth() * .038f, landscape);
        canvas.restoreToCount(save);
        landscape.setColor(Color.WHITE);
        canvas.drawBitmap(woodland, null, destination, landscape);
        if (palette != null && JournalColors.night(palette)) canvas.drawColor(0x880c1916);
    }

    private void updateBreathing() {
        stopBreathing();
        if (!isShown() || !ValueAnimator.areAnimatorsEnabled()) {
            breath = 0f;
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
            breath = -styleDp(motion.forestBreathDistanceDp) * progress;
            artwork.setSunBreathOffset(breath,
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
