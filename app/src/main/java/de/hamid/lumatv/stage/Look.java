package de.hamid.lumatv.stage;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Committed appearance and the apps on Home, stored locally in the same preferences file as the
 * classic dashboard (so the PS4 input assignment is shared). Every axis is independent, as in
 * CleanFrame: background, layout, app display, control display, font, focus, material, motion.
 */
final class Look {
    static final String BG_PHOTO = "photo", BG_LIGHT = "light", BG_DARK = "dark";
    static final String LAYOUT_DOCK = "dock", LAYOUT_LIST = "list";
    static final String SHOW_BOTH = "both", SHOW_ICONS = "icons", SHOW_TEXT = "text";
    static final String FOCUS_GLASS = "glass", FOCUS_TYPE = "type";
    static final String MAT_SOFT = "soft", MAT_FROST = "frost", MAT_CLEAR = "clear";
    static final String FONT_MANROPE = "manrope", FONT_GEIST = "geist", FONT_NEWSREADER = "newsreader";
    static final String FONT_ROBOTO = "roboto", FONT_CONDENSED = "condensed", FONT_SERIF = "serif";
    static final String ACCENT_WHITE = "white";
    static final String SRC_BUILTIN = "builtin", SRC_OWN = "own", SRC_BOTH = "both";
    static final String IN_AUTO = "auto", IN_ALWAYS = "always", IN_NEVER = "never";
    static final List<String> ACCENTS = Arrays.asList(ACCENT_WHITE, "gold", "coral", "mint", "sky", "lavender");
    static final List<String> SOURCES = Arrays.asList(SRC_BUILTIN, SRC_OWN, SRC_BOTH);
    static final List<String> INPUT_MODES = Arrays.asList(IN_AUTO, IN_ALWAYS, IN_NEVER);
    static final int[] SAVER_CHOICES = {0, 5, 10, 20, 30};
    static final List<String> LANGUAGES = Arrays.asList("system", "de", "en", "ru");
    private static final int[] ACCENT_BRIGHT = {0xFFF3F3EF, 0xFFF4C969, 0xFFFF9E8A, 0xFF8FE3C0, 0xFF8EC9FF, 0xFFC4B0FF};
    private static final int[] ACCENT_DEEP = {0xFF1D1A16, 0xFF8A5A00, 0xFF9C3A28, 0xFF1F6B4E, 0xFF1F5A8F, 0xFF4B3A8F};
    static final String ROT_FIXED = "fixed", ROT_OPEN = "open", ROT_5 = "5", ROT_15 = "15", ROT_60 = "60";

    static final List<String> BGS = Arrays.asList(BG_PHOTO, BG_LIGHT, BG_DARK);
    static final List<String> LAYOUTS = Arrays.asList(LAYOUT_LIST, LAYOUT_DOCK);
    static final List<String> SHOWS = Arrays.asList(SHOW_TEXT, SHOW_ICONS, SHOW_BOTH);
    static final List<String> FOCUSES = Arrays.asList(FOCUS_TYPE, FOCUS_GLASS);
    static final List<String> MATERIALS = Arrays.asList(MAT_SOFT, MAT_FROST, MAT_CLEAR);
    static final List<String> FONTS = Arrays.asList(FONT_MANROPE, FONT_GEIST, FONT_NEWSREADER, FONT_ROBOTO, FONT_CONDENSED, FONT_SERIF);
    static final List<String> ROTATIONS = Arrays.asList(ROT_FIXED, ROT_OPEN, ROT_5, ROT_15, ROT_60);

    /** Home holds one to ten apps (two rows of five). */
    static final int HOME_MAX = 10;
    static final String INPUT_PREFIX = "input:";
    static final String FOLDER_PREFIX = "folder:";

    /** Old dashboard key for the PS4 HDMI input; read here so the assignment carries over. */
    private static final String KEY_PS4 = "ps4_input_id_v1";
    private static final String KEY_CLOCK = "clock_mode_v1";
    private static final String KEY_HOME = "stage_home_v1";
    private static final String KEY_NAME = "stage_user_name_v1";
    private static final String KEY_GREETING = "stage_greeting_v1";
    private static final String KEY_LABELS = "stage_labels_v1";
    private static final String KEY_MARKS = "stage_marks_v1";
    private static final String KEY_MEDIA = "stage_media_pkg_v1";
    private static final String KEY_FOLDERS = "stage_photo_folders_v1";
    private static final String KEY_PICKED = "stage_picked_photos_v1";
    private static final String KEY_FOLDER_DATA = "stage_app_folders_v1";
    private static final String P = "stage_look_";

    private static final List<String> DEFAULT_HOME = Arrays.asList(
            "com.stremio.one", "com.netflix.ninja", "com.amazon.amazonvideo.livingroom",
            "com.disney.disneyplus", "io.gh.reisxd.tizentube.cobalt", "org.jellyfin.androidtv");

    String bg, layout, apps, controls, focus, material, font, wallpaper, rotation;
    boolean motion;
    /** 0 normal, 1 large, 2 extra large. */
    int clockSize;
    String accent, photoSource, inputsMode, language;
    boolean shuffle, recentFirst, dateOn, fade, glassUi, sound, night, autoUpdate, iconGlass, netIcon;
    boolean popups, navSound;
    /** Fixed since Update 12: colour logos when Clear is off, and two rows on Home. */
    final boolean colorIcons = true, twoRows = true;
    /** Weather place: found by the internet address, or a city picked by hand. */
    boolean weatherAuto;
    String weatherCity, weatherLat, weatherLon;
    /** Freely assigned remote keys; panelKey 0 = only the menu key. */
    int popupKey, panelKey;
    boolean lyricsOn, lyricsNet, lyricsTitle;
    /** 0 small .. 3 very large. */
    int lyricsSize;
    /** 1 or 3 lines. */
    int lyricsLines;
    String lyricsColor;
    /** How far the words were moved from their place, in stage units. */
    int lyricsX, lyricsY;
    /** 0 Pop, 1 Glass, 2 Marimba, 3 Retro, 4 Soft. */
    int soundTheme;
    /** 0 calm, 1 normal, 2 ultra. */
    int animLevel;
    /** Volume of the interface sounds, 0 to 100. */
    int soundVolume;
    /** Birthday for the greeting; month 0 = not set. */
    int birthMonth, birthDay;
    /** Minutes of inactivity before the photo screensaver starts; 0 = off. */
    int saverMinutes;
    private final SharedPreferences prefs;

    Look(SharedPreferences prefs) {
        this.prefs = prefs;
        migrate();
        load();
    }

    /** Reads every setting (again after switching between the views' own settings). */
    final void load() {
        bg = BG_PHOTO; // Hell and Dunkel were removed: the photo background is the only one.
        layout = pick("layout", LAYOUTS, LAYOUT_DOCK);
        apps = pick("apps", SHOWS, SHOW_BOTH);
        controls = pick("controls", SHOWS, SHOW_BOTH);
        focus = pick("focus", FOCUSES, FOCUS_GLASS);
        material = pick("material", MATERIALS, MAT_SOFT);
        font = pick("font", FONTS, FONT_MANROPE);
        rotation = pick("rotation", ROTATIONS, ROT_FIXED);
        wallpaper = Walls.normalize(prefs.getString(P + "wallpaper", Walls.DEFAULT_ID));
        motion = prefs.getBoolean(P + "motion", true);
        clockSize = Math.max(0, Math.min(2, prefs.getInt(P + "clock_size", 1)));
        accent = pick("accent", ACCENTS, ACCENT_WHITE);
        photoSource = pick("photo_source", SOURCES, SRC_BUILTIN);
        inputsMode = pick("inputs_mode", INPUT_MODES, IN_ALWAYS);
        shuffle = prefs.getBoolean(P + "shuffle", false);
        recentFirst = prefs.getBoolean(P + "recent_first", false);
        saverMinutes = prefs.getInt(P + "saver", 10);
        language = pick("language", LANGUAGES, "system");
        dateOn = prefs.getBoolean(P + "date", true);
        fade = prefs.getBoolean(P + "fade", true);
        glassUi = prefs.getBoolean(P + "glass_ui", true);
        sound = prefs.getBoolean(P + "sound", true);
        night = prefs.getBoolean(P + "night", true);
        autoUpdate = prefs.getBoolean(P + "auto_update", true);
        iconGlass = prefs.getBoolean(P + "icon_glass", true);
        netIcon = prefs.getBoolean(P + "net_icon", true);
        popups = prefs.getBoolean(P + "popups", true);
        navSound = prefs.getBoolean(P + "nav_sound", false);
        soundTheme = Math.max(0, Math.min(Sfx.THEMES - 1, prefs.getInt(P + "sound_theme", 0)));
        animLevel = Math.max(0, Math.min(2, prefs.getInt(P + "anim_level", 1)));
        soundVolume = Math.max(0, Math.min(100, prefs.getInt(P + "sound_volume", 60)));
        birthMonth = prefs.getInt(P + "birth_month", 0);
        birthDay = prefs.getInt(P + "birth_day", 0);
        weatherAuto = prefs.getBoolean(P + "weather_auto", true);
        weatherCity = prefs.getString(P + "weather_city", "");
        weatherLat = prefs.getString(P + "weather_lat", "");
        weatherLon = prefs.getString(P + "weather_lon", "");
        popupKey = prefs.getInt(P + "popup_key", 183); // KeyEvent.KEYCODE_PROG_RED
        panelKey = prefs.getInt(P + "panel_key", 0);
        lyricsOn = prefs.getBoolean(P + "lyrics_on", true);
        lyricsNet = prefs.getBoolean(P + "lyrics_net", false);
        lyricsTitle = prefs.getBoolean(P + "lyrics_title", true);
        lyricsSize = Math.max(0, Math.min(3, prefs.getInt(P + "lyrics_size", 1)));
        lyricsLines = prefs.getInt(P + "lyrics_lines", 3) == 1 ? 1 : 3;
        lyricsColor = pick("lyrics_color", ACCENTS, ACCENT_WHITE);
        lyricsX = prefs.getInt(P + "lyrics_x", 0);
        lyricsY = prefs.getInt(P + "lyrics_y", 0);
    }

    /** One-time clean-up for Update 12: the inputs button shows again, app folders are gone. */
    private void migrate() {
        if (prefs.getBoolean("stage_mig12", false)) return;
        SharedPreferences.Editor edit = prefs.edit().putBoolean("stage_mig12", true);
        if (IN_NEVER.equals(prefs.getString(P + "inputs_mode", IN_ALWAYS))) edit.putString(P + "inputs_mode", IN_ALWAYS);
        edit.remove(KEY_FOLDER_DATA).remove(P + "folders_on");
        String home = prefs.getString(KEY_HOME, null);
        if (home != null) {
            try {
                JSONArray old = new JSONArray(home), kept = new JSONArray();
                for (int i = 0; i < old.length(); i++) {
                    String key = old.optString(i, "");
                    if (!key.startsWith(FOLDER_PREFIX)) kept.put(key);
                }
                edit.putString(KEY_HOME, kept.toString());
            } catch (JSONException broken) {
                edit.remove(KEY_HOME);
            }
        }
        edit.commit();
    }

    private String pick(String key, List<String> allowed, String fallback) {
        String value = prefs.getString(P + key, fallback);
        return allowed.contains(value) ? value : fallback;
    }

    /** Writes one axis. Returns false when storage refused, so the caller keeps the old value. */
    boolean set(String key, String value) {
        boolean ok = prefs.edit().putString(P + key, value).commit();
        if (!ok) return false;
        switch (key) {
            case "bg": bg = value; break;
            case "layout": layout = value; break;
            case "apps": apps = value; break;
            case "controls": controls = value; break;
            case "focus": focus = value; break;
            case "material": material = value; break;
            case "font": font = value; break;
            case "rotation": rotation = value; break;
            case "wallpaper": wallpaper = value; break;
            default: break;
        }
        return true;
    }

    // ------------------------------------------------------------------ Horizon Home extras

    boolean setClockSize(int size) {
        if (!prefs.edit().putInt(P + "clock_size", size).commit()) return false;
        clockSize = size;
        return true;
    }

    boolean setAccent(String value) {
        if (!ACCENTS.contains(value) || !prefs.edit().putString(P + "accent", value).commit()) return false;
        accent = value;
        return true;
    }

    boolean setPhotoSource(String value) {
        if (!SOURCES.contains(value) || !prefs.edit().putString(P + "photo_source", value).commit()) return false;
        photoSource = value;
        return true;
    }

    boolean setInputsMode(String value) {
        if (!INPUT_MODES.contains(value) || !prefs.edit().putString(P + "inputs_mode", value).commit()) return false;
        inputsMode = value;
        return true;
    }

    boolean setShuffle(boolean on) {
        if (!prefs.edit().putBoolean(P + "shuffle", on).commit()) return false;
        shuffle = on;
        return true;
    }

    boolean setRecentFirst(boolean on) {
        if (!prefs.edit().putBoolean(P + "recent_first", on).commit()) return false;
        recentFirst = on;
        return true;
    }

    /** The last time that was not "off", so switching the screensaver on again keeps it. */
    int saverLast() { return prefs.getInt(P + "saver_last", 10); }

    boolean setSaverMinutes(int minutes) {
        SharedPreferences.Editor edit = prefs.edit().putInt(P + "saver", minutes);
        if (minutes > 0) edit.putInt(P + "saver_last", minutes);
        else if (saverMinutes > 0) edit.putInt(P + "saver_last", saverMinutes);
        if (!edit.commit()) return false;
        saverMinutes = minutes;
        return true;
    }

    boolean setLanguage(String value) {
        if (!LANGUAGES.contains(value) || !prefs.edit().putString(P + "language", value).commit()) return false;
        language = value;
        return true;
    }

    boolean setDateOn(boolean on) {
        if (!prefs.edit().putBoolean(P + "date", on).commit()) return false;
        dateOn = on;
        return true;
    }

    boolean setPopups(boolean on) {
        if (!prefs.edit().putBoolean(P + "popups", on).commit()) return false;
        popups = on;
        return true;
    }

    /** Version of the introduction the person has finished or skipped; 0 = never. */
    int tourDone() { return prefs.getInt("stage_tour_done_v1", 0); }

    void setTourDone(int version) { prefs.edit().putInt("stage_tour_done_v1", version).commit(); }

    /** Step to resume after the language changed; -1 = not running. */
    int tourStep() { return prefs.getInt("stage_tour_step_v1", -1); }

    void setTourStep(int step) { prefs.edit().putInt("stage_tour_step_v1", step).commit(); }

    boolean setNavSound(boolean on) {
        if (!prefs.edit().putBoolean(P + "nav_sound", on).commit()) return false;
        navSound = on;
        return true;
    }

    boolean setSoundTheme(int theme) {
        if (!prefs.edit().putInt(P + "sound_theme", theme).commit()) return false;
        soundTheme = theme;
        return true;
    }

    /** HDMI inputs the launcher already put on Home once, so removed ones stay removed. */
    java.util.List<String> seenInputs() {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString("stage_seen_inputs_v1", "[]"));
            for (int i = 0; i < array.length(); i++) out.add(array.getString(i));
        } catch (JSONException broken) {
            out.clear();
        }
        return out;
    }

    boolean setSeenInputs(java.util.List<String> ids) {
        JSONArray array = new JSONArray();
        for (String id : ids) array.put(id);
        return prefs.edit().putString("stage_seen_inputs_v1", array.toString()).commit();
    }

    boolean setNetIcon(boolean on) {
        if (!prefs.edit().putBoolean(P + "net_icon", on).commit()) return false;
        netIcon = on;
        return true;
    }

    boolean setAnimLevel(int level) {
        if (!prefs.edit().putInt(P + "anim_level", level).commit()) return false;
        animLevel = level;
        return true;
    }

    boolean setSoundVolume(int percent) {
        if (!prefs.edit().putInt(P + "sound_volume", percent).commit()) return false;
        soundVolume = percent;
        return true;
    }

    boolean setIconGlass(boolean on) {
        if (!prefs.edit().putBoolean(P + "icon_glass", on).commit()) return false;
        iconGlass = on;
        return true;
    }

    /** Single photos the person ticked (media store content URIs); empty = use the folders. */
    java.util.List<String> pickedPhotos() {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(KEY_PICKED, "[]"));
            for (int i = 0; i < array.length(); i++) out.add(array.getString(i));
        } catch (JSONException broken) {
            out.clear();
        }
        return out;
    }

    boolean setPickedPhotos(java.util.List<String> uris) {
        JSONArray array = new JSONArray();
        for (String uri : uris) array.put(uri);
        return prefs.edit().putString(KEY_PICKED, array.toString()).commit();
    }

    boolean setAutoUpdate(boolean on) {
        if (!prefs.edit().putBoolean(P + "auto_update", on).commit()) return false;
        autoUpdate = on;
        return true;
    }

    /** Time of the last update check in milliseconds; 0 = never. */
    long lastUpdateCheck() { return prefs.getLong(P + "update_checked", 0L); }

    void setLastUpdateCheck(long millis) { prefs.edit().putLong(P + "update_checked", millis).apply(); }

    // ------------------------------------------------------------------ Update 12: weather, keys, lyrics

    private boolean put(String key, boolean value) { return prefs.edit().putBoolean(P + key, value).commit(); }

    private boolean put(String key, int value) { return prefs.edit().putInt(P + key, value).commit(); }

    boolean setWeatherAuto(boolean on) {
        if (!put("weather_auto", on)) return false;
        weatherAuto = on;
        return true;
    }

    /** Stored as text so the settings backup carries it; empty strings clear the place. */
    boolean setWeatherPlace(String city, String lat, String lon) {
        if (!prefs.edit().putString(P + "weather_city", city).putString(P + "weather_lat", lat)
                .putString(P + "weather_lon", lon).commit()) return false;
        weatherCity = city;
        weatherLat = lat;
        weatherLon = lon;
        return true;
    }

    boolean setPopupKey(int key) {
        if (!put("popup_key", key)) return false;
        popupKey = key;
        return true;
    }

    boolean setPanelKey(int key) {
        if (!put("panel_key", key)) return false;
        panelKey = key;
        return true;
    }

    boolean setLyricsOn(boolean on) {
        if (!put("lyrics_on", on)) return false;
        lyricsOn = on;
        return true;
    }

    boolean setLyricsNet(boolean on) {
        if (!put("lyrics_net", on)) return false;
        lyricsNet = on;
        return true;
    }

    boolean setLyricsTitle(boolean on) {
        if (!put("lyrics_title", on)) return false;
        lyricsTitle = on;
        return true;
    }

    boolean setLyricsSize(int size) {
        if (!put("lyrics_size", size)) return false;
        lyricsSize = size;
        return true;
    }

    boolean setLyricsLines(int lines) {
        if (!put("lyrics_lines", lines)) return false;
        lyricsLines = lines;
        return true;
    }

    boolean setLyricsPosition(int x, int y) {
        int nx = Math.max(-1700, Math.min(1700, x)), ny = Math.max(-900, Math.min(900, y));
        if (!prefs.edit().putInt(P + "lyrics_x", nx).putInt(P + "lyrics_y", ny).commit()) return false;
        lyricsX = nx;
        lyricsY = ny;
        return true;
    }

    boolean setLyricsColor(String value) {
        if (!ACCENTS.contains(value) || !prefs.edit().putString(P + "lyrics_color", value).commit()) return false;
        lyricsColor = value;
        return true;
    }

    /** Colour of the current lyrics line; the deep shade on bright sky. */
    int lyricsInk(boolean lightBackground) {
        int i = Math.max(0, ACCENTS.indexOf(lyricsColor));
        return lightBackground ? ACCENT_DEEP[i] : ACCENT_BRIGHT[i];
    }

    /** The classic view has its own short introduction, shown once. */
    boolean classicTourDone() { return prefs.getInt("stage_classic_tour", 0) >= 1; }

    void setClassicTourDone() { prefs.edit().putInt("stage_classic_tour", 1).commit(); }

    /** Whether the introduction was left with "classic view" chosen. */
    boolean tourClassic() { return prefs.getBoolean("stage_tour_classic_v1", false); }

    void setTourClassic(boolean on) { prefs.edit().putBoolean("stage_tour_classic_v1", on).commit(); }

    boolean setGlassUi(boolean on) {
        if (!prefs.edit().putBoolean(P + "glass_ui", on).commit()) return false;
        glassUi = on;
        return true;
    }

    boolean setSound(boolean on) {
        if (!prefs.edit().putBoolean(P + "sound", on).commit()) return false;
        sound = on;
        return true;
    }

    boolean setNight(boolean on) {
        if (!prefs.edit().putBoolean(P + "night", on).commit()) return false;
        night = on;
        return true;
    }

    /** Photo folders (media store buckets) used for own photos; empty = every folder. */
    java.util.List<String> photoFolders() {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(KEY_FOLDERS, "[]"));
            for (int i = 0; i < array.length(); i++) out.add(array.getString(i));
        } catch (JSONException broken) {
            out.clear();
        }
        return out;
    }

    boolean setPhotoFolders(java.util.List<String> names) {
        JSONArray array = new JSONArray();
        for (String name : names) array.put(name);
        return prefs.edit().putString(KEY_FOLDERS, array.toString()).commit();
    }

    boolean setFade(boolean on) {
        if (!prefs.edit().putBoolean(P + "fade", on).commit()) return false;
        fade = on;
        return true;
    }

    /** month 0 clears the birthday. */
    boolean setBirthday(int month, int day) {
        if (!prefs.edit().putInt(P + "birth_month", month).putInt(P + "birth_day", day).commit()) return false;
        birthMonth = month;
        birthDay = day;
        return true;
    }

    boolean birthdaySet() { return birthMonth > 0; }

    /** Accent colour for focus plates (settings) and the greeting. */
    int accentColor(boolean lightBackground) {
        int i = Math.max(0, ACCENTS.indexOf(accent));
        return lightBackground ? ACCENT_DEEP[i] : ACCENT_BRIGHT[i];
    }

    boolean accentOn() { return !ACCENT_WHITE.equals(accent); }

    /** Package of the app chosen for USB / network media; null when none. */
    String mediaPackage() {
        String pkg = prefs.getString(KEY_MEDIA, "");
        return pkg == null || pkg.isEmpty() ? null : pkg;
    }

    boolean setMediaPackage(String pkg) {
        return prefs.edit().putString(KEY_MEDIA, pkg == null ? "" : pkg).commit();
    }

    String customLabel(String key) { return customValue(KEY_LABELS, key); }

    String customMark(String key) { return customValue(KEY_MARKS, key); }

    /** An empty value removes the custom label. */
    boolean setCustomLabel(String key, String value) { return setCustomValue(KEY_LABELS, key, value); }

    boolean setCustomMark(String key, String value) { return setCustomValue(KEY_MARKS, key, value); }

    private String customValue(String store, String key) {
        try {
            JSONObject map = new JSONObject(prefs.getString(store, "{}"));
            String value = map.optString(key, "");
            return value.isEmpty() ? null : value;
        } catch (JSONException broken) {
            return null;
        }
    }

    private boolean setCustomValue(String store, String key, String value) {
        try {
            JSONObject map = new JSONObject(prefs.getString(store, "{}"));
            if (value == null || value.isEmpty()) map.remove(key); else map.put(key, value);
            return prefs.edit().putString(store, map.toString()).commit();
        } catch (JSONException broken) {
            return false;
        }
    }

    boolean setMotion(boolean on) {
        if (!prefs.edit().putBoolean(P + "motion", on).commit()) return false;
        motion = on;
        return true;
    }

    /** Material applies to a photographic Dock, or Glass focus on a photographic List. */
    boolean materialApplies() {
        return BG_PHOTO.equals(bg) && (LAYOUT_DOCK.equals(layout) || FOCUS_GLASS.equals(focus));
    }

    boolean photo() { return BG_PHOTO.equals(bg); }
    boolean dock() { return LAYOUT_DOCK.equals(layout); }
    boolean glass() { return FOCUS_GLASS.equals(focus); }

    // ------------------------------------------------------------------ Home apps

    List<String> homeKeys() {
        String raw = prefs.getString(KEY_HOME, null);
        List<String> keys = new ArrayList<>();
        if (raw == null) {
            keys.addAll(DEFAULT_HOME);
            String ps4 = ps4InputId();
            if (ps4 != null) keys.add(INPUT_PREFIX + ps4);
            return keys;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length() && keys.size() < HOME_MAX; i++) {
                String key = array.optString(i, "");
                if (!key.isEmpty() && !keys.contains(key)) keys.add(key);
            }
        } catch (org.json.JSONException broken) {
            keys.addAll(DEFAULT_HOME);
        }
        return keys;
    }

    boolean saveHomeKeys(List<String> keys) {
        return prefs.edit().putString(KEY_HOME, new JSONArray(keys).toString()).commit();
    }

    String ps4InputId() { return prefs.getString(KEY_PS4, null); }

    boolean setPs4InputId(String inputId) {
        SharedPreferences.Editor edit = prefs.edit();
        if (inputId == null) edit.remove(KEY_PS4); else edit.putString(KEY_PS4, inputId);
        return edit.commit();
    }

    /** 0 = system, 1 = 24 h, 2 = 12 h; shared with the classic dashboard. */
    int clockMode() {
        int mode = prefs.getInt(KEY_CLOCK, 0);
        return mode == 1 || mode == 2 ? mode : 0;
    }

    boolean setClockMode(int mode) { return prefs.edit().putInt(KEY_CLOCK, mode).commit(); }

    // ------------------------------------------------------------------ greeting

    /** Name shown in the greeting. Empty means the greeting is shown without a name. */
    String userName() { return prefs.getString(KEY_NAME, ""); }

    boolean setUserName(String name) {
        return prefs.edit().putString(KEY_NAME, name == null ? "" : name).commit();
    }

    /** The greeting under the clock is on by default. */
    boolean greetingOn() { return prefs.getBoolean(KEY_GREETING, true); }

    boolean setGreetingOn(boolean on) { return prefs.edit().putBoolean(KEY_GREETING, on).commit(); }

    static List<String> unmodifiable(List<String> list) { return Collections.unmodifiableList(list); }
}
