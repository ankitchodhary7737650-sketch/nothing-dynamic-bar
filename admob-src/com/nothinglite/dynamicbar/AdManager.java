package com.nothinglite.dynamicbar;

import android.app.Activity;
import android.view.Gravity;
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
 */
public final class AdManager {

    private static InterstitialAd interstitialAd;
    private static RewardedInterstitialAd rewardedInterAd;
    private static long lastInterMs = 0L;

    private AdManager() {}

    public static void init(Activity activity, FrameLayout rootContainer) {
        if (!AdConfig.ENABLE_REAL_ADMOB || activity == null) return;
        MobileAds.initialize(activity, status -> {
            attachBottomBanner(activity, rootContainer);
            preloadInterstitial(activity);
            preloadRewardedInterstitial(activity);
        });
    }

    private static void attachBottomBanner(Activity activity, FrameLayout container) {
        if (container == null) return;
        AdView adView = new AdView(activity);
        adView.setAdSize(AdSize.BANNER);
        adView.setAdUnitId(AdConfig.BANNER_UNIT_ID);
        adView.setAdListener(new com.google.android.gms.ads.AdListener() {
            @Override
            public void onAdLoaded() {
                if (container.getChildCount() > 0) {
                    android.view.View first = container.getChildAt(0);
                    if (first.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                        FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) first.getLayoutParams();
                        flp.bottomMargin = Math.round(54f * activity.getResources().getDisplayMetrics().density);
                        first.setLayoutParams(flp);
                    }
                }
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        container.addView(adView, lp);
        adView.loadAd(new AdRequest.Builder().build());
    }

    public static void preloadInterstitial(Activity activity) {
        InterstitialAd.load(activity, AdConfig.INTERSTITIAL_UNIT_ID, new AdRequest.Builder().build(),
                new InterstitialAdLoadCallback() {
                    @Override public void onAdLoaded(InterstitialAd ad) { interstitialAd = ad; }
                    @Override public void onAdFailedToLoad(LoadAdError err) { interstitialAd = null; }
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
        RewardedInterstitialAd.load(activity, AdConfig.REWARDED_UNIT_ID, new AdRequest.Builder().build(),
                new RewardedInterstitialAdLoadCallback() {
                    @Override public void onAdLoaded(RewardedInterstitialAd ad) { rewardedInterAd = ad; }
                    @Override public void onAdFailedToLoad(LoadAdError err) { rewardedInterAd = null; }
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
