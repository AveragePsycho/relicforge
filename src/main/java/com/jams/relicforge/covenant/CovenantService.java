package com.jams.relicforge.covenant;

import com.jams.relicforge.rite.CornerstoneSounds;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.covenant.Covenant;
import com.jams.relicforge.core.covenant.CovenantPanel;
import com.jams.relicforge.core.covenant.CovenantSpec;
import com.jams.relicforge.core.covenant.Spirit;
import com.jams.relicforge.core.covenant.SpiritBodies;
import com.jams.relicforge.core.covenant.SpiritTraits;
import com.jams.relicforge.core.covenant.Trials;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.CovenantRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.summon.Remains;
import com.jams.relicforge.core.summon.ThrallSpec;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Covenant in play (rf447, core.rite.CovenantRite).
 *
 * <ul>
 *   <li><b>Trials:</b> sneak-cast at a creature to challenge it (core.covenant.Trials). It glows while the trial lasts
 *       and can't die; win, and it dissolves into the relic as a spirit.</li>
 *   <li><b>Calling:</b> cast to call the lead spirit (and more, if the rite allows); cast again to call them back. A
 *       spirit is a thrall underneath (summon.ThrallService), tinted spirit-blue, named, with its bond and traits in its
 *       numbers. It comes out with the wounds it went in with, and mends while it rests in the relic.</li>
 *   <li><b>Death:</b> a spirit that dies is gone from the covenant for good; its bond passes to the rest and its name
 *       is remembered on the panel. If its owner is away, the death is kept and settled when they're back.</li>
 *   <li><b>Mantle</b> (Mythic): sneak-cast with a spirit out to wear it for 30 s: its traits become your effects, and a
 *       blow that would kill you kills it instead.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CovenantService {
    private CovenantService() {}

    /** On the relic stack: the covenant as JSON (core.covenant.Covenant), and when its resting spirits last mended. */
    public static final String COVENANT = "RelicCovenant", MENDED_AT = "RelicCovenantAt", OUT = "RelicCovenantOut";
    /** In a called spirit's persistent data: which spirit of which relic it is, and the bond it has earned while out. */
    private static final String SPIRIT = "RelicforgeSpirit";
    /** A creature in a trial mark's grip until this game time (the trial_mark primitive). */
    private static final String MARK = "RelicforgeTrialMark";
    /** Bites that poison (the venomous trait). */
    private static final Set<String> VENOMOUS = Set.of("minecraft:spider", "minecraft:cave_spider", "minecraft:bee", "minecraft:witch",
            "minecraft:pufferfish", "minecraft:silverfish", "minecraft:endermite");
    /** A spirit too hurt to come when called: below this share of its health it stays in the relic to mend. */
    public static final double TOO_WEAK = 0.15;

    private record Trial(UUID target, long relic, Trials.Goal goal, long started, boolean[] struck) {}

    private record Mantle(long relic, int spirit, long until) {}

    private static final Map<UUID, Trial> TRIALS = new ConcurrentHashMap<>();
    private static final Map<UUID, UUID> CHALLENGED = new ConcurrentHashMap<>();
    /** owner|relic|entity type -> game time it may be challenged again. */
    private static final Map<String, Long> SPURNED = new ConcurrentHashMap<>();
    private static final Map<UUID, Mantle> MANTLES = new ConcurrentHashMap<>();
    /** owner|relic -> game time its mantle is rested. */
    private static final Map<String, Long> MANTLE_READY = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0 || !(ctx.caster() instanceof ServerPlayer p)) return Targeting.Hit.none();
            ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
            if (stack.isEmpty()) return Targeting.Hit.none();
            String action = com.jams.relicforge.cast.PressBindings.taken(p, ctx.genome());
            // Nothing bound to the press (nothing aimed, nothing out): a sneak-cast still means a challenge, to say why not.
            if (action == null) action = com.jams.relicforge.cast.PressBindings.input(p) == CastBindings.Input.SNEAK_CAST
                    ? CovenantRite.CHALLENGE : CovenantRite.CALL;
            switch (action) {
                case CovenantRite.RECALL -> recallAll(p, stack, ctx.genome().seed());
                case CovenantRite.MANTLE -> wear(p, stack, ctx.genome(), rite);
                case CovenantRite.CHALLENGE -> {
                    LivingEntity t = aimed(p);
                    if (t == null) refuse(p, Component.translatable("message.relicforge.covenant.no_target"));
                    else challenge(p, stack, ctx.genome(), rite, t);
                }
                default -> call(p, stack, ctx.genome(), rite);
            }
            return Targeting.Hit.none();
        }

        /** A call with no spirits, a challenge at nothing or at what would refuse the trial: refused before it's paid for. */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            if (stack.isEmpty()) return null;
            if (action == null) action = com.jams.relicforge.cast.PressBindings.input(player) == CastBindings.Input.SNEAK_CAST
                    ? CovenantRite.CHALLENGE : CovenantRite.CALL;
            // Read, not settled: settling only mends and lets go of spirits, so an empty covenant stays empty.
            Covenant c = covenant(stack);
            switch (action) {
                case CovenantRite.CALL -> {
                    return c.size() == 0 ? Component.translatable("message.relicforge.covenant.empty") : null;
                }
                case CovenantRite.CHALLENGE -> {
                    LivingEntity t = aimed(player);
                    if (t == null) return Component.translatable("message.relicforge.covenant.no_target");
                    // Full only counts when nothing is waiting to be settled (a death while away frees a place).
                    boolean settled = !Pending.get(player.server).events.containsKey(genome.seed());
                    String why = trialRefusal(player, settled ? c : Covenant.EMPTY, CovenantSpec.of(rite), genome, t);
                    return why == null ? null : Component.translatable("message.relicforge.covenant.refused." + why, t.getName());
                }
                default -> {
                    return null;
                }
            }
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            CovenantSpec spec = CovenantSpec.of(rite);
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            if (stack.isEmpty()) return List.of();
            Set<Integer> out = outIds(player, stack, genome.seed());
            boolean more = covenant(stack).spirits().stream().anyMatch(s -> !out.contains(s.id())) && out.size() < spec.called();
            boolean mantle = spec.mantle() && !MANTLES.containsKey(player.getUUID()) && !outMap(stack).isEmpty()
                    && player.level().getGameTime() >= MANTLE_READY.getOrDefault(key(player, genome.seed()), 0L);
            return CovenantRite.actions(!out.isEmpty(), more, aimed(player) != null, mantle);
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            Covenant c = settle(player, stack, genome.seed());
            CovenantSpec spec = CovenantSpec.of(rite);
            String body = null;
            Spirit shown = CovenantPanel.shown(c, view);
            if (shown != null && RelicContent.bodies().complete()) {
                try {
                    body = SpiritBodies.of(RelicContent.bodies(), shown).toJson();
                } catch (RuntimeException e) {
                    // A body this server lacks the parts for: no preview.
                }
            }
            return CovenantPanel.page(c, spec, body, outIds(player, stack, genome.seed()), view);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            Covenant c = settle(player, stack, genome.seed());
            long seed = Seeds.combine(genome.seed(), player.level().getGameTime());
            Covenant next = CovenantPanel.apply(c, CovenantSpec.of(rite), action, view, outIds(player, stack, genome.seed()),
                    (a, b) -> RelicContent.bodies().complete() ? SpiritBodies.fused(RelicContent.bodies(), a, b, seed) : "", seed);
            if (next.equals(c)) return;
            if (action.widget().equals(CovenantPanel.FUSE) && next.size() < c.size()) {
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), CornerstoneSounds.COVENANT.cast(), SoundSource.PLAYERS, 0.8f, 1.4f);
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), CornerstoneSounds.COVENANT.cast(), SoundSource.PLAYERS, 1f, 0.8f);
            }
            save(player, stack, next);
        }
    };

    // --- the covenant on the stack -----------------------------------------------------------------

    public static Covenant covenant(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(COVENANT) ? Covenant.EMPTY : Covenant.fromJson(tag.getString(COVENANT));
    }

    /** Writes the covenant back, stamped as mended up to now (callers settle it first). */
    private static void save(Player p, ItemStack stack, Covenant c) {
        if (c.isEmpty()) stack.removeTagKey(COVENANT);
        else stack.getOrCreateTag().putString(COVENANT, c.toJson());
        if (p.getServer() != null) stack.getOrCreateTag().putLong(MENDED_AT, p.getServer().overworld().getGameTime());
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    /**
     * Which of the relic's spirits are out, and as which entity: kept on the stack itself, so it holds wherever the
     * spirit is (another dimension, an unloaded chunk) and whoever carries the relic. An entity whose id doesn't match is
     * a stale copy and is never counted.
     */
    private static Map<Integer, UUID> outMap(ItemStack stack) {
        Map<Integer, UUID> out = new HashMap<>();
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(OUT)) return out;
        CompoundTag o = tag.getCompound(OUT);
        for (String k : o.getAllKeys()) {
            try {
                out.put(Integer.parseInt(k), o.getUUID(k));
            } catch (RuntimeException e) {
                // A malformed entry is dropped.
            }
        }
        return out;
    }

    private static void setOut(Player p, ItemStack stack, int id, @Nullable UUID entity) {
        CompoundTag o = stack.getOrCreateTag().getCompound(OUT);
        if (entity == null) o.remove(Integer.toString(id));
        else o.putUUID(Integer.toString(id), entity);
        if (o.isEmpty()) stack.removeTagKey(OUT);
        else stack.getOrCreateTag().put(OUT, o);
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    /** Whether {@code f} is the copy of its spirit the relic counts as out. */
    private static boolean current(Facsimile f, ItemStack stack) {
        return f.getUUID().equals(outMap(stack).get(f.getPersistentData().getCompound(SPIRIT).getInt("Id")));
    }

    /** The covenant brought up to date: resting spirits mended, and what happened to its spirits while it was away. */
    private static Covenant settle(ServerPlayer p, ItemStack stack, long relic) {
        Covenant c = covenant(stack);
        Covenant before = c;
        long now = p.server.overworld().getGameTime();
        CompoundTag tag = stack.getOrCreateTag();
        long at = tag.contains(MENDED_AT) ? Math.min(now, tag.getLong(MENDED_AT)) : now;
        if (now > at) c = c.mend((now - at) / 20.0, outIds(p, stack, relic));
        // Nothing to mend (or no change): just move the stamp, so time spent out isn't mended later.
        tag.putLong(MENDED_AT, now);
        CovenantSpec spec = CovenantSpec.of(RelicNbt.fromStack(stack).map(g -> g.signature().rite()).orElse(Rite.NONE));
        Map<Integer, UUID> out = outMap(stack);
        for (Pending.Event e : Pending.get(p.server).take(relic)) {
            if (!e.entity().equals(out.get(e.id()))) continue;   // a stale copy's doings don't count
            setOut(p, stack, e.id(), null);
            out.remove(e.id());
            Spirit s = c.get(e.id());
            if (s == null) continue;
            if (e.died()) c = c.addBond(e.id(), e.bond()).fall(e.id(), spec.inheritance(), spec.heirship(), spec.maxTraits());
            else c = c.with(s.withVigour(e.vigour()).withBond(s.bond() + e.bond()));
        }
        if (!c.equals(before)) save(p, stack, c);
        return c;
    }

    private static String key(Player p, long relic) {
        return p.getUUID() + "|" + relic;
    }

    // --- spirits out -------------------------------------------------------------------------------

    /** The spirits out (by the stack's record) plus the one this player wears, if it's this relic's. */
    private static Set<Integer> outIds(Player p, ItemStack stack, long relic) {
        Set<Integer> ids = new HashSet<>(outMap(stack).keySet());
        Mantle m = MANTLES.get(p.getUUID());
        if (m != null && m.relic() == relic) ids.add(m.spirit());
        return ids;
    }

    /** Spirit entities loaded now, by their relic (audit 2026-10-25, P3: looked up, not found by walking every entity). */
    private static final Map<Long, Set<Facsimile>> SPIRITS = new ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Facsimile f && isSpirit(f)) {
            SPIRITS.computeIfAbsent(relicOf(f), k -> ConcurrentHashMap.newKeySet()).add(f);
        }
    }

    @SubscribeEvent
    public static void onLeave(net.minecraftforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Facsimile f) || !isSpirit(f)) return;
        Set<Facsimile> set = SPIRITS.get(relicOf(f));
        if (set != null && set.remove(f) && set.isEmpty()) SPIRITS.remove(relicOf(f));
    }

    private static long relicOf(Facsimile f) {
        return f.getPersistentData().getCompound(SPIRIT).getLong("Relic");
    }

    /** This relic's spirit entities loaded anywhere on the server (current and stale copies alike). */
    private static List<Facsimile> loaded(MinecraftServer server, long relic) {
        List<Facsimile> list = new ArrayList<>();
        for (Facsimile f : SPIRITS.getOrDefault(relic, Set.of())) if (f.isAlive() && !f.isRemoved() && isSpirit(f) && relicOf(f) == relic) list.add(f);
        return list;
    }

    public static boolean isSpirit(Facsimile f) {
        return f.getPersistentData().contains(SPIRIT);
    }

    /** Whoever carries relic {@code relic} right now (its owner first), with its stack; null if nobody online does. */
    @Nullable
    private static Map.Entry<ServerPlayer, ItemStack> holder(@Nullable MinecraftServer server, @Nullable UUID owner, long relic) {
        if (server == null) return null;
        ServerPlayer first = owner == null ? null : server.getPlayerList().getPlayer(owner);
        if (first != null) {
            ItemStack s = ThrallService.relicStack(first, relic);
            if (!s.isEmpty()) return Map.entry(first, s);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p == first) continue;
            ItemStack s = ThrallService.relicStack(p, relic);
            if (!s.isEmpty()) return Map.entry(p, s);
        }
        return null;
    }

    private static void call(ServerPlayer p, ItemStack stack, RelicGenome genome, Rite rite) {
        Covenant c = settle(p, stack, genome.seed());
        CovenantSpec spec = CovenantSpec.of(rite);
        if (c.size() == 0) {
            refuse(p, Component.translatable("message.relicforge.covenant.empty"));
            return;
        }
        Set<Integer> already = outIds(p, stack, genome.seed());
        int room = spec.called() - already.size();
        int called = 0;
        Spirit weak = null;
        for (Spirit s : c.callOrder(c.size())) {
            if (called >= room) break;
            if (already.contains(s.id())) continue;
            if (s.vigour() < TOO_WEAK) {
                weak = s;
                continue;
            }
            Vec3 side = p.getLookAngle().multiply(1, 0, 1).normalize().yRot((float) Math.PI / 2 * (called % 2 == 0 ? 1 : -1));
            if (summon(p, stack, genome, spec, s, p.position().add(side.scale(1.5))) != null) called++;
        }
        if (called == 0 && weak != null) {
            refuse(p, Component.translatable("message.relicforge.covenant.too_weak", name(weak)));
        }
    }

    /** {@code s} steps out of the relic at {@code at}. */
    @Nullable
    private static Facsimile summon(ServerPlayer owner, ItemStack stack, RelicGenome genome, CovenantSpec spec, Spirit s, Vec3 at) {
        if (!RelicContent.bodies().complete()) return null;
        ServerLevel level = owner.serverLevel();
        Remains r = s.remains();
        BodyGenome body = SpiritBodies.of(RelicContent.bodies(), s);
        EntityType<Facsimile> type = switch (r.habitat()) {
            case Remains.SEA -> ModEntities.SUNKEN_FACSIMILE.get();
            case Remains.AIR -> ModEntities.WINGED_FACSIMILE.get();
            default -> ModEntities.FACSIMILE.get();
        };
        Facsimile f = type.create(level);
        if (f == null) return null;
        double health = spec.health(s, genome.level(), genome.potency()), attack = spec.attack(s, genome.level(), genome.potency());
        ThrallSpec as = new ThrallSpec(spec.called(), spec.power(), CovenantSpec.SECONDS_OUT, 0, 0, 0, "spirit", 0);
        f.moveTo(at.x, at.y, at.z, owner.getYRot(), 0);
        f.becomeThrall(owner, genome, as, r, body, health, attack);
        AttributeInstance speed = f.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(speed.getBaseValue() * SpiritTraits.speedMultiplier(s.traits()));
        f.setHealth((float) Math.max(1, f.getMaxHealth() * s.vigour()));
        f.setCustomName(name(s));
        CompoundTag tag = new CompoundTag();
        tag.putInt("Id", s.id());
        tag.putLong("Relic", genome.seed());
        tag.putDouble("Bond", 0);
        ListTag traits = new ListTag();
        for (String t : s.traits()) traits.add(StringTag.valueOf(t));
        tag.put("Traits", traits);
        f.getPersistentData().put(SPIRIT, tag);
        level.addFreshEntity(f);
        setOut(owner, stack, s.id(), f.getUUID());
        ThrallService.roster(owner.getUUID(), genome.seed()).admit(f.getStringUUID(), level.getGameTime(), Integer.MAX_VALUE);
        swirl(level, f.position(), f.getBbHeight(), true);
        RelicSounds.play(level, at.x, at.y, at.z, CornerstoneSounds.COVENANT.pulse(), SoundSource.PLAYERS, 1.2f, 0.7f);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM, SoundSource.PLAYERS, 0.8f, 0.6f);
        return f;
    }

    /**
     * Every spirit of this relic goes back in, keeping its wounds and what it learned. One out of reach (another
     * dimension, an unloaded chunk) is called home too, with the health it left with; its body there fades when found.
     */
    private static void recallAll(ServerPlayer p, ItemStack stack, long relic) {
        settle(p, stack, relic);
        for (Facsimile f : loaded(p.server, relic)) {
            if (current(f, stack)) {
                withdraw(f, p, stack);
                swirl((ServerLevel) f.level(), f.position(), f.getBbHeight(), false);
                RelicSounds.play(f.level(), f.getX(), f.getY(), f.getZ(), CornerstoneSounds.COVENANT.cast(), SoundSource.PLAYERS, 0.9f, 1.2f);
            }
            ThrallService.forget(f);
            f.discard();
        }
        for (int id : outMap(stack).keySet()) setOut(p, stack, id, null);
    }

    /** What the spirit {@code f} (the current copy) takes back into the relic on leaving the world. */
    private static void withdraw(Facsimile f, ServerPlayer p, ItemStack stack) {
        CompoundTag t = f.getPersistentData().getCompound(SPIRIT);
        long relic = t.getLong("Relic");
        Covenant c = settle(p, stack, relic);
        setOut(p, stack, t.getInt("Id"), null);
        Spirit s = c.get(t.getInt("Id"));
        if (s == null) return;
        save(p, stack, c.with(s.withVigour(vigour(f, s)).withBond(s.bond() + t.getDouble("Bond"))));
    }

    private static double vigour(Facsimile f, Spirit s) {
        return f.getMaxHealth() <= 0 ? s.vigour() : f.getHealth() / f.getMaxHealth();
    }

    /** ThrallService.crumble: a spirit's time out is up and it drifts back into the relic. */
    public static void onDrift(Facsimile f) {
        if (!isSpirit(f)) return;
        CompoundTag t = f.getPersistentData().getCompound(SPIRIT);
        long relic = t.getLong("Relic");
        var h = holder(f.getServer(), f.thrallOwner(), relic);
        if (h == null) {
            if (f.getServer() != null) Pending.get(f.getServer()).add(relic, new Pending.Event(t.getInt("Id"), f.getUUID(), false,
                    t.getDouble("Bond"), f.getMaxHealth() <= 0 ? 1 : f.getHealth() / f.getMaxHealth()));
            return;
        }
        if (current(f, h.getValue())) withdraw(f, h.getKey(), h.getValue());
    }

    /** ThrallService.rejoin: a spirit's body loaded back in. A stale copy (called home, or called again since) fades. */
    public static void onRejoin(Facsimile f) {
        if (!isSpirit(f)) return;
        var h = holder(f.getServer(), f.thrallOwner(), f.getPersistentData().getCompound(SPIRIT).getLong("Relic"));
        if (h != null && !current(f, h.getValue())) {
            ThrallService.forget(f);
            f.discard();
        }
    }

    /** ThrallService.onThrallDeath: a spirit died. It is gone for good. */
    public static void onDeath(Facsimile f, @Nullable LivingEntity owner) {
        if (!isSpirit(f)) return;
        CompoundTag t = f.getPersistentData().getCompound(SPIRIT);
        long relic = t.getLong("Relic");
        int id = t.getInt("Id");
        var h = holder(f.getServer(), f.thrallOwner(), relic);
        if (h == null) {
            if (f.getServer() != null) Pending.get(f.getServer()).add(relic, new Pending.Event(id, f.getUUID(), true, t.getDouble("Bond"), 0));
        } else if (current(f, h.getValue())) {
            setOut(h.getKey(), h.getValue(), id, null);
            fall(h.getKey(), h.getValue(), relic, id, t.getDouble("Bond"));
        } else {
            return;   // a stale copy: the spirit itself is fine
        }
        if (f.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SOUL, f.getX(), f.getY() + f.getBbHeight() * 0.6, f.getZ(), 24, f.getBbWidth() * 0.4, f.getBbHeight() * 0.3,
                    f.getBbWidth() * 0.4, 0.04);
            RelicSounds.play(sl, f.getX(), f.getY(), f.getZ(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.4f, 0.6f);
        }
    }

    /** Spirit {@code id} of the relic in {@code stack}, carried by {@code p}, has fallen (in a fight or in their place). */
    private static void fall(ServerPlayer p, ItemStack stack, long relic, int id, double bond) {
        Covenant c = settle(p, stack, relic);
        Spirit s = c.get(id);
        if (s == null) return;
        CovenantSpec spec = CovenantSpec.of(RelicNbt.fromStack(stack).map(g -> g.signature().rite()).orElse(Rite.NONE));
        save(p, stack, c.addBond(id, bond).fall(id, spec.inheritance(), spec.heirship(), spec.maxTraits()));
        p.displayClientMessage(Component.translatable("message.relicforge.covenant.fallen", name(s)).withStyle(ChatFormatting.DARK_AQUA), true); // P4: not chat
    }

    /** A spirit's blow landed: it learns, and its traits bite. */
    public static void onSpiritHit(Facsimile f, LivingEntity target) {
        CompoundTag t = f.getPersistentData().getCompound(SPIRIT);
        t.putDouble("Bond", t.getDouble("Bond") + (target.isDeadOrDying() ? 6 : 1));
        List<String> traits = traits(t);
        if (traits.contains(SpiritTraits.BURNING)) target.setSecondsOnFire(3);
        if (traits.contains(SpiritTraits.VENOMOUS)) target.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0), f);
    }

    private static List<String> traits(CompoundTag t) {
        List<String> out = new ArrayList<>();
        for (Tag x : t.getList("Traits", Tag.TAG_STRING)) out.add(x.getAsString());
        return out;
    }

    // --- trials ------------------------------------------------------------------------------------

    /** The creature {@code p} looks at within reach that a trial could be set for (not checked yet), or null. */
    @Nullable
    private static LivingEntity aimed(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(Trials.REACH));
        var wall = p.level().clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, p));
        Vec3 stop = wall.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? end : wall.getLocation();
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(eye, stop).inflate(1), e -> e != p && e.isAlive()
                && !(e instanceof Player) && !(e instanceof ArmorStand) && !(e instanceof Facsimile f && (f.isThrall() || f.isMinion())))) {
            var hit = e.getBoundingBox().inflate(0.3).clip(eye, stop);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(eye);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }

    private static void challenge(ServerPlayer p, ItemStack stack, RelicGenome genome, Rite rite, LivingEntity target) {
        Covenant c = settle(p, stack, genome.seed());
        CovenantSpec spec = CovenantSpec.of(rite);
        String refusal = trialRefusal(p, c, spec, genome, target);
        if (refusal != null) {
            refuse(p, Component.translatable("message.relicforge.covenant.refused." + refusal, target.getName()));
            return;
        }
        boolean boss = target.getType().is(Tags.EntityTypes.BOSSES);
        long now = p.level().getGameTime();
        String kind = Trials.kindFor(target instanceof Enemy, boss);
        boolean marked = target.getPersistentData().getLong(MARK) >= now;
        Trials.Goal goal = Trials.goal(kind, marked);
        TRIALS.put(p.getUUID(), new Trial(target.getUUID(), genome.seed(), goal, now, new boolean[1]));
        CHALLENGED.put(target.getUUID(), p.getUUID());
        target.addEffect(new MobEffectInstance(MobEffects.GLOWING, goal.seconds() * 20 + 40, 0, false, false));
        if (!kind.equals(Trials.PATIENCE) && target instanceof Mob m) m.setTarget(p);
        Component brief = kind.equals(Trials.PATIENCE)
                ? Component.translatable("message.relicforge.covenant.trial." + kind, target.getName(), goal.seconds())
                : Component.translatable("message.relicforge.covenant.trial." + kind, target.getName(), Math.round(goal.healthBelow() * 100), goal.seconds());
        p.displayClientMessage(brief.copy().withStyle(ChatFormatting.AQUA), true); // P4: the glow, the ring and the bell carry it; brief on the action bar
        RelicSounds.play(p.level(), target.getX(), target.getY(), target.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1f, 1.2f);
        if (p.level() instanceof ServerLevel sl) ring(sl, target, 1.6, 32);
    }

    /** Why {@code target} won't be set a trial (the refusal's key, under message.relicforge.covenant.refused), or null. */
    @Nullable
    private static String trialRefusal(ServerPlayer p, Covenant c, CovenantSpec spec, RelicGenome genome, LivingEntity target) {
        boolean boss = target.getType().is(Tags.EntityTypes.BOSSES);
        long now = p.level().getGameTime();
        String type = String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(target.getType()));
        if (TRIALS.containsKey(p.getUUID())) return "busy";
        if (CHALLENGED.containsKey(target.getUUID())) return "taken";
        if (target instanceof OwnableEntity o && o.getOwnerUUID() != null && !o.getOwnerUUID().equals(p.getUUID())) return "owned";
        if (target instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon || target.isMultipartEntity()) return "unbound";
        if (boss && !spec.worthy()) return "boss";
        if (c.size() >= spec.capacity()) return "full";
        if (now < SPURNED.getOrDefault(key(p, genome.seed()) + "|" + type, 0L)) return "spurned";
        return null;
    }

    /** trial_mark: {@code target} gives in sooner to a trial for {@code ticks}. */
    public static void mark(LivingEntity target, int ticks) {
        target.getPersistentData().putLong(MARK, target.level().getGameTime() + Math.max(1, ticks));
        if (target.level() instanceof ServerLevel sl) ring(sl, target, target.getBbWidth() * 0.8 + 0.4, 12);
    }

    private static void tickTrials(MinecraftServer server) {
        for (Iterator<Map.Entry<UUID, Trial>> it = TRIALS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Trial> e = it.next();
            Trial t = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) {
                CHALLENGED.remove(t.target());
                it.remove();
                continue;
            }
            ServerLevel level = p.serverLevel();
            Entity raw = level.getEntity(t.target());
            LivingEntity target = raw instanceof LivingEntity l && l.isAlive() ? l : null;
            int ticks = (int) (level.getGameTime() - t.started());
            double health = target == null ? 0 : target.getHealth() / Math.max(1, target.getMaxHealth());
            double distance = target == null ? 0 : target.distanceTo(p);
            Trials.Outcome o = Trials.check(t.goal(), health, ticks, distance, t.struck()[0], target != null && p.isAlive());
            if (o == Trials.Outcome.ONGOING) {
                if (ticks % 10 == 0 && target != null) {
                    ring(level, target, t.goal().kind().equals(Trials.PATIENCE) ? 1.2 : 1.6, 16);
                    int left = Math.max(0, t.goal().seconds() - ticks / 20);
                    bar(p, Component.translatable("message.relicforge.covenant.progress." + t.goal().kind(), target.getName(),
                            Math.round(Trials.progress(t.goal(), health, ticks) * 100), left), ChatFormatting.AQUA);
                }
                continue;
            }
            it.remove();
            CHALLENGED.remove(t.target());
            if (target != null) target.removeEffect(MobEffects.GLOWING);
            if (o == Trials.Outcome.WON && target != null) bind(p, t, target);
            else fail(p, t, target, o);
        }
    }

    private static void bind(ServerPlayer p, Trial t, LivingEntity target) {
        ItemStack stack = ThrallService.relicStack(p, t.relic());
        RelicGenome genome = RelicNbt.fromStack(stack).orElse(null);
        if (genome == null) {
            bar(p, Component.translatable("message.relicforge.covenant.lost.relic"), ChatFormatting.GRAY);
            return;
        }
        CovenantSpec spec = CovenantSpec.of(genome.signature().rite());
        Covenant c = settle(p, stack, t.relic());
        Remains r = ThrallService.remainsOf(target);
        AttributeInstance speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
        String type = String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(target.getType()));
        List<String> traits = SpiritTraits.of(new SpiritTraits.Creature(r.health(), r.attack(), speed == null ? 0.25 : speed.getBaseValue(),
                r.habitat(), target instanceof Enemy, target.fireImmune(), VENOMOUS.contains(type)));
        Covenant next = c.join(r, traits, Seeds.combine(r.seed(), t.relic()), spec.capacity());
        if (next == null) {
            bar(p, Component.translatable("message.relicforge.covenant.refused.full", target.getName()), ChatFormatting.GRAY);
            return;
        }
        save(p, stack, next);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/covenant");
        Spirit joined = next.spirits().get(next.spirits().size() - 1);
        ServerLevel level = p.serverLevel();
        swirl(level, target.position(), target.getBbHeight(), false);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 30,
                target.getBbWidth() * 0.5, target.getBbHeight() * 0.4, target.getBbWidth() * 0.5, 0.02);
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), CornerstoneSounds.COVENANT.cast(), SoundSource.PLAYERS, 0.8f, 1.5f);
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), CornerstoneSounds.COVENANT.pulse(), SoundSource.PLAYERS, 1.5f, 0.6f);
        com.jams.relicforge.juice.Juice.banner(p, Component.translatable("message.relicforge.covenant.joined", name(joined)),
                Component.translatable("message.relicforge.covenant.joined_line"), SpiritBodies.TINT, null);
        target.discard();
    }

    private static void fail(ServerPlayer p, Trial t, @Nullable LivingEntity target, Trials.Outcome o) {
        String reason = switch (o) {
            case FLED -> "fled";
            case TIMED_OUT -> "time";
            case STRUCK -> "struck";
            default -> "lost";
        };
        bar(p, Component.translatable("message.relicforge.covenant.lost." + reason), ChatFormatting.RED);
        if (target == null) return;
        String type = String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(target.getType()));
        SPURNED.put(key(p, t.relic()) + "|" + type, p.level().getGameTime() + Trials.SPURN_SECONDS * 20L);
        if (target instanceof Enemy) {
            target.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 0));
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 0));
        }
        RelicSounds.play(p.level(), target.getX(), target.getY(), target.getZ(), SoundEvents.EVOKER_PREPARE_WOLOLO, SoundSource.HOSTILE, 0.7f, 0.6f);
    }

    // --- the mantle (Mythic) ----------------------------------------------------------------------

    private static void wear(ServerPlayer p, ItemStack stack, RelicGenome genome, Rite rite) {
        if (MANTLES.containsKey(p.getUUID())) return;
        Facsimile f = null;
        for (Facsimile x : loaded(p.server, genome.seed())) if (current(x, stack) && x.level() == p.level() && x.distanceTo(p) < 32) f = x;
        if (f == null) return;
        CompoundTag t = f.getPersistentData().getCompound(SPIRIT);
        withdraw(f, p, stack);
        Spirit s = covenant(stack).get(t.getInt("Id"));
        if (s == null) return;
        long now = p.level().getGameTime();
        int ticks = CovenantSpec.MANTLE_SECONDS * 20;
        MANTLES.put(p.getUUID(), new Mantle(genome.seed(), s.id(), now + ticks));
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/covenant_mythic");
        MANTLE_READY.put(key(p, genome.seed()), now + ticks + CovenantSpec.MANTLE_REST * 20L);
        int amp = s.level() >= 5 ? 1 : 0;
        for (String trait : s.traits()) {
            String id = SpiritTraits.MANTLE.get(trait);
            MobEffect effect = id == null ? null : ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(id));
            if (effect != null) p.addEffect(new MobEffectInstance(effect, ticks, amp));
        }
        swirl(p.serverLevel(), f.position(), f.getBbHeight(), false);
        swirl(p.serverLevel(), p.position(), p.getBbHeight(), true);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), CornerstoneSounds.COVENANT.cast(), SoundSource.PLAYERS, 1f, 0.8f);
        ThrallService.forget(f);
        f.discard();
        bar(p, Component.translatable("message.relicforge.covenant.mantle", name(s), CovenantSpec.MANTLE_SECONDS), ChatFormatting.AQUA);
    }

    private static void tickMantles(MinecraftServer server) {
        for (Iterator<Map.Entry<UUID, Mantle>> it = MANTLES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Mantle> e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) {
                it.remove();
                continue;
            }
            Mantle m = e.getValue();
            if (p.level().getGameTime() < m.until()) {
                if (p.tickCount % 10 == 0) p.serverLevel().sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.getX(), p.getY() + 1, p.getZ(), 2,
                        0.4, 0.6, 0.4, 0.01);
                continue;
            }
            it.remove();
            // The spirit steps back out beside its owner.
            ItemStack stack = ThrallService.relicStack(p, m.relic());
            RelicGenome genome = RelicNbt.fromStack(stack).orElse(null);
            if (genome == null) continue;
            Spirit s = covenant(stack).get(m.spirit());
            if (s != null) summon(p, stack, genome, CovenantSpec.of(genome.signature().rite()), s, p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize()));
        }
    }

    // --- spirits at work ---------------------------------------------------------------------------

    /** Warding spirits mend their owner a little now and then, while near. */
    private static void tickWarding(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getHealth() >= p.getMaxHealth()) continue;
            for (Facsimile f : ThrallService.thralls(p)) {
                if (!isSpirit(f) || f.distanceTo(p) > 10) continue;
                if (traits(f.getPersistentData().getCompound(SPIRIT)).contains(SpiritTraits.WARDING)) {
                    p.heal(1);
                    p.serverLevel().sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + p.getBbHeight() + 0.2, p.getZ(), 1, 0.2, 0.1, 0.2, 0);
                }
            }
        }
    }

    // --- events ------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long now = server.overworld().getGameTime();
        if (!TRIALS.isEmpty() && now % 5 == 0) tickTrials(server);
        if (!MANTLES.isEmpty()) tickMantles(server);
        if (now % 60 == 0) tickWarding(server);
        if (now % 1200 == 0) SPURNED.values().removeIf(t -> t < now);
    }

    /** A creature in a trial can't die of it: a killing blow leaves it on its last breath. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        LivingEntity e = event.getEntity();
        if (!CHALLENGED.containsKey(e.getUUID())) return;
        if (event.getAmount() >= e.getHealth()) event.setAmount(Math.max(0, e.getHealth() - 1));
    }

    /** Striking anything breaks a trial of patience. */
    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        Trial t = TRIALS.get(p.getUUID());
        if (t != null && t.goal().kind().equals(Trials.PATIENCE)) t.struck()[0] = true;
    }

    /** A venomous mantle's wearer poisons what they strike. */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || event.getEntity() == p) return;
        Mantle m = MANTLES.get(p.getUUID());
        if (m == null) return;
        ItemStack stack = ThrallService.relicStack(p, m.relic());
        Spirit s = stack.isEmpty() ? null : covenant(stack).get(m.spirit());
        if (s != null && s.traits().contains(SpiritTraits.VENOMOUS)) event.getEntity().addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0), p);
    }

    /** A mantle's wearer would die: the spirit dies instead. */
    /** Whether {@code player} wears a spirit's mantle (it takes a death for them). */
    public static boolean mantled(UUID player) {
        return MANTLES.containsKey(player);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        Mantle m = MANTLES.remove(p.getUUID());
        if (m == null) return;
        event.setCanceled(true);
        p.setHealth(Math.min(p.getMaxHealth(), 6));
        p.serverLevel().sendParticles(ParticleTypes.SOUL, p.getX(), p.getY() + 1, p.getZ(), 40, 0.5, 0.8, 0.5, 0.05);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.6f, 0.6f);
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.5f, 0.5f);
        ItemStack stack = ThrallService.relicStack(p, m.relic());
        if (!stack.isEmpty()) fall(p, stack, m.relic(), m.spirit(), 0);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        Trial t = TRIALS.remove(id);
        if (t != null) CHALLENGED.remove(t.target());
        // A mantle worn out of the world ends: the spirit is back in the relic, unharmed.
        MANTLES.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        TRIALS.clear();
        CHALLENGED.clear();
        SPURNED.clear();
        MANTLES.clear();
        MANTLE_READY.clear();
        SPIRITS.clear();
    }

    // --- looks -------------------------------------------------------------------------------------

    /** A spirit's name as the world shows it. */
    public static Component name(Spirit s) {
        return s.kin().isEmpty()
                ? Component.translatable("covenant.relicforge.name", s.epithet(), Component.translatable(s.remains().name()))
                : Component.translatable("covenant.relicforge.fused_name", s.epithet(), Component.translatable(s.remains().name()),
                        Component.translatable(s.kin()));
    }

    /** Spirit-light coiling out of (or into) something. */
    private static void swirl(ServerLevel level, Vec3 at, double height, boolean out) {
        for (int i = 0; i < 18; i++) {
            double a = i * Math.PI * 2 / 9, y = height * i / 18.0, r = out ? 0.3 + i * 0.04 : 1.0 - i * 0.04;
            level.sendParticles(i % 3 == 0 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.END_ROD, at.x + Math.cos(a) * r, at.y + y,
                    at.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    /** A ring of spirit-light around a creature in a trial. */
    private static void ring(ServerLevel level, LivingEntity e, double radius, int points) {
        double spin = level.getGameTime() * 0.15;
        for (int i = 0; i < points; i++) {
            double a = spin + i * Math.PI * 2 / points;
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, e.getX() + Math.cos(a) * radius, e.getY() + 0.1, e.getZ() + Math.sin(a) * radius,
                    1, 0, 0.02, 0, 0);
        }
    }

    private static void bar(ServerPlayer p, Component message, ChatFormatting colour) {
        p.displayClientMessage(message.copy().withStyle(colour), true);
    }

    /** A press that did nothing: why, with the refused thunk (Juice). */
    private static void refuse(ServerPlayer p, Component why) {
        com.jams.relicforge.juice.Juice.refused(p, why.copy().withStyle(ChatFormatting.GRAY));
    }

    // --- deaths kept while their owner was away ----------------------------------------------------

    /**
     * What befell spirits while nobody carrying their relic was online (deaths, drifting back): settled, by relic, the
     * next time anyone uses it, and only if the entity was the copy the relic counts as out.
     */
    static final class Pending extends SavedData {
        static final String NAME = "relicforge_covenant_pending";

        record Event(int id, UUID entity, boolean died, double bond, double vigour) {}

        final Map<Long, List<Event>> events = new HashMap<>();

        static Pending get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(Pending::load, Pending::new, NAME);
        }

        void add(long relic, Event e) {
            events.computeIfAbsent(relic, k -> new ArrayList<>()).add(e);
            setDirty();
        }

        List<Event> take(long relic) {
            List<Event> out = events.remove(relic);
            if (out == null) return List.of();
            setDirty();
            return out;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            for (Map.Entry<Long, List<Event>> e : events.entrySet()) {
                for (Event ev : e.getValue()) {
                    CompoundTag t = new CompoundTag();
                    t.putLong("Relic", e.getKey());
                    t.putInt("Id", ev.id());
                    t.putUUID("Entity", ev.entity());
                    t.putBoolean("Died", ev.died());
                    t.putDouble("Bond", ev.bond());
                    t.putDouble("Vigour", ev.vigour());
                    list.add(t);
                }
            }
            tag.put("Events", list);
            return tag;
        }

        static Pending load(CompoundTag tag) {
            Pending p = new Pending();
            for (Tag raw : tag.getList("Events", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) raw;
                if (!t.hasUUID("Entity")) continue;
                p.events.computeIfAbsent(t.getLong("Relic"), k -> new ArrayList<>()).add(new Event(t.getInt("Id"), t.getUUID("Entity"),
                        t.getBoolean("Died"), t.getDouble("Bond"), t.getDouble("Vigour")));
            }
            return p;
        }
    }
}
