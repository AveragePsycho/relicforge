package com.jams.relicforge.hemo;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.hemo.BloodType;
import com.jams.relicforge.core.hemo.HemoSpec;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Spilled blood (rf443): pools on the ground that a hemomancer's casts draw from and that they drink by standing in.
 * Blood is spilled where creatures bleed near a hemomancer, where a hemomancer pays in their own health, by the
 * {@code exsanguinate} payload and by kills. A pool keeps to the block it fell on, merges with one beside it (and
 * takes its colour from whichever blood is more), and dries up a minute after it was last fed. In memory only: a
 * restart dries everything. Drawn on the client as a standing liquid pool ({@code client.vfx.Liquids#pool}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BloodPools {
    private BloodPools() {}

    static final class Pool {
        final Vec3 at;
        double amount;
        BloodType type;
        long expires;

        Pool(Vec3 at, double amount, BloodType type, long expires) {
            this.at = at;
            this.amount = amount;
            this.type = type;
            this.expires = expires;
        }

        double radius() {
            return HemoSpec.poolRadius(amount);
        }
    }

    /** What a draw took and the blood most of it was. */
    public record Taken(double amount, BloodType main) {
        public static final Taken NONE = new Taken(0, BloodType.RED);
    }

    private static final int MAX_PER_LEVEL = 96;
    private static final double MERGE = 1.2;
    private static final Map<ResourceKey<Level>, List<Pool>> POOLS = new HashMap<>();

    /** Spills {@code amount} of {@code type} on the ground under {@code at} (nothing, over water or a drop too deep). */
    public static void spill(ServerLevel level, Vec3 at, double amount, BloodType type) {
        if (amount < 0.05) return;
        Vec3 ground = ground(level, at);
        if (ground == null) return;
        List<Pool> list = POOLS.computeIfAbsent(level.dimension(), k -> new ArrayList<>());
        long now = level.getGameTime();
        for (Pool p : list) {
            if (Math.abs(p.at.y - ground.y) < 0.6 && horizontal(p.at, ground) < MERGE * MERGE) {
                if (amount > p.amount) p.type = type;
                p.amount = Math.min(HemoSpec.POOL_MAX, p.amount + amount);
                p.expires = now + HemoSpec.POOL_TICKS;
                return; // the next refresh redraws it bigger
            }
        }
        if (list.size() >= MAX_PER_LEVEL) list.remove(0);
        Pool p = new Pool(ground, Math.min(HemoSpec.POOL_MAX, amount), type, now + HemoSpec.POOL_TICKS);
        list.add(p);
        show(level, p);
    }

    /** Blood lying within {@code reach} of {@code at}. */
    public static double available(ServerLevel level, Vec3 at, double reach) {
        double sum = 0;
        for (Pool p : near(level, at, reach)) sum += p.amount;
        return sum;
    }

    /** Takes up to {@code want} from the pools within {@code reach} of {@code at}, nearest first. */
    public static Taken draw(ServerLevel level, Vec3 at, double reach, double want) {
        List<Pool> near = near(level, at, reach);
        if (near.isEmpty() || want <= 0) return Taken.NONE;
        near.sort(Comparator.comparingDouble(p -> p.at.distanceToSqr(at)));
        double taken = 0, most = 0;
        BloodType main = BloodType.RED;
        for (Pool p : near) {
            if (want - taken <= 1e-9) break;
            double take = Math.min(p.amount, want - taken);
            p.amount -= take;
            taken += take;
            if (take > most) {
                most = take;
                main = p.type;
            }
            // The draw shows: a thread of blood from the pool up to the hand.
            Visuals.send(level, VfxPacket.Kind.TETHER, 0, 0, Hemomancy.DELIVERY, Hemomancy.BLOOD, p.at.add(0, 0.05, 0), at.add(0, 1.1, 0), 0, 0.4f);
            if (p.amount < 0.05) remove(level, p);
            else show(level, p);
        }
        return new Taken(taken, main);
    }

    /** The pool {@code at} stands in, or null. */
    @Nullable
    static Pool under(ServerLevel level, Vec3 at) {
        for (Pool p : POOLS.getOrDefault(level.dimension(), List.of())) {
            double r = p.radius() + 0.35;
            if (Math.abs(p.at.y - at.y) < 0.8 && horizontal(p.at, at) < r * r) return p;
        }
        return null;
    }

    /** Takes up to {@code amount} out of {@code p}. */
    static double sip(ServerLevel level, Pool p, double amount) {
        double take = Math.min(p.amount, Math.max(0, amount));
        p.amount -= take;
        if (p.amount < 0.05) remove(level, p);
        else show(level, p);
        return take;
    }

    /** Every pool within {@code radius} of {@code at} is swallowed up: how much blood they held. */
    static double swallow(ServerLevel level, Vec3 at, double radius) {
        double sum = 0;
        for (Pool p : near(level, at, radius)) {
            sum += p.amount;
            remove(level, p);
        }
        return sum;
    }

    private static List<Pool> near(ServerLevel level, Vec3 at, double reach) {
        List<Pool> out = new ArrayList<>();
        for (Pool p : POOLS.getOrDefault(level.dimension(), List.of())) {
            double r = reach + p.radius();
            if (p.at.distanceToSqr(at) < r * r) out.add(p);
        }
        return out;
    }

    private static void remove(ServerLevel level, Pool p) {
        List<Pool> list = POOLS.get(level.dimension());
        if (list != null) list.remove(p);
    }

    private static double horizontal(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return dx * dx + dz * dz;
    }

    /** The top of the first solid floor at or up to four blocks under {@code at}, or null (water, or nothing there). */
    @Nullable
    private static Vec3 ground(ServerLevel level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at.x, at.y + 0.2, at.z);
        for (int i = 0; i < 5; i++, pos = pos.below()) {
            if (!level.getFluidState(pos).isEmpty()) return null;
            BlockPos below = pos.below();
            BlockState floor = level.getBlockState(below);
            if (floor.isFaceSturdy(level, below, Direction.UP) && !level.getBlockState(pos).isCollisionShapeFullBlock(level, pos)) {
                return new Vec3(at.x, below.getY() + 1.0, at.z);
            }
        }
        return null;
    }

    /** Sends a pool to everyone near: the client holds it full for a second and a half. */
    private static void show(ServerLevel level, Pool p) {
        Visuals.send(level, VfxPacket.Kind.BLOOD_POOL, 0, 0, Hemomancy.DELIVERY, Hemomancy.BLOOD, p.at, p.at, (float) p.radius(),
                p.type.rgb());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || POOLS.isEmpty()) return;
        var server = event.getServer();
        long tick = server.getTickCount();
        if (tick % 20 != 0) return;
        for (Map.Entry<ResourceKey<Level>, List<Pool>> e : POOLS.entrySet()) {
            ServerLevel level = server.getLevel(e.getKey());
            if (level == null) continue;
            long now = level.getGameTime();
            e.getValue().removeIf(p -> now >= p.expires);
            for (Pool p : e.getValue()) show(level, p);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) POOLS.remove(level.dimension());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        POOLS.clear();
    }
}
