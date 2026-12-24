package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Natural iOS 27 Siri / Gemini Live / ChatGPT Water-Drop Liquid Ripple renderer:
 *  - A crystalline droplet falls from the camera cutout into the bar
 *  - Expands outward in soft iridescent concentric water ripples
 *  - Breathing luminous liquid orb pulses smoothly in the center
 */
public class SiriDropView extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint drop = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator anim;
    private float phase = 0f;     // 0..1 continuous loop
    private float entry = 0f;     // 0..1 water-drop fall progress
    private boolean nothingMode = false;

    public SiriDropView(Context ctx) {
        super(ctx);
        ring.setStyle(Paint.Style.STROKE);
        drop.setStyle(Paint.Style.FILL);
    }

    public void setNothingMode(boolean nothing) {
        if (this.nothingMode != nothing) {
            this.nothingMode = nothing;
            invalidate();
        }
    }

    public void triggerDrop() {
        entry = 0f;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(2200L);
        anim.setInterpolator(new LinearInterpolator());
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.addUpdateListener(a -> {
            if (getVisibility() != VISIBLE) return;
            phase = (float) a.getAnimatedValue();
            if (entry < 1f) entry = Math.min(1f, entry + 0.055f);
            invalidate();
        });
        anim.start();
    }

    public void stopAnim() {
        if (anim != null) { anim.cancel(); anim = null; }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnim();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w <= 4 || h <= 4) return;
        float d = getResources().getDisplayMetrics().density;
        float cx = w * 0.5f;
        float cy = h * 0.54f;
        float maxR = Math.min(w, h) * 0.46f;

        // 1) Initial falling crystalline water droplet (first 0.35 of entry)
        if (entry < 0.38f) {
            float ft = entry / 0.38f;
            float dy = h * 0.06f + ft * ft * (cy - h * 0.06f);
            float dr = (4.5f + 2.5f * (1f - ft)) * d;
            drop.setColor(nothingMode ? 0xEED71921 : 0xEE9CEEFF);
            c.drawCircle(cx, dy, dr, drop);
            drop.setColor(Color.WHITE);
            c.drawCircle(cx - dr * 0.25f, dy - dr * 0.25f, dr * 0.32f, drop);
            return;
        }

        // 2) Concentric expanding water ripples after splash!
        for (int i = 0; i < 3; i++) {
            float rt = (phase + i * 0.333f) % 1.0f;
            float rr = maxR * (0.28f + rt * 0.72f);
            int alpha = Math.round((1f - rt) * (1f - rt) * (nothingMode ? 120 : 175));
            ring.setStrokeWidth(Math.max(1.2f, (3.2f - rt * 2.1f) * d));
            int col = nothingMode
                    ? Color.argb(alpha, 215, 25, 33)
                    : (i == 0 ? Color.argb(alpha, 92, 225, 230)
                        : (i == 1 ? Color.argb(alpha, 125, 130, 255) : Color.argb(alpha, 255, 117, 181)));
            ring.setColor(col);
            c.drawCircle(cx, cy, rr, ring);
        }

        // 3) Soft ambient liquid glow pool
        float breath = 0.88f + 0.14f * (float) Math.sin(phase * Math.PI * 2.0);
        float orbR = maxR * 0.44f * breath;
        if (nothingMode) {
            p.setShader(new RadialGradient(cx, cy, orbR * 1.45f,
                    0x48D71921, 0x00D71921, Shader.TileMode.CLAMP));
        } else {
            p.setShader(new RadialGradient(cx, cy, orbR * 1.55f,
                    0x885E8BFF, 0x009D6CFF, Shader.TileMode.CLAMP));
        }
        c.drawCircle(cx, cy, orbR * 1.55f, p);
        p.setShader(null);

        // 4) Iridescent Siri/Gemini fluid orb center
        if (nothingMode) {
            p.setColor(Color.parseColor("#111111"));
            c.drawCircle(cx, cy, orbR, p);
            p.setColor(Color.parseColor("#D71921"));
            c.drawCircle(cx, cy, orbR * 0.36f * breath, p);
        } else {
            SweepGradient sg = new SweepGradient(cx, cy, new int[] {
                    Color.parseColor("#5CE1E6"),
                    Color.parseColor("#5E8BFF"),
                    Color.parseColor("#9D6CFF"),
                    Color.parseColor("#FF75B5"),
                    Color.parseColor("#5CE1E6")
            }, null);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.postRotate(phase * 360f, cx, cy);
            sg.setLocalMatrix(m);
            p.setShader(sg);
            c.drawCircle(cx, cy, orbR, p);
            p.setShader(null);

            // Soft glossy water specular highlight inside the orb
            p.setShader(new RadialGradient(cx - orbR * 0.28f, cy - orbR * 0.28f, orbR * 0.72f,
                    0xDDFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, orbR * 0.85f, p);
            p.setShader(null);
        }
    }
}
