package de.hamid.lumatv.stage;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.view.InputDevice;
import de.hamid.lumatv.R;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Notices storage, USB devices, controllers and Bluetooth for the whole process. The screen in front
 * shows the card; over other apps an overlay does, if allowed. The notification listener keeps the
 * process alive when it has access.
 */
public final class DeviceWatch {
    /** The screen in front; false when it cannot show the card right now. */
    public interface Front {
        boolean showDevice(String glyph, String title, boolean bluetooth);

        default void logChanged() {}
    }

    private static DeviceWatch instance;

    public static synchronized DeviceWatch get(Context context) {
        if (instance == null) {
            instance = new DeviceWatch(context.getApplicationContext());
            instance.start();
        }
        return instance;
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> log = new ArrayDeque<>();
    private final Map<String, String> known = new LinkedHashMap<>();
    private final Map<String, Long> lastNotice = new HashMap<>();
    private boolean primed;
    private Front front;
    private String pendingGlyph, pendingTitle;
    private boolean pendingBluetooth;

    private DeviceWatch(Context app) { this.app = app; }

    public void attach(Front f) { front = f; }

    public void detach(Front f) { if (front == f) front = null; }

    /** Shows a card that came in while nothing in front could show it. */
    public void flush() {
        if (pendingTitle != null && front != null && front.showDevice(pendingGlyph, pendingTitle, pendingBluetooth)) pendingTitle = null;
    }

    private SharedPreferences prefs() { return app.getSharedPreferences("luma_home", Context.MODE_PRIVATE); }

    /** Texts in the language chosen in Juke TV. */
    private Context local() {
        String code = prefs().getString("stage_look_language", "system");
        if (code == null || "system".equals(code)) return app;
        Configuration config = new Configuration(app.getResources().getConfiguration());
        config.setLocale(new Locale(code));
        return app.createConfigurationContext(config);
    }

    public void log(String line) {
        log.addFirst(new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + line);
        while (log.size() > 30) log.removeLast();
        if (front != null) front.logChanged();
    }

    /** Everything the TV reports right now, so a photo of this page shows what it can see. */
    public List<String> lines() {
        List<String> lines = new ArrayList<>();
        try {
            StorageManager manager = (StorageManager) app.getSystemService(Context.STORAGE_SERVICE);
            if (manager != null) {
                for (StorageVolume v : manager.getStorageVolumes()) {
                    lines.add("Storage: " + v.getDescription(app) + " · " + v.getState() + (v.isRemovable() ? " · removable" : ""));
                }
            }
            UsbManager usb = (UsbManager) app.getSystemService(Context.USB_SERVICE);
            lines.add("USB: " + (usb == null ? "–" : String.valueOf(usb.getDeviceList().size())) + " · USB-Host: "
                    + app.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_USB_HOST));
            lines.add("All files: " + (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager())
                    + " · /storage: " + storageFolder() + " · mounts: " + mounted());
        } catch (RuntimeException unavailable) {
            lines.add(String.valueOf(unavailable.getMessage()));
        }
        for (String name : known.values()) lines.add(local().getString(R.string.st_diag_now, name));
        lines.addAll(log);
        return lines;
    }

    /** Now, and once more after ten seconds, so the card over other apps can be checked too. */
    public void test() {
        lastNotice.remove("usb");
        notice("usb", local().getString(R.string.st_pop_usb), false);
        main.postDelayed(() -> {
            lastNotice.remove("usb");
            notice("usb", local().getString(R.string.st_pop_usb), false);
        }, 10_000);
    }

    private void notice(String glyph, String title, boolean bluetooth) {
        if (!prefs().getBoolean("stage_look_popups", true)) return;
        long now = SystemClock.uptimeMillis();
        Long last = lastNotice.get(glyph);
        if (last != null && now - last < 8000) return;
        lastNotice.put(glyph, now);
        if (front != null && front.showDevice(glyph, title, bluetooth)) return;
        pendingGlyph = glyph;
        pendingTitle = title;
        pendingBluetooth = bluetooth;
        Context c = local();
        Overlay.show(c, title, c.getString(R.string.st_overlay_hint), () -> {
            pendingTitle = null;
            app.startActivity(new Intent(app, StageActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(bluetooth ? "juke_bluetooth" : "juke_media", true));
        });
    }

    private void start() {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (action == null) return;
                String data = intent.getDataString();
                log(local().getString(R.string.st_diag_broadcast, action.substring(action.lastIndexOf('.') + 1)
                        + (data == null ? "" : " " + data)));
                if ("android.bluetooth.device.action.ACL_CONNECTED".equals(action)) {
                    notice("bluetooth", local().getString(R.string.st_pop_bt), true);
                } else if (Intent.ACTION_MEDIA_MOUNTED.equals(action) || UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
                    notice("usb", local().getString(R.string.st_pop_usb), false);
                }
            }
        };
        try {
            IntentFilter media = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED);
            media.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
            media.addAction(Intent.ACTION_MEDIA_EJECT);
            media.addAction(Intent.ACTION_MEDIA_REMOVED);
            media.addAction(Intent.ACTION_MEDIA_CHECKING);
            media.addDataScheme("file");
            app.registerReceiver(receiver, media);
            IntentFilter usb = new IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED);
            usb.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
            app.registerReceiver(receiver, usb);
            IntentFilter bluetooth = new IntentFilter("android.bluetooth.device.action.ACL_CONNECTED");
            bluetooth.addAction("android.bluetooth.device.action.ACL_DISCONNECTED");
            app.registerReceiver(receiver, bluetooth);
        } catch (RuntimeException refused) {
            log(String.valueOf(refused.getMessage()));
        }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                StorageManager manager = (StorageManager) app.getSystemService(Context.STORAGE_SERVICE);
                if (manager != null) {
                    manager.registerStorageVolumeCallback(app.getMainExecutor(), new StorageManager.StorageVolumeCallback() {
                        @Override public void onStateChanged(StorageVolume volume) {
                            String name = volume.getDescription(app);
                            log(local().getString(R.string.st_diag_broadcast, "StorageVolume " + name + " " + volume.getState()));
                            if (volume.isRemovable() && Environment.MEDIA_MOUNTED.equals(volume.getState())) {
                                notice("usb", name == null || name.isEmpty() ? local().getString(R.string.st_pop_usb)
                                        : local().getString(R.string.st_pop_input, name), false);
                            }
                        }
                    });
                }
            } catch (RuntimeException unavailable) {
                log(String.valueOf(unavailable.getMessage()));
            }
        }
        main.post(new Runnable() {
            @Override public void run() {
                poll();
                main.postDelayed(this, 3000);
            }
        });
    }

    /** Stick folders under /storage; only readable with access to all files. */
    private static List<String> storageFolder() {
        List<String> names = new ArrayList<>();
        java.io.File[] roots = new java.io.File("/storage").listFiles();
        for (int i = 0; roots != null && i < roots.length; i++) {
            String name = roots[i].getName();
            if (!"emulated".equals(name) && !"self".equals(name)) names.add(name);
        }
        return names;
    }

    /** Sticks mounted by the system, read from the mount table (works where the storage list stays silent). */
    private static List<String> mounted() {
        List<String> points = new ArrayList<>();
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader("/proc/mounts"))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] parts = line.split(" ");
                if (parts.length < 2) continue;
                String at = parts[1];
                if (at.startsWith("/mnt/media_rw/") || at.matches("/storage/[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")) points.add(at);
            }
        } catch (java.io.IOException | RuntimeException hidden) {
            // Not readable on this TV.
        }
        return points;
    }

    /** Compares storage, USB devices and controllers with the last look: some TVs send no broadcasts. */
    private void poll() {
        Map<String, String> now = new LinkedHashMap<>();
        try {
            StorageManager manager = (StorageManager) app.getSystemService(Context.STORAGE_SERVICE);
            if (manager != null) {
                for (StorageVolume volume : manager.getStorageVolumes()) {
                    if (volume.isRemovable() && Environment.MEDIA_MOUNTED.equals(volume.getState())) {
                        String name = volume.getDescription(app);
                        now.put("vol:" + volume.getUuid(), name == null || name.isEmpty() ? local().getString(R.string.st_pop_usb) : name);
                    }
                }
            }
            java.io.File[] dirs = app.getExternalFilesDirs(null);
            for (int i = 1; dirs != null && i < dirs.length; i++) {
                if (dirs[i] == null) continue;
                String path = dirs[i].getAbsolutePath();
                int cut = path.indexOf("/Android/");
                now.put("dir:" + (cut > 0 ? path.substring(0, cut) : path), cut > 0 ? path.substring(0, cut) : path);
            }
            for (String point : mounted()) now.put("mnt:" + point, point.substring(point.lastIndexOf('/') + 1));
            for (String name : storageFolder()) now.put("dir:/storage/" + name, name);
            UsbManager usb = (UsbManager) app.getSystemService(Context.USB_SERVICE);
            if (usb != null) {
                for (UsbDevice device : usb.getDeviceList().values()) {
                    String name = device.getProductName();
                    now.put("usb:" + device.getDeviceName() + ":" + device.getVendorId() + ":" + device.getProductId(),
                            (name == null ? "USB" : name) + String.format(Locale.ROOT, " (%04x:%04x)",
                                    device.getVendorId(), device.getProductId()));
                }
            }
            for (int id : InputDevice.getDeviceIds()) {
                InputDevice device = InputDevice.getDevice(id);
                if (device == null || device.isVirtual()) continue;
                int sources = device.getSources();
                if ((sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                        || (sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
                    now.put("pad:" + device.getDescriptor(), device.getName());
                }
            }
        } catch (RuntimeException unavailable) {
            return;
        }
        if (primed) {
            for (Map.Entry<String, String> e : now.entrySet()) {
                if (known.containsKey(e.getKey())) continue;
                log(local().getString(R.string.st_diag_new, e.getValue()));
                String key = e.getKey();
                if (key.startsWith("usb:") || key.startsWith("mnt:")) notice("usb", local().getString(R.string.st_pop_usb), false);
                else notice(key.startsWith("pad:") ? "gamepad" : "usb", local().getString(R.string.st_pop_input, e.getValue()), false);
            }
            for (Map.Entry<String, String> e : known.entrySet()) {
                if (!now.containsKey(e.getKey())) log(local().getString(R.string.st_diag_gone, e.getValue()));
            }
        }
        known.clear();
        known.putAll(now);
        primed = true;
    }
}
