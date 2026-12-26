package com.noillicedert.davlenie;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Установка скачанного APK через системный PackageInstaller.
 *
 * Если установка из приложения ещё не разрешена, путь к файлу запоминается:
 * после возврата из системных настроек установка продолжится с того же APK.
 * Запасной путь — открыть файл через системный менеджер или страницу загрузки.
 */
public final class ApkInstaller {
    static final String ACTION_INSTALL_RESULT = "com.noillicedert.davlenie.INSTALL_RESULT";
    private static final String PENDING = "pending_install_apk";
    private static final String MIME = "application/vnd.android.package-archive";
    private static final String FILE_NAME = UpdateConfig.APK_FILE_NAME;

    private ApkInstaller() {
    }

    public static void install(Context context, final File file) {
        final Context appContext = context.getApplicationContext();
        boolean allowed = Api26.allowed(appContext);
        if (!allowed) {
            prefs(appContext).edit().putString(PENDING, file.getAbsolutePath()).apply();
            Updater.toast(appContext,
                    appContext.getString(R.string.update_install_permission));
            Api26.openSettings(appContext);
            return;
        }
        new Thread(() -> {
            boolean started = false;
            try {
                started = installWithPackageInstaller(appContext, file);
            } catch (Throwable ignored) {
            }
            if (started) {
                return;
            }
            try {
                Uri published = Api29.publish(appContext, file);
                if (published != null) {
                    Updater.toast(appContext,
                            appContext.getString(R.string.update_opening_installer));
                    openFile(appContext, published);
                    return;
                }
            } catch (Throwable ignored) {
            }
            openPage(appContext);
        }, "barometer-install").start();
    }

    /**
     * Создаёт сессию PackageInstaller и сразу открывает системный экран
     * подтверждения обновления — без файлового менеджера.
     */
    private static boolean installWithPackageInstaller(Context context, File file)
            throws Exception {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        params.setSize(file.length());
        params.setOriginatingUri(Uri.parse(UpdateConfig.APK_URL));
        int sessionId = installer.createSession(params);
        PackageInstaller.Session session = installer.openSession(sessionId);
        try {
            try (InputStream input = new FileInputStream(file);
                 OutputStream output = session.openWrite("barometer-update.apk", 0L,
                         file.length())) {
                byte[] buffer = new byte[65536];
                int read;
                while ((read = input.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                }
                output.flush();
                session.fsync(output);
            }
            Intent result = new Intent(context, InstallResultReceiver.class)
                    .setAction(ACTION_INSTALL_RESULT);
            int flags = PendingIntentFlags.forInstall(sessionId);
            android.app.PendingIntent pendingIntent =
                    android.app.PendingIntent.getBroadcast(context, sessionId, result, flags);
            session.commit(pendingIntent.getIntentSender());
            return true;
        } finally {
            try {
                session.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void resume(Context context) {
        Context appContext = context.getApplicationContext();
        try {
            SharedPreferences preferences = prefs(appContext);
            String path = preferences.getString(PENDING, "");
            if (path == null || path.length() == 0) {
                return;
            }
            File file = new File(path);
            if (!file.exists() || file.length() == 0) {
                preferences.edit().remove(PENDING).apply();
                return;
            }
            if (!Api26.allowed(appContext)) {
                Updater.toast(appContext,
                        appContext.getString(R.string.update_install_not_allowed));
                return;
            }
            preferences.edit().remove(PENDING).apply();
            install(appContext, file);
        } catch (Throwable ignored) {
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(UpdateConfig.PREFS, Context.MODE_PRIVATE);
    }

    /* Запасной путь для устройств, где PackageInstaller не сработал. */

    static void openDownloads(Context context) {
        Intent intent = new Intent("android.intent.action.VIEW_DOWNLOADS");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        tryOpen(context, intent, new String[]{
                "com.sec.android.app.myfiles",
                "com.google.android.apps.nbu.files",
                "com.android.documentsui",
                "com.google.android.documentsui",
                "com.android.providers.downloads.ui",
                "com.android.providers.downloads"
        }, 0);
    }

    static void openFile(Context context, Uri uri) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setDataAndType(uri, MIME);
        tryOpen(context, intent, new String[]{
                "com.sec.android.app.myfiles",
                "com.google.android.apps.nbu.files",
                "com.android.documentsui",
                "com.google.android.documentsui",
                "com.mi.android.globalFileexplorer",
                "com.android.fileexplorer",
                "com.huawei.hidisk",
                "com.coloros.filemanager",
                "com.oneplus.filemanager"
        }, 0);
    }

    static void tryOpen(Context context, Intent intent, String[] packages, int index) {
        if (index < packages.length) {
            intent.setPackage(packages[index]);
            new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    context.startActivity(intent);
                } catch (Exception e) {
                    tryOpen(context, intent, packages, index + 1);
                }
            });
            return;
        }
        intent.setPackage(null);
        if (intent.getData() != null) {
            openDownloads(context);
        } else {
            launch(context, intent);
        }
    }

    static void openPage(Context context) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(UpdateConfig.APK_URL));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            launch(context, intent);
        } catch (Throwable ignored) {
        }
    }

    static void launch(final Context context, final Intent intent) {
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                context.startActivity(intent);
            } catch (Throwable ignored) {
            }
        });
    }

    private static final class PendingIntentFlags {
        private PendingIntentFlags() {
        }

        static int forInstall(int requestCode) {
            int flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) {
                // Системный установщик дописывает в результат статус и Intent
                // подтверждения, поэтому на Android 12+ PendingIntent должен
                // быть изменяемым.
                flags |= android.app.PendingIntent.FLAG_MUTABLE;
            }
            return flags;
        }
    }

    private static final class Api29 {
        private Api29() {
        }

        static Uri publish(Context context, File file) throws Exception {
            cleanup(context);
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, FILE_NAME);
            values.put(MediaStore.Downloads.MIME_TYPE, MIME);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            Uri uri = context.getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                return null;
            }
            try (FileInputStream input = new FileInputStream(file);
                 OutputStream output = context.getContentResolver().openOutputStream(uri)) {
                if (output == null) {
                    return null;
                }
                byte[] buffer = new byte[65536];
                int read;
                while ((read = input.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                }
                output.flush();
            } catch (Throwable ignored) {
                return null;
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Downloads.IS_PENDING, 0);
            context.getContentResolver().update(uri, done, null, null);
            return uri;
        }

        private static void cleanup(Context context) {
            try {
                context.getContentResolver().delete(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        MediaStore.Downloads.DISPLAY_NAME + " LIKE ?",
                        new String[]{"barometer-update%"});
            } catch (Throwable ignored) {
            }
        }
    }

    private static final class Api26 {
        private Api26() {
        }

        static boolean allowed(Context context) {
            try {
                return context.getPackageManager().canRequestPackageInstalls();
            } catch (Throwable ignored) {
                return false;
            }
        }

        static void openSettings(Context context) {
            try {
                Intent intent = new Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + context.getPackageName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                launch(context, intent);
            } catch (Throwable ignored) {
            }
        }
    }
}
