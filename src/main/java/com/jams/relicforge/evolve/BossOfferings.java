package com.jams.relicforge.evolve;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.BearerService;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.rank.Evolutions;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.fight.VanillaBosses;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Offerings at a boss's altar (Nether/End step 8, design 4b.4; core.rank.Evolutions). Relics lying at the altar as the
 * boss is summoned (the Wither: where its soul sand stood; the Dragon: on the exit portal's bedrock, by the crystals),
 * Rare or better, never evolved, their owner known (who dropped them), up to the boss's count, are taken up: the boss
 * bears them and casts them in the fight. When it dies each goes back to its owner: evolved (the pick still to make) if
 * they struck it, unchanged if not. There is no risk (NE24 A): if the boss goes without dying, or an owner isn't there,
 * the relic waits ({@link OfferingsData}) and lands at the owner's feet when they're next near the altar.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BossOfferings {
    private BossOfferings() {}

    /** In the boss's persistent data: what it took up, and where its altar is. */
    static final String TAG = "relicforge_offerings";
    /** Set once a boss has looked for offerings, so one loaded from disk doesn't look again. */
    static final String LOOKED = "relicforge_offerings_looked";
    /** How far from the dying boss an owner is handed theirs there and then. */
    static final double HAND_RANGE = 160;
    /** The shortest gap between two casts of what it bears. */
    static final int CAST_GAP = 80;
    /** How far it looks for someone to cast at. */
    static final double REACH_WITHER = 48, REACH_DRAGON = 128;

    /** As it's summoned (before MobLevels and the bearer's own join): takes up what lies at its altar. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel sl) || !(event.getEntity() instanceof Mob boss)) return;
        String kind = VanillaBosses.kind(boss);
        if (kind == null || boss.getPersistentData().getBoolean(LOOKED)) return;
        boss.getPersistentData().putBoolean(LOOKED, true);
        BlockPos altar = altar(sl, boss, kind);
        double reach = kind.equals("dragon") ? 5.5 : Evolutions.ALTAR_REACH;
        AABB box = kind.equals("dragon") ? new AABB(altar).inflate(reach, 6, reach) : new AABB(altar).inflate(reach);
        RelicBearer b = RelicBearer.get(boss).orElse(null);
        if (b == null) return;
        ListTag taken = new ListTag();
        for (ItemEntity item : sl.getEntitiesOfClass(ItemEntity.class, box, ItemEntity::isAlive)) {
            if (taken.size() >= Evolutions.offers(kind)) break;
            RelicGenome g = RelicNbt.fromStack(item.getItem()).orElse(null);
            UUID owner = thrower(item);
            if (g == null || owner == null || item.getItem().getCount() != 1 || !Evolutions.offerable(g, kind)) continue;
            if (!b.add(item.getItem(), Evolutions.offers(kind))) break;
            CompoundTag o = new CompoundTag();
            o.putUUID("Owner", owner);
            o.put("Item", item.getItem().save(new CompoundTag()));
            taken.add(o);
            sl.sendParticles(kind.equals("dragon") ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.SOUL, item.getX(), item.getY() + 0.3, item.getZ(),
                    16, 0.15, 0.3, 0.15, 0.03);
            item.discard();
        }
        if (taken.isEmpty()) return;
        CompoundTag t = new CompoundTag();
        t.put("Offers", taken);
        t.putString("Dim", sl.dimension().location().toString());
        t.putLong("Altar", altar.asLong());
        boss.getPersistentData().put(TAG, t);
        sl.playSound(null, altar, kind.equals("dragon") ? SoundEvents.END_PORTAL_FRAME_FILL : SoundEvents.SOUL_ESCAPE, SoundSource.HOSTILE, 1.2f, 0.6f);
        if (boss.isAddedToWorld()) com.jams.relicforge.bearer.BearerEvents.armed(boss, b);
        RelicForge.LOGGER.info("[fight] {} took up {} offered relic(s) at {}", kind, taken.size(), altar.toShortString());
    }

    /** The Wither's: where it rose (its soul sand was there). The Dragon's: the exit portal, on the island's middle. */
    static BlockPos altar(ServerLevel sl, Entity boss, String kind) {
        if (!kind.equals("dragon")) return boss.blockPosition();
        return sl.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.ZERO);
    }

    /** Who dropped it, if anyone (saved as "Thrower", read back without the owner having to be loaded). */
    @Nullable
    static UUID thrower(ItemEntity item) {
        CompoundTag t = new CompoundTag();
        item.saveWithoutId(t);
        return t.hasUUID("Thrower") ? t.getUUID("Thrower") : null;
    }

    /** Whether it took any up. */
    public static boolean bears(LivingEntity boss) {
        return boss.getPersistentData().contains(TAG, Tag.TAG_COMPOUND);
    }

    /** It casts what it bears, one at a time, at whoever's fighting it (the Dragon has no target of its own to cast at). */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob boss) || boss.tickCount % 20 != 7 || boss.level().isClientSide() || !bears(boss)) return;
        if (boss.isDeadOrDying() || (boss instanceof EnderDragon d && d.getPhaseManager().getCurrentPhase().isSitting() && d.getHealth() <= 1)) return;
        RelicBearer b = RelicBearer.get(boss).orElse(null);
        if (b == null || !b.bears() || b.busy()) return;
        CompoundTag t = boss.getPersistentData().getCompound(TAG);
        long now = boss.level().getGameTime();
        if (now - t.getLong("Cast") < CAST_GAP) return;
        String kind = VanillaBosses.kind(boss);
        LivingEntity target = boss.getTarget();
        double reach = "dragon".equals(kind) ? REACH_DRAGON : REACH_WITHER;
        if (!(target instanceof Player) || !target.isAlive() || boss.distanceTo(target) > reach) {
            Player near = boss.level().getNearestPlayer(boss.getX(), boss.getY(), boss.getZ(), reach,
                    e -> e instanceof Player p && !p.isCreative() && !p.isSpectator() && e.isAlive());
            if (near == null) return;
            target = near;
            boss.setTarget(near);
        }
        List<Integer> ready = new ArrayList<>();
        for (int i = 0; i < b.count(); i++) if (b.cooldown(i) <= 0 && BearerService.usable(boss, b.genome(i))) ready.add(i);
        if (ready.isEmpty()) return;
        int slot = ready.get(boss.getRandom().nextInt(ready.size()));
        t.putLong("Cast", now);
        boss.getPersistentData().put(TAG, t);
        BearerService.begin(boss, b, slot);
    }

    /**
     * It died: each owner gets theirs back, evolved if they're among {@code struck}. Called from VanillaBosses' death
     * handler with its strikers (before the bearer's own drops, which never free these).
     */
    public static void died(ServerLevel sl, LivingEntity boss, String kind, Collection<ServerPlayer> struck) {
        if (!bears(boss)) return;
        CompoundTag t = boss.getPersistentData().getCompound(TAG);
        boss.getPersistentData().remove(TAG);
        RelicBearer.get(boss).ifPresent(RelicBearer::clear);
        Set<UUID> strikers = struck.stream().map(Entity::getUUID).collect(Collectors.toSet());
        for (Tag x : t.getList("Offers", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) x;
            UUID owner = o.getUUID("Owner");
            ItemStack stack = ItemStack.of(o.getCompound("Item"));
            RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
            if (g == null) continue;
            boolean evolve = strikers.contains(owner) && Evolutions.offerable(g, kind);
            if (evolve) stack.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(Evolutions.evolve(g, kind)));
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(owner);
            if (p != null && p.level() == sl && p.distanceTo(boss) <= HAND_RANGE && p.isAlive()) {
                VanillaBosses.give(p, stack);
                if (evolve) {
                    sl.playSound(null, p.blockPosition(), kind.equals("dragon") ? SoundEvents.ENDER_EYE_DEATH : SoundEvents.WITHER_SKELETON_AMBIENT,
                            SoundSource.PLAYERS, 1f, 0.7f);
                }
            } else {
                OfferingsData.of(sl.getServer()).hold(owner, t.getString("Dim"), t.getLong("Altar"), stack);
            }
        }
    }

    /** It went without dying (despawned on Peaceful, killed by command): everything waits at the altar, unchanged. */
    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel sl) || !(event.getEntity() instanceof LivingEntity boss) || !bears(boss)) return;
        Entity.RemovalReason why = boss.getRemovalReason();
        if (why == null || !why.shouldDestroy()) return; // unloaded with its chunk, or changed dimension: it still bears them
        CompoundTag t = boss.getPersistentData().getCompound(TAG);
        boss.getPersistentData().remove(TAG);
        for (Tag x : t.getList("Offers", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) x;
            ItemStack stack = ItemStack.of(o.getCompound("Item"));
            if (!stack.isEmpty()) OfferingsData.of(sl.getServer()).hold(o.getUUID("Owner"), t.getString("Dim"), t.getLong("Altar"), stack);
        }
    }

    /** Every few seconds: anyone near an altar where something of theirs waits gets it back. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 40 != 0) return;
        OfferingsData data = OfferingsData.of(event.getServer());
        if (data.empty()) return;
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) {
            if (!p.isAlive() || p.isSpectator()) continue;
            for (ItemStack s : data.collect(p.getUUID(), p.level().dimension().location().toString(), p.blockPosition())) VanillaBosses.give(p, s);
        }
    }
}
