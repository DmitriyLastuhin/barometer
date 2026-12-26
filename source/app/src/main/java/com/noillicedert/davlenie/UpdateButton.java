package com.noillicedert.davlenie;

import android.app.Activity;
import android.view.View;

import java.lang.ref.WeakReference;

/** Кнопка ручной проверки обновлений в разделе «О приложении». */
public final class UpdateButton implements View.OnClickListener {
    private final WeakReference<Activity> activity;

    public UpdateButton(Activity activity) {
        this.activity = new WeakReference<>(activity);
    }

    @Override
    public void onClick(View view) {
        Updater.setAnchor(view);
        Activity current = activity.get();
        if (current != null && !current.isFinishing()) {
            Updater.checkNow(current);
        }
    }
}
