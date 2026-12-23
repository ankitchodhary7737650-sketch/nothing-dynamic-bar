package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * Tactile Nothing OS physical Flashlight Switch renderer (AB Studio):
 *  - ON:  Sliding button springs UP, RED LED indicator (#D71921) lights up brightly,
 *         warm bright conical light beam fans out of the torch head!
 *  - OFF: Sliding button springs DOWN, RED LED goes dark, light beam fades completely!
 */
public class TorchSwitchView extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path path = new Path();

    private float animFrac = 0f; // 0 = OFF (button DOWN), 1 = ON (button UP + RED LED + beam)
    private boolean isOn = false;
    private boolean nothingMode = false;
    private ValueAnimator anim;

    public TorchSwitchView(Context ctx) {
        super(ctx);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setNothingMode(boolean nothing) {
        if (this.nothingMode != nothing) {
            this.nothingMode = nothing;
            invalidate();
        }
    }

    public void setTorchOn(boolean on, boolean animate) {
        if (this.isOn == on && !animate) return;
        this.isOn = on;
        if (anim != null) anim.cancel();
        if (!animate) {
            animFrac = on ? 1f : 0f;
            invalidate();
            return;
        }
        anim = ValueAnimator.ofFloat(animFrac, on ? 1f : 0f);
        anim.setDuration(260L);
        anim.setInterpolator(new OvershootInterpolator(1.4f));
        anim.addUpdateListener(a -> {
            animFrac = Math.max(0f, Math.min(1.15f, (float) a.getAnimatedValue()));
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w <= 6 || h <= 6) return;
        float d = getResources().getDisplayMetrics().density;
        float t = Math.max(0f, Math.min(1f, animFrac));

        // 1) Torch Light Beam Cone radiating from right-side lens head when ON!
        float headX = w * 0.56f;
        float cy = h * 0.50f;
        float headHalfH = Math.min(h * 0.24f, 17f * d);
        if (t > 0.02f) {
            path.reset();
            path.moveTo(headX + 2f * d, cy - headHalfH * 0.72f);
            path.lineTo(w - 2f * d, cy - headHalfH * 1.68f);
            path.lineTo(w - 2f * d, cy + headHalfH * 1.68f);
            path.lineTo(headX + 2f * d, cy + headHalfH * 0.72f);
            path.close();

            int beamAlpha = Math.round(t * (nothingMode ? 150 : 195));
            int cBeamStart = nothingMode
                    ? Color.argb(beamAlpha, 215, 25, 33)
                    : Color.argb(beamAlpha, 255, 245, 195);
            int cBeamEnd = Color.argb(0, 255, 240, 180);
            p.setShader(new LinearGradient(headX, cy, w, cy, cBeamStart, cBeamEnd, Shader.TileMode.CLAMP));
            p.setStyle(Paint.Style.FILL);
            c.drawPath(path, p);
            p.setShader(null);

            // Subtle crisp light rays
            stroke.setStrokeWidth(Math.max(1.2f, 1.4f * d));
            stroke.setColor(nothingMode ? Color.argb(Math.round(t * 110), 215, 25, 33)
                    : Color.argb(Math.round(t * 165), 255, 250, 210));
            c.drawLine(headX + 6f * d, cy, w - 8f * d, cy, stroke);
            c.drawLine(headX + 6f * d, cy - 5f * d, w - 12f * d, cy - 13f * d, stroke);
            c.drawLine(headX + 6f * d, cy + 5f * d, w - 12f * d, cy + 13f * d, stroke);
        }

        // 2) Tactile Torch Body (sleek horizontal flashlight barrel!)
        float bodyLeft = 6f * d;
        float bodyTop = cy - headHalfH * 0.62f;
        float bodyBot = cy + headHalfH * 0.62f;
        float bodyRight = headX - 9f * d;
        rf.set(bodyLeft, bodyTop, bodyRight, bodyBot);
        p.setStyle(Paint.Style.FILL);
        p.setColor(nothingMode ? 0xFF181818 : 0xFF262A34);
        c.drawRoundRect(rf, 6f * d, 6f * d, p);
        stroke.setStrokeWidth(Math.max(1.2f, 1.1f * d));
        stroke.setColor(nothingMode ? 0x66111111 : 0x55FFFFFF);
        c.drawRoundRect(rf, 6f * d, 6f * d, stroke);

        // Tapered lens head
        path.reset();
        path.moveTo(bodyRight - 2f * d, bodyTop);
        path.lineTo(headX, cy - headHalfH);
        path.lineTo(headX, cy + headHalfH);
        path.lineTo(bodyRight - 2f * d, bodyBot);
        path.close();
        p.setColor(nothingMode ? 0xFF2A2A2A : 0xFF39404F);
        c.drawPath(path, p);
        c.drawPath(path, stroke);

        // Bright lens glass strip
        rf.set(headX - 2f * d, cy - headHalfH * 0.9f, headX + 2.5f * d, cy + headHalfH * 0.9f);
        p.setColor(t > 0.1f ? Color.argb(Math.round(160 + 95 * t), 255, 250, 215) : 0x55FFFFFF);
        c.drawRoundRect(rf, 2f * d, 2f * d, p);

        // 3) PHYSICAL SLIDING POWER BUTTON ON TOP (springs UP when ON, DOWN when OFF + RED LED bulb!)
        float swCenterX = (bodyLeft + bodyRight) * 0.52f;
        float swW = Math.max(16f * d, (bodyRight - bodyLeft) * 0.54f);
        float swBaseY = bodyTop;
        float lift = animFrac * 5.8f * d; // Moves UP cleanly when ON, DOWN flush when OFF!
        float swH = 6.5f * d + lift * 0.25f;
        rf.set(swCenterX - swW * 0.5f, swBaseY - swH - lift * 0.35f,
                swCenterX + swW * 0.5f, swBaseY + 1.5f * d);
        p.setColor(t > 0.2f ? 0xFFEAEAE6 : (nothingMode ? 0xFF424242 : 0xFF565E70));
        c.drawRoundRect(rf, 3.5f * d, 3.5f * d, p);
        stroke.setColor(t > 0.2f ? Color.parseColor("#D71921") : 0x55FFFFFF);
        c.drawRoundRect(rf, 3.5f * d, 3.5f * d, stroke);

        // Glowing RED LED bulb right inside the physical switch button!
        float ledX = swCenterX;
        float ledY = rf.centerY();
        float ledR = Math.max(2.3f * d, swW * 0.13f);
        if (t > 0.08f) {
            p.setShader(new RadialGradient(ledX, ledY, ledR * 3.4f,
                    Color.argb(Math.round(t * 210), 215, 25, 33),
                    0x00D71921, Shader.TileMode.CLAMP));
            c.drawCircle(ledX, ledY, ledR * 3.4f, p);
            p.setShader(null);
            p.setColor(Color.parseColor("#FF2A32"));
        } else {
            // OFF: LED completely dark/disappeared!
            p.setColor(0x33111111);
        }
        c.drawCircle(ledX, ledY, ledR, p);

        // Side grip lines on barrel (Nothing industrial hardware feel!)
        stroke.setStrokeWidth(Math.max(1f, 0.9f * d));
        stroke.setColor(0x38FFFFFF);
        for (int i = 0; i < 3; i++) {
            float gx = bodyLeft + (6f + i * 5f) * d;
            if (gx < bodyRight - 4f * d) {
                c.drawLine(gx, bodyTop + 4f * d, gx, bodyBot - 4f * d, stroke);
            }
        }
    }
}
