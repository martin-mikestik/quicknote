package com.quicknote.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import java.util.List;

/**
 * Text field on top, gesture field below it. The text field has a fixed height, so the
 * gesture field changes size only with the keyboard, never with the length of the note.
 */
final class OverlayLayout extends ViewGroup {
    private static final float TEXT_FIELD_SHARE = 0.28f;

    private final View textField;
    private final View gestureField;
    private final View ring;
    private final Runnable onKeyboardHidden;
    private final float density;
    private Insets bars = Insets.NONE;
    private int keyboard;
    private boolean keyboardMoving;
    private boolean keyboardSeen;
    private ValueAnimator push;
    private static final long PUSH_MS = 240;
    /** A sent note flies off faster; the smoke is tuned to this. */
    private static final long SEND_MS = 140;
    /** A new, empty note fades in after the old one leaves up or down. */
    private static final long APPEAR_DELAY_MS = 90;
    private static final long APPEAR_MS = 280;
    private static final float APPEAR_SCALE = 0.96f;
    /** Made on the first send, so launching does not pay for it. */
    private SmokeView smoke;

    OverlayLayout(Context context, View textField, View gestureField, View ring,
            Runnable onKeyboardHidden) {
        super(context);
        this.textField = textField;
        this.gestureField = gestureField;
        this.ring = ring;
        this.onKeyboardHidden = onKeyboardHidden;
        density = getResources().getDisplayMetrics().density;
        addView(textField);
        addView(gestureField);
        addView(ring);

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

    enum Push { UP, DOWN, LEFT, RIGHT }

    /**
     * Pushes the current text field off screen with the next one. Call it just before changing
     * the contents: a picture of the old text field leaves while the real one follows it in,
     * already usable.
     */
    void pushTextField(Push direction) {
        if (push != null) push.end();
        settleTextField();
        Bitmap bitmap = snapshot();
        if (bitmap == null) return;
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        BitmapDrawable picture = new BitmapDrawable(getResources(), bitmap);
        int left = textField.getLeft();
        int top = textField.getTop();
        picture.setBounds(left, top, left + width, top + height);
        getOverlay().add(picture);

        // Sideways the next note slides in after the old one, like turning through a stack.
        // Up and down the old note leaves and the new, empty one appears in place.
        boolean sideways = direction == Push.LEFT || direction == Push.RIGHT;
        int dx = direction == Push.LEFT ? -getWidth() : direction == Push.RIGHT ? getWidth() : 0;
        int dy = direction == Push.UP ? -(top + height)
                : direction == Push.DOWN ? getHeight() - top : 0;
        if (sideways) textField.setTranslationX(-dx);
        else hideForAppearing();
        push = ValueAnimator.ofFloat(0, 1);
        push.setDuration(direction == Push.UP ? SEND_MS : PUSH_MS);
        push.setInterpolator(new DecelerateInterpolator(1.5f));
        push.addUpdateListener(a -> {
            float done = (float) a.getAnimatedValue();
            int x = left + Math.round(dx * done);
            int y = top + Math.round(dy * done);
            picture.setBounds(x, y, x + width, y + height);
            if (sideways) textField.setTranslationX(-dx * (1 - done));
            invalidate();
        });
        push.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                getOverlay().remove(picture);
                textField.setTranslationX(0);
                push = null;
            }
        });
        push.start();
        if (!sideways) appear(APPEAR_DELAY_MS);
    }

    /**
     * Deletes the current text field with an effect, and lets an empty one appear in its place.
     * Call it just before changing the contents. colors holds r, g, b (0 to 1) for each tag.
     */
    void deleteTextField(DeleteEffects.Style style, float[] colors) {
        if (push != null) push.end();
        settleTextField();
        Bitmap bitmap = snapshot();
        if (bitmap == null) return;
        RectF from = new RectF(textField.getLeft(), textField.getTop(), textField.getRight(), textField.getBottom());
        int[] argb = new int[colors.length / 3];
        for (int i = 0; i < argb.length; i++) {
            argb[i] = Color.rgb(Math.round(colors[i * 3] * 255), Math.round(colors[i * 3 + 1] * 255),
                    Math.round(colors[i * 3 + 2] * 255));
        }
        DeleteEffects.Effect effect = DeleteEffects.create(style, bitmap, from, density, getHeight(), argb);
        effect.setBounds(0, 0, getWidth(), getHeight());
        getOverlay().add(effect);
        if (style == DeleteEffects.Style.SMOKE) {
            smokeView().dissolve(from, style.ms, colors);
        }
        hideForAppearing();
        push = ValueAnimator.ofFloat(0, 1);
        push.setDuration(style.ms);
        push.setInterpolator(new LinearInterpolator());
        push.addUpdateListener(a -> {
            effect.setProgress((float) a.getAnimatedValue());
            invalidate();
        });
        push.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                getOverlay().remove(effect);
                push = null;
            }
        });
        push.start();
        appear(style == DeleteEffects.Style.SMOKE ? 220 : 380);
    }

    /** A picture of the text field as it is, or null before it has a size. */
    private Bitmap snapshot() {
        int width = textField.getWidth();
        int height = textField.getHeight();
        if (width == 0 || height == 0) return null;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        textField.draw(new Canvas(bitmap));
        return bitmap;
    }

    /** Ends any appearing in progress, so the field is fully there. */
    private void settleTextField() {
        textField.animate().cancel();
        textField.setAlpha(1);
        textField.setScaleX(1);
        textField.setScaleY(1);
        textField.setTranslationX(0);
        textField.setTranslationY(0);
    }

    private void hideForAppearing() {
        textField.setAlpha(0);
        textField.setScaleX(APPEAR_SCALE);
        textField.setScaleY(APPEAR_SCALE);
    }

    /** The empty text field fades in where it belongs, growing slightly into place. */
    private void appear(long delay) {
        textField.animate().alpha(1).scaleX(1).scaleY(1)
                .setStartDelay(delay).setDuration(APPEAR_MS)
                .setInterpolator(new DecelerateInterpolator(2f)).start();
    }

    private SmokeView smokeView() {
        if (smoke == null) {
            smoke = new SmokeView(getContext());
            addView(smoke);
        }
        return smoke;
    }

    /**
     * Colored smoke behind the text field as it flies off up, left or right. Call it just
     * before pushTextField(direction). colors holds r, g, b (0 to 1) for each tag.
     */
    void smoke(Push direction, float[] colors) {
        SmokeView smoke = smokeView();
        RectF rect = new RectF(textField.getLeft(), textField.getTop(), textField.getRight(), textField.getBottom());
        // Sideways smoke starts in the text field's band but can spread over the whole screen.
        smoke.play(direction, rect, 0, getHeight(), direction == Push.UP ? SEND_MS : PUSH_MS, colors);
    }

    /** Frees the smoke's GPU memory; it is made again on the next send. */
    void releaseSmoke() {
        if (smoke == null) return;
        removeView(smoke);
        smoke.shutdown();
        smoke = null;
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
        // Centred on the part of the screen the keyboard leaves free.
        int ringLeft = (r - l - dp(150)) / 2;
        int ringTop = (height - keyboard - dp(150)) / 2;
        place(ring, 0, 0, r - l, height); // other styles draw on the text field
        ((HoldRing) ring).setRing(ringLeft, ringTop, dp(150));
        if (smoke != null) place(smoke, 0, 0, r - l, height);
    }

    private static void place(View v, int l, int t, int r, int b) {
        v.measure(exactly(Math.max(0, r - l)), exactly(Math.max(0, b - t)));
        v.layout(l, t, r, b);
    }

    private static int exactly(int size) {
        return MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY);
    }
}
