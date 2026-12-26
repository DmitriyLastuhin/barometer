package com.noillicedert.davlenie;

/** Адреса и имена файлов самообновления. Данные давления через сеть не идут. */
final class UpdateConfig {
    static final String MANIFEST_URL =
            "https://github.com/DmitriyLastuhin/barometer/releases/latest/download/version.json";
    static final String APK_URL =
            "https://github.com/DmitriyLastuhin/barometer/releases/latest/download/barometer-update.apk";
    static final String APK_FILE_NAME = "barometer-update.apk";
    static final String PREFS = "barometer_updater";

    private UpdateConfig() {
    }
}
