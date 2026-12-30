package com.cgasper79.xcadey.hrzones;

import android.app.Application;
import android.content.Context;

/**
 * Mantiene vivo el {@link HrZonesTracker} durante todo el ciclo de vida del proceso para que
 * la suscripción a métricas en vivo no se corte cuando el host desvincula {@link HrZonesExtension}
 * al cambiar de pantalla de datos.
 */
public final class HrZonesApp extends Application {

    private HrZonesTracker tracker;

    @Override
    public void onCreate() {
        super.onCreate();
        tracker = new HrZonesTracker(this);
        tracker.ensureConnected(true);
    }

    public static HrZonesTracker tracker(Context context) {
        return ((HrZonesApp) context.getApplicationContext()).tracker;
    }
}
