package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

import java.util.ArrayList;
import java.util.List;

/**
 * A signature taken apart: its parts down the left, and on the right one real-looking example per
 * part, swapping every few seconds so the reader sees how varied each part can be. The list of
 * parts and examples can grow ({@link #part}).
 */
public final class SignatureParts extends Anim {
    /** A part's name and examples of it, as lang keys. */
    public record Part(String name, List<String> examples) {}

    private static final List<Part> PARTS = new ArrayList<>(List.of(
            new Part("trigger", List.of("hit", "wounded", "opening", "struck", "kill", "cast", "block", "blow", "sprint")),
            new Part("effect", List.of("slow", "weaken", "expose", "rot", "shred", "ward", "might", "quicken", "mend",
                    "bleed", "falter", "sting", "anchor", "doom", "thirst", "keen", "shell", "poise", "radiance")),
            new Part("scaling", List.of("steady", "building", "waning", "dormant")),
            new Part("consume", List.of("shatter", "hold", "spread", "pay", "guard", "unleash", "rescue", "cull", "implode",
                    "rally", "overdrive")),
            new Part("decay", List.of("fade", "drip"))));
    private static final int EACH = 50;

    /** Adds a part, or examples to one (by name), for features that extend signatures. */
    public static synchronized void part(String name, String... examples) {
        for (int i = 0; i < PARTS.size(); i++) {
            if (PARTS.get(i).name().equals(name)) {
                List<String> more = new ArrayList<>(PARTS.get(i).examples());
                more.addAll(List.of(examples));
                PARTS.set(i, new Part(name, more));
                return;
            }
        }
        PARTS.add(new Part(name, List.of(examples)));
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        List<Part> parts = List.copyOf(PARTS);
        int row = Math.min(22, (h - 4) / parts.size()), round = (int) (t / EACH);
        int lit = (int) (t / 12) % (parts.size() + 3);
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            int ry = y + 4 + i * row;
            boolean on = i == lit;
            c.fill(x + 4, ry, x + w - 4, ry + row - 3, on ? 0x30F2C14E : 0x14FFFFFF);
            c.text("guide.relicforge.sig.part." + p.name(), x + 10, ry + (row - 12) / 2, Draw.EMBER);
            if (i > 0) Draw.arrowDown(c, x + 18, ry - 4, 5, 0xFF5B4A7A);
            String ex = "guide.relicforge.sig." + p.name() + "." + p.examples().get((round + i * 3) % p.examples().size());
            float f = (t % EACH) / EACH;
            double a = f < 0.1 ? f / 0.1 : f > 0.9 ? (1 - f) / 0.1 : 1;
            c.text(ex, x + 88, ry + (row - 12) / 2, Draw.alpha(Draw.TEXT, a));
        }
    }
}
