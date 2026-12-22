package com.nothinglite.dynamicbar;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public class LockBarActivity extends Activity {

    public static volatile LockBarActivity activeInstance = null;

    public static void dismissInstant() {
        LockBarActivity inst = activeInstance;
        if (inst != null) {
            inst.runOnUiThread(() -> {
                try { inst.finish(); inst.overridePendingTransition(0, 0); } catch (Throwable ignored) {}
            });
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout pill;
    private String openKey = "";

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activeInstance = this;

        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                            | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);

        String mode = getIntent().getStringExtra("mode");
        boolean faceScan = "face_scan".equals(mode);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.TRANSPARENT);
        root.setOnClickListener(v -> finish());

        pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setElevation(dp(20));

        if (faceScan) {
            String lockStyle = getIntent().getStringExtra("style");
            if (lockStyle == null || lockStyle.isEmpty()) lockStyle = Prefs.getLockStyle(this);
            // Sleek Liquid Glass Lock animation dropping cleanly JUST BELOW the camera cutout!
            pill.setPadding(dp(16), dp(10), dp(18), dp(10));
            GradientDrawable outerGlow = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[] { 0x995FE2FF, 0x887C4DFF, 0x99D71921 });
            outerGlow.setCornerRadius(dp(36));
            GradientDrawable glassBody = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] { Color.parseColor("#F5111622"), Color.parseColor("#FA050609") });
            glassBody.setCornerRadius(dp(34));
            glassBody.setStroke(dp(1), Color.parseColor("#75FFFFFF"));
            LayerDrawable layer = new LayerDrawable(new Drawable[] { outerGlow, glassBody });
            layer.setLayerInset(1, dp(2), dp(2), dp(2), dp(2));
            pill.setBackground(layer);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            FaceUnlockView fuv = new FaceUnlockView(this);
            fuv.setStyle(lockStyle);
            fuv.setUnlocked(false);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(44), dp(44));
            flp.setMarginEnd(dp(12));
            row.addView(fuv, flp);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView t1 = new TextView(this);
            t1.setText("lock_face".equals(lockStyle) ? "FACE LOCK" : ("lock_pill".equals(lockStyle) ? "LOCKED" : "LOCKING..."));
            t1.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            t1.setTextColor(Color.WHITE);
            TextView t2 = new TextView(this);
            t2.setText("lock_face".equals(lockStyle) ? "Looking for your face..." : "Secure Mode");
            t2.setTypeface(Typeface.MONOSPACE);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            t2.setTextColor(Color.parseColor("#7CE8FF"));
            col.addView(t1);
            col.addView(t2);
            row.addView(col);
            pill.addView(row);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.topMargin = dp(Prefs.getPopupDropDp(this));
            root.addView(pill, lp);
            setContentView(root);

            pill.setTranslationY(-dp(22));
            pill.setAlpha(0f);
            pill.animate().translationY(0f).alpha(1f).setDuration(150)
                    .setInterpolator(new DecelerateInterpolator(1.8f)).start();

            handler.postDelayed(this::collapseAndFinish, 2200);
            return;
        }

        // Notification pop-up on Lock Screen (slides cleanly BELOW camera cutout!)
        String pkg = getIntent().getStringExtra("pkg");
        String app = getIntent().getStringExtra("app");
        String title = getIntent().getStringExtra("title");
        String text = getIntent().getStringExtra("text");
        String accent = getIntent().getStringExtra("accent");
        openKey = getIntent().getStringExtra("key");
        if (pkg == null) pkg = "";
        if (app == null) app = "LIVE";
        if (title == null) title = "";
        if (text == null) text = "";
        if (accent == null || accent.isEmpty()) accent = "#5FE2FF";
        if (openKey == null) openKey = "";

        pill.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable outerGlow = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {
                        Color.argb(145, Color.red(Color.parseColor(accent)), Color.green(Color.parseColor(accent)), Color.blue(Color.parseColor(accent))),
                        Color.argb(120, 255, 255, 255),
                        Color.argb(135, 215, 25, 33)
                });
        outerGlow.setCornerRadius(dp(30));

        GradientDrawable glassBody = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { Color.parseColor("#F2141821"), Color.parseColor("#F806070A") });
        glassBody.setCornerRadius(dp(28));
        glassBody.setStroke(dp(1), Color.parseColor("#80FFFFFF"));

        LayerDrawable layer = new LayerDrawable(new Drawable[] { outerGlow, glassBody });
        layer.setLayerInset(1, dp(2), dp(2), dp(2), dp(2));
        pill.setBackground(layer);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView iconView = new ImageView(this);
        iconView.setBackgroundResource(R.drawable.lg_icon_frame);
        int pad = dp(5);
        iconView.setPadding(pad, pad, pad, pad);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        try {
            if (!pkg.isEmpty()) iconView.setImageDrawable(getPackageManager().getApplicationIcon(pkg));
            else iconView.setImageResource(R.mipmap.ic_launcher);
        } catch (Throwable ignored) {
            iconView.setImageResource(R.mipmap.ic_launcher);
        }
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(40), dp(40));
        ilp.setMarginEnd(dp(11));
        row.addView(iconView, ilp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView kTv = new TextView(this);
        kTv.setText("● " + app.toUpperCase());
        kTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        kTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        kTv.setTextColor(Color.parseColor(accent));
        textCol.addView(kTv);

        if (!title.isEmpty()) {
            TextView tTv = new TextView(this);
            tTv.setText(title);
            tTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tTv.setTextColor(Color.WHITE);
            tTv.setSingleLine(true);
            tTv.setEllipsize(TextUtils.TruncateAt.END);
            tTv.setPadding(0, dp(2), 0, 0);
            textCol.addView(tTv);
        }

        if (!text.isEmpty()) {
            TextView mTv = new TextView(this);
            mTv.setText(text);
            mTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            mTv.setTextColor(Color.parseColor("#CFD4DC"));
            mTv.setMaxLines(2);
            mTv.setEllipsize(TextUtils.TruncateAt.END);
            mTv.setPadding(0, dp(2), 0, 0);
            textCol.addView(mTv);
        }

        row.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        pill.addView(row);

        final String finalPkg = pkg;
        pill.setOnClickListener(v -> {
            DynamicNotifService.openNotificationOrApp(this, openKey, finalPkg);
            finish();
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(330), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(Prefs.getPopupDropDp(this));
        root.addView(pill, lp);

        setContentView(root);

        pill.setTranslationY(-dp(30));
        pill.setAlpha(0f);
        pill.animate()
                .translationY(0f).alpha(1f)
                .setDuration(160)
                .setInterpolator(new DecelerateInterpolator(1.8f))
                .start();

        int hideMs = Math.max(2, Prefs.getAutoHideSec(this)) * 1000;
        handler.postDelayed(this::collapseAndFinish, hideMs);
    }

    private void collapseAndFinish() {
        if (pill == null) { finish(); return; }
        pill.animate()
                .translationY(-dp(28)).alpha(0f)
                .setDuration(220)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(this::finish)
                .start();
    }

    @Override
    protected void onDestroy() {
        if (activeInstance == this) activeInstance = null;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
