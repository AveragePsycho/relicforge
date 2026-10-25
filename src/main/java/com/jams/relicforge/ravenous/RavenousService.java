package com.jams.relicforge.ravenous;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.ravenous.Diet;
import com.jams.relicforge.core.ravenous.Hunger;
import com.jams.relicforge.core.ravenous.RavenousPanel;
import com.jams.relicforge.core.ravenous.RavenousSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.RavenousRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ravenous Edge in play (core.rite.RavenousRite, cornerstone 34). What the Edge has eaten (core.ravenous.Hunger) is on
 * its stack. Each kill is sorted into a {@link Diet} and fed to it; each hit carries its grown branches
 * ({@link #hitMultiplier} before the blow, {@link #struck} after it, both from cast.PayloadApplier).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RavenousService {
    private RavenousService() {}

    public static final String TAG = "RelicRavenous";
    static final UUID GLUT_SLOW = UUID.fromString("e1a7c3f5-29b8-4d06-8c4e-5f7a9b1d3e26");
    /** Rot and bleeding run this long. */
    static final int DOT_TICKS = 60;
    /** What the edges and the spreading rot reach from what was hit. */
    static final double SPLASH = 3;

    /** Each Edge's hunger as last read or written, by relic seed (read again when missing). */
    private static final Map<Long, Hunger> CACHE = new ConcurrentHashMap<>();
    /** Glut: stacks and when they go, by bearer. */
    private static final Map<UUID, int[]> GLUT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> GLUT_UNTIL = new ConcurrentHashMap<>();
    /** Rot and bleeding running: the target, damage a second, the relic it's from, when it stops. */
    private record Dot(LivingEntity target, CastContext ctx, double perSecond, long until) {}
    private static final List<Dot> DOTS = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Creatures the devour payload just ate (worth a meal more). */
    private static final java.util.Set<UUID> DEVOURED = ConcurrentHashMap.newKeySet();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (trigger.equals(Rite.KILL) && ctx.caster() instanceof ServerPlayer p) feed(ctx, p, rite, subject);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            Hunger h = read(stack);
            return RavenousPanel.page(h, RavenousSpec.of(rite), baneName(h));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            Hunger h = read(stack);
            Hunger after = RavenousPanel.apply(h, RavenousSpec.of(rite), action);
            if (!after.equals(h)) save(player, stack, genome.seed(), after);
        }
    };

    // --- state -----------------------------------------------------------------------------------------------

    public static Hunger read(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? Hunger.EMPTY : Hunger.fromJson(tag.getString(TAG));
    }

    static void save(Player p, ItemStack stack, long seed, Hunger h) {
        if (stack.isEmpty()) return;
        stack.getOrCreateTag().putString(TAG, h.toJson());
        CACHE.put(seed, h);
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    static Hunger hunger(CastContext ctx) {
        long seed = ctx.genome().seed();
        Hunger h = CACHE.get(seed);
        if (h != null) return h;
        h = ctx.caster() instanceof Player p ? read(ThrallService.relicStack(p, seed)) : Hunger.EMPTY;
        CACHE.put(seed, h);
        return h;
    }

    @Nullable
    static Map<String, Object> baneName(Hunger h) {
        if (h.bane().isEmpty()) return null;
        ResourceLocation id = ResourceLocation.tryParse(h.bane());
        return id == null ? Txt.lit(h.bane()) : Txt.of("entity." + id.getNamespace() + "." + id.getPath().replace('/', '.'));
    }

    // --- feeding ---------------------------------------------------------------------------------------------

    /** What kind of meal {@code e} is, or null for one it won't eat (a player). */
    @Nullable
    public static Diet diet(LivingEntity e) {
        if (e instanceof Player) return null;
        if (EffectPrimitives.boss(e)) return Diet.BOSS;
        if (e instanceof com.jams.relicforge.entity.Facsimile) return Diet.FACSIMILE;
        if (com.jams.relicforge.blight.Blight.get(e) != null) return Diet.BLIGHT;
        MobType type = e.getMobType();
        if (type == MobType.UNDEAD) return Diet.UNDEAD;
        if (type == MobType.ILLAGER) return Diet.ILLAGER;
        if (type == MobType.ARTHROPOD && !(e instanceof Endermite)) return Diet.ARTHROPOD;
        if (type == MobType.WATER) return Diet.AQUATIC;
        if (e instanceof EnderMan || e instanceof Endermite || e instanceof Shulker || e instanceof EnderDragon || e.level().dimension() == Level.END) {
            return Diet.ENDER;
        }
        if (e.fireImmune() || e.level().dimension() == Level.NETHER) return Diet.NETHER;
        return Diet.BEAST;
    }

    static void feed(CastContext ctx, ServerPlayer p, Rite rite, LivingEntity meal) {
        Diet d = diet(meal);
        if (d == null) return;
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        RavenousSpec spec = RavenousSpec.of(rite);
        Hunger h = read(stack);
        int meals = spec.meals(d, h.favourite(), p.getRandom().nextBoolean());
        if (DEVOURED.remove(meal.getUUID())) meals++;
        int before = h.open().size();
        int levelBefore = h.level(d, spec.feed());
        String boss = BuiltInRegistries.ENTITY_TYPE.getKey(meal.getType()).toString();
        Hunger after = h.ate(d, meals, spec.feed(), spec.branches(), boss);
        if (spec.finalForm() && after.form().isEmpty() && after.total() >= spec.finalMeals()) {
            after = after.formed();
            Juice.banner(p, Component.translatable("message.relicforge.ravenous.form"),
                    Component.translatable("panel.relicforge.ravenous.form." + after.form()), RavenousPanel.FORM_RGB, "ready");
        }
        if (after.equals(h)) return;
        save(p, stack, ctx.genome().seed(), after);
        if (after.open().size() > before) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/ravenous");
        if (!after.form().isEmpty() && h.form().isEmpty()) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/ravenous_mythic");
        // Its belly just filled enough to gorge: a hungry growl (the gorge press is ready).
        if (after.canGorge() && !h.canGorge()) {
            p.playNotifySound(SoundEvents.WOLF_GROWL, SoundSource.PLAYERS, 0.7f, 0.6f);
            Juice.sound(p, "ready", 0.7f, 0.6f);
        }
        // It grew: a gulp, louder for a new branch.
        if (after.open().size() > before) {
            p.playNotifySound(SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 1f, 0.5f);
            p.playNotifySound(SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.PLAYERS, 0.35f, 1.6f);
        } else if (after.level(d, spec.feed()) > levelBefore) {
            p.playNotifySound(SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 1f, 0.7f);
        }
        ctx.level().sendParticles(ParticleTypes.DAMAGE_INDICATOR, meal.getX(), meal.getY() + meal.getBbHeight() * 0.5, meal.getZ(), 6, 0.3, 0.3, 0.3, 0.1);

        if (spec.glut()) {
            int[] g = GLUT.computeIfAbsent(p.getUUID(), k -> new int[1]);
            g[0] = Math.min(RavenousSpec.GLUT_MAX, g[0] + 1);
            GLUT_UNTIL.put(p.getUUID(), ctx.level().getGameTime() + RavenousSpec.GLUT_TICKS);
            slow(p, g[0]);
        }
        // Plunder: an illager-fed Edge sometimes leaves emeralds.
        int plunder = after.level(Diet.ILLAGER, spec.feed());
        if (plunder > 0 && p.getRandom().nextDouble() < RavenousSpec.PLUNDER_CHANCE * plunder * mult(after, spec, Diet.ILLAGER)) {
            meal.spawnAtLocation(new ItemStack(Items.EMERALD, 1 + p.getRandom().nextInt(plunder)));
        }
    }

    private static void slow(ServerPlayer p, int stacks) {
        AttributeInstance a = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a == null) return;
        a.removeModifier(GLUT_SLOW);
        if (stacks > 0) a.addTransientModifier(new AttributeModifier(GLUT_SLOW, "Glut", -RavenousSpec.GLUT_SLOW * stacks, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    // --- hits ------------------------------------------------------------------------------------------------

    @Nullable
    private static RavenousSpec spec(CastContext ctx) {
        Rite rite = ctx.genome().signature().rite();
        return rite.kind().equals(RavenousRite.ID) ? RavenousSpec.of(rite) : null;
    }

    /** How much harder a branch works: fused, and in its final form. */
    static double mult(Hunger h, RavenousSpec spec, Diet d) {
        double m = 1;
        if (spec.fusion() && h.fused().contains(d)) m *= RavenousSpec.FUSED;
        if (spec.finalForm() && !h.form().isEmpty()) m *= RavenousSpec.FINAL_BRANCHES;
        return m;
    }

    /** Before a blow of the relic: its bane, its final form and glut. */
    public static double hitMultiplier(CastContext ctx, LivingEntity target) {
        RavenousSpec spec = spec(ctx);
        if (spec == null) return 1;
        Hunger h = hunger(ctx);
        double m = 1;
        int bane = h.level(Diet.BOSS, spec.feed());
        if (bane > 0) {
            boolean named = BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).toString().equals(h.bane());
            m *= 1 + (named ? RavenousSpec.BANE : RavenousSpec.BANE_ALL) * bane * mult(h, spec, Diet.BOSS);
        }
        if (spec.finalForm() && !h.form().isEmpty()) m *= 1 + RavenousSpec.FINAL_HIT;
        if (spec.glut() && ctx.caster() != null) {
            int[] g = GLUT.get(ctx.caster().getUUID());
            if (g != null) m *= 1 + RavenousSpec.GLUT_HIT * g[0];
        }
        return m;
    }

    /** After a blow of the relic that dealt {@code dealt}: every grown branch's own work. */
    public static void struck(CastContext ctx, LivingEntity target, double dealt) {
        struck(ctx, target, dealt, 1);
    }

    /** As {@link #struck(CastContext, LivingEntity, double)}, every branch working {@code boost} times as hard (a gorge). */
    static void struck(CastContext ctx, LivingEntity target, double dealt, double boost) {
        if (dealt <= 0) return;
        RavenousSpec spec = spec(ctx);
        if (spec == null) return;
        Hunger h = hunger(ctx);
        if (h.open().isEmpty()) return;
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        for (String id : h.open()) {
            Diet d = Diet.byId(id);
            int lv = h.level(d, spec.feed());
            if (lv <= 0) continue;
            double m = mult(h, spec, d) * lv * boost;
            switch (d) {
                case UNDEAD -> {
                    VariantHealth.heal(caster, (float) (dealt * RavenousSpec.DRAIN * m));
                    level.sendParticles(ParticleTypes.SOUL, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 3, 0.2, 0.2, 0.2, 0.02);
                }
                case FACSIMILE -> {
                    LivingEntity other = neighbour(caster, target);
                    if (other != null) {
                        Juice.quietly(() -> AfflictionService.damage(ctx, other, dealt * RavenousSpec.EDGE * m));
                        level.sendParticles(ParticleTypes.SWEEP_ATTACK, other.getX(), other.getY() + other.getBbHeight() * 0.5, other.getZ(), 1, 0, 0, 0, 0);
                    }
                }
                case BLIGHT -> {
                    rot(ctx, target, dealt * RavenousSpec.ROT * m);
                    LivingEntity other = neighbour(caster, target);
                    if (other != null) rot(ctx, other, dealt * RavenousSpec.ROT * m);
                }
                case BEAST -> rot(ctx, target, dealt * RavenousSpec.BLEED * m);
                case ARTHROPOD -> target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, (int) (20 * RavenousSpec.SLOW_SECONDS * m), lv - 1));
                case AQUATIC -> {
                    if (!EffectPrimitives.boss(target)) {
                        Vec3 to = caster.position().subtract(target.position()).normalize().scale(RavenousSpec.PULL * m);
                        target.push(to.x, 0.05, to.z);
                        target.hurtMarked = true;
                    }
                }
                case NETHER -> target.setSecondsOnFire((int) Math.ceil(RavenousSpec.BRAND_SECONDS * m));
                case ENDER -> {
                    if (!EffectPrimitives.boss(target) && caster.getRandom().nextDouble() < RavenousSpec.RIFT_CHANCE * m) {
                        target.randomTeleport(target.getX() + caster.getRandom().nextInt(9) - 4, target.getY(), target.getZ() + caster.getRandom().nextInt(9) - 4, true);
                    }
                }
                default -> {}
            }
        }
    }

    @Nullable
    private static LivingEntity neighbour(LivingEntity caster, LivingEntity target) {
        LivingEntity best = null;
        double bestD = SPLASH * SPLASH;
        for (LivingEntity e : target.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(SPLASH),
                e -> e != target && e != caster && e.isAlive() && Allies.foe(caster, e))) {
            double d = e.distanceToSqr(target);
            if (d < bestD) {
                best = e;
                bestD = d;
            }
        }
        return best;
    }

    private static void rot(CastContext ctx, LivingEntity target, double total) {
        if (total <= 0) return;
        DOTS.add(new Dot(target, ctx, total / (DOT_TICKS / 20.0), ctx.level().getGameTime() + DOT_TICKS));
    }

    /** The devour payload: what it hits, if badly hurt, is eaten whole. */
    public static void devour(CastContext ctx, LivingEntity target, EffectSpec e) {
        if (!target.isAlive() || target instanceof Player || EffectPrimitives.boss(target) || !Allies.foe(ctx.caster(), target)) return;
        if (target.getHealth() > target.getMaxHealth() * e.num("below", RavenousSpec.DEVOUR_BELOW)) return;
        DEVOURED.add(target.getUUID());
        if (AfflictionService.damage(ctx, target, VariantHealth.current(target) + 20)) {
            VariantHealth.heal(ctx.caster(), 2);
            ctx.level().sendParticles(ParticleTypes.DAMAGE_INDICATOR, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 10, 0.3, 0.3, 0.3, 0.2);
            ctx.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 1f, 0.6f);
        }
        if (target.isAlive()) DEVOURED.remove(target.getUUID());
    }

    // --- the gorge press (polish P10) ----------------------------------------------------------------------------

    /** Whether {@code genome} is a Ravenous Edge whose belly holds enough to gorge. */
    public static boolean canGorge(ServerPlayer p, RelicGenome genome) {
        if (!genome.signature().rite().kind().equals(RavenousRite.ID)) return false;
        return read(ThrallService.relicStack(p, genome.seed())).canGorge();
    }

    /**
     * Gorge: the Edge spends its belly in one bite at what's in front of its bearer, every grown branch working
     * {@link Hunger#gorgePower} times as hard on each. False (and nothing spent) with nothing in reach.
     */
    public static boolean gorge(ServerPlayer p, RelicGenome genome) {
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        Hunger h = read(stack);
        if (!h.canGorge()) return false;
        Vec3 look = p.getLookAngle();
        Vec3 eye = p.getEyePosition();
        List<LivingEntity> bitten = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(RavenousSpec.GORGE_REACH),
                e -> e != p && e.isAlive() && Allies.foe(p, e) && e.distanceTo(p) <= RavenousSpec.GORGE_REACH
                        && e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > 0.35);
        if (bitten.isEmpty()) return false;
        CastContext ctx = CastContext.of(p, genome, 1);
        save(p, stack, genome.seed(), h.gorged());
        double power = Hunger.gorgePower(h.belly());
        double dealt = ctx.profile().damage() * RavenousSpec.GORGE_DAMAGE * (power / RavenousSpec.GORGE);
        ServerLevel level = p.serverLevel();
        for (LivingEntity e : bitten) {
            AfflictionService.damage(ctx, e, dealt);
            struck(ctx, e, dealt, power);
            level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 8, 0.3, 0.3, 0.3, 0.15);
        }
        // The bite: jaws closing across the front, a gulp and a snarl.
        Vec3 mouth = eye.add(look.scale(1.6));
        for (int i = -3; i <= 3; i++) {
            Vec3 side = new Vec3(-look.z, 0, look.x).normalize().scale(i * 0.35);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, mouth.x + side.x, mouth.y + 0.5, mouth.z + side.z, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, mouth.x + side.x, mouth.y - 0.5, mouth.z + side.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.RAVAGER_ATTACK, SoundSource.PLAYERS, 1f, 0.8f);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 1f, 0.5f);
        return true;
    }

    // --- ticks and housekeeping ------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long now = server.overworld().getGameTime();
        if (now % 20 == 0) {
            for (Dot d : DOTS) {
                long at = d.target().level().getGameTime();
                if (at > d.until() || !d.target().isAlive()) {
                    DOTS.remove(d);
                    continue;
                }
                Juice.quietly(() -> AfflictionService.damage(d.ctx(), d.target(), d.perSecond()));
            }
        }
        if (now % 10 == 0) {
            for (Map.Entry<UUID, Long> en : GLUT_UNTIL.entrySet()) {
                if (en.getValue() > now) continue;
                GLUT_UNTIL.remove(en.getKey());
                GLUT.remove(en.getKey());
                ServerPlayer p = server.getPlayerList().getPlayer(en.getKey());
                if (p != null) slow(p, 0);
            }
        }
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GLUT.remove(event.getEntity().getUUID());
        GLUT_UNTIL.remove(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer p) slow(p, 0);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        CACHE.clear();
        GLUT.clear();
        GLUT_UNTIL.clear();
        DOTS.clear();
        DEVOURED.clear();
    }
}
