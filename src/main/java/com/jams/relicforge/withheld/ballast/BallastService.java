package com.jams.relicforge.withheld.ballast;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.BallastRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.withheld.BallastRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.rite.RiteHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ballast in play (core.rite.BallastRite, Withheld Index S5). Each bearer has a trim, from Light (negative) to Heavy
 * (positive); a cast floods a step, a sneak-cast blows one. Heavy: the bearer sinks in water, keeps their footing
 * (knockback cut a third a step), is slower on land, and lands in a stomp. Light: they fall gently, move and jump
 * faster, and are thrown farther. Fabled casts at a foe make it Heavy (sink) or Light (buoy), and the relic lands on
 * it; a Mythic cast at full Heavy is Crush Depth. The trim lives in memory (back to level on logout).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BallastService {
    private BallastService() {}

    private static final Map<UUID, Integer> TRIM = new ConcurrentHashMap<>();
    private static final UUID HOLD = UUID.fromString("5b0f3c1e-7a2d-4e8b-9c61-2f4d8a1e0b55");

    public static int trim(LivingEntity e) {
        return TRIM.getOrDefault(e.getUUID(), 0);
    }

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
            LivingEntity aimed = com.jams.relicforge.withheld.rigging.RiggingService.aimedAt(p);
            int range = rite.integer("range", 2);
            if ((BallastRite.SINK.equals(action) || BallastRite.BUOY.equals(action)) && aimed != null && rite.flag("foes")) {
                int ticks = (int) Math.round(rite.num("seconds", 7) * 20);
                if (BallastRite.SINK.equals(action)) BallastFx.heavy(aimed, ticks);
                else BallastFx.buoy(aimed, 4);
                EffectRunner.resolve(ctx, List.of(aimed), aimed.position(), false);
                return Targeting.Hit.none();
            }
            if (BallastRite.CRUSH.equals(action) && rite.flag("crush") && trim(p) >= range) {
                crushDepth(ctx, p, rite);
                set(p, 0);
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/ballast_mythic");
                return Targeting.Hit.none();
            }
            int by = BallastRite.BLOW.equals(action) ? -1 : 1;
            int now = BallastRules.step(trim(p), by, range + BallastRules.deepBonus(log(p).abyssBest()));
            set(p, now);
            if (Math.abs(now) >= 2) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/ballast");
            ServerLevel level = p.serverLevel();
            if (by < 0) {
                SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, new Vec3(p.getX(), p.getY() + 0.5, p.getZ()), 0.6f, 7); // was BUBBLE_COLUMN_UP
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.PLAYERS, 1f, 1.2f + 0.1f * now);
            } else {
                SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, new Vec3(p.getX(), p.getY() + 1.5, p.getZ()), 0.45f, 3); // was BUBBLE_COLUMN_UP
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 1f, 0.8f - 0.08f * now);
            }
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            LivingEntity aimed = com.jams.relicforge.withheld.rigging.RiggingService.aimedAt(player);
            boolean atFoe = rite.flag("foes") && aimed != null && BallastFx.foe(player, aimed);
            return BallastRite.actions(atFoe, rite.flag("crush") && trim(player) >= rite.integer("range", 2));
        }

        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome,
                Rite rite, Map<String, String> view) {
            com.jams.relicforge.core.withheld.WithheldPages.Log log = log(player);
            return com.jams.relicforge.core.withheld.WithheldPages.diveLog(trim(player), rite.integer("range", 2), BallastRules.deepBonus(log.abyssBest()), log);
        }

        @Override
        public void apply(ServerPlayer player, net.minecraft.world.item.ItemStack stack, RelicGenome genome, Rite rite,
                com.jams.relicforge.core.ui.panel.PanelAction action, Map<String, String> view) {
            if (!action.widget().equals(com.jams.relicforge.core.withheld.WithheldPages.LEVEL_OFF) || trim(player) == 0) return;
            set(player, 0);
            RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.8f, 1f);
        }
    };

    // --- the Dive Log ---------------------------------------------------------------------------------------

    /** The Dive Log, kept on the player: dives made, blocks sunk in all, the deepest dive, the deepest in the Abyss. */
    static final String LOG = "relicforge_dive_log";
    /** Each bearer's dive under way: blocks sunk so far, and the height it was last at. */
    private static final Map<UUID, double[]> DIVING = new ConcurrentHashMap<>();
    /** A dive counts once it sinks this far. */
    static final double COUNTS = 4;

    static com.jams.relicforge.core.withheld.WithheldPages.Log log(ServerPlayer p) {
        net.minecraft.nbt.CompoundTag t = p.getPersistentData().getCompound(LOG);
        return new com.jams.relicforge.core.withheld.WithheldPages.Log(t.getInt("Dives"), t.getDouble("Fathoms"), t.getDouble("Best"), t.getDouble("Abyss"));
    }

    /** A heavy bearer under water sinks: the dive's depth grows; out of the water, the dive is logged. */
    static void dive(ServerPlayer p, int trim) {
        boolean under = trim > 0 && p.isInWater();
        double[] d = DIVING.get(p.getUUID());
        if (under) {
            // Only sinking counts (an Abyss wrap jumps up a whole period, and that's not a dive).
            if (d == null) DIVING.put(p.getUUID(), new double[] {0, p.getY()});
            else {
                d[0] += Math.max(0, Math.min(4, d[1] - p.getY()));
                d[1] = p.getY();
            }
            return;
        }
        if (d == null) return;
        DIVING.remove(p.getUUID());
        double sunk = d[0];
        if (sunk < COUNTS) return;
        net.minecraft.nbt.CompoundTag t = p.getPersistentData().getCompound(LOG);
        t.putInt("Dives", t.getInt("Dives") + 1);
        t.putDouble("Fathoms", t.getDouble("Fathoms") + sunk);
        t.putDouble("Best", Math.max(t.getDouble("Best"), sunk));
        if (com.jams.relicforge.backrooms.AbyssEvents.abyss(p.level())) {
            boolean deeper = BallastRules.deepBonus(t.getDouble("Abyss")) < BallastRules.deepBonus(sunk);
            t.putDouble("Abyss", Math.max(t.getDouble("Abyss"), sunk));
            if (deeper) RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.CONDUIT_ACTIVATE, SoundSource.PLAYERS, 0.8f, 0.7f);
        }
        p.getPersistentData().put(LOG, t);
    }

    static void set(ServerPlayer p, int trim) {
        if (trim == 0) TRIM.remove(p.getUUID());
        else TRIM.put(p.getUUID(), trim);
        hold(p, trim);
    }

    /** Heavy keeps its footing: knockback resistance by the trim. */
    static void hold(ServerPlayer p, int trim) {
        AttributeInstance kb = p.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kb == null) return;
        kb.removeModifier(HOLD);
        if (trim > 0) kb.addTransientModifier(new AttributeModifier(HOLD, "Ballast", 1 - BallastRules.knockback(trim), AttributeModifier.Operation.ADDITION));
    }

    /** Crush Depth: for 8 s everything within 8 blocks of the bearer is Heavy, and fliers in it are crushed. */
    static void crushDepth(CastContext ctx, ServerPlayer p, Rite rite) {
        ServerLevel level = p.serverLevel();
        Vec3 c = p.position();
        double r = BallastRules.CRUSH_REACH;
        EffectSpec crush = EffectSpec.of("damage", "share", rite.num("share", 0.25));
        RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.PLAYERS, 0.8f, 0.5f);
        for (int t = 0; t <= BallastRules.CRUSH_TICKS; t += 10) {
            int tick = t;
            RelicScheduler.later(t, () -> {
                for (int i = 0; i < 24; i++) {
                    double a = i / 24.0 * Math.PI * 2;
                    SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, new Vec3(c.x + Math.cos(a) * r, c.y + 0.3, c.z + Math.sin(a) * r), 0.45f, 1); // was BUBBLE_COLUMN_UP
                }
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r), e -> BallastFx.foe(p, e) && e.position().distanceTo(c) <= r)) {
                    BallastFx.heavy(e, 20);
                    boolean flier = !e.onGround() && (e.isNoGravity() || e instanceof net.minecraft.world.entity.FlyingMob
                            || e instanceof net.minecraft.world.entity.animal.FlyingAnimal);
                    if (flier && tick % 20 == 0) EffectPrimitives.apply(ctx, crush, e, e.position());
                }
            });
        }
    }

    // --- the trim, worn ------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || TRIM.isEmpty() && DIVING.isEmpty() || !(event.player instanceof ServerPlayer p)) return;
        int trim = trim(p);
        dive(p, trim);
        if (trim == 0) return;
        if (trim > 0 && p.isInWater() && !p.getAbilities().flying) {
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(v.x, v.y - BallastRules.sink(trim), v.z);
            p.hurtMarked = true;
        }
        if (p.tickCount % 10 != 0) return;
        if (trim > 0) {
            if (!p.isInWater()) p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, trim - 1, false, false, true));
        } else {
            int l = -trim;
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 30, 0, false, false, true));
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 30, l - 1, false, false, true));
            p.addEffect(new MobEffectInstance(MobEffects.JUMP, 30, l - 1, false, false, true));
        }
    }

    /** Light gets thrown far; Heavy hardly at all (its resistance does the rest). */
    @SubscribeEvent
    public static void onKnockBack(LivingKnockBackEvent event) {
        if (TRIM.isEmpty()) return;
        int trim = trim(event.getEntity());
        if (trim < 0) event.setStrength((float) (event.getStrength() * BallastRules.knockback(trim)));
    }

    /** A Heavy landing stomps what's round it, and the bearer takes half the fall. */
    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (TRIM.isEmpty() || !(event.getEntity() instanceof ServerPlayer p)) return;
        int trim = trim(p);
        double dmg = BallastRules.stomp(event.getDistance(), trim);
        if (dmg <= 0) return;
        event.setDamageMultiplier(event.getDamageMultiplier() * 0.5f);
        ServerLevel level = p.serverLevel();
        double r = BallastRules.stompReach(trim);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r, 1, r), e -> BallastFx.foe(p, e)))
            e.hurt(level.damageSources().playerAttack(p), (float) dmg);
        SceneFx.play(level, SceneVerb.SHATTER, SceneLook.BRINE, new Vec3(p.getX(), p.getY() + 0.2, p.getZ()), 2f, 6); // was EXPLOSION
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.BRINE, new Vec3(p.getX(), p.getY() + 0.2, p.getZ()), (float) Math.max(0.2, r * 0.4 * 1.5), 10); // was CLOUD
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1f, 0.5f);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && TRIM.remove(p.getUUID()) != null) hold(p, 0);
        DIVING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        net.minecraft.nbt.CompoundTag old = event.getOriginal().getPersistentData();
        if (old.contains(LOG)) event.getEntity().getPersistentData().put(LOG, old.getCompound(LOG).copy());
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        TRIM.clear();
        DIVING.clear();
    }
}
