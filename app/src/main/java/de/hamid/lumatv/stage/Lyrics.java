package de.hamid.lumatv.stage;

import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The song that is playing, as its media session reports it, and its time-stamped lines.
 * Everything stays in memory; nothing about the music is stored on the device.
 */
final class Lyrics {
    static final int SEARCHING = 0, FOUND = 1, MISSING = 2, NO_INTERNET = 3, UNTIMED = 4, OFFLINE = 5;
    /** Lines appear a moment early, so the eye has them when they are sung. */
    private static final long LEAD_MS = 300;
    private static final Pattern STAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]");

    final String title, artist, album;
    final long durationMs;
    int state = SEARCHING;
    /** When to ask again after the server could not be reached. */
    long retryAt;
    private long position, updatedAt;
    private float speed = 1f;
    /** Words without time stamps are spread over the song; no letter-by-letter then. */
    private boolean untimed;
    private long[] times = new long[0];
    private String[] lines = new String[0];

    Lyrics(String title, String artist, String album, long durationMs) {
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.durationMs = durationMs;
    }

    static String key(String title, String artist, long durationMs) {
        return title + '\n' + artist + '\n' + durationMs / 1000;
    }

    String key() { return key(title, artist, durationMs); }

    /** Words without time stamps: spread them evenly over the song, a rough but readable guide. */
    boolean spread(String plain) {
        if (durationMs < 30_000) return false;
        List<String> texts = new ArrayList<>();
        for (String raw : plain.split("\\r?\\n")) if (!raw.trim().isEmpty()) texts.add(raw.trim());
        if (texts.isEmpty()) return false;
        long start = durationMs / 12, span = durationMs - start - durationMs / 12;
        long[] newTimes = new long[texts.size()];
        for (int i = 0; i < newTimes.length; i++) newTimes[i] = start + span * i / newTimes.length;
        times = newTimes;
        lines = texts.toArray(new String[0]);
        untimed = true;
        return true;
    }

    /** Position reported by the session at {@code at} (elapsed realtime). */
    void sync(long position, long at, float speed) {
        this.position = position;
        this.updatedAt = at > 0 ? at : SystemClock.elapsedRealtime();
        this.speed = speed;
    }

    private long position() { return position + (long) ((SystemClock.elapsedRealtime() - updatedAt) * speed); }

    boolean hasLines() { return lines.length > 0; }

    /** Where in the song we are, a moment ahead. */
    long now() { return position() + LEAD_MS; }

    boolean playing() { return speed > 0; }

    long start(int i) { return i < 0 || i >= times.length ? 0 : times[i]; }

    long end(int i) { return i + 1 < times.length ? times[i + 1] : start(i) + 8000; }

    /** About how long line i is sung; the rest of the gap is music. */
    long sungLength(int i) {
        long gap = end(i) - start(i);
        return Math.max(500, Math.min(gap - 80, 900 + line(i).length() * 85L));
    }

    /** How much of line i has been sung, 0..1. */
    float sung(int i, long at) {
        if (untimed) return 1f;
        return Math.max(0f, Math.min(1f, (at - start(i)) / (float) sungLength(i)));
    }

    /** The line being sung, or -1 before the first one. */
    int index() { return indexAt(now()); }

    int indexAt(long now) {
        int low = 0, high = times.length - 1, found = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (times[mid] <= now) {
                found = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return found;
    }

    String line(int i) { return i < 0 || i >= lines.length ? "" : lines[i]; }

    /** Reads LRC text ("[00:17.12] words"); false when it holds no time stamps. */
    boolean parse(String lrc) {
        if (lrc == null) return false;
        List<long[]> stamps = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        for (String raw : lrc.split("\\r?\\n")) {
            Matcher m = STAMP.matcher(raw);
            List<Long> found = new ArrayList<>();
            int end = 0;
            while (m.find() && m.start() == end) {
                String fraction = m.group(3) == null ? "0" : m.group(3);
                found.add(Long.parseLong(m.group(1)) * 60_000 + Long.parseLong(m.group(2)) * 1000
                        + Long.parseLong((fraction + "00").substring(0, 3)));
                end = m.end();
            }
            if (found.isEmpty()) continue;
            String text = raw.substring(end).trim();
            for (long at : found) {
                stamps.add(new long[]{at, texts.size()});
                texts.add(text);
            }
        }
        if (stamps.isEmpty()) return false;
        stamps.sort((a, b) -> Long.compare(a[0], b[0]));
        long[] newTimes = new long[stamps.size()];
        String[] newLines = new String[stamps.size()];
        for (int i = 0; i < newTimes.length; i++) {
            newTimes[i] = stamps.get(i)[0];
            newLines[i] = texts.get((int) stamps.get(i)[1]);
        }
        times = newTimes;
        lines = newLines;
        untimed = false;
        return true;
    }
}
