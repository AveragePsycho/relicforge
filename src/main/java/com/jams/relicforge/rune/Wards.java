package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.WorksPanel;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.entity.MimicFacsimile;
import com.jams.relicforge.item.BossKeepsakeItem;
import com.jams.relicforge.item.BossMaterialItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Aegis Ward (grand works step 5, rf408; design automation/grand-runeworks-design.md 2.7): a spire of frame blocks
 * at least 9 tall, its keystone at the foot and a Department Head's badge or a Fixtures material framed on the keystone
 * block, and out round it at the dome's radius (16 to 64, set on its page) a ring of pylons (one per 8 blocks of
 * radius, each a few frame blocks tall, at least 8 apart) joined to it by conduits. Its page switches its effects on:
 * Hush (no hostile spawns), Seal (the Blight can't turn creatures or root a Hive), Bulwark (blasts break no blocks),
 * Unmask (disguised mimics come out) and Calm (no lightning). Each costs a Mana a second per 8 blocks of radius; what
 * it turns aside costs more; when it can't pay it falls for a minute.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Wards {
    private Wards() {}

    /** Works setting: the game tick a fallen dome may rise again. */
    static final String FALLEN = "ward_fallen";

    /** A dome up this cycle: its middle, radius, effects, its keystone, and until when it holds without another cycle. */
    private record Dome(BlockPos centre, int radius, int effects, BlockPos key, Direction face, long until) {
        boolean covers(Vec3 p) {
            return p.distanceToSqr(Vec3.atCenterOf(centre)) <= (double) radius * radius;
        }
    }

    private static final Map<ResourceKey<Level>, Map<Long, Dome>> DOMES = new HashMap<>();

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        if (!cored(c.level, n.pos)) {
            down(c, n, "works.relicforge.status.ward_core");
            return;
        }
        long fallen = fallen(n.ins);
        if (fallen > c.now) {
            down(c, n, "works.relicforge.status.ward_fallen");
            return;
        }
        int r = radius(n.ins), effects = effects(n.ins);
        if (effects == 0) {
            down(c, n, "works.relicforge.status.ward_none");
            return;
        }
        if (pylons(c, n, r) < GrandRules.wardPylons(r)) {
            down(c, n, "works.relicforge.status.ward_pylons");
            return;
        }
        double cost = GrandWorks.upkeep(n.ins, GrandRules.wardUpkeep(effects, r)) * WorksRules.CYCLE_TICKS / 20.0;
        if (n.ins.charge < cost) {
            fall(c.level, n.ins);
            down(c, n, "works.relicforge.status.ward_fallen");
            return;
        }
        double before = n.ins.charge;
        n.ins.charge -= cost;
        WorksRuntime.syncCharge(c, n, before);
        BlockPos centre = n.pos.above(m.shape.size() / 2);
        DOMES.computeIfAbsent(c.level.dimension(), k -> new HashMap<>())
                .put(n.id, new Dome(centre, r, effects, n.pos, n.dir, c.now + 2L * WorksRules.CYCLE_TICKS));
        m.status = "works.relicforge.status.ward_up";
        if ((effects & GrandRules.UNMASK) != 0) unmask(c.level, centre, r);
        show(c.level, centre, r);
    }

    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        Map<Long, Dome> d = DOMES.get(c.level.dimension());
        if (d != null) d.remove(n.id);
    }

    private static void down(WorksRuntime.Cycle c, WorksRuntime.Node n, String why) {
        n.ins.module.status = why;
        idle(c, n);
    }

    /** Whether a Department Head's badge or a Fixtures material is framed on its keystone's block. */
    static boolean cored(ServerLevel level, BlockPos pos) {
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(pos).inflate(1))) {
            if (!f.getPos().relative(f.getDirection().getOpposite()).equals(pos)) continue;
            ItemStack s = f.getItem();
            if (s.getItem() instanceof BossKeepsakeItem || s.getItem() instanceof BossMaterialItem) return true;
        }
        return false;
    }

    static int radius(Inscription ins) {
        return GrandRules.wardRadius(WorksPanel.number(ins.settings.get(WorksPanel.WARD_RADIUS), GrandRules.WARD_MIN_R));
    }

    static int effects(Inscription ins) {
        int bits = 0;
        for (int i = 0; i < GrandRules.WARD_EFFECTS.size(); i++) {
            if ("true".equals(ins.settings.get(WorksPanel.WARD + GrandRules.WARD_EFFECTS.get(i)))) bits |= 1 << i;
        }
        return bits;
    }

    private static long fallen(Inscription ins) {
        return (long) WorksPanel.number(ins.settings.get(FALLEN), 0);
    }

    /** It can't pay: the dome falls for a minute. */
    private static void fall(ServerLevel level, Inscription ins) {
        ins.settings.put(FALLEN, Long.toString(level.getGameTime() + GrandRules.WARD_FALL_TICKS));
        InscriptionData.get(level).setDirty();
    }

    /**
     * Its pylons: frame blocks its conduit networks reach at the dome's radius (within {@link GrandRules#WARD_PYLON_SLACK}),
     * each with frame above or below it (a few tall), counted only {@link GrandRules#WARD_PYLON_APART} apart.
     */
    private static int pylons(WorksRuntime.Cycle c, WorksRuntime.Node n, int r) {
        List<Cell> found = new ArrayList<>();
        for (Set<Cell.Face> net : c.nets.getOrDefault(n.ins, List.of())) {
            for (Cell.Face f : net) {
                Cell b = f.cell();
                double d = Math.hypot(b.x() - n.pos.getX(), b.z() - n.pos.getZ());
                if (Math.abs(d - r) > GrandRules.WARD_PYLON_SLACK || !c.terrain.frame(b)) continue;
                int tall = 1;
                for (int y = 1; y <= 2; y++) {
                    if (c.terrain.frame(new Cell(b.x(), b.y() + y, b.z()))) tall++;
                    if (c.terrain.frame(new Cell(b.x(), b.y() - y, b.z()))) tall++;
                }
                if (tall < 3) continue;
                boolean apart = true;
                for (Cell o : found) {
                    if (Math.hypot(o.x() - b.x(), o.z() - b.z()) < GrandRules.WARD_PYLON_APART) {
                        apart = false;
                        break;
                    }
                }
                if (apart) found.add(b);
            }
        }
        return found.size();
    }

    private static void unmask(ServerLevel level, BlockPos centre, int r) {
        for (MimicFacsimile m : level.getEntitiesOfClass(MimicFacsimile.class, new AABB(centre).inflate(r), MimicFacsimile::shownDisguise)) {
            if (m.position().distanceToSqr(Vec3.atCenterOf(centre)) <= (double) r * r) m.unmask();
        }
    }

    /** A faint shimmer on the dome near each player round it. */
    private static void show(ServerLevel level, BlockPos centre, int r) {
        Vec3 mid = Vec3.atCenterOf(centre);
        for (ServerPlayer p : level.players()) {
            Vec3 to = p.position().subtract(mid);
            double d = to.length();
            if (d < r - 20 || d > r + 20) continue;
            for (int i = 0; i < 6; i++) {
                Vec3 dir = to.add((level.random.nextDouble() - 0.5) * 24, (level.random.nextDouble() - 0.5) * 16, (level.random.nextDouble() - 0.5) * 24).normalize();
                if (dir.y < 0) continue;
                Vec3 at = mid.add(dir.scale(r));
                level.sendParticles(p, ParticleTypes.END_ROD, false, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
        }
    }

    // --- what the domes do -------------------------------------------------------------------------------

    /** The dome over {@code p} with {@code effect}, or null. */
    private static Dome over(ServerLevel level, Vec3 p, int effect) {
        Map<Long, Dome> all = DOMES.get(level.dimension());
        if (all == null || all.isEmpty()) return null;
        long now = level.getGameTime();
        for (Dome d : all.values()) if (d.until >= now && (d.effects & effect) != 0 && d.covers(p)) return d;
        return null;
    }

    /** Whether a Ward seals {@code pos} against a Blight wound; one that does pays for turning it aside. */
    public static boolean sealed(ServerLevel level, BlockPos pos) {
        Dome d = over(level, Vec3.atCenterOf(pos), GrandRules.SEAL);
        if (d == null) return false;
        strain(level, d, GrandRules.WARD_BLIGHT);
        return true;
    }

    /** Whether a Ward over {@code pos} keeps the Blight from rooting (no cost: nothing was there to turn). */
    public static boolean sealedQuietly(ServerLevel level, BlockPos pos) {
        return over(level, Vec3.atCenterOf(pos), GrandRules.SEAL) != null;
    }

    /** Something forced against the dome: its keystone pays, and falls if it can't. */
    private static void strain(ServerLevel level, Dome d, double cost) {
        Inscription ins = InscriptionData.get(level).get(d.key, d.face);
        if (ins == null) return;
        ins.charge = Math.max(0, ins.charge - cost);
        InscriptionData.get(level).setDirty();
        if (ins.charge <= 0) {
            fall(level, ins);
            Map<Long, Dome> all = DOMES.get(level.dimension());
            if (all != null) all.values().remove(d);
            level.playSound(null, d.centre, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 2f, 0.6f);
        }
    }

    @SubscribeEvent
    public static void onSpawn(MobSpawnEvent.FinalizeSpawn event) {
        MobSpawnType why = event.getSpawnType();
        if (why != MobSpawnType.NATURAL && why != MobSpawnType.PATROL) return;
        if (!(event.getEntity() instanceof Enemy)) return;
        ServerLevel level = event.getLevel().getLevel();
        if (over(level, new Vec3(event.getX(), event.getY(), event.getZ()), GrandRules.HUSH) != null) event.setSpawnCancelled(true);
    }

    /** Bulwark: blasts inside break nothing there (before carvings on those blocks are lost to it). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onExplode(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Map<Long, Dome> all = DOMES.get(level.dimension());
        if (all == null || all.isEmpty()) return;
        Dome[] hit = new Dome[1];
        event.getAffectedBlocks().removeIf(pos -> {
            Dome d = over(level, Vec3.atCenterOf(pos), GrandRules.BULWARK);
            if (d != null) hit[0] = d;
            return d != null;
        });
        if (hit[0] != null) strain(level, hit[0], GrandRules.WARD_BLAST);
    }

    /** Calm: no lightning comes down inside (a bolt nobody called). */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof LightningBolt bolt) || bolt.getCause() != null || !(event.getLevel() instanceof ServerLevel level)) return;
        if (over(level, bolt.position(), GrandRules.CALM) != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        DOMES.clear();
    }

    // --- its page ------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, BlockPos pos, Direction face, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.ward_core"));
        int r = radius(ins);
        notes.add(Txt.of("works.relicforge.note.ward_pylons", (double) r, (double) GrandRules.wardPylons(r)));
        notes.add(Txt.of("works.relicforge.note.ward_upkeep", GrandRules.wardUpkeep(effects(ins), r)));
        long fallen = fallen(ins);
        if (fallen > level.getGameTime()) notes.add(Txt.of("works.relicforge.note.ward_fallen", (double) ((fallen - level.getGameTime()) / 20)));
    }
}
