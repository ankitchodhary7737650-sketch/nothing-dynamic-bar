package com.nothinglite.dynamicbar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * REAL Live OpenStreetMap Mini-Map View (zero fake screenshots, zero API key!)
 * Matches the iOS Dynamic Island Maps card (rounded live map + blue heading arrow + route line!).
 */
public class MiniMapView extends View {

    private static final int ZOOM = 15;
    private static final Map<String, Bitmap> TILE_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) {
                    return size() > 24;
                }
            });

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Path arrowPath = new Path();
    private final RectF rf = new RectF();

    private double lat = Double.NaN;
    private double lon = Double.NaN;
    private float bearingDeg = 0f;
    private boolean hasGps = false;
    private boolean nothingMode = false;
    private String lastTileKey = "";
    private Bitmap centerTile = null;
    private float tileFracX = 0.5f;
    private float tileFracY = 0.5f;
    private volatile boolean fetching = false;

    public MiniMapView(Context ctx) {
        super(ctx);
        routePaint.setStyle(Paint.Style.STROKE);
        routePaint.setStrokeCap(Paint.Cap.ROUND);
        routePaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setNothingMode(boolean nothing) {
        if (this.nothingMode != nothing) {
            this.nothingMode = nothing;
            invalidate();
        }
    }

    public void setLocation(double latitude, double longitude, float bearing) {
        this.lat = latitude;
        this.lon = longitude;
        this.bearingDeg = bearing;
        this.hasGps = true;
        fetchTileIfNeeded();
        invalidate();
    }

    public void clearLocation() {
        this.hasGps = false;
        this.centerTile = null;
        invalidate();
    }

    private void fetchTileIfNeeded() {
        if (!hasGps || Double.isNaN(lat) || Double.isNaN(lon)) return;
        double n = Math.pow(2.0, ZOOM);
        double xExact = (lon + 180.0) / 360.0 * n;
        double latRad = Math.toRadians(Math.max(-85.0, Math.min(85.0, lat)));
        double yExact = (1.0 - Math.log(Math.tan(latRad) + 1.0 / Math.cos(latRad)) / Math.PI) / 2.0 * n;
        int tx = (int) Math.floor(xExact);
        int ty = (int) Math.floor(yExact);
        tileFracX = (float) (xExact - tx);
        tileFracY = (float) (yExact - ty);

        final String key = ZOOM + "/" + tx + "/" + ty;
        Bitmap cached = TILE_CACHE.get(key);
        if (cached != null) {
            centerTile = cached;
            lastTileKey = key;
            return;
        }
        if (key.equals(lastTileKey) || fetching) return;
        lastTileKey = key;
        fetching = true;

        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL("https://tile.openstreetmap.org/" + key + ".png");
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(7000);
                conn.setRequestProperty("User-Agent", "NothingDynamicBar/6.0 (AB Studio Android App)");
                if (conn.getResponseCode() == 200) {
                    InputStream is = conn.getInputStream();
                    Bitmap bm = BitmapFactory.decodeStream(is);
                    is.close();
                    if (bm != null) {
                        TILE_CACHE.put(key, bm);
                        mainHandler.post(() -> {
                            if (key.equals(lastTileKey)) {
                                centerTile = bm;
                                invalidate();
                            }
                        });
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                fetching = false;
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 4 || h <= 4) return;
        float d = getResources().getDisplayMetrics().density;
        float r = Math.min(w, h) * 0.42f; // Rounded squircle-circle matching iOS Maps Dynamic Island

        clipPath.reset();
        rf.set(0, 0, w, h);
        clipPath.addRoundRect(rf, r, r, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clipPath);

        if (centerTile != null && !centerTile.isRecycled()) {
            // Draw real OpenStreetMap tile centered cleanly on the user's real GPS point!
            float scale = Math.max(w, h) * 1.45f;
            float left = w * 0.5f - tileFracX * scale;
            float top = h * 0.5f - tileFracY * scale;
            rf.set(left, top, left + scale, top + scale);
            canvas.drawBitmap(centerTile, null, rf, null);

            // Subtle Nothing grayscale tint if Nothing mode is ON
            if (nothingMode) {
                p.setColor(0x55F4F4F0);
                canvas.drawRect(0, 0, w, h, p);
            }
        } else {
            // Clean honest vector radar grid when GPS or network tile isn't ready yet
            p.setColor(nothingMode ? 0xFFE9E9E4 : 0xFF101B2D);
            canvas.drawRect(0, 0, w, h, p);
            p.setColor(nothingMode ? 0x26111111 : 0x285FE2FF);
            p.setStrokeWidth(Math.max(1f, 0.8f * d));
            float step = Math.max(10f, 12f * d);
            for (float x = step * 0.5f; x < w; x += step) canvas.drawLine(x, 0, x, h, p);
            for (float y = step * 0.5f; y < h; y += step) canvas.drawLine(0, y, w, y, p);
            p.setStyle(Paint.Style.STROKE);
            canvas.drawCircle(w * 0.5f, h * 0.5f, Math.min(w, h) * 0.28f, p);
            p.setStyle(Paint.Style.FILL);
        }

        float cx = w * 0.5f, cy = h * 0.56f;
        // Blue live route line extending along heading
        canvas.save();
        canvas.rotate(bearingDeg, cx, cy);
        routePaint.setColor(nothingMode ? Color.parseColor("#D71921") : Color.parseColor("#2B7BFF"));
        routePaint.setStrokeWidth(Math.max(3f, 3.2f * d));
        canvas.drawLine(cx, cy + h * 0.35f, cx, cy - h * 0.42f, routePaint);

        // Soft glowing heading halo
        p.setShader(new LinearGradient(cx, cy, cx, cy - h * 0.32f,
                nothingMode ? 0x55D71921 : 0x665FE2FF, 0x00000000, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, Math.max(12f, 14f * d), p);
        p.setShader(null);

        // White outer puck + crisp blue/red directional navigation arrow
        p.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, Math.max(7.5f, 8f * d), p);
        p.setColor(nothingMode ? Color.parseColor("#D71921") : Color.parseColor("#2B7BFF"));
        arrowPath.reset();
        float ar = Math.max(4.5f, 5f * d);
        arrowPath.moveTo(cx, cy - ar);
        arrowPath.lineTo(cx + ar * 0.8f, cy + ar * 0.85f);
        arrowPath.lineTo(cx, cy + ar * 0.38f);
        arrowPath.lineTo(cx - ar * 0.8f, cy + ar * 0.85f);
        arrowPath.close();
        canvas.drawPath(arrowPath, p);
        canvas.restore();

        canvas.restore();

        // Outer glass/dot border
        routePaint.setColor(nothingMode ? 0x44111111 : 0x55FFFFFF);
        routePaint.setStrokeWidth(Math.max(1.5f, 1.2f * d));
        rf.set(1, 1, w - 1, h - 1);
        canvas.drawRoundRect(rf, r, r, routePaint);
    }
}
