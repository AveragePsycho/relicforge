package com.jams.relicforge.warband;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.RuleFacts;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.WarbandRite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.warband.Rank;
import com.jams.relicforge.core.warband.Roster;
import com.jams.relicforge.core.warband.SoldierNames;
import com.jams.relicforge.core.warband.WarbandPanel;
import com.jams.relicforge.core.warband.WarbandSpec;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Warband in play (core.rite.WarbandRite, cornerstone 33). The roster (core.warband.Roster) is on the relic's stack;
 * the soldiers are the real creatures, tagged in their own data with whom they serve and the standing order (so they
 * keep to it while their commander is away), led by goals put ahead of their own (warband.SoldierGoals). A recruited
 * villager stops its village life (its brain's routines are set aside) and starts it again when sent home.
 * <ul>
 *   <li>Cast at a foe: the company goes for it. At the ground: it holds there (Fabled up, a banner is planted; Mythic,
 *       the banner's ground stays loaded so the company holds while you're away). At the sky: back to you.</li>
 *   <li>Sneak-cast at a villager who thinks well of you, a golem or a wolf: it joins.</li>
 *   <li>Sneak-use an item on a soldier: it takes it as kit (its old piece drops); empty-handed, you take its weapon back.</li>
 *   <li>Soldiers learn from fighting (ranks give health and harder blows); one that dies is gone, its name kept on the
 *       roll of the fallen.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WarbandService {
    private WarbandService() {}

    public static final String TAG = "RelicWarband";
    /** On a soldier: whom it serves and its standing order. */
    static final String SOLDIER = "RelicforgeSoldier";
    /** Who stood a golem up (audit P2): only its builder may recruit it. */
    static final String BUILDER = "RelicforgeBuilder";
    /** A soldier sent home by a command, not dismissed by its commander: struck off the roster without a fallen name. */
    static final String HOME = "home:";
    static final UUID HEALTH_ID = UUID.fromString("7b2f41c6-0e93-4d5a-a1f4-3c8e9d2b6a17");
    static final UUID DAMAGE_ID = UUID.fromString("c4e8a0d2-5b17-4f63-9e2a-8d1b7f3c5e90");
    static final int BANNER_RGB = WarbandPanel.BANNER_RGB;
    /** How far a cast order reaches, and soldiers it reaches. */
    static final double ORDER_REACH = 64;
    /** Chunks kept loaded round a Mythic company's banner (the banner's and each beside it). */
    static final int HOLD_CHUNKS = 1;

    /** One player's Warband relic as it stood at the last look. */
    record Live(UUID owner, long seed, WarbandSpec spec, Roster roster) {}

    private static final Map<UUID, List<Live>> LIVE = new ConcurrentHashMap<>();
    /** Soldiers loaded now, by their commander. */
    private static final Map<UUID, Set<Mob>> SOLDIERS = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return WarbandRite.actions(recruitable(player, lookedAt(player)));
        }

        @Override
        @Nullable
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            Roster r = read(ThrallService.relicStack(player, genome.seed()));
            if (WarbandRite.RECRUIT.equals(action)) {
                if (r.size() >= WarbandSpec.of(rite).squad()) return Component.translatable("message.relicforge.warband.full");
                if (lookedAt(player) instanceof Villager v && v.getPlayerReputation(player) < 0) {
                    return Component.translatable("message.relicforge.warband.distrust");
                }
                return null;
            }
            if (WarbandRite.COMMAND.equals(action) && r.size() == 0) return Component.translatable("message.relicforge.warband.none");
            return null;
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            Set<String> near = new HashSet<>();
            for (Mob m : SOLDIERS.getOrDefault(player.getUUID(), Set.of())) if (m.isAlive()) near.add(m.getUUID().toString());
            return WarbandPanel.page(read(stack), WarbandSpec.of(rite), near);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            WarbandSpec spec = WarbandSpec.of(rite);
            Roster r = read(stack);
            WarbandPanel.Result res = WarbandPanel.apply(r, spec, action);
            if (res.after().equals(r)) return;
            if (res.dismissed() != null) {
                Mob m = soldier(player, res.dismissed());
                if (m != null) release(m);
            }
            commit(player, stack, genome.seed(), spec, r, res.after());
        }
    };

    // --- state -----------------------------------------------------------------------------------------------

    public static Roster read(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? Roster.EMPTY : Roster.fromJson(tag.getString(TAG));
    }

    static void save(Player p, ItemStack stack, Roster r) {
        if (stack.isEmpty()) return;
        stack.getOrCreateTag().putString(TAG, r.toJson());
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    /** Saves {@code after} and carries what changed out to the soldiers and the banner. */
    static void commit(ServerPlayer p, ItemStack stack, long seed, WarbandSpec spec, Roster before, Roster after) {
        save(p, stack, after);
        boolean holding = spec.holdsAway() && after.hasPoint() && !after.order().equals(Roster.GUARD);
        boolean held = spec.holdsAway() && before.hasPoint() && !before.order().equals(Roster.GUARD);
        if (held && (!holding || !samePoint(before, after))) forceAround(p.server, before, false);
        if (holding && (!held || !samePoint(before, after))) forceAround(p.server, after, true);
        refresh(p);
        orderAll(p, seed, after);
    }

    private static boolean samePoint(Roster a, Roster b) {
        return a.dim().equals(b.dim()) && a.x() == b.x() && a.y() == b.y() && a.z() == b.z();
    }

    /** The standing order a soldier keeps, in its own data. */
    @Nullable
    static CompoundTag data(Entity e) {
        CompoundTag d = e.getPersistentData();
        return d.contains(SOLDIER, Tag.TAG_COMPOUND) ? d.getCompound(SOLDIER) : null;
    }

    @Nullable
    static ServerPlayer owner(Entity e) {
        CompoundTag t = data(e);
        if (t == null || !t.hasUUID("owner") || e.getServer() == null) return null;
        return e.getServer().getPlayerList().getPlayer(t.getUUID("owner"));
    }

    /** Whether {@code e} is one of {@code commander}'s soldiers (Allies counts it on their side). */
    public static boolean serves(Entity e, LivingEntity commander) {
        CompoundTag t = data(e);
        return t != null && t.hasUUID("owner") && t.getUUID("owner").equals(commander.getUUID());
    }

    public static boolean soldier(Entity e) {
        return data(e) != null;
    }

    /** A soldier's rank, from its experience (recruit for anything else). */
    public static Rank rankOf(Entity e) {
        CompoundTag t = data(e);
        return Rank.of(t == null ? 0 : t.getInt("xp"));
    }

    @Nullable
    static Mob soldier(ServerPlayer p, String id) {
        for (Mob m : SOLDIERS.getOrDefault(p.getUUID(), Set.of())) if (m.getUUID().toString().equals(id)) return m;
        return null;
    }

    // --- casting ---------------------------------------------------------------------------------------------

    @Nullable
    static LivingEntity lookedAt(ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(12));
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(p.level(), p, eye, end,
                p.getBoundingBox().expandTowards(p.getLookAngle().scale(12)).inflate(1), e -> e instanceof LivingEntity && e.isAlive());
        return hit != null && hit.getEntity() instanceof LivingEntity le && p.hasLineOfSight(le) ? le : null;
    }

    /**
     * Whether {@code e} can join {@code p}'s company: a grown villager who clearly likes them, a golem they built, or a
     * wolf not someone else's (audit 2026-10-25 P2, Q21 A: nobody takes another player's villagers or golems).
     */
    static boolean recruitable(ServerPlayer p, @Nullable LivingEntity e) {
        if (!(e instanceof Mob m) || !m.isAlive() || soldier(m)) return false;
        if (m.isLeashed() && m.getLeashHolder() != p) return false;
        if (m instanceof Villager v) return !v.isBaby() && likes(v, p.getUUID());
        if (m instanceof IronGolem || m instanceof SnowGolem) return p.getUUID().equals(builder(m));
        if (m instanceof Wolf w) return !w.isBaby() && (!w.isTame() || w.isOwnedBy(p)) && !w.isAngry();
        return false;
    }

    /**
     * A villager who clearly likes {@code who}: good gossip of them (a trade or a cure) and no bad, and one no other
     * player has traded with.
     */
    static boolean likes(Villager v, UUID who) {
        var gossip = v.getGossips();
        int good = gossip.getReputation(who, t -> t == GossipType.TRADING || t == GossipType.MAJOR_POSITIVE || t == GossipType.MINOR_POSITIVE);
        int bad = gossip.getReputation(who, t -> t == GossipType.MAJOR_NEGATIVE || t == GossipType.MINOR_NEGATIVE);
        if (good <= 0 || bad > 0) return false;
        MinecraftServer server = v.getServer();
        for (var en : gossip.getGossipEntries().entrySet()) {
            if (en.getKey().equals(who) || en.getValue().getInt(GossipType.TRADING) <= 0) continue;
            // Someone else traded here: a player the server knows makes it their villager too.
            if (server == null || server.getPlayerList().getPlayer(en.getKey()) != null
                    || server.getProfileCache() != null && server.getProfileCache().get(en.getKey()).isPresent()) return false;
        }
        return true;
    }

    /** Who built a golem: the nearest player when it was made, or null for village golems and older ones. */
    @Nullable
    public static UUID builder(Mob golem) {
        CompoundTag d = golem.getPersistentData();
        return d.hasUUID(BUILDER) ? d.getUUID(BUILDER) : null;
    }

    /** A golem stood up by a player is marked with its builder, the nearest player within 8 blocks. */
    @SubscribeEvent
    public static void built(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) return;
        Entity e = event.getEntity();
        boolean made = e instanceof IronGolem g && g.isPlayerCreated() || e instanceof SnowGolem;
        if (!made || e.getPersistentData().hasUUID(BUILDER)) return;
        Player near = event.getLevel().getNearestPlayer(e, 8);
        if (near != null && !near.isSpectator()) e.getPersistentData().putUUID(BUILDER, near.getUUID());
    }

    /**
     * An admin sends home every soldier of {@code owner} (audit P2): those about now at once, the rest as they load. The
     * commander's roster strikes them off when they're next on. Returns how many were about.
     */
    public static int releaseAll(MinecraftServer server, UUID owner) {
        FallenData fallen = FallenData.of(server);
        fallen.released(owner, server.overworld().getGameTime());
        int n = 0;
        for (Mob m : List.copyOf(SOLDIERS.getOrDefault(owner, Set.of()))) {
            sendHome(fallen, m, owner);
            n++;
        }
        return n;
    }

    private static void sendHome(FallenData fallen, Mob m, UUID owner) {
        CompoundTag t = data(m);
        if (t != null) fallen.add(owner, t.getLong("relic"), HOME + m.getUUID());
        release(m);
    }

    /** A soldier loading after its commander's company was sent home goes home too. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void homeward(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob m) || event.getLevel().getServer() == null) return;
        CompoundTag t = data(m);
        if (t == null || !t.hasUUID("owner")) return;
        Long at = FallenData.of(event.getLevel().getServer()).releasedAt(t.getUUID("owner"));
        if (at != null && t.getLong("since") < at) sendHome(FallenData.of(event.getLevel().getServer()), m, t.getUUID("owner"));
    }

    static void castBy(CastContext ctx, ServerPlayer p, Rite rite) {
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        WarbandSpec spec = WarbandSpec.of(rite);
        Roster r = read(stack).fitted(spec.squad());
        String action = PressBindings.taken(p, ctx.genome());
        if (WarbandRite.RECRUIT.equals(action)) {
            LivingEntity e = lookedAt(p);
            if (!recruitable(p, e) || r.size() >= spec.squad()) return;
            recruit(ctx, p, stack, spec, r, (Mob) e);
            return;
        }
        if (r.size() == 0) return;
        LivingEntity aimed = RuleFacts.aimed(ctx);
        if (aimed != null && Allies.foe(p, aimed) && aimed.distanceTo(p) <= ORDER_REACH) {
            int n = 0;
            for (Mob m : SOLDIERS.getOrDefault(p.getUUID(), Set.of())) {
                if (m.isAlive() && m.level() == p.level() && m.distanceTo(p) <= ORDER_REACH) {
                    m.setTarget(aimed);
                    n++;
                }
            }
            if (n > 0) {
                ctx.level().sendParticles(ParticleTypes.CRIT, aimed.getX(), aimed.getY() + aimed.getBbHeight() + 0.4, aimed.getZ(), 12, 0.3, 0.2, 0.3, 0.1);
                p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.9f, 1.4f);
            }
            return;
        }
        Vec3 eye = p.getEyePosition();
        Vec3 end = Targeting.blockEnd(ctx, eye, p.getLookAngle(), ORDER_REACH);
        boolean ground = end.distanceTo(eye) < ORDER_REACH - 0.5;
        Roster after;
        if (!ground) {
            after = r.ordered(Roster.GUARD);
            p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.9f, 1.0f);
        } else {
            BlockPos at = BlockPos.containing(end.x, end.y + 0.05, end.z);
            // Stand on the ground the cast hit, not in it.
            if (!ctx.level().getBlockState(at).getCollisionShape(ctx.level(), at).isEmpty()) at = at.above();
            String order = r.order().equals(Roster.ADVANCE) ? Roster.ADVANCE : Roster.HOLD;
            if (spec.banners()) plantBanner(ctx, r, at);
            after = r.at(ctx.level().dimension().location().toString(), at.getX(), at.getY(), at.getZ(), p.getYRot(), order);
            // Mythic: a company that holds its banner's ground while you're away (a routine order, so no banner).
            if (spec.holdsAway() && !r.soldiers().isEmpty()) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/warband_mythic");
            ctx.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5, 10, 0.4, 0.2, 0.4, 0);
            p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.9f, 0.8f);
        }
        commit(p, stack, ctx.genome().seed(), spec, r, after);
    }

    static void recruit(CastContext ctx, ServerPlayer p, ItemStack stack, WarbandSpec spec, Roster r, Mob m) {
        String name = m.hasCustomName() ? m.getCustomName().getString() : SoldierNames.name(ctx.genome().seed(), r.recruited());
        Roster after = r.recruit(m.getUUID().toString(), name, kindOf(m), spec.squad());
        if (after == r) return;
        if (m instanceof Wolf w && !w.isTame()) w.tame(p);
        m.setCustomName(Component.literal(name));
        m.setPersistenceRequired();
        CompoundTag t = new CompoundTag();
        t.putUUID("owner", p.getUUID());
        t.putLong("relic", ctx.genome().seed());
        t.putInt("xp", 0);
        t.putLong("since", ctx.level().getGameTime());
        m.getPersistentData().put(SOLDIER, t);
        enlist(m);
        ctx.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, m.getX(), m.getY() + m.getBbHeight(), m.getZ(), 12, 0.4, 0.3, 0.4, 0);
        p.playNotifySound(SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 1f, 1f);
        commit(p, stack, ctx.genome().seed(), spec, r, after);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/warband");
    }

    /** Puts the soldier's goals on it (once) and sets a villager's routines aside. */
    static void enlist(Mob m) {
        if (m.level().isClientSide()) return;
        boolean has = m.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof SoldierGoals.Keep);
        if (!has) {
            m.goalSelector.addGoal(0, new SoldierGoals.Keep(m));
            m.targetSelector.addGoal(0, new SoldierGoals.Defend(m));
            if (m.getAttribute(Attributes.ATTACK_DAMAGE) == null && !(m instanceof SnowGolem)) m.goalSelector.addGoal(1, new SoldierGoals.Strike(m));
        }
        if (m instanceof Villager v) v.getBrain().removeAllBehaviors();
        ranked(m);
        CompoundTag t = data(m);
        if (t != null && t.hasUUID("owner")) SOLDIERS.computeIfAbsent(t.getUUID("owner"), k -> ConcurrentHashMap.newKeySet()).add(m);
    }

    /** Sends a soldier home: its tag, goals and rank go, a villager takes up its life again. */
    static void release(Mob m) {
        CompoundTag t = data(m);
        if (t != null && t.hasUUID("owner")) {
            Set<Mob> s = SOLDIERS.get(t.getUUID("owner"));
            if (s != null) s.remove(m);
        }
        m.getPersistentData().remove(SOLDIER);
        m.goalSelector.removeAllGoals(g -> g instanceof SoldierGoals.Keep || g instanceof SoldierGoals.Strike);
        m.targetSelector.removeAllGoals(g -> g instanceof SoldierGoals.Defend);
        m.setTarget(null);
        modifier(m.getAttribute(Attributes.MAX_HEALTH), HEALTH_ID, 0);
        modifier(m.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE_ID, 0);
        if (m instanceof Villager v && m.level() instanceof ServerLevel sl) v.refreshBrain(sl);
    }

    /** The soldier's rank, as health and a harder blow. */
    static void ranked(Mob m) {
        CompoundTag t = data(m);
        Rank rank = Rank.of(t == null ? 0 : t.getInt("xp"));
        float before = m.getMaxHealth();
        modifier(m.getAttribute(Attributes.MAX_HEALTH), HEALTH_ID, rank.health() - 1);
        modifier(m.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE_ID, rank.damage() - 1);
        if (m.getMaxHealth() > before) m.heal(m.getMaxHealth() - before);
    }

    private static void modifier(@Nullable AttributeInstance a, UUID id, double amount) {
        if (a == null) return;
        AttributeModifier have = a.getModifier(id);
        if (have != null && Math.abs(have.getAmount() - amount) < 1e-6) return;
        a.removeModifier(id);
        if (amount > 0) a.addPermanentModifier(new AttributeModifier(id, "Warband rank", amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** Copies the roster's order onto each soldier loaded now. */
    static void orderAll(ServerPlayer p, long seed, Roster r) {
        for (Mob m : SOLDIERS.getOrDefault(p.getUUID(), Set.of())) {
            CompoundTag t = data(m);
            if (t == null || t.getLong("relic") != seed) continue;
            int i = r.indexOf(m.getUUID().toString());
            if (i < 0) continue;
            t.putString("order", r.order());
            t.putString("formation", r.formation());
            t.putInt("slot", i);
            t.putInt("count", r.size());
            if (r.hasPoint()) {
                t.putString("dim", r.dim());
                t.putInt("x", r.x());
                t.putInt("y", r.y());
                t.putInt("z", r.z());
                t.putFloat("yaw", r.yaw());
            } else {
                t.remove("dim");
            }
            if (m.getTarget() != null && Allies.of(p, m.getTarget())) m.setTarget(null);
        }
    }

    /** Fabled up: a banner where the company holds (the last one comes down). */
    static void plantBanner(CastContext ctx, Roster r, BlockPos at) {
        ServerLevel level = ctx.level();
        if (r.hasPoint() && r.dim().equals(level.dimension().location().toString())) {
            BlockPos old = new BlockPos(r.x(), r.y(), r.z());
            if (!old.equals(at) && level.getBlockState(old).is(Blocks.RED_BANNER)) level.removeBlock(old, false);
        }
        BlockState banner = Blocks.RED_BANNER.defaultBlockState();
        if (level.getBlockState(at).canBeReplaced() && banner.canSurvive(level, at) && Casters.mayEdit(ctx, at, banner)) level.setBlockAndUpdate(at, banner);
    }

    /**
     * Mythic: the banner's ground stays loaded while the company holds it. Audit 2026-10-25 (P3): the ground is held by
     * chunk tickets in {@link WarbandHolds}, brought up to date from the worn relics each {@link #refresh}; all that's
     * left here is clearing the vanilla forced flag older builds set round a banner they let go of.
     */
    static void forceAround(MinecraftServer server, Roster r, boolean force) {
        if (force) return;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(r.dim())));
        if (level == null) return;
        int cx = r.x() >> 4, cz = r.z() >> 4;
        for (int dx = -HOLD_CHUNKS; dx <= HOLD_CHUNKS; dx++)
            for (int dz = -HOLD_CHUNKS; dz <= HOLD_CHUNKS; dz++)
                if (level.getForcedChunks().contains(net.minecraft.world.level.ChunkPos.asLong(cx + dx, cz + dz))) level.setChunkForced(cx + dx, cz + dz, false);
    }

    /** The holds {@code p}'s worn Warband relics want now (Mythic, a point set, not guarding), for {@link WarbandHolds}. */
    static void holds(ServerPlayer p, List<Live> live) {
        List<WarbandHolds.Want> wants = new ArrayList<>();
        Set<Long> worn = new HashSet<>();
        for (Live l : live) {
            worn.add(l.seed());
            Roster r = l.roster();
            if (l.spec().holdsAway() && r.hasPoint() && !r.order().equals(Roster.GUARD)) wants.add(new WarbandHolds.Want(l.seed(), r.dim(), r.x(), r.z()));
        }
        WarbandHolds.sync(p, wants, worn);
    }

    // --- the company at work ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Mob m && soldier(m)) enlist(m);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long now = server.overworld().getGameTime();
        if (now % 20 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) refresh(p);
        for (Set<Mob> set : SOLDIERS.values()) set.removeIf(m -> m.isRemoved() || !soldier(m));
        if (now % 60 == 0) standardMends();
        if (now % 100 == 0) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) settle(p);
        }
    }

    static void refresh(ServerPlayer p) {
        List<Live> out = new ArrayList<>();
        for (RelicGenome g : SignatureService.equipped(p)) {
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(WarbandRite.ID)) continue;
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (!stack.isEmpty()) out.add(new Live(p.getUUID(), g.seed(), WarbandSpec.of(rite), read(stack)));
        }
        if (out.isEmpty()) LIVE.remove(p.getUUID());
        else LIVE.put(p.getUUID(), out);
        holds(p, out);
    }

    /** Brings the roster up to what happened while its commander was away (deaths, experience) and re-orders. */
    static void settle(ServerPlayer p) {
        FallenData fallen = FallenData.of(p.server);
        for (Live l : LIVE.getOrDefault(p.getUUID(), List.of())) {
            ItemStack stack = ThrallService.relicStack(p, l.seed());
            if (stack.isEmpty()) continue;
            Roster r = read(stack);
            Roster after = r;
            for (String dead : fallen.take(p.getUUID(), l.seed())) {
                after = dead.startsWith(HOME) ? after.lost(dead.substring(HOME.length()), false) : after.lost(dead, true);
            }
            for (Mob m : SOLDIERS.getOrDefault(p.getUUID(), Set.of())) {
                CompoundTag t = data(m);
                if (t == null || t.getLong("relic") != l.seed()) continue;
                int i = after.indexOf(m.getUUID().toString());
                if (i < 0) {
                    // Not on the roster any more (sent home from a copy of the relic, or cut by a rarity change).
                    release(m);
                    continue;
                }
                int gained = t.getInt("xp") - after.soldiers().get(i).xp();
                if (gained > 0) after = after.gained(m.getUUID().toString(), gained);
            }
            if (!after.equals(r)) save(p, stack, after);
            orderAll(p, l.seed(), after);
        }
    }

    /** The battle standard: soldiers near their banner mend. */
    static void standardMends() {
        for (Map.Entry<UUID, Set<Mob>> en : SOLDIERS.entrySet()) {
            for (Mob m : en.getValue()) if (m.isAlive() && m.getHealth() < m.getMaxHealth() && standardBonus(m) > 1) m.heal(1);
        }
    }

    /** What the battle standard multiplies a soldier's blows by where it stands (1 away from it). */
    static double standardBonus(Mob m) {
        CompoundTag t = data(m);
        if (t == null || !t.hasUUID("owner")) return 1;
        for (Live l : LIVE.getOrDefault(t.getUUID("owner"), List.of())) {
            if (l.seed() == t.getLong("relic") && nearBanner(l, m)) return 1 + WarbandSpec.STANDARD_BONUS;
        }
        return 1;
    }

    private static boolean nearBanner(Live l, Entity e) {
        Roster r = l.roster();
        if (!l.spec().standard() || !r.hasPoint() || r.order().equals(Roster.GUARD)) return false;
        if (!e.level().dimension().location().toString().equals(r.dim())) return false;
        return e.position().distanceToSqr(r.x() + 0.5, r.y(), r.z() + 0.5) <= WarbandSpec.STANDARD_RADIUS * WarbandSpec.STANDARD_RADIUS;
    }

    /** The battle standard on the relic's own hits: its bearer fights harder by their banner. */
    public static double hitMultiplier(CastContext ctx, LivingEntity target) {
        if (!(ctx.caster() instanceof ServerPlayer p)) return 1;
        for (Live l : LIVE.getOrDefault(p.getUUID(), List.of())) if (l.seed() == ctx.genome().seed() && nearBanner(l, p)) return 1 + WarbandSpec.STANDARD_BONUS;
        return 1;
    }

    /** The rally payload: the caster's allies near what it hit go for it. */
    public static void rally(CastContext ctx, LivingEntity target, EffectSpec e) {
        if (!target.isAlive() || !Allies.foe(ctx.caster(), target)) return;
        double r = e.num("radius", WarbandRite.RALLY_RADIUS);
        for (Mob m : ctx.level().getEntitiesOfClass(Mob.class, target.getBoundingBox().inflate(r), m -> m != target && m.isAlive())) {
            if (Allies.of(ctx.caster(), m) && m.getTarget() != target) m.setTarget(target);
        }
        ctx.level().sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() + 0.3, target.getZ(), 6, 0.2, 0.1, 0.2, 0.05);
    }

    // --- events ----------------------------------------------------------------------------------------------

    /** Soldiers never hurt their commander or the commander's allies; landing blows teaches them. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void hurt(LivingHurtEvent event) {
        Entity by = event.getSource().getEntity();
        if (!(by instanceof Mob m) || event.getEntity().level().isClientSide()) return;
        CompoundTag t = data(m);
        if (t == null) return;
        ServerPlayer owner = owner(m);
        if (owner != null && Allies.of(owner, event.getEntity())) {
            event.setCanceled(true);
            m.setTarget(null);
            return;
        }
        // Attack-attribute soldiers (golems, wolves) take the standard's bonus here; the others' blows already carry it.
        if (m.getAttribute(Attributes.ATTACK_DAMAGE) != null) event.setAmount(event.getAmount() * (float) standardBonus(m));
        learn(m, t, Rank.HIT_XP);
    }

    static void learn(Mob m, CompoundTag t, int xp) {
        WarbandSpec spec = null;
        if (t.hasUUID("owner")) {
            for (Live l : LIVE.getOrDefault(t.getUUID("owner"), List.of())) if (l.seed() == t.getLong("relic")) spec = l.spec();
        }
        int gain = (int) Math.round(xp * (spec == null ? 1 : spec.xpMult()));
        Rank before = Rank.of(t.getInt("xp"));
        t.putInt("xp", t.getInt("xp") + gain);
        Rank after = Rank.of(t.getInt("xp"));
        if (after != before) {
            ranked(m);
            ((ServerLevel) m.level()).sendParticles(ParticleTypes.TOTEM_OF_UNDYING, m.getX(), m.getY() + m.getBbHeight(), m.getZ(), 16, 0.3, 0.3, 0.3, 0.2);
            ServerPlayer owner = owner(m);
            if (owner != null) owner.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.3f);
        }
    }

    @SubscribeEvent
    public static void died(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide()) return;
        if (event.getSource().getEntity() instanceof Mob killer && data(killer) != null) {
            learn(killer, data(killer), EffectPrimitives.boss(dead) ? Rank.BOSS_XP : Rank.KILL_XP);
        }
        CompoundTag t = data(dead);
        if (t == null || !t.hasUUID("owner") || !(dead instanceof Mob m)) return;
        UUID owner = t.getUUID("owner");
        Set<Mob> s = SOLDIERS.get(owner);
        if (s != null) s.remove(m);
        // A fallen soldier is gone: struck off the roster (now, or when its commander is next about), its name kept.
        FallenData.of(dead.getServer()).add(owner, t.getLong("relic"), dead.getUUID().toString());
        ServerPlayer p = dead.getServer().getPlayerList().getPlayer(owner);
        if (p != null) {
            p.playNotifySound(SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.8f, 0.5f);
            settle(p);
        }
    }

    /** Sneak-use an item on your soldier: it takes it as kit; empty-handed, you take its weapon back. */
    @SubscribeEvent
    public static void interact(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getTarget() instanceof Mob m) || !serves(m, p) || !p.isSecondaryUseActive()) return;
        if (event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        ItemStack held = p.getMainHandItem();
        if (held.isEmpty()) {
            ItemStack weapon = m.getItemBySlot(EquipmentSlot.MAINHAND);
            if (weapon.isEmpty()) return;
            m.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            p.getInventory().placeItemBackInInventory(weapon);
        } else {
            EquipmentSlot slot = Mob.getEquipmentSlotForItem(held);
            ItemStack old = m.getItemBySlot(slot);
            ItemStack kit = held.split(1);
            m.setItemSlot(slot, kit);
            // Kit is the soldier's own: it drops where it falls.
            m.setDropChance(slot, 2f);
            if (!old.isEmpty()) p.getInventory().placeItemBackInInventory(old);
            p.playNotifySound(SoundEvents.ARMOR_EQUIP_GENERIC, SoundSource.PLAYERS, 1f, 1f);
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        LIVE.clear();
        SOLDIERS.clear();
    }

    private static String kindOf(Entity e) {
        var key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return key == null ? "" : key.toString();
    }

    /** Soldiers who died while their commander was away, struck off the roster when they're next about. */
    static final class FallenData extends SavedData {
        static final String NAME = "relicforge_warband_fallen";
        final Map<String, List<String>> dead = new java.util.HashMap<>();

        static FallenData of(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FallenData::load, FallenData::new, NAME);
        }

        static String key(UUID owner, long relic) {
            return owner + "|" + relic;
        }

        void add(UUID owner, long relic, String id) {
            dead.computeIfAbsent(key(owner, relic), k -> new ArrayList<>()).add(id);
            setDirty();
        }

        /** When an admin last sent {@code owner}'s company home, or null. */
        @Nullable
        Long releasedAt(UUID owner) {
            List<String> l = dead.get("released|" + owner);
            if (l == null || l.isEmpty()) return null;
            try {
                return Long.parseLong(l.get(0));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        void released(UUID owner, long at) {
            dead.put("released|" + owner, new ArrayList<>(List.of(Long.toString(at))));
            setDirty();
        }

        List<String> take(UUID owner, long relic) {
            List<String> out = dead.remove(key(owner, relic));
            if (out == null) return List.of();
            setDirty();
            return out;
        }

        static FallenData load(CompoundTag tag) {
            FallenData d = new FallenData();
            for (String k : tag.getAllKeys()) {
                List<String> ids = new ArrayList<>();
                for (Tag t : tag.getList(k, Tag.TAG_STRING)) ids.add(t.getAsString());
                d.dead.put(k, ids);
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            dead.forEach((k, ids) -> {
                ListTag l = new ListTag();
                for (String id : ids) l.add(StringTag.valueOf(id));
                tag.put(k, l);
            });
            return tag;
        }
    }
}
