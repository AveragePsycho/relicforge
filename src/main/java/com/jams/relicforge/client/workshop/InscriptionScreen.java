package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.workshop.RuneScript;
import com.jams.relicforge.core.workshop.StageReport;
import com.jams.relicforge.core.workshop.Weave;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The Inscription Table (rf191): each affix slot is inscribed with a word of real runes (Runic Awling's), drawn dot to
 * dot on the lattice in one stroke while holding the mouse (backing up a dot undoes it). Guided runes show on the
 * lattice until the quill touches it, then fade; memory runes are only glimpsed and must be drawn from memory. A
 * rune reads the same however it's turned, wherever it's drawn. Quick, right runes are strong; a wrong one breaks.
 * Hiding a guided rune's guide first (B) and drawing it quickly over-inscribes. See {@link RuneScript}.
 *
 * <p>Once a slot's runes are down, its strength offers up to three candidates; for an artifact each sits on the
 * binding ring (the weave), and the screen shows how each would link with the slots already chosen
 * ({@link Weave}). The server reads the runes again itself.
 */
public class InscriptionScreen extends WorkshopScreen {
    private static final int CANVAS = 156, FEEDBACK = 14;
    private final Rarity rarity;
    private final List<RuneScript.Glyph> script = new ArrayList<>();
    private final List<RuneScript.Mark> marks = new ArrayList<>();
    private final List<RuneScript.Drawn> drawn = new ArrayList<>();
    private final List<String> picks = new ArrayList<>();
    private final List<Weave.Aspect> ring = new ArrayList<>();
    private final List<Button> choiceButtons = new ArrayList<>();
    private final List<Hex> stroke = new ArrayList<>(), lastStroke = new ArrayList<>();
    private int current, slot, shownAt, touchedAt = -1, feedbackAt = -100;
    private boolean drawing, choosing, hidden;
    private RuneScript.Mark lastMark;
    private Stroke guide;
    private int offered;
    /** Expandable stations (E8): the Inlay Bench as built, the rune read from its book (-1 none). */
    private final RuneScript.Desk desk;
    private final int book;
    /** The ring's seating once every slot is picked (seat to slot), the swaps left, the seat picked up (-1 none). */
    private int[] seats;
    private boolean seating, seated;
    private int swapsLeft, seatHeld = -1;
    private final StringBuilder seatLog = new StringBuilder();

    public InscriptionScreen(StageOpenPacket open) {
        super(open);
        this.rarity = Rarity.values()[Math.max(0, Math.min(Rarity.values().length - 1, open.rarity()))];
        for (String s : open.glyphs()) {
            RuneScript.Glyph g = RuneScript.Glyph.decode(s);
            if (g != null) script.add(g);
        }
        desk = RuneScript.Desk.of(open.rigOf());
        int b = -1;
        for (String o : open.options()) {
            if (!o.startsWith("@book:")) continue;
            try {
                b = Integer.parseInt(o.substring(6));
            } catch (NumberFormatException ignored) {
            }
        }
        book = b;
        seats = new int[slots()];
        for (int i = 0; i < seats.length; i++) seats[i] = i;
        swapsLeft = desk.swaps();
        panelW = 380;
        panelH = 250;
        startRune();
    }

    private int slots() {
        return Math.max(1, open.choices().size());
    }

    private boolean artifact() {
        // Artifacts and Exosuit modules alike: no relic variants to pick from.
        int j = open.job();
        return j == com.jams.relicforge.core.workshop.JobKind.ARTIFACT.ordinal() || j == com.jams.relicforge.core.workshop.JobKind.MODULE.ordinal()
                || j == com.jams.relicforge.core.workshop.JobKind.SUNDRY.ordinal();
    }

    private int cx0() {
        return px + 12;
    }

    private int cy0() {
        return py + 24;
    }

    private RuneScript.Glyph glyph() {
        return current < script.size() ? script.get(current) : null;
    }

    private void startRune() {
        stroke.clear();
        drawing = false;
        hidden = false;
        touchedAt = -1;
        // The next rune comes up once the last one's verdict has shown.
        shownAt = ticks() + (marks.isEmpty() ? 0 : FEEDBACK);
        RuneScript.Glyph g = glyph();
        guide = g == null ? null : RuneScript.place(g.shape());
    }

    @Override
    protected void init() {
        super.init();
        // A resize rebuilds the widgets: put the choice buttons back if they were showing.
        choiceButtons.clear();
        if (choosing) addChoiceButtons();
        if (script.isEmpty() && !finished()) finish();
    }

    private List<StageOpenPacket.Choice> candidates(int s) {
        return s < open.choices().size() ? open.choices().get(s) : List.of();
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        // A memory rune's glimpse ends.
        RuneScript.Glyph g = glyph();
        if (g != null && g.mode() == RuneScript.Mode.MEMORY && !choosing && ticks() == shownAt) sound(SoundEvents.ENCHANTMENT_TABLE_USE, 1.6f, 0.4f);
        if (g != null && g.mode() == RuneScript.Mode.MEMORY && !drawing && ticks() - shownAt == desk.glimpse(rarity, g.known())) {
            sound(SoundEvents.CANDLE_EXTINGUISH, 1.2f, 0.5f);
        }
    }

    // --- the lattice ---------------------------------------------------------------------------

    private double[] dotAt(Hex h) {
        double[] uv = Slate.uv(h);
        return new double[]{cx0() + uv[0] * CANVAS, cy0() + uv[1] * CANVAS};
    }

    private Hex dotUnder(double mx, double my) {
        double sp = Slate.SPACING * CANVAS;
        Hex h = Hex.nearest(mx - cx0() - CANVAS / 2.0, my - cy0() - CANVAS / 2.0, sp);
        if (!Slate.on(h)) return null;
        double[] at = dotAt(h);
        return Math.hypot(at[0] - mx, at[1] - my) <= sp * 0.45 ? h : null;
    }

    /** Whether the guide shows now, and how strongly (0 hidden .. 1). */
    private double guideAlpha() {
        RuneScript.Glyph g = glyph();
        if (g == null || guide == null || hidden || choosing || ticks() < shownAt) return 0;
        if (g.mode() == RuneScript.Mode.MEMORY) {
            if (touchedAt >= 0) return 0;
            int left = desk.glimpse(rarity, g.known()) - (ticks() - shownAt);
            return left <= 0 ? 0 : Math.min(1, left / 6.0);
        }
        return RuneScript.guide(rarity, touchedAt < 0 ? -1 : ticks() - touchedAt);
    }

    // --- input ---------------------------------------------------------------------------------

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (super.clicked(mouseX, mouseY, button)) return true;
        if (seating && button == 0) {
            seatClick(mouseX, mouseY);
            return true;
        }
        if (button != 0 || choosing || finished() || glyph() == null || ticks() < shownAt) return false;
        Hex h = dotUnder(mouseX, mouseY);
        if (h == null) return false;
        drawing = true;
        stroke.clear();
        stroke.add(h);
        if (touchedAt < 0) touchedAt = ticks();
        sound(SoundEvents.CALCITE_HIT, 0.9f, 0.6f);
        return true;
    }

    @Override
    protected boolean dragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (!drawing) return super.dragged(mouseX, mouseY, button, dx, dy);
        Hex h = dotUnder(mouseX, mouseY);
        if (h == null || h.equals(stroke.get(stroke.size() - 1))) return true;
        if (stroke.size() >= 2 && h.equals(stroke.get(stroke.size() - 2))) {
            stroke.remove(stroke.size() - 1);                           // backing up undoes a step
            sound(SoundEvents.CALCITE_STEP, 0.8f, 0.5f);
        } else if (stroke.get(stroke.size() - 1).dirTo(h) >= 0 && stroke.size() <= Stroke.MAX_STEPS) {
            stroke.add(h);
            sound(SoundEvents.CALCITE_HIT, 0.9f + stroke.size() * 0.04f, 0.5f);
            if (stroke.size() % 2 == 0) sound(SoundEvents.BOOK_PAGE_TURN, 1.6f + (float) Math.random() * 0.3f, 0.12f);
        }
        return true;
    }

    @Override
    protected boolean released(double mouseX, double mouseY, int button) {
        if (drawing && button == 0) {
            drawing = false;
            if (stroke.size() < 2) {
                stroke.clear();
                return true;
            }
            finishRune();
            return true;
        }
        return super.released(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (seating && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE)) {
            bind();
            return true;
        }
        RuneScript.Glyph g = glyph();
        if (key == GLFW.GLFW_KEY_B && g != null && g.mode() == RuneScript.Mode.GUIDED && touchedAt < 0 && !choosing && !hidden) {
            hidden = true;
            sound(SoundEvents.CANDLE_EXTINGUISH, 1f, 0.6f);
            return true;
        }
        if (choosing && key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + offered) {
            List<StageOpenPacket.Choice> c = candidates(slot);
            int i = key - GLFW.GLFW_KEY_1;
            if (i < c.size()) pick(c.get(i).id());
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private void finishRune() {
        RuneScript.Glyph g = glyph();
        RuneScript.Drawn d = new RuneScript.Drawn(new Stroke(stroke), Math.max(0, ticks() - touchedAt), hidden);
        RuneScript.Mark m = RuneScript.mark(g, d, desk, current == book);
        drawn.add(d);
        marks.add(m);
        lastStroke.clear();
        lastStroke.addAll(stroke);
        lastMark = m;
        feedbackAt = ticks();
        if (m.broken()) {
            sound(SoundEvents.GLASS_BREAK, 1.4f, 0.5f);
            hit(0.4f);
        } else {
            fx(ForgeFxPacket.Kind.RUNE);
            sound(SoundEvents.ENCHANTMENT_TABLE_USE, 1.0f + (float) m.strength() * 0.5f, 0.8f);
            if (m.over()) {
                sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 1f);
                hit(0.3f);
            }
        }
        current++;
        boolean slotDone = current >= script.size() || script.get(current).slot() != g.slot();
        if (slotDone) offerChoices(g.slot());
        else startRune();
    }

    // --- choosing ------------------------------------------------------------------------------

    private double slotStrength(int s) {
        return RuneScript.strengths(script, marks, slots()).get(s);
    }

    private void offerChoices(int s) {
        slot = s;
        List<StageOpenPacket.Choice> c = candidates(s);
        int allowed = Math.min(c.size(), RuneScript.choices(slotStrength(s)));
        if (allowed <= 1) {
            pick(c.isEmpty() ? "" : c.get(0).id());
            return;
        }
        choosing = true;
        offered = allowed;
        addChoiceButtons();
    }

    private Weave.Aspect aspect(StageOpenPacket.Choice c) {
        return Weave.Aspect.byId(c.tag());
    }

    /** How a candidate would link with the slots already chosen beside it on the ring. */
    private int linkIf(StageOpenPacket.Choice c) {
        if (!artifact()) return 0;
        List<Weave.Aspect> trial = new ArrayList<>(ring);
        while (trial.size() < slots()) trial.add(null);
        trial.set(slot, aspect(c));
        int sum = 0;
        for (int j : Weave.neighbours(slot, slots())) sum += Weave.link(trial.get(slot), trial.get(j));
        return sum;
    }

    private void addChoiceButtons() {
        List<StageOpenPacket.Choice> c = candidates(slot);
        int rx = cx0() + CANVAS + 14, bw = px + panelW - 10 - rx - 14;
        for (int i = 0; i < Math.min(offered, c.size()); i++) {
            StageOpenPacket.Choice choice = c.get(i);
            Button b = button(choice.label(), btn -> pick(choice.id()), rx + 14, cy0() + 46 + i * 30, bw, 26);
            Weave.Aspect a = aspect(choice);
            if (a != null && artifact()) {
                b = tip(b, Component.translatable("screen.relicforge.workshop.weave.tip",
                        Component.translatable("workshop.relicforge.aspect." + a.id()), linkText(linkIf(choice))));
            }
            choiceButtons.add(addRenderableWidget(b));
        }
    }

    private static Component linkText(int link) {
        return Component.translatable(link > 0 ? "screen.relicforge.workshop.weave.sings" : link < 0 ? "screen.relicforge.workshop.weave.clashes"
                : "screen.relicforge.workshop.weave.neutral", (link > 0 ? "+" : "") + link);
    }

    private void pick(String id) {
        picks.add(id);
        Weave.Aspect a = null;
        for (StageOpenPacket.Choice c : candidates(slot)) if (c.id().equals(id)) a = aspect(c);
        while (ring.size() <= slot) ring.add(null);
        ring.set(slot, artifact() ? a : null);
        for (Button b : choiceButtons) removeWidget(b);
        choiceButtons.clear();
        if (choosing) sound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.2f, 0.6f);
        choosing = false;
        if (current >= script.size()) finish();
        else startRune();
    }

    // --- seating the ring (expandable stations, E8) ----------------------------------------------

    /** Whether the ring is seated before it binds: an Inlay Bench of two or three desks, a ring of three or more. */
    private boolean seats() {
        return artifact() && desk.swaps() > 0 && slots() >= 3;
    }

    /** The ring's aspects seat by seat. */
    private List<Weave.Aspect> seatedRing() {
        List<Weave.Aspect> out = new ArrayList<>();
        for (int k = 0; k < slots(); k++) {
            int sl = k < seats.length ? seats[k] : k;
            out.add(sl < ring.size() ? ring.get(sl) : null);
        }
        return out;
    }

    private double[] seatAt(int k) {
        int rx = cx0() + CANVAS + 14, rw = px + panelW - 10 - rx, y = py + 166;
        int cx = rx + rw - 25, cy = y + 24, r = 16, n = slots();
        double a = -Math.PI / 2 + k * Math.PI * 2 / n;
        return new double[]{cx + Math.cos(a) * r, cy + Math.sin(a) * r};
    }

    private void seatClick(double mx, double my) {
        int hit = -1;
        for (int k = 0; k < slots(); k++) {
            double[] at = seatAt(k);
            if (Math.abs(at[0] - mx) <= 6 && Math.abs(at[1] - my) <= 6) hit = k;
        }
        if (hit < 0 || swapsLeft <= 0) return;
        int n = slots();
        if (seatHeld < 0 || seatHeld == hit) {
            seatHeld = seatHeld == hit ? -1 : hit;
            sound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.6f, 0.4f);
            return;
        }
        if (Math.floorMod(seatHeld + 1, n) != hit && Math.floorMod(hit + 1, n) != seatHeld) {
            seatHeld = hit; // not side by side: pick this one up instead
            return;
        }
        int t = seats[seatHeld];
        seats[seatHeld] = seats[hit];
        seats[hit] = t;
        if (seatLog.length() > 0) seatLog.append(',');
        seatLog.append(seatHeld).append('-').append(hit);
        seatHeld = -1;
        swapsLeft--;
        sound(SoundEvents.AMETHYST_BLOCK_STEP, 1.1f, 0.6f);
        if (swapsLeft <= 0) bind();
    }

    /** The ring is seated: it binds. */
    private void bind() {
        if (!seating) return;
        seating = false;
        seated = true;
        sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1f, 0.7f);
        finish();
    }

    @Override
    protected Component hint() {
        return seating ? Component.translatable("screen.relicforge.workshop.hint.seat") : super.hint();
    }

    private void finish() {
        // Slots with no runes (no script came) take the first candidate.
        while (picks.size() < slots()) {
            List<StageOpenPacket.Choice> c = candidates(picks.size());
            picks.add(c.isEmpty() ? "" : c.get(0).id());
        }
        // Expandable stations (E8): at a long enough Inlay Bench, seat the ring first.
        if (seats() && !seated) {
            if (!seating) {
                seating = true;
                sound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1f, 0.6f);
            }
            return;
        }
        List<Double> strengths = script.isEmpty() ? new ArrayList<>(java.util.Collections.nCopies(slots(), 0.5))
                : RuneScript.strengths(script, marks, slots());
        double sum = 0;
        for (double s : strengths) sum += s;
        double mean = strengths.isEmpty() ? 0 : sum / strengths.size();
        List<String> runes = new ArrayList<>();
        for (RuneScript.Drawn d : drawn) runes.add(d.encode());
        send(false, mean, 0, seatLog.toString(), picks, strengths, 0, List.of(), runes, Component.translatable("screen.relicforge.workshop.result",
                Component.translatable("workshop.relicforge.measure.inscribe"), Math.round(mean * 100) + "%"), report(mean));
    }

    private StageReport report(double mean) {
        int clean = 0, broken = 0, over = 0, memory = 0, memoryClean = 0;
        double speed = 0;
        for (int i = 0; i < marks.size(); i++) {
            RuneScript.Mark m = marks.get(i);
            boolean mem = script.get(i).mode() == RuneScript.Mode.MEMORY;
            if (mem) memory++;
            if (m.broken()) broken++;
            else {
                clean++;
                speed += m.strength();
                if (mem) memoryClean++;
            }
            if (m.over()) over++;
        }
        StageReport.Builder b = StageReport.of(mean);
        int n = marks.size();
        b.line("inscribe.clean", clean + "/" + n, StageReport.tone(n == 0 ? 1 : clean / (double) n, 0.99, 0.7));
        if (memory > 0) b.line("inscribe.memory", memoryClean + "/" + memory, StageReport.tone(memoryClean / (double) memory, 0.99, 0.6));
        if (clean > 0) b.line("inscribe.speed", StageReport.pct(speed / clean), StageReport.tone(speed / clean, 0.95, 0.85));
        if (broken > 0) b.line(rarity.atLeast(Rarity.FABLED) && !desk.copperTray() ? "inscribe.broken_flaw" : "inscribe.broken", broken, StageReport.Tone.POOR);
        if (over > 0) b.line("inscribe.over", over, StageReport.Tone.GOOD);
        if (artifact() && slots() >= 2) {
            List<Weave.Aspect> sr = seatedRing();
            int sings = 0, clashes = 0, rn = sr.size();
            // Each pair beside each other once: round the ring, or the one pair of two.
            for (int i = 0; i < (rn == 2 ? 1 : rn); i++) {
                int l = Weave.link(sr.get(i), sr.get((i + 1) % rn));
                if (l > 0) sings++;
                if (l < 0) clashes++;
            }
            b.line("inscribe.weave", "+" + sings + " / -" + clashes, clashes > sings ? StageReport.Tone.POOR : sings > 0 ? StageReport.Tone.GOOD
                    : StageReport.Tone.PLAIN);
        }
        return b.build();
    }

    // --- drawing -------------------------------------------------------------------------------

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x0 = cx0(), y0 = cy0();
        // The parchment and its lattice.
        g.fill(x0 - 3, y0 - 3, x0 + CANVAS + 3, y0 + CANVAS + 3, 0xFF6B4A2B);
        g.fill(x0, y0, x0 + CANVAS, y0 + CANVAS, 0xFFE8DCC0);
        g.fillGradient(x0, y0, x0 + CANVAS, y0 + CANVAS, 0x00000000, 0x30704020);
        Hex under = choosing || finished() ? null : dotUnder(mouseX, mouseY);
        for (Hex h : Slate.dots()) {
            double[] at = dotAt(h);
            int c = h.equals(under) ? 0xFFB08A48 : 0x90806850;
            int r = h.equals(under) ? 2 : 1;
            g.fill((int) at[0] - r, (int) at[1] - r, (int) at[0] + r + (r == 1 ? 1 : 0), (int) at[1] + r + (r == 1 ? 1 : 0), c);
        }
        // The guide.
        double alpha = guideAlpha();
        if (alpha > 0 && guide != null) {
            int a = (int) Math.round(alpha * 0xC0);
            path(g, guide.points(), (a / 3) << 24 | 0xA07CFF, 5);
            path(g, guide.points(), a << 24 | 0x7A5AC0, 2);
            double[] s = dotAt(guide.points().get(0)), e = dotAt(guide.points().get(guide.points().size() - 1));
            g.fill((int) s[0] - 3, (int) s[1] - 3, (int) s[0] + 4, (int) s[1] + 4, a << 24 | 0x3FB55A);
            g.fill((int) e[0] - 2, (int) e[1] - 2, (int) e[0] + 3, (int) e[1] + 3, a << 24 | 0xB5523F);
        }
        // The last rune's ink in its verdict's colour, briefly; then the ink being drawn, and a line to the pointer.
        if (lastMark != null && ticks() - feedbackAt < FEEDBACK && !lastStroke.isEmpty()) {
            path(g, lastStroke, lastMark.broken() ? 0xFFB5302A : lastMark.over() ? 0xFFC8901A : 0xFF2A6A3A, 3);
        }
        if (!stroke.isEmpty()) {
            path(g, stroke, 0xFF1A120C, 3);
            if (drawing) {
                double[] last = dotAt(stroke.get(stroke.size() - 1));
                line(g, last[0], last[1], mouseX, mouseY, 0x601A120C, 1);
            }
        }
        // Feedback over the parchment, fading.
        if (lastMark != null && ticks() - feedbackAt < FEEDBACK + 10 && !drawing) {
            Component fbText = Component.translatable(lastMark.broken() ? "screen.relicforge.workshop.rune.broken"
                    : lastMark.over() ? "screen.relicforge.workshop.rune.over" : "screen.relicforge.workshop.rune.clean");
            centred(g, fbText, x0 + CANVAS / 2, y0 + CANVAS - 12, lastMark.broken() ? BAD : lastMark.over() ? 0xFFFFD86B : GOOD);
        }
        drawSide(g);
    }

    private void path(GuiGraphics g, List<Hex> pts, int colour, int width) {
        for (int i = 0; i + 1 < pts.size(); i++) {
            double[] a = dotAt(pts.get(i)), b = dotAt(pts.get(i + 1));
            line(g, a[0], a[1], b[0], b[1], colour, width);
        }
    }

    private void drawSide(GuiGraphics g) {
        int rx = cx0() + CANVAS + 14, rw = px + panelW - 10 - rx, y = cy0();
        RuneScript.Glyph gl = glyph();
        if (choosing) {
            text(g, Component.translatable("screen.relicforge.workshop.slot", slot + 1, slots()), rx, y, rw, TEXT);
            text(g, Component.translatable("screen.relicforge.workshop.strength", Math.round(slotStrength(slot) * 100) + "%"), rx, y + 12, rw,
                    slotStrength(slot) >= 0.8 ? GOOD : WARN);
            g.drawString(font, Component.translatable("screen.relicforge.workshop.choose"), rx, y + 28, EMBER, false);
            // Each candidate's aspect, and how it would link on the ring, beside its button.
            List<StageOpenPacket.Choice> c = candidates(slot);
            for (int i = 0; i < Math.min(offered, c.size()); i++) {
                Weave.Aspect a = aspect(c.get(i));
                int by = cy0() + 46 + i * 30;
                g.fill(rx, by, rx + 10, by + 26, a == null || !artifact() ? TRACK : aspectColour(a));
                if (a != null && artifact()) {
                    int l = linkIf(c.get(i));
                    g.drawString(font, l > 0 ? "+" : l < 0 ? "-" : "·", rx + 3, by + 9, l > 0 ? 0xFF0F2A14 : l < 0 ? 0xFF3A0A0A : 0xFF202020, false);
                }
            }
        } else if (gl != null && !finished()) {
            int inSlot = 0, ofSlot = 0;
            for (int i = 0; i < script.size(); i++) {
                if (script.get(i).slot() != gl.slot()) continue;
                ofSlot++;
                if (i <= current) inSlot++;
            }
            text(g, Component.translatable("screen.relicforge.workshop.rune_of", inSlot, ofSlot, gl.slot() + 1, slots()), rx, y, rw, MUTED);
            Component name = Component.translatable("rune.relicforge.name." + gl.id()).append(Component.literal(" · ").withStyle(s -> s.withColor(0x8E84A3)))
                    .append(Component.translatable("rune.relicforge.clause." + gl.clause()));
            text(g, name, rx, y + 12, rw, 0xFFFFFFFF);
            boolean memory = gl.mode() == RuneScript.Mode.MEMORY;
            Component mode = Component.translatable(memory ? "screen.relicforge.workshop.mode.memory" : hidden
                    ? "screen.relicforge.workshop.mode.blind" : "screen.relicforge.workshop.mode.guided");
            text(g, mode, rx, y + 24, rw, memory || hidden ? 0xFFC9A0FF : MUTED);
            if (gl.known()) text(g, Component.translatable("screen.relicforge.workshop.known"), rx + rw - Math.min(rw / 2, font.width(
                    Component.translatable("screen.relicforge.workshop.known"))), y + 24, rw / 2, GOOD);
            // The quill's time against par.
            int par = RuneScript.par(gl), t = touchedAt < 0 ? 0 : ticks() - touchedAt;
            int bw = rw, bx = rx, by = y + 40;
            g.fill(bx, by, bx + bw, by + 4, DEEP);
            int parX = bx + bw / 3;
            g.fill(bx, by, parX, by + 4, 0xFF24452F);
            g.fill(parX, by, bx + bw, by + 4, 0xFF4A4424);
            int at = bx + (int) Math.min(bw, t / (3.0 * par) * bw);
            g.fill(bx, by + 1, at, by + 3, t <= par ? GOOD : WARN);
            g.fill(parX, by - 2, parX + 1, by + 6, 0xFFFFFFFF);
            if (gl.mode() == RuneScript.Mode.GUIDED && touchedAt < 0 && !hidden) {
                text(g, Component.translatable("screen.relicforge.workshop.blind_hint"), rx, by + 8, rw, MUTED);
            }
        }
        drawSlots(g, rx, py + 166, rw);
    }

    /** The slots: each one's runes as pips (green clean, gold over-inscribed, red broken), its pick, and the ring. */
    private void drawSlots(GuiGraphics g, int rx, int y, int rw) {
        int n = slots();
        boolean weave = artifact() && n >= 2;
        int ringW = weave ? 50 : 0, listW = rw - ringW - 4;
        for (int s = 0; s < n; s++) {
            int yy = y + s * 12;
            int x = rx;
            g.drawString(font, String.valueOf(s + 1), x, yy, s == (choosing ? slot : glyph() == null ? -1 : glyph().slot()) ? EMBER : MUTED, false);
            x += 8;
            for (int i = 0; i < script.size(); i++) {
                if (script.get(i).slot() != s) continue;
                int c = i >= marks.size() ? (i == current && !choosing ? MUTED : TRACK)
                        : marks.get(i).broken() ? BAD : marks.get(i).over() ? 0xFFFFD86B : GOOD;
                boolean mem = script.get(i).mode() == RuneScript.Mode.MEMORY;
                g.fill(x, yy + 1, x + 6, yy + 7, c);
                if (mem) g.fill(x + 2, yy + 3, x + 4, yy + 5, PANEL);
                x += 8;
            }
            if (s < picks.size()) {
                Component label = Component.empty();
                for (StageOpenPacket.Choice c : candidates(s)) if (c.id().equals(picks.get(s))) label = c.label();
                text(g, label, x + 2, yy, rx + listW - x - 2, TEXT);
            }
        }
        if (!weave) return;
        // The binding ring: one node per slot, links sung (green) or clashing (red).
        int cx = rx + rw - ringW / 2, cy = y + 24, r = 16;
        ring(g, cx, cy, r, FRAME, 1);
        double[][] at = new double[n][];
        for (int s = 0; s < n; s++) {
            double a = -Math.PI / 2 + s * Math.PI * 2 / n;
            at[s] = new double[]{cx + Math.cos(a) * r, cy + Math.sin(a) * r};
        }
        List<Weave.Aspect> sr = seatedRing();
        for (int s = 0; s < n; s++) {
            for (int j : Weave.neighbours(s, n)) {
                if (j <= s) continue;
                Weave.Aspect a = sr.get(s), b = sr.get(j);
                if (a == null || b == null) continue;
                int l = Weave.link(a, b);
                if (l != 0) line(g, at[s][0], at[s][1], at[j][0], at[j][1], l > 0 ? GOOD : BAD, 2);
            }
        }
        for (int s = 0; s < n; s++) {
            Weave.Aspect a = sr.get(s);
            int c = a == null ? TRACK : aspectColour(a);
            g.fill((int) at[s][0] - 4, (int) at[s][1] - 4, (int) at[s][0] + 5, (int) at[s][1] + 5, seating && s == seatHeld ? EMBER : PANEL);
            g.fill((int) at[s][0] - 3, (int) at[s][1] - 3, (int) at[s][0] + 4, (int) at[s][1] + 4, c);
        }
        text(g, seating ? Component.translatable("screen.relicforge.workshop.weave.swaps", swapsLeft)
                : Component.translatable("screen.relicforge.workshop.weave"), cx - ringW / 2, cy + r + 6, ringW, seating ? EMBER : MUTED);
    }

    static int aspectColour(Weave.Aspect a) {
        return switch (a) {
            case MIGHT -> 0xFFE0603A;
            case WARD -> 0xFF7FA8D8;
            case FLOW -> 0xFF5FD4A0;
            case RITE -> 0xFFC77DFF;
        };
    }

    @Override
    protected com.jams.relicforge.core.workshop.bench.Surfaces.Kind sceneSurface() {
        return com.jams.relicforge.core.workshop.bench.Surfaces.Kind.DARK_OAK;
    }
}
