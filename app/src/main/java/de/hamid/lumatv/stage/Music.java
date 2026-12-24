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

    private SharedPreferences prefs() { return context.getSharedPreferences("luma_home", Context.MODE_PRIVATE); }

    private boolean on() { return prefs().getBoolean("stage_look_lyrics_on", true); }

    private boolean fromNet() { return prefs().getBoolean("stage_look_lyrics_net", false); }

    private boolean store() { return context.getResources().getBoolean(R.bool.store_build); }

    Lyrics current() { return current; }

    /** "Title – artist" of the current song, or null. */
    public String headline() {
        if (current == null) return null;
        return "\u266a " + current.title + (current.artist.isEmpty() ? "" : " \u2013 " + current.artist);
    }

    /** The line being sung, or the reason there is none. */
    public String line() {
        if (current == null) return "";
        if (current.hasLines()) return current.line(current.index());
        return info();
    }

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
                // A playing song wins; otherwise the song already shown stays while it is paused.
                for (int pass = 0; pass < 2 && found == null; pass++) {
                    for (int i = 0; sessions != null && i < sessions.size() && found == null; i++) {
                        found = songFrom(sessions.get(i), pass == 0);
                    }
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

    private Lyrics songFrom(android.media.session.MediaController controller, boolean playingOnly) {
        android.media.session.PlaybackState state = controller.getPlaybackState();
        android.media.MediaMetadata meta = controller.getMetadata();
        if (state == null || meta == null) return null;
        boolean playing = state.getState() == android.media.session.PlaybackState.STATE_PLAYING
                || state.getState() == android.media.session.PlaybackState.STATE_BUFFERING;
        if (!playing && (playingOnly || state.getState() != android.media.session.PlaybackState.STATE_PAUSED || current == null)) return null;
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
        if (current != null && current.key().equals(Lyrics.key(title.trim(), artist, duration))) {
            song = current;
        } else if (playing) {
            song = new Lyrics(title.trim(), artist, album == null ? "" : album.trim(), duration);
            song.state = fromNet() ? Lyrics.SEARCHING : Lyrics.NO_INTERNET;
            current = song;
            if (fromNet()) fetchLyrics(song);
        } else {
            return null;
        }
        if (state.getPosition() >= 0) {
            song.sync(state.getPosition(), state.getLastPositionUpdateTime(), playing ? state.getPlaybackSpeed() : 0f);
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

    /**
     * Asks LRCLIB (lrclib.net) for the words, from the exact entry to looser searches. Only artist, title,
     * album and length are sent.
     */
    private void fetchLyrics(final Lyrics wanted) {
        net.execute(() -> {
            String title = cleanTitle(wanted.title), artist = firstArtist(wanted.artist);
            long seconds = Math.round(wanted.durationMs / 1000.0);
            List<String> queries = new ArrayList<>();
            if (seconds > 0 && !wanted.album.isEmpty()) {
                queries.add("get-cached?track_name=" + encode(wanted.title) + "&artist_name=" + encode(wanted.artist)
                        + "&album_name=" + encode(wanted.album) + "&duration=" + seconds);
            }
            queries.add("search?track_name=" + encode(title) + "&artist_name=" + encode(artist));
            queries.add("search?q=" + encode((artist + " " + title).trim()));
            int dash = title.indexOf(" - ");
            if (dash > 0) {
                queries.add("search?track_name=" + encode(title.substring(dash + 3)) + "&artist_name=" + encode(title.substring(0, dash)));
            }
            String synced = null, plain = null;
            boolean offline = false;
            for (String query : queries) {
                try {
                    String body = StageActivity.httpGet("https://lrclib.net/api/" + query, AGENT, 15000);
                    if (body == null) continue;
                    org.json.JSONArray hits = body.trim().startsWith("[") ? new org.json.JSONArray(body)
                            : new org.json.JSONArray().put(new org.json.JSONObject(body));
                    double best = Double.MAX_VALUE;
                    for (int i = 0; i < hits.length(); i++) {
                        org.json.JSONObject hit = hits.getJSONObject(i);
                        double length = hit.optDouble("duration", 0);
                        double off = seconds > 0 && length > 0 ? Math.abs(length - seconds) : 0;
                        if (off > 12) continue;
                        String timed = hit.optString("syncedLyrics", "");
                        if (!timed.isEmpty() && !"null".equals(timed) && off < best) {
                            synced = timed;
                            best = off;
                        }
                        String text = hit.optString("plainLyrics", "");
                        if (plain == null && !text.isEmpty() && !"null".equals(text)) plain = text;
                    }
                } catch (java.io.IOException unreachable) {
                    offline = true;
                } catch (org.json.JSONException | RuntimeException broken) {
                    // Try the next way of asking.
                }
                if (synced != null) break;
            }
            final String timed = synced, untimed = plain;
            final boolean failed = offline;
            main.post(() -> {
                if (closed || wanted != current) return;
                if (timed != null && wanted.parse(timed)) {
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
        poll();
    }
}
