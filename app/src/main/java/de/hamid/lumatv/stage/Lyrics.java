package de.hamid.lumatv.stage;

import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The song that is playing, as its media session reports it, with its words timed line by line and, where
 * a source has it, word by word. Everything stays in memory.
 */
final class Lyrics {
    static final int SEARCHING = 0, FOUND = 1, MISSING = 2, NO_INTERNET = 3, UNTIMED = 4, OFFLINE = 5;
    /** A moment early, so the eye has a word when it is sung. */
    private static final long LEAD_MS = 80;
    private static final Pattern STAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern WORD_STAMP = Pattern.compile("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>");
    private static final Pattern WORDS = Pattern.compile("\\S+\\s*");

    /** One line, cut into words (trailing spaces included) with the time each one is sung. */
    private static final class Line {
        final long start;
        final String text;
        String[] words;
        long[] starts, ends;

        Line(long start, String text) {
            this.start = start;
            this.text = text;
        }
    }

    /** What is on screen right now. */
    static final class Moment {
        String cur, prev = "", next = "";
        /** Characters of the current line already sung; fractions inside the current word. */
        float sung;
        long age = 100_000, at;
        boolean notes;
    }

    final String title, artist, album;
    final long durationMs;
    int state = SEARCHING;
    /** When to ask again after the servers could not be reached. */
    long retryAt;
    /** A music video often starts later than the song: shift for that, and the one chosen by hand. */
    long videoShift, userShift;
    boolean video;
    private long position, updatedAt;
    private float speed = 1f;
    private boolean untimed;
    private Line[] lines = new Line[0];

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

    /** Position reported by the session at {@code at} (elapsed realtime). */
    void sync(long position, long at, float speed) {
        this.position = position;
        this.updatedAt = at > 0 ? at : SystemClock.elapsedRealtime();
        this.speed = speed;
    }

    private long now() {
        long played = position + (long) ((SystemClock.elapsedRealtime() - updatedAt) * speed);
        return played + LEAD_MS - videoShift - userShift;
    }

    boolean playing() { return speed > 0; }

    boolean hasLines() { return lines.length > 0; }

    int lineCount() { return lines.length; }

    String lineText(int i) { return text(i); }

    /** The line about to be sung, to pick in the timing screen. */
    int nextIndex() { return Math.max(0, Math.min(lines.length - 1, indexAt(now()) + 1)); }

    /** "This line starts now": sets the manual shift so that it does. */
    void align(int i) {
        if (i >= 0 && i < lines.length) userShift += now() - lines[i].start;
    }

    private String text(int i) { return i < 0 || i >= lines.length ? "" : lines[i].text; }

    private int indexAt(long at) {
        int low = 0, high = lines.length - 1, found = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (lines[mid].start <= at) {
                found = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return found;
    }

    Moment moment() {
        if (lines.length == 0) return null;
        Moment m = new Moment();
        m.at = now();
        int i = indexAt(m.at);
        if (i < 0) {
            if (lines[0].start - m.at > 5000) {
                m.notes = true;
                m.next = text(0);
            } else {
                m.cur = text(0);
                m.next = text(1);
            }
            return m;
        }
        Line line = lines[i];
        long sungEnd = line.ends.length == 0 ? line.start : line.ends[line.ends.length - 1];
        long rest = (i + 1 < lines.length ? lines[i + 1].start : line.start + 8000) - m.at;
        // More than a few seconds without words: show that the music plays on.
        if (line.text.isEmpty() || (!untimed && m.at - sungEnd > 1500 && rest > 4000)) {
            m.notes = true;
            m.prev = line.text.isEmpty() ? text(i - 1) : line.text;
            m.next = text(i + 1);
            m.age = m.at - (line.text.isEmpty() ? line.start : sungEnd + 1500);
        } else {
            m.cur = line.text;
            m.prev = text(i - 1);
            m.next = text(i + 1);
            m.age = m.at - line.start;
            m.sung = untimed ? line.text.length() : sungChars(line, m.at);
        }
        return m;
    }

    /** Words before the current one are lit, the current one fills letter by letter, later ones wait. */
    private static float sungChars(Line line, long at) {
        float sung = 0;
        int offset = 0;
        for (int k = 0; k < line.words.length; k++) {
            if (at >= line.ends[k]) {
                sung = offset + line.words[k].length();
            } else {
                if (at > line.starts[k]) {
                    float part = (at - line.starts[k]) / (float) Math.max(1, line.ends[k] - line.starts[k]);
                    sung = offset + part * line.words[k].trim().length();
                }
                break;
            }
            offset += line.words[k].length();
        }
        return sung;
    }

    // ------------------------------------------------------------------ reading the words

    private static long stamp(Matcher m) {
        String fraction = m.group(3) == null ? "0" : m.group(3);
        return Long.parseLong(m.group(1)) * 60_000 + Long.parseLong(m.group(2)) * 1000
                + Long.parseLong((fraction + "00").substring(0, 3));
    }

    /** Reads LRC ("[00:17.12] words", optionally with "<00:17.50>" word stamps). */
    boolean parse(String lrc) {
        if (lrc == null) return false;
        List<Line> out = new ArrayList<>();
        for (String raw : lrc.split("\\r?\\n")) {
            Matcher m = STAMP.matcher(raw);
            List<Long> stamps = new ArrayList<>();
            int end = 0;
            while (m.find() && m.start() == end) {
                stamps.add(stamp(m));
                end = m.end();
            }
            if (stamps.isEmpty()) continue;
            String rest = raw.substring(end).trim();
            for (long at : stamps) out.add(withWordStamps(at, rest));
        }
        return take(out, false);
    }

    private static Line withWordStamps(long start, String rest) {
        Matcher m = WORD_STAMP.matcher(rest);
        List<String> pieces = new ArrayList<>();
        List<Long> times = new ArrayList<>();
        int from = 0;
        long pending = -1;
        while (m.find()) {
            String before = rest.substring(from, m.start());
            if (pending >= 0 && !before.trim().isEmpty()) {
                pieces.add(before);
                times.add(pending);
                times.add(stamp(m));
            }
            pending = stamp(m);
            from = m.end();
        }
        if (pending >= 0 && !rest.substring(from).trim().isEmpty()) {
            pieces.add(rest.substring(from));
            times.add(pending);
            times.add(pending + 600);
        }
        Line line = new Line(start, WORD_STAMP.matcher(rest).replaceAll("").replaceAll("\\s+", " ").trim());
        if (!pieces.isEmpty()) {
            long[] starts = new long[pieces.size()], ends = new long[pieces.size()];
            for (int i = 0; i < starts.length; i++) {
                starts[i] = times.get(2 * i);
                ends[i] = times.get(2 * i + 1);
            }
            fit(line, pieces, starts, ends);
        }
        return line;
    }

    /** Maps given word texts onto the line, so the pieces add up to exactly its characters. */
    private static void fit(Line line, List<String> given, long[] starts, long[] ends) {
        int[] at = new int[given.size()];
        int cursor = 0;
        for (int i = 0; i < given.size(); i++) {
            String word = given.get(i).trim();
            int found = word.isEmpty() ? cursor : line.text.indexOf(word, cursor);
            if (found < 0) return; // does not match the line: estimate instead
            at[i] = found;
            cursor = found + word.length();
        }
        String[] words = new String[given.size()];
        for (int i = 0; i < words.length; i++) {
            int from = i == 0 ? 0 : at[i];
            int to = i + 1 < words.length ? at[i + 1] : line.text.length();
            words[i] = line.text.substring(from, to);
        }
        line.words = words;
        line.starts = starts;
        line.ends = ends;
    }

    private static String value(String s) {
        s = s.trim();
        if (s.startsWith("'")) {
            int end = s.lastIndexOf('\'');
            return end > 0 ? s.substring(1, end).replace("''", "'") : s.substring(1);
        }
        if (s.startsWith("\"")) {
            int end = s.lastIndexOf('"');
            return end > 0 ? s.substring(1, end).replace("\\\"", "\"").replace("\\\\", "\\") : s.substring(1);
        }
        return s;
    }

    private static final class Piece {
        String text = "";
        long start = -1, end = -1;

        void set(String key, String raw) {
            try {
                if (key.equals("text")) text = value(raw);
                else if (key.equals("start_ms")) start = Long.parseLong(raw.trim());
                else if (key.equals("end_ms")) end = Long.parseLong(raw.trim());
            } catch (NumberFormatException ignored) {
                // A broken number: the word is timed by estimate.
            }
        }
    }

    private static final Pattern FLOW = Pattern.compile("(text|start_ms|end_ms):\\s*('(?:[^']|'')*'|\"(?:[^\"\\\\]|\\\\.)*\"|[^,}]*)");

    /** Reads LRCLIB's Lyricsfile (YAML) with "lines:" and, per line, "words:" with start and end. */
    boolean parseFile(String yaml) {
        if (yaml == null || !yaml.contains("words:")) return false;
        List<Piece> heads = new ArrayList<>();
        List<List<Piece>> words = new ArrayList<>();
        boolean inside = false;
        int lineDash = -1, wordDash = -1;
        Piece word = null;
        for (String raw : yaml.split("\\r?\\n")) {
            if (!inside) {
                inside = raw.startsWith("lines:");
                continue;
            }
            if (!raw.isEmpty() && raw.charAt(0) != ' ' && raw.charAt(0) != '-') break;
            String t = raw.trim();
            if (t.isEmpty()) continue;
            int indent = raw.indexOf(t.charAt(0));
            if (t.startsWith("- ")) {
                t = t.substring(2).trim();
                if (lineDash < 0) lineDash = indent;
                if (indent <= lineDash) {
                    heads.add(new Piece());
                    words.add(new ArrayList<>());
                    wordDash = -1;
                    word = null;
                } else if (!words.isEmpty()) {
                    word = new Piece();
                    words.get(words.size() - 1).add(word);
                    wordDash = indent;
                }
            }
            if (heads.isEmpty()) continue;
            if (t.startsWith("{") && word != null) {
                Matcher m = FLOW.matcher(t);
                while (m.find()) word.set(m.group(1), m.group(2));
                continue;
            }
            int colon = t.indexOf(':');
            if (colon < 0) continue;
            String key = t.substring(0, colon), rest = t.substring(colon + 1);
            Piece target = word != null && wordDash >= 0 && raw.indexOf(raw.trim().charAt(0)) >= wordDash
                    ? word : heads.get(heads.size() - 1);
            target.set(key, rest);
        }
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < heads.size(); i++) {
            Piece head = heads.get(i);
            List<Piece> parts = words.get(i);
            String text = head.text.trim();
            if (text.isEmpty()) {
                StringBuilder joined = new StringBuilder();
                for (Piece p : parts) joined.append(p.text);
                text = joined.toString().trim();
            }
            long start = head.start >= 0 ? head.start : parts.isEmpty() ? -1 : parts.get(0).start;
            if (start < 0) continue;
            Line line = new Line(start, text);
            List<String> given = new ArrayList<>();
            long[] starts = new long[parts.size()], ends = new long[parts.size()];
            boolean timed = !parts.isEmpty();
            for (int k = 0; k < parts.size(); k++) {
                Piece p = parts.get(k);
                if (p.start < 0) timed = false;
                given.add(p.text);
                starts[k] = p.start;
                ends[k] = p.end >= 0 ? p.end : k + 1 < parts.size() && parts.get(k + 1).start >= 0
                        ? parts.get(k + 1).start : p.start + 600;
            }
            if (timed && !text.isEmpty()) fit(line, given, starts, ends);
            out.add(line);
        }
        return take(out, false);
    }

    /** Words without time stamps: spread them over the song, a rough but readable guide. */
    boolean spread(String plain) {
        if (durationMs < 30_000) return false;
        List<String> texts = new ArrayList<>();
        for (String raw : plain.split("\\r?\\n")) if (!raw.trim().isEmpty()) texts.add(raw.trim());
        if (texts.isEmpty()) return false;
        long start = durationMs / 12, span = durationMs - 2 * start;
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) out.add(new Line(start + span * i / texts.size(), texts.get(i)));
        return take(out, true);
    }

    private boolean take(List<Line> out, boolean roughly) {
        if (out.isEmpty()) return false;
        out.sort((a, b) -> Long.compare(a.start, b.start));
        // Some entries carry a translation under the same time: keep the song's own script.
        boolean latinSong = nativeShare(title + artist) < .3f;
        for (int i = out.size() - 1; i > 0; i--) {
            Line a = out.get(i - 1), b = out.get(i);
            if (a.start != b.start || a.text.isEmpty() || b.text.isEmpty()) continue;
            boolean aLatin = nativeShare(a.text) < .3f, bLatin = nativeShare(b.text) < .3f;
            if (aLatin != bLatin) out.remove(aLatin == latinSong ? i : i - 1);
        }
        for (int i = 0; i < out.size(); i++) {
            Line line = out.get(i);
            long until = i + 1 < out.size() ? out.get(i + 1).start : line.start + 8000;
            if (line.words == null) estimate(line, until);
        }
        lines = out.toArray(new Line[0]);
        untimed = roughly;
        return true;
    }

    /** No word stamps: share the sung time of the line between its words by their syllables. */
    private static void estimate(Line line, long until) {
        List<String> words = new ArrayList<>();
        Matcher m = WORDS.matcher(line.text);
        while (m.find()) {
            String part = m.group();
            if (!perSign(part)) {
                words.add(part);
                continue;
            }
            for (int i = 0; i < part.length(); ) {
                int cp = part.codePointAt(i), n = Character.charCount(cp);
                if (Character.isWhitespace(cp) && !words.isEmpty()) {
                    words.set(words.size() - 1, words.get(words.size() - 1) + part.substring(i, i + n));
                } else {
                    words.add(part.substring(i, i + n));
                }
                i += n;
            }
        }
        float[] weight = new float[words.size()];
        float total = 0;
        for (int i = 0; i < weight.length; i++) total += weight[i] = syllables(words.get(i));
        // Singing usually fills the time up to the next line; only a long pause leaves music before it.
        long gap = until - line.start;
        float spoken = 900 + total * 330;
        long span = (long) Math.max(500, Math.min(gap - 80, Math.max(spoken, Math.min(gap * .92f, total * 620))));
        line.words = words.toArray(new String[0]);
        line.starts = new long[weight.length];
        line.ends = new long[weight.length];
        float done = 0;
        for (int i = 0; i < weight.length; i++) {
            line.starts[i] = line.start + (long) (span * done / total);
            done += weight[i];
            line.ends[i] = line.start + (long) (span * done / total);
        }
    }

    /** Chinese and Japanese have no spaces: every sign is a syllable of its own. */
    private static boolean perSign(String word) {
        for (int i = 0; i < word.length(); ) {
            int cp = word.codePointAt(i);
            Character.UnicodeScript script = Character.UnicodeScript.of(cp);
            if (script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
                    || script == Character.UnicodeScript.KATAKANA) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    private static float syllables(String word) {
        String w = word.trim().toLowerCase(java.util.Locale.ROOT);
        int count = 0;
        boolean vowel = false;
        for (int i = 0; i < w.length(); i++) {
            boolean now = "aeiouyäöüéèàáíóúâêîôûаеёиоуыэюя".indexOf(w.charAt(i)) >= 0;
            if (now && !vowel) count++;
            vowel = now;
        }
        return count > 0 ? count : Math.max(1, w.codePointCount(0, w.length()) / 3f);
    }

    /** Share of letters outside the Latin alphabet. */
    static float nativeShare(String text) {
        int letters = 0, other = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isLetter(cp)) continue;
            letters++;
            if (Character.UnicodeScript.of(cp) != Character.UnicodeScript.LATIN) other++;
        }
        return letters == 0 ? 0 : other / (float) letters;
    }
}
