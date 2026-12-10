package com.jams.relicforge.client.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.HitParts;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.GoreSetting;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.gore.GorePlans;
import com.jams.relicforge.gore.Limbs;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Gore on the client (step 3, first slice): keeps each creature's limb state as the server sends it, sprays its fluid
 * where a limb just got worse, lets a fresh wound drip for a while, and hides limbs that are gone (vanilla humanoids:
 * {@link GoreBodies}; Facsimiles: {@link #facsimileHidden}). Distance tiers (design "LODs"): sprays within
 * {@link #SPRAY_RANGE} blocks, drips within {@link #DRIP_RANGE}; missing limbs stay hidden at any distance.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientGore {
    private ClientGore() {}

    static final double SPRAY_RANGE = 40, DRIP_RANGE = 16;
    /** A fresh wound drips for this long, then it's clotted. */
    static final int DRIP_TICKS = 600;
    /** Creatures with a wound still dripping: entity id to the game tick it stops. */
    private static final Int2LongOpenHashMap DRIPPING = new Int2LongOpenHashMap();
    private static final RandomSource RANDOM = RandomSource.create();

    public static GoreSetting setting() {
        return ClientConfig.gore();
    }

    /** From the server: a creature's limb state; {@code fresh} when it just changed. */
    public static void accept(int entityId, long state, int fluidId, boolean fresh) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(entityId) instanceof LivingEntity e)) return;
        Limbs l = Limbs.get(e);
        if (l == null) return;
        long before = l.state();
        GoreFluid fluid = GoreFluid.of(fluidId);
        l.accept(state, fluid);
        Limbs r = GorePlans.resolve(e);
        if (r == null || !fresh || setting() == GoreSetting.OFF || fluid == GoreFluid.NONE) return;
        double dist = distance(e);
        if (dist > SPRAY_RANGE) return;
        BodyPlan plan = r.plan();
        BodyFrame frame = frame(e, plan);
        boolean bleeding = false;
        for (int i = 0; i < plan.size(); i++) {
            int was = LimbState.stage(before, i), now = LimbState.stage(state, i);
            if (now <= was) continue;
            spray(level, e, plan, frame, i, now, LimbState.family(state, i), LimbState.side(state, i), fluid, dist);
            if (now >= LimbState.BROKEN && LimbState.family(state, i).bleeds()) bleeding = true;
        }
        if (bleeding && fluid.drips() && setting() == GoreSetting.FULL) DRIPPING.put(entityId, level.getGameTime() + DRIP_TICKS);
    }

    static double distance(Entity e) {
        Camera cam = Minecraft.getInstance().gameRenderer.getMainCamera();
        return cam.getPosition().distanceTo(e.position());
    }

    static BodyFrame frame(LivingEntity e, BodyPlan plan) {
        double scale = e instanceof Facsimile f && f.body() != null ? f.body().scale() : e.getBbHeight() * 16 / Math.max(1, plan.height());
        return new BodyFrame(e.getX(), e.getY(), e.getZ(), e.yBodyRot, scale);
    }

    private static void spray(ClientLevel level, LivingEntity e, BodyPlan plan, BodyFrame frame, int limb, int stage,
                              WoundFamily family, int side, GoreFluid fluid, double dist) {
        if (!family.wounds()) return;
        BodyPlan.Limb l = plan.limb(limb);
        double[] c = l.centre();
        double[] w = frame.toWorld(c[0], c[1], c[2]);
        // Sprays away from the side it was struck on.
        double[] away = switch (side) {
            case LimbState.BACK -> frame.toWorld(c[0], c[1], c[2] - 8);
            case LimbState.LEFT -> frame.toWorld(c[0] + 8, c[1], c[2]);
            case LimbState.RIGHT -> frame.toWorld(c[0] - 8, c[1], c[2]);
            default -> frame.toWorld(c[0], c[1], c[2] + 8);
        };
        Vec3 dir = new Vec3(away[0] - w[0], 0, away[2] - w[2]).normalize();
        boolean dry = family == WoundFamily.BURN || family == WoundFamily.FREEZE || family == WoundFamily.SHOCK;
        double density = ClientConfig.vfxDensity() * (setting() == GoreSetting.REDUCED ? 0.35 : 1) * (dist > DRIP_RANGE ? 0.5 : 1);
        int n = (int) Math.round((stage == LimbState.GONE ? 18 : stage == LimbState.BROKEN ? 9 : 4) * density * (dry ? 0.4 : 1));
        int rgb = dry ? (family == WoundFamily.FREEZE ? 0xCFE8F2 : 0x2A2420) : fluid.rgb();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f),
                stage == LimbState.GONE ? 1.6f : 1.1f);
        double k = frame.scale() / 16;
        for (int i = 0; i < n; i++) {
            double s = 0.05 + RANDOM.nextDouble() * 0.25;
            level.addParticle(dust, w[0] + (RANDOM.nextDouble() - 0.5) * 4 * k, w[1] + (RANDOM.nextDouble() - 0.5) * 4 * k,
                    w[2] + (RANDOM.nextDouble() - 0.5) * 4 * k, dir.x * s, 0.05 + RANDOM.nextDouble() * 0.1, dir.z * s);
        }
        if (stage == LimbState.GONE || (stage == LimbState.BROKEN && !dry)) {
            // Bits of it: chunks that fly and fall.
            BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, chunk(dry && family == WoundFamily.BURN ? null : fluid, family));
            int m = (int) Math.round((stage == LimbState.GONE ? 10 : 3) * density);
            for (int i = 0; i < m; i++) {
                double s = 0.1 + RANDOM.nextDouble() * 0.2;
                level.addParticle(bits, w[0], w[1], w[2], dir.x * s + (RANDOM.nextDouble() - 0.5) * 0.15, 0.15 + RANDOM.nextDouble() * 0.15,
                        dir.z * s + (RANDOM.nextDouble() - 0.5) * 0.15);
            }
        }
    }

    /** A block whose break bits read as chunks of what the creature is made of. */
    static BlockState chunk(GoreFluid fluid, WoundFamily family) {
        if (family == WoundFamily.FREEZE) return Blocks.PACKED_ICE.defaultBlockState();
        if (fluid == null) return Blocks.BLACKSTONE.defaultBlockState();
        Block b = switch (fluid) {
            case RED -> Blocks.NETHER_WART_BLOCK;
            case ROT -> Blocks.MUD;
            case DUST -> Blocks.BONE_BLOCK;
            case FACSIMILE -> Blocks.MAGENTA_TERRACOTTA;
            case BLIGHT -> Blocks.MOSS_BLOCK;
            case ENDER -> Blocks.PURPLE_TERRACOTTA;
            case NETHER -> Blocks.ORANGE_TERRACOTTA;
            case BRINE -> Blocks.WARPED_WART_BLOCK;
            case NONE -> Blocks.IRON_BLOCK;
        };
        return b.defaultBlockState();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || DRIPPING.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            DRIPPING.clear();
            return;
        }
        long now = level.getGameTime();
        if (now % 4 != 0) return;
        boolean full = setting() == GoreSetting.FULL;
        var it = DRIPPING.int2LongEntrySet().fastIterator();
        while (it.hasNext()) {
            var en = it.next();
            Entity ent = level.getEntity(en.getIntKey());
            if (!full || en.getLongValue() < now || !(ent instanceof LivingEntity e) || !e.isAlive()) {
                it.remove();
                continue;
            }
            if (distance(e) > DRIP_RANGE) continue;
            Limbs l = Limbs.get(e);
            if (l == null || l.plan() == null) continue;
            drip(level, e, l);
        }
    }

    private static void drip(ClientLevel level, LivingEntity e, Limbs l) {
        BodyPlan plan = l.plan();
        BodyFrame frame = frame(e, plan);
        long state = l.state();
        BlockParticleOption drop = new BlockParticleOption(ParticleTypes.BLOCK, chunk(l.fluid(), WoundFamily.CUT));
        for (int i = 0; i < plan.size(); i++) {
            if (LimbState.stage(state, i) < LimbState.BROKEN || !LimbState.family(state, i).bleeds() || RANDOM.nextFloat() > 0.5f) continue;
            BodyPlan.Limb limb = plan.limb(i);
            // From the stump's end (the joint) when gone, else from the wound's middle.
            double[] c = limb.centre();
            double y = LimbState.stage(state, i) == LimbState.GONE ? limb.max()[1] - 1 : c[1];
            double[] w = frame.toWorld(c[0], y, c[2]);
            level.addParticle(drop, w[0], w[1], w[2], 0, -0.05, 0);
        }
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        DRIPPING.clear();
        BONE_SLOTS.clear();
    }

    // --- Facsimiles -------------------------------------------------------------------------------------

    private static final Map<BodyAssembly.Assembled, int[]> BONE_SLOTS = new IdentityHashMap<>();

    /**
     * The bones a Facsimile doesn't draw this frame: the Blight's (may be null) and every bone of a piece that's gone.
     * Returns {@code hidden} itself when nothing is gone.
     */
    public static boolean[] facsimileHidden(Facsimile f, BodyAssembly.Assembled body, boolean[] hidden) {
        Limbs l = Limbs.get(f);
        if (l == null || l.state() == 0 || body == null) return hidden;
        long state = l.state();
        boolean any = false;
        for (int i = 0; i < LimbState.MAX; i++) if (LimbState.stage(state, i) == LimbState.GONE) any = true;
        if (!any) return hidden;
        int[] slots = BONE_SLOTS.get(body);
        if (slots == null) {
            if (BONE_SLOTS.size() > 256) BONE_SLOTS.clear();
            slots = HitParts.boneSlots(body);
            BONE_SLOTS.put(body, slots);
        }
        boolean[] out = hidden == null ? new boolean[slots.length] : hidden.length >= slots.length ? hidden.clone() : java.util.Arrays.copyOf(hidden, slots.length);
        for (int b = 0; b < slots.length; b++) {
            if (slots[b] >= 0 && LimbState.stage(state, slots[b]) == LimbState.GONE) out[b] = true;
        }
        return out;
    }
}
