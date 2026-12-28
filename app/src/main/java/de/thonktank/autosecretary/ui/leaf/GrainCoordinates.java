package de.thonktank.autosecretary.ui.leaf;

import android.graphics.RectF;
import android.view.View;

/** Coordinates of native controls relative to a sheet or a nested scrolling strip. */
final class GrainCoordinates {
    private GrainCoordinates() {}

    static RectF localBounds(View root, View descendant) {
        if (!isDescendant(root, descendant))
            throw new IllegalArgumentException("Grain target must be inside its coordinate root");
        float left = 0f;
        float top = 0f;
        View current = descendant;
        while (current != root) {
            left += current.getLeft();
            top += current.getTop();
            android.view.ViewParent parent = current.getParent();
            if (!(parent instanceof View))
                throw new IllegalArgumentException("Grain target must be inside its coordinate root");
            View parentView = (View) parent;
            left -= parentView.getScrollX();
            top -= parentView.getScrollY();
            current = parentView;
        }
        return new RectF(left, top, left + descendant.getWidth(), top + descendant.getHeight());
    }

    static boolean clipToVisibleBounds(View root, RectF bounds, View descendant) {
        if (!isDescendant(root, descendant))
            throw new IllegalArgumentException("Grain target must be inside its coordinate root");
        if (!bounds.intersect(0f, 0f, root.getWidth(), root.getHeight())) return false;
        View current = descendant;
        while (current != root) {
            android.view.ViewParent parent = current.getParent();
            if (!(parent instanceof View)) return false;
            View parentView = (View) parent;
            if (parentView instanceof android.view.ViewGroup
                    && ((android.view.ViewGroup) parentView).getClipChildren()) {
                RectF clip = localBounds(root, parentView);
                android.view.ViewGroup group = (android.view.ViewGroup) parentView;
                if (group.getClipToPadding()) {
                    clip.left += group.getPaddingLeft();
                    clip.top += group.getPaddingTop();
                    clip.right -= group.getPaddingRight();
                    clip.bottom -= group.getPaddingBottom();
                }
                if (!bounds.intersect(clip)) return false;
            }
            current = parentView;
        }
        return bounds.width() > 0f && bounds.height() > 0f;
    }

    private static boolean isDescendant(View root, View target) {
        View current = target;
        while (current != null) {
            if (current == root) return true;
            android.view.ViewParent parent = current.getParent();
            if (!(parent instanceof View)) return false;
            current = (View) parent;
        }
        return false;
    }
}
