package com.appvolume.app;

import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_OVERLAY = 100;
    private TextView tvStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvStatus = findViewById(R.id.tv_status);
        Button btnStart = findViewById(R.id.btn_start);
        Button btnStop = findViewById(R.id.btn_stop);

        btnStart.setOnClickListener(v -> checkPermissionsAndStart());
        btnStop.setOnClickListener(v -> {
            stopService(new Intent(this, FloatingVolumeService.class));
            tvStatus.setText("Panel flotante: DESACTIVADO");
        });

        updateStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void updateStatus() {
        boolean overlay = Settings.canDrawOverlays(this);
        boolean usage = hasUsageStatsPermission();
        String msg = "Permisos:\n";
        msg += (overlay ? "✓" : "✗") + " Mostrar sobre otras apps\n";
        msg += (usage ? "✓" : "✗") + " Estadísticas de uso\n\n";
        msg += (overlay && usage) ? "Listo. Toca ACTIVAR para mostrar el panel flotante." : "Faltan permisos. Toca ACTIVAR para configurarlos.";
        tvStatus.setText(msg);
    }

    private void checkPermissionsAndStart() {
        if (!Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this)
                .setTitle("Permiso necesario")
                .setMessage("Necesitamos permiso para mostrar el panel flotante sobre otras apps.")
                .setPositiveButton("Conceder", (d, w) -> {
                    Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName()));
                    startActivityForResult(i, REQ_OVERLAY);
                }).show();
            return;
        }
        if (!hasUsageStatsPermission()) {
            new AlertDialog.Builder(this)
                .setTitle("Permiso de uso")
                .setMessage("Necesitamos acceso a estadísticas de uso para detectar qué apps están activas.")
                .setPositiveButton("Conceder", (d, w) -> {
                    startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                }).show();
            return;
        }
        startFloatingService();
    }

    private void startFloatingService() {
        Intent i = new Intent(this, FloatingVolumeService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        tvStatus.setText("Panel flotante: ACTIVO ✓\n\nBusca el botón verde en pantalla.");
    }

    private boolean hasUsageStatsPermission() {
        AppOpsManager appOps = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
        int mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_OVERLAY) updateStatus();
    }
}
