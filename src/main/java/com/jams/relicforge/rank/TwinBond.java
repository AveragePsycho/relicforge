package com.jams.relicforge.rank;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.rank.Twins;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Twin relics in play (rf127, core.rank.Twins). The bond is two stack tags on each of the pair: {@link #TAG} (the
 * pair's id, the first one's seed) and {@link #OF} (the other's name, for the tooltip). Every second the server
 * looks for bonds held in two players' cores and links those players; resonance needs no link, only both in one
 * core. The Unleash key on a linked twin swaps places (sneaking: looks through the partner's eyes; the client
 * moves its camera, client.vfx.TwinFx).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class TwinBond {
    private TwinBond() {}

    public static final String TAG = "RelicTwin", OF = "RelicTwinOf";

    /** Who each player is linked to, refreshed every second. */
    private static final Map<UUID, UUID> PARTNER = new HashMap<>();
    /** When each player's bond may next be used (game time). */
    private static final Map<UUID, Long> REST = new HashMap<>();
    private static boolean splitting;

    /** The pair's id on a stack, or 0 for none. */
    public static long bond(ItemStack s) {
        return s.getTag() == null ? 0 : s.getTag().getLong(TAG);
    }

    @Nullable
    public static String twinName(ItemStack s) {
        return s.getTag() == null || !s.getTag().contains(OF) ? null : s.getTag().getString(OF);
    }

    /** Ties two relic stacks together as a pair. */
    public static void tie(ItemStack a, RelicGenome ga, ItemStack b, RelicGenome gb) {
        CompoundTag ta = a.getOrCreateTag(), tb = b.getOrCreateTag();
        ta.putLong(TAG, ga.seed());
        tb.putLong(TAG, ga.seed());
        ta.putString(OF, gb.name());
        tb.putString(OF, ga.name());
    }

    /** A relic was just forged into {@code result}: if it comes as a pair, its twin (already tied), else empty. */
    public static ItemStack forged(RelicGenome relic, ItemStack result) {
        if (!Twins.bonded(relic)) return ItemStack.EMPTY;
        return pairFor(relic, result);
    }

    /** Its twin, tied to {@code stack}. */
    public static ItemStack pairFor(RelicGenome relic, ItemStack stack) {
        RelicGenome twin = Twins.twinOf(relic, RelicContent.generator());
        ItemStack other = RelicNbt.toStack(twin);
        tie(stack, relic, other, twin);
        return other;
    }

    // --- resonance --------------------------------------------------------------------------------

    /** {@code slot} was just cast as an instant: its twin in the same core echoes it. */
    public static void resonate(ServerPlayer player, SpatialCore core, int slot) {
        long bond = bond(core.seatStack(slot));
        if (bond == 0) return;
        for (int j = 0; j < SpatialCore.SEATS; j++) {
            if (j == slot || bond(core.seatStack(j)) != bond || !Conduit.ready(player, core, j)) continue;
            RelicGenome g = core.genome(j);
            CastProfile profile = core.profile(j);
            core.setCooldown(j, profile.cooldownTicks());
            core.markStateDirty();
            Visuals.send(player.serverLevel(), VfxPacket.Kind.TWIN, g, player.getEyePosition(), player.getLookAngle(), 1, 0);
            RelicScheduler.later(Twins.ECHO_DELAY, () -> {
                if (!player.isAlive() || player.isRemoved()) return;
                EffectRunner.fire(CastContext.of(player, g, profile, Twins.ECHO_POWER, false, 0));
            });
            return;
        }
    }

    // --- the link ---------------------------------------------------------------------------------

    @Nullable
    static ServerPlayer partner(ServerPlayer p) {
        UUID id = PARTNER.get(p.getUUID());
        return id == null ? null : p.server.getPlayerList().getPlayer(id);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long tick = server.getTickCount();
        if (tick % 20 == 0) relink(server);
        if (tick % 10 != 0 || PARTNER.isEmpty()) return;
        for (Map.Entry<UUID, UUID> e : PARTNER.entrySet()) {
            if (e.getKey().compareTo(e.getValue()) > 0) continue;   // each pair once
            ServerPlayer a = server.getPlayerList().getPlayer(e.getKey()), b = server.getPlayerList().getPlayer(e.getValue());
            if (a == null || b == null || a.level() != b.level() || a.distanceTo(b) > Twins.LINK_RANGE) continue;
            RelicGenome look = genomeOf(a);
            if (look != null) Visuals.send(a.serverLevel(), VfxPacket.Kind.TWIN, look, a.position().add(0, 1.1, 0), b.position().add(0, 1.1, 0), 0, 2);
        }
    }

    /** Bonds held in exactly two players' cores link those players. */
    private static void relink(MinecraftServer server) {
        Map<Long, List<ServerPlayer>> holders = new HashMap<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            SpatialCore.get(p).ifPresent(core -> {
                for (int i = 0; i < SpatialCore.SEATS; i++) {
                    long b = bond(core.seatStack(i));
                    if (b == 0) continue;
                    List<ServerPlayer> list = holders.computeIfAbsent(b, k -> new ArrayList<>());
                    if (!list.contains(p)) list.add(p);
                }
            });
        }
        PARTNER.clear();
        for (List<ServerPlayer> pair : holders.values()) {
            if (pair.size() != 2) continue;
            PARTNER.put(pair.get(0).getUUID(), pair.get(1).getUUID());
            PARTNER.put(pair.get(1).getUUID(), pair.get(0).getUUID());
        }
    }

    /** The twin relic in this player's core (for the look of the thread). */
    @Nullable
    private static RelicGenome genomeOf(ServerPlayer p) {
        return SpatialCore.get(p).map(core -> {
            for (int i = 0; i < SpatialCore.SEATS; i++) if (bond(core.seatStack(i)) != 0 && core.genome(i) != null) return core.genome(i);
            return null;
        }).orElse(null);
    }

    /** A shared barrier: what either takes, the other carries a share of (never enough to kill them). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDamage(LivingDamageEvent event) {
        if (splitting || PARTNER.isEmpty() || !(event.getEntity() instanceof ServerPlayer p)) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        ServerPlayer q = partner(p);
        if (q == null || !q.isAlive() || q.level() != p.level() || q.distanceTo(p) > Twins.LINK_RANGE || q.isCreative()) return;
        double[] split = Twins.split(event.getAmount(), q.getHealth());
        if (split[1] <= 0) return;
        event.setAmount((float) split[0]);
        splitting = true;
        try {
            q.hurt(q.damageSources().magic(), (float) split[1]);
        } finally {
            splitting = false;
        }
        RelicGenome look = genomeOf(p);
        if (look != null) Visuals.send(p.serverLevel(), VfxPacket.Kind.TWIN, look, p.position().add(0, 1.1, 0), q.position().add(0, 1.1, 0), 0, 1);
    }

    /** The Unleash key on a twin (a Fabled one has no calamity): swap places, or look through their eyes. True if handled. */
    public static boolean unleash(ServerPlayer p, SpatialCore core, int slot) {
        if (bond(core.seatStack(slot)) == 0) return false;
        ServerPlayer q = partner(p);
        if (q == null) {
            CalamityService.bar(p, Component.translatable("message.relicforge.twin.alone"), ChatFormatting.GRAY);
            return true;
        }
        long now = p.level().getGameTime();
        long rest = REST.getOrDefault(p.getUUID(), 0L);
        if (rest > now) {
            CalamityService.bar(p, Component.translatable("message.relicforge.twin.resting", (rest - now + 19) / 20), ChatFormatting.GRAY);
            return true;
        }
        boolean eyes = p.isShiftKeyDown();
        if (q.level() != p.level() || q.distanceTo(p) > (eyes ? Twins.EYES_REACH : Twins.REACH)) {
            CalamityService.bar(p, Component.translatable("message.relicforge.twin.far"), ChatFormatting.GRAY);
            return true;
        }
        RelicGenome look = core.genome(slot);
        if (look == null) return true;
        REST.put(p.getUUID(), now + Twins.BOND_REST);
        if (eyes) {
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new VfxPacket(VfxPacket.Kind.TWIN, look.seed(), look.rarity().ordinal(),
                    look.delivery(), look.elements(), q.getEyePosition(), new Vec3(q.getId(), 0, 0), Twins.EYES_TICKS, 3));
            RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_EYE_DEATH, SoundSource.PLAYERS, 0.8f, 1.3f);
            return true;
        }
        REST.put(q.getUUID(), now + Twins.BOND_REST);
        Vec3 pa = p.position(), qa = q.position();
        float pyaw = p.getYRot(), qyaw = q.getYRot();
        p.stopRiding();
        q.stopRiding();
        p.teleportTo(p.serverLevel(), qa.x, qa.y, qa.z, qyaw, p.getXRot());
        q.teleportTo(q.serverLevel(), pa.x, pa.y, pa.z, pyaw, q.getXRot());
        p.fallDistance = 0;
        q.fallDistance = 0;
        Visuals.send(p.serverLevel(), VfxPacket.Kind.TWIN, look, pa.add(0, 1, 0), qa.add(0, 1, 0), 0, 4);
        Visuals.send(p.serverLevel(), VfxPacket.Kind.TWIN, look, qa.add(0, 1, 0), pa.add(0, 1, 0), 0, 4);
        RelicSounds.play(p.level(), pa.x, pa.y, pa.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0f, 1.2f);
        RelicSounds.play(p.level(), qa.x, qa.y, qa.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0f, 1.2f);
        return true;
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PARTNER.clear();
        REST.clear();
    }
}
