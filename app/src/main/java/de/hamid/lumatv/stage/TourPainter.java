package de.hamid.lumatv.stage;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws the left half of the introduction: a speech bubble with text that types itself and the
 * choices, and the small orange companion below it. The Home preview on the right is drawn by
 * the stage.
 */
final class TourPainter {
    static final class Option {
        String label = "";
        boolean on;
        /** "Next" and "Skip" sit in their own row at the bottom. */
        boolean nav;
        Runnable action;
        float x, y, w;
    }

    static final float BX = 60, BY = 56, BW = 830, BH = 720, PAD = 52, OH = 58;

    private final Gfx g;
    private final Type type;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Path tail = new Path();
    private float choicesTop;

    TourPainter(Gfx g, Type type) {
        this.g = g;
        this.type = type;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Places the choices: wrapped rows above the navigation row. The key handling uses the same boxes. */
    void layout(Look look, List<Option> options) {
        TextPaint p = g.font(type.home(look.font, Type.PRIMARY), 28, 0f, 0);
        float inner = BW - 2 * PAD;
        List<List<Option>> rows = new ArrayList<>();
        List<Option> row = new ArrayList<>(), nav = new ArrayList<>();
        float used = 0;
        for (Option o : options) {
            o.w = Math.min(inner, p.measureText(o.label) + 56);
            if (o.nav) {
                nav.add(o);
                continue;
            }
            if (!row.isEmpty() && used + 14 + o.w > inner) {
                rows.add(row);
                row = new ArrayList<>();
                used = 0;
            }
            used += (row.isEmpty() ? 0 : 14) + o.w;
            row.add(o);
        }
        if (!row.isEmpty()) rows.add(row);
        float navY = BY + BH - 40 - OH;
        float x = BX + PAD;
        for (Option o : nav) {
            o.x = x;
            o.y = navY;
            x += o.w + 14;
        }
        choicesTop = rows.isEmpty() ? navY : navY - 24 - rows.size() * 70 + 12;
        float y = choicesTop;
        for (List<Option> r : rows) {
            x = BX + PAD;
            for (Option o : r) {
                o.x = x;
                o.y = y;
                x += o.w + 14;
            }
            y += 70;
        }
    }

    private static List<String> wrap(TextPaint p, String text, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            String test = current.length() == 0 ? word : current + " " + word;
            if (p.measureText(test) > width && current.length() > 0) {
                lines.add(current.toString());
                current = new StringBuilder(word);
            } else {
                current = new StringBuilder(test);
            }
        }
        if (current.length() > 0) lines.add(current.toString());
        return lines;
    }

    /**
     * @param since milliseconds since the step began
     * @param shown number of characters of title and body to show (typing effect)
     * @param talking true while the text is still typing
     */
    void draw(Canvas c, Look look, long now, long since, String title, String body, int shown, boolean talking,
              List<Option> options, int focus, int step, int steps) {
        float enter = Math.min(1f, since / 380f);
        float ease = 1f - (1f - enter) * (1f - enter) * (1f - enter);
        drawCompanion(c, 205, 932, 86, now, since, talking);

        g.round(c, BX, BY, BW, BH, 44, 0xF01B1D24);
        g.hairline(c, BX, BY, BW, BH, 44, 0x30FFFFFF);
        fill.setColor(0xF01B1D24);
        tail.reset();
        tail.moveTo(BX + 108, BY + BH - 1);
        tail.lineTo(BX + 132, BY + BH + 46);
        tail.lineTo(BX + 196, BY + BH - 1);
        tail.close();
        c.drawPath(tail, fill);

        for (int i = 0; i < steps; i++) {
            fill.setColor(i <= step ? 0xFFFF9A3C : 0x40FFFFFF);
            c.drawCircle(BX + PAD + 7 + i * 24, BY + 44, i == step ? 7 : 5, fill);
        }

        int ink = 0xFFF6F1E7;
        float width = BW - 2 * PAD;
        int save = c.save();
        c.translate(0, (1f - ease) * 18f);
        TextPaint tp = g.font(type.home(look.font, Type.PRIMARY), 44, 0f, ink);
        float y = BY + 74;
        int remaining = shown;
        for (String text : wrap(tp, title, width)) {
            if (remaining > 0) c.drawText(text.substring(0, Math.min(remaining, text.length())), BX + PAD, g.baseline(tp, y, 56), tp);
            remaining -= text.length() + 1;
            y += 56;
        }
        y += 14;
        float size = 30;
        TextPaint bp = g.font(type.home(look.font, Type.PRIMARY), size, 0f, Color2.fade(ink, .9f));
        List<String> lines = wrap(bp, body, width);
        while (size > 24 && y + lines.size() * size * 1.42f > choicesTop - 12) {
            size -= 2;
            bp.setTextSize(size);
            lines = wrap(bp, body, width);
        }
        for (String text : lines) {
            if (remaining <= 0) break;
            c.drawText(text.substring(0, Math.min(remaining, text.length())), BX + PAD, g.baseline(bp, y, size * 1.42f), bp);
            remaining -= text.length() + 1;
            y += size * 1.42f;
        }
        c.restoreToCount(save);

        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            boolean f = i == focus;
            int pill = f ? (look.accentOn() ? look.accentColor(false) : 0xFFF6F1E7)
                    : o.on ? 0x59FF9A3C : o.nav ? 0x14FFFFFF : 0x26FFFFFF;
            g.round(c, o.x, o.y, o.w, OH, 29, pill);
            if (o.on) g.ring(c, o.x, o.y, o.w, OH, 29, 2, 0xFFFF9A3C);
            TextPaint lp = g.font(type.home(look.font, Type.PRIMARY), 28, 0f, f ? 0xFF141618 : ink);
            c.drawText(g.ellipsize(o.label, o.w - 40), o.x + 28, g.baseline(lp, o.y + 11, 36), lp);
        }
    }

    /**
     * An original little character: an orange round body with eyes, a smile and two hands. It bobs,
     * sways, blinks every three seconds, hops and waves when a step begins and talks while typing.
     */
    private void drawCompanion(Canvas c, float cx, float cy, float r, long now, long since, boolean talking) {
        float bob = (float) Math.sin(now / 420.0) * 8f;
        float hop = since < 520 ? (float) Math.sin(Math.PI * since / 520.0) * 30f : 0f;
        float squash = talking ? 1f + .04f * (float) Math.sin(now / 90.0) : 1f + .015f * (float) Math.sin(now / 420.0);
        float lift = bob - hop;
        fill.setColor(0x33000000);
        float shadow = r * (.8f - hop / 200f);
        oval.set(cx - shadow, cy + r * 1.08f, cx + shadow, cy + r * 1.22f);
        c.drawOval(oval, fill);
        cy += lift;
        int save = c.save();
        c.rotate((float) Math.sin(now / 900.0) * 4f, cx, cy + r);
        c.scale(1f / squash, squash, cx, cy + r);
        fill.setColor(0xFFFF8A2B);
        c.drawCircle(cx, cy, r, fill);
        fill.setColor(0xFFFFB45C);
        c.drawCircle(cx - r * .22f, cy - r * .3f, r * .62f, fill);
        fill.setColor(0xFFFF9A3C);
        c.drawCircle(cx + r * .08f, cy + r * .06f, r * .9f, fill);
        fill.setColor(0x66FF5A5A);
        c.drawCircle(cx - r * .55f, cy + r * .22f, r * .13f, fill);
        c.drawCircle(cx + r * .55f, cy + r * .22f, r * .13f, fill);
        long cycle = now % 3000;
        float open = cycle < 160 ? Math.abs(cycle - 80) / 80f : 1f;
        float look = (float) Math.sin(now / 1700.0) * r * .05f;
        fill.setColor(0xFF2B1A12);
        for (int side = -1; side <= 1; side += 2) {
            float ex = cx + side * r * .38f + look;
            oval.set(ex - r * .09f, cy - r * .12f - r * .14f * open, ex + r * .09f, cy - r * .12f + r * .14f * open);
            c.drawOval(oval, fill);
        }
        fill.setColor(0xFFFFFFFF);
        c.drawCircle(cx - r * .35f + look, cy - r * .18f, r * .03f, fill);
        c.drawCircle(cx + r * .41f + look, cy - r * .18f, r * .03f, fill);
        if (talking) {
            float mouth = .05f + .06f * Math.abs((float) Math.sin(now / 85.0));
            fill.setColor(0xFF7A2B14);
            oval.set(cx - r * .14f, cy + r * .2f, cx + r * .14f, cy + r * (.2f + mouth * 4f));
            c.drawOval(oval, fill);
        } else {
            line.setColor(0xFF7A2B14);
            line.setStrokeWidth(r * .06f);
            oval.set(cx - r * .22f, cy + r * .06f, cx + r * .22f, cy + r * .42f);
            c.drawArc(oval, 20, 140, false, line);
        }
        c.restoreToCount(save);
        // The right hand comes up and waves when a step begins.
        boolean waving = since < 1700;
        float raise = waving ? Math.min(1f, since / 200f) * (since > 1500 ? (1700 - since) / 200f : 1f) : 0f;
        float swing = waving ? (float) Math.sin(since / 95.0) * r * .2f * raise : 0f;
        fill.setColor(0xFFFF8A2B);
        c.drawCircle(cx - r * 1.04f, cy + r * .45f + (float) Math.sin(now / 520.0) * 6f, r * .2f, fill);
        c.drawCircle(cx + r * 1.08f + swing, cy + r * (.3f - .75f * raise) + (float) Math.cos(now / 520.0) * 4f, r * .2f, fill);
    }
}
