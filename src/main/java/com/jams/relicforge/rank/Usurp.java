package com.jams.relicforge.rank;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.rank.RankRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Usurp payload, a Fabled entry (rf124): a hit on a creature or player that bears relics borrows one of
 * them (an instant one, the one they have up if it's a player) for {@link RankRules#USURP_TICKS}. It goes dim
 * for them, on cooldown for as long, and the usurping relic casts it instead of itself until the borrow runs
 * out. Kill the one you took it from while you still hold it and their relic leaves a shard of itself (its
 * rarity, its elements) at your feet. One borrow at a time, then a rest. In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Usurp {
    private Usurp() {}

    public static final String ID = "usurp";

    record Borrow(long usurper, RelicGenome genome, CastProfile profile, UUID from, long until) {}

    private static final Map<UUID, Borrow> BORROWS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> REST = new ConcurrentHashMap<>();

    /** The usurp payload struck {@code target}. */
    public static void hit(CastContext ctx, LivingEntity target) {
        if (!(ctx.caster() instanceof ServerPlayer player) || target == player) return;
        long now = ctx.level().getGameTime();
        if (BORROWS.containsKey(player.getUUID()) || REST.getOrDefault(player.getUUID(), 0L) > now) return;
        RelicGenome taken = take(target);
        if (taken == null) return;
        CastProfile profile = CastProfile.of(taken, RelicContent.pool(), CastContext.book(player));
        BORROWS.put(player.getUUID(), new Borrow(ctx.genome().seed(), taken, profile, target.getUUID(), now + RankRules.USURP_TICKS));
        REST.put(player.getUUID(), now + RankRules.USURP_TICKS + RankRules.USURP_REST);
        Vec3 from = target.getBoundingBox().getCenter();
        Visuals.send(ctx.level(), VfxPacket.Kind.USURP, taken, from, new Vec3(player.getId(), 0, 0), target.getBbHeight(), 1);
        ctx.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 0.7f);
        ctx.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0f, 1.3f);
        player.displayClientMessage(Component.translatable("message.relicforge.usurp.taken", taken.name(),
                RankRules.USURP_TICKS / 20).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        if (target instanceof ServerPlayer victim) {
            victim.displayClientMessage(Component.translatable("message.relicforge.usurp.stolen", taken.name(), player.getDisplayName())
                    .withStyle(ChatFormatting.DARK_PURPLE), true);
        }
    }

    /** Dims one of the target's instant relics and returns it, or null if it bears none. */
    @Nullable
    private static RelicGenome take(LivingEntity target) {
        if (target instanceof ServerPlayer victim) {
            SpatialCore core = SpatialCore.get(victim).orElse(null);
            if (core == null) return null;
            int pick = borrowable(core.genome(core.selected()), core.profile(core.selected())) ? core.selected() : -1;
            for (int i = 0; pick < 0 && i < SpatialCore.SEATS; i++) if (borrowable(core.genome(i), core.profile(i))) pick = i;
            if (pick < 0) return null;
            core.setCooldown(pick, Math.max(core.cooldown(pick), RankRules.USURP_TICKS));
            core.markStateDirty();
            return core.genome(pick);
        }
        RelicBearer bearer = RelicBearer.get(target).orElse(null);
        if (bearer == null || !bearer.bears()) return null;
        for (int i = 0; i < bearer.count(); i++) {
            if (!borrowable(bearer.genome(i), bearer.profile(i))) continue;
            bearer.setCooldown(i, Math.max(bearer.cooldown(i), RankRules.USURP_TICKS));
            return bearer.genome(i);
        }
        return null;
    }

    private static boolean borrowable(@Nullable RelicGenome g, @Nullable CastProfile p) {
        if (g == null || p == null || !g.isActive() || p.mode() != CastMode.INSTANT || g.payloads().contains(ID)) return false;
        Set<String> tags = RelicContent.pool().get(AxisType.DELIVERY, g.delivery()).map(e -> e.provides()).orElse(Set.of());
        return !tags.contains("rite_cast") && !tags.contains("set_piece");
    }

    /** What casting {@code genome} fires right now: the relic it borrowed, or null to cast as itself. */
    @Nullable
    public static Borrowed borrowed(ServerPlayer player, RelicGenome genome) {
        Borrow b = BORROWS.get(player.getUUID());
        if (b == null || b.usurper() != genome.seed() || b.until() <= player.level().getGameTime()) return null;
        return new Borrowed(b.genome(), b.profile());
    }

    public record Borrowed(RelicGenome genome, CastProfile profile) {}

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (BORROWS.isEmpty() || !(event.getSource().getEntity() instanceof ServerPlayer killer)) return;
        Borrow b = BORROWS.get(killer.getUUID());
        LivingEntity dead = event.getEntity();
        if (b == null || !dead.getUUID().equals(b.from()) || b.until() <= dead.level().getGameTime()) return;
        BORROWS.remove(killer.getUUID());
        ServerLevel level = (ServerLevel) dead.level();
        Vec3 at = killer.position().add(0, 0.5, 0);
        ItemEntity shard = new ItemEntity(level, at.x, at.y, at.z,
                RelicShardItem.create(com.jams.relicforge.core.drop.DropTable.shardRank(b.genome().rarity()), // Rare at most (rf395)
                        Set.copyOf(b.genome().elements()), 1));
        shard.setDefaultPickUpDelay();
        level.addFreshEntity(shard);
        Visuals.send(level, VfxPacket.Kind.USURP, b.genome(), dead.getBoundingBox().getCenter(), new Vec3(killer.getId(), 1, 0),
                dead.getBbHeight(), 2);
        level.playSound(null, killer.getX(), killer.getY(), killer.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.2f, 0.8f);
        killer.displayClientMessage(Component.translatable("message.relicforge.usurp.kept", b.genome().name())
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BORROWS.isEmpty() || event.getServer().getTickCount() % 10 != 0) return;
        for (var e : BORROWS.entrySet()) {
            ServerPlayer p = event.getServer().getPlayerList().getPlayer(e.getKey());
            if (p == null || e.getValue().until() <= p.level().getGameTime()) {
                BORROWS.remove(e.getKey());
                if (p != null) {
                    p.displayClientMessage(Component.translatable("message.relicforge.usurp.returned", e.getValue().genome().name())
                            .withStyle(ChatFormatting.GRAY), true);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        BORROWS.remove(event.getEntity().getUUID());
    }
}
