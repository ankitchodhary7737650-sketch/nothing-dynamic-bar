# Nothing Dynamic Bar (Nothing Phone 3a Lite)

iOS Dynamic Island-style **expandable Dynamic Bar** Android app & Home Screen widget designed with **Nothing OS** aesthetics (monochrome dot-matrix vibe, Nothing Red `#D71921` accent, Glyph-style glow, Light & Dark mode) — powered by **100% real Android data**.

## Features (Zero Demo Data)

- **Floating Dynamic Bar Overlay** (`SYSTEM_ALERT_WINDOW`) centered around your punch-hole camera cutout across all apps, auto-switching by priority:
  1. Incoming / Active Phone Calls
  2. Fresh Notifications (6s pop-in)
  3. Active Delivery / Ride ETA (Zomato, Swiggy, Blinkit, Zepto, Amazon, Flipkart, Uber, Ola, Rapido)
  4. Active Google Maps / Waze Turn-by-Turn Navigation
  5. Active Media Playback (Spotify, YouTube Music, YouTube, JioSaavn, etc. via `MediaSessionManager`)
  6. Running Timer Countdown
  7. Idle: Real Clock + Real Battery % / Charging
- **Live Size & Appearance Settings** inside the app (syncs live to the floating overlay):
  - Width, Size Scale, Corner Radius, Camera Top Offset
  - Theme: Auto / Light / Dark + Pill Surface (Match Theme / Always Black)
  - Glyph LED Glow, Dual Bubble, Punch-Hole Dot, Vibration Tick
- **Real Open-Meteo Live Weather** (GPS or city search — no API key needed)
- **Real ESPN Live Sports Scoreboard** (EPL, La Liga, UCL, NBA, F1, NFL, NHL — plus real Cricket score notifications from Cricbuzz / ESPNcricinfo / Hotstar)
- **Real Battery Hardware Details** (%, AC Fast / USB / Wireless, °C temperature, mV voltage, health)
- **Real Quick Controls** (Flashlight/Torch, Ring/Vibrate/Silent cycle, Media Volume slider, Internet/Bluetooth/Hotspot/Display system panels)
- **Real Voice Recorder** (`.m4a` recording with live mic amplitude bars, playback & delete)
- **Real Connected Audio Devices** (Bluetooth earbuds / wired headset detection)
- **Resizable Home Screen Widget** (`4×1` default, resizable `2×1` to `4×2`)

## Download APK

Go to the **Releases** tab to download the latest signed `NothingDynamicBar.apk` directly.

*(Optional CI workflow template is included at `docs/build-apk.yml` — copy it to `.github/workflows/build-apk.yml` to enable automatic GitHub Actions builds.)*

## Permissions Used

| Permission | Purpose |
|---|---|
| `SYSTEM_ALERT_WINDOW` | Show floating Dynamic Bar overlay at the top of the screen |
| `Notification Access` | Read real Calls, Music sessions, Delivery, Maps & Notifications |
| `POST_NOTIFICATIONS` | Foreground overlay service & Timer completion alert |
| `CAMERA` | Real hardware Flashlight/Torch toggle |
| `RECORD_AUDIO` | Real `.m4a` voice recorder |
| `ACCESS_COARSE/FINE_LOCATION` | Optional GPS weather (or search any city manually) |
| `INTERNET` | Open-Meteo Weather & ESPN Live Sports scoreboards |

## Build Locally (Termux / Linux)

Zero Gradle required — compiles directly with `aapt2`, `javac`, `d8`, and `apksigner`:

```bash
# Termux prerequisites:
pkg install openjdk-21 aapt2 d8 apksigner zip python curl

# Download official Android API 34 android.jar into sdk/android.jar, then:
chmod +x build.sh
./build.sh NothingDynamicBar.apk
```

## License

MIT License — see [LICENSE](LICENSE).
