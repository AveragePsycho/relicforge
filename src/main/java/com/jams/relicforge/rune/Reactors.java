package com.jams.relicforge.rune;

import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Kernel Reactor (grand works step 4, rf406; design automation/grand-runeworks-design.md 2.5): a cube shell of
 * Resonant frame round a Hegemon Kernel framed on a pedestal, its keystone in the middle of a side or the top and a
 * conduit carved in the middle of each of the other sides and the top. While the Kernel sits there it makes {@link GrandRules#REACTOR} Mana
 * a second and its pressure climbs a point a second; ice sent in through its Intakes takes it down. Past
 * {@link GrandRules#REACTOR_ALARM} it groans and makes more; at 100 it breaches (Jams, G6A): the shell cracks, a Hive
 * takes root nearby and the creatures round it catch the Blight. The Kernel is never lost. Take the Kernel off its
 * pedestal to stop it. Nether/End step 8 (design 4b.3): a Nether Star framed there instead burns at half a Kernel's
 * output and its pressure never climbs, so it never breaches.
 */
final class Reactors {
    private Reactors() {}

    /** Works setting: its pressure, 0 to 100. */
    static final String PRESSURE = "pressure";
    /** Works setting (P14b): seconds of running left on the ichor it last burned. */
    static final String ICHOR = "ichor";

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        double pressure = pressure(n.ins);
        double was = pressure;
        // Ice comes off whether it runs or not, so a stopped Reactor still cools.
        int[] have = ice(m);
        int pick = GrandRules.reactorPick(pressure, have);
        if (pick >= 0 && take(m, pick)) pressure = Math.max(0, pressure - GrandRules.reactorCooling(pick));
        String why = problem(c, n);
        // P14b: it burns Blight Ichor as it runs, one every REACTOR_ICHOR_SECONDS; with none fed in it stops.
        int fed = ichorLeft(n.ins);
        if (why == null && fed <= 0) {
            if (takeIchor(m)) {
                fed = GrandRules.REACTOR_ICHOR_SECONDS;
                c.level.playSound(null, WorksTerrain.pos(Shapes.reactorMiddle(m.shape)), SoundEvents.HONEY_DRINK, SoundSource.BLOCKS, 1.2f, 0.5f);
            } else {
                why = "works.relicforge.status.reactor_ichor";
            }
        }
        if (why != null) {
            m.status = why;
        } else {
            fed -= WorksRules.CYCLE_TICKS / 20;
            n.ins.settings.put(ICHOR, Integer.toString(Math.max(0, fed)));
            c.data.setDirty();
            double before = n.ins.charge;
            boolean star = fuel(c.level, n.ins.module.shape) == STAR;
            double output = GrandRules.reactorOutput(pressure) * (star ? GrandRules.REACTOR_STAR : 1);
            n.ins.charge = Math.min(WorksRuntime.cap(n.ins), n.ins.charge + output * (WorksRules.CYCLE_TICKS / 20.0));
            if (n.ins.charge != before) WorksRuntime.syncCharge(c, n, before);
            if (!star) pressure += GrandRules.REACTOR_RISE * (WorksRules.CYCLE_TICKS / 20.0);
            m.status = pressure >= GrandRules.REACTOR_ALARM ? "works.relicforge.status.reactor_hot" : "works.relicforge.status.reactor_running";
            show(c, n, pressure);
        }
        if (pressure >= GrandRules.REACTOR_BREACH) {
            breach(c, n);
            pressure = 0;
        }
        if (pressure != was) {
            n.ins.settings.put(PRESSURE, Long.toString(Math.round(pressure * 10)));
            c.data.setDirty();
        }
    }

    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {}

    /** Why it isn't running (a status key), or null when it is. */
    private static String problem(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        Shapes.Shape s = n.ins.module.shape;
        if (fuel(c.level, s) == 0) return "works.relicforge.status.reactor_kernel";
        Cell.Face own = n.face;
        for (Cell.Face f : Shapes.reactorFaces(s)) if (!f.equals(own) && !c.conduits.contains(f)) return "works.relicforge.status.reactor_faces";
        return null;
    }

    /** Seconds of running left on its last ichor. */
    static int ichorLeft(Inscription ins) {
        try {
            return Integer.parseInt(ins.settings.getOrDefault(ICHOR, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static boolean takeIchor(ModuleState m) {
        for (int i = 0; i < m.in.size(); i++) {
            ItemStack s = m.in.get(i);
            if (!s.is(com.jams.relicforge.registry.ModItems.BLIGHT_ICHOR.get())) continue;
            s.shrink(1);
            if (s.isEmpty()) m.in.remove(i);
            return true;
        }
        return false;
    }

    /** Its pressure, 0 to 100. */
    static double pressure(Inscription ins) {
        try {
            return Long.parseLong(ins.settings.getOrDefault(PRESSURE, "0")) / 10.0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** What's framed on top of its pedestal: a Hegemon Kernel, a Nether Star, or 0 for nothing it burns. */
    static final int KERNEL = 1, STAR = 2;

    static int fuel(ServerLevel level, Shapes.Shape s) {
        BlockPos pedestal = WorksTerrain.pos(Shapes.reactorPedestal(s));
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(pedestal.above()))) {
            if (f.getDirection() != Direction.UP || !f.getPos().below().equals(pedestal)) continue;
            if (f.getItem().is(ModItems.HEGEMON_KERNEL.get())) return KERNEL;
            if (f.getItem().is(Items.NETHER_STAR)) return STAR;
        }
        return 0;
    }

    /** Whether a Hegemon Kernel is framed on top of its pedestal. */
    static boolean kernel(ServerLevel level, Shapes.Shape s) {
        return fuel(level, s) == KERNEL;
    }

    /** Ice waiting in it: plain, packed, blue. */
    private static int[] ice(ModuleState m) {
        int[] have = new int[3];
        for (ItemStack s : m.in) {
            int k = kind(s);
            if (k >= 0) have[k] += s.getCount();
        }
        return have;
    }

    private static int kind(ItemStack s) {
        return s.is(Items.ICE) ? 0 : s.is(Items.PACKED_ICE) ? 1 : s.is(Items.BLUE_ICE) ? 2 : -1;
    }

    private static boolean take(ModuleState m, int k) {
        for (int i = 0; i < m.in.size(); i++) {
            ItemStack s = m.in.get(i);
            if (kind(s) != k) continue;
            s.shrink(1);
            if (s.isEmpty()) m.in.remove(i);
            return true;
        }
        return false;
    }

    /** Its seams glow with its pressure; past the alarm it groans. */
    private static void show(WorksRuntime.Cycle c, WorksRuntime.Node n, double pressure) {
        Cell mid = Shapes.reactorMiddle(n.ins.module.shape);
        BlockPos p = WorksTerrain.pos(mid);
        double r = n.ins.module.shape.size() / 2.0 + 1;
        int sparks = (int) (pressure / 15);
        for (int i = 0; i < sparks; i++) {
            Direction d = Direction.getRandom(c.level.random);
            double x = p.getX() + 0.5 + d.getStepX() * (r + 0.55) + (d.getStepX() == 0 ? (c.level.random.nextDouble() - 0.5) * 2 * r : 0);
            double y = p.getY() + 0.5 + d.getStepY() * (r + 0.55) + (d.getStepY() == 0 ? (c.level.random.nextDouble() - 0.5) * 2 * r : 0);
            double z = p.getZ() + 0.5 + d.getStepZ() * (r + 0.55) + (d.getStepZ() == 0 ? (c.level.random.nextDouble() - 0.5) * 2 * r : 0);
            c.level.sendParticles(pressure >= GrandRules.REACTOR_ALARM ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.WITCH, x, y, z, 1, 0, 0, 0, 0.01);
        }
        if (pressure >= GrandRules.REACTOR_ALARM && n.ins.module.cycle % 4 == 0) {
            c.level.playSound(null, p, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 2f, 0.6f + (float) (pressure - GrandRules.REACTOR_ALARM) / 60f);
        }
    }

    /** The shell gives: blocks crack out of it, a Hive takes root nearby, and the creatures round it catch the Blight. */
    private static void breach(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ServerLevel level = c.level;
        Shapes.Shape s = n.ins.module.shape;
        BlockPos middle = WorksTerrain.pos(Shapes.reactorMiddle(s));
        Cell pedestal = Shapes.reactorPedestal(s);
        List<Cell> shell = new ArrayList<>();
        for (Cell b : s.blocks()) if (!b.equals(n.face.cell()) && !b.equals(pedestal)) shell.add(b);
        for (int i = 0; i < GrandRules.REACTOR_CRACKS && !shell.isEmpty(); i++) {
            BlockPos crack = WorksTerrain.pos(shell.remove(level.random.nextInt(shell.size())));
            InscriptionService.lose(level, crack);
            level.destroyBlock(crack, true);
        }
        n.ins.module.shape = null;
        level.playSound(null, middle, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 3f, 0.5f);
        level.playSound(null, middle, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 3f, 0.6f);
        level.sendParticles(ParticleTypes.SCULK_SOUL, middle.getX() + 0.5, middle.getY() + 0.5, middle.getZ() + 0.5, 40, 2, 2, 2, 0.05);
        if (Hives.mayRoot(level) && level.getGameRules().getBoolean(Hives.NATURAL)) {
            Hives.rootNear(level, middle, GrandRules.REACTOR_BREACH_RADIUS);
            double r = GrandRules.REACTOR_BREACH_RADIUS;
            for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(middle).inflate(r), m -> m.isAlive() && Blight.canTake(m) && Blight.get(m) == null)) {
                Blight.infect(mob, 0, Blight.aspectAt(mob));
            }
        }
        // No chat (audit P2): those near feel the ground shake, those farther hear a distant boom.
        com.jams.relicforge.archivist.inside.heart.HeartCues.shake(level, net.minecraft.world.phys.Vec3.atCenterOf(middle), 0.8f, 40);
        for (ServerPlayer p : level.players()) {
            double d2 = p.blockPosition().distSqr(middle);
            if (d2 >= 40 * 40 && d2 < 96 * 96) p.playNotifySound(SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 0.5f, 0.4f);
        }
    }

    // --- its page ------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.reactor_pressure", (double) Math.round(pressure(ins)), (double) Math.round(GrandRules.REACTOR_ALARM)));
        int[] have = ice(m);
        notes.add(Txt.of("works.relicforge.note.reactor_ice", (double) have[0], (double) have[1], (double) have[2]));
        notes.add(Txt.of("works.relicforge.note.reactor_output", (double) Math.round(GrandRules.REACTOR), (double) Math.round(GrandRules.REACTOR_HOT)));
        if (m.shape != null && m.shape.ok() && !kernel(level, m.shape)) notes.add(Txt.of("works.relicforge.note.reactor_stopped"));
    }
}
