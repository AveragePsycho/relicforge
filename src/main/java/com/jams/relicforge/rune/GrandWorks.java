package com.jams.relicforge.rune;

import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.ui.panel.Txt;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.List;
import java.util.Map;

/**
 * The grand works in the Runeworks cycle (rf401, design automation/grand-runeworks-design.md): what every one of them
 * checks before it does its own work (the server lets it, its core is set, its frame is strong enough, it's been woken),
 * then each kind's own work. A grand keystone takes Mana like any module on a conduit network; waking it the first time
 * spends {@link GrandRules#wake} of it, once.
 */
final class GrandWorks {
    private GrandWorks() {}

    /** Every formed grand work this cycle, after Mana has moved. */
    static void cycle(WorksRuntime.Cycle c) {
        for (WorksRuntime.Node n : c.modules) {
            ModuleKind kind = n.kind();
            if (!kind.grand() || n.cracked) continue;
            ModuleState m = n.ins.module;
            if (m == null || m.shape == null || !m.shape.ok()) {
                idle(c, n);
                continue;
            }
            String why = ready(c, n);
            if (why != null) {
                m.status = why;
                idle(c, n);
                continue;
            }
            switch (kind) {
                case GATEHOUSE -> Gatehouses.run(c, n);
                case LODESTAR -> Lodestars.run(c, n);
                case ORRERY -> Orreries.run(c, n);
                case WELLSPRING -> Wellsprings.run(c, n);
                case REACTOR -> Reactors.run(c, n);
                case SPIRE -> Spires.run(c, n);
                case WARD -> Wards.run(c, n);
                case QUICKENING -> Quickening.run(c, n);
                case GARDEN -> Gardens.run(c, n);
                case DEMESNE -> Demesnes.run(c, n);
                case CHOIR -> Choirs.run(c, n);
                case BREACH -> BreachEngines.run(c, n);
                case APOTHEOSIS -> Apotheoses.run(c, n);
                case WITNESS -> Witnesses.run(c, n);
                default -> {}
            }
        }
    }

    private static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        switch (n.kind()) {
            case GATEHOUSE -> Gatehouses.idle(c, n);
            case LODESTAR -> Lodestars.idle(c, n);
            case ORRERY -> Orreries.idle(c, n);
            case WELLSPRING -> Wellsprings.idle(c, n);
            case REACTOR -> Reactors.idle(c, n);
            case SPIRE -> Spires.idle(c, n);
            case WARD -> Wards.idle(c, n);
            case QUICKENING -> Quickening.idle(c, n);
            case GARDEN -> {}
            case DEMESNE -> Demesnes.idle(c, n);
            case CHOIR -> Choirs.idle(c, n);
            case BREACH -> {}
            case APOTHEOSIS -> {}
            case WITNESS -> Witnesses.idle(c, n);
            default -> {}
        }
    }

    /** Why a formed grand work can't run yet (a status key), or null when it can. Wakes it when its charge is in. */
    /** A grand work's upkeep of {@code perSecond}, cut by the grade its writ's folios Feed it (GrandRules.fed). */
    static double upkeep(Inscription ins, double perSecond) {
        return perSecond * GrandRules.fed(ins.module == null ? 0 : ins.module.fedGrade);
    }

    private static String ready(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleKind kind = n.kind();
        ModuleState m = n.ins.module;
        if (!enabled(kind)) return "works.relicforge.status.grand_off";
        if (m.shape.tier() < GrandRules.minTier(kind)) {
            return GrandRules.minTier(kind) >= 2 ? "works.relicforge.status.grand_tier_resonant" : "works.relicforge.status.grand_tier";
        }
        if (GrandRules.coreRarity(kind) >= 0) {
            RelicGenome g = n.ins.focusGenome();
            if (g == null || g.rarity().ordinal() < GrandRules.coreRarity(kind)) return "works.relicforge.status.grand_core";
        }
        if (!m.awake) {
            double need = GrandRules.wake(kind);
            if (n.ins.charge < need) return "works.relicforge.status.grand_waking";
            // Grand writs: a work carved since they came in wakes only through its rite.
            if (n.ins.needsWrit && !GrandRite.cycle(c, n)) return "works.relicforge.status.grand_rite";
            if (n.ins.needsWrit) GrandRite.flare(c.level, n.ins);
            double before = n.ins.charge;
            n.ins.charge -= need;
            m.awake = true;
            c.data.setDirty();
            c.level.playSound(null, n.pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1f, 0.7f);
            WorksRuntime.syncCharge(c, n, before);
        }
        return null;
    }

    static boolean enabled(ModuleKind kind) {
        return switch (kind) {
            case GATEHOUSE -> com.jams.relicforge.config.ServerConfig.gatehouses();
            case LODESTAR -> com.jams.relicforge.config.ServerConfig.lodestarGates();
            case ORRERY -> com.jams.relicforge.config.ServerConfig.orreries();
            case WELLSPRING -> com.jams.relicforge.config.ServerConfig.wellsprings();
            case REACTOR -> com.jams.relicforge.config.ServerConfig.reactors();
            case SPIRE -> com.jams.relicforge.config.ServerConfig.stormspires();
            case WARD -> com.jams.relicforge.config.ServerConfig.wards();
            case QUICKENING -> com.jams.relicforge.config.ServerConfig.quickening();
            case GARDEN -> com.jams.relicforge.config.ServerConfig.lodeGardens();
            case DEMESNE -> com.jams.relicforge.config.ServerConfig.demesnes();
            case CHOIR -> com.jams.relicforge.config.ServerConfig.choirs();
            case BREACH -> com.jams.relicforge.config.ServerConfig.breachEngines();
            case APOTHEOSIS -> com.jams.relicforge.config.ServerConfig.apotheosisEngines();
            case WITNESS -> com.jams.relicforge.config.ServerConfig.witnessSpires();
            default -> true;
        };
    }

    /** The Works page's extra lines for a grand keystone: its wake, and its kind's own. */
    static void notes(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, net.minecraft.core.Direction face,
                      Inscription ins, ModuleKind kind, ModuleState m, List<Map<String, Object>> notes) {
        if (!m.awake) notes.add(Txt.of("works.relicforge.note.grand_wake", (double) Math.round(GrandRules.wake(kind))));
        // What its folios' condensed Mana leaves of the upkeep lines below.
        if (m.fedGrade > 0) notes.add(Txt.of("works.relicforge.note.grand_fed", String.format(java.util.Locale.ROOT, "%.1f", m.fedGrade),
                Math.round(100 * GrandRules.fed(m.fedGrade)) + "%"));
        int rarity = GrandRules.coreRarity(kind);
        if (rarity >= 0) notes.add(Txt.of("works.relicforge.note.grand_core." + kind.id));
        if (kind == ModuleKind.GATEHOUSE) Gatehouses.notes(level, pos, face, ins, m, notes);
        if (kind == ModuleKind.LODESTAR) {
            notes.add(Txt.of("works.relicforge.note.lode_core"));
            Lodestars.notes(level, pos, face, ins, m, notes);
        }
        if (kind == ModuleKind.ORRERY) {
            notes.add(Txt.of("works.relicforge.note.orrery_core"));
            Orreries.notes(level, pos, ins, m, notes);
        }
        if (kind == ModuleKind.WELLSPRING) {
            notes.add(Txt.of("works.relicforge.note.well_core"));
            Wellsprings.notes(level, pos, face, ins, m, notes);
        }
        if (kind == ModuleKind.REACTOR) {
            notes.add(Txt.of("works.relicforge.note.reactor_core"));
            Reactors.notes(level, ins, m, notes);
        }
        if (kind == ModuleKind.SPIRE) Spires.notes(level, ins, m, notes);
        if (kind == ModuleKind.WARD) Wards.notes(level, pos, face, ins, m, notes);
        if (kind == ModuleKind.QUICKENING) Quickening.notes(level, pos, ins, m, notes);
        if (kind == ModuleKind.GARDEN) Gardens.notes(level, pos, ins, m, notes);
        if (kind == ModuleKind.DEMESNE) Demesnes.notes(level, pos, ins, m, notes);
        if (kind == ModuleKind.CHOIR) Choirs.notes(level, pos, ins, m, notes);
        if (kind == ModuleKind.BREACH) BreachEngines.notes(level, pos, ins, m, notes);
        if (kind == ModuleKind.APOTHEOSIS) Apotheoses.notes(level, pos, face, ins, m, notes);
        if (kind == ModuleKind.WITNESS) Witnesses.notes(level, pos, ins, m, notes);
    }
}
