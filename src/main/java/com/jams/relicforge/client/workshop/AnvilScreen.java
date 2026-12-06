package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.AnvilGame;
import com.jams.relicforge.core.workshop.Blueprints;
import com.jams.relicforge.item.BlueprintItem;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Instrument family. The Anvil: first pick the pattern (an artifact's shape, or the delivery family a relic leans
 * to), then strike as the marker crosses the glowing mark: light (left click or Space) on a gold
 * mark, heavy (right click or H) on a red one (rf191). Eight strikes; each one quickens the
 * marker, and three perfect strikes in a row set the anvil ringing. The work on the face takes
 * the pattern's shape a strike at a time. An artifact pattern the smith carries a blueprint for
 * asks a second question first: which drawn-up base, or leave it to chance.
 * rf516 twists: the golden strike (its pip gold from the start; land its narrow white heart) or double time (three
 * striped pips: the marker races with a trail).
 */
public class AnvilScreen extends WorkshopScreen {
    private final AnvilGame game;
    private final List<AnvilGame.Hit> hits = new ArrayList<>();
    private String lean = "";
    private boolean choosing;
    /** The kind picked while its blueprints are on offer, else null. */
    private String kindPicked;
    private final List<Button> patternButtons = new ArrayList<>();
    private double lastTime = -1;
    private int flash, wrongFlash, ringing;
    private boolean lastHeavy;
    private double lastMarker;
    private boolean wasDouble, wasGolden;
    private final com.jams.relicforge.core.workshop.view.AnvilView view = new com.jams.relicforge.core.workshop.view.AnvilView(open.seed());
    /** The blueprint's ink, on the patterns it can lead. */
    private static final int BLUEPRINT = ForgeKit.rgb(ForgeKit.Workshop.BLUEPRINT);

    public AnvilScreen(StageOpenPacket open) {
        super(open);
        game = new AnvilGame(window, open.seed()).twist(twist);
        choosing = !open.options().isEmpty();
    }

    @Override
    protected void init() {
        super.init();
        patternButtons.clear();
        if (choosing) addPatternButtons();
    }

    /** The pattern buttons: the kinds or families, or once a kind with blueprints is picked, its blueprints and chance. */
    private void addPatternButtons() {
        com.jams.relicforge.core.workshop.JobKind job = job();
        boolean relic = job.relic();
        List<String> opts = new ArrayList<>();
        if (kindPicked != null) {
            opts.addAll(blueprints(kindPicked));
            opts.add(kindPicked);
        } else {
            for (String o : open.options()) if (Blueprints.base(o).isEmpty()) opts.add(o);
        }
        if (relic) opts.add("");
        // Three wide while they fit; the full armoury (iron makes 22 kinds) packs four to a row.
        int cols = opts.size() > 15 ? 4 : 3, bw = cols == 4 ? 58 : 76, bh = 16, gap = cols == 4 ? 2 : 4;
        for (int i = 0; i < opts.size(); i++) {
            String id = opts.get(i);
            Component label = id.isEmpty() ? Component.translatable("workshop.relicforge.family.none")
                    : kindPicked != null ? (Blueprints.base(id).isEmpty() ? Component.translatable("screen.relicforge.workshop.by_chance")
                    : BlueprintItem.baseName(Blueprints.base(id))) : Component.translatable(job.patternKey(id));
            // Blueprint ink: a kind the smith carries a blueprint for, and the blueprints themselves.
            if (!Blueprints.base(id).isEmpty() || kindPicked == null && !blueprints(id).isEmpty()) {
                label = label.copy().withStyle(st -> st.withColor(BLUEPRINT));
            }
            int bx = px + 10 + (i % cols) * (bw + gap), by = py + 40 + (i / cols) * (bh + gap);
            Button b = button(label, btn -> choose(id), bx, by, bw, bh);
            patternButtons.add(addRenderableWidget(b));
        }
    }

    /** The kind of work on the anvil. */
    private com.jams.relicforge.core.workshop.JobKind job() {
        int j = open.job();
        var kinds = com.jams.relicforge.core.workshop.JobKind.values();
        return j >= 0 && j < kinds.length ? kinds[j] : com.jams.relicforge.core.workshop.JobKind.ARTIFACT;
    }

    /** The blueprint options the anvil offered for an artifact kind. */
    private List<String> blueprints(String kind) {
        List<String> out = new ArrayList<>();
        if (job().relic()) return out;
        for (String o : open.options()) if (!Blueprints.base(o).isEmpty() && Blueprints.kind(o).equals(kind)) out.add(o);
        return out;
    }

    private void choose(String id) {
        if (kindPicked == null && !blueprints(id).isEmpty()) {
            kindPicked = id;
            for (Button b : patternButtons) removeWidget(b);
            patternButtons.clear();
            sound(SoundEvents.BOOK_PAGE_TURN, 1f, 0.6f);
            addPatternButtons();
            return;
        }
        lean = id;
        choosing = false;
        for (Button b : patternButtons) removeWidget(b);
        patternButtons.clear();
        sound(com.jams.relicforge.registry.ModSounds.forge("strike_light"), 1.2f, 0.4f);
    }

    private double now(float partialTick) {
        return ticks() + partialTick;
    }

    @Override
    protected com.jams.relicforge.core.workshop.TwistRun twistRun() {
        return game.twistRun();
    }

    private void strike(boolean heavy) {
        if (choosing || finished() || game.done() || holdGame()) return;
        boolean wrong = heavy != game.heavy();
        lastHeavy = heavy;
        record(game.strike(heavy));
        if (wrong && !hits.isEmpty() && hits.get(hits.size() - 1) != AnvilGame.Hit.MISS) {
            sound(com.jams.relicforge.registry.ModSounds.forge("whiff"), 0.7f, 0.6f);
            wrongFlash = 10;
        }
    }

    private double heat() {
        return Math.max(0.3, open.heat() - hits.size() * 0.04);
    }

    private void record(AnvilGame.Hit h) {
        if (h == null) return;
        hits.add(h);
        view.struck(h, lastHeavy, h == AnvilGame.Hit.PERFECT && game.perfectRun() >= 3, heat(), scene());
        switch (h) {
            case PERFECT -> {
                sound(com.jams.relicforge.registry.ModSounds.forge("strike"), lastHeavy ? 1.1f : 1.5f, 0.6f);
                // The anvil rings from the third perfect strike in a row, higher each time.
                if (game.perfectRun() >= 3) {
                    ringing = 30;
                    sound(SoundEvents.BELL_BLOCK, 1.2f + 0.1f * Math.min(5, game.perfectRun() - 3), 0.5f);
                }
                hit(0.9f);
                flash = 6;
                fx(ForgeFxPacket.Kind.STRIKE_PERFECT);
            }
            case GOOD -> {
                sound(com.jams.relicforge.registry.ModSounds.forge("strike_heavy"), 1.7f, 0.4f);
                hit(0.5f);
                fx(ForgeFxPacket.Kind.STRIKE_GOOD);
            }
            case MISS -> {
                sound(com.jams.relicforge.registry.ModSounds.forge("whiff"), 0.6f, 0.3f);
                hit(0.2f);
                fx(ForgeFxPacket.Kind.STRIKE_MISS);
            }
        }
        if (game.done()) {
            send(false, game.form(), 0, lean, List.of(), List.of(), 0, Component.translatable("screen.relicforge.workshop.result",
                    Component.translatable("workshop.relicforge.measure.shape"), Math.round(game.form() * 100) + "%"), game.report());
        }
    }

    @Override
    protected void tickGame() {
        // rf516: double time starts with a drum roll; the golden strike's turn with a glint.
        boolean dbl = game.doubleTime(), gold = game.golden();
        if (dbl && !wasDouble && !choosing) sound(SoundEvents.NOTE_BLOCK_SNARE.value(), 1.4f, 0.8f);
        if (gold && !wasGolden && !choosing) sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.9f, 1f);
        wasDouble = dbl;
        wasGolden = gold;
        if (flash > 0) flash--;
        if (wrongFlash > 0) wrongFlash--;
        if (ringing > 0) ringing--;
        if (!choosing) view.tick(game, scene());
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (super.clicked(mouseX, mouseY, button)) return true;
        if ((button == 0 || button == 1) && !choosing) {
            strike(button == 1);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_H) && !choosing) {
            strike(key == GLFW.GLFW_KEY_H);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int[] sc = scene();
        int[] twistColours = {colour(twist)};
        if (choosing) {
            view.draw(canvas(g, mouseX, mouseY), sc, game, hits, heat(), true, twistColours, partialTick, ticks() + partialTick);
            g.drawString(font, Component.translatable(job().relic() ? "screen.relicforge.workshop.lean"
                            : kindPicked != null ? "screen.relicforge.workshop.blueprint" : "screen.relicforge.workshop.pattern"),
                    px + 10, py + 26, TEXT, false);
            return;
        }
        // Advance the clock every frame so the marker moves smoothly.
        double t = now(partialTick);
        if (lastTime >= 0 && !finished() && !holdGame() && Minecraft.getInstance().player != null) record(game.advance(Math.max(0, t - lastTime)));
        lastTime = t;
        view.draw(canvas(g, mouseX, mouseY), sc, game, hits, heat(), false, twistColours, partialTick, (float) t);
        if (wrongFlash > 0) centred(g, Component.translatable("screen.relicforge.workshop.wrong_hammer"), px + panelW / 2, sc[1] + 118, BAD);
        g.drawString(font, Component.translatable(game.perfectRun() >= 3 ? "screen.relicforge.workshop.ringing" : "screen.relicforge.workshop.streak",
                game.streak()), sc[0] + 8, sc[1] + 142, game.perfectRun() >= 3 ? ForgeKit.Workshop.STREAK : MUTED, false);
        g.drawString(font, Component.translatable("screen.relicforge.workshop.form", Math.round(game.form() * 100) + "%"), sc[0] + 8, sc[1] + 154, TEXT, false);
        if (!lean.isEmpty()) {
            Component kind = Component.translatable(job().patternKey(Blueprints.kind(lean)));
            Component l = Blueprints.base(lean).isEmpty() ? kind
                    : Component.translatable("tooltip.relicforge.workpiece.drawn", kind, BlueprintItem.baseName(Blueprints.base(lean)));
            g.drawString(font, l, sc[0] + sc[2] - 8 - font.width(l), sc[1] + 142, EMBER, false);
        }
    }
}
