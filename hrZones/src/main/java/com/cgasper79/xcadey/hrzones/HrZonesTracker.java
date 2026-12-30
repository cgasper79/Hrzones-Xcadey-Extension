package com.cgasper79.xcadey.hrzones;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import com.xcadey.sdk.ConfigurationListener;
import com.xcadey.sdk.LiveRideListener;
import com.xcadey.sdk.RideMetrics;
import com.xcadey.sdk.RideState;
import com.xcadey.sdk.RiderProfile;
import com.xcadey.sdk.XcadeySystem;

import java.util.EnumSet;
import java.util.List;

/**
 * Acumula el tiempo en zonas de FC (Z1–Z5) durante toda la actividad usando una conexión
 * persistente de {@link XcadeySystem} ligada a {@link HrZonesApp}, independientemente de qué
 * pantalla de datos esté visible en el Alpha 800.
 */
final class HrZonesTracker
        implements XcadeySystem.Listener, LiveRideListener, ConfigurationListener {

    private static final String TAG = "HrZonesTracker";
    private static final String HOST_SERVICE = "com.xcadey.sdk.host.XcadeyHostService";

    private static final String PREFS_NAME = "hr_zones_state";
    private static final String KEY_LAST_ELAPSED = "last_elapsed_seconds";
    private static final String KEY_ZONE_PREFIX = "zone_seconds_";

    private static final long RECONNECT_COOLDOWN_MS = 5_000L;

    static final class Snapshot {
        final int bpm;
        final int activeZone;
        final long[] zoneSeconds;

        Snapshot(int bpm, int activeZone, long[] zoneSeconds) {
            this.bpm = bpm;
            this.activeZone = activeZone;
            this.zoneSeconds = zoneSeconds;
        }
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final XcadeySystem system;

    private XcadeySystem.Status connectionStatus = XcadeySystem.Status.DISCONNECTED;
    private long lastConnectAttemptMs = 0L;
    private boolean reconnectScheduled = false;

    private final Runnable reconnectTask = () -> {
        reconnectScheduled = false;
        ensureConnectedOnMain(true);
    };

    private RideState currentRideState = RideState.IDLE;

    // Límites superiores por defecto (se actualizan con RiderProfile si RIDER_PROFILE está autorizado)
    private int z1Max = 122;
    private int z2Max = 135;
    private int z3Max = 146;
    private int z4Max = 158;

    private final long[] zoneSeconds = new long[5];
    private double lastElapsedSeconds = -1.0;

    HrZonesTracker(Context appContext) {
        Context ctx = appContext.getApplicationContext();
        prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        synchronized (this) {
            restoreState();
        }
        system = new XcadeySystem(ctx, new ComponentName(BuildConfig.HOST_PACKAGE, HOST_SERVICE));
    }

    void ensureConnected(boolean force) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            ensureConnectedOnMain(force);
        } else {
            mainHandler.post(() -> ensureConnectedOnMain(force));
        }
    }

    private void ensureConnectedOnMain(boolean force) {
        if (connectionStatus == XcadeySystem.Status.READY
                || connectionStatus == XcadeySystem.Status.CONNECTING) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (!force && lastConnectAttemptMs > 0L && (now - lastConnectAttemptMs) < RECONNECT_COOLDOWN_MS) {
            return;
        }
        lastConnectAttemptMs = now;
        mainHandler.removeCallbacks(reconnectTask);
        reconnectScheduled = false;
        connectionStatus = XcadeySystem.Status.CONNECTING;
        system.connect(
                this,
                this,
                EnumSet.of(LiveRideListener.Event.METRICS),
                this,
                EnumSet.of(ConfigurationListener.Scope.RIDER_PROFILE)
        );
    }

    private void scheduleReconnect() {
        if (reconnectScheduled) return;
        reconnectScheduled = true;
        mainHandler.postDelayed(reconnectTask, RECONNECT_COOLDOWN_MS);
    }

    // --- XcadeySystem.Listener ---
    @Override
    public void onStatus(XcadeySystem.Status status) {
        connectionStatus = status;
        Log.d(TAG, "Estado de conexión con host: " + status);
        if (status == XcadeySystem.Status.READY || status == XcadeySystem.Status.CONNECTING) {
            mainHandler.removeCallbacks(reconnectTask);
            reconnectScheduled = false;
        } else if (status == XcadeySystem.Status.DISCONNECTED
                || status == XcadeySystem.Status.UNAVAILABLE
                || status == XcadeySystem.Status.BUSY
                || status == XcadeySystem.Status.NOT_ENABLED) {
            scheduleReconnect();
        }
    }

    @Override
    public void onRideState(RideState state) {
        synchronized (this) {
            if (state == RideState.IDLE && hasState()) {
                resetState(true);
            }
            currentRideState = state;
        }
    }

    // --- LiveRideListener ---
    @Override
    public void onAccess(boolean granted) {
        Log.d(TAG, "Acceso LIVE_RIDE concedido: " + granted);
    }

    @Override
    public void onMetrics(RideMetrics metrics) {
        synchronized (this) {
            updateZoneTotals(metrics);
        }
    }

    // --- ConfigurationListener ---
    @Override
    public void onRiderProfile(RiderProfile profile) {
        if (profile == null) return;

        List<RiderProfile.Zone> zones = profile.heartRateZones();
        if (zones != null && zones.size() >= 4) {
            Double m0 = zones.get(0).maximum();
            Double m1 = zones.get(1).maximum();
            Double m2 = zones.get(2).maximum();
            Double m3 = zones.get(3).maximum();
            synchronized (this) {
                if (m0 != null) z1Max = m0.intValue();
                if (m1 != null) z2Max = m1.intValue();
                if (m2 != null) z3Max = m2.intValue();
                if (m3 != null) z4Max = m3.intValue();
            }
        }
    }

    synchronized Snapshot updateAndSnapshot(RideMetrics metrics) {
        // Respaldo si LIVE_RIDE no está concedido; no duplica porque lastElapsedSeconds avanza
        // en pasos enteros de 1s.
        int currentBpm = updateZoneTotals(metrics);
        int activeZone = currentBpm > 0 ? getZoneIndex(currentBpm) : -1;
        return new Snapshot(currentBpm, activeZone, zoneSeconds.clone());
    }

    private int updateZoneTotals(RideMetrics metrics) {
        if (metrics == null || !metrics.isRideActive()) {
            return 0;
        }

        Double elapsedObj = metrics.get(RideMetrics.Metric.ELAPSED_SECONDS);
        Double hrObj = metrics.get(RideMetrics.Metric.HEART_RATE_BPM);

        int currentBpm = (hrObj != null && hrObj > 0) ? hrObj.intValue() : 0;
        int activeZone = currentBpm > 0 ? getZoneIndex(currentBpm) : -1;

        if (elapsedObj != null) {
            double elapsed = elapsedObj;
            boolean changed = false;
            if (elapsed < lastElapsedSeconds) {
                // Nueva actividad con tiempo reiniciado.
                resetState(false);
                lastElapsedSeconds = elapsed;
                changed = true;
            } else if (lastElapsedSeconds < 0) {
                lastElapsedSeconds = elapsed;
                changed = true;
            } else {
                double diff = elapsed - lastElapsedSeconds;
                boolean paused = currentRideState == RideState.PAUSED_MANUALLY
                        || currentRideState == RideState.PAUSED_AUTOMATICALLY;
                if (paused) {
                    if (elapsed > lastElapsedSeconds) {
                        lastElapsedSeconds = elapsed;
                        changed = true;
                    }
                } else if (diff >= 1.0 && diff <= 10.0) {
                    long delta = (long) Math.floor(diff);
                    if (activeZone >= 0) {
                        zoneSeconds[activeZone] += delta;
                    }
                    lastElapsedSeconds += delta;
                    changed = true;
                } else if (diff > 10.0) {
                    lastElapsedSeconds = elapsed;
                    changed = true;
                }
            }
            if (changed) {
                persistState();
            }
        }

        return currentBpm;
    }

    private int getZoneIndex(int bpm) {
        if (bpm <= z1Max) return 0;
        if (bpm <= z2Max) return 1;
        if (bpm <= z3Max) return 2;
        if (bpm <= z4Max) return 3;
        return 4;
    }

    private boolean hasState() {
        if (lastElapsedSeconds >= 0) return true;
        for (long s : zoneSeconds) {
            if (s > 0L) return true;
        }
        return false;
    }

    private void resetState(boolean clearPrefs) {
        for (int i = 0; i < 5; i++) {
            zoneSeconds[i] = 0L;
        }
        lastElapsedSeconds = -1.0;
        if (clearPrefs) {
            prefs.edit().clear().apply();
        }
    }

    private void restoreState() {
        lastElapsedSeconds = Double.longBitsToDouble(
                prefs.getLong(KEY_LAST_ELAPSED, Double.doubleToRawLongBits(-1.0)));
        for (int i = 0; i < 5; i++) {
            zoneSeconds[i] = prefs.getLong(KEY_ZONE_PREFIX + i, 0L);
        }
    }

    private void persistState() {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putLong(KEY_LAST_ELAPSED, Double.doubleToRawLongBits(lastElapsedSeconds));
        for (int i = 0; i < 5; i++) {
            editor.putLong(KEY_ZONE_PREFIX + i, zoneSeconds[i]);
        }
        editor.apply();
    }
}
