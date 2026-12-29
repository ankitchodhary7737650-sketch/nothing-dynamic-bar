package com.nothinglite.dynamicbar;

import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Manages Device-ID-locked Lifetime PRO license verification against the public
 * hashed registry (ndb-pro.json — contains ONLY SHA-256 hashes, invoice codes & dates,
 * ZERO personal phone numbers or UTRs) and local Digital Bill persistence.
 */
public final class ProManager {

    private static final String PREFS = "ndb_pro_license_v1";
    private static final String HASH_SALT = "NDB-PRO-ABSTUDIO-v1|";
    private static final String ID_SALT = "NDB-ID-v1|";
    private static final String REGISTRY_URL = "https://ankitchodhary7737650-sketch.github.io/ndb-pro.json";
    // X.509 EC P-256 PUBLIC KEY ONLY (mathematically impossible to forge keys from this!)
    private static final String EC_PUB_B64 = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE0aTmS1lle4cXxy81DITYSdQndLN55ZJVobjPXNMCkd1Ri21VbFi/q/7q6rQmVCW5kY/Ra+DrUhQXwjM4ZCsvdg==";

    private ProManager() {}

    public interface SyncCallback {
        void onResult(String statusJson);
    }

    public static boolean isPro(Context ctx) {
        if (ctx == null) return false;
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean("pro_unlocked", false);
    }

    @SuppressLint("HardwareIds")
    public static String getDeviceId(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String cached = sp.getString("device_id", "");
        if (cached != null && cached.startsWith("NDB-") && cached.length() == 13) {
            return cached;
        }
        String raw = "";
        try {
            raw = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Throwable ignored) {}
        if (raw == null || raw.isEmpty()) {
            raw = Build.MANUFACTURER + "|" + Build.MODEL + "|" + Build.FINGERPRINT + "|" + System.currentTimeMillis();
        }
        String hex = sha256Hex(ID_SALT + raw).toUpperCase(Locale.US);
        String id = "NDB-" + hex.substring(0, 4) + "-" + hex.substring(4, 8);
        sp.edit().putString("device_id", id).apply();
        return id;
    }

    public static String getApprovalHash(Context ctx) {
        return sha256Hex(HASH_SALT + getDeviceId(ctx).toUpperCase(Locale.US));
    }

    public static String getStatusJson(Context ctx, boolean justApproved, boolean fromNetwork, String msg) {
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("isPro", sp.getBoolean("pro_unlocked", false));
            o.put("deviceId", getDeviceId(ctx));
            o.put("inv", sp.getString("pro_inv", ""));
            o.put("amt", sp.getInt("pro_amt", 29));
            o.put("dt", sp.getString("pro_dt", ""));
            o.put("plan", sp.getString("pro_plan", "Lifetime PRO"));
            o.put("pendingPhone", sp.getString("pending_phone", ""));
            o.put("pendingUtr", sp.getString("pending_utr", ""));
            o.put("justApproved", justApproved);
            o.put("unseenBill", sp.getBoolean("unseen_bill", false));
            o.put("fromNetwork", fromNetwork);
            if (msg != null) o.put("msg", msg);
            return o.toString();
        } catch (Throwable e) {
            return "{\"ok\":false,\"isPro\":false}";
        }
    }

    public static void markBillSeen(Context ctx) {
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean("unseen_bill", false).apply();
    }

    public static void savePendingRequest(Context ctx, String phone, String utr) {
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString("pending_phone", phone == null ? "" : phone.trim())
                .putString("pending_utr", utr == null ? "" : utr.trim())
                .apply();
    }

    public static String activateWithKey(Context ctx, String rawKey) {
        if (ctx == null || rawKey == null) return getStatusJson(ctx, false, false, "Activation key khali hai");
        String k = rawKey.trim();
        if (!k.startsWith("ABPRO-")) {
            return getStatusJson(ctx, false, false, "Galat key format (ABPRO-... se start honi chahiye)");
        }
        try {
            String tok = k.substring(6).replaceAll("\\s+", "");
            byte[] decoded = Base64.decode(tok, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            String payload = new String(decoded, StandardCharsets.UTF_8);
            String[] parts = payload.split("\\|", 4);
            if (parts.length != 4) {
                return getStatusJson(ctx, false, false, "Invalid activation key");
            }
            String inv = parts[0];
            int amt = Integer.parseInt(parts[1]);
            String dt = parts[2];
            byte[] sigBytes = Base64.decode(parts[3], Base64.DEFAULT);

            String devId = getDeviceId(ctx).toUpperCase(Locale.US);
            String signedMsg = "NDBPRO1|" + devId + "|" + inv + "|" + amt + "|" + dt;
            PublicKey pub = KeyFactory.getInstance("EC")
                    .generatePublic(new X509EncodedKeySpec(Base64.decode(EC_PUB_B64, Base64.DEFAULT)));
            Signature sig = Signature.getInstance("SHA256withECDSA");
            sig.initVerify(pub);
            sig.update(signedMsg.getBytes(StandardCharsets.UTF_8));
            if (!sig.verify(sigBytes)) {
                return getStatusJson(ctx, false, false, "Yeh key is phone (" + devId + ") ke liye nahi hai!");
            }

            String plan = amt >= 29 ? "Lifetime PRO" : "Developer Support";
            ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean("pro_unlocked", true)
                    .putBoolean("pro_offline_key", true)
                    .putString("pro_inv", inv)
                    .putInt("pro_amt", amt)
                    .putString("pro_dt", dt)
                    .putString("pro_plan", plan)
                    .putBoolean("unseen_bill", true)
                    .apply();
            return getStatusJson(ctx, true, false, "Lifetime PRO Unlocked! ✓");
        } catch (Throwable e) {
            return getStatusJson(ctx, false, false, "Key verify nahi hui — dobara sahi key paste karein");
        }
    }

    public static void syncAsync(Context ctx, SyncCallback cb) {
        final Context appCtx = ctx.getApplicationContext();
        new Thread(() -> {
            boolean justApproved = false;
            String msg = "Pending approval";
            try {
                String urlStr = REGISTRY_URL + "?t=" + System.currentTimeMillis();
                HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setUseCaches(false);
                conn.setRequestProperty("User-Agent", "NothingDynamicBar/1.13");
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    conn.disconnect();
                    if (cb != null) cb.onResult(getStatusJson(appCtx, false, false, "Network/Server (" + code + ")"));
                    return;
                }
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                conn.disconnect();

                JSONObject root = new JSONObject(sb.toString());
                if (root.optInt("schema", 0) != 1) {
                    if (cb != null) cb.onResult(getStatusJson(appCtx, false, false, "Invalid registry"));
                    return;
                }

                String myHash = getApprovalHash(appCtx);
                JSONArray arr = root.optJSONArray("approved");
                JSONObject matched = null;
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        Object item = arr.opt(i);
                        if (item instanceof JSONObject) {
                            JSONObject jo = (JSONObject) item;
                            if (myHash.equalsIgnoreCase(jo.optString("h", ""))) {
                                matched = jo;
                                break;
                            }
                        } else if (item instanceof String) {
                            if (myHash.equalsIgnoreCase((String) item)) {
                                matched = new JSONObject();
                                break;
                            }
                        }
                    }
                }

                SharedPreferences sp = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                boolean wasPro = sp.getBoolean("pro_unlocked", false);
                if (matched != null) {
                    String inv = matched.optString("inv", "AB-NDB-" + getDeviceId(appCtx).substring(4, 8));
                    int amt = matched.optInt("amt", 29);
                    String dt = matched.optString("dt", todayIst());
                    String plan = matched.optString("plan", "Lifetime PRO");
                    justApproved = !wasPro;
                    SharedPreferences.Editor ed = sp.edit()
                            .putBoolean("pro_unlocked", true)
                            .putString("pro_inv", inv)
                            .putInt("pro_amt", amt)
                            .putString("pro_dt", dt)
                            .putString("pro_plan", plan);
                    if (!wasPro) ed.putBoolean("unseen_bill", true);
                    ed.apply();
                    msg = "Lifetime PRO Active ✓";
                } else {
                    if (wasPro && !sp.getBoolean("pro_offline_key", false)) {
                        sp.edit().putBoolean("pro_unlocked", false).apply();
                    }
                    msg = sp.getBoolean("pro_offline_key", false)
                            ? "Lifetime PRO Active ✓"
                            : "QR pay karke WhatsApp par Activation Key lein";
                }
                if (cb != null) cb.onResult(getStatusJson(appCtx, justApproved, true, msg));
            } catch (Throwable e) {
                if (cb != null) cb.onResult(getStatusJson(appCtx, false, false, "Offline — internet check karein"));
            }
        }, "ndb-pro-sync").start();
    }

    public static boolean savePngDataUrlToDownloads(Context ctx, String dataUrl, String fileName) {
        if (ctx == null || dataUrl == null || fileName == null) return false;
        try {
            int comma = dataUrl.indexOf(',');
            String b64 = comma >= 0 ? dataUrl.substring(comma + 1) : dataUrl;
            byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                cv.put(MediaStore.Downloads.MIME_TYPE, "image/png");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                ContentResolver resolver = ctx.getContentResolver();
                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) return false;
                try (OutputStream os = resolver.openOutputStream(uri)) {
                    if (os == null) return false;
                    os.write(bytes);
                    os.flush();
                }
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static String todayIst() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        return sdf.format(new Date());
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (Throwable e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
