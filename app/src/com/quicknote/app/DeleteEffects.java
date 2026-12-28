package com.quicknote.app;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import java.util.Random;

/** The ways a deleted note can leave the screen. Each draws a picture of the old text field. */
final class DeleteEffects {
    private DeleteEffects() { }

    enum Style {
        DUST("Turn to dust", 950),
        SMOKE("Vanish in smoke", 420),
        CRUMPLE("Crumple and drop", 720);

        final String label;
        /** How long the picture of the old note takes to go. */
        final long ms;

        Style(String label, long ms) {
            this.label = label;
            this.ms = ms;
        }
    }

    /** A picture of the old note that animates as progress goes from 0 to 1. */
    abstract static class Effect extends Drawable {
        protected final Bitmap bitmap;
        protected final RectF from;
        protected float progress;

        Effect(Bitmap bitmap, RectF from) {
            this.bitmap = bitmap;
            this.from = from;
        }

        void setProgress(float value) {
            progress = value;
            invalidateSelf();
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static Effect create(Style style, Bitmap bitmap, RectF from, float density, float screenHeight, int[] colors) {
        switch (style) {
            case SMOKE: return new Fade(bitmap, from);
            case CRUMPLE: return new Crumple(bitmap, from, density, screenHeight);
            default: return new Dust(bitmap, from, density, colors);
        }
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    private static float easeIn(float t) {
        return t * t;
    }

    private static float easeOut(float t) {
        return 1 - (1 - t) * (1 - t);
    }

    /**
     * The note crumbles into specks from left to right. Each speck drifts up and away, shrinks
     * and fades, and glints in one of the note's tag colors as it goes.
     */
    static final class Dust extends Effect {
        private static final float TILE_DP = 6;
        private static final float LIFE = 0.5f; // share of the whole time one speck takes
        private final int cols;
        private final int rows;
        private final float tile;
        private final float[] delay;
        private final float[] driftX;
        private final float[] driftY;
        private final float[] spin;
        private final int[] glint;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint spark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect src = new Rect();
        private final RectF dst = new RectF();

        Dust(Bitmap bitmap, RectF from, float density, int[] colors) {
            super(bitmap, from);
            tile = TILE_DP * density;
            cols = (int) Math.ceil(bitmap.getWidth() / tile);
            rows = (int) Math.ceil(bitmap.getHeight() / tile);
            int n = cols * rows;
            delay = new float[n];
            driftX = new float[n];
            driftY = new float[n];
            spin = new float[n];
            glint = new int[n];
            Random random = new Random();
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    int i = r * cols + c;
                    // a ragged front sweeping from left to right
                    delay[i] = (1 - LIFE) * clamp(0.8f * c / cols + 0.2f * random.nextFloat());
                    driftX[i] = density * (30 + 70 * random.nextFloat());
                    driftY[i] = -density * (40 + 110 * random.nextFloat());
                    spin[i] = density * (random.nextFloat() - 0.5f) * 40;
                    glint[i] = colors[random.nextInt(colors.length)];
                }
            }
        }

        @Override
        public void draw(Canvas canvas) {
            float size = tile;
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    int i = r * cols + c;
                    float p = clamp((progress - delay[i]) / LIFE);
                    if (p >= 1) continue;
                    float e = easeOut(p);
                    float x = from.left + c * size + driftX[i] * e + spin[i] * (float) Math.sin(p * 6);
                    float y = from.top + r * size + driftY[i] * e;
                    float shrink = size * (1 - 0.6f * p);
                    src.set((int) (c * size), (int) (r * size),
                            (int) Math.min(bitmap.getWidth(), (c + 1) * size),
                            (int) Math.min(bitmap.getHeight(), (r + 1) * size));
                    dst.set(x, y, x + shrink, y + shrink);
                    paint.setAlpha((int) (255 * (1 - p) * (1 - p)));
                    canvas.drawBitmap(bitmap, src, dst, paint);
                    if (p > 0 && i % 3 == 0) { // a glint in a tag color
                        spark.setColor(glint[i]);
                        spark.setAlpha((int) (200 * 4 * p * (1 - p)));
                        canvas.drawCircle(x + shrink / 2, y + shrink / 2, shrink * 0.35f, spark);
                    }
                }
            }
        }
    }

    /** The note fades and swells a little while smoke takes its place. */
    static final class Fade extends Effect {
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF dst = new RectF();

        Fade(Bitmap bitmap, RectF from) {
            super(bitmap, from);
        }

        @Override
        public void draw(Canvas canvas) {
            float grow = 1 + 0.06f * easeOut(progress);
            float w = from.width() * grow;
            float h = from.height() * grow;
            dst.set(from.centerX() - w / 2, from.centerY() - h / 2 - 12 * progress,
                    from.centerX() + w / 2, from.centerY() + h / 2 - 12 * progress);
            paint.setAlpha((int) (255 * (1 - easeOut(progress))));
            canvas.drawBitmap(bitmap, null, dst, paint);
        }
    }

    /**
     * The note crumples into a ball like a sheet of paper, then drops off the bottom of the
     * screen, spinning.
     */
    static final class Crumple extends Effect {
        private static final int MESH_W = 10;
        private static final int MESH_H = 7;
        private static final float SQUEEZE = 0.5f; // share of the time spent crumpling
        private final float[] rest = new float[(MESH_W + 1) * (MESH_H + 1) * 2];
        private final float[] creases = new float[rest.length];
        private final float[] mesh = new float[rest.length];
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final ColorMatrix shade = new ColorMatrix();
        private final float fall;
        private final float spinDir;

        Crumple(Bitmap bitmap, RectF from, float density, float screenHeight) {
            super(bitmap, from);
            Random random = new Random();
            float w = bitmap.getWidth();
            float h = bitmap.getHeight();
            for (int y = 0, k = 0; y <= MESH_H; y++) {
                for (int x = 0; x <= MESH_W; x++, k += 2) {
                    rest[k] = w * x / MESH_W;
                    rest[k + 1] = h * y / MESH_H;
                    // each point folds toward the middle by its own amount, like paper
                    creases[k] = (random.nextFloat() - 0.5f) * w * 0.12f;
                    creases[k + 1] = (random.nextFloat() - 0.5f) * h * 0.12f;
                }
            }
            fall = screenHeight - from.top + density * 40;
            spinDir = random.nextBoolean() ? 1 : -1;
        }

        @Override
        public void draw(Canvas canvas) {
            float squeeze = easeOut(clamp(progress / SQUEEZE));
            float drop = easeIn(clamp((progress - SQUEEZE * 0.8f) / (1 - SQUEEZE * 0.8f)));
            float w = bitmap.getWidth();
            float h = bitmap.getHeight();
            float cx = w / 2;
            float cy = h / 2;
            // a ball about a quarter of the note's height, a little smaller across
            float ball = Math.min(w, h) * 0.32f;
            for (int k = 0; k < rest.length; k += 2) {
                float dx = rest[k] - cx;
                float dy = rest[k + 1] - cy;
                float targetX = dx / cx * ball * 0.5f + creases[k] * 0.6f;
                float targetY = dy / cy * ball * 0.5f + creases[k + 1] * 0.6f;
                float wobble = (float) Math.sin(squeeze * Math.PI); // creases show most mid-crumple
                mesh[k] = cx + dx + (targetX - dx) * squeeze + creases[k] * wobble;
                mesh[k + 1] = cy + dy + (targetY - dy) * squeeze + creases[k + 1] * wobble;
            }
            // darker as it folds, as creases catch shadow
            float light = 1 - 0.35f * squeeze;
            shade.setScale(light, light, light, 1);
            paint.setColorFilter(new ColorMatrixColorFilter(shade));
            paint.setAlpha((int) (255 * (1 - clamp((drop - 0.85f) / 0.15f))));
            int save = canvas.save();
            canvas.translate(from.left, from.top + fall * drop);
            canvas.rotate(spinDir * (squeeze * 25 + drop * 220), cx, cy);
            canvas.drawBitmapMesh(bitmap, MESH_W, MESH_H, mesh, 0, null, 0, paint);
            canvas.restoreToCount(save);
        }
    }
}
