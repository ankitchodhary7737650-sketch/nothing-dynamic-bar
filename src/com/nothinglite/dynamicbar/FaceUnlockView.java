package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Multi-style 60fps Lock & Unlock Animation renderer (AB Studio):
 * Unlock styles:
 *   - rgb_ring       : Spinning 360 RGB ring + Face Scan -> Green Checkmark
 *   - blue_glow      : Electric Blue Liquid Glass glow ring -> Face Recognized Check
 *   - check_glow     : Expanding Emerald Green radial glow + Checkmark
 *   - padlock_unlock : Frosted Padlock snapping open with smooth glow
 *   - pill_unlocked  : Compact green open-padlock icon
 *   - nothing_red    : Nothing OS Red dot-matrix scan ring -> Crisp White Check
 * Lock styles:
 *   - lock_pill      : Closed Lock icon
 *   - lock_glow      : Frosted Padlock snapping shut with blue glow
 *   - lock_face      : Secure Face Brackets glowing blue-white
 */
public class FaceUnlockView extends View {

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final RectF box = new RectF();
    private final Matrix matrix = new Matrix();

    private SweepGradient rgbGradient;
    private float phase = 0f; // 0..1 continuous animation cycle
    private boolean unlocked = false;
    private boolean idleStatic = false;
    private String style = "rgb_ring";
    private ValueAnimator anim;

    public FaceUnlockView(Context ctx) {
        super(ctx);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        fillPaint.setStyle(Paint.Style.FILL);
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setStyle(String style) {
        this.style = (style == null || style.isEmpty()) ? "rgb_ring" : style;
        invalidate();
    }

    public void setIdleStatic(boolean s) {
        this.idleStatic = s;
        if (s) stopSpin();
        invalidate();
    }

    public void setUnlocked(boolean unlocked) {
        this.unlocked = unlocked;
        invalidate();
    }

    public void startSpin() {
        if (anim != null && anim.isRunning()) return;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(1150);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    public void stopSpin() {
        if (anim != null) { anim.cancel(); anim = null; }
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (!idleStatic) startSpin(); }
    @Override protected void onDetachedFromWindow() { stopSpin(); super.onDetachedFromWindow(); }

    private float pulse() {
        return 0.5f + 0.5f * (float) Math.sin(phase * Math.PI * 2.0);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float r = Math.min(w, h) * 0.41f;
        float stroke = Math.max(3f, r * 0.14f);
        ringPaint.setStrokeWidth(stroke);
        glowPaint.setStrokeWidth(stroke * 2.2f);
        iconPaint.setStrokeWidth(Math.max(2.6f, r * 0.11f));
        oval.set(cx - r, cy - r, cx + r, cy + r);

        if (idleStatic) {
            // Crisp calm Face ID icon inside the Always-Show Camera Pill (0% CPU when idle!)
            drawFaceBrackets(c, cx, cy, r * 0.92f, "nothing_red".equals(style) ? Color.parseColor("#FF3B47") : Color.WHITE);
            return;
        }

        if ("angry_fail".equals(style)) {
            int red = Color.parseColor("#D71921");
            // Sharp angry head shake (NO! left-right dampened oscillation)
            float shake = (float) Math.sin(phase * Math.PI * 10.0) * (1f - 0.55f * phase) * (r * 0.28f);
            float scx = cx + shake;
            drawRadialGlow(c, scx, cy, r * 1.28f, Color.argb((int)(115 + 60 * pulse()), 215, 25, 33));
            ringPaint.setShader(null);
            ringPaint.setColor(red);
            c.drawCircle(scx, cy, r * 0.96f, ringPaint);
            drawAngryFaceBrackets(c, scx, cy, r * 0.88f, red);
            return;
        }
        if ("lock_pill".equals(style) || "lock_glow".equals(style)) {
            drawPadlock(c, cx, cy, r, false, "lock_glow".equals(style));
            return;
        }
        if ("lock_face".equals(style)) {
            drawRadialGlow(c, cx, cy, r * 1.18f, Color.argb((int)(55 + 45*pulse()), 95, 226, 255));
            drawFaceBrackets(c, cx, cy, r * 0.92f, Color.WHITE);
            return;
        }
        if ("padlock_unlock".equals(style)) {
            drawPadlock(c, cx, cy, r, unlocked, true);
            return;
        }
        if ("pill_unlocked".equals(style)) {
            drawPadlock(c, cx, cy, r, true, true);
            return;
        }
        if ("check_glow".equals(style)) {
            int col = Color.parseColor("#38D96C");
            drawRadialGlow(c, cx, cy, r * (1.05f + 0.22f * pulse()), Color.argb(120, 56, 217, 108));
            ringPaint.setShader(null);
            ringPaint.setColor(col);
            c.drawCircle(cx, cy, r * (0.94f + 0.06f * pulse()), ringPaint);
            drawCheck(c, cx, cy, r, col);
            return;
        }
        if ("blue_glow".equals(style)) {
            if (unlocked) {
                drawRadialGlow(c, cx, cy, r * 1.25f, Color.argb(120, 56, 217, 108));
                ringPaint.setShader(null); ringPaint.setColor(Color.parseColor("#38D96C"));
                c.drawCircle(cx, cy, r, ringPaint);
                drawCheck(c, cx, cy, r, Color.parseColor("#38D96C"));
            } else {
                int blue = Color.parseColor("#4DA8FF");
                drawRadialGlow(c, cx, cy, r * (1.08f + 0.18f * pulse()), Color.argb((int)(85 + 65 * pulse()), 77, 168, 255));
                ringPaint.setShader(null);
                ringPaint.setColor(blue);
                c.drawCircle(cx, cy, r, ringPaint);
                drawFaceBrackets(c, cx, cy, r * 0.85f, Color.WHITE);
            }
            return;
        }
        if ("nothing_red".equals(style)) {
            if (unlocked) {
                drawRadialGlow(c, cx, cy, r * 1.15f, Color.argb(80, 255, 255, 255));
                ringPaint.setShader(null); ringPaint.setColor(Color.WHITE);
                c.drawCircle(cx, cy, r, ringPaint);
                drawCheck(c, cx, cy, r, Color.WHITE);
            } else {
                ringPaint.setShader(null);
                ringPaint.setColor(Color.argb(85, 215, 25, 33));
                c.drawCircle(cx, cy, r, ringPaint);
                ringPaint.setColor(Color.parseColor("#D71921"));
                c.drawArc(oval, phase * 360f, 120f, false, ringPaint);
                drawFaceBrackets(c, cx, cy, r * 0.82f, Color.WHITE);
            }
            return;
        }

        // Default: rgb_ring
        if (unlocked) {
            drawRadialGlow(c, cx, cy, r * 1.2f, Color.argb(110, 56, 217, 108));
            ringPaint.setShader(null);
            ringPaint.setColor(Color.parseColor("#38D96C"));
            c.drawCircle(cx, cy, r, ringPaint);
            drawCheck(c, cx, cy, r, Color.parseColor("#38D96C"));
        } else {
            if (rgbGradient == null) {
                rgbGradient = new SweepGradient(cx, cy,
                        new int[] {
                                Color.parseColor("#5FE2FF"),
                                Color.parseColor("#7C4DFF"),
                                Color.parseColor("#D71921"),
                                Color.parseColor("#FFB338"),
                                Color.parseColor("#38D96C"),
                                Color.parseColor("#5FE2FF")
                        }, null);
            }
            matrix.setRotate(phase * 360f, cx, cy);
            rgbGradient.setLocalMatrix(matrix);
            glowPaint.setShader(rgbGradient);
            glowPaint.setAlpha(95);
            c.drawOval(oval, glowPaint);
            ringPaint.setShader(rgbGradient);
            c.drawOval(oval, ringPaint);
            drawFaceBrackets(c, cx, cy, r * 0.88f, Color.WHITE);
        }
    }

    private void drawRadialGlow(Canvas c, float cx, float cy, float rad, int color) {
        fillPaint.setShader(new RadialGradient(cx, cy, Math.max(1f, rad),
                color, Color.TRANSPARENT, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad, fillPaint);
        fillPaint.setShader(null);
    }

    private void drawCheck(Canvas c, float cx, float cy, float r, int color) {
        iconPaint.setColor(color);
        c.drawLine(cx - r * 0.36f, cy + r * 0.02f, cx - r * 0.08f, cy + r * 0.30f, iconPaint);
        c.drawLine(cx - r * 0.08f, cy + r * 0.30f, cx + r * 0.38f, cy - r * 0.24f, iconPaint);
    }

    private void drawAngryFaceBrackets(Canvas c, float cx, float cy, float r, int color) {
        iconPaint.setColor(color);
        float b = r * 0.52f;
        float e = r * 0.21f;
        // Red corner brackets
        c.drawLine(cx - b, cy - b + e, cx - b, cy - b, iconPaint);
        c.drawLine(cx - b, cy - b, cx - b + e, cy - b, iconPaint);
        c.drawLine(cx + b - e, cy - b, cx + b, cy - b, iconPaint);
        c.drawLine(cx + b, cy - b, cx + b, cy - b + e, iconPaint);
        c.drawLine(cx - b, cy + b - e, cx - b, cy + b, iconPaint);
        c.drawLine(cx - b, cy + b, cx - b + e, cy + b, iconPaint);
        c.drawLine(cx + b - e, cy + b, cx + b, cy + b, iconPaint);
        c.drawLine(cx + b, cy + b, cx + b, cy + b - e, iconPaint);
        // Angry slanted eyebrows ( \  / )
        c.drawLine(cx - b * 0.56f, cy - b * 0.36f, cx - b * 0.14f, cy - b * 0.16f, iconPaint);
        c.drawLine(cx + b * 0.56f, cy - b * 0.36f, cx + b * 0.14f, cy - b * 0.16f, iconPaint);
        // Sharp squinted eyes
        fillPaint.setShader(null);
        fillPaint.setColor(color);
        c.drawCircle(cx - b * 0.36f, cy - b * 0.01f, Math.max(2f, r * 0.085f), fillPaint);
        c.drawCircle(cx + b * 0.36f, cy - b * 0.01f, Math.max(2f, r * 0.085f), fillPaint);
        // Angry downward frown mouth
        c.drawArc(cx - b * 0.40f, cy + b * 0.18f, cx + b * 0.40f, cy + b * 0.62f, 200, 140, false, iconPaint);
    }

    private void drawFaceBrackets(Canvas c, float cx, float cy, float r, int color) {
        iconPaint.setColor(color);
        float b = r * 0.50f;
        float e = r * 0.20f;
        c.drawLine(cx - b, cy - b + e, cx - b, cy - b, iconPaint);
        c.drawLine(cx - b, cy - b, cx - b + e, cy - b, iconPaint);
        c.drawLine(cx + b - e, cy - b, cx + b, cy - b, iconPaint);
        c.drawLine(cx + b, cy - b, cx + b, cy - b + e, iconPaint);
        c.drawLine(cx - b, cy + b - e, cx - b, cy + b, iconPaint);
        c.drawLine(cx - b, cy + b, cx - b + e, cy + b, iconPaint);
        c.drawLine(cx + b - e, cy + b, cx + b, cy + b, iconPaint);
        c.drawLine(cx + b, cy + b, cx + b, cy + b - e, iconPaint);
        c.drawLine(cx - b * 0.42f, cy - b * 0.18f, cx - b * 0.42f, cy - b * 0.02f, iconPaint);
        c.drawLine(cx + b * 0.42f, cy - b * 0.18f, cx + b * 0.42f, cy - b * 0.02f, iconPaint);
        c.drawArc(cx - b * 0.40f, cy - b * 0.05f, cx + b * 0.40f, cy + b * 0.46f, 22, 136, false, iconPaint);
    }

    private void drawPadlock(Canvas c, float cx, float cy, float r, boolean open, boolean glow) {
        int col = open ? Color.parseColor("#38D96C") : Color.WHITE;
        if (glow) {
            drawRadialGlow(c, cx, cy, r * (1.08f + 0.14f * pulse()),
                    open ? Color.argb(110, 56, 217, 108) : Color.argb(85, 160, 210, 255));
            ringPaint.setShader(null);
            ringPaint.setColor(open ? Color.argb(165, 56, 217, 108) : Color.argb(140, 255, 255, 255));
            ringPaint.setStrokeWidth(Math.max(2f, r * 0.08f));
            c.drawCircle(cx, cy, r * 0.96f, ringPaint);
        }
        // Padlock body
        float bw = r * 0.72f, bh = r * 0.56f;
        box.set(cx - bw / 2f, cy - bh * 0.18f, cx + bw / 2f, cy + bh * 0.82f);
        fillPaint.setShader(null);
        fillPaint.setColor(col);
        c.drawRoundRect(box, r * 0.16f, r * 0.16f, fillPaint);

        // Keyhole dot
        fillPaint.setColor(Color.parseColor("#0B0E14"));
        c.drawCircle(cx, box.centerY() - r * 0.04f, r * 0.09f, fillPaint);
        c.drawRect(cx - r * 0.035f, box.centerY() - r * 0.04f, cx + r * 0.035f, box.centerY() + r * 0.16f, fillPaint);

        // Shackle (lifts & shifts right when open!)
        iconPaint.setColor(col);
        iconPaint.setStrokeWidth(Math.max(2.6f, r * 0.12f));
        float sh = r * 0.24f;
        float lift = open ? r * 0.16f : 0f;
        float shift = open ? r * 0.18f : 0f;
        c.drawArc(cx - sh + shift, cy - r * 0.68f - lift, cx + sh + shift, cy - r * 0.08f - lift, 180, 180, false, iconPaint);
        c.drawLine(cx - sh + shift, cy - r * 0.38f - lift, cx - sh + shift, cy - bh * 0.16f - lift, iconPaint);
        if (!open) {
            c.drawLine(cx + sh, cy - r * 0.38f, cx + sh, cy - bh * 0.16f, iconPaint);
        }
    }
}
