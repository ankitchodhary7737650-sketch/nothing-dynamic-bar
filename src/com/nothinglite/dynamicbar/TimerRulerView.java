package com.nothinglite.dynamicbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Exact iOS 27 Dynamic Island vertical tick-ruler timer scrubber (matches v2_grid.jpg Frames 2 & 3!):
 * Slide left/right directly inside the bar to pick minutes (1..60) instantaneously!
 */
public class TimerRulerView extends View {

    public interface OnMinutesChanged {
        void onChanged(int minutes);
    }

    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint indicator = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int minutes = 15;
    private boolean nothingMode = false;
    private float lastX = 0f;
    private float accPx = 0f;
    private OnMinutesChanged listener;

    public TimerRulerView(Context ctx) {
        super(ctx);
        tick.setStrokeCap(Paint.Cap.ROUND);
        indicator.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setListener(OnMinutesChanged l) { this.listener = l; }
    public void setMinutes(int m) {
        this.minutes = Math.max(1, Math.min(60, m));
        invalidate();
    }
    public int getMinutes() { return minutes; }
    public void setNothingMode(boolean n) {
        if (this.nothingMode != n) { this.nothingMode = n; invalidate(); }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                lastX = ev.getX();
                accPx = 0f;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = ev.getX() - lastX;
                lastX = ev.getX();
                accPx += dx;
                float stepPx = Math.max(8f, 9f * getResources().getDisplayMetrics().density);
                if (Math.abs(accPx) >= stepPx) {
                    int delta = (int) (-accPx / stepPx);
                    accPx += delta * stepPx;
                    int next = Math.max(1, Math.min(60, minutes + delta));
                    if (next != minutes) {
                        minutes = next;
                        if (listener != null) listener.onChanged(minutes);
                        invalidate();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
        }
        return super.onTouchEvent(ev);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w <= 4 || h <= 4) return;
        float d = getResources().getDisplayMetrics().density;
        float gap = 6.8f * d;
        float cx = w * 0.5f;
        int halfCount = (int) (w / (2f * gap)) + 2;

        for (int off = -halfCount; off <= halfCount; off++) {
            int val = minutes + off;
            if (val < 1 || val > 60) continue;
            float x = cx + off * gap;
            boolean major = (val % 5 == 0);
            float th = major ? h * 0.78f : h * 0.44f;
            float top = h - th;
            float alphaFrac = Math.max(0.18f, 1f - Math.abs(x - cx) / Math.max(1f, w * 0.54f));
            tick.setStrokeWidth(Math.max(1.4f, (major ? 2.2f : 1.4f) * d));
            int col = nothingMode
                    ? Color.argb(Math.round(alphaFrac * 220), 17, 17, 17)
                    : Color.argb(Math.round(alphaFrac * 235), 255, major ? 175 : 152, major ? 55 : 28);
            tick.setColor(col);
            c.drawLine(x, top, x, h - 2f * d, tick);
        }

        // Crisp center indicator needle
        indicator.setStrokeWidth(Math.max(2.2f, 2.6f * d));
        indicator.setColor(nothingMode ? Color.parseColor("#D71921") : Color.WHITE);
        c.drawLine(cx, 1f * d, cx, h - 1f * d, indicator);
    }
}
