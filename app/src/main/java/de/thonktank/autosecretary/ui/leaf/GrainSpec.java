package de.thonktank.autosecretary.ui.leaf;

import android.graphics.RectF;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable description of grain sources; geometry is resolved in the final layout. */
public abstract class GrainSpec {
    final List<GrainOcclusion> occlusions;

    private GrainSpec(List<? extends GrainOcclusion> occlusions) {
        this.occlusions = immutableOcclusions(occlusions);
    }

    public static Corner corner(LeafShape.Corner corner, float ratio,
                                List<? extends GrainOcclusion> occlusions) {
        return new Corner(corner, ratio, occlusions);
    }

    public static Anchors anchors(List<Anchor> anchors,
                                  List<? extends GrainOcclusion> occlusions) {
        return new Anchors(anchors, occlusions);
    }

    public static Anchor anchor(View target, int level) {
        return new Anchor(target, level, 0f, 0f, false);
    }

    public static Anchor sizedAnchor(View target, float width, float height, int level) {
        return new Anchor(target, level, width, height, false);
    }

    /** Scroll content contributes grain only while its reward source is visible. */
    public static Anchor visibleAnchor(View target, int level) {
        return new Anchor(target, level, 0f, 0f, true);
    }

    public static final class Corner extends GrainSpec {
        final LeafShape.Corner corner;
        final float ratio;

        private Corner(LeafShape.Corner corner, float ratio,
                       List<? extends GrainOcclusion> occlusions) {
            super(occlusions);
            if (corner == null) throw new IllegalArgumentException("corner == null");
            this.corner = corner;
            this.ratio = Math.max(0f, Math.min(1f, ratio));
        }
    }

    public static final class Anchors extends GrainSpec {
        final List<Anchor> anchors;

        private Anchors(List<Anchor> anchors, List<? extends GrainOcclusion> occlusions) {
            super(occlusions);
            this.anchors = Collections.unmodifiableList(new ArrayList<>(anchors));
        }
    }

    public static final class Anchor {
        final View target;
        final int level;
        final float width;
        final float height;
        final boolean visibleOnly;

        RectF boundsIn(View root) {
            // A step may have become GONE during measurement after the spec was bound.
            if (!target.isShown() || target.getWidth() <= 0
                    || target.getHeight() <= 0) return null;
            RectF bounds = GrainCoordinates.localBounds(root, target);
            if (visibleOnly && !GrainCoordinates.clipToVisibleBounds(root, new RectF(bounds), target)) return null;
            if (width > 0f && height > 0f) {
                float centerX = bounds.centerX();
                float centerY = bounds.centerY();
                bounds.set(centerX - width / 2f, centerY - height / 2f,
                        centerX + width / 2f, centerY + height / 2f);
            }
            return bounds;
        }

        private Anchor(View target, int level, float width, float height, boolean visibleOnly) {
            if (target == null) throw new IllegalArgumentException("target == null");
            this.target = target;
            this.visibleOnly = visibleOnly;
            this.level = Math.max(0, level);
            this.width = Math.max(0f, width);
            this.height = Math.max(0f, height);
        }
    }

    private static List<GrainOcclusion> immutableOcclusions(
            List<? extends GrainOcclusion> values) {
        return Collections.unmodifiableList(new ArrayList<>(values));
    }
}
