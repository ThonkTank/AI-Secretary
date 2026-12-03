package de.thonktank.autosecretary.ui.today;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.os.SystemClock;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.R;

/** The header owns direction locking. Its entire task or step surface follows the finger. */
public final class SwipeHeader extends LinearLayout {
    public static final class Action {
        private final int label;
        private final Runnable perform;

        Action(int label, Runnable perform) {
            this.label = label;
            this.perform = perform;
        }
        public int label() { return label; }
        public Runnable perform() { return perform; }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int slop;
    private final float density;
    private final Reveal reveal = new Reveal();
    private View surface;
    private ViewGroup backdrop;
    private String identity;
    private Action right, left;
    private DayPalette palette;
    private float startX, startY;
    private boolean tracking, dragging;
    private ValueAnimator settle;
    private long releaseTime;
    private int releaseDirection;

    public SwipeHeader(Context context) {
        super(context);
        surface = this;
        density = getResources().getDisplayMetrics().density;
        paint.setTextSize(16 * getResources().getDisplayMetrics().scaledDensity);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    void moveSurface(View surface) { this.surface = surface; }

    void bind(String key, DayPalette colors, Action right, Action left) {
        if (!key.equals(identity)) { releaseDirection = 0; reset(); }
        identity = key;
        this.palette = colors;
        this.right = right;
        this.left = left;
    }

    public Action right() { return right; }
    public Action left() { return left; }

    private float threshold() { return Math.min(96 * density, getWidth() * .32f); }

    private void reset() {
        tracking = dragging = false;
        removeCallbacks(returnHome);
        if (settle != null) settle.cancel();
        settle = null;
        surface.setTranslationX(0);
        if (backdrop != null) backdrop.getOverlay().remove(reveal);
        backdrop = null;
    }

    private void move(float dx) {
        surface.setTranslationX(dx);
        if (backdrop != null) {
            reveal.setBounds(surface.getLeft(), surface.getTop(), surface.getRight(), surface.getBottom());
            reveal.invalidateSelf();
        }
    }

    private final Runnable returnHome = this::settleBack;
    private void settleBack() {
        if (surface.getTranslationX() == 0 || !ValueAnimator.areAnimatorsEnabled()) {
            reset();
            return;
        }
        settle = ValueAnimator.ofFloat(surface.getTranslationX(), 0);
        settle.setDuration(170);
        settle.setInterpolator(new DecelerateInterpolator());
        settle.addUpdateListener(a -> {
            float x = (float) a.getAnimatedValue();
            move(x);
            if (x == 0) reset();
        });
        settle.start();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (right == null && left == null && !dragging) return super.dispatchTouchEvent(e);
        float delta = e.getRawX() - startX;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                releaseDirection = 0;
                reset();
                tracking = true;
                startX = e.getRawX();
                startY = e.getRawY();
                super.dispatchTouchEvent(e);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) break;
                float vertical = Math.abs(e.getRawY() - startY);
                if (!dragging && vertical > slop && vertical >= Math.abs(delta)) tracking = false;
                if (tracking && !dragging && Math.abs(delta) > slop && Math.abs(delta) > 1.4f * vertical) {
                    if (e.getEventTime() - e.getDownTime() >= ViewConfiguration.getLongPressTimeout()) {
                        tracking = false;
                        break;
                    }
                    dragging = true;
                    MotionEvent cancel = MotionEvent.obtain(e);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    backdrop = (ViewGroup) surface.getParent();
                    if (backdrop != null) backdrop.getOverlay().add(reveal);
                }
                if (dragging) {
                    move((delta >= 0 ? right : left) == null ? 0
                            : Math.copySign(Math.min(Math.abs(delta), surface.getWidth()), delta));
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    dragging = tracking = false;
                    Action action = delta >= 0 ? right : left;
                    if (Math.abs(delta) >= threshold() && action != null) {
                        releaseTime = SystemClock.uptimeMillis();
                        releaseDirection = delta > 0 ? 1 : -1;
                        postDelayed(returnHome, 90);
                        action.perform.run();
                    } else settleBack();
                    return true;
                }
                tracking = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                if (dragging) {
                    dragging = false;
                    settleBack();
                    return true;
                }
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override protected void onDetachedFromWindow() {
        releaseDirection = 0;
        reset();
        super.onDetachedFromWindow();
    }

    /** Called before a model removal. Scrolling a virtualized row offscreen is just a detach. */
    static boolean animateRemoval(View row) {
        if (!ValueAnimator.areAnimatorsEnabled()) return false;
        if (row instanceof SwipeHeader header && header.releaseDirection != 0
                && SystemClock.uptimeMillis() - header.releaseTime < 2000) {
            var exit = SwipeExit.capture(header.surface);
            if (exit == null) return false;
            exit.finish(header.releaseDirection);
            header.releaseDirection = 0;
            return true;
        }
        if (row instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++)
                if (animateRemoval(group.getChildAt(i))) return true;
        }
        return false;
    }

    private final class Reveal extends Drawable {
        @Override public void draw(Canvas canvas) {
            float dx = surface.getTranslationX();
            Action action = dx >= 0 ? right : left;
            if (action == null || dx == 0) return;
            Rect b = getBounds();
            int save = canvas.save();
            canvas.clipRect(dx > 0 ? b.left : b.right + dx, b.top,
                    dx > 0 ? b.left + dx : b.right, b.bottom);
            boolean armed = Math.abs(dx) >= threshold();
            canvas.drawColor(armed ? palette.accent : palette.leaf2);
            paint.setColor(armed ? palette.accentText : palette.ink2);
            paint.setFakeBoldText(armed);
            String label = getContext().getString(dx > 0 ? R.string.swipe_right_hint : R.string.swipe_left_hint,
                    getContext().getString(action.label));
            float x = dx > 0 ? b.left + 8*density : b.right - paint.measureText(label) - 8*density;
            canvas.drawText(label, x, b.top + (getHeight()-paint.ascent()-paint.descent())/2, paint);
            canvas.restoreToCount(save);
        }
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Only the visible area is sampled, when the model actually removes the row. The command can remove its view immediately. */
    private static final class SwipeExit {
        final View root;
        final BitmapDrawable sheet;
        final Rect start;
        SwipeExit(View root, BitmapDrawable sheet, Rect start) {
            this.root = root;
            this.sheet = sheet;
            this.start = start;
        }
        static SwipeExit capture(View view) {
            Rect visible = new Rect();
            if (!view.getLocalVisibleRect(visible) || visible.isEmpty()) return null;
            Bitmap bitmap = Bitmap.createBitmap(visible.width(), visible.height(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.translate(-visible.left, -visible.top);
            view.draw(canvas);
            int[] location = new int[2], origin = new int[2];
            View root = view.getRootView();
            view.getLocationInWindow(location);
            root.getLocationInWindow(origin);
            visible.offset(location[0] - origin[0], location[1] - origin[1]);
            return new SwipeExit(root, new BitmapDrawable(view.getResources(), bitmap), visible);
        }
        void finish(int direction) {
            if (!root.isAttachedToWindow()) return;
            int to = direction < 0 ? -start.right : root.getWidth() - start.left;
            sheet.setBounds(start);
            root.getOverlay().add(sheet);
            ValueAnimator fly = ValueAnimator.ofInt(0, to);
            fly.setDuration(145);
            fly.addUpdateListener(a -> {
                int x = (int) a.getAnimatedValue();
                sheet.setBounds(start.left + x, start.top, start.right + x, start.bottom);
                if (a.getAnimatedFraction() >= 1) root.getOverlay().remove(sheet);
            });
            fly.start();
        }
    }
}
