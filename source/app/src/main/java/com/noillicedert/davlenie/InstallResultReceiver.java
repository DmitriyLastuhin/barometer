package com.noillicedert.davlenie;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.text.TextUtils;
import android.widget.Toast;

/**
 * Результат установки через PackageInstaller.
 *
 * На части версий Android система присылает STATUS_PENDING_USER_ACTION с
 * Intent экрана подтверждения — его нужно показать самим. После успешной
 * установки пробуем открыть приложение.
 */
public final class InstallResultReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmation != null) {
                confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    context.startActivity(confirmation);
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(context, R.string.update_installed, Toast.LENGTH_SHORT).show();
            launch(context);
            return;
        }
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        String text = context.getString(R.string.update_install_failed);
        if (!TextUtils.isEmpty(message)) {
            text = text + ": " + message;
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show();
    }

    private static void launch(Context context) {
        try {
            Intent launch = context.getPackageManager()
                    .getLaunchIntentForPackage(context.getPackageName());
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                context.startActivity(launch);
            }
        } catch (Throwable ignored) {
        }
    }
}
