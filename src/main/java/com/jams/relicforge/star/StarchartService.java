package com.jams.relicforge.star;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.RuleFacts;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.StarchartRite;
import com.jams.relicforge.core.star.Chart;
import com.jams.relicforge.core.star.Shape;
import com.jams.relicforge.core.star.StarField;
import com.jams.relicforge.core.star.StarPanel;
import com.jams.relicforge.core.star.StarSpec;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Starchart in play (core.rite.StarchartRite, cornerstone 37). The sky map (core.star.Chart) is on the relic's stack;
 * the stars are core.star.StarField's, which client.star.ClientStars draws for a bearer. A cast at a star charts it; any
 * other cast calls the chosen constellation, whose shape decides what happens (core.star.Shape); at Mythic, sneak-cast by
 * night brings a star down.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class StarchartService {
    private StarchartService() {}

    public static final String TAG = "RelicStarchart";
    static final int STAR_RGB = StarPanel.STAR_RGB;
    /** Starmarked creatures falling stars go for first, and when the mark ends. */
    private static final Map<UUID, Long> MARKED = new ConcurrentHashMap<>();
    /** Falling stars hit starmarked creatures this much harder. */
    static final double MARK_BONUS = 1.5;
    /** A call's reach (falling stars, the hunter's quarry) and the reach of what it gives allies. */
    static final double REACH = 32, ALLY_REACH = 8;

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            StarSpec spec = StarSpec.of(rite);
            Chart c = read(ThrallService.relicStack(player, genome.seed()));
            int aimed = aimedStar(player, spec);
            return StarchartRite.actions(aimed >= 0 && !c.charted(aimed), spec.starfall() && starsOut(player.level(), spec) && open(player, spec));
        }

        @Override
        @Nullable
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (StarchartRite.CALL.equals(action) && read(ThrallService.relicStack(player, genome.seed())).chosen() == null) {
                return Component.translatable("message.relicforge.starchart.no_constellation");
            }
            return null;
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            StarSpec spec = StarSpec.of(rite);
            return StarPanel.page(read(stack).fitted(spec.maxStars(), spec.maxConstellations()), spec, player.level().getTimeOfDay(1f));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            StarSpec spec = StarSpec.of(rite);
            Chart c = read(stack).fitted(spec.maxStars(), spec.maxConstellations());
            Chart after = StarPanel.apply(c, spec, action);
            if (!after.equals(c)) save(player, stack, after);
        }
    };

    // --- state -----------------------------------------------------------------------------------------------

    public static Chart read(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? Chart.EMPTY : Chart.fromJson(tag.getString(TAG));
    }

    static void save(Player p, ItemStack stack, Chart c) {
        if (stack.isEmpty()) return;
        stack.getOrCreateTag().putString(TAG, c.toJson());
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    // --- the sky ---------------------------------------------------------------------------------------------

    /** Places whose sky shows the stars whatever the hour: the Annex and the dark between. */
    public static boolean starrySky(Level level) {
        String dim = level.dimension().location().toString();
        return dim.equals("relicforge:annex") || dim.equals("relicforge:dark_between");
    }

    /** Whether the stars are out over {@code level}: night under an open sky (rain hides them, but not clear skies). */
    public static boolean starsOut(Level level, StarSpec spec) {
        return starsOut(level, spec != null && spec.clearSkies());
    }

    public static boolean starsOut(Level level, boolean clearSkies) {
        if (starrySky(level)) return true;
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) return false;
        long t = Math.floorMod(level.getDayTime(), 24000L);
        return t >= 13000 && t < 23000 && (clearSkies || !level.isRaining());
    }

    /** Whether {@code p} stands under open sky. */
    static boolean open(ServerPlayer p, StarSpec spec) {
        return starrySky(p.level()) || p.level().canSeeSky(BlockPos.containing(p.getEyePosition()));
    }

    /**
     * The chartable star {@code p} looks at, or -1 (none out, or none near the look). Polish P10: only a look well up into
     * the sky ({@link StarchartRite#CHART_LOOK_UP}) and with no creature under the crosshair charts, so a call cast at a foe
     * or along the ground never turns into a chart because a star happened to sit behind it.
     */
    static int aimedStar(ServerPlayer p, StarSpec spec) {
        if (!starsOut(p.level(), spec) || !open(p, spec)) return -1;
        Vec3 look = p.getLookAngle();
        if (look.y < StarchartRite.CHART_LOOK_UP || creatureInSight(p)) return -1;
        return StarField.aimed(look.x, look.y, look.z, p.level().getTimeOfDay(1f), StarSpec.AIM_DEGREES);
    }

    /** Whether a living creature lies along {@code p}'s look within {@link #REACH} (walls stop the look). */
    static boolean creatureInSight(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(REACH));
        var wall = p.level().clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, p));
        Vec3 stop = wall.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? end : wall.getLocation();
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(eye, stop).inflate(1), e -> e != p && e.isAlive())) {
            if (e.getBoundingBox().inflate(0.3).clip(eye, stop).isPresent()) return true;
        }
        return false;
    }

    // --- casting ---------------------------------------------------------------------------------------------

    static void castBy(CastContext ctx, ServerPlayer p, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        StarSpec spec = StarSpec.of(rite);
        Chart c = read(stack).fitted(spec.maxStars(), spec.maxConstellations());
        String action = PressBindings.taken(p, ctx.genome());
        if (StarchartRite.CHART.equals(action)) {
            int star = aimedStar(p, spec);
            if (star < 0 || c.charted(star)) return;
            save(p, stack, c.charting(star));
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/starchart");
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 1.6f + 0.02f * (star % 10));
            p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.6f, 1.2f);
            return;
        }
        if (StarchartRite.STARFALL.equals(action)) {
            if (spec.starfall() && starsOut(p.level(), spec)) starfall(ctx, p);
            return;
        }
        Chart.Constellation k = c.chosen();
        if (k == null) return;
        boolean night = starsOut(p.level(), spec);
        float tod = p.level().getTimeOfDay(1f);
        call(ctx, p, k.shape(), spec.strength(k, night, tod));
        if (spec.alignment() && night) {
            for (Chart.Constellation other : c.constellations()) {
                if (other != k && other.upShare(tod) >= 0.5) {
                    call(ctx, p, other.shape(), spec.strength(other, true, tod) * StarSpec.ALIGNED);
                    break;
                }
            }
        }
    }

    /** What calling a constellation of {@code shape} does, at strength {@code s}. */
    static void call(CastContext ctx, ServerPlayer p, Shape shape, double s) {
        ServerLevel level = ctx.level();
        double dmg = ctx.profile().damage();
        switch (shape) {
            case PAIR -> {
                Vec3 eye = p.getEyePosition();
                Vec3 end = Targeting.blockEnd(ctx, eye, p.getLookAngle(), 6 * s);
                Vec3 to = end.subtract(p.getLookAngle().scale(0.6));
                level.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(), 16, 0.3, 0.6, 0.3, 0.05);
                p.teleportTo(to.x, Math.max(to.y - 1.6, p.getY()), to.z);
                p.fallDistance = 0;
                level.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(), 16, 0.3, 0.6, 0.3, 0.05);
            }
            case ARROW -> {
                LivingEntity t = RuleFacts.aimed(ctx);
                if (t == null) t = markedNear(p, 1).stream().findFirst().orElse(null);
                Vec3 at = t != null ? t.position() : Targeting.blockEnd(ctx, p.getEyePosition(), p.getLookAngle(), REACH);
                fallingStar(ctx, at, 2.5, dmg * 1.5 * s);
            }
            case WARD -> {
                for (LivingEntity a : Allies.near(p, p.position(), ALLY_REACH)) {
                    a.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, (int) (200 * s), 1));
                    a.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, (int) (400 * s), 1));
                    level.sendParticles(ParticleTypes.END_ROD, a.getX(), a.getY() + 1, a.getZ(), 10, 0.4, 0.6, 0.4, 0.02);
                }
            }
            case ROAD -> {
                for (LivingEntity a : Allies.near(p, p.position(), ALLY_REACH)) {
                    a.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, (int) (400 * s), 1));
                    a.addEffect(new MobEffectInstance(MobEffects.JUMP, (int) (400 * s), 1));
                }
                level.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 0.2, p.getZ(), 24, 1.5, 0.1, 1.5, 0.01);
            }
            case CROWN -> {
                for (LivingEntity a : Allies.near(p, p.position(), ALLY_REACH)) {
                    a.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, (int) (600 * s), 0));
                    a.addEffect(new MobEffectInstance(MobEffects.REGENERATION, (int) (300 * s), 0));
                }
                for (int i = 0; i < 12; i++) {
                    double a = Math.PI * 2 * i / 12;
                    level.sendParticles(ParticleTypes.END_ROD, p.getX() + Math.cos(a) * 0.5, p.getY() + 2.3, p.getZ() + Math.sin(a) * 0.5, 1, 0, 0, 0, 0);
                }
            }
            case HUNTER -> {
                List<LivingEntity> prey = new ArrayList<>(markedNear(p, 5));
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(16),
                        e -> e != p && e.isAlive() && Allies.foe(p, e) && Targeting.isValidTarget(ctx, e))) {
                    if (prey.size() >= 5) break;
                    if (!prey.contains(e) && e instanceof net.minecraft.world.entity.monster.Enemy) prey.add(e);
                }
                for (LivingEntity e : prey) fallingStar(ctx, e.position(), 1.5, dmg * s);
            }
        }
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 1.4f);
    }

    /** Starmarked foes near {@code p}, nearest first, at most {@code n}. */
    static List<LivingEntity> markedNear(ServerPlayer p, int n) {
        long now = p.level().getGameTime();
        MARKED.values().removeIf(t -> t < now);
        if (MARKED.isEmpty()) return List.of();
        List<LivingEntity> out = new ArrayList<>(p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(REACH),
                e -> e.isAlive() && MARKED.containsKey(e.getUUID()) && Allies.foe(p, e)));
        out.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
        return out.subList(0, Math.min(n, out.size()));
    }

    /** Ticks a called star takes to fall (the Mythic star takes rank.Starfall's own). */
    static final int STAR_TICKS = 8, STARFALL_TICKS = 14;

    /**
     * A star falls on {@code at}: the mod's meteor (VfxPacket STAR_FALL, client.vfx.StarfallFx) crosses from the sky and
     * bursts there (STAR_IMPACT), hurting the caster's foes as it lands.
     */
    static void fallingStar(CastContext ctx, Vec3 at, double radius, double amount) {
        ServerLevel level = ctx.level();
        Vec3 from = at.add(5, 22, 3);
        com.jams.relicforge.cast.Visuals.send(level, com.jams.relicforge.network.VfxPacket.Kind.STAR_FALL, ctx.genome(), from, at, 1, STAR_TICKS);
        com.jams.relicforge.effect.RelicScheduler.later(STAR_TICKS, () -> {
            com.jams.relicforge.cast.Visuals.send(level, com.jams.relicforge.network.VfxPacket.Kind.STAR_IMPACT, ctx.genome(), at, at, 1, 0);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 1f, 0.7f);
            LivingEntity caster = ctx.caster();
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
                    e -> e != caster && e.isAlive() && Allies.foe(caster, e))) {
                double a = amount * (MARKED.containsKey(e.getUUID()) ? MARK_BONUS : 1);
                AfflictionService.damage(ctx, e, a);
            }
        });
    }

    /** Mythic: a star brought down where you look, a burst that throws back and burns what's near. */
    static void starfall(CastContext ctx, ServerPlayer p) {
        ServerLevel level = ctx.level();
        LivingEntity aimed = RuleFacts.aimed(ctx);
        Vec3 at = aimed != null ? aimed.position() : Targeting.blockEnd(ctx, p.getEyePosition(), p.getLookAngle(), 64);
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, BlockPos.containing(at).getX(), BlockPos.containing(at).getZ());
        Vec3 from = new Vec3(at.x + 12, Math.max(at.y, top) + 48, at.z + 6);
        com.jams.relicforge.cast.Visuals.send(level, com.jams.relicforge.network.VfxPacket.Kind.STAR_FALL, ctx.genome(), from, at, 3, STARFALL_TICKS);
        level.playSound(null, at.x, at.y + 20, at.z, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, SoundSource.PLAYERS, 3f, 0.4f);
        com.jams.relicforge.juice.Juice.mythic(p, StarchartRite.ID, 0xB8C8FF);
        com.jams.relicforge.effect.RelicScheduler.later(STARFALL_TICKS, () -> {
            com.jams.relicforge.cast.Visuals.send(level, com.jams.relicforge.network.VfxPacket.Kind.STAR_IMPACT, ctx.genome(), at, at, 3, 0);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 2f, 0.6f);
            double dmg = ctx.profile().damage() * 4;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(5),
                    e -> e != p && e.isAlive() && Allies.foe(p, e))) {
                double fall = 1 - Math.min(1, e.position().distanceTo(at) / 6);
                AfflictionService.damage(ctx, e, dmg * (0.4 + 0.6 * fall) * (MARKED.containsKey(e.getUUID()) ? MARK_BONUS : 1));
                e.setSecondsOnFire(4);
                Vec3 push = e.position().subtract(at).normalize().scale(0.9 * fall + 0.3);
                e.push(push.x, 0.45, push.z);
                e.hurtMarked = true;
            }
        });
    }

    /** The starmark payload: what it hits is marked for falling stars. */
    public static void starmark(CastContext ctx, LivingEntity target, EffectSpec e) {
        if (!target.isAlive()) return;
        MARKED.put(target.getUUID(), ctx.level().getGameTime() + Math.round(e.num("seconds", StarchartRite.STARMARK_SECONDS) * 20));
        ctx.level().sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + target.getBbHeight() + 0.4, target.getZ(), 6, 0.1, 0.1, 0.1, 0.01);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        MARKED.clear();
    }
}
