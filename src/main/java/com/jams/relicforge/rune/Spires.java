package com.jams.relicforge.rune;

import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksPanel;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.effect.SkyWorks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.block.Blocks;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Stormspire (grand works step 4, rf407; design automation/grand-runeworks-design.md 2.6): a column of frame blocks
 * 24 tall or more, its keystone at the foot, a lightning rod on top, a conduit carved every two blocks up it and its
 * network staked out to the ground at least 16 blocks off in each quarter round it. In a thunderstorm it draws a strike
 * every 20 to 40 seconds and banks {@link GrandRules#SPIRE_STRIKE} Mana; unstaked, a strike knocks its top off. Its
 * page calls a storm, clears the sky or turns the day to dawn or dusk, for Mana, under the same game rule and
 * cooldowns as relic sky powers (Overworld only). Its core is a Fabled storm relic (lightning or wind) set in the keystone.
 */
final class Spires {
    private Spires() {}

    /** Works setting: the game tick it draws its next strike, in a thunderstorm. */
    static final String NEXT = "next_strike";

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        String why = problem(c, n);
        if (why != null) {
            m.status = why;
            forget(c, n);
            return;
        }
        BlockPos rod = rod(n);
        boolean staked = stakes(c, n) >= GrandRules.SPIRE_STAKES;
        if (!c.level.isThundering() || !c.level.canSeeSky(rod.above())) {
            m.status = staked ? "works.relicforge.status.spire_waiting" : "works.relicforge.status.spire_unstaked";
            forget(c, n);
            return;
        }
        m.status = staked ? "works.relicforge.status.spire_storm" : "works.relicforge.status.spire_unstaked";
        long next = next(n.ins);
        if (next != 0 && c.now < next) return;
        n.ins.settings.put(NEXT, Long.toString(c.now + GrandRules.SPIRE_STRIKE_GAP + c.level.random.nextInt(GrandRules.SPIRE_STRIKE_GAP + 1)));
        c.data.setDirty();
        if (next == 0) return; // the storm's just come: the first strike waits its turn
        // Its stakes are only seen where the world ticks: with any of the ground round it asleep, no strike comes.
        if (!awake(c, n)) return;
        strike(c, n, rod, staked);
    }

    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        forget(c, n);
    }

    /** Drops its strike timer, so the next storm starts it afresh. */
    private static void forget(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        if (n.ins.settings.remove(NEXT) != null) c.data.setDirty();
    }

    /** Whether the ground its stakes stand on is all ticking. */
    private static boolean awake(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        int r = GrandRules.SPIRE_STAKE_OUT + 1;
        for (int dx = -r; dx <= r; dx += 2 * r) {
            for (int dz = -r; dz <= r; dz += 2 * r) if (!c.level.isPositionEntityTicking(n.pos.offset(dx, 0, dz))) return false;
        }
        return true;
    }

    /** Why it can't work (a status key), or null. */
    private static String problem(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        RelicGenome g = n.ins.focusGenome();
        if (g == null || !GrandRules.stormElement(g.elements())) return "works.relicforge.status.spire_core";
        if (!c.level.getBlockState(rod(n)).is(Blocks.LIGHTNING_ROD)) return "works.relicforge.status.spire_rod";
        if (climbing(c, n) < need(n)) return "works.relicforge.status.spire_conduits";
        return null;
    }

    /** Where its lightning rod stands: on top of the column. */
    private static BlockPos rod(WorksRuntime.Node n) {
        return n.pos.above(n.ins.module.shape.size());
    }

    private static long next(Inscription ins) {
        try {
            return Long.parseLong(ins.settings.getOrDefault(NEXT, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Conduit faces it needs up its column: one every two blocks. */
    private static int need(WorksRuntime.Node n) {
        return n.ins.module.shape.size() / 2;
    }

    /** Conduit faces carved on its column. */
    private static int climbing(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        int k = 0;
        for (Cell b : n.ins.module.shape.blocks()) {
            for (Side s : Side.values()) if (c.conduits.contains(b.face(s))) k++;
        }
        return k;
    }

    /** How many of the four quarters round it its conduit networks reach at least 16 blocks into. */
    private static int stakes(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        Set<Integer> quarters = new HashSet<>();
        for (Set<Cell.Face> net : c.nets.getOrDefault(n.ins, List.of())) {
            for (Cell.Face f : net) {
                int q = GrandRules.stakeQuarter(f.cell().x() - n.pos.getX(), f.cell().z() - n.pos.getZ());
                if (q >= 0) quarters.add(q);
            }
        }
        return quarters.size();
    }

    /** A strike comes down on its rod: Mana banked, or, unstaked, its top knocked off. */
    private static void strike(WorksRuntime.Cycle c, WorksRuntime.Node n, BlockPos rod, boolean staked) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(c.level);
        if (bolt != null) {
            bolt.moveTo(rod.getX() + 0.5, rod.getY() + 1, rod.getZ() + 0.5);
            bolt.setVisualOnly(true);
            c.level.addFreshEntity(bolt);
        }
        if (!staked) {
            for (int i = 0; i <= GrandRules.SPIRE_WRECK; i++) {
                // Carvings on the broken blocks come off with them (destroyBlock fires no break event).
                InscriptionService.lose(c.level, rod.below(i));
                c.level.destroyBlock(rod.below(i), true);
            }
            n.ins.module.shape = null;
            c.level.playSound(null, rod, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 2f, 0.8f);
            return;
        }
        double before = n.ins.charge;
        n.ins.charge = Math.min(WorksRuntime.cap(n.ins), n.ins.charge + GrandRules.SPIRE_STRIKE);
        WorksRuntime.syncCharge(c, n, before);
        n.ins.module.status = "works.relicforge.status.spire_caught";
    }

    // --- its page ------------------------------------------------------------------------------------------

    static boolean isSpire(Inscription ins) {
        return ins != null && ins.worksRole() == Works.Role.MODULE && Works.module(ins.compiled().program()) == ModuleKind.SPIRE;
    }

    /** A sky call from its page: pays its Mana and turns the sky, or says why not. */
    static void action(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, Inscription ins, String widget) {
        if (!isSpire(ins)) return;
        ModuleState m = ins.module;
        if (m == null || m.shape == null || !m.shape.ok() || !m.awake || !GrandWorks.enabled(ModuleKind.SPIRE)) {
            Gatehouses.tell(player, "message.relicforge.spire.not_ready");
            return;
        }
        RelicGenome g = ins.focusGenome();
        if (g == null || !GrandRules.stormElement(g.elements()) || g.rarity().ordinal() < GrandRules.coreRarity(ModuleKind.SPIRE)) {
            Gatehouses.tell(player, "works.relicforge.status.spire_core");
            return;
        }
        double cost = switch (widget) {
            case WorksPanel.STORM -> GrandRules.SPIRE_STORM;
            case WorksPanel.CLEAR -> GrandRules.SPIRE_CLEAR;
            case WorksPanel.DAWN, WorksPanel.DUSK -> GrandRules.SPIRE_DAY;
            default -> -1;
        };
        if (cost < 0) return;
        if (ins.charge < cost) {
            Gatehouses.tell(player, "message.relicforge.spire.no_mana", (double) Math.round(cost));
            return;
        }
        String why = switch (widget) {
            case WorksPanel.STORM -> SkyWorks.grandWeather(level, player, true, GrandRules.SPIRE_STORM_TICKS);
            case WorksPanel.CLEAR -> SkyWorks.grandWeather(level, player, false, GrandRules.SPIRE_CLEAR_TICKS);
            case WorksPanel.DAWN -> SkyWorks.grandTime(level, player, 23000);
            default -> SkyWorks.grandTime(level, player, 12500);
        };
        if (why != null) {
            player.displayClientMessage(Component.translatable("message.relicforge.sky." + why), true);
            return;
        }
        ins.charge -= cost;
        InscriptionData.get(level).setDirty();
        InscriptionService.sync(level, pos, face);
        level.playSound(null, pos.above(m.shape.size()), SoundEvents.TRIDENT_THUNDER, SoundSource.BLOCKS, 2f, 1f);
    }

    static void notes(ServerLevel level, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.spire_core"));
        if (m.shape == null || !m.shape.ok()) return;
        notes.add(Txt.of("works.relicforge.note.spire_height", (double) m.shape.size(), (double) (m.shape.size() / 2)));
        notes.add(Txt.of("works.relicforge.note.spire_strike", (double) Math.round(GrandRules.SPIRE_STRIKE)));
        notes.add(Txt.of("works.relicforge.note.spire_stakes", (double) GrandRules.SPIRE_STAKE_OUT));
    }
}
