# Google AdMob Monetization Setup (AB Studio — Hinglish Guide)

## Sabse Zyada Paise Kaunsa Ad Deta Hai?
1. **Rewarded Video Ad (Highest Pay — 3x to 8x Banner!)**: User 1 chhota video dekhta hai → 24 ghante ke liye Pro Themes (`Neon Wave`, `iPhone Bar`, `NOTHING`) unlock.
2. **Interstitial Ad (Medium-High Pay)**: Sirf kabhi-kabhi (max 1 ad per 3 minutes) Studio page band karne par.
3. **Bottom Banner Ad (Steady Daily Income)**: `MainActivity` ke neeche clean patti.

> **Important Rule:** Floating Dynamic Bar overlay par (doosre apps ke upar) **kabhi ads mat lagana** — AdMob aur Google Play account **ban** kar dete hain.

## Real AdMob Live Karne Ke 4 Steps
1. https://apps.admob.com/ par apni Gmail se free account banao.
2. Naya Android App add karo (`Nothing Dynamic Bar`) aur 4 IDs copy karo:
   - **App ID** (`ca-app-pub-...~...`)
   - **Banner Ad Unit ID**
   - **Rewarded Ad Unit ID**
   - **Interstitial Ad Unit ID**
3. [AdConfig.java](../src/com/nothinglite/dynamicbar/AdConfig.java) aur [build.gradle](../build.gradle) me apni real IDs paste karo aur `ENABLE_REAL_ADMOB = true` set karo.
4. `docs/app-ads.txt` me apna `pub-XXXXXXXXXXXXXXXX` daal kar GitHub Pages par publish karo, aur `docs/build-admob-apk.yml` (Gradle cloud build) ya Android Studio se APK build karo!
