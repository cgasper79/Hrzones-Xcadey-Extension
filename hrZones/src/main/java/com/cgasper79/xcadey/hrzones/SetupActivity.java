package com.cgasper79.xcadey.hrzones;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.xcadey.sdk.XcadeySystem;

/**
 * Actividad de entrada para que el icono aparezca en el launcher del XCADEY Alpha 800
 * y permitir abrir directamente los ajustes de permisos de la extensión.
 */
public final class SetupActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        HrZonesApp.tracker(this).ensureConnected(true);

        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(pad, pad, pad, pad);

        TextView status = new TextView(this);
        status.setGravity(Gravity.CENTER);
        status.setText("Activa LIVE_RIDE y RIDER_PROFILE en Extensiones → Ride extensions.");
        layout.addView(status);

        Button button = new Button(this);
        button.setText("Activar extensión y permisos");
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.topMargin = pad / 2;
        button.setLayoutParams(params);
        button.setOnClickListener(v -> {
            try {
                startActivity(XcadeySystem.createPermissionSettingsIntent(this));
            } catch (ActivityNotFoundException | SecurityException e) {
                status.setText("Abre Extensiones → Ride extensions en el menú del Alpha 800.");
            }
        });
        layout.addView(button);

        setContentView(layout);
    }
}
