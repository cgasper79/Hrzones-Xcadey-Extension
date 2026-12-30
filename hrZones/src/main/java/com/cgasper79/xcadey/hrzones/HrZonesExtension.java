package com.cgasper79.xcadey.hrzones;

import android.content.res.Configuration;
import android.view.View;
import android.widget.RemoteViews;

import com.xcadey.sdk.FieldValue;
import com.xcadey.sdk.FieldViewConfig;
import com.xcadey.sdk.RideMetrics;
import com.xcadey.sdk.XcadeyExtension;

import java.util.Locale;

/**
 * Servicio de extensión que renderiza la pantalla de tiempo en zonas de FC.
 * El estado y la conexión continua con {@code XcadeySystem} residen en {@link HrZonesApp}
 * para seguir acumulando segundos aunque el usuario cambie de pantalla y el host desvincule
 * temporalmente este servicio.
 */
public final class HrZonesExtension extends XcadeyExtension {

    private static final String FIELD_ID = "hr-zones-screen";

    private static final String[] BADGE_LABELS = {
            "Z1 · RECUP", "Z2 · AERÓB", "Z3 · TEMPO", "Z4 · UMBRAL", "Z5 · VO2"
    };

    private static final int[] ZONE_COLOR_DAY_RES = {
            R.color.hr_day_z1,
            R.color.hr_day_z2,
            R.color.hr_day_z3,
            R.color.hr_day_z4,
            R.color.hr_day_z5
    };

    private static final int[] ZONE_COLOR_NIGHT_RES = {
            R.color.hr_night_z1,
            R.color.hr_night_z2,
            R.color.hr_night_z3,
            R.color.hr_night_z4,
            R.color.hr_night_z5
    };

    @Override
    protected String extensionId() {
        return "hr-zones-fullscreen";
    }

    @Override
    public void onCreate() {
        super.onCreate();
        // Si el usuario acaba de activar permisos o el host se reinició, reintentar al vincular.
        HrZonesApp.tracker(this).ensureConnected(true);
    }

    // No desconectamos el tracker en onDestroy() para no cortar LiveRideListener al cambiar de página.

    @Override
    protected FieldValue evaluateField(String fieldId, RideMetrics metrics) {
        if (!FIELD_ID.equals(fieldId)) return null;
        return buildScreen(metrics, false);
    }

    @Override
    protected FieldValue evaluateField(String fieldId, RideMetrics metrics, FieldViewConfig config) {
        if (!FIELD_ID.equals(fieldId)) return super.evaluateField(fieldId, metrics, config);
        return buildScreen(metrics, config.isPreview());
    }

    private FieldValue buildScreen(RideMetrics metrics, boolean isPreview) {
        boolean night = isNight(metrics);
        if (isPreview) {
            long[] sampleZones = new long[]{252, 1725, 1450, 690, 238};
            return FieldValue.graphic(renderViews(154, 2, sampleZones, night));
        }

        HrZonesTracker tracker = HrZonesApp.tracker(this);
        tracker.ensureConnected(false);
        HrZonesTracker.Snapshot snapshot = tracker.updateAndSnapshot(metrics);
        return FieldValue.graphic(
                renderViews(snapshot.bpm, snapshot.activeZone, snapshot.zoneSeconds, night));
    }

    private RemoteViews renderViews(int bpm, int activeZone, long[] seconds, boolean night) {
        RemoteViews views = new RemoteViews(getPackageName(), R.layout.view_hr_zones);

        int bgColor = getColor(night ? R.color.hr_night_bg : R.color.hr_day_bg);
        int primaryColor = getColor(night ? R.color.hr_night_text_primary : R.color.hr_day_text_primary);
        int secondaryColor = getColor(night ? R.color.hr_night_text_secondary : R.color.hr_day_text_secondary);
        int[] zoneColorRes = night ? ZONE_COLOR_NIGHT_RES : ZONE_COLOR_DAY_RES;

        views.setInt(R.id.root, "setBackgroundColor", bgColor);
        views.setTextViewText(R.id.tv_bpm, bpm > 0 ? String.valueOf(bpm) : "--");
        setTextColors(views, primaryColor, R.id.tv_bpm);
        setTextColors(views, secondaryColor, R.id.tv_bpm_unit, R.id.tv_total_footer);

        if (activeZone >= 0 && activeZone <= 4) {
            views.setTextViewText(R.id.tv_active_badge, BADGE_LABELS[activeZone]);
            views.setInt(R.id.tv_active_badge, "setBackgroundColor", getColor(zoneColorRes[activeZone]));
            views.setTextColor(R.id.tv_active_badge, getColor(
                    night ? R.color.hr_night_badge_active_text : R.color.hr_day_badge_active_text));
        } else {
            views.setTextViewText(R.id.tv_active_badge, "SIN PULSO");
            views.setInt(R.id.tv_active_badge, "setBackgroundColor", getColor(
                    night ? R.color.hr_night_badge_inactive_bg : R.color.hr_day_badge_inactive_bg));
            views.setTextColor(R.id.tv_active_badge, getColor(
                    night ? R.color.hr_night_badge_inactive_text : R.color.hr_day_badge_inactive_text));
        }

        long total = 0L;
        for (long s : seconds) total += s;
        long safeTotal = Math.max(total, 1L);

        int[] labelIds = {
                R.id.tv_z1_label, R.id.tv_z2_label, R.id.tv_z3_label, R.id.tv_z4_label, R.id.tv_z5_label
        };
        int[] textIds = {R.id.tv_z1_val, R.id.tv_z2_val, R.id.tv_z3_val, R.id.tv_z4_val, R.id.tv_z5_val};
        int[] dayBarIds = {R.id.pb_z1_day, R.id.pb_z2_day, R.id.pb_z3_day, R.id.pb_z4_day, R.id.pb_z5_day};
        int[] nightBarIds = {R.id.pb_z1_night, R.id.pb_z2_night, R.id.pb_z3_night, R.id.pb_z4_night, R.id.pb_z5_night};

        for (int i = 0; i < 5; i++) {
            int pct = total > 0 ? (int) Math.round((seconds[i] * 100.0) / safeTotal) : 0;
            String label = String.format(Locale.US, "%s (%d%%)", formatDuration(seconds[i]), pct);
            views.setTextColor(labelIds[i], getColor(zoneColorRes[i]));
            views.setTextViewText(textIds[i], label);
            views.setTextColor(textIds[i], primaryColor);
            views.setViewVisibility(dayBarIds[i], night ? View.GONE : View.VISIBLE);
            views.setViewVisibility(nightBarIds[i], night ? View.VISIBLE : View.GONE);
            views.setProgressBar(night ? nightBarIds[i] : dayBarIds[i], 100, pct, false);
        }

        views.setTextViewText(R.id.tv_total_footer, "TIEMPO EN ZONAS: " + formatDuration(total));
        return views;
    }

    /** Noche antes del amanecer o tras el atardecer; sin esos datos, el tema de Android. */
    private boolean isNight(RideMetrics metrics) {
        if (metrics != null) {
            Double now = metrics.get(RideMetrics.Metric.LOCAL_CLOCK_SECONDS);
            Double sunrise = metrics.get(RideMetrics.Metric.SUNRISE_LOCAL_SECONDS);
            Double sunset = metrics.get(RideMetrics.Metric.SUNSET_LOCAL_SECONDS);
            if (now != null && sunrise != null && sunset != null) {
                return now < sunrise || now > sunset;
            }
        }
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private static void setTextColors(RemoteViews views, int color, int... viewIds) {
        for (int id : viewIds) {
            views.setTextColor(id, color);
        }
    }

    private String formatDuration(long totalSeconds) {
        long h = totalSeconds / 3600;
        long m = (totalSeconds % 3600) / 60;
        long s = totalSeconds % 60;
        if (h > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        }
        return String.format(Locale.US, "%02d:%02d", m, s);
    }
}
