package com.nothinglite.dynamicbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Authentic Nothing OS Dot-Matrix renderer (AB Studio):
 *  - DotMatrixTextView: draws genuine 5x7 circular LED dot-matrix glyphs when dotMode=true,
 *    with smart fallback for Hindi/Devanagari/emoji so non-ASCII text is always 100% readable!
 *  - DotGridDrawable: crisp Nothing off-white (#F4F4F1) surface with tactile dot-grid matrix
 *    and subtle signature red dot accent.
 */
public class DotMatrixTextView extends TextView {

    private static final Map<Character, String[]> FONT_5X7 = new HashMap<>();

    static {
        FONT_5X7.put('A', new String[]{"01110","10001","10001","11111","10001","10001","10001"});
        FONT_5X7.put('B', new String[]{"11110","10001","10001","11110","10001","10001","11110"});
        FONT_5X7.put('C', new String[]{"01111","10000","10000","10000","10000","10000","01111"});
        FONT_5X7.put('D', new String[]{"11110","10001","10001","10001","10001","10001","11110"});
        FONT_5X7.put('E', new String[]{"11111","10000","10000","11110","10000","10000","11111"});
        FONT_5X7.put('F', new String[]{"11111","10000","10000","11110","10000","10000","10000"});
        FONT_5X7.put('G', new String[]{"01111","10000","10000","10111","10001","10001","01110"});
        FONT_5X7.put('H', new String[]{"10001","10001","10001","11111","10001","10001","10001"});
        FONT_5X7.put('I', new String[]{"01110","00100","00100","00100","00100","00100","01110"});
        FONT_5X7.put('J', new String[]{"00111","00010","00010","00010","10010","10010","01100"});
        FONT_5X7.put('K', new String[]{"10001","10010","10100","11000","10100","10010","10001"});
        FONT_5X7.put('L', new String[]{"10000","10000","10000","10000","10000","10000","11111"});
        FONT_5X7.put('M', new String[]{"10001","11011","10101","10101","10001","10001","10001"});
        FONT_5X7.put('N', new String[]{"10001","11001","10101","10011","10001","10001","10001"});
        FONT_5X7.put('O', new String[]{"01110","10001","10001","10001","10001","10001","01110"});
        FONT_5X7.put('P', new String[]{"11110","10001","10001","11110","10000","10000","10000"});
        FONT_5X7.put('Q', new String[]{"01110","10001","10001","10001","10101","10010","01101"});
        FONT_5X7.put('R', new String[]{"11110","10001","10001","11110","10100","10010","10001"});
        FONT_5X7.put('S', new String[]{"01111","10000","10000","01110","00001","00001","11110"});
        FONT_5X7.put('T', new String[]{"11111","00100","00100","00100","00100","00100","00100"});
        FONT_5X7.put('U', new String[]{"10001","10001","10001","10001","10001","10001","01110"});
        FONT_5X7.put('V', new String[]{"10001","10001","10001","10001","10001","01010","00100"});
        FONT_5X7.put('W', new String[]{"10001","10001","10001","10101","10101","11011","10001"});
        FONT_5X7.put('X', new String[]{"10001","10001","01010","00100","01010","10001","10001"});
        FONT_5X7.put('Y', new String[]{"10001","10001","01010","00100","00100","00100","00100"});
        FONT_5X7.put('Z', new String[]{"11111","00001","00010","00100","01000","10000","11111"});

        FONT_5X7.put('0', new String[]{"01110","10001","10011","10101","11001","10001","01110"});
        FONT_5X7.put('1', new String[]{"00100","01100","00100","00100","00100","00100","01110"});
        FONT_5X7.put('2', new String[]{"01110","10001","00001","00110","01000","10000","11111"});
        FONT_5X7.put('3', new String[]{"11110","00001","00001","01110","00001","00001","11110"});
        FONT_5X7.put('4', new String[]{"00010","00110","01010","10010","11111","00010","00010"});
        FONT_5X7.put('5', new String[]{"11111","10000","11110","00001","00001","10001","01110"});
        FONT_5X7.put('6', new String[]{"01110","10000","11110","10001","10001","10001","01110"});
        FONT_5X7.put('7', new String[]{"11111","00001","00010","00100","01000","01000","01000"});
        FONT_5X7.put('8', new String[]{"01110","10001","10001","01110","10001","10001","01110"});
        FONT_5X7.put('9', new String[]{"01110","10001","10001","01111","00001","00001","01110"});

        FONT_5X7.put(':', new String[]{"000","000","010","000","010","000","000"});
        FONT_5X7.put('.', new String[]{"000","000","000","000","000","000","010"});
        FONT_5X7.put('-', new String[]{"0000","0000","0000","1111","0000","0000","0000"});
        FONT_5X7.put('+', new String[]{"00000","00100","00100","11111","00100","00100","00000"});
        FONT_5X7.put('/', new String[]{"00001","00001","00010","00100","01000","10000","10000"});
        FONT_5X7.put('!', new String[]{"010","010","010","010","010","000","010"});
        FONT_5X7.put('?', new String[]{"01110","10001","00001","00110","00100","00000","00100"});
        FONT_5X7.put('%', new String[]{"11001","11010","00010","00100","01000","01011","10011"});
        FONT_5X7.put('(', new String[]{"0010","0100","1000","1000","1000","0100","0010"});
        FONT_5X7.put(')', new String[]{"0100","0010","0001","0001","0001","0010","0100"});
        FONT_5X7.put('·', new String[]{"000","000","000","010","000","000","000"});
        FONT_5X7.put('●', new String[]{"00000","01110","11111","11111","11111","01110","00000"});
        FONT_5X7.put('×', new String[]{"00000","10001","01010","00100","01010","10001","00000"});
        FONT_5X7.put('‹', new String[]{"001","010","100","010","001","000","000"});
        FONT_5X7.put('›', new String[]{"100","010","001","010","100","000","000"});
        FONT_5X7.put(' ', new String[]{"000","000","000","000","000","000","000"});
    }

    private boolean dotMode = false;
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int customDotColor = 0;

    public DotMatrixTextView(Context ctx) {
        super(ctx);
        dotPaint.setStyle(Paint.Style.FILL);
    }

    public void setDotMode(boolean enabled) {
        if (this.dotMode != enabled) {
            this.dotMode = enabled;
            invalidate();
        }
    }

    public boolean isDotMode() {
        return dotMode;
    }

    public void setDotColor(int col) {
        this.customDotColor = col;
        invalidate();
    }

    private boolean canRenderAsDots(String s) {
        if (s == null || s.isEmpty()) return false;
        int asciiCount = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toUpperCase(s.charAt(i));
            if (FONT_5X7.containsKey(c)) asciiCount++;
            else if (c > 127 && c != '·' && c != '●' && c != '×' && c != '‹' && c != '›') return false;
        }
        return asciiCount > 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        CharSequence cs = getText();
        String raw = cs != null ? cs.toString() : "";
        if (!dotMode || !canRenderAsDots(raw)) {
            super.onDraw(canvas);
            return;
        }

        String txt = raw.toUpperCase(Locale.US).trim();
        int padL = getPaddingLeft();
        int padR = getPaddingRight();
        int padT = getPaddingTop();
        int padB = getPaddingBottom();
        int availW = Math.max(1, getWidth() - padL - padR);
        int availH = Math.max(1, getHeight() - padT - padB);

        float textPx = getTextSize();
        float targetH = Math.min(availH * 0.86f, Math.max(textPx * 0.88f, 10f));
        float step = Math.max(1.25f, targetH / 7.2f);
        float radius = step * 0.43f;
        float gapCols = 1.0f;

        // Calculate total dot columns and auto-shrink slightly if needed so text never clips!
        int totalCols = 0;
        for (int i = 0; i < txt.length(); i++) {
            String[] g = FONT_5X7.get(txt.charAt(i));
            if (g == null) g = FONT_5X7.get(' ');
            totalCols += g[0].length();
            if (i < txt.length() - 1) totalCols += (int) gapCols;
        }
        float drawW = totalCols * step;
        if (drawW > availW && drawW > 0) {
            float ratio = availW / drawW;
            step = Math.max(1.05f, step * ratio);
            radius = step * 0.43f;
            drawW = totalCols * step;
        }
        // Ellipsize safely if still wider than box
        float drawH = 7 * step;
        int grav = getGravity();
        float startX = padL;
        if ((grav & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.CENTER_HORIZONTAL) {
            startX = padL + Math.max(0f, (availW - drawW) * 0.5f);
        } else if ((grav & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.RIGHT
                || (grav & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.END) {
            startX = getWidth() - padR - drawW;
        }
        float startY = padT + (availH - drawH) * 0.5f;

        dotPaint.setColor(customDotColor != 0 ? customDotColor : getCurrentTextColor());

        float x = startX;
        for (int i = 0; i < txt.length(); i++) {
            String[] g = FONT_5X7.get(txt.charAt(i));
            if (g == null) g = FONT_5X7.get(' ');
            int cols = g[0].length();
            if (x + cols * step > getWidth() - padR + step * 0.5f) break;
            for (int r = 0; r < 7; r++) {
                String row = g[r];
                for (int c = 0; c < cols; c++) {
                    if (row.charAt(c) == '1') {
                        canvas.drawCircle(x + (c + 0.5f) * step, startY + (r + 0.5f) * step, radius, dotPaint);
                    }
                }
            }
            x += (cols + gapCols) * step;
        }
    }

    /** Crisp Nothing OS off-white dot-matrix grid background drawable! */
    public static class DotGridDrawable extends Drawable {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint redPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private float cornerRadius = 48f;
        private float spacing = 14f;
        private int bgColor = 0xF2F4F4F0;
        private int gridDotColor = 0x22111111;
        private int strokeColor = 0x33111111;
        private boolean showRedDot = true;

        public DotGridDrawable(Context ctx, float radiusPx) {
            this.cornerRadius = radiusPx;
            float d = ctx.getResources().getDisplayMetrics().density;
            this.spacing = Math.max(8f, 6.5f * d);
            bgPaint.setStyle(Paint.Style.FILL);
            bgPaint.setColor(bgColor);
            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(gridDotColor);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(2f, 1.2f * d));
            strokePaint.setColor(strokeColor);
            redPaint.setStyle(Paint.Style.FILL);
            redPaint.setColor(Color.parseColor("#D71921"));
        }

        public void setCornerRadius(float r) { this.cornerRadius = r; invalidateSelf(); }
        public void setAlphaPct(int alpha255) {
            this.bgColor = Color.argb(Math.max(120, Math.min(252, alpha255)), 244, 244, 240);
            bgPaint.setColor(this.bgColor);
            invalidateSelf();
        }
        public void setShowRedDot(boolean s) { this.showRedDot = s; invalidateSelf(); }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            rf.set(b.left + 2f, b.top + 2f, b.right - 2f, b.bottom - 2f);
            canvas.drawRoundRect(rf, cornerRadius, cornerRadius, bgPaint);

            // Clip softly inside rounded rect so dots stay strictly inside!
            canvas.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(rf, cornerRadius, cornerRadius, android.graphics.Path.Direction.CW);
            canvas.clipPath(clip);

            float dotR = Math.max(1.1f, spacing * 0.105f);
            for (float y = b.top + spacing * 0.5f; y < b.bottom; y += spacing) {
                for (float x = b.left + spacing * 0.5f; x < b.right; x += spacing) {
                    canvas.drawCircle(x, y, dotR, dotPaint);
                }
            }
            if (showRedDot && b.width() > 140) {
                canvas.drawCircle(b.right - spacing * 1.4f, b.top + spacing * 1.2f, Math.max(4f, spacing * 0.24f), redPaint);
            }
            canvas.restore();
            canvas.drawRoundRect(rf, cornerRadius, cornerRadius, strokePaint);
        }

        @Override public void setAlpha(int alpha) { bgPaint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { bgPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
