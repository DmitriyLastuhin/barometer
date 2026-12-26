package com.noillicedert.davlenie;

import org.json.JSONException;
import org.json.JSONObject;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.Locale;

/** Разобранный version.json из GitHub Releases. */
final class UpdateManifest {
    final String sha256;
    final String apk;
    final String versionName;
    final int versionCode;
    final long size;

    private UpdateManifest(String sha256, String apk, String versionName,
                           int versionCode, long size) {
        this.sha256 = sha256;
        this.apk = apk;
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.size = size;
    }

    static UpdateManifest parse(String json) throws JSONException {
        JSONObject object = new JSONObject(json);
        String sha256 = object.optString("sha256", "").trim().toLowerCase(Locale.ROOT);
        if (!UpdatePolicy.validSha256(sha256)) {
            throw new JSONException("Некорректная контрольная сумма APK");
        }
        String apk = object.optString("apk", "").trim();
        if (apk.isEmpty()) {
            throw new JSONException("Не указан адрес APK");
        }
        try {
            URL url = new URL(apk);
            String protocol = url.getProtocol().toLowerCase(Locale.ROOT);
            if (!"https".equals(protocol) && !"http".equals(protocol)) {
                throw new JSONException("Недопустимый адрес APK");
            }
        } catch (MalformedURLException e) {
            throw new JSONException("Некорректный адрес APK");
        }
        int versionCode = object.optInt("versionCode", 0);
        if (versionCode <= 0) {
            throw new JSONException("Не указан versionCode");
        }
        long size = object.optLong("size", -1L);
        if (object.has("size") && !object.isNull("size") && size <= 0L) {
            throw new JSONException("Некорректный размер APK");
        }
        return new UpdateManifest(sha256, apk,
                object.optString("versionName", "").trim(), versionCode, size);
    }
}
