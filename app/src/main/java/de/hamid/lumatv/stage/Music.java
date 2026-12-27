package de.hamid.lumatv.stage;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import de.hamid.lumatv.R;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

/** Finds the playing song and its words; the new and the classic view share it. */
public final class Music {
    public interface Log { void line(String text); }

    private final Context context;
    private final Handler main;
    private final ExecutorService net;
    private final Runnable changed;
    private final Log log;
    private boolean closed;

    public Music(Context context, Handler main, ExecutorService net, Runnable changed, Log log) {
        this.context = context;
        this.main = main;
        this.net = net;
        this.changed = changed;
        this.log = log;
    }

    public void close() { closed = true; }

    private boolean classic;

    /** Read the classic view's lyrics settings instead of Juke's. */
    public void useClassic(boolean on) { classic = on; }

    private SharedPreferences prefs() {
        return new ViewPrefs(context.getSharedPreferences("luma_home", Context.MODE_PRIVATE), classic);
    }

    private boolean on() { return prefs().getBoolean("stage_look_lyrics_on", true); }

    private boolean fromNet() { return prefs().getBoolean("stage_look_lyrics_net", false); }

    private boolean store() { return context.getResources().getBoolean(R.bool.store_build); }

    Lyrics current() { return current; }

    /** "Title – artist" of the current song, or null. */
    public String headline() {
        if (current == null) return null;
        return "\u266a " + current.title + (current.artist.isEmpty() ? "" : " \u2013 " + current.artist);
    }

    /** A song is shown: look more often, so pausing hides it at once. */
    public boolean busy() { return current != null; }

    /** Shifts the words of the current song; kept for this song. */
    void shift(long delta) {
        if (current == null) return;
        current.userShift = Math.max(-150_000, Math.min(150_000, current.userShift + delta));
        prefs().edit().putInt("stage_sync_" + current.key().hashCode(), (int) current.userShift).apply();
        changed.run();
    }

    private Lyrics cached;

    private static final String[] MUSIC_APPS = {"spotify", "deezer", "youtube.music", "youtubemusic", "tvmusic", "tidal",
            "amazon.mp3", "amazon.music", "amazonmusic", "apple.android.music", "soundcloud", "qobuz", "napster", "rhapsody"};
    private static final String AGENT = "JukeTV (https://github.com/danilll0001/luma-tv)";
    private Lyrics current;

    ComponentName watcher() { return new ComponentName(context, MediaWatcher.class); }

    public boolean access() {
        try {
            android.app.NotificationManager manager = (android.app.NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            return manager != null && manager.isNotificationListenerAccessGranted(watcher());
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    /** Music apps by name; YouTube only when it looks like a song (known artist, one to fifteen minutes). */
    private static boolean isSong(String pkg, String artist, long durationMs) {
        String p = pkg.toLowerCase(Locale.ROOT);
        for (String token : MUSIC_APPS) if (p.contains(token)) return true;
        boolean video = p.contains("youtube") || p.contains("tizentube") || p.contains("cobalt");
        return video && !artist.isEmpty() && durationMs >= 60_000 && durationMs <= 15 * 60_000;
    }

    public void poll() {
        Lyrics found = null;
        if (on() && !store() && access()) {
            try {
                android.media.session.MediaSessionManager manager =
                        (android.media.session.MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
                List<android.media.session.MediaController> sessions = manager == null ? null : manager.getActiveSessions(watcher());
                // Only a playing song: while paused the words go away.
                for (int i = 0; sessions != null && i < sessions.size() && found == null; i++) {
                    found = songFrom(sessions.get(i));
                }
            } catch (RuntimeException noAccess) {
                found = null;
            }
        }
        current = found;
        if (found != null && found.state == Lyrics.OFFLINE && fromNet()
                && android.os.SystemClock.elapsedRealtime() > found.retryAt) {
            found.state = Lyrics.SEARCHING;
            fetchLyrics(found);
        }
        changed.run();
    }

    private Lyrics songFrom(android.media.session.MediaController controller) {
        android.media.session.PlaybackState state = controller.getPlaybackState();
        android.media.MediaMetadata meta = controller.getMetadata();
        if (state == null || meta == null) return null;
        boolean playing = state.getState() == android.media.session.PlaybackState.STATE_PLAYING
                || state.getState() == android.media.session.PlaybackState.STATE_BUFFERING;
        if (!playing) return null;
        String title = meta.getString(android.media.MediaMetadata.METADATA_KEY_TITLE);
        if (title == null) title = meta.getString(android.media.MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String artist = meta.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null) artist = meta.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if (artist == null) artist = meta.getString(android.media.MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        String album = meta.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM);
        long duration = meta.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION);
        if (title == null || title.trim().isEmpty()) return null;
        artist = artist == null ? "" : artist.replaceAll("(?i)\\s*-\\s*topic$", "").trim();
        if (!isSong(controller.getPackageName(), artist, duration)) return null;
        Lyrics song;
        String key = Lyrics.key(title.trim(), artist, duration);
        if (current != null && current.key().equals(key)) {
            song = current;
        } else if (cached != null && cached.key().equals(key)) {
            song = cached;
        } else {
            song = new Lyrics(title.trim(), artist, album == null ? "" : album.trim(), duration);
            String pkg = controller.getPackageName().toLowerCase(Locale.ROOT);
            song.video = pkg.contains("youtube") || pkg.contains("tizentube") || pkg.contains("cobalt");
            song.userShift = prefs().getInt("stage_sync_" + key.hashCode(), 0);
            song.state = fromNet() ? Lyrics.SEARCHING : Lyrics.NO_INTERNET;
            current = song;
            if (fromNet()) fetchLyrics(song);
        }
        cached = song;
        if (state.getPosition() >= 0) {
            song.sync(state.getPosition(), state.getLastPositionUpdateTime(), state.getPlaybackSpeed());
        }
        return song;
    }

    /** Video titles carry extras that no lyrics database knows. */
    private static String cleanTitle(String title) {
        String s = title.replaceAll("(?i)\\s*[\\(\\[][^\\)\\]]*(official|video|audio|lyric|visuali[sz]er|remaster|hd|4k|mv)[^\\)\\]]*[\\)\\]]", "")
                .replaceAll("(?i)\\s*[-|]\\s*(official.*|lyrics?|audio|video)$", "")
                .replaceAll("(?i)\\s+(ft\\.|feat\\.).*$", "").trim();
        return s.isEmpty() ? title : s;
    }

    private static String firstArtist(String artist) {
        String s = artist.replaceAll("(?i)vevo$", "").split("(?i),|;| & | x | feat\\.? | ft\\.? |\u2022")[0].trim();
        return s.isEmpty() ? artist : s;
    }

    static String encode(String text) {
        try {
            return java.net.URLEncoder.encode(text, "UTF-8");
        } catch (java.io.UnsupportedEncodingException never) {
            return "";
        }
    }

    /** The title and artist as reported, plus both readings of "Artist - Title" video names. */
    private static List<String[]> pairs(String title, String artist) {
        String t = cleanTitle(title);
        List<String[]> pairs = new ArrayList<>();
        pairs.add(new String[]{t, firstArtist(artist)});
        int dash = t.indexOf(" - ");
        if (dash > 0) {
            String left = t.substring(0, dash).trim(), right = t.substring(dash + 3).trim();
            pairs.add(new String[]{right, left});
            pairs.add(new String[]{left, right});
        }
        return pairs;
    }

    private static String norm(String text) {
        String t = java.text.Normalizer.normalize(text.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        t = t.replaceAll("\\([^)]*\\)|\\[[^\\]]*\\]", " ")
                .replaceAll("\\s-\\s[^-]*(remaster|version|edit|mix|mono|stereo|live).*$", " ")
                .replaceAll("\\b(feat|ft)\\.?\\s.*$", " ");
        return t.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static boolean artistFits(String hit, String wanted) {
        String h = " " + norm(hit) + " ", w = norm(wanted);
        if (w.isEmpty() || h.trim().isEmpty()) return false;
        if (h.contains(" " + w + " ") || (" " + w + " ").contains(h)) return true;
        // YouTube channels write names together ("HeleneFischerVEVO").
        String joined = w.replace(" ", "");
        if (joined.length() >= 5 && h.replace(" ", "").contains(joined)) return true;
        for (String word : w.split(" ")) if (word.length() >= 4 && h.contains(" " + word + " ")) return true;
        return false;
    }

    /**
     * How well a found entry fits, lower is better; -1 when it is another song. The title has to match
     * exactly (after removing extras), and the artist too unless the length matches to two seconds.
     */
    private static double score(org.json.JSONObject hit, List<String[]> pairs, long seconds, boolean video) {
        double length = hit.optDouble("duration", 0);
        double off = seconds > 0 && length > 0 ? Math.abs(length - seconds) : -1;
        if (off > (video ? 90 : 12)) return -1;
        String name = hit.optString("trackName", hit.optString("name", "")), by = hit.optString("artistName", "");
        if (name.isEmpty()) return -1;
        String title = norm(name).replace(" ", "");
        for (String[] pair : pairs) {
            if (title.isEmpty() || !title.equals(norm(pair[0]).replace(" ", ""))) continue;
            if (artistFits(by, pair[1])) return off < 0 ? 3 : off;
            if (off >= 0 && off <= 2) return off + 5;
        }
        return -1;
    }

    private static String text(org.json.JSONObject hit, String key) {
        String value = hit.optString(key, "");
        return "null".equals(value) ? "" : value;
    }

    /**
     * Looks the words up in three open sources: LRCLIB (lrclib.net), Lastwave Lyrics (clashgram.org) and,
     * for plain text only, lyrics.ovh. Only artist, title, album and length are sent.
     */
    private void fetchLyrics(final Lyrics wanted) {
        net.execute(() -> {
            List<String[]> pairs = pairs(wanted.title, wanted.artist);
            long seconds = Math.round(wanted.durationMs / 1000.0);
            List<String> urls = new ArrayList<>();
            if (seconds > 0 && !wanted.album.isEmpty()) {
                urls.add("https://lrclib.net/api/get-cached?track_name=" + encode(wanted.title) + "&artist_name="
                        + encode(wanted.artist) + "&album_name=" + encode(wanted.album) + "&duration=" + seconds);
            }
            for (String[] pair : pairs) {
                urls.add("https://lrclib.net/api/search?track_name=" + encode(pair[0]) + "&artist_name=" + encode(pair[1]));
            }
            urls.add("https://lrclib.net/api/search?q=" + encode((pairs.get(0)[1] + " " + pairs.get(0)[0]).trim()));
            for (String[] pair : pairs.subList(0, Math.min(2, pairs.size()))) {
                urls.add("https://clashgram.org/api/get?track_name=" + encode(pair[0]) + "&artist_name=" + encode(pair[1])
                        + (seconds > 0 ? "&duration=" + seconds : ""));
            }
            String synced = null, plain = null, wordFile = null;
            double best = Double.MAX_VALUE, syncedLength = 0;
            boolean latinSong = Lyrics.nativeShare(wanted.title + wanted.artist) < .3f;
            boolean offline = false;
            for (String url : urls) {
                try {
                    Thread.sleep(250); // be gentle with the free servers
                    String body = StageActivity.httpGet(url, AGENT, 12000);
                    if (body == null) continue;
                    org.json.JSONArray hits = body.trim().startsWith("[") ? new org.json.JSONArray(body)
                            : new org.json.JSONArray().put(new org.json.JSONObject(body));
                    for (int i = 0; i < hits.length(); i++) {
                        org.json.JSONObject hit = hits.getJSONObject(i);
                        double fit = score(hit, pairs, seconds, wanted.video);
                        if (fit < 0) continue;
                        double length = hit.optDouble("duration", 0);
                        boolean sameCut = wanted.video || seconds <= 0 || length <= 0 || Math.abs(length - seconds) <= 4;
                        String timed = text(hit, "syncedLyrics");
                        String file = hit.optBoolean("hasWordSync") ? text(hit, "lyricsfile") : "";
                        // The song's own script beats a romanised copy; word timing beats line timing.
                        float share = Lyrics.nativeShare(timed.isEmpty() ? text(hit, "plainLyrics") : timed);
                        if (!latinSong && share < .3f) fit += 50;
                        if (latinSong && share >= .55f) fit -= 4;
                        if (!file.isEmpty()) fit -= 1;
                        if (!timed.isEmpty() && sameCut && fit < best) {
                            synced = timed;
                            wordFile = file;
                            best = fit;
                            syncedLength = length;
                        }
                        if (plain == null) {
                            String words = text(hit, "plainLyrics");
                            // Time stamps of another cut would run off; keep only its words.
                            if (words.isEmpty() && !timed.isEmpty()) words = timed.replaceAll("\\[[^\\]]*\\]", "");
                            if (!words.trim().isEmpty()) plain = words;
                        }
                    }
                } catch (java.io.IOException unreachable) {
                    offline = true;
                } catch (InterruptedException stopped) {
                    return;
                } catch (org.json.JSONException | RuntimeException broken) {
                    // Try the next way of asking.
                }
                if (synced != null) break;
            }
            if (synced == null && plain == null) {
                for (String[] pair : pairs) {
                    if (pair[1].isEmpty() || plain != null) continue;
                    try {
                        String body = StageActivity.httpGet("https://api.lyrics.ovh/v1/" + encode(pair[1]).replace("+", "%20")
                                + "/" + encode(pair[0]).replace("+", "%20"), AGENT, 12000);
                        if (body == null) continue;
                        String words = new org.json.JSONObject(body).optString("lyrics", "")
                                .replaceFirst("^Paroles de la chanson[^\\n]*\\n", "").trim();
                        if (!words.isEmpty()) plain = words;
                    } catch (java.io.IOException unreachable) {
                        offline = true;
                    } catch (org.json.JSONException | RuntimeException broken) {
                        // No words from here.
                    }
                }
            }
            final String timed = synced, untimed = plain, words = wordFile;
            final long extra = wanted.video && syncedLength > 0 ? wanted.durationMs - Math.round(syncedLength * 1000) : 0;
            final boolean failed = offline;
            main.post(() -> {
                if (closed || wanted != current) return;
                // A video with a longer intro: start the words that much later.
                wanted.videoShift = extra > 4000 && extra < 120_000 ? extra - 3000 : 0;
                if (timed != null && (wanted.parseFile(words) || wanted.parse(timed))) {
                    wanted.state = Lyrics.FOUND;
                } else if (untimed != null && wanted.spread(untimed)) {
                    wanted.state = Lyrics.UNTIMED;
                } else if (failed) {
                    wanted.state = Lyrics.OFFLINE;
                    wanted.retryAt = android.os.SystemClock.elapsedRealtime() + 30_000;
                } else {
                    wanted.state = Lyrics.MISSING;
                }
                log.line(context.getString(R.string.st_lyr_diag, wanted.artist + " \u2013 " + wanted.title, info()));
                poll();
            });
        });
    }

    public String info() {
        if (!on()) return context.getString(R.string.st_lyr_off);
        if (!access()) return context.getString(R.string.st_lyr_noaccess);
        if (current == null) return context.getString(R.string.st_lyr_idle);
        String name = current.title + (current.artist.isEmpty() ? "" : " \u2013 " + current.artist);
        switch (current.state) {
            case Lyrics.FOUND: return context.getString(R.string.st_lyr_found, name);
            case Lyrics.UNTIMED: return context.getString(R.string.st_lyr_untimed, name);
            case Lyrics.OFFLINE: return context.getString(R.string.st_lyr_offline, name);
            case Lyrics.MISSING: return context.getString(R.string.st_lyr_missing, name);
            case Lyrics.NO_INTERNET: return context.getString(R.string.st_lyr_nonet, name);
            default: return context.getString(R.string.st_lyr_searching, name);
        }
    }

    public void reset() {
        current = null;
        cached = null;
        poll();
    }
}
