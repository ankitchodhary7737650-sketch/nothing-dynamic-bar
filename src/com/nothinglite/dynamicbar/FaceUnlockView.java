package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Crisp 60fps RGB spinning ring + minimalist Face Scan icon that morphs
 * smoothly into an Emerald Green Unlocked checkmark when the phone unlocks.
 */
public class FaceUnlockView extends View {

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Matrix matrix = new Matrix();

    private SweepGradient rgbGradient;
    private float angle = 0f;
    private boolean unlocked = false;
    private ValueAnimator spinAnim;

    public FaceUnlockView(Context ctx) {
        super(ctx);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setAlpha(95);

        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeCap(Paint.Cap.ROUND);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        iconPaint.setColor(Color.WHITE);
    }

    public void setUnlocked(boolean unlocked) {
        this.unlocked = unlocked;
        invalidate();
    }

    public void startSpin() {
        if (spinAnim != null && spinAnim.isRunning()) return;
        spinAnim = ValueAnimator.ofFloat(0f, 360f);
        spinAnim.setDuration(1100);
        spinAnim.setRepeatCount(ValueAnimator.INFINITE);
        spinAnim.setInterpolator(new LinearInterpolator());
        spinAnim.addUpdateListener(a -> {
            angle = (float) a.getAnimatedValue();
            invalidate();
        });
        spinAnim.start();
    }

    public void stopSpin() {
        if (spinAnim != null) { spinAnim.cancel(); spinAnim = null; }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startSpin();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopSpin();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float r = Math.min(w, h) * 0.42f;
        float stroke = Math.max(3f, r * 0.14f);

        ringPaint.setStrokeWidth(stroke);
        glowPaint.setStrokeWidth(stroke * 2.2f);
        iconPaint.setStrokeWidth(Math.max(2.6f, r * 0.11f));

        oval.set(cx - r, cy - r, cx + r, cy + r);

        if (unlocked) {
            // Solid glowing Emerald Green unlock ring + crisp checkmark!
            glowPaint.setShader(null);
            glowPaint.setColor(Color.argb(95, 56, 217, 108));
            canvas.drawCircle(cx, cy, r, glowPaint);

            ringPaint.setShader(null);
            ringPaint.setColor(Color.parseColor("#38D96C"));
            canvas.drawCircle(cx, cy, r, ringPaint);

            iconPaint.setColor(Color.parseColor("#38D96C"));
            // Minimalist unlocked checkmark
            canvas.drawLine(cx - r * 0.36f, cy + r * 0.02f, cx - r * 0.08f, cy + r * 0.30f, iconPaint);
            canvas.drawLine(cx - r * 0.08f, cy + r * 0.30f, cx + r * 0.38f, cy - r * 0.24f, iconPaint);
        } else {
            // Spinning 360-degree RGB Liquid Glass ring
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
            matrix.setRotate(angle, cx, cy);
            rgbGradient.setLocalMatrix(matrix);

            glowPaint.setShader(rgbGradient);
            canvas.drawOval(oval, glowPaint);

            ringPaint.setShader(rgbGradient);
            canvas.drawOval(oval, ringPaint);

            // Minimalist Face ID wireframe corners + eyes + smile
            iconPaint.setColor(Color.WHITE);
            float b = r * 0.44f;
            float e = r * 0.17f;
            // Corner brackets
            canvas.drawLine(cx - b, cy - b + e, cx - b, cy - b, iconPaint);
            canvas.drawLine(cx - b, cy - b, cx - b + e, cy - b, iconPaint);
            canvas.drawLine(cx + b - e, cy - b, cx + b, cy - b, iconPaint);
            canvas.drawLine(cx + b, cy - b, cx + b, cy - b + e, iconPaint);
            canvas.drawLine(cx - b, cy + b - e, cx - b, cy + b, iconPaint);
            canvas.drawLine(cx - b, cy + b, cx - b + e, cy + b, iconPaint);
            canvas.drawLine(cx + b - e, cy + b, cx + b, cy + b, iconPaint);
            canvas.drawLine(cx + b, cy + b, cx + b, cy + b - e, iconPaint);
            // Eyes
            canvas.drawLine(cx - b * 0.42f, cy - b * 0.18f, cx - b * 0.42f, cy - b * 0.02f, iconPaint);
            canvas.drawLine(cx + b * 0.42f, cy - b * 0.18f, cx + b * 0.42f, cy - b * 0.02f, iconPaint);
            // Subtle nose + smile arc
            canvas.drawArc(cx - b * 0.40f, cy - b * 0.05f, cx + b * 0.40f, cy + b * 0.46f, 22, 136, false, iconPaint);
        }
    }
}
