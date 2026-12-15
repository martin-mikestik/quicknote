package com.quicknote.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.animation.AccelerateInterpolator;

import java.util.List;

/**
 * Text field on top, gesture field below it. The text field has a fixed height, so the
 * gesture field changes size only with the keyboard, never with the length of the note.
 */
final class OverlayLayout extends ViewGroup {
    private static final float TEXT_FIELD_SHARE = 0.28f;

    private final View textField;
    private final View gestureField;
    private final Runnable onKeyboardHidden;
    private final float density;
    private Insets bars = Insets.NONE;
    private int keyboard;
    private boolean keyboardMoving;
    private boolean keyboardSeen;

    OverlayLayout(Context context, View textField, View gestureField, Runnable onKeyboardHidden) {
        super(context);
        this.textField = textField;
        this.gestureField = gestureField;
        this.onKeyboardHidden = onKeyboardHidden;
        density = getResources().getDisplayMetrics().density;
        addView(textField);
        addView(gestureField);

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

    /** Forget any keyboard seen so far, so only a newly shown one can be reported as hidden. */
    void expectKeyboard() {
        keyboardSeen = false;
    }

    /** Sends a picture of the text field off the top. The real one can be reused at once. */
    void flyTextFieldAway() {
        int width = textField.getWidth();
        int height = textField.getHeight();
        if (width == 0 || height == 0) return;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        textField.draw(new Canvas(bitmap));
        BitmapDrawable picture = new BitmapDrawable(getResources(), bitmap);
        int left = textField.getLeft();
        int top = textField.getTop();
        picture.setBounds(left, top, left + width, top + height);
        getOverlay().add(picture);

        ValueAnimator animator = ValueAnimator.ofInt(top, -height);
        animator.setDuration(220);
        animator.setInterpolator(new AccelerateInterpolator());
        animator.addUpdateListener(a -> {
            int y = (int) a.getAnimatedValue();
            picture.setBounds(left, y, left + width, y + height);
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                getOverlay().remove(picture);
            }
        });
        animator.start();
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
        if (insets.isVisible(WindowInsets.Type.ime())) {
            keyboardSeen = true;
        } else if (keyboardSeen) {
            keyboardSeen = false;
            post(onKeyboardHidden);
        }
        requestLayout();
        return insets;
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int height = b - t;
        int left = bars.left + dp(16);
        int right = r - l - bars.right - dp(16);
        int top = bars.top + dp(24);
        int bottom = height - Math.max(bars.bottom, keyboard) - dp(12);
        // Shrinks only if an unusually tall keyboard would leave no room for gestures.
        int fieldHeight = Math.min(Math.round(height * TEXT_FIELD_SHARE), bottom - top - dp(12) - dp(120));
        int split = top + Math.max(dp(80), fieldHeight);
        place(textField, left, top, right, split);
        place(gestureField, left, split + dp(12), right, Math.max(split + dp(12), bottom));
    }

    private static void place(View v, int l, int t, int r, int b) {
        v.measure(exactly(Math.max(0, r - l)), exactly(Math.max(0, b - t)));
        v.layout(l, t, r, b);
    }

    private static int exactly(int size) {
        return MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY);
    }
}
