package de.thonktank.autosecretary.ui.leaf;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.UiStyle;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.BlurMaskFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.thonktank.autosecretary.ui.leaf.LeafShape;

/** Draw-only wood-grain view backed by an asynchronous, memory-bounded geometry pipeline. */
public final class WoodGrainView extends ViewGroup {
    public static final class Anchor {
        public final RectF bounds;
        public final int level;

        public Anchor(RectF bounds, int level) {
            this.bounds = new RectF(bounds);
            this.level = Math.max(0, level);
        }
    }

    private final UiStyle style;
    private LeafShape leafShape;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<Anchor> anchors = Collections.emptyList();
    private List<RectF> fadedText = Collections.emptyList();
    private DayPalette palette;
    private boolean corner;
    private float cornerRatio;
    private float cornerX;
    private float cornerY;
    private WoodGrainRenderData renderData;
    private String requestedKey;
    private int requestGeneration;
    private final Path clipPath = new Path();

    public WoodGrainView(Context context) {
        this(context, null);
    }

    public WoodGrainView(Context context, LeafShape leafShape) {
        super(context);
        style = new UiStyle(context);
        this.leafShape = leafShape;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setWillNotDraw(false);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    void setShape(LeafShape shape) { leafShape = shape; }

    /** Read on the UI thread: the latest requested contours have reached this view. */
    public boolean isGeometryReady() { return renderData != null; }

    private Integer ink;

    void setInk(int color) {
        if (ink != null && ink == color) return;
        ink = color;
        invalidateGrain();
    }

    public void bind(DayPalette palette, List<Anchor> anchors) {
        bind(palette, anchors, Collections.emptyList());
    }

    public void bind(DayPalette palette, List<Anchor> anchors, List<RectF> fadedText) {
        this.palette = palette;
        this.anchors = copyAnchors(anchors);
        this.fadedText = copyRects(fadedText);
        corner = false;
        requestGeometry();
    }

    public void bindCorner(DayPalette palette, float ratio) {
        bindCorner(palette, ratio, getWidth(), 0f, Collections.emptyList());
    }

    public void bindCorner(DayPalette palette, float ratio, List<RectF> fadedText) {
        bindCorner(palette, ratio, getWidth(), 0f, fadedText);
    }

    public void bindCorner(DayPalette palette, float ratio, float centerX, float centerY,
                           List<RectF> fadedText) {
        this.palette = palette;
        corner = true;
        cornerRatio = Math.max(0f, Math.min(1f, ratio));
        cornerX = centerX;
        cornerY = centerY;
        anchors = Collections.emptyList();
        this.fadedText = copyRects(fadedText);
        requestGeometry();
    }

    /** Applies the narrow cartographic text halo required above grain contours. */
    public static void applyTextHalo(TextView text, int leafColor) {
        float width = Math.min(text.getTextSize() / 4f,
                text.getResources().getDisplayMetrics().density * 3f);
        text.setShadowLayer(width, 0f, 0f, leafColor);
        text.setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        // Standalone renderers own their size lifecycle. LeafSurface renderers are bound once
        // from the wrapper's final onLayout geometry instead.
        if (leafShape == null) requestGeometry();
    }

    @Override protected void onDetachedFromWindow() {
        requestGeneration++;
        super.onDetachedFromWindow();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        requestGeometry();
    }

    // Android skips a software layer larger than the drawing cache. Keep one contour
    // geometry for the full leaf and split only the rasterization on very tall cards.
    @SuppressWarnings("deprecation")
    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = getWidth(), height = getHeight();
        int limit = ViewConfiguration.get(getContext()).getScaledMaximumDrawingCacheSize();
        int rows = Math.max(1, limit / 4 / Math.max(1, width));
        int count = height <= rows ? 0 : (height - 1) / rows + 1;
        int layer = count == 0 ? LAYER_TYPE_SOFTWARE : LAYER_TYPE_NONE;
        if (getLayerType() != layer) setLayerType(layer, null);
        if (getChildCount() > count) removeViewsInLayout(count, getChildCount() - count);
        for (int i = 0; i < count; i++) {
            View strip = getChildAt(i);
            if (strip == null) {
                strip = new View(getContext()) {
                    @Override protected void onDraw(Canvas canvas) {
                        int save = canvas.save();
                        canvas.translate(0, -getTop());
                        drawGrain(canvas);
                        canvas.restoreToCount(save);
                    }
                };
                strip.setLayerType(LAYER_TYPE_SOFTWARE, null);
                addViewInLayout(strip, i, new LayoutParams(width, rows), true);
            }
            int y = i * rows;
            int end = Math.min(height, y + rows);
            strip.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(end - y, MeasureSpec.EXACTLY));
            strip.layout(0, y, width, end);
        }
    }

    private void invalidateGrain() {
        invalidate();
        for (int index = 0; index < getChildCount(); index++) getChildAt(index).invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (getChildCount() == 0) drawGrain(canvas);
    }

    private void drawGrain(Canvas canvas) {
        WoodGrainRenderData data = renderData;
        DayPalette colors = palette;
        if (colors == null || data == null || data.strokes.isEmpty()) return;
        int clipSave = -1;
        if (leafShape != null) {
            clipSave = canvas.save();
            clipPath.reset();
            clipPath.addRoundRect(0f, 0f, getWidth(), getHeight(),
                    leafShape.radii(getResources().getDisplayMetrics().density),
                    Path.Direction.CW);
            canvas.clipPath(clipPath);
        }
        int layer = fadedText.isEmpty() ? -1
                : canvas.saveLayer(0f, 0f, getWidth(), getHeight(), null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        for (WoodGrainRenderData.Stroke stroke : data.strokes) {
            paint.setStrokeWidth(ink == null ? stroke.width : stroke.width * .64f);
            paint.setColor(UiStyle.alpha(ink == null ? colors.light : ink, ink == null ? stroke.alpha : .48f + stroke.alpha * .5f));
            canvas.drawPath(stroke.path, paint);
        }
        if (layer >= 0) {
            fadeAroundText(canvas);
            canvas.restoreToCount(layer);
        }
        if (clipSave >= 0) canvas.restoreToCount(clipSave);
    }

    private void requestGeometry() {
        if (palette == null || getWidth() <= 0 || getHeight() <= 0) return;
        float density = getResources().getDisplayMetrics().density;
        WoodGrainRenderRequest request;
        if (corner) {
            request = WoodGrainRenderRequest.corner(getWidth(), getHeight(), density,
                    cornerRatio, cornerX, cornerY);
        } else {
            List<WoodGrainRenderRequest.Anchor> values = new ArrayList<>();
            for (Anchor anchor : anchors)
                values.add(new WoodGrainRenderRequest.Anchor(anchor.bounds, anchor.level));
            request = WoodGrainRenderRequest.anchors(getWidth(), getHeight(), density, values);
        }
        if (request.key.equals(requestedKey) && renderData != null) {
            invalidateGrain();
            return;
        }
        requestedKey = request.key;
        renderData = null;
        invalidateGrain();
        int generation = ++requestGeneration;
        WeakReference<WoodGrainView> reference = new WeakReference<>(this);
        WoodGrainRenderPipeline.request(request).whenComplete((data, failure) -> {
            WoodGrainView view = reference.get();
            if (view == null || failure != null) return;
            view.post(() -> {
                WoodGrainView target = reference.get();
                if (target == null || generation != target.requestGeneration
                        || !request.key.equals(target.requestedKey)) return;
                target.renderData = data;
                target.invalidateGrain();
            });
        });
    }

    private void fadeAroundText(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xee000000);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        paint.setMaskFilter(new BlurMaskFilter(style.dp(2), BlurMaskFilter.Blur.NORMAL));
        for (RectF bounds : fadedText) {
            RectF area = new RectF(bounds.left - style.dp(1), bounds.top - style.dp(2),
                    bounds.right + style.dp(1), bounds.bottom + style.dp(2));
            canvas.drawRoundRect(area, style.dp(2), style.dp(2), paint);
        }
        paint.setMaskFilter(null);
        paint.setXfermode(null);
    }

    private static List<Anchor> copyAnchors(List<Anchor> values) {
        List<Anchor> result = new ArrayList<>();
        for (Anchor value : values) result.add(new Anchor(value.bounds, value.level));
        return Collections.unmodifiableList(result);
    }

    private static List<RectF> copyRects(List<RectF> values) {
        List<RectF> result = new ArrayList<>();
        for (RectF value : values) result.add(new RectF(value));
        return Collections.unmodifiableList(result);
    }

}
