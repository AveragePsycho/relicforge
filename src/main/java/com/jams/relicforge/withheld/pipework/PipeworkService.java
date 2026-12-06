package com.jams.relicforge.withheld.pipework;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.PipeworkRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.withheld.PipeworkRules;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.plenum.PlenumRegistry;
import com.jams.relicforge.rite.RiteHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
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
 * Pipework in play (core.rite.PipeworkRite, Withheld Index S3). Each bearer has one run: casts at blocks lay its joints
 * (mainsteel bars between brass collars), the first the inlet, the last the outlet (and from Fabled a tee at every fourth
 * joint). A cast into the inlet feeds the run: the relic's payloads spray out at every outlet, as hard as the pressure
 * the capped run has built. Fed standing at the inlet (Fabled), the bearer rides the run out of its last outlet. A
 * sneak-cast opens the valve: steam scalds along the whole run. A Mythic inlet laid by a Plenum Main taps it. A run
 * nobody feeds for five minutes comes down.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PipeworkService {
    private PipeworkService() {}

    /** How near the look must pass to the inlet to feed it. */
    static final double INLET = 1.5;

    /** A bearer's run: its joints, its props, when it was last fed (or capped), whether it taps a Main. */
    static final class Run {
        final ServerLevel level;
        final List<Vec3> joints = new ArrayList<>();
        final List<Entity> props = new ArrayList<>();
        long capped, touched;
        boolean tapped;

        Run(ServerLevel level, long now) {
            this.level = level;
            this.capped = now;
            this.touched = now;
        }

        boolean laid() {
            return joints.size() >= 2;
        }

        void clear() {
            for (Entity e : props) Props.remove(e);
            props.clear();
            joints.clear();
        }
    }

    private static final Map<UUID, Run> RUNS = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
            Run run = run(p);
            if (PipeworkRite.VALVE.equals(action)) {
                if (run != null && run.laid()) valve(ctx, p, run, rite);
                return Targeting.Hit.none();
            }
            if (PipeworkRite.FEED.equals(action) && run != null && run.laid()) {
                feed(ctx, p, run, rite);
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/pipework");
                if (run.tapped) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/pipework_mythic");
                return Targeting.Hit.none();
            }
            Vec3 at = layPoint(p);
            if (at != null) lay(p, at, rite);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            Run run = run(player);
            boolean laid = run != null && run.laid();
            boolean room = run == null || run.joints.size() < rite.integer("joints", 6);
            return PipeworkRite.actions(laid && atInlet(player, run), room && layPoint(player) != null, laid);
        }

        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome,
                Rite rite, Map<String, String> view) {
            Run run = run(player);
            List<double[]> joints = new ArrayList<>();
            double pressure = 1, max = PipeworkRules.maxPressure(false);
            boolean tapped = false;
            if (run != null) {
                for (Vec3 j : run.joints) joints.add(new double[] {j.x, j.y, j.z});
                tapped = run.tapped;
                max = PipeworkRules.maxPressure(tapped);
                pressure = PipeworkRules.pressure(run.level.getGameTime() - run.capped, max, tapped);
            }
            return com.jams.relicforge.core.withheld.WithheldPages.pipePlan(joints, rite.integer("joints", 6), rite.flag("tees"), pressure, max, tapped);
        }

        @Override
        public void apply(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome, Rite rite,
                com.jams.relicforge.core.ui.panel.PanelAction action, Map<String, String> view) {
            if (!action.widget().equals(com.jams.relicforge.core.withheld.WithheldPages.TAKE_DOWN)) return;
            Run r = RUNS.remove(player.getUUID());
            if (r == null) return;
            r.clear();
            RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.4f, 0.6f);
        }
    };

    @Nullable
    static Run run(ServerPlayer p) {
        Run r = RUNS.get(p.getUUID());
        if (r != null && r.level != p.level()) {
            r.clear();
            RUNS.remove(p.getUUID());
            return null;
        }
        return r;
    }

    // --- aiming -----------------------------------------------------------------------------------------------

    /** Where a joint goes: the face of the block {@code p} aims at, in reach, or null. */
    @Nullable
    static Vec3 layPoint(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(PipeworkRules.REACH)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        return hit.getLocation().add(net.minecraft.world.phys.Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(0.25));
    }

    /** Whether {@code p}'s look passes near their run's inlet, in reach. */
    static boolean atInlet(ServerPlayer p, Run run) {
        if (run.joints.isEmpty()) return false;
        Vec3 inlet = run.joints.get(0), eye = p.getEyePosition(), look = p.getLookAngle();
        Vec3 to = inlet.subtract(eye);
        double along = to.dot(look);
        if (along < 0 || along > PipeworkRules.REACH) return false;
        return to.subtract(look.scale(along)).length() <= INLET;
    }

    // --- laying -----------------------------------------------------------------------------------------------

    static void lay(ServerPlayer p, Vec3 at, Rite rite) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        Run run = run(p);
        if (run == null || run.joints.size() >= rite.integer("joints", 6)
                || (!run.joints.isEmpty() && run.joints.get(run.joints.size() - 1).distanceTo(at) > PipeworkRules.REACH)) {
            if (run != null) run.clear();
            run = new Run(level, now);
            RUNS.put(p.getUUID(), run);
        }
        int i = run.joints.size();
        if (i > 0) {
            Entity bar = Props.beam(level, run.joints.get(i - 1), at, PlenumRegistry.PLATE.get().defaultBlockState(), 0.4f);
            if (bar != null) run.props.add(bar);
        }
        run.joints.add(at);
        boolean tee = rite.flag("tees") && i > 0 && i % 4 == 0;
        BlockState collar = (i == 0 ? PlenumRegistry.GAUGE.get() : PlenumRegistry.BAND.get()).defaultBlockState();
        Entity c = Props.block(level, at, collar, i == 0 || tee ? 0.6f : 0.5f, new org.joml.Quaternionf(), false);
        if (c != null) run.props.add(c);
        if (i == 0 && rite.flag("tap") && byMain(level, at)) {
            run.tapped = true;
            SceneFx.play(level, SceneVerb.SPARKS, SceneLook.PIPE_HEAT, at, 0.3f, 2); // was LAVA
            RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.6f, 0.5f);
        }
        if (i == 1) run.capped = now;
        run.touched = now;
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.35f, 1.3f + 0.05f * Math.min(8, i));
    }

    /** Whether a Plenum Main's shell is within tapping reach of {@code at}. */
    static boolean byMain(ServerLevel level, Vec3 at) {
        BlockPos c = BlockPos.containing(at);
        int r = (int) PipeworkRules.TAP;
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            BlockState s = level.getBlockState(q);
            if (s.is(PlenumRegistry.PLATE.get()) || s.is(PlenumRegistry.BAND.get())) return true;
        }
        return false;
    }

    // --- feeding and venting ----------------------------------------------------------------------------------

    static void feed(CastContext ctx, ServerPlayer p, Run run, Rite rite) {
        ServerLevel level = run.level;
        long now = level.getGameTime();
        double pressure = PipeworkRules.pressure(now - run.capped, PipeworkRules.maxPressure(run.tapped), run.tapped);
        CastContext out = ctx.withIntensity(ctx.intensity() * rite.num("share", 0.5) / 0.5 * pressure);
        int n = run.joints.size();
        boolean tees = rite.flag("tees");
        Vec3 inlet = run.joints.get(0);
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, inlet, 0.3f, 3); // was SMOKE
        RelicSounds.play(level, inlet.x, inlet.y, inlet.z, SoundEvents.BUCKET_EMPTY_LAVA, SoundSource.PLAYERS, 0.8f, 0.7f);
        // The cast runs the line (a puff at each joint as it passes), then comes out of every outlet.
        for (int i = 1; i < n; i++) {
            Vec3 j = run.joints.get(i);
            int delay = i * 2;
            boolean outlet = PipeworkRules.outlet(i, n, tees);
            com.jams.relicforge.effect.RelicScheduler.later(delay, () -> {
                SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, j, 0.2f, Math.max(1, Math.min(15, (outlet ? 6 : 2) / 3))); // was CLOUD
                if (outlet) PipeworkFx.spray(out, level, j);
            });
        }
        if (pressure > 1.5) RelicSounds.play(level, inlet.x, inlet.y, inlet.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.3f, 1.8f);
        // Fed standing at the inlet: the bearer rides the run and is shot out of its last outlet.
        if (rite.flag("riding") && p.position().distanceTo(inlet) <= 2.5) {
            Vec3 last = run.joints.get(n - 1), prev = run.joints.get(n - 2);
            Vec3 dir = last.subtract(prev).normalize();
            com.jams.relicforge.effect.RelicScheduler.later(n * 2, () -> {
                if (!p.isAlive() || p.level() != level) return;
                p.teleportTo(last.x, last.y, last.z);
                p.setDeltaMovement(dir.x * 0.9, Math.max(0.5, dir.y * 0.9), dir.z * 0.9);
                p.hurtMarked = true;
                p.fallDistance = 0;
                p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, false, false), p);
                SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, last, 0.6f, 10); // was CLOUD
                RelicSounds.play(level, last.x, last.y, last.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1f, 0.6f);
            });
        }
        run.capped = now;
        run.touched = now;
    }

    /** The valve: steam scalds along every length of the run, and what pressure it had is spent. */
    static void valve(CastContext ctx, ServerPlayer p, Run run, Rite rite) {
        ServerLevel level = run.level;
        EffectSpec burn = EffectSpec.of("damage", "share", rite.num("steam", 0.1), "type", "steam");
        java.util.Set<LivingEntity> hit = new java.util.HashSet<>();
        for (int i = 1; i < run.joints.size(); i++) {
            Vec3 a = run.joints.get(i - 1), b = run.joints.get(i);
            double len = a.distanceTo(b);
            for (double s = 0; s <= len; s += 1) {
                Vec3 q = a.add(b.subtract(a).scale(len < 1.0e-3 ? 0 : s / len));
                SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, q, 0.3f, 1); // was CLOUD
                hit.addAll(level.getEntitiesOfClass(LivingEntity.class, new AABB(q, q).inflate(1.5), e -> PipeworkFx.foe(p, e)));
            }
        }
        for (LivingEntity e : hit) {
            EffectPrimitives.apply(ctx, burn, e, e.position());
            e.setSecondsOnFire(1);
        }
        Vec3 inlet = run.joints.get(0);
        RelicSounds.play(level, inlet.x, inlet.y, inlet.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.2f, 0.5f);
        run.capped = level.getGameTime();
        run.touched = run.capped;
    }

    /** Runs nobody has touched in a while come down. */
    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || RUNS.isEmpty()) return;
        if (event.getServer().getTickCount() % 100 != 0) return;
        RUNS.entrySet().removeIf(en -> {
            Run r = en.getValue();
            if (r.level.getGameTime() - r.touched < PipeworkRules.IDLE) return false;
            r.clear();
            return true;
        });
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Run r = RUNS.remove(event.getEntity().getUUID());
        if (r != null) r.clear();
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        for (Run r : RUNS.values()) r.clear();
        RUNS.clear();
    }
}
