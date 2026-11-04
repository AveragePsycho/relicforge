package com.jams.relicforge.research;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.research.Oddity;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.core.research.TitleTheme;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Research (rf398): what worn title quirks do that the artifact language can't ({@link Oddity}). Creatures that ignore,
 * fear, follow or resent the wearer; villagers who sell to them dearer or cheaper; a trace of particles where they go;
 * a habit of sound; and how far the Ledger's Hunted risk notices them. Quirks only, never boons: they can't be turned off
 * by a conduct.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class TitleOddities {
    private TitleOddities() {}

    /** How near creatures have to be for an attitude (blocks). */
    static final double NEAR = 16;
    /** A creature the wearer hurt in this long can still go for them, whatever its attitude (ticks). */
    static final int PROVOKED = 200;

    private record Cached(long at, List<Oddity> oddities) {}

    private static final Map<UUID, Cached> CACHE = new HashMap<>();

    /** The oddities of the titles {@code p} wears now (worked out again every couple of seconds). */
    public static List<Oddity> of(ServerPlayer p) {
        long now = p.server.overworld().getGameTime();
        Cached c = CACHE.get(p.getUUID());
        if (c != null && now - c.at() < 40) return c.oddities();
        List<Oddity> out = new ArrayList<>();
        // New Leaf, Hollow: every quirk of every title held.
        for (Title t : TitleLoadout.hollow(p) ? Research.held(p) : Research.wearing(p)) {
            TitleTheme theme = RelicContent.titles().get(t.theme());
            if (theme == null) continue;
            for (int q : t.quirks()) {
                if (q < 0 || q >= theme.quirks().size()) continue;
                Oddity o = theme.quirks().get(q).oddity();
                if (o != null) out.add(o);
            }
        }
        CACHE.put(p.getUUID(), new Cached(now, List.copyOf(out)));
        return out;
    }

    /** Titles changed: work the oddities out again next time. */
    static void forget(UUID id) {
        CACHE.remove(id);
    }

    /** How much further (or nearer) the Hunted risk reaches for {@code p}: 1 plus their notice quirks' shares. */
    public static double notice(ServerPlayer p) {
        double f = 1;
        for (Oddity o : of(p)) if (o.type() == Oddity.Type.NOTICE) f += o.share();
        return Math.max(0.25, f);
    }

    // --- attitudes -------------------------------------------------------------------------------------------------

    /** Whether {@code e} is what an attitude's {@code mob} names: an id, a #tag, or @bearer / @blight / @animal. */
    static boolean matches(LivingEntity e, String mob) {
        if (mob.isEmpty()) return false;
        if (mob.equals("@animal")) return e instanceof Animal;
        if (mob.equals("@blight")) return com.jams.relicforge.blight.Blight.get(e) != null;
        if (mob.equals("@bearer")) return com.jams.relicforge.bearer.RelicBearer.get(e).filter(com.jams.relicforge.bearer.RelicBearer::bears).isPresent();
        if (mob.startsWith("#")) {
            ResourceLocation id = ResourceLocation.tryParse(mob.substring(1));
            return id != null && e.getType().is(TagKey.create(Registries.ENTITY_TYPE, id));
        }
        ResourceLocation id = ResourceLocation.tryParse(mob);
        return id != null && id.equals(EntityType.getKey(e.getType()));
    }

    private static String attitude(ServerPlayer p, LivingEntity e) {
        for (Oddity o : of(p)) if (o.type() == Oddity.Type.ATTITUDE && matches(e, o.mob())) return o.attitude();
        return null;
    }

    private static boolean provoked(Mob m, Player p) {
        return m.getLastHurtByMob() == p && m.tickCount - m.getLastHurtByMobTimestamp() < PROVOKED;
    }

    /** Ignore and fear: the creature won't take the wearer for a target unless they hurt it first. */
    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        if (!(event.getNewTarget() instanceof ServerPlayer p) || !(event.getEntity() instanceof Mob m)) return;
        String a = attitude(p, m);
        if (("ignore".equals(a) || "fear".equals(a)) && !provoked(m, p)) event.setNewTarget(null);
    }

    /** Every second: fear sends creatures off, follow brings them along, resent sets them on the wearer. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 11) return;
        if (p.isSpectator()) return;
        List<Oddity> odd = of(p);
        if (odd.isEmpty()) return;
        ServerLevel level = p.serverLevel();
        boolean any = false;
        for (Oddity o : odd) if (o.type() == Oddity.Type.ATTITUDE) any = true;
        if (any) {
            for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(p.blockPosition()).inflate(NEAR, 8, NEAR), Mob::isAlive)) {
                String a = attitude(p, m);
                if (a == null) continue;
                switch (a) {
                    case "fear" -> {
                        if (m instanceof PathfinderMob pm && m.distanceToSqr(p) < 64 && !provoked(m, p)) {
                            Vec3 away = DefaultRandomPos.getPosAway(pm, 12, 6, p.position());
                            if (away != null) pm.getNavigation().moveTo(away.x, away.y, away.z, 1.25);
                            if (m.getTarget() == p) m.setTarget(null);
                        }
                    }
                    case "follow" -> {
                        if (m.getTarget() == null && m.distanceToSqr(p) > 16 && !m.isLeashed() && !m.isPassenger())
                            m.getNavigation().moveTo(p, 1.0);
                    }
                    case "resent" -> {
                        if (!p.isCreative() && (m.getTarget() == null || !(m.getTarget() instanceof Player)) && m.hasLineOfSight(p))
                            m.setTarget(p);
                    }
                    default -> { }
                }
            }
        }
        traces(p, level, odd);
        effects(p, odd);
        finds(p, odd);
        habits(p, level, odd, "always", "night", "day", "edge", "sprint", "walk", "low", "rain", "dark", "sneak", "falling", "water", "fight");
    }

    // --- rf402: effects kept on, things found, experience -----------------------------------------------------------

    /** An effect quirk's effect, topped up each second while its {@code when} holds (quiet: no particles). */
    private static void effects(ServerPlayer p, List<Oddity> odd) {
        for (Oddity o : odd) {
            if (o.type() != Oddity.Type.EFFECT || !when(p, o.when().isEmpty() ? "always" : o.when())) continue;
            ResourceLocation id = ResourceLocation.tryParse(o.effect());
            net.minecraft.world.effect.MobEffect e = id == null ? null : BuiltInRegistries.MOB_EFFECT.get(id);
            if (e == null) continue;
            // Night vision flickers under 10 s (rf387): those get a longer hold.
            int ticks = e == net.minecraft.world.effect.MobEffects.NIGHT_VISION ? 260 : 50;
            net.minecraft.world.effect.MobEffectInstance had = p.getEffect(e);
            if (had != null && (had.getAmplifier() > o.amplifier() || had.getDuration() > ticks - 20)) continue;
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(e, ticks, o.amplifier(), true, false, true));
        }
    }

    /** A find quirk: about once every {@code every} minutes, the item turns up on you. */
    private static void finds(ServerPlayer p, List<Oddity> odd) {
        for (Oddity o : odd) {
            if (o.type() != Oddity.Type.FIND || o.every() <= 0 || p.getRandom().nextDouble() >= 1 / (o.every() * 60)) continue;
            ResourceLocation id = ResourceLocation.tryParse(o.item());
            net.minecraft.world.item.Item item = id == null ? null : BuiltInRegistries.ITEM.get(id);
            if (item == null || item == net.minecraft.world.item.Items.AIR) continue;
            net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(item);
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("research.relicforge.found", stack.getHoverName())
                    .withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC), true);
            net.minecraftforge.items.ItemHandlerHelper.giveItemToPlayer(p, stack);
        }
    }

    /** An xp quirk: experience picked up is worth its share more or less (never below one point). */
    @SubscribeEvent
    public static void onXp(net.minecraftforge.event.entity.player.PlayerXpEvent.PickupXp event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        double share = 0;
        for (Oddity o : of(p)) if (o.type() == Oddity.Type.XP) share += o.share();
        if (share == 0) return;
        net.minecraft.world.entity.ExperienceOrb orb = event.getOrb();
        orb.value = Math.max(1, (int) Math.round(orb.value * (1 + share)));
    }

    // --- traces and habits -------------------------------------------------------------------------------------------

    private static boolean when(ServerPlayer p, String w) {
        return switch (w) {
            case "always" -> true;
            case "walk" -> p.onGround() && p.getDeltaMovement().horizontalDistanceSqr() > 0.001;
            case "sprint" -> p.isSprinting();
            case "night" -> p.level().isNight() && p.level().canSeeSky(p.blockPosition());
            case "fight" -> p.tickCount - p.getLastHurtMobTimestamp() < 60;
            case "low" -> p.getHealth() <= p.getMaxHealth() * 0.3f;
            case "day" -> p.level().isDay() && p.level().canSeeSky(p.blockPosition());
            case "falling" -> !p.onGround() && p.fallDistance > 4 && !p.isFallFlying();
            case "rain" -> p.level().isRainingAt(p.blockPosition());
            case "water" -> p.isInWater();
            case "dark" -> p.level().getMaxLocalRawBrightness(p.blockPosition()) < 5;
            case "sneak" -> p.isShiftKeyDown();
            case "edge" -> p.onGround() && p.level().isEmptyBlock(p.blockPosition().below().relative(p.getDirection()))
                    && p.level().isEmptyBlock(p.blockPosition().below(2).relative(p.getDirection()))
                    && p.level().isEmptyBlock(p.blockPosition().below(3).relative(p.getDirection()));
            default -> false;
        };
    }

    private static void traces(ServerPlayer p, ServerLevel level, List<Oddity> odd) {
        for (Oddity o : odd) {
            if (o.type() != Oddity.Type.TRACE || !when(p, o.when())) continue;
            ResourceLocation id = ResourceLocation.tryParse(o.particle());
            if (id == null || !(BuiltInRegistries.PARTICLE_TYPE.get(id) instanceof SimpleParticleType type)) continue;
            ParticleOptions opt = type;
            level.sendParticles(opt, p.getX(), p.getY() + 0.2, p.getZ(), 3, 0.25, 0.1, 0.25, 0.01);
        }
    }

    /** A habit's sound, now and then (a third of the seconds its {@code when} holds), or at once for an event. */
    private static void habits(ServerPlayer p, ServerLevel level, List<Oddity> odd, String... whens) {
        for (Oddity o : odd) {
            if (o.type() != Oddity.Type.HABIT) continue;
            boolean listed = false;
            for (String w : whens) if (w.equals(o.when())) listed = true;
            if (!listed || !when(p, o.when()) || p.getRandom().nextInt(o.when().equals("low") ? 2 : 6) != 0) continue;
            play(p, level, o);
        }
    }

    private static void play(ServerPlayer p, ServerLevel level, Oddity o) {
        ResourceLocation id = ResourceLocation.tryParse(o.sound());
        SoundEvent s = id == null ? null : BuiltInRegistries.SOUND_EVENT.get(id);
        if (s == null) return;
        level.playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, 0.5f, 0.9f + p.getRandom().nextFloat() * 0.2f);
    }

    private static void event(ServerPlayer p, String w) {
        for (Oddity o : of(p)) if (o.type() == Oddity.Type.HABIT && o.when().equals(w)) play(p, p.serverLevel(), o);
    }

    @SubscribeEvent
    public static void onHurt(LivingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getAmount() > 0) event(p, "hurt");
    }

    @SubscribeEvent
    public static void onLand(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getDistance() > 2) event(p, "land");
    }

    // --- trade --------------------------------------------------------------------------------------------------------

    /** What this mod added to a wandering trader's prices, to take back before the next customer (villagers reset their own). */
    private static final Map<UUID, int[]> WANDERER_DIFFS = new HashMap<>();

    /** P13: the villager a player just clicked, until its shop opens (or doesn't: asleep, busy, refusing). */
    private static final Map<UUID, AbstractVillager> CLICKED = new HashMap<>();

    /** Trade: a click on a merchant is remembered; the prices move only when its shop really opens (see {@link #onOpen}). */
    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getTarget() instanceof AbstractVillager v) || v.isTrading() || v.isBaby()) return;
        CLICKED.put(p.getUUID(), v);
    }

    /**
     * P13 (audit 03 finding 14): the offers' prices move by the quirks' shares of their base cost when the trading
     * screen opens, before its offers are sent. On a click that opened nothing (a sleeping villager) the old code added
     * the shares anyway and they piled up until the next trade sold at one emerald. Villagers reset their diffs when
     * the trade ends; wandering traders get theirs taken back before the next customer.
     */
    @SubscribeEvent
    public static void onOpen(net.minecraftforge.event.entity.player.PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getContainer() instanceof net.minecraft.world.inventory.MerchantMenu)) return;
        AbstractVillager v = CLICKED.remove(p.getUUID());
        if (v == null || v.getTradingPlayer() != p || v.isRemoved()) return;
        MerchantOffers offers = v.getOffers();
        if (v instanceof WanderingTrader) {
            int[] was = WANDERER_DIFFS.remove(v.getUUID());
            if (was != null) for (int i = 0; i < Math.min(was.length, offers.size()); i++) offers.get(i).addToSpecialPriceDiff(-was[i]);
        }
        double share = 0;
        for (Oddity o : of(p)) if (o.type() == Oddity.Type.TRADE && profession(v, o.profession())) share += o.share();
        if (share == 0 || offers.isEmpty()) return;
        int[] diffs = new int[offers.size()];
        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            int base = offer.getBaseCostA().getCount();
            int d = (int) Math.round(base * share);
            if (d == 0) d = share > 0 ? 1 : -1;
            d = Math.max(1 - base - offer.getSpecialPriceDiff(), d); // never below one
            offer.addToSpecialPriceDiff(d);
            diffs[i] = d;
        }
        if (v instanceof WanderingTrader) WANDERER_DIFFS.put(v.getUUID(), diffs);
    }

    private static boolean profession(AbstractVillager v, String prof) {
        if (prof.equals("*")) return true;
        if (v instanceof WanderingTrader) return prof.equals("minecraft:wandering_trader");
        if (!(v instanceof Villager vi)) return false;
        ResourceLocation id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(vi.getVillagerData().getProfession());
        return id != null && id.toString().equals(prof);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
        CLICKED.remove(event.getEntity().getUUID());
    }
}
