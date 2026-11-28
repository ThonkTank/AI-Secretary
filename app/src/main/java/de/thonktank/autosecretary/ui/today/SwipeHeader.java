package de.thonktank.autosecretary.ui.today;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.R;

/** A horizontal gesture belongs to this header only after direction lock. */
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
    private String identity;
    private Action right, left;
    private DayPalette palette;
    private float startX, startY, dx;
    private boolean tracking, dragging;

    public SwipeHeader(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        paint.setTextSize(16 * getResources().getDisplayMetrics().scaledDensity);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    void bind(String key, DayPalette colors, Action right, Action left) {
        if (!key.equals(identity)) reset();
        identity = key;
        this.palette = colors;
        this.right = right;
        this.left = left;
    }

    public Action right() { return right; }
    public Action left() { return left; }

    private void reset() {
        tracking = dragging = false;
        dx = 0;
        invalidate();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (right == null && left == null) return super.dispatchTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                reset();
                tracking = true;
                startX = e.getX();
                startY = e.getY();
                super.dispatchTouchEvent(e);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) break;
                float delta = e.getX() - startX;
                float vertical = Math.abs(e.getY() - startY);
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
                }
                if (dragging) {
                    dx = delta;
                    invalidate();
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    float distance = e.getX() - startX;
                    Action action = distance > 0 ? right : left;
                    boolean commit = Math.abs(distance) >= Math.min(96 * density, getWidth() * .32f);
                    reset();
                    if (commit && action != null) action.perform.run();
                    return true;
                }
                tracking = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                boolean consumed = dragging;
                reset();
                if (consumed) return true;
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override protected void onDetachedFromWindow() {
        reset();
        super.onDetachedFromWindow();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        Action action = dx >= 0 ? right : left;
        if (!dragging || action == null) { super.dispatchDraw(canvas); return; }
        String label = getContext().getString(dx >= 0 ? R.string.swipe_right_hint : R.string.swipe_left_hint,
                getContext().getString(action.label));
        float width = Math.min(Math.abs(dx), Math.min(getWidth(), paint.measureText(label) + 24 * density));
        float offset = Math.copySign(width, dx);
        int save = canvas.save();
        canvas.clipRect(dx >= 0 ? 0 : getWidth()-width, 0, dx >= 0 ? width : getWidth(), getHeight());
        canvas.drawColor(dx >= 0 ? palette.accent : palette.leaf2);
        paint.setColor(dx >= 0 ? palette.accentText : palette.ink2);
        canvas.drawText(label, dx >= 0 ? 8*density : getWidth()-paint.measureText(label)-8*density,
                (getHeight()-paint.ascent()-paint.descent())/2, paint);
        canvas.restoreToCount(save);
        save = canvas.save();
        canvas.translate(offset, 0);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
    }
}
