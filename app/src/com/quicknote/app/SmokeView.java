package com.quicknote.app;

import android.content.Context;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Choreographer;
import android.view.TextureView;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Colored smoke left behind by a sent note: a small fluid simulation on the GPU.
 * A port of prototype/smoke.html, with the same parameters; tune it there first.
 * All GL work runs on its own thread, and only while the smoke is on screen.
 * If the phone cannot do it, sending works as before, just without smoke.
 */
final class SmokeView extends TextureView implements TextureView.SurfaceTextureListener {
    private static final String TAG = "QuickNote";

    // The prototype's parameters.
    private static final float DURATION_MS = 1550;
    private static final float PUFFS_PER_SECOND = 3 * 60; // the prototype made 3 a frame at 60 fps
    private static final float PUFF_SIZE = 0.08f;
    private static final float EMIT = 0.3f;
    private static final float WAKE = 0.8f;
    /** How fast smoke from a deleted note starts rising, in cells per second (before the wake). */
    private static final float DISSOLVE_LIFT = 90;
    /** Sideways the note pulls less, so the smoke lingers along its path as a tail. */
    private static final float SIDE_WAKE = 0.3f;
    /** Sideways the tail thins and narrows toward where the note started, over this share of its path. */
    private static final float TAPER = 0.5f;
    /** Sideways, hidden room behind the note as well, so clean air flows in off screen. */
    private static final float BEHIND = 0.5f;
    private static final float BUOYANCY = 3.2f;
    private static final float CURL = 60;
    private static final float TURBULENCE = 3;
    private static final float DYE_FADE = 0.9f;
    private static final float VEL_FADE = 1.35f;
    /** Hidden room past the edge the note leaves through, as a share of the screen: smoke drifts into it instead of bouncing. */
    private static final float ROOM = 1.5f;
    /** Share of the puffs placed anywhere at the start rather than along the trailing edge. */
    private static final float SPREAD_UP = 1;
    private static final float SPREAD_SIDE = 0;
    private static final float TOP_FADE = 20;
    private static final float DENSITY = 1.8f;
    private static final float LIGHT = 0.5f;
    private static final int SIM_RES = 128;
    private static final int DYE_RES = 512;
    private static final int PRESSURE_ITER = 20;

    /** Smoke color for a note without tags. */
    static final float[] NO_TAGS = {0.82f, 0.82f, 0.85f};

    private final HandlerThread thread = new HandlerThread("smoke");
    private final Handler gl;
    private final Renderer renderer = new Renderer();

    SmokeView(Context context) {
        super(context);
        setOpaque(false);
        setSurfaceTextureListener(this);
        thread.start();
        gl = new Handler(thread.getLooper());
    }

    /**
     * Starts smoke behind a text field at rect that flies off the screen in a direction over
     * flyMs, slowing down as it goes. Up fills the whole screen; sideways stays between
     * bandTop and bandBottom (screen pixels). colors holds r, g, b (0 to 1) for each tag.
     */
    void play(OverlayLayout.Push direction, RectF rect, float bandTop, float bandBottom, long flyMs,
            float[] colors) {
        RectF copy = new RectF(rect);
        gl.post(() -> renderer.start(direction, copy, bandTop, bandBottom, flyMs, colors, false));
    }

    /**
     * Turns the area of rect into smoke that rises gently, over ms: for a deleted note.
     * colors holds r, g, b (0 to 1) for each tag.
     */
    void dissolve(RectF rect, long ms, float[] colors) {
        RectF copy = new RectF(rect);
        gl.post(() -> renderer.start(OverlayLayout.Push.UP, copy, 0, 0, ms, colors, true));
    }

    /** Stops the thread and frees the GPU memory. The view cannot be used afterwards. */
    void shutdown() {
        gl.post(() -> {
            renderer.destroy();
            thread.quitSafely();
        });
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        gl.post(() -> renderer.attach(surface, width, height));
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        gl.post(() -> renderer.resize(width, height));
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        // Released on the GL thread once it has stopped drawing to it.
        gl.post(() -> {
            renderer.detach();
            surface.release();
        });
        return false;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surface) { }

    /** Everything below runs on the GL thread. */
    private static final class Renderer implements Choreographer.FrameCallback {
        private static final class Program {
            final int id;
            final Map<String, Integer> u = new HashMap<>();

            Program(int id) {
                this.id = id;
            }

            int u(String name) {
                Integer at = u.get(name);
                return at == null ? -1 : at;
            }
        }

        /** Two textures, read from one and drawn into the other, then swapped. */
        private static final class Field {
            final int w;
            final int h;
            int[] read;
            int[] write;

            Field(int w, int h, int internal, int format) {
                this.w = w;
                this.h = h;
                read = make(internal, format);
                write = make(internal, format);
            }

            /** {texture, framebuffer} */
            private int[] make(int internal, int format) {
                int[] t = new int[1];
                int[] f = new int[1];
                GLES30.glGenTextures(1, t, 0);
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0]);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
                GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internal, w, h, 0, format, GLES30.GL_HALF_FLOAT, null);
                GLES30.glGenFramebuffers(1, f, 0);
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, f[0]);
                GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                        GLES30.GL_TEXTURE_2D, t[0], 0);
                GLES30.glClearColor(0, 0, 0, 0);
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
                return new int[] {t[0], f[0]};
            }

            boolean complete() {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, read[1]);
                return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE;
            }

            void swap() {
                int[] t = read;
                read = write;
                write = t;
            }

            void delete() {
                GLES30.glDeleteTextures(2, new int[] {read[0], write[0]}, 0);
                GLES30.glDeleteFramebuffers(2, new int[] {read[1], write[1]}, 0);
            }
        }

        private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
        private EGLContext context = EGL14.EGL_NO_CONTEXT;
        private EGLConfig config;
        private EGLSurface surface = EGL14.EGL_NO_SURFACE;
        private boolean broken; // the phone cannot do it; stay off
        private final Map<String, Program> programs = new HashMap<>();
        private int quad;
        private int width;
        private int height;
        private Field vel, dye, prs, div, crl;
        private int simW, simH, dyeW, dyeH;
        private float aspect;
        // The simulation always runs "upward": its y axis is the direction the note leaves in.
        // Up: the whole screen. Sideways: the text field's band, turned on its side, walled
        // above and below and open at both ends.
        private OverlayLayout.Push direction;
        private float simYpx; // the simulation's length in screen pixels, hidden room included
        private float viewY0; // where the screen starts and how much of the length it is
        private float viewH;
        private float bandY;  // the visible band's bottom and height, as shares of the screen (y up)
        private float bandH;
        private float bandTop; // sideways band in screen pixels: screen top to the gesture field
        private float bandBottom;

        private boolean running;
        private long lastFrame;
        private float time;
        private float puffDebt;
        private RectF field;
        private float flyMs;
        private boolean dissolving; // smoke where the field is, which does not move
        private float[] colors;
        private final Random random = new Random();
        private int unit;

        void attach(SurfaceTexture texture, int w, int h) {
            if (broken) return;
            try {
                if (context == EGL14.EGL_NO_CONTEXT) createContext();
                surface = EGL14.eglCreateWindowSurface(display, config, texture, new int[] {EGL14.EGL_NONE}, 0);
                if (surface == EGL14.EGL_NO_SURFACE) throw new IllegalStateException("no window surface");
                makeCurrent();
                if (programs.isEmpty()) createPrograms();
                resize(w, h);
                if (field != null) startFrames(); // play() came before the surface
            } catch (RuntimeException e) {
                fail(e);
            }
        }

        void resize(int w, int h) {
            if (broken || surface == EGL14.EGL_NO_SURFACE || w == 0 || h == 0) return;
            if (w == width && h == height) return;
            width = w;
            height = h;
            if (field == null) return;
            try {
                configure();
            } catch (RuntimeException e) {
                fail(e);
            }
        }

        /** Sizes the simulation for the current direction and screen. */
        private void configure() {
            boolean up = direction == OverlayLayout.Push.UP;
            float across = up ? width : bandBottom - bandTop;
            float along = up ? height : width;
            float behind = up ? 0 : BEHIND;
            simYpx = along * (1 + ROOM + behind);
            viewH = along / simYpx;
            viewY0 = behind * along / simYpx;
            aspect = across / simYpx;
            bandY = up ? 0 : 1 - bandBottom / height;
            bandH = up ? 1 : across / height;
            // The same cell size in every direction: SIM_RES cells per screen height.
            simW = Math.max(8, Math.round(across / height * SIM_RES));
            simH = Math.round(simYpx / height * SIM_RES);
            dyeW = Math.max(8, Math.round(across / height * DYE_RES));
            dyeH = Math.round(simYpx / height * DYE_RES);
            resetFields();
        }

        void detach() {
            stopFrames();
            if (surface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                EGL14.eglDestroySurface(display, surface);
                surface = EGL14.EGL_NO_SURFACE;
            }
        }

        void destroy() {
            stopFrames();
            if (display == EGL14.EGL_NO_DISPLAY) return;
            if (surface != EGL14.EGL_NO_SURFACE) makeCurrent();
            deleteFields();
            detach();
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
            EGL14.eglTerminate(display);
            context = EGL14.EGL_NO_CONTEXT;
            display = EGL14.EGL_NO_DISPLAY;
        }

        void start(OverlayLayout.Push push, RectF rect, float top, float bottom, long ms, float[] tagColors,
                boolean inPlace) {
            if (broken) return;
            direction = push;
            dissolving = inPlace;
            field = rect;
            bandTop = top;
            bandBottom = bottom;
            flyMs = ms;
            colors = tagColors;
            time = 0;
            puffDebt = 0;
            if (surface == EGL14.EGL_NO_SURFACE) return; // starts once attached
            try {
                makeCurrent();
                configure();
                startFrames();
            } catch (RuntimeException e) {
                fail(e);
            }
        }

        private void fail(RuntimeException e) {
            Log.e(TAG, "Smoke is off: this phone could not run it", e);
            broken = true;
            stopFrames();
        }

        // EGL and GL setup

        private void createContext() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) throw new IllegalStateException("no EGL");
            int[] attributes = {
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_NONE};
            EGLConfig[] configs = new EGLConfig[1];
            int[] count = new int[1];
            if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0) {
                throw new IllegalStateException("no EGL config with alpha");
            }
            config = configs[0];
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                    new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
            if (context == EGL14.EGL_NO_CONTEXT) throw new IllegalStateException("no GLES 3 context");
        }

        private void makeCurrent() {
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                throw new IllegalStateException("eglMakeCurrent failed: " + EGL14.eglGetError());
            }
        }

        private void createPrograms() {
            String extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS);
            if (extensions == null || !extensions.contains("GL_EXT_color_buffer_half_float")
                    && !extensions.contains("GL_EXT_color_buffer_float")) {
                throw new IllegalStateException("cannot draw into half-float textures");
            }
            int vertex = compile(GLES30.GL_VERTEX_SHADER, SmokeShaders.VERTEX);
            for (String[] f : SmokeShaders.FRAGMENTS) {
                int id = GLES30.glCreateProgram();
                GLES30.glAttachShader(id, vertex);
                GLES30.glAttachShader(id, compile(GLES30.GL_FRAGMENT_SHADER, f[1]));
                GLES30.glBindAttribLocation(id, 0, "aPos");
                GLES30.glLinkProgram(id);
                int[] ok = new int[1];
                GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, ok, 0);
                if (ok[0] == 0) throw new IllegalStateException(f[0] + ": " + GLES30.glGetProgramInfoLog(id));
                Program p = new Program(id);
                int[] n = new int[1];
                GLES30.glGetProgramiv(id, GLES30.GL_ACTIVE_UNIFORMS, n, 0);
                for (int i = 0; i < n[0]; i++) {
                    String name = GLES30.glGetActiveUniform(id, i, new int[1], 0, new int[1], 0);
                    p.u.put(name.replace("[0]", ""), GLES30.glGetUniformLocation(id, name));
                }
                programs.put(f[0], p);
            }
            FloatBuffer triangle = ByteBuffer.allocateDirect(6 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            triangle.put(new float[] {-1, -1, 3, -1, -1, 3}).position(0);
            int[] b = new int[1];
            GLES30.glGenBuffers(1, b, 0);
            quad = b[0];
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quad);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 6 * 4, triangle, GLES30.GL_STATIC_DRAW);
        }

        private static int compile(int type, String source) {
            int id = GLES30.glCreateShader(type);
            GLES30.glShaderSource(id, source);
            GLES30.glCompileShader(id);
            int[] ok = new int[1];
            GLES30.glGetShaderiv(id, GLES30.GL_COMPILE_STATUS, ok, 0);
            if (ok[0] == 0) throw new IllegalStateException(GLES30.glGetShaderInfoLog(id));
            return id;
        }

        private void resetFields() {
            deleteFields();
            vel = new Field(simW, simH, GLES30.GL_RG16F, GLES30.GL_RG);
            prs = new Field(simW, simH, GLES30.GL_R16F, GLES30.GL_RED);
            div = new Field(simW, simH, GLES30.GL_R16F, GLES30.GL_RED);
            crl = new Field(simW, simH, GLES30.GL_R16F, GLES30.GL_RED);
            dye = new Field(dyeW, dyeH, GLES30.GL_RGBA16F, GLES30.GL_RGBA);
            if (!vel.complete() || !dye.complete() || !prs.complete()) {
                throw new IllegalStateException("half-float framebuffers are not supported");
            }
        }

        private void deleteFields() {
            for (Field f : new Field[] {vel, prs, div, crl, dye}) if (f != null) f.delete();
            vel = prs = div = crl = dye = null;
        }

        // Drawing passes

        private interface Uniforms {
            void set(Program p);
        }

        private void texture(Program p, String name, int texture) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture);
            GLES30.glUniform1i(p.u(name), unit++);
        }

        private void run(String name, int framebuffer, int w, int h, Uniforms set) {
            Program p = programs.get(name);
            GLES30.glUseProgram(p.id);
            unit = 0;
            GLES30.glUniform2f(p.u("texel"), 1f / w, 1f / h);
            set.set(p);
            GLES30.glViewport(0, 0, w, h);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quad);
            GLES30.glEnableVertexAttribArray(0);
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);
        }

        private void splat(Field f, float x, float y, float radius, float a, float b, float c, float d) {
            run("splat", f.write[1], f.w, f.h, p -> {
                texture(p, "src", f.read[0]);
                GLES30.glUniform2f(p.u("point"), x, y);
                GLES30.glUniform1f(p.u("radius"), radius);
                GLES30.glUniform4f(p.u("value"), a, b, c, d);
                GLES30.glUniform1f(p.u("aspect"), aspect);
            });
            f.swap();
        }

        /** How far the text field has flown at a moment, from 0 to its whole distance. */
        private float travelled(float ms) {
            float k = Math.min(1, ms / flyMs);
            float eased = 1 - (float) Math.pow(1 - k, 3); // DecelerateInterpolator(1.5)
            float distance = direction == OverlayLayout.Push.UP ? field.bottom : width;
            return distance * eased;
        }

        /** The text field's trailing edge at a moment: y in pixels going up, or x going sideways. */
        private float edgeAt(float ms) {
            float d = travelled(ms);
            switch (direction) {
                case RIGHT: return field.left + d;
                case LEFT: return field.right - d;
                default: return field.bottom - d;
            }
        }

        /** Share of the path travelled, 0 to 1. */
        private float edge(float ms) {
            return travelled(ms) / width;
        }

        /** Sideways smoke strength along the path: thin where the note started, full later. */
        private static float taper(float done) {
            return TAPER > 0 ? (float) Math.pow(Math.min(1, done / TAPER), 1.5) : 1;
        }

        private boolean open() {
            return direction != OverlayLayout.Push.UP;
        }

        private void step(float dt) {
            float ms = time * 1000;
            if (ms < flyMs) { // puffs while the field flies: anywhere, or along its trailing edge
                float now = edgeAt(ms);
                float before = edgeAt(Math.max(0, ms - dt * 1000));
                float speed = Math.abs(now - before) / dt / ((float) height / SIM_RES); // cells per second
                boolean up = direction == OverlayLayout.Push.UP;
                float spread = up ? SPREAD_UP : SPREAD_SIDE;
                puffDebt += PUFFS_PER_SECOND * dt;
                for (; puffDebt >= 1; puffDebt--) {
                    float x;
                    float y;
                    float amountScale = 1;
                    if (dissolving) { // anywhere on the field, rising gently
                        x = (field.left + field.width() * random.nextFloat()) / width;
                        y = (height - field.top - field.height() * random.nextFloat()) / simYpx;
                        speed = DISSOLVE_LIFT;
                    } else if (random.nextFloat() < spread) {
                        x = random.nextFloat();
                        y = viewY0 + random.nextFloat() * viewH;
                    } else {
                        float along = random.nextFloat(); // along the edge
                        float taper = up ? 1 : taper(edge(ms));
                        float edge = now + (before - now) * random.nextFloat(); // over this frame's travel
                        if (up) {
                            x = (field.left + field.width() * along) / width;
                            y = (height - edge) / simYpx;
                        } else {
                            // narrow where the note started, full height later on
                            along = 0.5f + (along - 0.5f) * (0.25f + 0.75f * (float) Math.sqrt(taper));
                            x = (bandBottom - field.top - field.height() * along) / (bandBottom - bandTop);
                            y = viewY0 + (direction == OverlayLayout.Push.RIGHT ? edge : width - edge) / simYpx;
                        }
                        amountScale = taper;
                    }
                    int c = random.nextInt(colors.length / 3) * 3;
                    float size = PUFF_SIZE * (0.6f + 0.8f * random.nextFloat()) * height / simYpx;
                    float amount = EMIT * (0.5f + random.nextFloat()) * amountScale;
                    splat(dye, x, y, size, colors[c] * amount, colors[c + 1] * amount, colors[c + 2] * amount, amount);
                    float side = (random.nextFloat() - 0.5f) * 2 * TURBULENCE * 120;
                    float lift = speed * (up ? WAKE : SIDE_WAKE) * (0.5f + random.nextFloat());
                    splat(vel, x, y, size * 1.3f, side, lift, 0, 0);
                }
            }
            run("curl", crl.write[1], simW, simH, p -> texture(p, "vel", vel.read[0]));
            crl.swap();
            run("force", vel.write[1], simW, simH, p -> {
                texture(p, "vel", vel.read[0]);
                texture(p, "curl", crl.read[0]);
                texture(p, "dye", dye.read[0]);
                GLES30.glUniform1f(p.u("strength"), CURL);
                GLES30.glUniform1f(p.u("buoy"), BUOYANCY);
                GLES30.glUniform1f(p.u("dt"), dt);
            });
            vel.swap();
            run("divergence", div.write[1], simW, simH, p -> {
                texture(p, "vel", vel.read[0]);
                GLES30.glUniform1f(p.u("open"), open() ? 1 : 0);
            });
            div.swap();
            run("scale", prs.write[1], simW, simH, p -> {
                texture(p, "src", prs.read[0]);
                GLES30.glUniform1f(p.u("k"), 0.8f);
            });
            prs.swap();
            for (int i = 0; i < PRESSURE_ITER; i++) {
                run("pressure", prs.write[1], simW, simH, p -> {
                    texture(p, "p", prs.read[0]);
                    texture(p, "div", div.read[0]);
                    GLES30.glUniform1f(p.u("open"), open() ? 1 : 0);
                });
                prs.swap();
            }
            run("gradient", vel.write[1], simW, simH, p -> {
                texture(p, "p", prs.read[0]);
                texture(p, "vel", vel.read[0]);
                GLES30.glUniform1f(p.u("open"), open() ? 1 : 0);
            });
            vel.swap();
            advect(vel, VEL_FADE, TOP_FADE * 0.6f, dt);
            advect(dye, DYE_FADE, TOP_FADE, dt);
            time += dt;
        }

        private void advect(Field f, float fade, float edge, float dt) {
            run("advect", f.write[1], f.w, f.h, p -> {
                texture(p, "vel", vel.read[0]);
                texture(p, "src", f.read[0]);
                GLES30.glUniform2f(p.u("simTexel"), 1f / simW, 1f / simH);
                GLES30.glUniform1f(p.u("dt"), dt);
                GLES30.glUniform1f(p.u("fade"), fade);
                GLES30.glUniform1f(p.u("edge"), edge);
                GLES30.glUniform1f(p.u("edgeStart"), ROOM > 0 ? viewY0 + viewH : 0.82f);
                GLES30.glUniform1f(p.u("open"), open() ? 1 : 0);
            });
            f.swap();
        }

        private void draw(boolean clearOnly) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
            GLES30.glViewport(0, 0, width, height);
            GLES30.glClearColor(0, 0, 0, 0);
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
            if (!clearOnly) {
                float ms = time * 1000;
                float fade = Math.max(0, Math.min(1, (DURATION_MS - ms) / (DURATION_MS * 0.4f)));
                run("display", 0, width, height, p -> {
                    texture(p, "dye", dye.read[0]);
                    GLES30.glUniform2f(p.u("dyeTexel"), 1f / dyeW, 1f / dyeH);
                    GLES30.glUniform1f(p.u("viewH"), viewH);
                    GLES30.glUniform1f(p.u("viewY0"), viewY0);
                    GLES30.glUniform2f(p.u("band"), bandY, bandH);
                    GLES30.glUniform1f(p.u("dir"), direction == OverlayLayout.Push.RIGHT ? 1
                            : direction == OverlayLayout.Push.LEFT ? 2 : 0);
                    GLES30.glUniform1f(p.u("density"), DENSITY);
                    GLES30.glUniform1f(p.u("light"), LIGHT);
                    GLES30.glUniform1f(p.u("fade"), fade);
                });
            }
            EGL14.eglSwapBuffers(display, surface);
        }

        // Frame loop

        private void startFrames() {
            if (running) return;
            running = true;
            lastFrame = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }

        private void stopFrames() {
            if (!running) return;
            running = false;
            Choreographer.getInstance().removeFrameCallback(this);
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running || surface == EGL14.EGL_NO_SURFACE) return;
            try {
                float dt = lastFrame == 0 ? 1 / 60f : Math.min(1 / 30f, (frameTimeNanos - lastFrame) / 1e9f);
                lastFrame = frameTimeNanos;
                if (time * 1000 >= DURATION_MS) {
                    draw(true); // leave nothing behind
                    running = false;
                    field = null;
                    return;
                }
                step(dt);
                draw(false);
                Choreographer.getInstance().postFrameCallback(this);
            } catch (RuntimeException e) {
                fail(e);
            }
        }
    }
}
