package com.jams.relicforge.rune;

import com.jams.relicforge.core.rank.EmpyreanArray;
import com.jams.relicforge.core.rank.EmpyreanArray.House;
import com.jams.relicforge.core.rank.Transcendence;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.item.BossKeepsakeItem;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.transcend.TranscendenceData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Map;

/**
 * A Witness Spire (Transcendent, design 3A/4A; core.rank.EmpyreanArray): a tall 3 by 3 frame column far out from an
 * Apotheosis Engine, standing for one great house by the trophy framed on its keystone. While formed and awake it banks
 * Mana from its keystone's charge into the overworld's record ({@link TranscendenceData}), up to
 * {@link Transcendence#SPIRE_MANA}, so its Engine can count it even with its chunk unloaded; and it takes one Tithe of its
 * house through its Intakes, kept for the rite. Its crown burns once it's full and tithed; something hostile crowding its
 * foot darkens it.
 */
final class Witnesses {
    private Witnesses() {}

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        ItemFrame frame = frameOn(c.level, n.pos, n.dir);
        House house = frame == null ? null : house(frame.getItem());
        TranscendenceData data = TranscendenceData.of(c.level.getServer());
        if (house == null) {
            TranscendenceData.Spire known = data.spireAt(c.level.dimension(), n.pos);
            if (known != null && known.house != null) {
                // Its trophy was taken down: it stands for nobody, and its Tithe is no longer anyone's.
                known.house = null;
                known.tithed = false;
                data.setDirty();
                mirror(c, n, known);
            }
            m.status = "works.relicforge.status.witness_core";
            return;
        }
        TranscendenceData.Spire s = data.spire(c.level.dimension(), n.pos);
        s.face = n.dir;
        if (s.house != house) {
            s.house = house;
            s.tithed = false;
        }
        s.owner = n.ins.owner;
        s.seen = c.now;

        if (!s.tithed && takeTithe(m, house)) {
            s.tithed = true;
            c.level.playSound(null, n.pos, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 1.2f, 0.6f);
            c.level.sendParticles(ParticleTypes.SOUL, n.pos.getX() + 0.5, n.pos.getY() + 1, n.pos.getZ() + 0.5, 20, 0.6, 0.6, 0.6, 0.02);
        }

        // Too near an Engine, it never wakes: its crown hums low and leans the way it wants to be moved (lore, not text).
        BlockPos engine = nearestEngine(c, n);
        if (engine != null && Math.hypot(engine.getX() - n.pos.getX(), engine.getZ() - n.pos.getZ()) < Transcendence.SPIRE_DISTANCE) {
            data.setDirty();
            mirror(c, n, s);
            m.status = "works.relicforge.status.witness_close";
            lean(c, n, engine);
            return;
        }

        double room = Transcendence.SPIRE_MANA - s.banked;
        if (room > 1e-6) {
            double take = Math.min(room, Math.min(n.ins.charge, EmpyreanArray.BANK_RATE * WorksRules.CYCLE_TICKS / 20.0));
            if (take > 1e-6) {
                double before = n.ins.charge;
                n.ins.charge -= take;
                WorksRuntime.syncCharge(c, n, before);
                s.banked += take;
            }
        }
        data.setDirty();
        mirror(c, n, s);

        boolean dark = dark(c.level, n.pos);
        s.darkUntil = dark ? c.now + 3L * WorksRules.CYCLE_TICKS : 0;
        int top = n.pos.getY() + m.shape.size();
        BlockPos mid = n.pos.relative(n.dir.getOpposite());
        boolean full = s.banked >= Transcendence.SPIRE_MANA - 1e-6;
        if (dark) {
            m.status = "works.relicforge.status.witness_dark";
            c.level.sendParticles(ParticleTypes.SMOKE, mid.getX() + 0.5, top + 0.5, mid.getZ() + 0.5, 6, 0.4, 0.3, 0.4, 0.01);
        } else if (!full) {
            m.status = n.ins.charge <= 1e-6 ? "works.relicforge.status.witness_starved" : "works.relicforge.status.witness_banking";
            // Light climbing the column as it fills.
            double up = Math.max(1, s.banked / Transcendence.SPIRE_MANA * m.shape.size());
            c.level.sendParticles(ParticleTypes.ENCHANT, mid.getX() + 0.5, n.pos.getY() + up, mid.getZ() + 0.5, 4, 0.8, 0.3, 0.8, 0.3);
        } else if (!s.tithed) {
            m.status = "works.relicforge.status.witness_tithe";
            c.level.sendParticles(ParticleTypes.END_ROD, mid.getX() + 0.5, top + 0.5, mid.getZ() + 0.5, 1, 0.2, 0.1, 0.2, 0.0);
        } else {
            m.status = "works.relicforge.status.witness_lit";
            c.level.sendParticles(ParticleTypes.END_ROD, mid.getX() + 0.5, top + 0.6, mid.getZ() + 0.5, 4, 0.3, 0.4, 0.3, 0.01);
            if (m.cycle % 6 == 0) c.level.playSound(null, new BlockPos(mid.getX(), top, mid.getZ()), SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 2f, 1.4f);
        }
    }

    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        // A broken or unpowered Spire keeps its bank: it's only forgotten when its keystone is gone (forgotten()).
    }

    /** Works setting: the nearest Apotheosis Engine's keystone (a packed position, or "" for none), and when last looked. */
    static final String ENGINE = "wit_engine", ENGINE_AT = "wit_engine_at";

    /** The nearest Apotheosis Engine keystone in its dimension within an Array's reach, looked for every 30 cycles. */
    private static BlockPos nearestEngine(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        long at = (long) com.jams.relicforge.core.rune.works.WorksPanel.number(n.ins.settings.get(ENGINE_AT), -1);
        long cycle = n.ins.module.cycle;
        if (at < 0 || cycle < at || cycle - at >= 30) {
            BlockPos best = null;
            double bd = EmpyreanArray.SPIRE_REACH;
            for (InscriptionData.Face f : c.data.all()) {
                Inscription o = f.inscription();
                if (o == null || o.worksRole() != Works.Role.MODULE || Works.module(o.compiled().program()) != ModuleKind.APOTHEOSIS) continue;
                double d = Math.hypot(f.pos().getX() - n.pos.getX(), f.pos().getZ() - n.pos.getZ());
                if (d < bd) {
                    bd = d;
                    best = f.pos();
                }
            }
            n.ins.settings.put(ENGINE, best == null ? "" : Long.toString(best.asLong()));
            n.ins.settings.put(ENGINE_AT, Long.toString(cycle));
            c.data.setDirty();
        }
        String e = n.ins.settings.getOrDefault(ENGINE, "");
        try {
            return e.isEmpty() ? null : BlockPos.of(Long.parseLong(e));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** A too-near Witness's crown: a low hum, and its light drifting out the way it should be moved, brighter the nearer right. */
    private static void lean(WorksRuntime.Cycle c, WorksRuntime.Node n, BlockPos engine) {
        BlockPos mid = n.pos.relative(n.dir.getOpposite());
        double dx = mid.getX() - engine.getX(), dz = mid.getZ() - engine.getZ(), d = Math.max(1, Math.hypot(dx, dz));
        double near = d / Transcendence.SPIRE_DISTANCE;
        int top = n.pos.getY() + n.ins.module.shape.size();
        int count = 1 + (int) (near * 5);
        for (int i = 0; i < count; i++) {
            double k = 0.5 + i * 0.6;
            c.level.sendParticles(ParticleTypes.END_ROD, mid.getX() + 0.5 + dx / d * k, top + 0.5 + i * 0.25, mid.getZ() + 0.5 + dz / d * k,
                    1, 0.05, 0.05, 0.05, 0.0);
        }
        if (n.ins.module.cycle % 5 == 0) c.level.playSound(null, n.pos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 1.5f, 0.5f);
    }

    /** The house a trophy framed on the keystone stands for, or null. */
    static House house(ItemStack s) {
        if (s.isEmpty()) return null;
        if (s.is(ModItems.NAME_BADGE.get())) return "abyss".equals(BossKeepsakeItem.level(s)) ? House.DEEP : House.STACKS;
        if (s.is(ModItems.LEVIATHAN_JAW.get())) return House.DEEP;
        if (s.is(ModItems.HEGEMON_KERNEL.get()) || s.is(ModItems.HEGEMON_KERNEL_SHARD.get())) return House.HIVE;
        if (s.is(ModItems.THRONE_SLIVER.get())) return House.ANNEX;
        return null;
    }

    /** Whether it takes {@code s} through its Intakes: a Tithe of its own house, while it has none (Kernel Shards up to five). */
    static boolean takes(ModuleState m, ItemStack s, House house, boolean tithed) {
        if (house == null || tithed || house(s) != house) return false;
        if (s.is(ModItems.HEGEMON_KERNEL_SHARD.get())) return m == null || ModuleState.countSame(m.in, s) < EmpyreanArray.SHARD_TITHE;
        return m == null || m.in.stream().noneMatch(x -> house(x) == house);
    }

    /** Works settings mirroring its record, for its Intakes between cycles: its house, and whether it's tithed. */
    static final String HOUSE = "wit_house", TITHED = "wit_tithed";

    static boolean takes(Inscription ins, ItemStack s) {
        return takes(ins.module, s, House.byId(ins.settings.getOrDefault(HOUSE, "")), "1".equals(ins.settings.get(TITHED)));
    }

    private static void mirror(WorksRuntime.Cycle c, WorksRuntime.Node n, TranscendenceData.Spire s) {
        String house = s.house == null ? "" : s.house.id(), tithed = s.tithed ? "1" : "0";
        if (house.equals(n.ins.settings.getOrDefault(HOUSE, "")) && tithed.equals(n.ins.settings.get(TITHED))) return;
        n.ins.settings.put(HOUSE, house);
        n.ins.settings.put(TITHED, tithed);
        c.data.setDirty();
    }

    /** One Tithe of {@code house} out of its buffer, if it holds one. */
    private static boolean takeTithe(ModuleState m, House house) {
        if (house == House.HIVE) {
            ItemStack shard = new ItemStack(ModItems.HEGEMON_KERNEL_SHARD.get());
            for (int i = 0; i < m.in.size(); i++) {
                ItemStack s = m.in.get(i);
                if (s.is(ModItems.HEGEMON_KERNEL.get())) {
                    s.shrink(1);
                    if (s.isEmpty()) m.in.remove(i);
                    return true;
                }
            }
            if (ModuleState.countSame(m.in, shard) < EmpyreanArray.SHARD_TITHE) return false;
            ModuleState.takeSame(m.in, shard, EmpyreanArray.SHARD_TITHE);
            return true;
        }
        for (int i = 0; i < m.in.size(); i++) {
            ItemStack s = m.in.get(i);
            if (house(s) != house) continue;
            s.shrink(1);
            if (s.isEmpty()) m.in.remove(i);
            return true;
        }
        return false;
    }

    /** It is dark while something hostile crowds its foot. */
    static boolean dark(ServerLevel level, BlockPos key) {
        AABB round = new AABB(key).inflate(EmpyreanArray.DARK_ACROSS, EmpyreanArray.DARK_UP, EmpyreanArray.DARK_ACROSS);
        return !level.getEntitiesOfClass(Mob.class, round, e -> e instanceof Enemy && e.isAlive()).isEmpty();
    }

    /** Whether the Spire on record is gone: its chunk is loaded and no Witness keystone is carved there any more. */
    static boolean gone(ServerLevel level, TranscendenceData.Spire s) {
        if (!level.isLoaded(s.pos)) return false;
        Inscription ins = InscriptionData.get(level).get(s.pos, s.face);
        return ins == null || ins.worksRole() != Works.Role.MODULE || Works.module(ins.compiled().program()) != ModuleKind.WITNESS;
    }

    private static ItemFrame frameOn(ServerLevel level, BlockPos block, Direction face) {
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(block).inflate(1))) {
            if (f.getDirection() == face && f.getPos().relative(face.getOpposite()).equals(block)) return f;
        }
        return null;
    }

    // --- its page ------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, BlockPos pos, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.witness_core"));
        notes.add(Txt.of("works.relicforge.note.witness_height", (double) m.shape.size(), (double) EmpyreanArray.WITNESS_MIN));
        TranscendenceData.Spire s = TranscendenceData.of(level.getServer()).spireAt(level.dimension(), pos);
        if (s == null || s.house == null) return;
        notes.add(Txt.of("works.relicforge.note.witness_house." + s.house.id()));
        notes.add(Txt.of("works.relicforge.note.witness_banked", (double) Math.round(s.banked), (double) Transcendence.SPIRE_MANA,
                (double) Math.round(100 * s.banked / Transcendence.SPIRE_MANA)));
        notes.add(Txt.of(s.tithed ? "works.relicforge.note.witness_tithed" : "works.relicforge.note.witness_untithed." + s.house.id()));
    }
}
