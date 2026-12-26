package com.noillicedert.davlenie;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;
import androidx.core.os.CancellationSignal;

/**
 * Необязательное определение высоты над уровнем моря по GPS. Работает только
 * на переднем плане и только по явному включению в настройках; координаты
 * никуда не сохраняются — только высота.
 */
public final class AltitudeLocator {
    private static final long FRESH_MS = 15L * 60L * 1000L;
    private static final long REQUEST_TIMEOUT_MS = 35_000L;
    private static final long RETRY_DELAY_MS = 60_000L;
    private static final float MAX_VERTICAL_ACCURACY_M = 150.0f;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static CancellationSignal pending;
    private static Runnable pendingTimeout;
    private static long retryAfterElapsedMs;

    private AltitudeLocator() {
    }

    public static boolean hasPreciseLocationPermission(Context c) {
        return ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean isLocationEnabled(Context c) {
        LocationManager lm = (LocationManager) c.getApplicationContext()
                .getSystemService(Context.LOCATION_SERVICE);
        return lm != null && LocationManagerCompat.isLocationEnabled(lm);
    }

    public static boolean isPending() {
        return pending != null;
    }

    /**
     * Запускает одну попытку, если функция включена, разрешение есть, а
     * сохранённая высота устарела или отсутствует. Повторные вызовы во время
     * запроса и в течение минуты после него ничего не делают.
     */
    @SuppressLint("MissingPermission") // Проверено hasPreciseLocationPermission выше.
    public static void refreshIfNeeded(Context context) {
        Context app = context.getApplicationContext();
        if (!Prefs.isAltitudeNormEnabled(app) || !hasPreciseLocationPermission(app)) {
            return;
        }
        if (pending != null) {
            return;
        }
        long nowElapsed = SystemClock.elapsedRealtime();
        if (nowElapsed < retryAfterElapsedMs) {
            return;
        }
        if (hasFreshAltitude(app)) {
            return;
        }
        LocationManager lm = (LocationManager) app
                .getSystemService(Context.LOCATION_SERVICE);
        if (lm == null || !LocationManagerCompat.isLocationEnabled(lm)) {
            return;
        }
        String provider = preferredProvider(lm);
        try {
            Location last = lm.getLastKnownLocation(provider);
            storeIfUsable(app, last);
        } catch (RuntimeException ignored) {
            // Нет GPS-провайдера или доступ запрещён — попробуем запрос ниже.
        }
        if (hasFreshAltitude(app)) {
            return;
        }
        start(app, lm, provider);
    }

    /** Останавливает запрос при выключении показа высоты или потере разрешения. */
    public static void cancel() {
        if (pending != null) {
            pending.cancel();
            pending = null;
        }
        if (pendingTimeout != null) {
            MAIN.removeCallbacks(pendingTimeout);
            pendingTimeout = null;
        }
        retryAfterElapsedMs = 0L;
    }

    private static boolean hasFreshAltitude(Context app) {
        long at = Prefs.getAltitudeTimeMs(app);
        if (at <= 0L || Double.isNaN(Prefs.getAltitudeMeters(app))) {
            return false;
        }
        long age = System.currentTimeMillis() - at;
        return age >= 0L && age < FRESH_MS;
    }

    /**
     * На Android 12+ объединённый провайдер обычно даёт более точную высоту
     * (в том числе с поправкой на геоид). Если его нет — обычный GPS.
     */
    private static String preferredProvider(LocationManager lm) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && lm.getProvider(LocationManager.FUSED_PROVIDER) != null) {
            return LocationManager.FUSED_PROVIDER;
        }
        return LocationManager.GPS_PROVIDER;
    }

    @SuppressLint("MissingPermission") // Вызывается только после проверки разрешения.
    private static void start(Context app, LocationManager lm, String provider) {
        final CancellationSignal signal = new CancellationSignal();
        pending = signal;
        final Runnable timeout = new Runnable() {
            @Override
            public void run() {
                if (pending != signal) {
                    return;
                }
                pending = null;
                pendingTimeout = null;
                signal.cancel();
                retryAfterElapsedMs = SystemClock.elapsedRealtime() + RETRY_DELAY_MS;
            }
        };
        pendingTimeout = timeout;
        MAIN.postDelayed(timeout, REQUEST_TIMEOUT_MS);
        try {
            LocationManagerCompat.getCurrentLocation(lm, provider,
                    signal, ContextCompat.getMainExecutor(app), location -> {
                        if (pending != signal) {
                            return;
                        }
                        MAIN.removeCallbacks(timeout);
                        pending = null;
                        pendingTimeout = null;
                        storeIfUsable(app, location);
                        retryAfterElapsedMs = SystemClock.elapsedRealtime() + RETRY_DELAY_MS;
                    });
        } catch (RuntimeException e) {
            MAIN.removeCallbacks(timeout);
            pending = null;
            pendingTimeout = null;
            retryAfterElapsedMs = SystemClock.elapsedRealtime() + RETRY_DELAY_MS;
        }
    }

    private static boolean storeIfUsable(Context app, Location location) {
        if (location == null) {
            return false;
        }
        double altitude;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                && location.hasMslAltitude()) {
            altitude = location.getMslAltitudeMeters();
        } else if (location.hasAltitude()) {
            altitude = location.getAltitude();
        } else {
            return false;
        }
        if (!isPlausibleAltitude(altitude)) {
            return false;
        }
        if (location.hasVerticalAccuracy()
                && location.getVerticalAccuracyMeters() > MAX_VERTICAL_ACCURACY_M) {
            return false;
        }
        long time = location.getTime();
        if (time <= 0L) {
            time = System.currentTimeMillis();
        }
        if (time <= Prefs.getAltitudeTimeMs(app)) {
            return true;
        }
        Prefs.setAltitude(app, altitude, time);
        return true;
    }

    private static boolean isPlausibleAltitude(double altitudeMeters) {
        return Double.isFinite(altitudeMeters)
                && altitudeMeters >= -500.0
                && altitudeMeters <= 9000.0;
    }
}
