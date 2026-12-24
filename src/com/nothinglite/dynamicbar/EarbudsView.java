package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Sleek 3D-style rotating wireless earbuds badge (Nothing Ear / AirPods aesthetic)
 * for Bluetooth connect pop-ups inside the Dynamic Bar.
 */
public class EarbudsView extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private ValueAnimator anim;
    private float phase = 0f;
    private boolean nothingMode = false;

    public EarbudsView(Context ctx) {
        super(ctx);
        ring.setStyle(Paint.Style.STROKE);
        p.setStyle(Paint.Style.FILL);
    }

    public void setNothingMode(boolean n) {
        if (this.nothingMode != n) { this.nothingMode = n; invalidate(); }
    }

    public void startSpin() {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(2400L);
        anim.setInterpolator(new LinearInterpolator());
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.addUpdateListener(a -> {
            if (getVisibility() != VISIBLE) return;
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    public void stopSpin() {
        if (anim != null) { anim.cancel(); anim = null; }
    }

    @Override protected void onDetachedFromWindow() { stopSpin(); super.onDetachedFromWindow(); }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w <= 4 || h <= 4) return;
        float d = getResources().getDisplayMetrics().density;
        float cx = w * 0.5f, cy = h * 0.5f;
        float r = Math.min(w, h) * 0.44f;

        // Subtle outer glow ring
        ring.setStrokeWidth(Math.max(1.5f, 1.8f * d));
        ring.setColor(nothingMode ? 0x33D71921 : 0x5552A8FF);
        c.drawCircle(cx, cy, r, ring);

        // Simulated smooth 3D Y-axis rotation scale
        float spinScale = 0.55f + 0.45f * Math.abs((float) Math.cos(phase * Math.PI * 2.0));
        float bob = (float) Math.sin(phase * Math.PI * 4.0) * 2.2f * d;

        c.save();
        c.translate(cx, cy + bob);
        c.scale(spinScale, 1f);

        int bodyCol = nothingMode ? Color.parseColor("#111111") : Color.WHITE;
        int dotCol = nothingMode ? Color.parseColor("#D71921") : Color.parseColor("#52A8FF");

        // Left earbud stem + head
        p.setColor(bodyCol);
        rf.set(-10.5f * d, -4f * d, -6.5f * d, 11f * d);
        c.drawRoundRect(rf, 2.2f * d, 2.2f * d, p);
        c.drawCircle(-8.2f * d, -5.5f * d, 5.2f * d, p);
        p.setColor(dotCol);
        c.drawCircle(-8.5f * d, -5.5f * d, 1.5f * d, p);

        // Right earbud stem + head
        p.setColor(bodyCol);
        rf.set(6.5f * d, -4f * d, 10.5f * d, 11f * d);
        c.drawRoundRect(rf, 2.2f * d, 2.2f * d, p);
        c.drawCircle(8.2f * d, -5.5f * d, 5.2f * d, p);
        p.setColor(dotCol);
        c.drawCircle(8.5f * d, -5.5f * d, 1.5f * d, p);

        c.restore();
    }
}
