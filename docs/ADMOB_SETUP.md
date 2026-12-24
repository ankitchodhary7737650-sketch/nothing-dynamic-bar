# Google AdMob Monetization Setup (AB Studio — Hinglish Guide)

## Sabse Zyada Paise Kaunsa Ad Deta Hai?
1. **Rewarded Video Ad (Highest Pay — 3x to 8x Banner!)**: User 1 chhota video dekhta hai → 24 ghante ke liye Pro Themes (`Neon Wave`, `iPhone Bar`, `NOTHING`) unlock.
2. **Interstitial Ad (Medium-High Pay)**: Sirf kabhi-kabhi (max 1 ad per 3 minutes) Studio page band karne par.
3. **Bottom Banner Ad (Steady Daily Income)**: `MainActivity` ke neeche clean patti.

> **Important Rule:** Floating Dynamic Bar overlay par (doosre apps ke upar) **kabhi ads mat lagana** — AdMob aur Google Play account **ban** kar dete hain.

## Configured Real AdMob IDs (AB Studio)
- **Publisher ID:** `pub-5052905272597489` (`docs/app-ads.txt`)
- **App ID:** `ca-app-pub-5052905272597489~1915144363`
- **Banner Unit:** `ca-app-pub-5052905272597489/1481641890`
- **Interstitial Unit:** `ca-app-pub-5052905272597489/7432806721`
- **Rewarded Interstitial Unit:** `ca-app-pub-5052905272597489/5671159184`

## Cloud Build (Google Mobile Ads SDK APK)
- Copy `docs/build-admob-apk.yml` into `.github/workflows/build-admob-apk.yml` on GitHub (or open this repo in Android Studio and run `gradle assembleRelease`).
- `admob-src/com/nothinglite/dynamicbar/AdManager.java` automatically loads Banner + Interstitial + Rewarded Interstitial inside `MainActivity` (never on top of the floating Dynamic Bar overlay!).
