package de.hamid.lumatv.stage;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/** The running words for the classic view: the same word-by-word light, gliding lines and notes. */
public final class LyricView extends View {
    private final Music music;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private Look look;

    public LyricView(Context context, Music music, Typeface face) {
        super(context);
        this.music = music;
        paint.setTypeface(face);
        paint.setShadowLayer(6, 0, 2, 0x99000000);
        refresh();
    }

    /** Reads size, colour and line count again. */
    public void refresh() {
        look = new Look(new ViewPrefs(getContext().getSharedPreferences("luma_home", Context.MODE_PRIVATE), true));
        float unit = getResources().getDisplayMetrics().widthPixels / 1920f;
        setTranslationX(look.lyricsX * unit);
        setTranslationY(look.lyricsY * unit);
        requestLayout();
        invalidate();
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    private float big() { return dp(new float[]{17, 21, 26, 31}[Math.max(0, Math.min(3, look.lyricsSize))]); }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        float side = big() * .68f;
        float height = dp(22) + big() * 1.45f + (look.lyricsLines == 3 ? side * 1.5f * 2 : 0);
        setMeasuredDimension(Math.min(MeasureSpec.getSize(widthSpec), (int) dp(560)), (int) Math.ceil(height));
    }

    private void text(Canvas c, String s, float size, int color, float y) {
        if (s == null || s.isEmpty()) return;
        paint.setTextSize(size);
        paint.setColor(color);
        c.drawText(TextUtils.ellipsize(s, paint, getWidth() - dp(4), TextUtils.TruncateAt.END).toString(), dp(2), y, paint);
    }

    @Override protected void onDraw(Canvas c) {
        Lyrics song = music.current();
        if (song == null || !look.lyricsOn) return;
        int ink = look.lyricsInk(false);
        float big = big(), side = big * .68f;
        float y = dp(15);
        if (look.lyricsTitle) text(c, "\u266a " + song.title + (song.artist.isEmpty() ? "" : " \u2013 " + song.artist), dp(13), Color2.fade(ink, .8f), y);
        y += dp(9);
        Lyrics.Moment m = song.moment();
        if (m == null) return;
        float t = Math.max(0f, Math.min(1f, m.age / 340f));
        float e = 1f - (1f - t) * (1f - t) * (1f - t);
        if (look.lyricsLines == 3) {
            text(c, m.prev, side, Color2.fade(ink, .9f - .35f * e), y + side + (1 - e) * side);
            y += side * 1.5f;
        }
        float base = y + big + (1 - e) * side;
        paint.setTextSize(big);
        if (m.notes) {
            float w = paint.measureText("\u266a");
            for (int i = 0; i < 3; i++) {
                float wave = (float) Math.sin(m.at / 260.0 + i * 1.4);
                paint.setColor(Color2.fade(ink, .45f + .275f * (wave + 1)));
                c.drawText("\u266a", dp(2) + i * w * 1.9f, base - wave * dp(3), paint);
            }
        } else if (m.cur != null && !m.cur.isEmpty()) {
            String shown = TextUtils.ellipsize(m.cur, paint, getWidth() - dp(4), TextUtils.TruncateAt.END).toString();
            int full = (int) Math.max(0, Math.min(shown.length(), m.sung));
            paint.setColor(0x73FFFFFF);
            if (full < shown.length()) c.drawText(shown, dp(2), base, paint);
            paint.setColor(ink);
            if (full > 0) c.drawText(shown, 0, full, dp(2), base, paint);
            float part = m.sung - full;
            if (full < shown.length() && part > 0) {
                paint.setAlpha(Math.round(part * 255));
                c.drawText(shown, full, full + 1, dp(2) + paint.measureText(shown, 0, full), base, paint);
            }
        }
        y += big * 1.45f;
        if (look.lyricsLines == 3) text(c, m.next, side, Color2.fade(ink, .5f * e), y + side);
        if (song.playing() && isShown()) postInvalidateDelayed(33);
    }
}
