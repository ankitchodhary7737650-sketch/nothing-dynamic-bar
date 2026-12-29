package com.nothinglite.dynamicbar;

import android.app.Activity;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd;
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback;

/**
 * Production Google Mobile Ads SDK manager (compiled by Gradle / GitHub Actions):
 *  - Full-width Anchored Adaptive Banner visible across all 5 tabs inside MainActivity
 *    (Home, Features, Studio, Alerts, Settings) — NEVER on floating Dynamic Bar overlay!
 *  - Policy-safe auto-reload on every app open/resume (>= 30s throttle)
 *  - Interstitial (max 1 every 3 minutes)
 *  - Rewarded Interstitial (highest payout)
 *  - Zero debug text shown to end users (diagnostics go to Logcat only)
 */
public final class AdManager {

    private static final String TAG = "NothingAdMob";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long RESUME_RELOAD_COOLDOWN_MS = 30_000L;

    private static InterstitialAd interstitialAd;
    private static RewardedInterstitialAd rewardedInterAd;
    private static AdView bannerView;
    private static AdSize currentAdSize;
    private static FrameLayout rootRef;
    private static boolean sdkReady = false;
    private static boolean bannerRetryDone = false;
    private static long lastBannerReqMs = 0L;
    private static long lastInterMs = 0L;

    private static String bannerState = "Init";
    private static String interState = "Init";
    private static String rewardState = "Init";

    private AdManager() {}

    public static String getStatus() {
        return "Banner: " + bannerState + " · Inter: " + interState + " · Reward: " + rewardState;
    }

    private static String errLabel(LoadAdError err) {
        if (err == null) return "Failed";
        int code = err.getCode();
        if (code == 3) return "No Fill (3)";
        if (code == 2) return "Network (2)";
        if (code == 1) return "Invalid ID (1)";
        if (code == 0) return "Internal (0)";
        return "Err (" + code + ")";
    }

    private static AdSize computeAdaptiveSize(Activity activity) {
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        int widthDp = Math.max(320, Math.round(dm.widthPixels / dm.density));
        return AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, widthDp);
    }

    private static void setWebBottomMarginPx(FrameLayout container, int px) {
        if (container == null || container.getChildCount() == 0) return;
        MAIN.post(() -> {
            View first = container.getChildAt(0);
            if (first != null && first.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) first.getLayoutParams();
                if (flp.bottomMargin != px) {
                    flp.bottomMargin = px;
                    first.setLayoutParams(flp);
                }
            }
        });
    }

    public static void init(Activity activity, FrameLayout rootContainer) {
        if (!AdConfig.ENABLE_REAL_ADMOB || activity == null) return;
        rootRef = rootContainer;
        if (ProManager.isPro(activity)) {
            Log.d(TAG, "PRO unlocked — ads disabled");
            hideAllAds();
            return;
        }
        MobileAds.initialize(activity, status -> {
            sdkReady = true;
            Log.d(TAG, "MobileAds initialized");
            MAIN.post(() -> {
                if (ProManager.isPro(activity)) {
                    hideAllAds();
                    return;
                }
                attachBottomBanner(activity, rootContainer);
                preloadInterstitial(activity);
                preloadRewardedInterstitial(activity);
            });
        });
    }

    public static void hideAllAds() {
        MAIN.post(() -> {
            interstitialAd = null;
            rewardedInterAd = null;
            if (bannerView != null) {
                try {
                    bannerView.setVisibility(View.GONE);
                    if (rootRef != null) rootRef.removeView(bannerView);
                    bannerView.destroy();
                } catch (Throwable ignored) {}
                bannerView = null;
            }
            if (rootRef != null) {
                setWebBottomMarginPx(rootRef, 0);
            }
            bannerState = "PRO (Ad-Free)";
            interState = "PRO";
            rewardState = "PRO";
        });
    }

    public static void onResume(Activity activity) {
        if (!AdConfig.ENABLE_REAL_ADMOB || activity == null) return;
        if (ProManager.isPro(activity)) {
            hideAllAds();
            return;
        }
        MAIN.post(() -> {
            if (bannerView != null) {
                try { bannerView.resume(); } catch (Throwable ignored) {}
            }
            if (!sdkReady) return;
            long now = System.currentTimeMillis();
            if ((now - lastBannerReqMs) >= RESUME_RELOAD_COOLDOWN_MS) {
                lastBannerReqMs = now;
                bannerRetryDone = false;
                if (bannerView != null) {
                    Log.d(TAG, "Auto-reloading banner on app resume");
                    bannerView.loadAd(new AdRequest.Builder().build());
                } else if (rootRef != null) {
                    attachBottomBanner(activity, rootRef);
                }
                if (interstitialAd == null) preloadInterstitial(activity);
                if (rewardedInterAd == null) preloadRewardedInterstitial(activity);
            }
        });
    }

    public static void onPause() {
        MAIN.post(() -> {
            if (bannerView != null) {
                try { bannerView.pause(); } catch (Throwable ignored) {}
            }
        });
    }

    public static void onDestroy() {
        MAIN.post(() -> {
            if (bannerView != null) {
                try {
                    if (rootRef != null) rootRef.removeView(bannerView);
                    bannerView.destroy();
                } catch (Throwable ignored) {}
                bannerView = null;
            }
            rootRef = null;
        });
    }

    public static void reloadAds(Activity activity) {
        if (!AdConfig.ENABLE_REAL_ADMOB || activity == null) return;
        bannerRetryDone = false;
        lastBannerReqMs = System.currentTimeMillis();
        if (!sdkReady) {
            init(activity, rootRef);
            return;
        }
        MAIN.post(() -> {
            if (bannerView != null) {
                bannerView.loadAd(new AdRequest.Builder().build());
            } else {
                attachBottomBanner(activity, rootRef);
            }
            preloadInterstitial(activity);
            preloadRewardedInterstitial(activity);
        });
    }

    private static void attachBottomBanner(Activity activity, FrameLayout container) {
        if (container == null || activity == null || activity.isFinishing()) return;
        if (bannerView != null) {
            try { container.removeView(bannerView); bannerView.destroy(); } catch (Throwable ignored) {}
            bannerView = null;
        }
        currentAdSize = computeAdaptiveSize(activity);
        lastBannerReqMs = System.currentTimeMillis();

        AdView adView = new AdView(activity);
        bannerView = adView;
        adView.setBackgroundColor(Color.TRANSPARENT);
        adView.setAdSize(currentAdSize);
        adView.setAdUnitId(AdConfig.BANNER_UNIT_ID);
        adView.setElevation(12f);
        adView.setVisibility(View.GONE);
        adView.setAdListener(new com.google.android.gms.ads.AdListener() {
            @Override
            public void onAdLoaded() {
                bannerState = "Loaded";
                Log.d(TAG, "Adaptive banner loaded");
                adView.setVisibility(View.VISIBLE);
                adView.bringToFront();
                int hPx = currentAdSize != null ? currentAdSize.getHeightInPixels(activity)
                        : Math.round(54f * activity.getResources().getDisplayMetrics().density);
                setWebBottomMarginPx(container, hPx);
            }

            @Override
            public void onAdFailedToLoad(LoadAdError err) {
                bannerState = errLabel(err);
                Log.w(TAG, "Banner failed: " + bannerState + " — " + (err != null ? err.getMessage() : ""));
                adView.setVisibility(View.GONE);
                setWebBottomMarginPx(container, 0);
                // One gentle retry only on transient network/internal errors (policy-safe)
                if (!bannerRetryDone && err != null && (err.getCode() == 2 || err.getCode() == 0)) {
                    bannerRetryDone = true;
                    MAIN.postDelayed(() -> {
                        if (!activity.isFinishing() && bannerView == adView) {
                            lastBannerReqMs = System.currentTimeMillis();
                            adView.loadAd(new AdRequest.Builder().build());
                        }
                    }, 25_000L);
                }
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        container.addView(adView, lp);
        adView.bringToFront();
        adView.loadAd(new AdRequest.Builder().build());
    }

    public static void preloadInterstitial(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        InterstitialAd.load(activity, AdConfig.INTERSTITIAL_UNIT_ID, new AdRequest.Builder().build(),
                new InterstitialAdLoadCallback() {
                    @Override
                    public void onAdLoaded(InterstitialAd ad) {
                        interstitialAd = ad;
                        interState = "Ready";
                        Log.d(TAG, "Interstitial loaded");
                    }

                    @Override
                    public void onAdFailedToLoad(LoadAdError err) {
                        interstitialAd = null;
                        interState = errLabel(err);
                        Log.w(TAG, "Interstitial failed: " + interState);
                    }
                });
    }

    public static void showInterstitialIfReady(Activity activity) {
        if (activity == null || ProManager.isPro(activity)) return;
        long now = System.currentTimeMillis();
        if (interstitialAd == null || (now - lastInterMs) < AdConfig.INTERSTITIAL_COOLDOWN_MS) return;
        lastInterMs = now;
        InterstitialAd ad = interstitialAd;
        interstitialAd = null;
        ad.show(activity);
        preloadInterstitial(activity);
    }

    public static void preloadRewardedInterstitial(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        RewardedInterstitialAd.load(activity, AdConfig.REWARDED_UNIT_ID, new AdRequest.Builder().build(),
                new RewardedInterstitialAdLoadCallback() {
                    @Override
                    public void onAdLoaded(RewardedInterstitialAd ad) {
                        rewardedInterAd = ad;
                        rewardState = "Ready";
                        Log.d(TAG, "Rewarded Interstitial loaded");
                    }

                    @Override
                    public void onAdFailedToLoad(LoadAdError err) {
                        rewardedInterAd = null;
                        rewardState = errLabel(err);
                        Log.w(TAG, "Rewarded failed: " + rewardState);
                    }
                });
    }

    public static void showRewardedInterstitial(Activity activity, Runnable onReward) {
        if (activity == null || ProManager.isPro(activity)) {
            if (onReward != null) onReward.run();
            return;
        }
        if (rewardedInterAd == null) {
            preloadRewardedInterstitial(activity);
            return;
        }
        RewardedInterstitialAd ad = rewardedInterAd;
        rewardedInterAd = null;
        ad.show(activity, rewardItem -> {
            if (onReward != null) onReward.run();
        });
        preloadRewardedInterstitial(activity);
    }
}
