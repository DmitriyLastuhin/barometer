package com.noillicedert.davlenie;

import android.app.Application;

import androidx.appcompat.app.AppCompatDelegate;

public final class DavlenieApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        NotificationHelper.createChannels(this);
        Updater.install(this);
    }
}
