package com.bizpos.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.core.content.ContextCompat;

import java.io.File;
import java.util.List;

/** Keeps the Billezz Pro sync hub alive while this tablet is hosting (screen off, app in background). */
public class HubService extends Service {

    private static final String CHANNEL = "billezz_hub";
    private static HubServer server;
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;

    static File dataDir(Context c) { return new File(c.getFilesDir(), "hub-data"); }
    static File flag(Context c) { return new File(c.getFilesDir(), "hub.on"); }
    static boolean isRunning() { return server != null && server.isRunning(); }

    /** Starts the hub (binding port 8787) and the keep-alive service. Returns null on success or an error message. */
    static synchronized String start(Context c) {
        try {
            if (server == null) server = new HubServer(dataDir(c));
            server.start();
        } catch (Exception e) {
            return "Could not start the hub: " + (e.getMessage() == null ? e.toString() : e.getMessage())
                    + ". Is another app using port " + HubServer.PORT + "?";
        }
        try { //noinspection ResultOfMethodCallIgnored
            flag(c).createNewFile(); } catch (Exception ignored) { }
        try {
            ContextCompat.startForegroundService(c, new Intent(c, HubService.class));
        } catch (Exception ignored) {
            // the hub still answers while the app is open, even if Android refuses the background service
        }
        return null;
    }

    static synchronized void stop(Context c) {
        try { //noinspection ResultOfMethodCallIgnored
            flag(c).delete(); } catch (Exception ignored) { }
        if (server != null) { server.stop(); server = null; }
        c.stopService(new Intent(c, HubService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        List<String> urls = HubServer.lanUrls();
        String text = urls.isEmpty() ? "Waiting for Wi-Fi or hotspot…" : "Other devices connect to " + urls.get(0);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Sync hub", NotificationManager.IMPORTANCE_LOW));
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification n = b.setContentTitle("Billezz Pro sync hub is running")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setOngoing(true)
                .setContentIntent(pi)
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(7787, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(7787, n);
        }
        if (!isRunning()) {
            String e = start(this);   // service restarted by Android after the app was killed
            if (e != null) { stopForeground(true); stopSelf(); return START_NOT_STICKY; }
        }
        try {
            if (wake == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "billezz:hub");
                wake.setReferenceCounted(false);
            }
            if (!wake.isHeld()) wake.acquire();
            if (wifi == null) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "billezz:hub");
                wifi.setReferenceCounted(false);
            }
            if (!wifi.isHeld()) wifi.acquire();
        } catch (Exception ignored) { }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (Exception ignored) { }
        try { if (wifi != null && wifi.isHeld()) wifi.release(); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
