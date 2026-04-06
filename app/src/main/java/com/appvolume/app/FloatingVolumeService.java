package com.appvolume.app;

import android.app.*;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import androidx.core.app.NotificationCompat;
import java.util.*;

public class FloatingVolumeService extends Service {

    private static final String CHANNEL_ID = "FloatVolChannel";
    private static final int NOTIF_ID = 42;

    private WindowManager windowManager;
    private AudioManager audioManager;
    private UsageStatsManager usageStatsManager;
    private PackageManager packageManager;

    // Botón flotante pequeño
    private View fabView;
    // Panel principal
    private View panelView;
    private boolean panelVisible = false;

    private Handler autoHideHandler = new Handler(Looper.getMainLooper());
    private Runnable autoHideRunnable = () -> hidePanel();

    // Contenedor de sliders dentro del panel
    private LinearLayout slidersContainer;

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        usageStatsManager = (UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
        packageManager = getPackageManager();
        createNotificationChannel();
        startForeground(NOTIF_ID, buildNotification());
        createFloatingButton();
    }

    // ── Botón flotante pequeño ──────────────────────────────────────────────

    private void createFloatingButton() {
        fabView = new View(this);
        fabView.setBackgroundResource(R.drawable.fab_bg);

        int size = dp(52);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                size, size,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = dp(12);
        lp.y = dp(200);

        fabView.setOnClickListener(v -> togglePanel(lp));

        // Arrastre del botón
        fabView.setOnTouchListener(new View.OnTouchListener() {
            int initX, initY;
            float initTX, initTY;
            boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initX = lp.x; initY = lp.y;
                        initTX = e.getRawX(); initTY = e.getRawY();
                        moved = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int)(initTX - e.getRawX());
                        int dy = (int)(e.getRawY() - initTY);
                        if (Math.abs(dx) > 5 || Math.abs(dy) > 5) moved = true;
                        lp.x = initX + dx;
                        lp.y = initY + dy;
                        windowManager.updateViewLayout(fabView, lp);
                        break;
                    case MotionEvent.ACTION_UP:
                        if (!moved) v.performClick();
                        break;
                }
                return true;
            }
        });

        windowManager.addView(fabView, lp);
    }

    // ── Panel flotante de volumen ───────────────────────────────────────────

    private void togglePanel(WindowManager.LayoutParams fabLp) {
        if (panelVisible) {
            hidePanel();
        } else {
            showPanel(fabLp);
        }
    }

    private void showPanel(WindowManager.LayoutParams fabLp) {
        if (panelView != null) {
            windowManager.removeView(panelView);
            panelView = null;
        }

        panelView = buildPanelView();

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = dp(12);
        lp.y = fabLp.y + dp(60);

        windowManager.addView(panelView, lp);
        panelView.setAlpha(0f);
        panelView.animate().alpha(1f).setDuration(200).setInterpolator(new DecelerateInterpolator()).start();
        panelVisible = true;

        // Auto-ocultar en 6 segundos
        autoHideHandler.removeCallbacks(autoHideRunnable);
        autoHideHandler.postDelayed(autoHideRunnable, 6000);
    }

    private void hidePanel() {
        if (panelView != null) {
            panelView.animate().alpha(0f).setDuration(150).withEndAction(() -> {
                if (panelView != null) {
                    windowManager.removeView(panelView);
                    panelView = null;
                }
            }).start();
        }
        panelVisible = false;
    }

    // ── Construir el panel visual ───────────────────────────────────────────

    private View buildPanelView() {
        // Contenedor principal con fondo redondeado gris translúcido
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(getDrawable(R.drawable.panel_bg));
        root.setPadding(dp(14), dp(16), dp(14), dp(16));

        // Título
        TextView title = new TextView(this);
        title.setText("Volumen");
        title.setTextColor(0xFF222222);
        title.setTextSize(13f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, dp(12));
        root.addView(title);

        // Fila de sliders horizontales
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.BOTTOM);
        slidersContainer = row;

        // Sliders del sistema siempre presentes
        addSystemSlider(row, AudioManager.STREAM_MUSIC, "Media", 0xFF1D9E75);
        addSystemSlider(row, AudioManager.STREAM_RING, "Tono", 0xFF6C63FF);

        // Apps activas detectadas
        List<AppInfo> activeApps = getActiveApps();
        for (AppInfo app : activeApps) {
            addAppSlider(row, app);
        }

        root.addView(row);

        // Botón cerrar
        TextView btnClose = new TextView(this);
        btnClose.setText("✕  Cerrar");
        btnClose.setTextColor(0xFF888888);
        btnClose.setTextSize(12f);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setPadding(0, dp(12), 0, 0);
        btnClose.setOnClickListener(v -> hidePanel());
        root.addView(btnClose);

        return root;
    }

    private void addSystemSlider(LinearLayout row, int stream, String label, int color) {
        int max = audioManager.getStreamMaxVolume(stream);
        int cur = audioManager.getStreamVolume(stream);
        row.addView(buildSliderColumn(label, null, max, cur, color, (progress) -> {
            audioManager.setStreamVolume(stream, progress, 0);
            autoHideHandler.removeCallbacks(autoHideRunnable);
            autoHideHandler.postDelayed(autoHideRunnable, 6000);
        }));
    }

    private void addAppSlider(LinearLayout row, AppInfo app) {
        int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int cur = VolumePreferences.getAppVolume(this, app.packageName, max);
        int color = 0xFF378ADD;
        row.addView(buildSliderColumn(app.name, app.icon, max, cur, color, (progress) -> {
            VolumePreferences.saveAppVolume(this, app.packageName, progress, max);
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0);
            autoHideHandler.removeCallbacks(autoHideRunnable);
            autoHideHandler.postDelayed(autoHideRunnable, 6000);
        }));
    }

    interface OnProgressChange { void onChange(int progress); }

    private View buildSliderColumn(String label, Drawable icon, int max, int cur, int color, OnProgressChange listener) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(8), 0, dp(8), 0);

        // Ícono de la app o ícono genérico
        if (icon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(icon);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(28), dp(28));
            ilp.bottomMargin = dp(6);
            col.addView(iv, ilp);
        } else {
            // Ícono de nota musical / volumen como texto emoji
            TextView ico = new TextView(this);
            ico.setText(label.equals("Media") ? "♪" : "📳");
            ico.setTextSize(18f);
            ico.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            ilp.bottomMargin = dp(4);
            col.addView(ico, ilp);
        }

        // Valor numérico
        TextView tvVal = new TextView(this);
        tvVal.setText(String.valueOf(cur));
        tvVal.setTextColor(color);
        tvVal.setTextSize(11f);
        tvVal.setGravity(Gravity.CENTER);
        col.addView(tvVal);

        // SeekBar vertical (rotado)
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(cur);
        sb.setProgressTintList(android.content.res.ColorStateList.valueOf(color));
        sb.setThumbTintList(android.content.res.ColorStateList.valueOf(color));

        // Rotar 270° para hacerlo vertical
        sb.setRotation(270f);
        int sliderH = dp(130);
        int sliderW = dp(36);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(sliderW, sliderH);
        slp.topMargin = dp(8);
        slp.bottomMargin = dp(8);

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser) {
                    tvVal.setText(String.valueOf(p));
                    listener.onChange(p);
                }
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });

        col.addView(sb, slp);

        // Etiqueta
        TextView tvLabel = new TextView(this);
        tvLabel.setText(label.length() > 8 ? label.substring(0, 7) + "…" : label);
        tvLabel.setTextColor(0xFF555555);
        tvLabel.setTextSize(10f);
        tvLabel.setGravity(Gravity.CENTER);
        col.addView(tvLabel);

        return col;
    }

    // ── Detectar apps activas con audio ────────────────────────────────────

    private List<AppInfo> getActiveApps() {
        List<AppInfo> result = new ArrayList<>();
        try {
            long now = System.currentTimeMillis();
            List<UsageStats> stats = usageStatsManager.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY, now - 1000 * 60 * 60, now);

            // Ordenar por último uso
            stats.sort((a, b) -> Long.compare(b.getLastTimeUsed(), a.getLastTimeUsed()));

            Set<String> skip = new HashSet<>(Arrays.asList(
                    "com.appvolume.app", "com.android.systemui",
                    "com.huawei.android.launcher", "com.android.launcher3"));

            int count = 0;
            for (UsageStats s : stats) {
                if (count >= 3) break;
                String pkg = s.getPackageName();
                if (skip.contains(pkg)) continue;
                try {
                    android.content.pm.ApplicationInfo ai = packageManager.getApplicationInfo(pkg, 0);
                    String name = packageManager.getApplicationLabel(ai).toString();
                    Drawable icon = packageManager.getApplicationIcon(ai);
                    result.add(new AppInfo(pkg, name, icon));
                    count++;
                } catch (PackageManager.NameNotFoundException ignored) {}
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return result;
    }

    static class AppInfo {
        String packageName, name;
        Drawable icon;
        AppInfo(String p, String n, Drawable i) { packageName = p; name = n; icon = i; }
    }

    // ── Utilidades ─────────────────────────────────────────────────────────

    private int dp(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    // ── Ciclo de vida ──────────────────────────────────────────────────────

    @Override
    public void onDestroy() {
        super.onDestroy();
        autoHideHandler.removeCallbacks(autoHideRunnable);
        if (fabView != null) windowManager.removeView(fabView);
        if (panelView != null) windowManager.removeView(panelView);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    // ── Notificación ───────────────────────────────────────────────────────

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Panel de volumen", NotificationManager.IMPORTANCE_LOW);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Control de Volumen activo")
                .setContentText("Toca el botón verde para abrir el panel")
                .setSmallIcon(R.drawable.ic_volume_default)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }
}
