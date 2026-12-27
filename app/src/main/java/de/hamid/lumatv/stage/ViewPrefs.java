package de.hamid.lumatv.stage;

import android.content.SharedPreferences;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The classic view keeps its own look: while it is active these settings are stored under
 * "stage_classic_…", and until changed there they start out with the Juke value.
 */
final class ViewPrefs implements SharedPreferences {
    private static final String JUKE = "stage_look_";
    private static final Set<String> OWN = new HashSet<>(Arrays.asList("accent", "glass_ui", "icon_glass", "net_icon",
            "inputs_mode", "date", "night", "wallpaper", "lyrics_on", "lyrics_title", "lyrics_size", "lyrics_lines",
            "lyrics_color", "lyrics_x", "lyrics_y"));

    private final SharedPreferences base;
    boolean classic;

    ViewPrefs(SharedPreferences base, boolean classic) {
        this.base = base;
        this.classic = classic;
    }

    private boolean own(String key) {
        return classic && key.startsWith(JUKE) && OWN.contains(key.substring(JUKE.length()));
    }

    private String write(String key) { return own(key) ? "stage_classic_" + key.substring(JUKE.length()) : key; }

    private String read(String key) {
        String mine = write(key);
        return base.contains(mine) ? mine : key;
    }

    @Override public Map<String, ?> getAll() { return base.getAll(); }
    @Override public String getString(String key, String fallback) { return base.getString(read(key), fallback); }
    @Override public Set<String> getStringSet(String key, Set<String> fallback) { return base.getStringSet(read(key), fallback); }
    @Override public int getInt(String key, int fallback) { return base.getInt(read(key), fallback); }
    @Override public long getLong(String key, long fallback) { return base.getLong(read(key), fallback); }
    @Override public float getFloat(String key, float fallback) { return base.getFloat(read(key), fallback); }
    @Override public boolean getBoolean(String key, boolean fallback) { return base.getBoolean(read(key), fallback); }
    @Override public boolean contains(String key) { return base.contains(read(key)); }

    @Override public Editor edit() {
        final Editor edit = base.edit();
        return new Editor() {
            @Override public Editor putString(String k, String v) { edit.putString(write(k), v); return this; }
            @Override public Editor putStringSet(String k, Set<String> v) { edit.putStringSet(write(k), v); return this; }
            @Override public Editor putInt(String k, int v) { edit.putInt(write(k), v); return this; }
            @Override public Editor putLong(String k, long v) { edit.putLong(write(k), v); return this; }
            @Override public Editor putFloat(String k, float v) { edit.putFloat(write(k), v); return this; }
            @Override public Editor putBoolean(String k, boolean v) { edit.putBoolean(write(k), v); return this; }
            @Override public Editor remove(String k) { edit.remove(write(k)); return this; }
            @Override public Editor clear() { edit.clear(); return this; }
            @Override public boolean commit() { return edit.commit(); }
            @Override public void apply() { edit.apply(); }
        };
    }

    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        base.registerOnSharedPreferenceChangeListener(l);
    }

    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        base.unregisterOnSharedPreferenceChangeListener(l);
    }
}
