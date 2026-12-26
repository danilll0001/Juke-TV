package de.hamid.lumatv.stage;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A small card over whatever app is running. For a few seconds it has the remote: OK opens what was
 * plugged in; Back or any other key just puts the card away.
 */
final class Overlay {
    private Overlay() {}

    private static android.view.View shown;

    static boolean allowed(Context context) { return Settings.canDrawOverlays(context); }

    static void show(Context context, String title, String hint, Runnable open) {
        if (!allowed(context)) return;
        try {
            WindowManager windows = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (shown != null) remove(windows, shown);
            float d = context.getResources().getDisplayMetrics().density;
            final LinearLayout card = new LinearLayout(context) {
                @Override public boolean dispatchKeyEvent(KeyEvent event) {
                    int key = event.getKeyCode();
                    boolean ok = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
                    if (ok && event.getAction() == KeyEvent.ACTION_UP) {
                        remove(windows, this);
                        if (open != null) open.run();
                    } else if (!ok && event.getAction() == KeyEvent.ACTION_DOWN) {
                        remove(windows, this);
                    }
                    return true;
                }
            };
            card.setOrientation(LinearLayout.VERTICAL);
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            card.setPadding(Math.round(22 * d), Math.round(14 * d), Math.round(22 * d), Math.round(14 * d));
            GradientDrawable back = new GradientDrawable();
            back.setColor(0xF01A1C22);
            back.setCornerRadius(18 * d);
            back.setStroke(Math.max(1, Math.round(d)), 0x38FFFFFF);
            card.setBackground(back);
            card.addView(line(context, title, 18, 0xFFF6F1E7));
            card.addView(line(context, hint, 13, 0xB3F6F1E7));
            WindowManager.LayoutParams place = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
            place.gravity = Gravity.TOP | Gravity.END;
            place.x = Math.round(24 * d);
            place.y = Math.round(20 * d);
            windows.addView(card, place);
            card.requestFocus();
            shown = card;
            new Handler(Looper.getMainLooper()).postDelayed(() -> remove(windows, card), 6000);
        } catch (RuntimeException refused) {
            // No overlay on this TV; the card waits for Juke TV.
        }
    }

    private static void remove(WindowManager windows, android.view.View card) {
        try {
            windows.removeView(card);
        } catch (RuntimeException gone) {
            // Already removed.
        }
        if (shown == card) shown = null;
    }

    private static TextView line(Context context, String text, int size, int color) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }
}
