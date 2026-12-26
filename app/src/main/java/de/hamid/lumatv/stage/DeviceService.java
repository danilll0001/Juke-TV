package de.hamid.lumatv.stage;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import de.hamid.lumatv.R;

/**
 * Keeps the device watch alive while another app is in front, so a plugged-in stick is still noticed.
 * Runs only when "show over other apps" is allowed and device notices are on.
 */
public final class DeviceService extends Service {
    /** Starts or stops the service to match the settings. */
    static void update(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("luma_home", Context.MODE_PRIVATE);
        Intent intent = new Intent(context, DeviceService.class);
        try {
            if (prefs.getBoolean("stage_look_popups", true) && Overlay.allowed(context)
                    && !context.getResources().getBoolean(R.bool.store_build)) {
                context.startForegroundService(intent);
            } else {
                context.stopService(intent);
            }
        } catch (RuntimeException refused) {
            // The system does not allow it right now; notices still work while Juke TV is open.
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel("devices", getString(R.string.st_service_title),
                NotificationManager.IMPORTANCE_MIN));
        Notification note = new Notification.Builder(this, "devices").setSmallIcon(R.drawable.ic_wifi)
                .setContentTitle(getString(R.string.st_service_title)).build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(1, note);
        } catch (RuntimeException refused) {
            stopSelf();
            return START_NOT_STICKY;
        }
        DeviceWatch.get(this);
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
