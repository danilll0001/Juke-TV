package de.hamid.lumatv.stage;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;

/** The settings of the new view that the classic view follows too. */
public final class Shared {
    private Shared() {}

    /** The classic view's own settings. */
    private static Look look(Context c) {
        return new Look(new ViewPrefs(c.getSharedPreferences("luma_home", Context.MODE_PRIVATE), true));
    }

    /** The accent colour, or 0 when none is chosen. */
    public static int accent(Context c) {
        Look look = look(c);
        return look.accentOn() ? look.accentColor(false) : 0;
    }

    public static boolean clear(Context c) { return look(c).iconGlass; }

    public static boolean netIcon(Context c) { return look(c).netIcon; }

    public static String photoKey(Context c) { return look(c).wallpaper; }

    public static boolean dateOn(Context c) { return look(c).dateOn; }

    public static boolean inputsHidden(Context c) { return Look.IN_NEVER.equals(look(c).inputsMode); }

    public static boolean night(Context c) {
        return look(c).night && Sun.isNight(System.currentTimeMillis(), 48.49, 9.21);
    }

    public static boolean classicTourDone(Context c) { return look(c).classicTourDone(); }

    /** Everything that needs the classic screen rebuilt when it changes. */
    public static String style(Context c) {
        Look look = look(c);
        return accent(c) + "|" + look.iconGlass + look.netIcon + look.dateOn + "|" + look.inputsMode + "|" + look.language;
    }

    /** The photo of the new view, darkened for the rows. Worker thread; null when it cannot be read. */
    public static Bitmap photo(Context c) {
        String id = look(c).wallpaper;
        Scene scene = Scene.load(c, Walls.get(id), false);
        if (scene == null && Walls.isOwn(id)) scene = Scene.load(c, Walls.ALL[0], false);
        if (scene == null || scene.picture == null) return null;
        try {
            Bitmap out = scene.picture.copy(Bitmap.Config.ARGB_8888, true);
            new Canvas(out).drawColor(0x73000000);
            return out;
        } catch (RuntimeException | OutOfMemoryError tooLarge) {
            return null;
        }
    }
}
