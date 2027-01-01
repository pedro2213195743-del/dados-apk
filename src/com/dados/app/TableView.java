package com.dados.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Random;

/**
 * Mesa de casino con dados en 3D real: cubos con orientación 3D que giran,
 * ruedan arista sobre arista y caen sobre una cara. El resultado es la cara
 * que queda hacia arriba. Incluye sombras, partículas y resultado animado.
 */
public class TableView extends View {

    static final class Die {
        float x, y, vx, vy, z, vz;      // posición en la mesa (z = altura de la base)
        final float[] R = {1, 0, 0, 0, 1, 0, 0, 0, 1};  // orientación (cuerpo → mundo)
        float wx, wy, wz;               // velocidad angular (rad/s)
        boolean resting = true;
        long lastSound;
        float popT = 1f;
        float sx, sy;                   // centro proyectado en pantalla
    }

    static final class Particle {
        float x, y, vx, vy, rot, vr, life, max, size;
        int color, type; // 0 polvo, 1 confeti, 2 destello
    }

    // Caras del cubo: índices de esquinas (bit0 = +x, bit1 = +y, bit2 = +z), en sentido antihorario visto desde fuera.
    private static final int[][] FACE_CORNERS = {
            {4, 5, 7, 6},  // +Z
            {0, 2, 3, 1},  // -Z
            {1, 3, 7, 5},  // +X
            {0, 4, 6, 2},  // -X
            {2, 6, 7, 3},  // +Y
            {0, 1, 5, 4},  // -Y
    };
    // Caras opuestas suman 7, como en un dado real.
    private static final int[] FACE_VALUE = {1, 6, 3, 4, 2, 5};
    private static final int[] FACE_AXIS = {2, 2, 0, 0, 1, 1};
    private static final float[] FACE_SIGN = {1, -1, 1, -1, 1, -1};

    private static final int[] CONFETTI = {0xFFFFD54F, 0xFFFFF8E1, 0xFFE53935, 0xFF66BB6A, 0xFF42A5F5, 0xFFFFB300};
    private static final float POP = 0.35f;
    private static final float TILT = 0.38f;   // inclinación de cámara: deja ver el costado de los dados
    private static final float LX = -0.4f, LY = 0.2f, LZ = 0.89f;  // luz desde arriba, algo a la izquierda
    private static final Comparator<Die> DEPTH = (a, b) -> Float.compare(a.y + a.z * 1.5f, b.y + b.z * 1.5f);

    private final float d;
    private final Random rnd = new Random();
    private final ArrayList<Die> dice = new ArrayList<>();
    private final ArrayList<Die> order = new ArrayList<>();
    private final ArrayList<Particle> particles = new ArrayList<>();
    private Sfx sfx;
    private int count = 2;

    private final RectF outer = new RectF(), felt = new RectF(), dst = new RectF();
    private final Path feltPath = new Path();
    private float S, camZ, vpX, vpY;
    private final Bitmap[] faces = new Bitmap[7];
    private Bitmap shadowBmp, glowBmp;
    private final Bitmap noise;
    private final float[] cornersX = new float[8], cornersY = new float[8];
    private final float[] srcPts = new float[8], dstPts = new float[8];
    private final Matrix faceMatrix = new Matrix();

    private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shadowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint glowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint woodPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint feltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint noisePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint inlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint railHi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint[] inner = {new Paint(), new Paint(), new Paint(), new Paint()};
    private final Paint logoPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bigPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smallPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bannerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint partPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ColorFilter[] shades = new ColorFilter[33];

    private boolean rolling;
    private long lastFrame;
    private String resultText, detailText, banner;
    private int resultTotal;
    private float resultT = 99f;
    private boolean special;

    private VelocityTracker vt;
    private float downX, downY;

    public TableView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        for (int i = 0; i <= 32; i++) {
            int v = Math.round(255 * i / 32f);
            shades[i] = new LightingColorFilter(Color.rgb(v, v, v), 0);
        }
        // textura de fieltro
        noise = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        int[] px = new int[128 * 128];
        for (int i = 0; i < px.length; i++) {
            px[i] = rnd.nextBoolean()
                    ? Color.argb(rnd.nextInt(14), 255, 255, 255)
                    : Color.argb(rnd.nextInt(24), 0, 0, 0);
        }
        noise.setPixels(px, 0, 128, 0, 0, 128, 128);
        noisePaint.setShader(new BitmapShader(noise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));

        Typeface serif = Typeface.create(Typeface.SERIF, Typeface.BOLD);
        inlayPaint.setStyle(Paint.Style.STROKE);
        inlayPaint.setStrokeWidth(1.5f * d);
        inlayPaint.setColor(0xFFD4AF37);
        railHi.setStyle(Paint.Style.STROKE);
        railHi.setStrokeWidth(1.2f * d);
        railHi.setColor(0x55FFE0B2);

        logoPaint.setTextAlign(Paint.Align.CENTER);
        logoPaint.setTypeface(serif);
        logoPaint.setTextSize(44 * d);
        logoPaint.setLetterSpacing(0.35f);
        logoPaint.setColor(0x1CFFE9A8);

        bigPaint.setTextAlign(Paint.Align.CENTER);
        bigPaint.setTypeface(serif);
        bigPaint.setTextSize(64 * d);
        bigPaint.setShadowLayer(8 * d, 0, 3 * d, 0xAA000000);

        smallPaint.setTextAlign(Paint.Align.CENTER);
        smallPaint.setTextSize(16 * d);
        smallPaint.setLetterSpacing(0.08f);
        smallPaint.setColor(0xE6F5EBD0);
        smallPaint.setShadowLayer(4 * d, 0, 1 * d, 0xAA000000);

        bannerPaint.setTextAlign(Paint.Align.CENTER);
        bannerPaint.setTypeface(serif);
        bannerPaint.setTextSize(28 * d);
        bannerPaint.setLetterSpacing(0.12f);
        bannerPaint.setColor(0xFFFFE082);
        bannerPaint.setShadowLayer(14 * d, 0, 0, 0xFFFF6F00);

        setContentDescription("Mesa de dados. Toca para lanzar.");
    }

    void setSfx(Sfx s) { sfx = s; }

    int getCount() { return count; }

    void setCount(int n) {
        count = Math.max(1, Math.min(6, n));
        if (getWidth() > 0) layoutDice();
    }

    // ---------------------------------------------------------------- tamaño y bitmaps

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = 8 * d, rail = 16 * d;
        outer.set(pad, pad, w - pad, h - pad);
        felt.set(outer.left + rail, outer.top + rail, outer.right - rail, outer.bottom - rail);
        feltPath.reset();
        feltPath.addRoundRect(felt, 18 * d, 18 * d, Path.Direction.CW);
        S = Math.min(66 * d, felt.width() / 4.8f);
        camZ = h * 2.6f;
        vpX = felt.centerX();
        vpY = felt.bottom + felt.height() * 0.15f;

        woodPaint.setShader(new LinearGradient(0, outer.top, 0, outer.bottom,
                new int[]{0xFF8D6E63, 0xFF5D4037, 0xFF4E342E, 0xFF3E2723}, null, Shader.TileMode.CLAMP));
        feltPaint.setShader(new RadialGradient(felt.centerX(), felt.centerY() * 0.92f,
                Math.max(felt.width(), felt.height()) * 0.72f,
                new int[]{0xFF2E8B57, 0xFF1B6B3A, 0xFF0B3D22}, new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        float sh = 24 * d;
        inner[0].setShader(new LinearGradient(0, felt.top, 0, felt.top + sh, 0x99000000, 0, Shader.TileMode.CLAMP));
        inner[1].setShader(new LinearGradient(0, felt.bottom, 0, felt.bottom - sh * 0.6f, 0x66000000, 0, Shader.TileMode.CLAMP));
        inner[2].setShader(new LinearGradient(felt.left, 0, felt.left + sh * 0.8f, 0, 0x80000000, 0, Shader.TileMode.CLAMP));
        inner[3].setShader(new LinearGradient(felt.right, 0, felt.right - sh * 0.8f, 0, 0x80000000, 0, Shader.TileMode.CLAMP));

        buildBitmaps();
        layoutDice();
    }

    private void buildBitmaps() {
        int res = Math.max(16, Math.round(S * 1.6f));
        for (int v = 1; v <= 6; v++) faces[v] = renderFace(v, res);
        srcPts[0] = 0;   srcPts[1] = 0;
        srcPts[2] = res; srcPts[3] = 0;
        srcPts[4] = res; srcPts[5] = res;
        srcPts[6] = 0;   srcPts[7] = res;

        int sres = Math.round(S * 1.6f);
        shadowBmp = Bitmap.createBitmap(sres, sres, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(shadowBmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xDD000000);
        p.setMaskFilter(new BlurMaskFilter(S * 0.1f, BlurMaskFilter.Blur.NORMAL));
        float m = (sres - S) / 2f;
        c.drawRoundRect(new RectF(m, m, m + S, m + S), S * 0.15f, S * 0.15f, p);

        int gres = Math.round(S * 2f);
        glowBmp = Bitmap.createBitmap(gres, gres, Bitmap.Config.ARGB_8888);
        c = new Canvas(glowBmp);
        p.setColor(0xFFFFC107);
        p.setMaskFilter(new BlurMaskFilter(S * 0.2f, BlurMaskFilter.Blur.NORMAL));
        m = (gres - S * 1.15f) / 2f;
        c.drawRoundRect(new RectF(m, m, gres - m, gres - m), S * 0.25f, S * 0.25f, p);
    }

    /** Una cara del dado: cuadrada y opaca, con bisel en los bordes para simular aristas redondeadas. */
    private Bitmap renderFace(int v, int s) {
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        // base (arista)
        c.drawColor(0xFFC9BFAE);
        // bisel: degradado de la arista hacia el centro
        float in = s * 0.07f;
        float r = s * 0.16f;
        RectF face = new RectF(in, in, s - in, s - in);
        p.setColor(0xFFDCD3C3);
        c.drawRoundRect(new RectF(in * 0.45f, in * 0.45f, s - in * 0.45f, s - in * 0.45f), r * 1.2f, r * 1.2f, p);
        p.setShader(new RadialGradient(s * 0.42f, s * 0.38f, s * 0.75f, 0xFFFFFDF6, 0xFFEDE5D6, Shader.TileMode.CLAMP));
        c.drawRoundRect(face, r, r, p);
        p.setShader(null);

        float a = s * 0.27f, mm = s * 0.5f, bb = s * 0.73f;
        float pr = s * 0.082f;
        float[] xy;
        switch (v) {
            case 1: xy = new float[]{mm, mm}; break;
            case 2: xy = new float[]{a, a, bb, bb}; break;
            case 3: xy = new float[]{a, a, mm, mm, bb, bb}; break;
            case 4: xy = new float[]{a, a, bb, a, a, bb, bb, bb}; break;
            case 5: xy = new float[]{a, a, bb, a, mm, mm, a, bb, bb, bb}; break;
            default: xy = new float[]{a, a, bb, a, a, mm, bb, mm, a, bb, bb, bb}; break;
        }
        boolean red = v == 1;
        float rr = red ? pr * 1.7f : pr;
        for (int i = 0; i < xy.length; i += 2) {
            float cx = xy[i], cy = xy[i + 1];
            // reflejo inferior del hueco (pip cóncavo)
            p.setShader(null);
            p.setColor(0xCCFFFFFF);
            c.drawCircle(cx + rr * 0.12f, cy + rr * 0.12f, rr * 1.04f, p);
            int inC = red ? 0xFF5A0000 : 0xFF050505;
            int outC = red ? 0xFFD32F2F : 0xFF3A3A3A;
            p.setShader(new RadialGradient(cx - rr * 0.25f, cy - rr * 0.25f, rr * 1.25f, inC, outC, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rr, p);
        }
        return b;
    }

    private void layoutDice() {
        dice.clear();
        int cols = Math.min(count, 3);
        int rows = (count + cols - 1) / cols;
        float gap = S * 1.6f;
        for (int i = 0; i < count; i++) {
            Die die = new Die();
            int row = i / cols, col = i % cols;
            int inRow = Math.min(cols, count - row * cols);
            die.x = felt.centerX() + (col - (inRow - 1) / 2f) * gap;
            die.y = felt.centerY() + S * 0.5f + (row - (rows - 1) / 2f) * gap;
            randomRotation(die.R);
            alignToFace(die.R, 1f);
            dice.add(die);
        }
        rolling = false;
        resultText = null;
        special = false;
        invalidate();
    }

    // ---------------------------------------------------------------- matemáticas 3D

    /** Rotación aleatoria uniforme (cuaternión de Shoemake). */
    private void randomRotation(float[] R) {
        double u1 = rnd.nextDouble(), u2 = rnd.nextDouble() * Math.PI * 2, u3 = rnd.nextDouble() * Math.PI * 2;
        double a = Math.sqrt(1 - u1), b = Math.sqrt(u1);
        float qx = (float) (a * Math.sin(u2)), qy = (float) (a * Math.cos(u2));
        float qz = (float) (b * Math.sin(u3)), qw = (float) (b * Math.cos(u3));
        R[0] = 1 - 2 * (qy * qy + qz * qz); R[1] = 2 * (qx * qy - qz * qw);     R[2] = 2 * (qx * qz + qy * qw);
        R[3] = 2 * (qx * qy + qz * qw);     R[4] = 1 - 2 * (qx * qx + qz * qz); R[5] = 2 * (qy * qz - qx * qw);
        R[6] = 2 * (qx * qz - qy * qw);     R[7] = 2 * (qy * qz + qx * qw);     R[8] = 1 - 2 * (qx * qx + qy * qy);
    }

    /** R = Rot(eje, ángulo) · R (fórmula de Rodrigues). El eje debe ser unitario. */
    private static void rotate(float[] R, float kx, float ky, float kz, float ang) {
        float c = (float) Math.cos(ang), s = (float) Math.sin(ang), t = 1 - c;
        float m0 = t * kx * kx + c,      m1 = t * kx * ky - s * kz, m2 = t * kx * kz + s * ky;
        float m3 = t * kx * ky + s * kz, m4 = t * ky * ky + c,      m5 = t * ky * kz - s * kx;
        float m6 = t * kx * kz - s * ky, m7 = t * ky * kz + s * kx, m8 = t * kz * kz + c;
        for (int col = 0; col < 3; col++) {
            float r0 = R[col], r1 = R[3 + col], r2 = R[6 + col];
            R[col]     = m0 * r0 + m1 * r1 + m2 * r2;
            R[3 + col] = m3 * r0 + m4 * r1 + m5 * r2;
            R[6 + col] = m6 * r0 + m7 * r1 + m8 * r2;
        }
    }

    /** Re-ortonormaliza R (Gram-Schmidt) para evitar deriva numérica. */
    private static void orthonormalize(float[] R) {
        float ax = R[0], ay = R[3], az = R[6];
        float l = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        ax /= l; ay /= l; az /= l;
        float bx = R[1], by = R[4], bz = R[7];
        float dot = ax * bx + ay * by + az * bz;
        bx -= dot * ax; by -= dot * ay; bz -= dot * az;
        l = (float) Math.sqrt(bx * bx + by * by + bz * bz);
        bx /= l; by /= l; bz /= l;
        R[0] = ax; R[3] = ay; R[6] = az;
        R[1] = bx; R[4] = by; R[7] = bz;
        R[2] = ay * bz - az * by;
        R[5] = az * bx - ax * bz;
        R[8] = ax * by - ay * bx;
    }

    /** Índice (0..5) de la cara que mira hacia arriba. */
    private static int upFace(float[] R) {
        int best = 0;
        float bestZ = -2f;
        for (int f = 0; f < 6; f++) {
            float z = R[6 + FACE_AXIS[f]] * FACE_SIGN[f];
            if (z > bestZ) { bestZ = z; best = f; }
        }
        return best;
    }

    private static int value(Die die) { return FACE_VALUE[upFace(die.R)]; }

    /** Gira el dado una fracción del camino para que la cara más alta quede plana. Devuelve el ángulo restante. */
    private static float alignToFace(float[] R, float frac) {
        int f = upFace(R);
        int ax = FACE_AXIS[f];
        float sg = FACE_SIGN[f];
        float nx = R[ax] * sg, ny = R[3 + ax] * sg, nz = R[6 + ax] * sg;
        // eje = n × Z
        float kx = ny, ky = -nx;
        float sn = (float) Math.sqrt(kx * kx + ky * ky);
        float ang = (float) Math.atan2(sn, nz);
        if (sn > 1e-6f) rotate(R, kx / sn, ky / sn, 0f, ang * frac);
        return ang * (1f - frac);
    }

    // ---------------------------------------------------------------- lanzamientos

    private void startRoll() {
        rolling = true;
        resultText = null;
        special = false;
        for (Die die : dice) { die.resting = false; die.popT = 1f; }
        setContentDescription("Lanzando dados");
        invalidate();
    }

    private void randomSpin(Die die, float min, float max) {
        float x = rnd.nextFloat() - 0.5f, y = rnd.nextFloat() - 0.5f, z = (rnd.nextFloat() - 0.5f) * 0.6f;
        float l = (float) Math.sqrt(x * x + y * y + z * z) + 1e-4f;
        float m = min + rnd.nextFloat() * (max - min);
        die.wx = x / l * m; die.wy = y / l * m; die.wz = z / l * m;
    }

    /** Lanzamiento desde abajo, como desde la mano. */
    void throwDice() {
        if (dice.isEmpty()) return;
        startRoll();
        int n = dice.size();
        for (int i = 0; i < n; i++) {
            Die die = dice.get(i);
            die.x = clampX(felt.centerX() + (i - (n - 1) / 2f) * S * 1.1f + (rnd.nextFloat() - 0.5f) * S * 0.4f);
            die.y = felt.bottom - S * 0.8f - rnd.nextFloat() * S * 0.3f;
            die.vx = (rnd.nextFloat() - 0.5f) * 1100 * d;
            die.vy = -(1500 + rnd.nextFloat() * 900) * d;
            die.z = 20 * d;
            die.vz = (900 + rnd.nextFloat() * 500) * d;
            randomRotation(die.R);
            randomSpin(die, 12f, 24f);
        }
        if (sfx != null) { sfx.whoosh(); sfx.haptic(20, 90); }
    }

    /** Lanzamiento con gesto de deslizar. */
    private void fling(float fvx, float fvy) {
        startRoll();
        float sp = (float) Math.hypot(fvx, fvy);
        float max = 4000 * d;
        if (sp > max) { fvx *= max / sp; fvy *= max / sp; sp = max; }
        for (Die die : dice) {
            die.vx = fvx * (0.75f + rnd.nextFloat() * 0.5f) + (rnd.nextFloat() - 0.5f) * 400 * d;
            die.vy = fvy * (0.75f + rnd.nextFloat() * 0.5f) + (rnd.nextFloat() - 0.5f) * 400 * d;
            die.z = Math.max(die.z, 10 * d);
            die.vz = 600 * d + sp * 0.25f * (0.7f + rnd.nextFloat() * 0.6f);
            randomSpin(die, 10f, 22f);
        }
        if (sfx != null) { sfx.whoosh(); sfx.haptic(20, 90); }
    }

    /**
     * Aceleración lineal del teléfono en coordenadas de pantalla (m/s²).
     * Los dados se mueven al revés que el teléfono por inercia, como en un cubilete.
     */
    void shake(float ax, float ay, float mag, float dt) {
        if (dice.isEmpty()) return;
        if (!rolling && mag < 6f) return;   // un gesto decidido para empezar
        if (rolling && mag < 2f) return;
        if (!rolling) { startRoll(); if (sfx != null) sfx.haptic(25, 120); }
        float k = 420 * d;
        float cap = 3200 * d;
        for (Die die : dice) {
            float f = 0.75f + rnd.nextFloat() * 0.5f;
            die.vx += (ax * k * dt * f) + (rnd.nextFloat() - 0.5f) * mag * 10 * d;
            die.vy += (ay * k * dt * f) + (rnd.nextFloat() - 0.5f) * mag * 10 * d;
            float sp = (float) Math.hypot(die.vx, die.vy);
            if (sp > cap) { die.vx *= cap / sp; die.vy *= cap / sp; }
            if (mag > 6f && die.z <= 0f) {
                die.vz = Math.max(die.vz, (250 + mag * 28) * d * (0.6f + rnd.nextFloat() * 0.6f));
            }
            die.wx += (rnd.nextFloat() - 0.5f) * mag * 0.9f;
            die.wy += (rnd.nextFloat() - 0.5f) * mag * 0.9f;
            die.wz += (rnd.nextFloat() - 0.5f) * mag * 0.4f;
            die.resting = false;
        }
        invalidate();
    }

    private float clampX(float x) {
        return Math.max(felt.left + S * 0.7f, Math.min(felt.right - S * 0.7f, x));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);
                downX = e.getX();
                downY = e.getY();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (vt != null) vt.addMovement(e);
                return true;
            case MotionEvent.ACTION_UP:
                if (vt != null) {
                    vt.addMovement(e);
                    vt.computeCurrentVelocity(1000);
                    float fvx = vt.getXVelocity(), fvy = vt.getYVelocity();
                    vt.recycle();
                    vt = null;
                    float moved = (float) Math.hypot(e.getX() - downX, e.getY() - downY);
                    if (Math.hypot(fvx, fvy) > 700 * d && moved > 24 * d) fling(fvx, fvy);
                    else if (moved < 24 * d) performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (vt != null) { vt.recycle(); vt = null; }
                return true;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        throwDice();
        return true;
    }

    // ---------------------------------------------------------------- física

    private float pan(float x) {
        return (x - felt.centerX()) / (felt.width() / 2f);
    }

    private void kick(Die die, float amount) {
        die.wx += (rnd.nextFloat() - 0.5f) * amount;
        die.wy += (rnd.nextFloat() - 0.5f) * amount;
        die.wz += (rnd.nextFloat() - 0.5f) * amount * 0.5f;
    }

    private void step(float h) {
        float g = 3200 * d;
        float half = S * 0.62f;
        long now = SystemClock.uptimeMillis();
        for (Die die : dice) {
            if (die.resting) continue;
            // salto / gravedad
            if (die.z > 0f || die.vz > 0f) {
                die.vz -= g * h;
                die.z += die.vz * h;
                if (die.z <= 0f) {
                    die.z = 0f;
                    float imp = -die.vz;
                    if (imp > 160 * d) {
                        die.vz = imp * 0.36f;
                        die.z = 0.01f;
                        if (now - die.lastSound > 35) {
                            die.lastSound = now;
                            if (sfx != null) {
                                sfx.land(imp / (1400 * d), pan(die.x));
                                sfx.haptic(12, (int) Math.min(200, 40 + imp / d * 0.12f));
                            }
                        }
                        if (imp > 420 * d) dust(die.x, die.y);
                        kick(die, imp / d * 0.012f);
                    } else {
                        die.vz = 0f;
                    }
                }
            }
            boolean air = die.z > 0f;
            float sp = (float) Math.hypot(die.vx, die.vy);
            // fricción
            if (!air && sp > 0f) {
                float ns = Math.max(0f, sp - 750 * d * h) * (1f - 1.3f * h);
                die.vx *= ns / sp;
                die.vy *= ns / sp;
            } else if (air) {
                die.vx *= (1f - 0.15f * h);
                die.vy *= (1f - 0.15f * h);
            }
            die.x += die.vx * h;
            die.y += die.vy * h;

            // bordes de madera
            float imp = 0f;
            if (die.x - half < felt.left)   { die.x = felt.left + half;   if (die.vx < 0) { imp = -die.vx; die.vx = -die.vx * 0.55f; } }
            if (die.x + half > felt.right)  { die.x = felt.right - half;  if (die.vx > 0) { imp = die.vx;  die.vx = -die.vx * 0.55f; } }
            if (die.y - half < felt.top)    { die.y = felt.top + half;    if (die.vy < 0) { imp = Math.max(imp, -die.vy); die.vy = -die.vy * 0.55f; } }
            if (die.y + half > felt.bottom) { die.y = felt.bottom - half; if (die.vy > 0) { imp = Math.max(imp, die.vy);  die.vy = -die.vy * 0.55f; } }
            if (imp > 90 * d) {
                kick(die, imp / d * 0.015f);
                if (now - die.lastSound > 35 && sfx != null) {
                    die.lastSound = now;
                    sfx.wood(imp / (1800 * d), pan(die.x));
                    sfx.haptic(10, (int) Math.min(220, 30 + imp / d * 0.1f));
                }
            }

            // rotación 3D
            sp = (float) Math.hypot(die.vx, die.vy);
            float tilt = 0f;
            if (!air) {
                if (sp > 170 * d) {
                    // rueda arista sobre arista en la dirección del movimiento
                    float r = S * 0.62f;
                    float tx = -die.vy / r, ty = die.vx / r;
                    float bl = Math.min(1f, 9f * h);
                    die.wx += (tx - die.wx) * bl;
                    die.wy += (ty - die.wy) * bl;
                    die.wz *= (1f - 2.5f * h);
                } else {
                    // pierde impulso y cae sobre la cara más cercana
                    die.wx *= Math.max(0f, 1f - 12f * h);
                    die.wy *= Math.max(0f, 1f - 12f * h);
                    die.wz *= Math.max(0f, 1f - 5f * h);
                    tilt = alignToFace(die.R, Math.min(1f, 10f * h));
                }
            } else {
                die.wx *= (1f - 0.1f * h);
                die.wy *= (1f - 0.1f * h);
                die.wz *= (1f - 0.1f * h);
            }
            float wl = (float) Math.sqrt(die.wx * die.wx + die.wy * die.wy + die.wz * die.wz);
            if (wl > 35f) { die.wx *= 35f / wl; die.wy *= 35f / wl; die.wz *= 35f / wl; wl = 35f; }
            if (wl > 1e-4f) rotate(die.R, die.wx / wl, die.wy / wl, die.wz / wl, wl * h);
            orthonormalize(die.R);

            // reposo
            if (!air && die.vz == 0f && sp < 8 * d && wl < 0.3f && (tilt < 0.004f || Math.abs(alignToFace(die.R, 0f)) < 0.004f)) {
                alignToFace(die.R, 1f);
                die.vx = die.vy = 0f;
                die.wx = die.wy = die.wz = 0f;
                die.resting = true;
            }
        }

        // choques entre dados
        float min = S * 1.15f;
        for (int i = 0; i < dice.size(); i++) {
            Die a = dice.get(i);
            for (int j = i + 1; j < dice.size(); j++) {
                Die b = dice.get(j);
                if (Math.abs(a.z - b.z) > S * 0.8f) continue;
                float dx = b.x - a.x, dy = b.y - a.y;
                float dist = (float) Math.hypot(dx, dy);
                if (dist >= min || dist < 0.001f) continue;
                float nx = dx / dist, ny = dy / dist;
                float push = (min - dist) / 2f;
                a.x -= nx * push; a.y -= ny * push;
                b.x += nx * push; b.y += ny * push;
                float rel = (a.vx - b.vx) * nx + (a.vy - b.vy) * ny;
                if (rel > 0f) {
                    float jImp = rel * 0.85f;
                    a.vx -= jImp * nx; a.vy -= jImp * ny;
                    b.vx += jImp * nx; b.vy += jImp * ny;
                    a.resting = b.resting = false;
                    kick(a, rel / d * 0.015f);
                    kick(b, rel / d * 0.015f);
                    if (rel > 80 * d && now - a.lastSound > 35 && sfx != null) {
                        a.lastSound = b.lastSound = now;
                        sfx.clack(rel / (1500 * d), pan((a.x + b.x) / 2f));
                    }
                }
            }
        }

        if (rolling) {
            boolean all = true;
            for (Die die : dice) if (!die.resting) { all = false; break; }
            if (all) finish();
        }
    }

    private void finish() {
        rolling = false;
        int n = dice.size();
        int total = 0;
        boolean same = n >= 2;
        int first = value(dice.get(0));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            Die die = dice.get(i);
            int v = value(die);
            total += v;
            if (v != first) same = false;
            if (i > 0) sb.append("  +  ");
            sb.append(v);
            die.popT = -i * 0.07f;
            sparks(die.x, die.y - S * TILT);
        }
        resultTotal = total;
        resultText = String.valueOf(total);
        detailText = n > 1 ? sb.toString() : null;
        special = same;
        banner = !same ? null : n == 2 ? "¡DOBLES!" : n == 3 ? "¡TRIPLES!" : "¡JACKPOT!";
        resultT = 0f;
        if (sfx != null) {
            if (same) { sfx.jackpot(); sfx.celebrate(); }
            else { sfx.chime(); sfx.haptic(30, 140); }
        }
        if (same) confetti();
        String msg = (banner != null ? banner + " " : "") + "Resultado " + total;
        setContentDescription(msg);
        announceForAccessibility(msg);
    }

    // ---------------------------------------------------------------- partículas

    private void dust(float x, float y) {
        for (int i = 0; i < 6; i++) {
            Particle p = new Particle();
            double a = rnd.nextFloat() * Math.PI * 2;
            float v = (40 + rnd.nextFloat() * 80) * d;
            p.x = x; p.y = y;
            p.vx = (float) Math.cos(a) * v;
            p.vy = (float) Math.sin(a) * v;
            p.size = (6 + rnd.nextFloat() * 8) * d;
            p.max = p.life = 0.45f;
            p.color = 0xFFE8F5E9;
            p.type = 0;
            particles.add(p);
        }
    }

    private void sparks(float x, float y) {
        for (int i = 0; i < 12; i++) {
            Particle p = new Particle();
            double a = rnd.nextFloat() * Math.PI * 2;
            float v = (120 + rnd.nextFloat() * 220) * d;
            p.x = x + (float) Math.cos(a) * S * 0.5f;
            p.y = y + (float) Math.sin(a) * S * 0.5f;
            p.vx = (float) Math.cos(a) * v;
            p.vy = (float) Math.sin(a) * v;
            p.size = (1.5f + rnd.nextFloat() * 2f) * d;
            p.max = p.life = 0.5f + rnd.nextFloat() * 0.3f;
            p.color = rnd.nextBoolean() ? 0xFFFFE082 : 0xFFFFFFFF;
            p.type = 2;
            particles.add(p);
        }
    }

    private void confetti() {
        for (int i = 0; i < 150; i++) {
            Particle p = new Particle();
            p.x = felt.centerX() + (rnd.nextFloat() - 0.5f) * felt.width() * 0.5f;
            p.y = felt.top + 60 * d;
            p.vx = (rnd.nextFloat() - 0.5f) * 1300 * d;
            p.vy = -(250 + rnd.nextFloat() * 750) * d;
            p.rot = rnd.nextFloat() * 360;
            p.vr = (rnd.nextFloat() - 0.5f) * 900;
            p.size = (5 + rnd.nextFloat() * 5) * d;
            p.max = p.life = 2.2f + rnd.nextFloat();
            p.color = CONFETTI[rnd.nextInt(CONFETTI.length)];
            p.type = 1;
            particles.add(p);
        }
    }

    private void updateParticles(float dt) {
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.life -= dt;
            if (p.life <= 0f) { particles.remove(i); continue; }
            if (p.type == 1) {
                p.vy += 900 * d * dt;
                p.vx *= (1f - 1.2f * dt);
                p.vy *= (1f - 0.9f * dt);
                p.rot += p.vr * dt;
            } else {
                p.vx *= (1f - 4f * dt);
                p.vy *= (1f - 4f * dt);
            }
            p.x += p.vx * dt;
            p.y += p.vy * dt;
        }
    }

    // ---------------------------------------------------------------- dibujo

    @Override
    protected void onDraw(Canvas canvas) {
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.033f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        int steps = Math.max(1, (int) Math.ceil(dt / 0.006f));
        for (int i = 0; i < steps; i++) step(dt / steps);
        updateParticles(dt);
        if (resultText != null && resultT < 10f) resultT += dt;
        for (Die die : dice) if (die.popT < POP) die.popT += dt;

        drawTable(canvas);
        drawDice(canvas);
        drawParticles(canvas);
        drawResult(canvas);

        if (isActive()) postInvalidateOnAnimation();
        else lastFrame = 0;
    }

    private boolean isActive() {
        if (rolling || !particles.isEmpty() || (resultText != null && resultT < 2f)) return true;
        for (Die die : dice) if (!die.resting || die.popT < POP) return true;
        return false;
    }

    private void drawTable(Canvas c) {
        float rr = 26 * d;
        c.drawRoundRect(outer, rr, rr, woodPaint);
        c.drawRoundRect(outer.left + d, outer.top + d, outer.right - d, outer.bottom - d, rr, rr, railHi);
        c.drawPath(feltPath, feltPaint);
        c.drawPath(feltPath, noisePaint);
        c.save();
        c.clipPath(feltPath);
        float sh = 24 * d;
        c.drawRect(felt.left, felt.top, felt.right, felt.top + sh, inner[0]);
        c.drawRect(felt.left, felt.bottom - sh, felt.right, felt.bottom, inner[1]);
        c.drawRect(felt.left, felt.top, felt.left + sh, felt.bottom, inner[2]);
        c.drawRect(felt.right - sh, felt.top, felt.right, felt.bottom, inner[3]);
        // logo impreso en el tapete
        c.drawText("DADOS", felt.centerX(), felt.centerY() + S * 0.5f + 16 * d, logoPaint);
        c.restore();
        float ins = 3 * d;
        c.drawRoundRect(felt.left - ins, felt.top - ins, felt.right + ins, felt.bottom + ins, 20 * d, 20 * d, inlayPaint);
    }

    /** Proyección con perspectiva y cámara inclinada (se ve la cara de arriba y un costado). */
    private void project(float X, float Y, float Z, float[] ox, float[] oy, int i) {
        float s = camZ / (camZ - Z);
        ox[i] = vpX + (X - vpX) * s;
        oy[i] = vpY + (Y - Z * TILT - vpY) * s;
    }

    private void drawDice(Canvas c) {
        order.clear();
        order.addAll(dice);
        Collections.sort(order, DEPTH);
        float hs = S / 2f;

        // sombras primero (están sobre el tapete, debajo de todos los dados)
        for (Die die : order) {
            float lift = die.z;
            float so = 4 * d + lift * 0.55f;
            float yaw = (float) Math.toDegrees(Math.atan2(die.R[3], die.R[0]));
            c.save();
            c.translate(die.x + so * 0.55f, die.y + so * 0.8f);
            c.rotate(yaw);
            float ss = 1.05f + lift / (S * 4f);
            c.scale(ss, ss);
            shadowPaint.setAlpha((int) (200 / (1f + lift / (S * 0.9f))));
            float sh = S * 0.8f;
            dst.set(-sh, -sh, sh, sh);
            c.drawBitmap(shadowBmp, null, dst, shadowPaint);
            c.restore();
        }

        for (Die die : order) {
            float[] R = die.R;
            // altura del centro: la esquina más baja toca el tapete (al rodar sobre una arista se eleva)
            float cz = die.z + hs * (Math.abs(R[6]) + Math.abs(R[7]) + Math.abs(R[8]));
            // 8 esquinas del cubo en el mundo → pantalla
            for (int k = 0; k < 8; k++) {
                float bx = (k & 1) != 0 ? hs : -hs;
                float by = (k & 2) != 0 ? hs : -hs;
                float bz = (k & 4) != 0 ? hs : -hs;
                float wx = die.x + R[0] * bx + R[1] * by + R[2] * bz;
                float wy = die.y + R[3] * bx + R[4] * by + R[5] * bz;
                float wz = cz + R[6] * bx + R[7] * by + R[8] * bz;
                project(wx, wy, wz, cornersX, cornersY, k);
            }
            // centro proyectado (para efectos)
            float s = camZ / (camZ - cz);
            die.sx = vpX + (die.x - vpX) * s;
            die.sy = vpY + (die.y - cz * TILT - vpY) * s;

            float sc = 1f;
            if (die.popT >= 0f && die.popT < POP) sc = 1f + 0.14f * (float) Math.sin(Math.PI * die.popT / POP);

            // brillo dorado en dobles/triples
            if (special && resultText != null) {
                float pulse = resultT < 2f ? 0.6f + 0.4f * (float) Math.abs(Math.sin(resultT * 5f)) : 0.75f;
                glowPaint.setAlpha((int) (255 * pulse));
                float yaw = (float) Math.toDegrees(Math.atan2(R[3], R[0]));
                c.save();
                c.translate(die.x, die.y - S * TILT * 0.5f);
                c.rotate(yaw);
                float gh = S;
                dst.set(-gh, -gh, gh, gh);
                c.drawBitmap(glowBmp, null, dst, glowPaint);
                c.restore();
            }

            c.save();
            if (sc != 1f) c.scale(sc, sc, die.sx, die.sy);
            for (int f = 0; f < 6; f++) {
                int[] q = FACE_CORNERS[f];
                float area = 0f;
                for (int k = 0; k < 4; k++) {
                    int a = q[k], b = q[(k + 1) & 3];
                    area += cornersX[a] * cornersY[b] - cornersX[b] * cornersY[a];
                }
                if (area <= 2f) continue;  // cara de espaldas a la cámara
                int ax = FACE_AXIS[f];
                float sg = FACE_SIGN[f];
                float light = (R[ax] * LX + R[3 + ax] * LY + R[6 + ax] * LZ) * sg;
                float bright = 0.6f + 0.4f * Math.max(0f, light);
                for (int k = 0; k < 4; k++) {
                    dstPts[k * 2] = cornersX[q[k]];
                    dstPts[k * 2 + 1] = cornersY[q[k]];
                }
                if (!faceMatrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)) continue;
                bmp.setColorFilter(shades[Math.round(Math.min(1f, bright) * 32)]);
                c.drawBitmap(faces[FACE_VALUE[f]], faceMatrix, bmp);
            }
            c.restore();
        }
    }

    private void drawParticles(Canvas c) {
        for (Particle p : particles) {
            float f = p.life / p.max;
            partPaint.setColor(p.color);
            if (p.type == 0) {
                partPaint.setAlpha((int) (70 * f));
                c.drawCircle(p.x, p.y, p.size * (1.6f - f * 0.6f), partPaint);
            } else if (p.type == 2) {
                partPaint.setAlpha((int) (255 * f));
                c.drawCircle(p.x, p.y, p.size, partPaint);
            } else {
                partPaint.setAlpha((int) (255 * Math.min(1f, f * 3f)));
                c.save();
                c.translate(p.x, p.y);
                c.rotate(p.rot);
                c.scale((float) Math.cos(p.life * 9f + p.rot), 1f);
                c.drawRect(-p.size / 2f, -p.size * 0.3f, p.size / 2f, p.size * 0.3f, partPaint);
                c.restore();
            }
        }
    }

    private void drawResult(Canvas c) {
        float cx = felt.centerX();
        if (resultText == null) {
            if (!rolling) {
                smallPaint.setAlpha(200);
                c.drawText("Agita el teléfono · desliza · toca", cx, felt.top + 48 * d, smallPaint);
            }
            return;
        }
        float t = resultT;
        float appear = Math.min(1f, t / 0.25f);
        // cuenta ascendente + rebote
        int shown = Math.round(resultTotal * Math.min(1f, t / 0.35f));
        float sc = t < 0.45f ? 0.6f + overshoot(t / 0.45f) * 0.4f : 1f;
        float base = felt.top + 92 * d;

        if (banner != null) {
            bannerPaint.setAlpha((int) (255 * appear));
            float bs = 1f + 0.06f * (float) Math.sin(Math.min(t, 2f) * 8f);
            c.save();
            c.translate(cx, felt.top + 38 * d);
            c.scale(bs, bs);
            c.drawText(banner, 0, 0, bannerPaint);
            c.restore();
        }

        c.save();
        c.translate(cx, base);
        c.scale(sc, sc);
        float ts = bigPaint.getTextSize();
        bigPaint.setShader(new LinearGradient(0, -ts * 0.8f, 0, 0,
                new int[]{0xFFFFF6D5, 0xFFF2C14E, 0xFFB8860B}, null, Shader.TileMode.CLAMP));
        bigPaint.setAlpha((int) (255 * appear));
        c.drawText(String.valueOf(shown), 0, 0, bigPaint);
        c.restore();

        if (detailText != null) {
            smallPaint.setAlpha((int) (220 * appear));
            c.drawText(detailText, cx, base + 26 * d, smallPaint);
        }
    }

    private static float overshoot(float x) {
        float s = 2.2f;
        x -= 1f;
        return x * x * ((s + 1) * x + s) + 1f;
    }
}
