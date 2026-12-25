package de.hamid.lumatv.stage;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A small card over whatever app is running; it takes no focus and leaves after a few seconds. */
final class Overlay {
    private Overlay() {}

    static boolean allowed(Context context) { return Settings.canDrawOverlays(context); }

    static void show(Context context, String title, String hint) {
        if (!allowed(context)) return;
        try {
            WindowManager windows = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            float d = context.getResources().getDisplayMetrics().density;
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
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
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT);
            place.gravity = Gravity.TOP | Gravity.END;
            place.x = Math.round(24 * d);
            place.y = Math.round(20 * d);
            windows.addView(card, place);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    windows.removeView(card);
                } catch (RuntimeException gone) {
                    // Already removed.
                }
            }, 6000);
        } catch (RuntimeException refused) {
            // No overlay on this TV; the card waits for Juke TV.
        }
    }

    private static TextView line(Context context, String text, int size, int color) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }
}
