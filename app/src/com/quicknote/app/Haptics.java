package com.quicknote.app;

import android.content.Context;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Vibrations made directly with the motor. Android's built-in feedback effects are
 * barely felt, or not played at all, on many phones. These follow the phone's own
 * setting for touch vibration.
 */
final class Haptics {
    private final Vibrator vibrator;

    Haptics(Context context) {
        vibrator = context.getSystemService(Vibrator.class);
    }

    /** One step of a slider, such as importance or tags. */
    void tick() {
        play(VibrationEffect.createOneShot(12, 150));
    }

    /** A gesture locked in, or a long press recognised. */
    void lock() {
        play(VibrationEffect.createOneShot(30, 230));
    }

    /** A note was deleted: two strong pulses, unlike anything else. */
    void deleted() {
        play(VibrationEffect.createWaveform(new long[] {0, 60, 70, 140}, new int[] {0, 255, 0, 255}, -1));
    }

    private void play(VibrationEffect effect) {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH));
        } else {
            vibrator.vibrate(effect);
        }
    }
}
