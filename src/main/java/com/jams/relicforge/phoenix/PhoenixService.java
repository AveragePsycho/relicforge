package com.jams.relicforge.phoenix;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.phoenix.Ashes;
import com.jams.relicforge.core.phoenix.PhoenixPanel;
import com.jams.relicforge.core.phoenix.PhoenixRules;
import com.jams.relicforge.core.phoenix.PhoenixSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.PhoenixRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Phoenix in play (core.rite.PhoenixRite, cornerstone 36). Its state (core.phoenix.Ashes) lives on the relic stack;
 * Ashen lives on the player (persistent data, so a relog keeps it and a death ends it).
 * <ul>
 *   <li>A fatal blow ({@link #HANDLER}'s fatal): if the relic is awake and its bearer isn't Ashen, they burst into flame
 *       at full health where they fell, the fire scorching their foes, and the relic sleeps; they're Ashen.</li>
 *   <li>Every second ({@link #tick}): the sleep runs down while the relic sits in its bearer's core (online play only);
 *       Ashen runs down, drains hunger, and water burns; sneaking beside a nest ends it early for an ember.</li>
 *   <li>Blows on its bearer ({@link #hurt}): the ash's resistances.</li>
 *   <li>A night slept through ({@link #woke}): the embers go out.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PhoenixService {
    private PhoenixService() {}

    /** On the relic stack: its ashes as JSON (core.phoenix.Ashes). */
    public static final String TAG = "RelicPhoenix";
    /** In a player's persistent data: ticks still Ashen. */
    static final String ASHEN = "RelicforgeAshen";
    static final UUID ASHEN_HEALTH = UUID.fromString("5d0f3c3e-62a1-4c8e-9f3a-7a1e0b36c2d4");
    static final int FLAME_RGB = PhoenixPanel.FLAME_RGB, ASH_RGB = PhoenixPanel.ASH_RGB;
    /** Sleep counted but not yet written to the stack, per player and relic: written each minute and on leaving. */
    private static final Map<UUID, Map<Long, Integer>> SLEPT = new ConcurrentHashMap<>();
    /** Each player's hottest embers right now (refreshed every second), for their hits. */
    private static final Map<UUID, Integer> EMBERS = new ConcurrentHashMap<>();
    /** Hunger already counted each tick (vanilla's exhaustion level), so Ashen's extra drain is only on what's new. */
    private static final Map<UUID, Float> EXHAUSTION = new ConcurrentHashMap<>();
    /** Seconds each Ashen player has sneaked beside a nest. */
    private static final Map<UUID, Integer> NESTING = new ConcurrentHashMap<>();

    /** Smouldering creatures (the cinder payload): until when, how much a second, and the hit that lit them. */
    private record Smoulder(long until, double perSecond, CastContext ctx) {}

    private static final Map<UUID, Smoulder> SMOULDERING = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public boolean fatal(CastContext ctx, Rite rite) {
            return ctx.caster() instanceof ServerPlayer p && rise(p, ctx, rite);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            flush(player);
            return PhoenixPanel.page(read(stack), PhoenixSpec.of(rite), ashenLeft(player));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            Ashes a = read(stack);
            Ashes after = PhoenixPanel.apply(a, action);
            if (!after.equals(a)) {
                write(stack, after);
                SpatialCore.get(player).ifPresent(SpatialCore::markContentsDirty);
            }
        }
    };

    // --- the relic's state -----------------------------------------------------------------------------------

    public static Ashes read(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? Ashes.FRESH : Ashes.fromJson(tag.getString(TAG));
    }

    public static void write(ItemStack stack, Ashes a) {
        stack.getOrCreateTag().putString(TAG, a.toJson());
    }

    /** The Phoenix relics in {@code p}'s core, muted ones too (a sleeping relic sleeps on wherever it's seated). */
    private static List<RelicGenome> seated(Player p) {
        List<RelicGenome> out = new ArrayList<>();
        SpatialCore.get(p).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome g = core.genome(i);
                if (g != null && g.signature().rite().kind().equals(PhoenixRite.ID)) out.add(g);
            }
        });
        return out;
    }

    /** Writes the sleep counted so far onto each of {@code p}'s relics. */
    static void flush(Player p) {
        Map<Long, Integer> slept = SLEPT.remove(p.getUUID());
        if (slept == null || slept.isEmpty()) return;
        boolean any = false;
        for (Map.Entry<Long, Integer> e : slept.entrySet()) {
            ItemStack stack = ThrallService.relicStack(p, e.getKey());
            if (stack.isEmpty()) continue;
            write(stack, read(stack).slept(e.getValue()));
            any = true;
        }
        if (any) SpatialCore.get(p).ifPresent(SpatialCore::markContentsDirty);
    }

    // --- rebirth ---------------------------------------------------------------------------------------------

    /** A blow is killing {@code p}: whether the Phoenix takes the death. */
    static boolean rise(ServerPlayer p, CastContext ctx, Rite rite) {
        if (ashen(p)) return false; // dying while Ashen is final
        DamageSource source = p.getLastDamageSource();
        // Never against /kill or the void, and never in a duel (it's to the death).
        if (source != null && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (com.jams.relicforge.effect.DuelService.duelling(p)) return false;
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return false;
        flush(p);
        Ashes a = read(stack);
        if (a.asleep()) return false;
        PhoenixSpec spec = PhoenixSpec.of(rite);
        Ashes after = a.reborn(spec.sleepTicks(), source == null ? "" : cause(source), spec.gifts());
        write(stack, after);
        SpatialCore.get(p).ifPresent(SpatialCore::markContentsDirty);
        EMBERS.merge(p.getUUID(), after.embers(), Math::max);

        // Ashen first, so "full health" is the halved max.
        p.getPersistentData().putInt(ASHEN, spec.ashenTicks());
        applyAshen(p);
        p.clearFire();
        for (MobEffectInstance fx : new ArrayList<>(p.getActiveEffects())) {
            if (!fx.getEffect().isBeneficial()) p.removeEffect(fx.getEffect());
        }
        p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 100, 0, false, false));
        p.addEffect(new MobEffectInstance(com.jams.relicforge.registry.ModEffects.ASHEN.get(), spec.ashenTicks(), 0, false, false, true));
        p.setHealth(p.getMaxHealth());
        p.invulnerableTime = 40;
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked = true;

        burst(p, ctx, spec, after.embers());
        boolean kindred = false;
        if (spec.allyHeal() > 0) {
            for (LivingEntity ally : Allies.near(p, p.position(), PhoenixRite.ALLY_RADIUS)) {
                if (ally == p || ashen(ally)) continue;
                VariantHealth.heal(ally, VariantHealth.max(ally) * spec.allyHeal());
                Visuals.heal(ctx, ally);
                kindred |= ally instanceof ServerPlayer;
            }
        }
        com.jams.relicforge.juice.Juice.banner(p, Component.translatable("message.relicforge.phoenix.reborn"), null, FLAME_RGB, null);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/phoenix");
        // Mythic: risen with a crew-mate in the fire's healing (the rebirth's own banner already says it).
        if (kindred) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/phoenix_mythic");
        return true;
    }

    /** The fire its bearer rises in: what's after them, or fair game, burns. */
    private static void burst(ServerPlayer p, CastContext ctx, PhoenixSpec spec, int embers) {
        ServerLevel level = p.serverLevel();
        Vec3 at = p.position();
        double r = spec.burstRadius();
        double amount = ctx.profile().damage() * spec.burstShare() * spec.heat(embers);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r), e -> e != p && e.isAlive())) {
            if (e.distanceToSqr(at) > r * r || !scorches(p, e)) continue;
            AfflictionService.damage(ctx, e, amount, "scalding");
            e.setSecondsOnFire(4 + embers);
        }
        Visuals.tinted(level, FLAME_RGB, PowerCue.REVIVE, at, at, (float) r, 0);
        for (int ring = 0; ring < 3; ring++) {
            double rr = r * (0.4 + 0.3 * ring);
            for (int i = 0; i < 24; i++) {
                double a = Math.PI * 2 * i / 24 + ring * 0.3;
                level.sendParticles(ParticleTypes.FLAME, at.x + Math.cos(a) * rr, at.y + 0.2, at.z + Math.sin(a) * rr, 1, 0, 0.05, 0, 0.02);
            }
        }
        level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 1, at.z, 18, 0.6, 0.8, 0.6, 0.1);
        level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 1, at.z, 60, 0.3, 1.2, 0.3, 0.05);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.3, at.z, 20, 0.6, 0.1, 0.6, 0.02);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.8f, 0.6f);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0f, 0.6f);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    /** What the rebirth's fire burns: monsters, anything after its bearer, players they may fight. Never a friend or a villager. */
    private static boolean scorches(ServerPlayer p, LivingEntity e) {
        if (!Allies.foe(p, e)) return false;
        return e instanceof Enemy || (e instanceof Mob m && m.getTarget() == p) || e instanceof Player;
    }

    /** What killed (or struck) its bearer, as the ash keeps it: a creature by type, else the kind of harm. */
    static String cause(DamageSource source) {
        if (source.getEntity() instanceof LivingEntity attacker) {
            var key = ForgeRegistries.ENTITY_TYPES.getKey(attacker.getType());
            if (key != null) return "by:" + key;
        }
        return PhoenixPanel.kindOf(source.getMsgId());
    }

    // --- Ashen -----------------------------------------------------------------------------------------------

    /** Whether {@code e} is Ashen (unhealed by others' relics; dying is final). */
    public static boolean ashen(@Nullable LivingEntity e) {
        return e instanceof Player p && p.getPersistentData().getInt(ASHEN) > 0;
    }

    /** Whether {@code healer}'s power may heal {@code target}: never someone else's Ashen body. */
    public static boolean mayHeal(LivingEntity healer, LivingEntity target) {
        return healer == target || !ashen(target);
    }

    static int ashenLeft(Player p) {
        return Math.max(0, p.getPersistentData().getInt(ASHEN));
    }

    private static void applyAshen(Player p) {
        AttributeInstance max = p.getAttribute(Attributes.MAX_HEALTH);
        if (max == null || max.getModifier(ASHEN_HEALTH) != null) return;
        max.addTransientModifier(new AttributeModifier(ASHEN_HEALTH, "Ashen", PhoenixRules.ASHEN_HEALTH - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    private static void endAshen(Player p) {
        p.getPersistentData().remove(ASHEN);
        p.removeEffect(com.jams.relicforge.registry.ModEffects.ASHEN.get());
        AttributeInstance max = p.getAttribute(Attributes.MAX_HEALTH);
        if (max != null) max.removeModifier(ASHEN_HEALTH);
        NESTING.remove(p.getUUID());
        EXHAUSTION.remove(p.getUUID());
        if (p.level() instanceof ServerLevel level) {
            Vec3 c = p.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.FLAME, c.x, c.y, c.z, 14, 0.3, 0.5, 0.3, 0.02);
            RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.5f, 1.5f);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !p.isAlive()) return;
        if (ashen(p)) ashenTick(p);
        if (p.tickCount % 20 != 0) return;
        // The sleep runs down while the relic sits in the core of a player who's online, and nothing else shortens it.
        int hottest = 0;
        for (RelicGenome g : seated(p)) {
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            Ashes a = read(stack);
            hottest = Math.max(hottest, a.embers());
            if (!a.asleep()) continue;
            Map<Long, Integer> mine = SLEPT.computeIfAbsent(p.getUUID(), k -> new ConcurrentHashMap<>());
            int counted = mine.merge(g.seed(), 20, Integer::sum);
            if (counted >= 1200 || counted >= a.sleepTicks()) {
                mine.remove(g.seed());
                Ashes after = a.slept(counted);
                write(stack, after);
                SpatialCore.get(p).ifPresent(SpatialCore::markContentsDirty);
                if (!after.asleep()) woken(p);
            }
        }
        if (hottest > 0) EMBERS.put(p.getUUID(), hottest);
        else EMBERS.remove(p.getUUID());
    }

    /** The relic woke: a breath of flame where its bearer stands. */
    private static void woken(ServerPlayer p) {
        Vec3 c = p.getBoundingBox().getCenter();
        p.serverLevel().sendParticles(ParticleTypes.FLAME, c.x, c.y, c.z, 10, 0.25, 0.4, 0.25, 0.01);
        com.jams.relicforge.juice.Juice.sound(p, "ready", 0.7f, 0.8f);
    }

    private static void ashenTick(ServerPlayer p) {
        CompoundTag data = p.getPersistentData();
        // Hunger: every bit of exhaustion counted twice more.
        float now = p.getFoodData().getExhaustionLevel();
        Float last = EXHAUSTION.put(p.getUUID(), now);
        if (last != null) {
            float spent = now >= last ? now - last : now + 4 - last;
            if (spent > 0 && spent < 4) p.causeFoodExhaustion((float) (spent * (PhoenixRules.ASHEN_HUNGER - 1)));
            EXHAUSTION.put(p.getUUID(), p.getFoodData().getExhaustionLevel());
        }
        if (p.tickCount % 20 != 0) return;
        applyAshen(p); // a relog or a respawn of the attribute map loses transient modifiers
        int left = data.getInt(ASHEN) - 20;
        if (left <= 0) {
            endAshen(p);
            return;
        }
        data.putInt(ASHEN, left);
        // Its tell: an icon with the time left (polish P10), kept in step with the state each second (milk can't end it).
        p.addEffect(new MobEffectInstance(com.jams.relicforge.registry.ModEffects.ASHEN.get(), left + 20, 0, false, false, true));
        ServerLevel level = p.serverLevel();
        Vec3 c = p.getBoundingBox().getCenter();
        if (p.tickCount % 60 == 0) level.sendParticles(ParticleTypes.ASH, c.x, c.y, c.z, 6, 0.3, 0.5, 0.3, 0.01);
        // Water and rain hurt the ash.
        if (p.isInWaterRainOrBubble() && !p.isCreative() && !p.isSpectator()) {
            p.hurt(ModDamageTypes.source(level, ModDamageTypes.STEAM, null), PhoenixRules.WATER_HURT);
            level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.4, c.z, 4, 0.3, 0.3, 0.3, 0.02);
            RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.4f, 1.4f);
        }
        nestTick(p);
    }

    /** Sneaking beside a nest (a lit campfire on a hay bale) for a few seconds ends Ashen, for an ember. */
    private static void nestTick(ServerPlayer p) {
        BlockPos nest = p.isShiftKeyDown() ? nestNear(p) : null;
        if (nest == null) {
            NESTING.remove(p.getUUID());
            return;
        }
        ServerLevel level = p.serverLevel();
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, nest.getX() + 0.5, nest.getY() + 0.8, nest.getZ() + 0.5, 1, 0.1, 0.1, 0.1, 0.01);
        int seconds = NESTING.merge(p.getUUID(), 1, Integer::sum);
        if (seconds < PhoenixRules.NEST_SECONDS) return;
        NESTING.remove(p.getUUID());
        for (RelicGenome g : seated(p)) {
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            Ashes a = read(stack);
            if (a.embers() <= 0) continue;
            write(stack, a.spentEmber());
            SpatialCore.get(p).ifPresent(SpatialCore::markContentsDirty);
            endAshen(p);
            level.sendParticles(ParticleTypes.FLAME, nest.getX() + 0.5, nest.getY() + 1, nest.getZ() + 0.5, 30, 0.3, 0.6, 0.3, 0.04);
            RelicSounds.play(level, nest.getX() + 0.5, nest.getY() + 0.5, nest.getZ() + 0.5, SoundEvents.BLAZE_AMBIENT, SoundSource.PLAYERS, 0.6f, 1.6f);
            return;
        }
        // No ember to spend: the nest only smokes.
        com.jams.relicforge.juice.Juice.sound(p, "refuse", 1f, 0.6f);
    }

    @Nullable
    private static BlockPos nestNear(ServerPlayer p) {
        BlockPos feet = p.blockPosition();
        int reach = (int) Math.ceil(PhoenixRules.NEST_REACH);
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-reach, -1, -reach), feet.offset(reach, 1, reach))) {
            BlockState s = p.level().getBlockState(pos);
            if (s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT) && p.level().getBlockState(pos.below()).is(Blocks.HAY_BLOCK)
                    && pos.getCenter().distanceToSqr(p.position()) <= PhoenixRules.NEST_REACH * PhoenixRules.NEST_REACH + 1) {
                return pos.immutable();
            }
        }
        return null;
    }

    // --- blows and rest --------------------------------------------------------------------------------------

    /** The ash: blows of a kind (or from a creature) that killed its bearer before land softer. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getAmount() <= 0) return;
        String cause = null;
        double mult = 1;
        for (RelicGenome g : seated(p)) {
            PhoenixSpec spec = PhoenixSpec.of(g.signature().rite());
            if (!spec.gifts()) continue;
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            if (cause == null) cause = cause(event.getSource());
            mult = Math.min(mult, spec.resistMultiplier(read(stack).records(cause)));
        }
        if (mult < 1) event.setAmount((float) (event.getAmount() * mult));
    }

    @SubscribeEvent
    public static void woke(PlayerWakeUpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.wakeImmediately() || !p.level().isDay()) return;
        boolean any = false;
        for (RelicGenome g : seated(p)) {
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            Ashes a = read(stack);
            if (a.embers() == 0) continue;
            write(stack, a.rested());
            any = true;
        }
        if (any) {
            EMBERS.remove(p.getUUID());
            SpatialCore.get(p).ifPresent(SpatialCore::markContentsDirty);
        }
    }

    /** A death ends Ashen (and a death while Ashen stays one: CrewDowned and Revival ask {@link #ashen} first). */
    @SubscribeEvent
    public static void cloned(PlayerEvent.Clone event) {
        if (event.isWasDeath()) event.getEntity().getPersistentData().remove(ASHEN);
    }

    @SubscribeEvent
    public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (ashen(event.getEntity())) applyAshen(event.getEntity());
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        flush(event.getEntity());
        UUID id = event.getEntity().getUUID();
        EMBERS.remove(id);
        EXHAUSTION.remove(id);
        NESTING.remove(id);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) flush(p);
        SLEPT.clear();
        EMBERS.clear();
        EXHAUSTION.clear();
        NESTING.clear();
        SMOULDERING.clear();
    }

    // --- the entries -----------------------------------------------------------------------------------------

    /**
     * What a relic hit by {@code ctx} deals, multiplied (PayloadApplier): last_flame burns hotter at low health (and
     * sets what it hits alight), and a fire relic's hits burn hotter with its caster's embers.
     */
    public static double hitMultiplier(CastContext ctx, LivingEntity target) {
        LivingEntity caster = ctx.caster();
        double mult = 1;
        if (ctx.genome().activeMotifs().contains(PhoenixRite.LAST_FLAME)) {
            double hot = PhoenixRules.lastFlame(caster.getHealth() / Math.max(1, caster.getMaxHealth()));
            if (hot > 1) {
                mult *= hot;
                target.setSecondsOnFire(3);
            }
        }
        Integer embers = EMBERS.get(caster.getUUID());
        if (embers != null && embers > 0 && ctx.genome().elements().contains("fire")) mult *= 1 + PhoenixRules.EMBER_HEAT * embers;
        return mult;
    }

    /** The cinder payload: {@code target} smoulders, a share of the hit a second, hotter with its caster's embers. */
    public static void cinder(CastContext ctx, LivingEntity target, EffectSpec e) {
        if (!target.isAlive() || target == ctx.caster()) return;
        int embers = EMBERS.getOrDefault(ctx.caster().getUUID(), 0);
        double perSecond = ctx.profile().damage() * e.num("share", PhoenixRules.CINDER_SHARE) * ctx.intensity() * (1 + PhoenixRules.EMBER_HEAT * embers);
        long until = target.level().getGameTime() + Math.round(e.num("seconds", PhoenixRules.CINDER_SECONDS) * 20);
        SMOULDERING.merge(target.getUUID(), new Smoulder(until, perSecond, ctx),
                (a, b) -> b.perSecond >= a.perSecond ? b : new Smoulder(Math.max(a.until, b.until), a.perSecond, a.ctx));
        target.setSecondsOnFire(2);
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SMOULDERING.isEmpty() || event.getServer().getTickCount() % 20 != 0) return;
        var it = SMOULDERING.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            Smoulder s = en.getValue();
            ServerLevel level = s.ctx.level();
            net.minecraft.world.entity.Entity found = level.getEntity(en.getKey());
            if (!(found instanceof LivingEntity target) || !target.isAlive() || level.getGameTime() >= s.until || target.isInWaterRainOrBubble()) {
                it.remove();
                continue;
            }
            Vec3 c = target.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.SMALL_FLAME, c.x, c.y, c.z, 5, target.getBbWidth() * 0.3, target.getBbHeight() * 0.3,
                    target.getBbWidth() * 0.3, 0.01);
            level.sendParticles(ParticleTypes.ASH, c.x, c.y + 0.3, c.z, 3, 0.2, 0.2, 0.2, 0.01);
            com.jams.relicforge.juice.Juice.quietly(() -> AfflictionService.damage(s.ctx, target, s.perSecond, "scalding"));
        }
    }

    /** The relic's tooltip (client side too: it reads the stack): sleeping ash and the play left, or embers. */
    public static void tooltip(ItemStack stack, RelicGenome genome, List<Component> tooltip) {
        if (!genome.signature().rite().kind().equals(PhoenixRite.ID)) return;
        Ashes a = read(stack);
        if (a.asleep()) {
            tooltip.add(Component.translatable("tooltip.relicforge.phoenix.asleep", PhoenixRules.clock(a.sleepTicks())).withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.relicforge.phoenix.awake").withStyle(ChatFormatting.GOLD));
        }
        if (a.embers() > 0) tooltip.add(Component.translatable("tooltip.relicforge.phoenix.embers", a.embers()).withStyle(ChatFormatting.RED));
    }
}
