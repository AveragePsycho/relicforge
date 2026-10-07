package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.SiegeEngineRite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.TerrainSpikes;
import com.jams.relicforge.entity.RelicProjectile;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Siege engine in play (rf127, core.rite.SiegeEngineRite). Cast at the ground: a ballista (or, for earth,
 * force, fire and ice relics, a trebuchet) of the relic's conjured blocks rises there, facing the way you look,
 * and stands for the rite's seconds (it melts like any conjured wall). Pressing the relic's cast within
 * {@link SiegeEngineRite#CREW_REACH} of it fires instead of raising another (so the set piece's long cooldown
 * doesn't apply to its shots, only its reload does), and anyone at all can sneak-use one of its blocks to fire it
 * where they look. A ballista looses a heavy bolt carrying the relic's payloads at {@code share}; a trebuchet
 * lobs a boulder of its element (the client draws its arc) that lands in a blast. One engine per caster.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SiegeEngine {
    private SiegeEngine() {}

    /** A boulder's blast radius; how far a trebuchet can reach; how far the cast that raises it can reach. */
    static final double BLAST = 3.5, THROW_RANGE = 64, RAISE_RANGE = 12;

    static final class Engine {
        final UUID owner;
        final CastContext ctx;
        final boolean trebuchet;
        final double share;
        final int reload;
        final long until;
        final Vec3 base, facing, muzzle;
        final List<BlockPos> blocks = new ArrayList<>();
        long nextShot;

        Engine(UUID owner, CastContext ctx, Rite rite, long until, Vec3 base, Vec3 facing) {
            this.owner = owner;
            this.ctx = ctx;
            this.trebuchet = rite.integer("kind", 0) == 1;
            this.share = rite.num("share", 2);
            this.reload = rite.integer("reload", 30);
            this.until = until;
            this.base = base;
            this.facing = facing;
            this.muzzle = trebuchet ? base.add(0, 4.6, 0).subtract(facing.scale(2)) : base.add(0, 2.5, 0).add(facing.scale(1.6));
        }
    }

    private static final Map<UUID, Engine> ENGINES = new HashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            raise(ctx.withIntensity(1.0), rite);
            return Targeting.Hit.none();
        }
    };

    /** The blocks of each engine, in (across, up, along) offsets from its base. */
    static final int[][] BALLISTA = {
            {0, 0, 0}, {0, 1, 0},                                   // the post
            {0, 2, -1}, {0, 2, 0}, {0, 2, 1},                       // the stock
            {-1, 2, 1}, {1, 2, 1}, {-2, 2, 0}, {2, 2, 0}};         // the bow
    static final int[][] TREBUCHET = {
            {-1, 0, -1}, {-1, 0, 1}, {1, 0, -1}, {1, 0, 1},         // the feet
            {-1, 1, 0}, {1, 1, 0}, {-1, 2, 0}, {1, 2, 0},           // the uprights
            {0, 2, 0},                                              // the axle
            {0, 1, 1},                                              // the counterweight
            {0, 3, -1}, {0, 4, -2}};                                // the throwing arm, cocked back

    private static void raise(CastContext ctx, Rite rite) {
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        if (!Casters.mayAlterTerrain(ctx)) {
            if (caster instanceof ServerPlayer p) CalamityService.bar(p, Component.translatable("message.relicforge.siege_engine.cannot"), ChatFormatting.GRAY);
            return;
        }
        Vec3 look = caster.getLookAngle();
        Vec3 end = Targeting.blockEnd(ctx, caster.getEyePosition(), look, RAISE_RANGE);
        // Snap to the nearest side so its blocks line up.
        Vec3 facing = Math.abs(look.x) > Math.abs(look.z) ? new Vec3(Math.signum(look.x), 0, 0) : new Vec3(0, 0, Math.signum(look.z) == 0 ? 1 : Math.signum(look.z));
        Vec3 across = new Vec3(-facing.z, 0, facing.x);
        BlockPos ground = TerrainSpikes.groundAt(level, BlockPos.containing(end.subtract(look.scale(0.3))));
        if (ground == null) ground = TerrainSpikes.groundAt(level, caster.blockPosition().offset((int) facing.x * 3, 0, (int) facing.z * 3));
        if (ground == null) {
            if (caster instanceof ServerPlayer p) CalamityService.bar(p, Component.translatable("message.relicforge.siege_engine.cannot"), ChatFormatting.GRAY);
            return;
        }
        Engine old = ENGINES.remove(caster.getUUID());
        if (old != null) dismantle(old);
        int ticks = rite.integer("seconds", 45) * 20;
        Vec3 base = Vec3.atBottomCenterOf(ground);
        Engine e = new Engine(caster.getUUID(), ctx, rite, level.getGameTime() + ticks, base, facing);
        String element = ctx.genome().elements().isEmpty() ? "" : ctx.genome().elements().get(0);
        BlockState state = (e.trebuchet ? ModBlocks.RELIC_RAMPART.get() : ModBlocks.RELIC_WALL.get()).defaultBlockState()
                .setValue(RelicSpikeBlock.ELEMENT, com.jams.relicforge.cast.ElementStyle.index(element))
                .setValue(RelicSpikeBlock.PERMANENT, false);
        for (int[] o : e.trebuchet ? TREBUCHET : BALLISTA) {
            BlockPos pos = BlockPos.containing(base.add(across.scale(o[0])).add(0, o[1] + 0.5, 0).add(facing.scale(o[2])));
            BlockState here = level.getBlockState(pos);
            if (!here.canBeReplaced() || !here.getFluidState().isEmpty()) continue;
            if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) continue;
            int delay = o[1] * 2 + Math.abs(o[0]);
            TerrainSpikes.conjureRising(ctx, pos, state, false, ticks + delay, new Vec3(0, -(o[1] + 1), 0), delay);
            e.blocks.add(pos.immutable());
        }
        if (e.blocks.isEmpty()) return;
        ENGINES.put(caster.getUUID(), e);
        Visuals.send(level, VfxPacket.Kind.SIEGE, ctx.genome(), base, facing, e.trebuchet ? 5 : 3, 3);
        RelicSounds.play(level, base.x, base.y, base.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 1.0f, 0.6f);
        RelicSounds.play(level, base.x, base.y, base.z, SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 1.2f, 0.5f, 6);
    }

    /** A cast press of a siege relic beside its engine: it fires. True if the press was this. */
    public static boolean press(ServerPlayer p, SpatialCore core, int slot) {
        RelicGenome g = core.genome(slot);
        if (g == null || !SiegeEngineRite.ID.equals(g.delivery())) return false;
        Engine e = live(p.getUUID());
        if (e == null || e.ctx.genome().seed() != g.seed() || e.ctx.level() != p.level()) return false;
        if (p.position().distanceTo(e.base) > SiegeEngineRite.CREW_REACH + 2.5) return false;
        fire(e, p);
        return true;
    }

    /** Anyone can crew one: sneak-use any of its blocks. */
    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (ENGINES.isEmpty() || event.getLevel().isClientSide() || !event.getEntity().isShiftKeyDown()) return;
        BlockPos pos = event.getPos();
        for (Engine e : List.copyOf(ENGINES.values())) {
            if (e.ctx.level() != event.getLevel() || !e.blocks.contains(pos)) continue;
            if (live(e.owner) != e) return;
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            fire(e, event.getEntity());
            return;
        }
    }

    /** The caster's engine while it stands (it's forgotten once its time is up or most of it has gone). */
    private static Engine live(UUID owner) {
        Engine e = ENGINES.get(owner);
        if (e == null) return null;
        ServerLevel level = e.ctx.level();
        int standing = 0;
        for (BlockPos b : e.blocks) if (level.getBlockState(b).getBlock() instanceof RelicSpikeBlock) standing++;
        if (level.getGameTime() >= e.until || standing * 2 < e.blocks.size()) {
            ENGINES.remove(owner);
            return null;
        }
        return e;
    }

    private static void fire(Engine e, Player crew) {
        ServerLevel level = e.ctx.level();
        long now = level.getGameTime();
        if (now < e.nextShot) {
            if (crew instanceof ServerPlayer sp) CalamityService.bar(sp, Component.translatable("message.relicforge.siege_engine.reloading"), ChatFormatting.GRAY);
            return;
        }
        e.nextShot = now + e.reload;
        Vec3 eye = crew.getEyePosition(), look = crew.getLookAngle();
        if (!e.trebuchet) {
            Vec3 aim = eye.add(look.scale(48));
            Vec3 dir = aim.subtract(e.muzzle).normalize();
            RelicProjectile bolt = RelicProjectile.launchArms(e.ctx, e.muzzle, dir, e.share, "");
            bolt.setDeltaMovement(bolt.getDeltaMovement().scale(1.35));
            Visuals.send(level, VfxPacket.Kind.SIEGE, e.ctx.genome(), e.muzzle, dir, 1, 0);
            RelicSounds.play(level, e.muzzle.x, e.muzzle.y, e.muzzle.z, SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 1.6f, 0.5f);
            RelicSounds.play(level, e.muzzle.x, e.muzzle.y, e.muzzle.z, SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 1.2f, 0.6f);
            return;
        }
        var hit = level.clip(new ClipContext(eye, eye.add(look.scale(THROW_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, crew));
        Vec3 target = hit.getLocation();
        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
            BlockPos g = TerrainSpikes.groundAt(level, BlockPos.containing(target.x, Math.min(target.y, e.base.y + 2), target.z));
            if (g != null) target = Vec3.atBottomCenterOf(g);
        }
        double dist = target.distanceTo(e.muzzle);
        int flight = (int) Math.max(16, Math.min(56, 14 + dist * 0.6));
        Vec3 landing = target;
        Visuals.send(level, VfxPacket.Kind.SIEGE, e.ctx.genome(), e.muzzle, landing, flight, 1);
        RelicSounds.play(level, e.base.x, e.base.y, e.base.z, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.PLAYERS, 1.6f, 0.4f);
        RelicSounds.play(level, e.base.x, e.base.y, e.base.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.4f, 0.5f);
        RelicScheduler.later(flight, () -> {
            for (LivingEntity v : Targeting.inArea(e.ctx, landing, BLAST)) {
                PayloadApplier.applyTo(e.ctx.withIntensity(e.share), v);
                Vec3 out = v.position().subtract(landing).multiply(1, 0, 1);
                if (out.lengthSqr() > 1e-4) out = out.normalize();
                v.setDeltaMovement(v.getDeltaMovement().add(out.scale(0.7)).add(0, 0.45, 0));
                v.hurtMarked = true;
            }
            Visuals.send(level, VfxPacket.Kind.SIEGE, e.ctx.genome(), landing, Vec3.ZERO, (float) BLAST, 2);
            RelicSounds.play(level, landing.x, landing.y, landing.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 2.0f, 0.6f);
        });
    }

    private static void dismantle(Engine e) {
        ServerLevel level = e.ctx.level();
        for (BlockPos b : e.blocks) {
            if (level.getBlockState(b).getBlock() instanceof RelicSpikeBlock) TerrainSpikes.melt(level, b);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ENGINES.clear();
    }
}
