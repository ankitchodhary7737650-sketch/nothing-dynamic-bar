package com.nothinglite.dynamicbar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * 60fps native Canvas renderer for the Neon Liquid Glass music experience:
 *  - MODE_SPECTRUM: Symmetrical dancing violet -> cyan -> magenta spectrum bars
 *  - MODE_AURA: Undulating glowing liquid-glass ribbon wave wrapping around the entire bar
 *  - MODE_MINI_WAVE: Compact glowing waveform strip beneath synced lyrics
 */
public class DancingWaveView extends View {

    public static final int MODE_SPECTRUM = 0;
    public static final int MODE_AURA = 1;
    public static final int MODE_MINI_WAVE = 2;

    private final int mode;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();
    private final RectF rectF = new RectF();

    private ValueAnimator anim;
    private float phase = 0f;
    private boolean playing = true;
    private boolean neonTheme = true;
    private float cornerRadPx = 48f;

    private int colCyan = Color.parseColor("#5FE2FF");
    private int colViolet = Color.parseColor("#9C4DFF");
    private int colPink = Color.parseColor("#FF4FD8");
    private int accent1 = colViolet;
    private int accent2 = colCyan;
    private int accent3 = colPink;

    private int lastW = 0;
    private int lastH = 0;
    private boolean shaderDirty = true;

    public DancingWaveView(Context ctx, int mode) {
        super(ctx);
        this.mode = mode;
        paint.setStyle(mode == MODE_AURA ? Paint.Style.STROKE : Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);

        setWillNotDraw(false);
        startLoop();
    }

    public void setPlaying(boolean isPlaying) {
        if (this.playing != isPlaying) {
            this.playing = isPlaying;
            invalidate();
        }
    }

    public void setNeonTheme(boolean neon) {
        if (this.neonTheme != neon) {
            this.neonTheme = neon;
            shaderDirty = true;
            invalidate();
        }
    }

    public void setPalette(int c1, int c2, int c3) {
        this.accent1 = c1;
        this.accent2 = c2;
        this.accent3 = c3;
        shaderDirty = true;
        invalidate();
    }

    public void resetNeonPalette() {
        setPalette(colViolet, colCyan, colPink);
    }

    public void setCornerRadiusPx(float r) {
        this.cornerRadPx = Math.max(8f, r);
        invalidate();
    }

    private void startLoop() {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
        anim.setDuration(2600L);
        anim.setInterpolator(new LinearInterpolator());
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.addUpdateListener(a -> {
            if (getVisibility() != VISIBLE) return;
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    public void pauseLoop() {
        if (anim != null && anim.isRunning()) anim.pause();
    }

    public void resumeLoop() {
        if (anim != null && anim.isPaused()) anim.resume();
        else if (anim == null || !anim.isRunning()) startLoop();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        lastW = w;
        lastH = h;
        shaderDirty = true;
    }

    private void ensureShader() {
        if (!shaderDirty || lastW <= 0 || lastH <= 0) return;
        shaderDirty = false;
        int[] cols = neonTheme
                ? new int[] { colCyan, colViolet, colPink, colCyan }
                : new int[] { accent2, accent1, accent3, accent2 };
        LinearGradient lg = new LinearGradient(0, 0, lastW, mode == MODE_AURA ? lastH : 0,
                cols, null, Shader.TileMode.CLAMP);
        paint.setShader(lg);
        glowPaint.setShader(lg);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 4 || h <= 4) return;
        ensureShader();

        if (mode == MODE_SPECTRUM) {
            drawSpectrum(canvas, w, h);
        } else if (mode == MODE_MINI_WAVE) {
            drawMiniWave(canvas, w, h);
        } else {
            drawAuraWaves(canvas, w, h);
        }
    }

    private void drawSpectrum(Canvas canvas, int w, int h) {
        int bars = Math.max(18, Math.min(34, (int) (w / Math.max(8f, dp(10)))));
        float gap = Math.max(2f, dp(3));
        float totalGap = gap * (bars - 1);
        float barW = Math.max(2.2f, (w * 0.90f - totalGap) / bars);
        float startX = (w - (bars * barW + totalGap)) * 0.5f;
        float mid = (bars - 1) * 0.5f;
        float ampScale = playing ? 1.0f : 0.24f;

        for (int i = 0; i < bars; i++) {
            float norm = 1.0f - Math.abs(i - mid) / Math.max(1f, mid);
            // Double-peak mountain contour matching the reference neon image
            float env = 0.28f + 0.72f * (float) Math.pow(norm, 1.35);
            float sidePeak = (float) Math.exp(-Math.pow((Math.abs(i - mid) / Math.max(1f, mid)) - 0.58f, 2) * 14f) * 0.42f;
            float envTotal = Math.min(1.0f, env + sidePeak);

            float wave1 = 0.5f + 0.5f * (float) Math.sin(phase * 3.0f + i * 0.58f);
            float wave2 = 0.5f + 0.5f * (float) Math.cos(phase * 5.0f - i * 0.85f);
            float barFrac = Math.max(0.12f, Math.min(1.0f, envTotal * (0.28f + 0.48f * wave1 + 0.24f * wave2) * ampScale));
            float barH = Math.max(dp(2.5f), barFrac * (h - dp(2)));
            float x = startX + i * (barW + gap);
            rectF.set(x, h - barH, x + barW, h);
            float r = barW * 0.5f;

            paint.setAlpha(playing ? 235 : 130);
            canvas.drawRoundRect(rectF, r, r, paint);
        }
    }

    private void drawMiniWave(Canvas canvas, int w, int h) {
        int bars = 19;
        float gap = Math.max(1.5f, dp(2));
        float barW = Math.max(1.8f, (w * 0.94f - gap * (bars - 1)) / bars);
        float startX = (w - (bars * barW + gap * (bars - 1))) * 0.5f;
        float cy = h * 0.5f;
        float mid = (bars - 1) * 0.5f;
        float ampScale = playing ? 1.0f : 0.22f;

        for (int i = 0; i < bars; i++) {
            float norm = 1.0f - Math.abs(i - mid) / Math.max(1f, mid);
            float env = 0.20f + 0.80f * (float) Math.pow(norm, 1.5);
            float wv = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(phase * 4.0f + i * 0.72f));
            float half = Math.max(dp(1.2f), (h * 0.46f) * env * wv * ampScale);
            float x = startX + i * (barW + gap);
            rectF.set(x, cy - half, x + barW, cy + half);
            paint.setAlpha(playing ? 220 : 120);
            canvas.drawRoundRect(rectF, barW * 0.5f, barW * 0.5f, paint);
        }
    }

    private void drawAuraWaves(Canvas canvas, int w, int h) {
        float inset = dp(3.5f);
        float amp = playing ? dp(3.4f) : dp(1.2f);
        float r = Math.min(cornerRadPx, Math.min(w, h) * 0.46f);

        // Soft thick glowing ribbon behind the bar border
        glowPaint.setStrokeWidth(dp(playing ? 7.5f : 5.0f));
        glowPaint.setAlpha(playing ? 88 : 52);
        rectF.set(inset, inset, w - inset, h - inset);
        canvas.drawRoundRect(rectF, r, r, glowPaint);

        // Crisp electric liquid glass wave tracing top & bottom edges
        paint.setStrokeWidth(dp(playing ? 2.4f : 1.7f));
        paint.setAlpha(playing ? 225 : 145);

        int segs = 40;
        wavePath.reset();
        // Top undulating ribbon
        for (int i = 0; i <= segs; i++) {
            float t = i / (float) segs;
            float x = r * 0.45f + t * (w - r * 0.90f);
            float env = (float) Math.sin(t * Math.PI);
            float dy = (float) Math.sin(phase * 2.0f + t * Math.PI * 3.0f) * amp * env;
            float y = inset + dp(1.2f) + dy;
            if (i == 0) wavePath.moveTo(x, y);
            else wavePath.lineTo(x, y);
        }
        canvas.drawPath(wavePath, paint);

        // Bottom undulating ribbon
        wavePath.reset();
        for (int i = 0; i <= segs; i++) {
            float t = i / (float) segs;
            float x = r * 0.45f + t * (w - r * 0.90f);
            float env = (float) Math.sin(t * Math.PI);
            float dy = (float) Math.cos(phase * 2.0f - t * Math.PI * 3.2f) * amp * env;
            float y = h - inset - dp(1.2f) + dy;
            if (i == 0) wavePath.moveTo(x, y);
            else wavePath.lineTo(x, y);
        }
        canvas.drawPath(wavePath, paint);

        // Crisp glossy outer rim
        paint.setStrokeWidth(dp(1.4f));
        paint.setAlpha(playing ? 195 : 120);
        rectF.set(inset, inset, w - inset, h - inset);
        canvas.drawRoundRect(rectF, r, r, paint);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
