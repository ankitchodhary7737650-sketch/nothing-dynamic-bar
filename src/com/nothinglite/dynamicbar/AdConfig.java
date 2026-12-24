package com.nothinglite.dynamicbar;

/**
 * Official Google AdMob Configuration (by AB Studio).
 *
 * Pre-filled with Google's OFFICIAL TEST AD IDs (safe for testing, never bans your account).
 * To go LIVE and start earning real revenue:
 *   1. Replace the 4 IDs below with your real IDs from https://apps.admob.com/
 *   2. Set ENABLE_REAL_ADMOB = true
 *   3. Build via Gradle / GitHub Actions workflow (docs/build-admob-apk.yml) which pulls play-services-ads!
 *
 * IMPORTANT POLICY NOTE:
 *   NEVER place ads inside the floating Dynamic Bar overlay (on top of other apps).
 *   Ads only belong INSIDE MainActivity (Bottom Banner + Rewarded Video + occasional Interstitial).
 */
public final class AdConfig {

    private AdConfig() {}

    /** Flip to true inside Gradle/GitHub Actions builds that bundle play-services-ads SDK. */
    public static final boolean ENABLE_REAL_ADMOB = true;

    /** Real AdMob IDs for Nothing Dynamic Bar (pub-5052905272597489 — AB Studio). */
    public static final String PUBLISHER_ID = "pub-5052905272597489";
    public static final String ADMOB_APP_ID = "ca-app-pub-5052905272597489~1915144363";
    public static final String BANNER_UNIT_ID = "ca-app-pub-5052905272597489/1481641890";
    public static final String INTERSTITIAL_UNIT_ID = "ca-app-pub-5052905272597489/7432806721";
    /** Rewarded Interstitial unit ID (highest payout!). */
    public static final String REWARDED_UNIT_ID = "ca-app-pub-5052905272597489/5671159184";
    public static final boolean IS_REWARDED_INTERSTITIAL = true;

    /** Highest-paying frequency rules (prevents annoying users & AdMob penalties): */
    public static final long INTERSTITIAL_COOLDOWN_MS = 180_000L; // Max 1 every 3 minutes
    public static final int REWARD_UNLOCK_HOURS = 24;            // Watch 1 Rewarded Ad = 24h Pro theme unlock
}
