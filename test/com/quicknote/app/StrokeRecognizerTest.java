package com.quicknote.app;

import java.util.Random;

public final class StrokeRecognizerTest {
    private static int failures;

    /** Draws lines through the points with hand jitter, at the given distance between samples. */
    private static String draw(long seed, float spacing, float jitter, float... p) {
        float density = 2.8f;
        Random random = new Random(seed);
        StrokeRecognizer r = new StrokeRecognizer(density);
        boolean turned = false;
        boolean tagged = false;
        r.start(p[0] * density, p[1] * density);
        for (int i = 2; i < p.length; i += 2) {
            float dx = p[i] - p[i - 2], dy = p[i + 1] - p[i - 1];
            int n = Math.max(1, (int) (Math.hypot(dx, dy) / spacing));
            for (int k = 1; k <= n; k++) {
                float x = p[i - 2] + dx * k / n + (float) random.nextGaussian() * jitter;
                float y = p[i - 1] + dy * k / n + (float) random.nextGaussian() * jitter;
                r.move(x * density, y * density);
                turned |= r.isUpThenDown();
                tagged |= r.isLeftThenRight();
            }
        }
        return (turned ? "turned " : "") + (tagged ? "tagged " : "") + r.finish();
    }

    private static void check(String expected, float... points) {
        for (float spacing : new float[] {1.5f, 6, 25}) {
            for (long seed = 0; seed < 200; seed++) {
                String got = draw(seed, spacing, 0.7f, points);
                if (!got.equals(expected)) {
                    failures++;
                    System.out.println("expected " + expected + " got '" + got + "' spacing " + spacing);
                    break;
                }
            }
        }
    }

    public static void main(String[] args) {
        for (Trigger g : Trigger.values()) {
            if (g.isButton() || g.isTap()) continue; // nothing to draw
            float x = 150, y = 150;
            float[] p = new float[2 + 2 * g.strokes.length()];
            p[0] = x;
            p[1] = y;
            for (int i = 0; i < g.strokes.length(); i++) {
                char c = g.strokes.charAt(i);
                x += c == 'L' ? -110 : c == 'R' ? 110 : 12; // 12: sideways drift
                y += c == 'U' ? -110 : c == 'D' ? 110 : 12;
                p[2 + 2 * i] = x;
                p[3 + 2 * i] = y;
            }
            check(g.strokes, p);
            if (Trigger.fromStrokes(g.strokes) != g) throw new AssertionError("duplicate " + g);
        }
        check("U", 150, 200, 190, 90);                      // leaning swipe
        check("turned UD", 150, 200, 150, 90, 170, 90, 170, 200);  // wide turn at the top
        check("turned UD", 150, 200, 150, 140, 155, 200);   // short strokes
        check("turned U", 150, 200, 150, 90, 152, 115);     // fires before the finger lifts
        check("tagged LR", 250, 150, 140, 150, 140, 160, 250, 160);  // wide turn
        check("tagged LR", 250, 150, 190, 150, 195, 150, 260, 140);  // short strokes
        check("RL", 150, 150, 260, 150, 150, 150);                     // the other way round
        check("", 150, 200, 150, 185);                      // too short to count
        if (failures > 0) throw new AssertionError(failures + " failed");
        System.out.println("StrokeRecognizerTest: all passed");
    }
}
