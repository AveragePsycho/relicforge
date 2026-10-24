package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Terrain;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.WritPanel;
import com.jams.relicforge.core.rune.works.Writs;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writs in the world (design automation/inscriptions/writs-design.md): a module carved since writs came in sleeps until
 * the writ cut across its wall reads whole. Its focus's element is only bent into it while the writ names it; every
 * blot in it costs its works a tenth more Mana. The writ is cut from a Writ page on any face of the wall.
 */
public final class WritService {
    private WritService() {}

    /** The problem a module waiting on its writ shows (works.relicforge.problem.writ). */
    public static final String PROBLEM = "writ";

    /**
     * The shape a module works with: its frame's, or (a module that needs a writ and hasn't a whole one) the "writ"
     * problem. Reads the writ again into {@code ins.module}.
     */
    static Shapes.Shape gate(ModuleKind kind, Inscription ins, Terrain t, Shapes.Shape formed) {
        ModuleState m = ins.module;
        m.formed = formed;
        if (!formed.ok() || kind.grand() || !ins.needsWrit) {
            m.reading = null;
            return formed;
        }
        m.reading = read(ins, kind, t, formed);
        return m.reading.whole() ? formed : new Shapes.Shape(kind, PROBLEM, Set.of(), Set.of(), 0, 0);
    }

    /** Its writ as it reads on its wall now. */
    static Writs.Reading read(Inscription ins, ModuleKind kind, Terrain t, Shapes.Shape formed) {
        if (ins.writ == null || ins.writ.strokes.isEmpty()) return Writs.Reading.NONE;
        Writs.Spec spec = Writs.Spec.of(kind, formed.tier(), element(ins), RelicContent.writs(), RelicContent.runes());
        return Writs.read(ins.writ.strokes, wall(ins.writ.cell(), ins.writ.side, t, formed), spec, RelicContent.writs(), RelicContent.runes());
    }

    /** The wall a writ anchored at {@code anchor} on side {@code side} is cut on, for a module of {@code formed}'s blocks. */
    static Set<WritLattice.Spot> wall(Cell anchor, Direction side, Terrain t, Shapes.Shape formed) {
        return WritLattice.wall(t, anchor, WorksTerrain.side(side), formed.blocks());
    }

    /** Its focus's element, or null. */
    static String element(Inscription ins) {
        var g = ins.focusGenome();
        return g == null || g.elements().isEmpty() ? null : g.elements().get(0);
    }

    /** Its Mana costs are multiplied by this: a tenth more for each blot in its writ. */
    static double blots(Inscription ins) {
        return ins.module == null || ins.module.reading == null ? 1 : ins.module.reading.cost();
    }

    /** Whether its writ's bent names another element than its focus's (the focus is then not bent in). */
    static boolean stale(Inscription ins) {
        return ins.module != null && ins.module.reading != null && ins.module.reading.stale();
    }

    /** How each line of its writ reads, for clients ("" for none). */
    static String marks(Inscription ins) {
        if (ins.writ == null) return "";
        byte[] m = ins.module == null || ins.module.reading == null ? null : ins.module.reading.marks();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < ins.writ.strokes.size(); i++) b.append(m != null && i < m.length ? m[i] : Writs.DARK);
        return b.toString();
    }

    /** The writ as clients draw it: anchor, side, its module's colour, how each line reads, the lines; "#" between (empty for none). */
    static String encoded(Inscription ins) {
        if (ins.writ == null || ins.writ.strokes.isEmpty()) return "";
        ModuleKind kind = ins.live() ? Works.module(ins.compiled().program()) : null;
        int colour = kind == null ? 0xE8C46A : com.jams.relicforge.core.rune.works.FrameGlyphs.colour(kind);
        return ins.writ.anchor.asLong() + "#" + ins.writ.side.get3DDataValue() + "#" + colour + "#" + marks(ins) + "#" + ins.writ.encoded();
    }

    // --- the page --------------------------------------------------------------------------------------

    /** The module whose writ a face holds, or could. */
    record Found(BlockPos keyPos, Direction keyFace, Inscription ins, ModuleKind kind, Shapes.Shape formed, BlockPos anchor, Direction side,
                 Set<WritLattice.Spot> wall) {}

    /**
     * The module a face is on the wall of: the one whose writ is cut across it, or one waiting on a writ that it belongs
     * to or touches. Null when none.
     */
    static Found find(ServerLevel level, BlockPos pos, Direction face) {
        InscriptionData data = InscriptionData.get(level);
        WorksTerrain t = new WorksTerrain(level);
        Found loose = null;
        for (InscriptionData.Face f : WorksRuntime.nearby(data, pos)) {
            Inscription ins = f.inscription();
            if (!ins.needsWrit || ins.worksRole() != Works.Role.MODULE) continue;
            ModuleKind kind = Works.module(ins.compiled().program());
            if (kind == null || kind.grand()) continue;
            Shapes.Shape formed = ins.module != null && ins.module.formed != null ? ins.module.formed
                    : Shapes.find(kind, t, WorksTerrain.cell(f.pos()), WorksTerrain.side(f.face()));
            if (!formed.ok()) continue;
            Writ w = ins.writ;
            if (w != null && !w.strokes.isEmpty()) {
                if (w.side != face) continue;
                Set<WritLattice.Spot> wall = wall(w.cell(), w.side, t, formed);
                WritLattice.Spot at = w.spot(pos);
                if (at != null && wall.contains(at)) return new Found(f.pos(), f.face(), ins, kind, formed, w.anchor, w.side, wall);
            } else if (loose == null) {
                Set<WritLattice.Spot> wall = wall(WorksTerrain.cell(pos), face, t, formed);
                if (!wall.isEmpty()) loose = new Found(f.pos(), f.face(), ins, kind, formed, pos, face, wall);
            }
        }
        return loose;
    }

    private static WritPanel.State state(ServerPlayer player, ServerLevel level, Found f) {
        List<Stroke> carved = f.ins().writ == null ? List.of() : f.ins().writ.strokes;
        Writs.Reading r = read(f.ins(), f.kind(), new WorksTerrain(level), f.formed());
        String block = String.valueOf(ForgeRegistries.BLOCKS.getKey(level.getBlockState(f.anchor()).getBlock()));
        byte[] marks = r.marks().length == carved.size() ? r.marks() : new byte[carved.size()];
        return new WritPanel.State(block, f.wall(), carved, marks, InscriptionService.heldAwl(player) != null,
                f.ins().owner.equals(player.getUUID()), r.whole(), r.blots());
    }

    static Page page(ServerPlayer player, ServerLevel level, Found f, Map<String, String> view) {
        return WritPanel.page(state(player, level, f), view);
    }

    static void apply(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, Found f, PanelAction action, Map<String, String> view) {
        WritPanel.Change c = WritPanel.apply(state(player, level, f), action, view);
        if (c == null) return;
        Inscription ins = f.ins();
        switch (c.what()) {
            case "crumble" -> {
                InscriptionService.bar(player, Component.translatable("message.relicforge.rune.crumble." + c.value()));
                level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.4f, 1.6f);
            }
            case WritPanel.CARVE -> {
                if (!ins.owner.equals(player.getUUID()) || InscriptionService.heldAwl(player) == null
                        || !InscriptionService.mayCarve(player, level, f.anchor()) || !InscriptionService.mayCarve(player, level, pos)) {
                    InscriptionService.bar(player, Component.translatable("message.relicforge.rune.not_here"));
                    return;
                }
                List<Stroke> draft = WritPanel.draft(view);
                if (ins.writ == null) ins.writ = new Writ(f.anchor(), f.side());
                ins.writ.strokes.addAll(draft);
                WritPanel.clearDraft(view);
                player.getMainHandItem().hurtAndBreak(draft.size(), player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
                level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1f, 0.7f);
                changed(level, f);
            }
            case WritPanel.SCRAPE -> {
                if (!ins.owner.equals(player.getUUID()) || ins.writ == null || ins.writ.strokes.isEmpty()
                        || !InscriptionService.mayCarve(player, level, pos)) return;
                ins.writ.strokes.remove(ins.writ.strokes.size() - 1);
                if (ins.writ.strokes.isEmpty()) ins.writ = null;
                level.playSound(null, pos, SoundEvents.GRAVEL_HIT, SoundSource.BLOCKS, 1f, 0.6f);
                changed(level, f);
            }
            default -> {
            }
        }
    }

    /** Its writ changed: the module reads it again next cycle, and clients redraw it. */
    private static void changed(ServerLevel level, Found f) {
        if (f.ins().module != null) f.ins().module.sinceShaped = WorksRules.RESHAPE_CYCLES;
        InscriptionData.get(level).setDirty();
        InscriptionService.sync(level, f.keyPos(), f.keyFace());
    }

    /** A block of a wall is gone: every line of a writ that ran over it goes too. */
    static void lose(ServerLevel level, BlockPos pos) {
        InscriptionData data = InscriptionData.get(level);
        Set<InscriptionData.Face> touched = new HashSet<>();
        for (InscriptionData.Face f : WorksRuntime.nearby(data, pos)) {
            Writ w = f.inscription().writ;
            if (w == null || !w.strokes.removeIf(s -> w.touches(pos, s))) continue;
            if (w.strokes.isEmpty()) f.inscription().writ = null;
            if (f.inscription().module != null) f.inscription().module.sinceShaped = WorksRules.RESHAPE_CYCLES;
            touched.add(f);
        }
        if (touched.isEmpty()) return;
        data.setDirty();
        for (InscriptionData.Face f : touched) InscriptionService.sync(level, f.pos(), f.face());
    }
}
