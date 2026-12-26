package com.noillicedert.davlenie;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;
import android.widget.Toast;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Самообновление «Барометра» по образцу «Прогноза транспорта».
 *
 * Проверка запускается при выходе приложения на передний план (переход
 * счётчика запущенных Activity 0 → 1), а не при переходах между его экранами.
 * Автоматическая проверка молчаливая; ручная сообщает результат.
 */
public final class Updater {
    private static final String LAST_SHA = "last_sha";
    private static final String LAST_SHA_AT = "last_sha_at";
    private static final Object RUN_LOCK = new Object();
    private static volatile boolean running;
    private static WeakReference<Activity> visible = new WeakReference<>(null);
    private static WeakReference<View> anchor = new WeakReference<>(null);

    private Updater() {
    }

    /** Регистрирует проверку обновлений при каждом выходе приложения вперёд. */
    public static void install(Application application) {
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            private int started;

            @Override
            public void onActivityStarted(Activity activity) {
                if (started == 0) {
                    visible = new WeakReference<>(activity);
                    checkOnForeground(activity);
                }
                started++;
            }

            @Override
            public void onActivityStopped(Activity activity) {
                if (started > 0) {
                    started--;
                }
            }

            @Override
            public void onActivityResumed(Activity activity) {
                visible = new WeakReference<>(activity);
            }

            @Override
            public void onActivityPaused(Activity activity) {
                Activity current = visible.get();
                if (current == activity) {
                    visible = new WeakReference<>(null);
                }
            }

            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
    }

    public static void setAnchor(View view) {
        anchor = new WeakReference<>(view);
    }

    /** Ручная проверка: всегда обращается к version.json, даже если недавно проверяла. */
    public static void checkNow(Activity activity) {
        if (activity == null) {
            return;
        }
        visible = new WeakReference<>(activity);
        start(activity.getApplicationContext(), true);
    }

    private static void checkOnForeground(Activity activity) {
        Context context = activity.getApplicationContext();
        try {
            ApkInstaller.resume(context);
        } catch (Throwable ignored) {
        }
        start(context, false);
    }

    private static void start(Context context, boolean manual) {
        synchronized (RUN_LOCK) {
            if (running) {
                if (manual) {
                    toast(context, context.getString(R.string.update_check_running));
                }
                return;
            }
            running = true;
            Thread thread = new Thread(new Worker(context.getApplicationContext(), manual),
                    "barometer-update");
            thread.setDaemon(true);
            thread.start();
        }
    }

    private static final class Worker implements Runnable {
        private final Context context;
        private final boolean manual;

        Worker(Context context, boolean manual) {
            this.context = context;
            this.manual = manual;
        }

        @Override
        public void run() {
            try {
                work();
            } catch (Throwable ignored) {
                if (manual) {
                    toast(context, context.getString(R.string.update_check_failed));
                }
            } finally {
                synchronized (RUN_LOCK) {
                    running = false;
                }
            }
        }

        private void work() throws Exception {
            if (manual) {
                toast(context, context.getString(R.string.update_checking));
            }
            UpdateManifest manifest = UpdateManifest.parse(
                    httpGet(UpdateConfig.MANIFEST_URL));
            PackageManager manager = context.getPackageManager();
            PackageInfo current = manager.getPackageInfo(context.getPackageName(),
                    PackageManager.GET_SIGNING_CERTIFICATES);
            if (!UpdatePolicy.isNewer(manifest.versionCode, current.versionCode)) {
                if (manual) {
                    toast(context, context.getString(R.string.update_none));
                }
                return;
            }
            if (UpdatePolicy.sameSha(manifest.sha256, sha256(context.getPackageCodePath()))) {
                if (manual) {
                    toast(context, context.getString(R.string.update_none));
                }
                return;
            }
            SharedPreferences prefs = prefs(context);
            long now = System.currentTimeMillis();
            if (!manual && UpdatePolicy.shouldSuppressAutomatic(manifest.sha256,
                    prefs.getString(LAST_SHA, ""), prefs.getLong(LAST_SHA_AT, 0L), now)) {
                return;
            }
            if (manual) {
                toast(context, context.getString(R.string.update_downloading));
            }

            File part = new File(context.getCacheDir(), UpdateConfig.APK_FILE_NAME + ".part");
            File apk = new File(context.getCacheDir(), UpdateConfig.APK_FILE_NAME);
            deleteQuietly(part);
            String actualSha;
            try {
                actualSha = download(manifest.apk, part);
            } catch (Exception e) {
                deleteQuietly(part);
                throw e;
            }
            if (!UpdatePolicy.sameSha(manifest.sha256, actualSha)
                    || (manifest.size > 0L && part.length() != manifest.size)) {
                deleteQuietly(part);
                if (manual) {
                    toast(context, context.getString(R.string.update_file_invalid));
                }
                return;
            }

            PackageInfo archive = manager.getPackageArchiveInfo(part.getAbsolutePath(),
                    PackageManager.GET_SIGNING_CERTIFICATES);
            if (archive == null) {
                deleteQuietly(part);
                if (manual) {
                    toast(context, context.getString(R.string.update_file_invalid));
                }
                return;
            }
            if (!sameSignature(archive, current)) {
                deleteQuietly(part);
                if (manual) {
                    toast(context, context.getString(R.string.update_wrong_signature));
                }
                return;
            }
            if (archive.versionCode != manifest.versionCode
                    || !UpdatePolicy.isNewer(archive.versionCode, current.versionCode)) {
                deleteQuietly(part);
                if (manual) {
                    toast(context, context.getString(R.string.update_none));
                }
                return;
            }
            deleteQuietly(apk);
            if (!part.renameTo(apk)) {
                deleteQuietly(part);
                throw new IOException("Не удалось сохранить скачанный APK");
            }
            ApkInstaller.install(context, apk);
            prefs.edit().putString(LAST_SHA, manifest.sha256)
                    .putLong(LAST_SHA_AT, now).apply();
        }
    }

    private static boolean sameSignature(PackageInfo archive, PackageInfo installed) {
        SigningInfo archiveInfo = archive.signingInfo;
        SigningInfo installedInfo = installed.signingInfo;
        if (archiveInfo == null || installedInfo == null) {
            return false;
        }
        Signature[] expected = archiveInfo.getApkContentsSigners();
        Signature[] actual = installedInfo.getApkContentsSigners();
        if (expected == null || actual == null
                || expected.length == 0 || expected.length != actual.length) {
            return false;
        }
        for (Signature wanted : expected) {
            boolean found = false;
            for (Signature present : actual) {
                if (wanted.equals(present)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    private static String httpGet(String address) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        try {
            connection.setConnectTimeout(20_000);
            connection.setReadTimeout(20_000);
            connection.setRequestProperty("User-Agent", "barometer-updater");
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code);
            }
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                }
                return new String(output.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String download(String address, File target) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        try {
            connection.setConnectTimeout(20_000);
            connection.setReadTimeout(60_000);
            connection.setRequestProperty("User-Agent", "barometer-updater");
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code);
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream raw = connection.getInputStream();
                 BufferedInputStream input = new BufferedInputStream(raw);
                 FileOutputStream output = new FileOutputStream(target)) {
                byte[] buffer = new byte[65536];
                int read;
                while ((read = input.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                }
                output.flush();
            }
            return hex(digest.digest());
        } finally {
            connection.disconnect();
        }
    }

    private static String sha256(String path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(path)) {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = input.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
        }
        return hex(digest.digest());
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            int number = value & 0xff;
            if (number < 16) {
                result.append('0');
            }
            result.append(Integer.toHexString(number));
        }
        return result.toString();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(UpdateConfig.PREFS, Context.MODE_PRIVATE);
    }

    static void toast(final Context context, final String text) {
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Toast.makeText(context, text, Toast.LENGTH_LONG).show();
                announce(text);
            } catch (Throwable ignored) {
            }
        });
    }

    private static void announce(String text) {
        try {
            View target = anchor.get();
            if (target == null || !target.isAttachedToWindow() || !target.isShown()) {
                Activity activity = visible.get();
                if (activity == null) {
                    return;
                }
                Window window = activity.getWindow();
                if (window == null) {
                    return;
                }
                target = window.getDecorView();
            }
            if (target != null) {
                target.announceForAccessibility(text);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void deleteQuietly(File file) {
        try {
            if (file != null && file.exists()) {
                file.delete();
            }
        } catch (Throwable ignored) {
        }
    }
}
