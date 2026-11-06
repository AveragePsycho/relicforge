package com.jams.relicforge.withheld.rigging;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.RiggingRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.withheld.RiggingRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rigging in play (core.rite.RiggingRite, Withheld Index S1). A cast at a creature puts it on one of the bearer's lines
 * under the counterweight rule (RiggingRules#loadRises): what's light enough goes up and hangs until let go or the line
 * pays out; what's too heavy takes the bearer up instead. A cast at nothing drops a sandbag where they aim: it lands on
 * what's there and, for a while, weighs on the bearer's side of every line. A sneak-cast lets go of every line. At Mythic,
 * a sneak-cast with no lines up lifts the Flown Set: a block of ground hoisted on lines and dropped.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RiggingService {
    private RiggingService() {}

    /** How far a rigging cast reaches. */
    static final double REACH = 24;
    /** Sandbags down, by owner: where and until when. */
    private static final Map<UUID, List<long[]>> SANDBAGS = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
            if (RiggingRite.LET_GO.equals(action)) {
                if (RiggingFx.letGo(p.serverLevel(), p.getUUID()) > 0)
                    RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 1f, 0.6f);
                return Targeting.Hit.none();
            }
            if (RiggingRite.FLOWN_SET.equals(action)) {
                if (rite.flag("flown_set") && flownSet(ctx, p)) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/rigging_mythic");
                return Targeting.Hit.none();
            }
            LivingEntity aimed = aimed(p);
            if (aimed != null) {
                hoist(ctx, p, aimed, rite);
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/rigging");
                return Targeting.Hit.none();
            }
            Vec3 at = aimPoint(p);
            RiggingLooks.sandbag(ctx.withIntensity(ctx.intensity() * rite.num("share", 0.3) / 0.3), at, 2);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return RiggingRite.actions(aimed(player) != null, RiggingFx.linesOf(player.getUUID()) > 0, rite.flag("flown_set"));
        }

        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome,
                Rite rite, Map<String, String> view) {
            long now = player.level().getGameTime();
            List<com.jams.relicforge.core.withheld.WithheldPages.Hung> lines = new ArrayList<>();
            for (RiggingFx.Up u : RiggingFx.upOf(player.getUUID())) {
                LivingEntity l = u.load();
                int ground = l.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, l.getBlockX(), l.getBlockZ());
                lines.add(new com.jams.relicforge.core.withheld.WithheldPages.Hung(named(l), Math.max(0, l.getY() - ground),
                        (int) Math.max(0, (u.until() - now + 19) / 20), l.getUUID().toString()));
            }
            return com.jams.relicforge.core.withheld.WithheldPages.riggingPlot(lines, rite.integer("lines", 1), sandbags(player.getUUID(), now),
                    weight(player), rite.flag("flown_set"));
        }

        @Override
        public void apply(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome, Rite rite,
                com.jams.relicforge.core.ui.panel.PanelAction action, Map<String, String> view) {
            String w = action.widget();
            if (w.equals(com.jams.relicforge.core.withheld.WithheldPages.LET_GO)) RiggingFx.letGo(player.serverLevel(), player.getUUID());
            else if (w.startsWith(com.jams.relicforge.core.withheld.WithheldPages.CUT)) {
                try {
                    RiggingFx.cut(player.serverLevel(), player.getUUID(), UUID.fromString(w.substring(com.jams.relicforge.core.withheld.WithheldPages.CUT.length())));
                } catch (IllegalArgumentException ignored) {
                    // A stale press: that line is gone.
                }
            }
        }
    };

    /** A creature's name for a panel page: its own name if it has one (or is a player), else its kind's. */
    public static Map<String, Object> named(Entity e) {
        if (e instanceof Player || e.hasCustomName()) return com.jams.relicforge.core.ui.panel.Txt.lit(e.getName().getString());
        return com.jams.relicforge.core.ui.panel.Txt.of(e.getType().getDescriptionId());
    }

    // --- aiming ----------------------------------------------------------------------------------------------

    /** The creature {@code p} aims at within reach, or null (strangers aren't hoisted without a fight). */
    @Nullable
    public static LivingEntity aimedAt(ServerPlayer p) {
        return aimed(p);
    }

    @Nullable
    static LivingEntity aimed(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(REACH));
        BlockHitResult wall = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 stop = wall.getLocation();
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity raw : p.level().getEntities(p, new AABB(eye, stop).inflate(1), e -> e instanceof LivingEntity || e.isPickable())) {
            LivingEntity e = Targeting.living(raw);
            if (e == null || e == p || !e.isAlive() || e.isSpectator()) continue;
            if (e instanceof Player && !Allies.takesAlong(p, e) && !Allies.pvp(p, e)) continue;
            var hit = raw.getBoundingBox().inflate(0.3).clip(eye, stop);
            if (hit.isPresent() && hit.get().distanceToSqr(eye) < bestD) {
                bestD = hit.get().distanceToSqr(eye);
                best = e;
            }
        }
        return best;
    }

    /** Where {@code p}'s look lands (on a block, or at the end of reach). */
    static Vec3 aimPoint(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(REACH));
        BlockHitResult wall = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return wall.getType() == HitResult.Type.MISS ? end : wall.getLocation();
    }

    // --- the counterweight rule ------------------------------------------------------------------------------

    static double weight(LivingEntity e) {
        return RiggingRules.weight(e.getBbWidth(), e.getBbHeight(), e.getMaxHealth());
    }

    /** Sandbags of {@code owner} still down. */
    static int sandbags(UUID owner, long now) {
        List<long[]> bags = SANDBAGS.get(owner);
        if (bags == null) return 0;
        bags.removeIf(b -> b[1] < now);
        return bags.size();
    }

    /** A sandbag of {@code p}'s has landed at {@code at}. */
    public static void sandbagDown(ServerPlayer p, Vec3 at) {
        SANDBAGS.computeIfAbsent(p.getUUID(), k -> new ArrayList<>())
                .add(new long[]{BlockPos.containing(at).asLong(), p.level().getGameTime() + RiggingRules.SANDBAG_LIFE});
    }

    static void hoist(CastContext ctx, ServerPlayer p, LivingEntity load, Rite rite) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        int bags = sandbags(p.getUUID(), now);
        double hauler = weight(p), w = weight(load);
        boolean boss = EffectPrimitives.boss(load);
        int hold = (int) Math.round(rite.num("hold", 10) * 20);
        double height = rite.num("height", RiggingRules.HOIST_HEIGHT);
        // Its payloads land on it whichever way the line goes.
        EffectRunner.resolve(ctx, List.of(load), load.position(), false);
        if (!boss && RiggingRules.loadRises(hauler, w, bags)) {
            while (RiggingFx.linesOf(p.getUUID()) >= rite.integer("lines", 1)) RiggingFx.dropOldest(p.getUUID());
            RiggingFx.hang(level, load, height, hold, p.getUUID(), true);
            double sink = RiggingRules.sink(hauler, w, bags);
            if (sink > 0.2 && !p.onGround()) {
                p.setDeltaMovement(p.getDeltaMovement().add(0, -0.15 * sink, 0));
                p.hurtMarked = true;
            }
            return;
        }
        // Too heavy: the bearer is the one taken up, and lets down gently after.
        RiggingFx.hang(level, p, height, RiggingRules.HOIST_HANG, p.getUUID(), false);
        p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, RiggingRules.HOIST_HANG + 60, 0, false, false), p);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    // --- the Flown Set (Mythic) ------------------------------------------------------------------------------

    /**
     * A block of ground where {@code p} aims (three by three, two deep) is hoisted on lines to the loft's height,
     * hangs a moment and drops: its blocks land where they fall, and hurt what they land on.
     */
    static boolean flownSet(CastContext ctx, ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(REACH)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.BLOCK) return false;
        ServerLevel level = p.serverLevel();
        BlockPos c = hit.getBlockPos();
        List<FallingBlockEntity> lifted = new ArrayList<>();
        int h = RiggingRules.FLOWN_HALF;
        for (int dy = 0; dy < RiggingRules.FLOWN_DEPTH; dy++)
            for (int dx = -h; dx <= h; dx++)
                for (int dz = -h; dz <= h; dz++) {
                    BlockPos q = c.offset(dx, -dy, dz);
                    BlockState s = level.getBlockState(q);
                    if (s.isAir() || s.hasBlockEntity() || s.getDestroySpeed(level, q) < 0 || !s.getFluidState().isEmpty()) continue;
                    if (!level.getBlockState(q.above()).isAir() && dy == 0 && !s.isCollisionShapeFullBlock(level, q)) continue;
                    if (!Casters.mayEdit(ctx, q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState())) continue;
                    FallingBlockEntity f = FallingBlockEntity.fall(level, q, s);
                    f.setNoGravity(true);
                    f.setDeltaMovement(0, 0.5, 0);
                    f.dropItem = false;
                    lifted.add(f);
                }
        if (lifted.isEmpty()) return false;
        Vec3 top = RiggingFx.anchor(level, Vec3.atCenterOf(c));
        RiggingFx.rope(level, top, Vec3.atCenterOf(c).add(0, 1, 0));
        RelicSounds.play(level, c.getX(), c.getY(), c.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 2f, 0.4f);
        RelicSounds.play(level, c.getX(), c.getY(), c.getZ(), com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.PLAYERS, 1.5f, 0.5f);
        int rise = Math.max(2, (int) Math.round(Math.min(RiggingRules.FLOWN_LIFT, top.y - c.getY() - 3) / 0.5));
        RelicScheduler.later(rise, () -> {
            for (FallingBlockEntity f : lifted) if (!f.isRemoved()) f.setDeltaMovement(0, 0, 0);
        });
        RelicScheduler.later(rise + RiggingRules.FLOWN_HANG, () -> {
            for (FallingBlockEntity f : lifted) {
                if (f.isRemoved()) continue;
                f.setNoGravity(false);
                f.setHurtsEntities(2f, 40);
            }
            RelicSounds.play(level, c.getX(), c.getY() + 8, c.getZ(), SoundEvents.LEASH_KNOT_BREAK, SoundSource.PLAYERS, 2f, 0.5f);
        });
        return true;
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        SANDBAGS.clear();
    }
}
