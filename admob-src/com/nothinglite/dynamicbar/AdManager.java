package com.nothinglite.dynamicbar;

import android.app.Activity;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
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
 *  - Bottom Banner inside MainActivity (NEVER on floating Dynamic Bar overlay!)
 *  - Interstitial (max 1 every 3 minutes!)
 *  - Rewarded Interstitial (highest payout!)
 *  - Real live status & error diagnostics reported to Settings -> Ad Status
 */
public final class AdManager {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static InterstitialAd interstitialAd;
    private static RewardedInterstitialAd rewardedInterAd;
    private static AdView bannerView;
    private static FrameLayout rootRef;
    private static boolean sdkReady = false;
    private static boolean bannerRetryDone = false;
    private static long lastInterMs = 0L;

    private static String bannerState = "Initializing...";
    private static String interState = "Init";
    private static String rewardState = "Init";

    private AdManager() {}

    public static String getStatus() {
        return "Banner: " + bannerState + " · Inter: " + interState + " · Reward: " + rewardState;
    }

    private static String errLabel(LoadAdError err) {
        if (err == null) return "Failed";
        int code = err.getCode();
        if (code == 3) return "No Fill (code 3)";
        if (code == 2) return "Network Err (2)";
        if (code == 1) return "Invalid ID (1)";
        if (code == 0) return "Internal Err (0)";
        return "Err (" + code + ")";
    }

    private static void pushStatus(Activity activity) {
        String s = getStatus();
        if (activity instanceof MainActivity) {
            ((MainActivity) activity).onAdStatusChanged(s);
        }
    }

    private static void setWebBottomMargin(Activity activity, FrameLayout container, int dp) {
        if (container == null || container.getChildCount() == 0) return;
        MAIN.post(() -> {
            View first = container.getChildAt(0);
            if (first != null && first.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) first.getLayoutParams();
                int target = Math.round(dp * activity.getResources().getDisplayMetrics().density);
                if (flp.bottomMargin != target) {
                    flp.bottomMargin = target;
                    first.setLayoutParams(flp);
                }
            }
        });
    }

    public static void init(Activity activity, FrameLayout rootContainer) {
        if (!AdConfig.ENABLE_REAL_ADMOB || activity == null) {
            bannerState = "Disabled";
            pushStatus(activity);
            return;
        }
        rootRef = rootContainer;
        bannerState = "Starting SDK...";
        pushStatus(activity);
        MobileAds.initialize(activity, status -> {
            sdkReady = true;
            MAIN.post(() -> {
                attachBottomBanner(activity, rootContainer);
                preloadInterstitial(activity);
                preloadRewardedInterstitial(activity);
            });
        });
    }

    public static void reloadAds(Activity activity) {
        if (!AdConfig.ENABLE_REAL_ADMOB || activity == null) return;
        bannerRetryDone = false;
        bannerState = "Loading...";
        interState = "Loading";
        rewardState = "Loading";
        pushStatus(activity);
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
        bannerState = "Loading...";
        pushStatus(activity);

        AdView adView = new AdView(activity);
        bannerView = adView;
        adView.setBackgroundColor(Color.TRANSPARENT);
        adView.setAdSize(AdSize.BANNER);
        adView.setAdUnitId(AdConfig.BANNER_UNIT_ID);
        adView.setElevation(12f);
        adView.setAdListener(new com.google.android.gms.ads.AdListener() {
            @Override
            public void onAdLoaded() {
                bannerState = "Loaded ✓";
                adView.setVisibility(View.VISIBLE);
                adView.bringToFront();
                setWebBottomMargin(activity, container, 54);
                pushStatus(activity);
            }

            @Override
            public void onAdFailedToLoad(LoadAdError err) {
                bannerState = errLabel(err);
                setWebBottomMargin(activity, container, 0);
                pushStatus(activity);
                // One gentle retry only on transient network/internal errors (policy-safe)
                if (!bannerRetryDone && err != null && (err.getCode() == 2 || err.getCode() == 0)) {
                    bannerRetryDone = true;
                    MAIN.postDelayed(() -> {
                        if (!activity.isFinishing() && bannerView == adView) {
                            adView.loadAd(new AdRequest.Builder().build());
                        }
                    }, 25000L);
                }
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        container.addView(adView, lp);
        adView.bringToFront();
        adView.loadAd(new AdRequest.Builder().build());
    }

    public static void preloadInterstitial(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        interState = "Loading";
        pushStatus(activity);
        InterstitialAd.load(activity, AdConfig.INTERSTITIAL_UNIT_ID, new AdRequest.Builder().build(),
                new InterstitialAdLoadCallback() {
                    @Override
                    public void onAdLoaded(InterstitialAd ad) {
                        interstitialAd = ad;
                        interState = "Ready ✓";
                        pushStatus(activity);
                    }

                    @Override
                    public void onAdFailedToLoad(LoadAdError err) {
                        interstitialAd = null;
                        interState = errLabel(err);
                        pushStatus(activity);
                    }
                });
    }

    public static void showInterstitialIfReady(Activity activity) {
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
        rewardState = "Loading";
        pushStatus(activity);
        RewardedInterstitialAd.load(activity, AdConfig.REWARDED_UNIT_ID, new AdRequest.Builder().build(),
                new RewardedInterstitialAdLoadCallback() {
                    @Override
                    public void onAdLoaded(RewardedInterstitialAd ad) {
                        rewardedInterAd = ad;
                        rewardState = "Ready ✓";
                        pushStatus(activity);
                    }

                    @Override
                    public void onAdFailedToLoad(LoadAdError err) {
                        rewardedInterAd = null;
                        rewardState = errLabel(err);
                        pushStatus(activity);
                    }
                });
    }

    public static void showRewardedInterstitial(Activity activity, Runnable onReward) {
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
