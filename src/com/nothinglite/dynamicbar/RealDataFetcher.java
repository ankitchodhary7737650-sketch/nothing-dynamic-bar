package com.nothinglite.dynamicbar;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;

public final class RealDataFetcher {

    private RealDataFetcher() {}

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "NothingDynamicBar/2.0");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code);
            }
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return sb.toString();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static String wmoText(int code) {
        if (code == 0) return "Clear";
        if (code == 1 || code == 2) return "Partly Cloudy";
        if (code == 3) return "Cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code >= 95) return "Thunderstorm";
        return "Live";
    }

    public static JSONObject searchCity(String query) throws Exception {
        String encoded = URLEncoder.encode(query.trim(), "UTF-8");
        String raw = httpGet("https://geocoding-api.open-meteo.com/v1/search?name=" + encoded + "&count=1&language=en");
        JSONObject obj = new JSONObject(raw);
        JSONArray res = obj.optJSONArray("results");
        if (res == null || res.length() == 0) return null;
        JSONObject r = res.getJSONObject(0);
        JSONObject out = new JSONObject();
        out.put("name", r.optString("name", query));
        out.put("country", r.optString("country_code", ""));
        out.put("lat", r.getDouble("latitude"));
        out.put("lon", r.getDouble("longitude"));
        return out;
    }

    public static JSONObject fetchWeather(double lat, double lon, String cityLabel) throws Exception {
        String url = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,apparent_temperature,weather_code,relative_humidity_2m,wind_speed_10m&hourly=temperature_2m&forecast_hours=5&timezone=auto",
                lat, lon);
        String raw = httpGet(url);
        JSONObject obj = new JSONObject(raw);
        JSONObject cur = obj.getJSONObject("current");
        JSONObject hourly = obj.optJSONObject("hourly");

        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("city", cityLabel == null || cityLabel.isEmpty() ? "Current Location" : cityLabel);
        out.put("temp", Math.round(cur.getDouble("temperature_2m")));
        out.put("feels", Math.round(cur.optDouble("apparent_temperature", cur.getDouble("temperature_2m"))));
        out.put("humidity", Math.round(cur.optDouble("relative_humidity_2m", 0)));
        out.put("wind", Math.round(cur.optDouble("wind_speed_10m", 0)));
        int code = cur.optInt("weather_code", 0);
        out.put("code", code);
        out.put("cond", wmoText(code));
        out.put("updatedAt", System.currentTimeMillis());

        JSONArray fc = new JSONArray();
        if (hourly != null) {
            JSONArray times = hourly.optJSONArray("time");
            JSONArray temps = hourly.optJSONArray("temperature_2m");
            if (times != null && temps != null) {
                int count = Math.min(4, Math.min(times.length(), temps.length()));
                for (int i = 0; i < count; i++) {
                    JSONObject item = new JSONObject();
                    String tStr = times.optString(i, "");
                    if (tStr.length() >= 16) tStr = tStr.substring(11, 16);
                    item.put("time", tStr);
                    item.put("temp", Math.round(temps.optDouble(i, 0)));
                    fc.put(item);
                }
            }
        }
        out.put("forecast", fc);
        return out;
    }

    public static String leagueUrl(String key) {
        if ("laliga".equals(key)) return "https://site.api.espn.com/apis/site/v2/sports/soccer/esp.1/scoreboard";
        if ("ucl".equals(key)) return "https://site.api.espn.com/apis/site/v2/sports/soccer/uefa.champions/scoreboard";
        if ("nba".equals(key)) return "https://site.api.espn.com/apis/site/v2/sports/basketball/nba/scoreboard";
        if ("f1".equals(key)) return "https://site.api.espn.com/apis/site/v2/sports/racing/f1/scoreboard";
        if ("nfl".equals(key)) return "https://site.api.espn.com/apis/site/v2/sports/football/nfl/scoreboard";
        if ("nhl".equals(key)) return "https://site.api.espn.com/apis/site/v2/sports/hockey/nhl/scoreboard";
        return "https://site.api.espn.com/apis/site/v2/sports/soccer/eng.1/scoreboard";
    }

    public static JSONObject fetchSports(String leagueKey) throws Exception {
        String raw = httpGet(leagueUrl(leagueKey));
        JSONObject obj = new JSONObject(raw);
        JSONArray events = obj.optJSONArray("events");
        JSONArray matches = new JSONArray();

        if (events != null) {
            int max = Math.min(8, events.length());
            for (int i = 0; i < max; i++) {
                JSONObject ev = events.getJSONObject(i);
                JSONObject stType = ev.optJSONObject("status") != null
                        ? ev.getJSONObject("status").optJSONObject("type") : null;
                String state = stType != null ? stType.optString("state", "") : "";
                String detail = stType != null ? stType.optString("shortDetail", "") : "";
                JSONArray compsWrap = ev.optJSONArray("competitions");
                JSONObject comp = (compsWrap != null && compsWrap.length() > 0) ? compsWrap.getJSONObject(0) : null;
                JSONArray competitors = comp != null ? comp.optJSONArray("competitors") : null;

                JSONObject m = new JSONObject();
                m.put("name", ev.optString("shortName", ev.optString("name", "")));
                m.put("state", state); // pre, in, post
                m.put("detail", detail);

                if (competitors != null && competitors.length() >= 2) {
                    JSONObject c1 = competitors.getJSONObject(0);
                    JSONObject c2 = competitors.getJSONObject(1);
                    String t1 = c1.optJSONObject("team") != null
                            ? c1.getJSONObject("team").optString("abbreviation", c1.getJSONObject("team").optString("shortDisplayName", ""))
                            : (c1.optJSONObject("athlete") != null ? c1.getJSONObject("athlete").optString("shortName", "P1") : "T1");
                    String t2 = c2.optJSONObject("team") != null
                            ? c2.getJSONObject("team").optString("abbreviation", c2.getJSONObject("team").optString("shortDisplayName", ""))
                            : (c2.optJSONObject("athlete") != null ? c2.getJSONObject("athlete").optString("shortName", "P2") : "T2");
                    m.put("t1", t1);
                    m.put("s1", c1.optString("score", "—"));
                    m.put("t2", t2);
                    m.put("s2", c2.optString("score", "—"));
                } else {
                    m.put("t1", ev.optString("shortName", ""));
                    m.put("s1", "");
                    m.put("t2", "");
                    m.put("s2", "");
                }
                matches.put(m);
            }
        }

        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("league", leagueKey);
        out.put("matches", matches);
        out.put("updatedAt", System.currentTimeMillis());
        return out;
    }

    public static final String GITHUB_LATEST_URL =
            "https://api.github.com/repos/ankitchodhary7737650-sketch/nothing-dynamic-bar/releases/latest";

    public static boolean isNewerVersion(String latestRaw, String currentRaw) {
        String latest = latestRaw == null ? "" : latestRaw.trim().replaceFirst("^[vV]", "");
        String current = currentRaw == null ? "" : currentRaw.trim().replaceFirst("^[vV]", "");
        if (latest.isEmpty()) return false;
        String[] lp = latest.split("[^0-9]+");
        String[] cp = current.split("[^0-9]+");
        int n = Math.max(lp.length, cp.length);
        for (int i = 0; i < n; i++) {
            int lv = (i < lp.length && !lp[i].isEmpty()) ? safeParseInt(lp[i]) : 0;
            int cv = (i < cp.length && !cp[i].isEmpty()) ? safeParseInt(cp[i]) : 0;
            if (lv != cv) return lv > cv;
        }
        return false;
    }

    private static int safeParseInt(String s) {
        try { return Integer.parseInt(s); } catch (Throwable ignored) { return 0; }
    }

    public static JSONObject checkGithubUpdate(String currentVersion) throws Exception {
        String raw = httpGet(GITHUB_LATEST_URL);
        JSONObject rel = new JSONObject(raw);
        String tag = rel.optString("tag_name", "");
        String name = rel.optString("name", tag);
        String body = rel.optString("body", "");
        String apkUrl = "";
        long apkSize = 0L;

        JSONArray assets = rel.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                String aname = a.optString("name", "");
                if (aname.toLowerCase(Locale.US).endsWith(".apk")) {
                    apkUrl = a.optString("browser_download_url", "");
                    apkSize = a.optLong("size", 0L);
                    break;
                }
            }
        }

        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("current", currentVersion);
        out.put("latest", tag);
        out.put("title", name);
        out.put("notes", body.length() > 360 ? body.substring(0, 360) + "..." : body);
        out.put("apkUrl", apkUrl);
        out.put("apkSizeKb", Math.round(apkSize / 1024.0));
        out.put("hasUpdate", !apkUrl.isEmpty() && isNewerVersion(tag, currentVersion));
        return out;
    }
}
