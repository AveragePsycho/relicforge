package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.rune.works.Writs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * A grand work's waking rite (design automation/inscriptions/writs-design.md section 7): once its wake charge is in and
 * its writ is whole, a word gutters in each folio someone stands at (each player is counted at the folio nearest them,
 * so a crew at different folios has them gutter at once; alone, they come one after another). The guttering word is
 * gone from that folio's Writ page; whoever draws it there again from memory holds the folio. A wrong word, or none
 * in {@link #GUTTER_TICKS}, and the word is lost from the stone (cut it again) and a quarter of the wake charge leaks
 * away. When every folio holds, the work wakes.
 *
 * P14b (audit 04 finding 4): once lit, the rite waits, glowing and humming at its folios, and a word gutters only for a
 * tender (an ally near the folio with its Writ page open), so walking past never sets it off; a miss keeps the folios
 * already held.
 */
final class GrandRite {
    private GrandRite() {}

    /** How long a word gutters before it's lost, in ticks (P14b: 12 s, was 8; the tender has the page open by then). */
    static final int GUTTER_TICKS = 240;
    /** P14b: how often a ready rite hums and glows at its folios while it waits for a tender, in cycles. */
    static final int READY_EVERY = 3;
    /** How near a folio's anchor a player stands to tend it, in blocks. */
    static final double REACH = 8;
    /** The share of the wake charge a missed word leaks. */
    static final double LEAK = 0.25;

    /** One rite: per writ (0 the crown, then the folios), whether it holds, which chamber gutters (-1 none) and until when. */
    static final class State {
        final boolean[] held;
        final int[] gutter;
        final long[] until;
        /** A writ-language writ's: the cell whose glyph gutters, per writ (where {@link #gutter} is set). */
        final long[] cell;
        /** How many of the bound writs have lit so far, in the order the bonds reach them (all of them: the words gutter). */
        int lit;
        /** P14b: cycles spent ready, waiting for a tender to open a folio's page. */
        int waited;

        State(int writs) {
            held = new boolean[writs];
            gutter = new int[writs];
            until = new long[writs];
            cell = new long[writs];
            java.util.Arrays.fill(gutter, -1);
        }
    }

    /** Whether writ {@code which} stands dark while its rite lights the writ up (not reached yet along the bonds). */
    static boolean unlit(Inscription ins, int which) {
        ModuleState m = ins.module;
        if (m == null || m.rite == null) return false;
        int at = m.bound.indexOf(which);
        return at < 0 || at >= m.rite.lit;
    }

    /** Whether its writ is in the writ language (its glyphs gutter by cell, not by ring chamber). */
    static boolean lang(Inscription ins) {
        var kind = ins.live() ? com.jams.relicforge.core.rune.works.Works.module(ins.compiled().program()) : null;
        return kind != null && WritService.lang(ins, kind);
    }

    /** A writ-language writ's cell guttering now in writ {@code which}, or null. */
    static Long gutterCell(Inscription ins, int which) {
        ModuleState m = ins.module;
        if (m == null || m.rite == null || which < 0 || which >= m.rite.gutter.length || m.rite.gutter[which] < 0 || !lang(ins)) return null;
        return m.rite.cell[which];
    }

    /** Whether writ {@code w}'s guttering glyph is still there to retrace (scraped, it's as good as missed). */
    private static boolean stillGutters(Inscription ins, int w) {
        if (!lang(ins)) return guttering(ins, w) >= 0;
        Long k = gutterCell(ins, w);
        Writ wr = WritService.writ(ins, w);
        return k != null && wr != null && wr.cells.containsKey(k);
    }

    /** The stroke of writ {@code which} guttering now, or -1. */
    static int guttering(Inscription ins, int which) {
        ModuleState m = ins.module;
        if (m == null || m.rite == null || which < 0 || which >= m.rite.gutter.length || m.rite.gutter[which] < 0 || lang(ins)) return -1;
        return WritService.reading(ins, which).chamber(m.rite.gutter[which]);
    }

    /** One cycle of the rite of a grand work whose writ is whole and wake charge in: true once every folio holds. */
    static boolean cycle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        Inscription ins = n.ins;
        ModuleState m = ins.module;
        int writs = 1 + ins.folios.size();
        if (m.rite == null || m.rite.held.length != writs) m.rite = new State(writs);
        State s = m.rite;
        long now = c.level.getGameTime();
        // First the writ lights by itself, the crown and then folio by folio along the bonds, a cycle each.
        if (s.lit < m.bound.size()) {
            int w = m.bound.get(s.lit++);
            Writ wr = WritService.writ(ins, w);
            if (wr != null) {
                Vec3 at = Vec3.atCenterOf(wr.anchor).relative(wr.side, 0.6);
                c.level.sendParticles(ParticleTypes.ENCHANT, at.x, at.y, at.z, 30, 1.2, 1.2, 1.2, 0.6);
                c.level.playSound(null, wr.anchor, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.0f, 0.6f + 0.15f * s.lit);
            }
            InscriptionService.sync(c.level, n.pos, n.dir);
            return false;
        }
        for (int w = 0; w < writs; w++) {
            if (s.gutter[w] >= 0 && (now > s.until[w] || !stillGutters(ins, w))) {
                miss(c.level, n, w);
                return false;
            }
        }
        boolean changed = false, guttering = false;
        for (int w = 0; w < writs; w++) guttering |= s.gutter[w] >= 0;
        if (!guttering && s.waited++ % READY_EVERY == 0) ready(c.level, ins);
        for (ServerPlayer p : c.level.players()) {
            // Only the carver's side tends the rite: a stranger walking past sets nothing off.
            if (p.isSpectator() || !WorksAllies.ally(c.level.getServer(), ins.owner, p)) continue;
            int best = -1;
            double bestD = REACH * REACH;
            for (int w = 0; w < writs; w++) {
                Writ wr = WritService.writ(ins, w);
                if (s.held[w] || wr == null) continue;
                double d = p.distanceToSqr(Vec3.atCenterOf(wr.anchor));
                if (d < bestD) {
                    bestD = d;
                    best = w;
                }
            }
            // P14b: a word gutters only for a tender: an ally near the folio with its Writ page open, not anyone walking by.
            if (best >= 0 && s.gutter[best] < 0 && tending(c.level, p, n, best)) changed |= gutter(c.level, ins, best, now);
        }
        if (changed) InscriptionService.sync(c.level, n.pos, n.dir);
        for (boolean h : s.held) if (!h) return false;
        return true;
    }

    /** Whether {@code p} has writ {@code w}'s Writ page open (a face of that folio's wall, of this work). */
    private static boolean tending(ServerLevel level, ServerPlayer p, WorksRuntime.Node n, int w) {
        Object[] face = InscriptionService.face(level, com.jams.relicforge.panel.Panels.watching(p));
        if (face == null) return false;
        WritService.Found f = WritService.find(level, (BlockPos) face[0], (net.minecraft.core.Direction) face[1]);
        return f != null && f.keyPos().equals(n.pos) && f.keyFace() == n.dir && f.which() == w;
    }

    /** P14b: the rite is ready and waiting for a tender: each folio not yet held glows and hums, steadily. */
    private static void ready(ServerLevel level, Inscription ins) {
        State s = ins.module.rite;
        for (int w = 0; w < s.held.length; w++) {
            Writ wr = WritService.writ(ins, w);
            if (s.held[w] || wr == null) continue;
            Vec3 c = Vec3.atCenterOf(wr.anchor).relative(wr.side, 0.55);
            level.sendParticles(ParticleTypes.ENCHANT, c.x, c.y, c.z, 10, 0.8, 0.8, 0.8, 0.15);
            level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 2, 0.6, 0.6, 0.6, 0.0);
            level.playSound(null, wr.anchor, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.7f, 0.8f);
        }
    }

    /** A word of writ {@code w} starts to gutter: a chamber with a word cut in it, at random. */
    private static boolean gutter(ServerLevel level, Inscription ins, int w, long now) {
        State s = ins.module.rite;
        if (lang(ins)) {
            // A writ-language writ: one of the words cut on that wall gutters.
            Writ wr = WritService.writ(ins, w);
            var kind = com.jams.relicforge.core.rune.works.Works.module(ins.compiled().program());
            java.util.List<Long> words = new java.util.ArrayList<>();
            WritService.glyphs(wr, kind).forEach((k, g) -> {
                if (g.op() == com.jams.relicforge.core.rune.works.Glyph.Op.WORD) words.add(k);
            });
            if (words.isEmpty()) return false;
            s.gutter[w] = 0;
            s.cell[w] = words.get(level.random.nextInt(words.size()));
        } else {
            Writs.Reading r = WritService.reading(ins, w);
            java.util.List<Integer> chambers = new java.util.ArrayList<>();
            for (int k = 0; k < r.words().size(); k++) if (r.chamber(k) >= 0) chambers.add(k);
            if (chambers.isEmpty()) return false;
            s.gutter[w] = chambers.get(level.random.nextInt(chambers.size()));
        }
        s.until[w] = now + GUTTER_TICKS;
        BlockPos at = WritService.writ(ins, w).anchor;
        level.playSound(null, at, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 1.4f, 0.6f);
        level.playSound(null, at, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.5f, 1.6f);
        return true;
    }

    /** A line retraced on writ {@code f.which()}'s page while a word of it gutters: the right word holds it, any other loses it. */
    static void retrace(ServerPlayer player, ServerLevel level, WritService.Found f, Stroke drawn) {
        Inscription ins = f.ins();
        ModuleState m = ins.module;
        int w = f.which();
        if (m == null || m.rite == null || drawn == null || w >= m.rite.gutter.length || m.rite.gutter[w] < 0) return;
        if (!WorksAllies.ally(level.getServer(), ins.owner, player)) {
            com.jams.relicforge.juice.Juice.sound(player, "refuse", 1f, 1f);
            return;
        }
        int k = m.rite.gutter[w];
        Writs.Reading r = WritService.reading(ins, w);
        String want = k < r.words().size() ? r.words().get(k) : null;
        String said = drawn.problem() == null ? RelicContent.writs().word(drawn, RelicContent.runes()) : null;
        if (want == null || !want.equals(said)) {
            miss(level, null, w, ins, f.keyPos(), f.keyFace());
            return;
        }
        held(level, f);
    }

    /**
     * A glyph drawn again in a writ-language writ's guttering cell ({@code key}): the same word holds the wall, any other
     * (or none) loses it.
     */
    static void retraceLang(ServerPlayer player, ServerLevel level, WritService.Found f, long key, Stroke drawn) {
        Inscription ins = f.ins();
        ModuleState m = ins.module;
        int w = f.which();
        Long at = gutterCell(ins, w);
        Writ wr = WritService.writ(ins, w);
        if (at == null || at != key || wr == null) return;
        if (!WorksAllies.ally(level.getServer(), ins.owner, player) || InscriptionService.heldAwl(player) == null) {
            com.jams.relicforge.juice.Juice.sound(player, "refuse", 1f, 1f);
            return;
        }
        var book = RelicContent.writs();
        var want = wr.cells.get(key) == null ? null : book.glyph(wr.cells.get(key), f.kind(), RelicContent.runes());
        var said = drawn == null || drawn.problem() != null || !com.jams.relicforge.core.rune.Slate.fits(drawn) ? null : book.glyph(drawn, f.kind(), RelicContent.runes());
        if (want == null || said == null || !want.word().equals(said.word())) {
            miss(level, null, w, ins, f.keyPos(), f.keyFace());
            return;
        }
        held(level, f);
    }

    /** Writ {@code f.which()}'s guttering word came back right: that wall holds. */
    private static void held(ServerLevel level, WritService.Found f) {
        Inscription ins = f.ins();
        ModuleState m = ins.module;
        int w = f.which();
        m.rite.held[w] = true;
        m.rite.gutter[w] = -1;
        BlockPos at = f.anchor();
        level.playSound(null, at, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.6f, 0.8f);
        level.playSound(null, at, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.6f, 1.4f);
        Vec3 c = Vec3.atCenterOf(at).relative(f.side(), 0.6);
        level.sendParticles(ParticleTypes.ENCHANT, c.x, c.y, c.z, 24, 0.6, 0.6, 0.6, 0.4);
        InscriptionService.sync(level, f.keyPos(), f.keyFace());
    }

    private static void miss(ServerLevel level, WorksRuntime.Node n, int w) {
        miss(level, n, w, n.ins, n.pos, n.dir);
    }

    /** Writ {@code w}'s guttering word is lost from the stone, a quarter of the wake charge leaks, the rite starts again. */
    private static void miss(ServerLevel level, WorksRuntime.Node n, int w, Inscription ins, BlockPos keyPos, net.minecraft.core.Direction keyFace) {
        int stroke = guttering(ins, w);
        Long cell = gutterCell(ins, w);
        Writ wr = WritService.writ(ins, w);
        boolean lost = false;
        if (wr != null && cell != null) lost = wr.cells.remove(cell) != null;
        else if (wr != null && stroke >= 0 && stroke < wr.strokes.size()) lost = wr.strokes.remove(stroke) != null;
        if (lost) {
            if (wr.empty()) WritService.drop(ins, wr);
            BlockPos at = wr.anchor;
            level.playSound(null, at, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1.2f, 0.5f);
            level.playSound(null, at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 0.7f);
            Vec3 c = Vec3.atCenterOf(at).relative(wr.side, 0.6);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 12, 0.5, 0.5, 0.5, 0.02);
        }
        var kind = com.jams.relicforge.core.rune.works.Works.module(ins.compiled().program());
        if (kind != null) ins.charge = Math.max(0, ins.charge - GrandRules.wake(kind) * LEAK);
        // P14b: folios already held keep holding; only the missed one starts over (cut the lost word again first).
        State s = ins.module.rite;
        if (s != null && w >= 0 && w < s.gutter.length) {
            s.gutter[w] = -1;
            s.held[w] = false;
            s.waited = 0;
        }
        ins.module.sinceShaped = WorksRules.RESHAPE_CYCLES;
        InscriptionData.get(level).setDirty();
        InscriptionService.sync(level, keyPos, keyFace);
    }

    /** The rite is done: the whole writ flares at every folio. */
    static void flare(ServerLevel level, Inscription ins) {
        for (int w = 0; w <= ins.folios.size(); w++) {
            Writ wr = WritService.writ(ins, w);
            if (wr == null) continue;
            Vec3 c = Vec3.atCenterOf(wr.anchor).relative(wr.side, 0.6);
            level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 30, 1.2, 1.2, 1.2, 0.05);
            level.playSound(null, wr.anchor, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.4f, 0.7f);
        }
        ins.module.rite = null;
    }
}
