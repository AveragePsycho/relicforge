package com.jams.relicforge.cultivate;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.advancement.CodeAdvancements;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cultivate.CultivatePath;
import com.jams.relicforge.core.cultivate.CultivateSpec;
import com.jams.relicforge.core.cultivate.Cultivation;
import com.jams.relicforge.core.cultivate.CultivationPanel;
import com.jams.relicforge.core.cultivate.Technique;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.CultivationRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.rite.Aim;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Cultivation rite in play (core.rite.CultivationRite, cornerstone 49). Where the bearer stands (core.cultivate
 * .Cultivation) lives on the relic's stack; this service gathers qi from meditation and kills, calls tribulations down
 * and judges them, puts the realm's gains on the body (attribute modifiers, flight once ascended), performs techniques,
 * and carries the foundation motif's reach into the bearer's other relics.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CultivationService {
    private CultivationService() {}

    /** On the relic stack: where its bearer stands, as JSON (core.cultivate.Cultivation). */
    public static final String TAG = "RelicCultivation";
    public static final int QI_RGB = CultivationPanel.QI_RGB, REALM_RGB = CultivationPanel.REALM_RGB;
    /** Ticks of gathering cloud before the first strike, and between strikes. */
    static final int GATHER = 60, BETWEEN = 30;

    /** Each cultivator's first equipped Cultivation relic, refreshed once a second. */
    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();
    /** Tribulations under way. */
    private static final Map<UUID, Tribulation> TRIBULATIONS = new ConcurrentHashMap<>();
    /** Who sat in meditation this last second, and where each stood a second ago. */
    private static final Set<UUID> MEDITATING = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Vec3> LAST_POS = new ConcurrentHashMap<>();
    /** Flight each ascended cultivator had before it: {mayfly, flying}. */
    private static final Map<UUID, boolean[]> FLIGHT = new ConcurrentHashMap<>();

    record Held(RelicGenome genome, Rite rite, CultivateSpec spec, Cultivation state) {}

    /** A tribulation: where it began, the strikes to come, when the next falls, and whether it is the ascension. */
    static final class Tribulation {
        final RelicGenome genome;
        final Vec3 center;
        final String dim;
        final int total;
        final boolean ascension;
        int left;
        long next;

        Tribulation(RelicGenome genome, Vec3 center, String dim, int total, boolean ascension, long next) {
            this.genome = genome;
            this.center = center;
            this.dim = dim;
            this.total = total;
            this.ascension = ascension;
            this.left = total;
            this.next = next;
        }
    }

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            CultivateSpec spec = CultivateSpec.of(rite);
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            if (stack.isEmpty()) return null;
            Cultivation c = read(stack, spec);
            if (CultivationRite.BREAK.equals(action)) {
                if (TRIBULATIONS.containsKey(player.getUUID())) return Component.translatable("message.relicforge.rite.cultivation.tribulating");
                return c.ready(spec) ? null : Component.translatable("message.relicforge.rite.cultivation.not_ready");
            }
            if (c.realm() <= 0) return Component.translatable("message.relicforge.rite.cultivation.mortal");
            return null;
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            CultivateSpec spec = CultivateSpec.of(rite);
            boolean ready = !stack.isEmpty() && read(stack, spec).ready(spec) && !TRIBULATIONS.containsKey(player.getUUID());
            return CultivationRite.actions(ready);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            CultivateSpec spec = CultivateSpec.of(rite);
            return CultivationPanel.page(read(stack, spec), spec, TRIBULATIONS.containsKey(player.getUUID()));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            CultivateSpec spec = CultivateSpec.of(rite);
            Cultivation c = read(stack, spec);
            Cultivation after = CultivationPanel.apply(c, spec, action);
            if (after.equals(c)) return;
            write(stack, after);
            if (!after.path().equals(c.path())) {
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8f, 0.8f);
                refresh(player);
            }
        }
    };

    // --- the relic's state -----------------------------------------------------------------------------------

    public static Cultivation read(ItemStack stack, CultivateSpec spec) {
        CompoundTag tag = stack.getTag();
        Cultivation c = tag == null || !tag.contains(TAG) ? Cultivation.EMPTY : Cultivation.fromJson(tag.getString(TAG));
        return c.fitted(spec);
    }

    public static void write(ItemStack stack, Cultivation c) {
        stack.getOrCreateTag().putString(TAG, c.toJson());
    }

    /** {@code p}'s first equipped Cultivation relic and where they stand on it, or null. */
    @Nullable
    static Held find(Player p) {
        for (RelicGenome g : SignatureService.equipped(p)) {
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(CultivationRite.ID)) continue;
            CultivateSpec spec = CultivateSpec.of(rite);
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            return new Held(g, rite, spec, read(stack, spec));
        }
        return null;
    }

    /** Changes {@code p}'s Cultivation relic {@code seed}'s state by {@code change}; returns the new state (or null: none). */
    @Nullable
    static Cultivation update(ServerPlayer p, RelicGenome genome, CultivateSpec spec, java.util.function.UnaryOperator<Cultivation> change) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return null;
        Cultivation c = read(stack, spec);
        Cultivation after = change.apply(c);
        if (!after.equals(c)) {
            write(stack, after);
            SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        }
        return after;
    }

    // --- casting ---------------------------------------------------------------------------------------------

    static void castBy(CastContext ctx, ServerPlayer p, Rite rite) {
        CultivateSpec spec = CultivateSpec.of(rite);
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        Cultivation c = read(stack, spec);
        String action = PressBindings.taken(p, ctx.genome());
        if (CultivationRite.BREAK.equals(action)) {
            if (TRIBULATIONS.containsKey(p.getUUID()) || !c.ready(spec)) {
                Juice.refused(p, Component.translatable("message.relicforge.rite.cultivation.not_ready").withStyle(ChatFormatting.GRAY));
                return;
            }
            begin(p, ctx.genome(), c, spec);
            return;
        }
        Technique t = c.readiedTechnique();
        if (c.realm() <= 0 || t == null || !t.opens(c.realm(), c.walked())) {
            Juice.refused(p, Component.translatable("message.relicforge.rite.cultivation.mortal").withStyle(ChatFormatting.GRAY));
            return;
        }
        perform(ctx, p, t, 1 + c.gains(spec).technique());
    }

    // --- techniques ----------------------------------------------------------------------------------------------

    static void perform(CastContext ctx, ServerPlayer p, Technique t, double mult) {
        ServerLevel level = ctx.level();
        double hit = ctx.profile().damage() * t.share * mult;
        Vec3 eye = ctx.eye(), look = ctx.look();
        switch (t) {
            case QI_PALM -> {
                Vec3 end = eye.add(look.scale(6));
                for (LivingEntity e : Targeting.alongRay(ctx, eye, end, 1.0)) {
                    if (!harmable(p, e)) continue;
                    AfflictionService.damage(ctx, e, hit, "kinetic");
                    shove(e, look.scale(1.2).add(0, 0.3, 0));
                }
                line(level, eye.add(look), end, ParticleTypes.CLOUD, 10);
                level.sendParticles(dust(QI_RGB, 1.6f), end.x, end.y, end.z, 14, 0.4, 0.4, 0.4, 0);
                RelicSounds.play(level, eye.x, eye.y, eye.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1f, 0.7f);
                RelicSounds.play(level, eye.x, eye.y, eye.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.6f, 1.2f);
            }
            case IRON_SKIN -> {
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 160, 1, false, true, true));
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 160, 0, false, false, true));
                Vec3 c = p.getBoundingBox().getCenter();
                level.sendParticles(dust(0x9AA0A6, 1.2f), c.x, c.y, c.z, 30, 0.35, 0.7, 0.35, 0);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.6f, 0.6f);
            }
            case SWORD_QI -> {
                Vec3 end = eye.add(look.scale(16));
                for (LivingEntity e : Targeting.alongRay(ctx, eye, end, 0.8)) {
                    if (harmable(p, e)) AfflictionService.damage(ctx, e, hit, "slashing");
                }
                line(level, eye.add(look), end, ParticleTypes.SWEEP_ATTACK, 12);
                RelicSounds.play(level, eye.x, eye.y, eye.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1f, 0.8f);
                RelicSounds.play(level, eye.x, eye.y, eye.z, SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.5f, 1.6f);
            }
            case SPIRIT_SURGE -> {
                p.heal(p.getMaxHealth() * 0.25f);
                p.removeEffect(MobEffects.POISON);
                p.removeEffect(MobEffects.WITHER);
                p.removeEffect(MobEffects.WEAKNESS);
                Vec3 c = p.getBoundingBox().getCenter();
                level.sendParticles(dust(QI_RGB, 1.2f), c.x, c.y, c.z, 30, 0.4, 0.8, 0.4, 0);
                level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 8, 0.3, 0.6, 0.3, 0.02);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 0.8f);
            }
            case LIGHT_STEP -> {
                Vec3 v = look.scale(1.6).add(0, 0.3, 0);
                p.setDeltaMovement(v);
                p.hurtMarked = true;
                p.fallDistance = 0;
                p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, false, false, true));
                level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 10, 0.3, 0.05, 0.3, 0.02);
                RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.5f, 1.6f);
            }
            case MOUNTAIN_STOMP -> {
                Vec3 c = p.position();
                for (LivingEntity e : around(level, c, 5, p)) {
                    AfflictionService.damage(ctx, e, hit, "kinetic");
                    shove(e, e.position().subtract(c).normalize().scale(0.6).add(0, 0.7, 0));
                }
                BlockState ground = level.getBlockState(p.blockPosition().below());
                if (!ground.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), c.x, c.y, c.z, 60, 2.5, 0.2, 2.5, 0.2);
                Visuals.send(level, VfxPacket.Kind.SHOCKWAVE, ctx.genome(), c, c, 5, 1);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.8f, 0.5f);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 0.6f);
            }
            case SWORD_RAIN -> {
                Vec3 at = Aim.point(ctx, 32);
                var rng = p.getRandom();
                for (int i = 0; i < 8; i++) {
                    Vec3 spot = at.add((rng.nextDouble() - 0.5) * 6, 0, (rng.nextDouble() - 0.5) * 6);
                    RelicScheduler.later(i * 2, () -> {
                        if (p.isRemoved()) return;
                        line(level, spot.add(0, 8, 0), spot, ParticleTypes.END_ROD, 10);
                        level.sendParticles(ParticleTypes.SWEEP_ATTACK, spot.x, spot.y + 0.3, spot.z, 1, 0, 0, 0, 0);
                        RelicSounds.play(level, spot.x, spot.y, spot.z, SoundEvents.TRIDENT_HIT_GROUND, SoundSource.PLAYERS, 0.7f, 1.3f);
                        for (LivingEntity e : around(level, spot, 1.6, p)) AfflictionService.damage(ctx, e, hit, "piercing");
                    });
                }
            }
            case SPIRIT_BIND -> {
                Vec3 c = p.position();
                for (LivingEntity e : around(level, c, 8, p)) {
                    AfflictionService.damage(ctx, e, hit, "psychic");
                    if (EffectPrimitives.boss(e)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1), p);
                    else e.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), e instanceof Player ? 40 : 60, 0, false, true), p);
                    Vec3 ec = e.getBoundingBox().getCenter();
                    level.sendParticles(ParticleTypes.SOUL, ec.x, ec.y, ec.z, 4, 0.2, 0.3, 0.2, 0.01);
                }
                level.sendParticles(dust(QI_RGB, 1.4f), c.x, c.y + 0.1, c.z, 60, 4, 0.1, 4, 0);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1f, 0.8f);
                RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1f, 0.6f);
            }
            case HEAVENLY_PALM -> {
                Vec3 at = Aim.point(ctx, 40);
                // The palm comes down out of the sky: a shadow first, then the blow.
                for (int i = 0; i < 4; i++) {
                    int k = i;
                    RelicScheduler.later(i * 5, () -> {
                        level.sendParticles(dust(REALM_RGB, 2f), at.x, at.y + 0.2, at.z, 40, 3, 0.05, 3, 0);
                        line(level, at.add(0, 20 - k * 5, 0), at.add(0, 16 - k * 5, 0), ParticleTypes.END_ROD, 6);
                    });
                }
                RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.5f, 0.5f);
                RelicScheduler.later(20, () -> {
                    if (p.isRemoved()) return;
                    for (LivingEntity e : around(level, at, 6, p)) {
                        AfflictionService.damage(ctx, e, hit, "kinetic");
                        shove(e, e.position().subtract(at).normalize().scale(0.8).add(0, -0.2, 0));
                    }
                    bolt(level, at);
                    level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
                    Visuals.send(level, VfxPacket.Kind.SHOCKWAVE, ctx.genome(), at, at, 6, 1);
                    RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 2f, 0.5f);
                });
            }
        }
    }

    /** Foes of {@code p}'s within {@code r} of {@code c}. */
    private static List<LivingEntity> around(ServerLevel level, Vec3 c, double r, ServerPlayer p) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r),
                e -> e.isAlive() && harmable(p, e) && e.getBoundingBox().getCenter().distanceTo(c) <= r + e.getBbWidth() * 0.5);
    }

    /** Who {@code p}'s techniques may touch: a player only where PvP allows, anything else that isn't theirs. */
    static boolean harmable(ServerPlayer p, LivingEntity e) {
        if (e == p || e.isSpectator() || e instanceof ArmorStand) return false;
        return e instanceof Player ? Allies.pvp(p, e) : !Allies.of(p, e);
    }

    private static void shove(LivingEntity e, Vec3 v) {
        if (EffectPrimitives.boss(e)) return;
        e.push(v.x, v.y, v.z);
        e.hurtMarked = true;
    }

    private static void line(ServerLevel level, Vec3 a, Vec3 b, net.minecraft.core.particles.ParticleOptions particle, int n) {
        for (int i = 0; i <= n; i++) {
            Vec3 at = a.lerp(b, i / (double) n);
            level.sendParticles(particle, at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0);
        }
    }

    private static DustParticleOptions dust(int rgb, float size) {
        return new DustParticleOptions(new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f), size);
    }

    /** Vanilla lightning for the look and the thunder, harmless and fireless. */
    private static void bolt(ServerLevel level, Vec3 at) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return;
        bolt.moveTo(at.x, at.y, at.z);
        bolt.setVisualOnly(true);
        level.addFreshEntity(bolt);
    }

    // --- the qi_strike payload and the foundation motif -----------------------------------------------------

    /** The qi_strike payload: a burst of qi on {@code target}, more the higher the bearer's realm; it gathers a little qi. */
    public static void qiStrike(CastContext ctx, LivingEntity target, double share) {
        if (!(ctx.caster() instanceof ServerPlayer p) || !harmable(p, target)) return;
        Held h = HELD.get(p.getUUID());
        int realm = h == null ? 0 : h.state().realm();
        AfflictionService.damage(ctx, target, ctx.profile().damage() * share * (1 + CultivationRite.QI_STRIKE_PER_REALM * realm), "kinetic");
        Vec3 c = target.getBoundingBox().getCenter();
        ctx.level().sendParticles(dust(QI_RGB, 1.2f), c.x, c.y, c.z, 8, 0.25, 0.3, 0.25, 0);
        if (h != null && !TRIBULATIONS.containsKey(p.getUUID())) {
            update(p, h.genome(), h.spec(), s -> s.gain(CultivationRite.QI_STRIKE_QI, h.spec()));
        }
    }

    /** The foundation motif: a cultivator's realm strengthens the blows of their relics. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void hurt(LivingHurtEvent event) {
        if (HELD.isEmpty() || !(event.getSource().getEntity() instanceof ServerPlayer p) || !event.getSource().is(ModDamageTypes.VARIANT)) return;
        Held h = HELD.get(p.getUUID());
        if (h == null || h.state().realm() <= 0 || !h.genome().activeMotifs().contains(CultivationRite.FOUNDATION)) return;
        event.setAmount((float) (event.getAmount() * (1 + CultivationRite.FOUNDATION_PER_REALM * h.state().realm())));
    }

    /** Kills feed qi: more from greater things. */
    @SubscribeEvent
    public static void died(LivingDeathEvent event) {
        if (HELD.isEmpty() || !(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        LivingEntity dead = event.getEntity();
        if (dead == p || dead instanceof ArmorStand) return;
        Held h = HELD.get(p.getUUID());
        if (h == null || TRIBULATIONS.containsKey(p.getUUID())) return;
        double qi = EffectPrimitives.boss(dead) ? 300 : Math.min(200, dead.getMaxHealth() * 0.5);
        Cultivation before = h.state();
        Cultivation after = update(p, h.genome(), h.spec(), s -> s.gain(qi, h.spec()));
        if (after != null) {
            HELD.put(p.getUUID(), new Held(h.genome(), h.rite(), h.spec(), after));
            if (!before.ready(h.spec()) && after.ready(h.spec())) full(p);
        }
    }

    /** Qi full: a clear chime, once. */
    private static void full(ServerPlayer p) {
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1f, 1.5f);
        Vec3 c = p.getBoundingBox().getCenter();
        p.serverLevel().sendParticles(dust(REALM_RGB, 1.4f), c.x, c.y, c.z, 20, 0.4, 0.7, 0.4, 0);
    }

    // --- each second: meditation, the body's gains, flight ---------------------------------------------------

    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        Held h = find(p);
        if (h == null) {
            if (HELD.remove(p.getUUID()) != null || FLIGHT.containsKey(p.getUUID())) clear(p);
            MEDITATING.remove(p.getUUID());
            LAST_POS.remove(p.getUUID());
            return;
        }
        HELD.put(p.getUUID(), h);
        Vec3 was = LAST_POS.put(p.getUUID(), p.position());
        boolean still = was != null && was.distanceToSqr(p.position()) < 0.01;
        if (p.isCrouching() && p.onGround() && still && !TRIBULATIONS.containsKey(p.getUUID())) meditate(p, h);
        else MEDITATING.remove(p.getUUID());
        gains(p, HELD.get(p.getUUID()));
    }

    /** A second of meditation: qi gathered (faster at higher realms, and beside others meditating). */
    static void meditate(ServerPlayer p, Held h) {
        MEDITATING.add(p.getUUID());
        Cultivation c = h.state();
        if (c.ascended() || c.qi() >= c.need()) {
            ambient(p, c);
            return;
        }
        int together = 0;
        for (ServerPlayer o : p.serverLevel().players()) {
            if (o != p && MEDITATING.contains(o.getUUID()) && o.distanceToSqr(p) <= 36) together++;
        }
        double qi = CultivationRite.MEDITATE_QI * Math.pow(CultivationRite.MEDITATE_GROWTH, c.realm()) * (1 + CultivationRite.TOGETHER * together);
        Cultivation after = update(p, h.genome(), h.spec(), s -> s.gain(qi, h.spec()));
        if (after == null) return;
        HELD.put(p.getUUID(), new Held(h.genome(), h.rite(), h.spec(), after));
        ambient(p, after);
        if (!c.ready(h.spec()) && after.ready(h.spec())) full(p);
    }

    /** Qi drawn in from the air around a meditator. */
    private static void ambient(ServerPlayer p, Cultivation c) {
        ServerLevel level = p.serverLevel();
        Vec3 at = p.position().add(0, 1.2, 0);
        level.sendParticles(ParticleTypes.ENCHANT, at.x, at.y, at.z, 12, 1.2, 0.8, 1.2, 0.6);
        level.sendParticles(dust(QI_RGB, 0.8f), at.x, at.y - 0.6, at.z, 4, 0.5, 0.1, 0.5, 0);
        if (p.tickCount % 100 == 0) RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.3f, 0.6f + c.realm() * 0.05f);
    }

    private static final UUID HEALTH = UUID.fromString("5a1c7e12-49c0-4f0e-9a51-3c1d2e000001"),
            ARMOR = UUID.fromString("5a1c7e12-49c0-4f0e-9a51-3c1d2e000002"),
            TOUGHNESS = UUID.fromString("5a1c7e12-49c0-4f0e-9a51-3c1d2e000003"),
            KNOCKBACK = UUID.fromString("5a1c7e12-49c0-4f0e-9a51-3c1d2e000004"),
            DAMAGE = UUID.fromString("5a1c7e12-49c0-4f0e-9a51-3c1d2e000005"),
            SWING = UUID.fromString("5a1c7e12-49c0-4f0e-9a51-3c1d2e000006"),
            SPEED = UUID.fromString("5a1c7e12-49c0-4f0e-9a51-3c1d2e000007");

    /** The realm's gains on the body, and flight once ascended. */
    static void gains(ServerPlayer p, Held h) {
        Cultivation.Gains g = h.state().gains(h.spec());
        modifier(p, Attributes.MAX_HEALTH, HEALTH, g.health(), AttributeModifier.Operation.ADDITION);
        modifier(p, Attributes.ARMOR, ARMOR, g.armor(), AttributeModifier.Operation.ADDITION);
        modifier(p, Attributes.ARMOR_TOUGHNESS, TOUGHNESS, g.toughness(), AttributeModifier.Operation.ADDITION);
        modifier(p, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK, g.knockback(), AttributeModifier.Operation.ADDITION);
        modifier(p, Attributes.ATTACK_DAMAGE, DAMAGE, g.damage(), AttributeModifier.Operation.MULTIPLY_BASE);
        modifier(p, Attributes.ATTACK_SPEED, SWING, g.swing(), AttributeModifier.Operation.MULTIPLY_BASE);
        modifier(p, Attributes.MOVEMENT_SPEED, SPEED, g.speed(), AttributeModifier.Operation.MULTIPLY_BASE);
        if (h.state().ascended()) {
            if (!FLIGHT.containsKey(p.getUUID())) {
                FLIGHT.put(p.getUUID(), new boolean[] {p.getAbilities().mayfly, p.getAbilities().flying});
                p.getAbilities().mayfly = true;
                p.onUpdateAbilities();
            }
        } else if (FLIGHT.containsKey(p.getUUID())) {
            ground(p);
        }
    }

    private static void modifier(ServerPlayer p, Attribute attribute, UUID id, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier had = inst.getModifier(id);
        if (had != null && Math.abs(had.getAmount() - amount) < 1e-6) return;
        if (had != null) inst.removeModifier(id);
        if (amount != 0) inst.addTransientModifier(new AttributeModifier(id, "relicforge cultivation", amount, op));
        if (attribute == Attributes.MAX_HEALTH && p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    /** No Cultivation relic any more: the gains come off, flight goes back to what it was. */
    static void clear(ServerPlayer p) {
        for (Attribute a : List.of(Attributes.MAX_HEALTH, Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS, Attributes.KNOCKBACK_RESISTANCE,
                Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED, Attributes.MOVEMENT_SPEED)) {
            AttributeInstance inst = p.getAttribute(a);
            if (inst == null) continue;
            for (UUID id : List.of(HEALTH, ARMOR, TOUGHNESS, KNOCKBACK, DAMAGE, SWING, SPEED)) inst.removeModifier(id);
        }
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        if (FLIGHT.containsKey(p.getUUID())) ground(p);
    }

    private static void ground(ServerPlayer p) {
        boolean[] had = FLIGHT.remove(p.getUUID());
        boolean free = p.isCreative() || p.isSpectator();
        boolean mayfly = free || had != null && had[0];
        p.getAbilities().mayfly = mayfly;
        p.getAbilities().flying = mayfly && p.getAbilities().flying;
        p.onUpdateAbilities();
    }

    /** Refreshes {@code p}'s cached cultivation now (after a panel change). */
    static void refresh(ServerPlayer p) {
        Held h = find(p);
        if (h == null) return;
        HELD.put(p.getUUID(), h);
        gains(p, h);
    }

    // --- tribulations ---------------------------------------------------------------------------------------------

    /** The sky darkens over {@code p}: a tribulation begins. */
    static void begin(ServerPlayer p, RelicGenome genome, Cultivation c, CultivateSpec spec) {
        long now = p.level().getGameTime();
        Tribulation t = new Tribulation(genome, p.position(), p.level().dimension().location().toString(), c.strikes(spec), c.ascending(spec), now + GATHER);
        TRIBULATIONS.put(p.getUUID(), t);
        MEDITATING.remove(p.getUUID());
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 1.5f, 0.5f);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1f, 0.5f);
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || TRIBULATIONS.isEmpty()) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        for (Map.Entry<UUID, Tribulation> en : List.copyOf(TRIBULATIONS.entrySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(en.getKey());
            Tribulation t = en.getValue();
            if (p == null) {
                TRIBULATIONS.remove(en.getKey());
                continue;
            }
            tribulate(p, t);
        }
    }

    static void tribulate(ServerPlayer p, Tribulation t) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        Held h = HELD.get(p.getUUID());
        if (!p.isAlive() || h == null || h.genome().seed() != t.genome.seed() || !t.dim.equals(level.dimension().location().toString())
                || p.position().distanceTo(t.center) > CultivationRite.TRIBULATION_REACH) {
            fail(p, t, h);
            return;
        }
        Vec3 cloud = t.center.add(0, 10, 0);
        if (now % 4 == 0) Visuals.send(level, VfxPacket.Kind.STORM_CLOUD, t.genome, cloud, cloud, t.ascension ? 7f : 4.5f, 1);
        if (now % 10 == 0) level.sendParticles(ParticleTypes.LARGE_SMOKE, cloud.x, cloud.y, cloud.z, 20, 4, 0.6, 4, 0.01);
        if (now < t.next) return;
        t.next = now + BETWEEN;
        strike(p, t, h);
        if (--t.left > 0) return;
        TRIBULATIONS.remove(p.getUUID());
        if (p.isAlive()) succeed(p, t, h);
    }

    /** One strike: on the cultivator, shared out among allies at their side; anyone else near is struck too. */
    static void strike(ServerPlayer p, Tribulation t, Held h) {
        ServerLevel level = p.serverLevel();
        Vec3 at = p.position();
        bolt(level, at);
        double amount = p.getMaxHealth() * h.spec().strikeShare(t.ascension) * (1 + 0.04 * h.state().realm());
        List<ServerPlayer> helpers = new ArrayList<>();
        for (ServerPlayer o : level.players()) {
            if (o != p && o.isAlive() && !o.isSpectator() && o.distanceTo(p) <= CultivationRite.SHARE_REACH && Allies.of(p, o)) helpers.add(o);
        }
        double each = amount / (helpers.size() + 1);
        p.invulnerableTime = 0;
        p.hurt(level.damageSources().lightningBolt(), (float) each);
        for (ServerPlayer o : helpers) {
            o.invulnerableTime = 0;
            o.hurt(level.damageSources().lightningBolt(), (float) each);
            Visuals.send(level, VfxPacket.Kind.STORM_STRIKE, t.genome, at.add(0, 1, 0), o.getBoundingBox().getCenter(), 0.5f, 1);
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(CultivationRite.STRUCK_REACH),
                x -> x != p && x.isAlive() && !helpers.contains(x) && x.distanceTo(p) <= CultivationRite.STRUCK_REACH && harmable(p, x))) {
            e.invulnerableTime = 0;
            e.hurt(level.damageSources().lightningBolt(), (float) (e instanceof Player ? amount : amount * 2));
            Visuals.send(level, VfxPacket.Kind.STORM_STRIKE, t.genome, at.add(0, 1, 0), e.getBoundingBox().getCenter(), 0.5f, 1);
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 1, at.z, 30, 0.4, 0.8, 0.4, 0.2);
    }

    static void succeed(ServerPlayer p, Tribulation t, Held h) {
        Cultivation after = update(p, h.genome(), h.spec(), s -> s.brokeThrough(h.spec()));
        if (after == null) return;
        HELD.put(p.getUUID(), new Held(h.genome(), h.rite(), h.spec(), after));
        p.setHealth(p.getMaxHealth());
        gains(p, HELD.get(p.getUUID()));
        ServerLevel level = p.serverLevel();
        Vec3 c = p.getBoundingBox().getCenter();
        level.sendParticles(dust(REALM_RGB, 2f), c.x, c.y, c.z, 80, 1.2, 1.5, 1.2, 0);
        level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 30, 0.5, 1.5, 0.5, 0.15);
        RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.8f);
        RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1f, 0.6f);
        Component title = t.ascension ? Component.translatable("message.relicforge.rite.cultivation.ascended")
                : Component.translatable("message.relicforge.rite.cultivation.realm", Component.translatable("panel.relicforge.cultivation.realm." + after.realm()));
        Juice.banner(p, title, null, REALM_RGB, "banner");
        CodeAdvancements.award(p, "cornerstones/cultivation");
        if (t.ascension) CodeAdvancements.award(p, "cornerstones/cultivation_mythic");
    }

    /** Fled, fallen or gone: half the qi is lost, and the sky clears. */
    static void fail(ServerPlayer p, Tribulation t, @Nullable Held h) {
        TRIBULATIONS.remove(p.getUUID());
        RelicGenome genome = h != null && h.genome().seed() == t.genome.seed() ? h.genome() : t.genome;
        CultivateSpec spec = CultivateSpec.of(genome.signature().rite());
        Cultivation after = update(p, genome, spec, Cultivation::failed);
        if (after != null && h != null && h.genome().seed() == genome.seed()) HELD.put(p.getUUID(), new Held(h.genome(), h.rite(), h.spec(), after));
        RelicSounds.play(p.level(), t.center.x, t.center.y, t.center.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1f, 0.5f);
    }

    // --- cleanup -------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        Tribulation t = TRIBULATIONS.get(id);
        if (t != null && event.getEntity() instanceof ServerPlayer p) fail(p, t, HELD.get(id));
        if (event.getEntity() instanceof ServerPlayer p && FLIGHT.containsKey(id)) ground(p);
        HELD.remove(id);
        MEDITATING.remove(id);
        LAST_POS.remove(id);
    }

    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        HELD.clear();
        TRIBULATIONS.clear();
        MEDITATING.clear();
        LAST_POS.clear();
        FLIGHT.clear();
    }

    /** Whether {@code p} is under a tribulation now (tests and other systems). */
    public static boolean tribulating(Player p) {
        return TRIBULATIONS.containsKey(p.getUUID());
    }
}
