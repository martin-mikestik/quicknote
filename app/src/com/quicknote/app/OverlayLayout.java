package com.quicknote.app;

import android.content.Context;
import android.graphics.Insets;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;

import java.util.List;

/**
 * Text box on top, slider at the bottom left, gesture pad beside it.
 * The slider and pad sit above the keyboard and follow it as it moves.
 */
final class OverlayLayout extends ViewGroup {
    private final View box;
    private final View slider;
    private final View pad;
    private final float density;
    private Insets bars = Insets.NONE;
    private int keyboard;
    private boolean keyboardMoving;

    OverlayLayout(Context context, View box, View slider, View pad) {
        super(context);
        this.box = box;
        this.slider = slider;
        this.pad = pad;
        density = getResources().getDisplayMetrics().density;
        addView(box);
        addView(slider);
        addView(pad);

        setWindowInsetsAnimationCallback(new WindowInsetsAnimation.Callback(
                WindowInsetsAnimation.Callback.DISPATCH_MODE_STOP) {
            @Override
            public void onPrepare(WindowInsetsAnimation animation) {
                if (isKeyboard(animation)) keyboardMoving = true;
            }

            @Override
            public WindowInsets onProgress(WindowInsets insets, List<WindowInsetsAnimation> running) {
                for (WindowInsetsAnimation a : running) {
                    if (isKeyboard(a)) setKeyboard(insets);
                }
                return insets;
            }

            @Override
            public void onEnd(WindowInsetsAnimation animation) {
                if (!isKeyboard(animation)) return;
                keyboardMoving = false;
                WindowInsets now = getRootWindowInsets();
                if (now != null) setKeyboard(now);
            }
        });
    }

    private static boolean isKeyboard(WindowInsetsAnimation animation) {
        return (animation.getTypeMask() & WindowInsets.Type.ime()) != 0;
    }

    private void setKeyboard(WindowInsets insets) {
        int height = insets.getInsets(WindowInsets.Type.ime()).bottom;
        if (height == keyboard) return;
        keyboard = height;
        requestLayout();
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        // Includes the home-swipe strip, so an upward gesture does not start on it.
        bars = insets.getInsets(WindowInsets.Type.systemBars()
                | WindowInsets.Type.displayCutout() | WindowInsets.Type.mandatorySystemGestures());
        // While the keyboard animates, onProgress drives its height.
        if (!keyboardMoving) keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
        requestLayout();
        return insets;
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    private int zoneBottom(int height) {
        return height - Math.max(bars.bottom, keyboard) - dp(12);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(w, h);

        int boxWidth = Math.max(0, w - bars.left - bars.right - dp(32));
        // A long note scrolls rather than squeezing out the slider and pad.
        int boxMax = Math.max(dp(80), zoneBottom(h) - bars.top - dp(24) - dp(12) - dp(150));
        box.measure(exactly(boxWidth), MeasureSpec.makeMeasureSpec(boxMax, MeasureSpec.AT_MOST));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        int left = bars.left + dp(16);
        int right = w - bars.right - dp(16);
        int boxTop = bars.top + dp(24);
        box.layout(left, boxTop, left + box.getMeasuredWidth(), boxTop + box.getMeasuredHeight());

        int zoneTop = box.getBottom() + dp(12);
        int zoneBottom = Math.max(zoneTop, zoneBottom(h));
        // Bottom half of the screen at most; shorter when the keyboard leaves less room.
        int sliderHeight = Math.min(h / 2 - bars.bottom - dp(12), zoneBottom - zoneTop);
        int sliderRight = left + dp(56);
        place(slider, left, zoneBottom - Math.max(0, sliderHeight), sliderRight, zoneBottom);
        place(pad, sliderRight + dp(8), zoneTop, right, zoneBottom);
    }

    private static void place(View v, int l, int t, int r, int b) {
        v.measure(exactly(Math.max(0, r - l)), exactly(Math.max(0, b - t)));
        v.layout(l, t, r, b);
    }

    private static int exactly(int size) {
        return MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY);
    }
}
