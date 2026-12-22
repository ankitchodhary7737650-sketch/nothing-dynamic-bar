package com.nothinglite.dynamicbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Crisp circular progress ring matching the iOS Dynamic Island Timer / Activity widget (Image 6)!
 */
public class RingTimerView extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    private float progress = 1f; // 0..1
    private String label = "00";
    private int accent = Color.parseColor("#5FE2FF");
    private boolean nothingMode = false;

    public RingTimerView(Context ctx) {
        super(ctx);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTypeface(Typeface.MONOSPACE);
        txt.setFakeBoldText(true);
    }

    public void setState(float frac, String text, int col, boolean nothing) {
        this.progress = Math.max(0f, Math.min(1f, frac));
        this.label = text == null ? "00" : text;
        this.accent = col;
        this.nothingMode = nothing;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w <= 4 || h <= 4) return;
        float d = getResources().getDisplayMetrics().density;
        float sw = Math.max(3f, 4.2f * d);
        track.setStrokeWidth(sw);
        arc.setStrokeWidth(sw);
        track.setColor(nothingMode ? 0x26111111 : 0x33FFFFFF);
        arc.setColor(nothingMode ? Color.parseColor("#D71921") : accent);

        float pad = sw * 0.7f;
        oval.set(pad, pad, w - pad, h - pad);
        c.drawArc(oval, -90f, 360f, false, track);
        c.drawArc(oval, -90f, 360f * progress, false, arc);

        txt.setColor(nothingMode ? Color.parseColor("#111111") : accent);
        txt.setTextSize(Math.min(w, h) * 0.28f);
        Paint.FontMetrics fm = txt.getFontMetrics();
        float y = h * 0.5f - (fm.ascent + fm.descent) * 0.5f;
        c.drawText(label, w * 0.5f, y, txt);
    }
}
