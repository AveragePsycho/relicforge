package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.MobLevels;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.backrooms.Overtime;
import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.OvertimePacket;
import com.jams.relicforge.stats.StatService;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * rf473: each player's Overtime ({@link Overtime}) on the server. It counts while they're in any Backrooms level (not in
 * creative), drains at twice that while they're out (worked out when they're next in, from the overworld's clock), and is
 * gone when they die. A Facsimile made for a player carries the shift it was made on: its level, its odds of being an
 * elite, how quick its casts come back and how hard it hits all read that. The lights round a player go as it climbs,
 * and their client is told the shift (and nothing else) for the hum, the fog and the rest.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class OvertimeClock {
    private OvertimeClock() {}

    /** On a player: {"Ticks": time counted inside, "Seen": the overworld's game time when last counted}. */
    static final String TAG = "relicforge_overtime";
    /** On a Facsimile made for a player: the shift it was made on (absent: 0). */
    public static final String MOB_TAG = "relicforge_overtime_shift";
    /** Counted every this many ticks. */
    static final int STEP = 20;
    /** The lights round a player are looked at every this many ticks, out to this far round and up and down. */
    static final int LIGHTS_EVERY = 40, LIGHTS_REACH = 12, LIGHTS_RISE = 5;

    /** The shift each player's client was last told (so it's told only when it changes). */
    private static final Map<UUID, Integer> SENT = new HashMap<>();

    // --- the clock -----------------------------------------------------------------------------------------

    /** A player's time inside as of now, any time spent out since they were last counted taken off. */
    public static long ticks(ServerPlayer player) {
        CompoundTag t = player.getPersistentData().getCompound(TAG);
        long ticks = t.getLong("Ticks");
        if (ticks <= 0) return 0;
        long away = now(player) - t.getLong("Seen") - STEP;
        return Overtime.drain(ticks, away);
    }

    /**
     * A player's shift as of now. Crews (G14A): one clock for a Crew on a floor, the longest any of them on it has been
     * inside, so someone fresh joining doesn't reset the floor's danger.
     */
    public static int shift(ServerPlayer player) {
        java.util.List<Long> mates = new java.util.ArrayList<>();
        for (ServerPlayer o : com.jams.relicforge.party.Crews.mates(player)) {
            if (o.level() == player.level() && !o.isSpectator() && !o.isCreative()) mates.add(ticks(o));
        }
        return Overtime.shift(com.jams.relicforge.core.party.CrewRules.sharedOvertime(ticks(player), mates));
    }

    /** Sets a player's time inside (the test command), counted from now. */
    public static void set(ServerPlayer player, long ticks) {
        CompoundTag t = new CompoundTag();
        t.putLong("Ticks", Math.max(0, ticks));
        t.putLong("Seen", now(player));
        player.getPersistentData().put(TAG, t);
        sync(player);
    }

    private static long now(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    /** From BackroomsEvents, every tick a player is inside: counts, and every so often puts out some lights round them. */
    static void tick(ServerPlayer player) {
        if (player.isCreative() || player.isSpectator()) return;
        if (player.tickCount % STEP == 0) {
            // rf485: a player killing what comes for them faster than its pace clocks up to twice as fast (core.backrooms.Habits).
            long ticks = ticks(player) + Math.round(STEP * com.jams.relicforge.core.backrooms.Habits.clockRate(FightHabits.heat(player)));
            CompoundTag t = new CompoundTag();
            t.putLong("Ticks", ticks);
            t.putLong("Seen", now(player));
            player.getPersistentData().put(TAG, t);
            sync(player);
        }
        if (player.tickCount % LIGHTS_EVERY == 0) lights(player.serverLevel(), player, shift(player));
    }

    /** Tells the client the shift it should show (-1: not inside), if that changed. */
    static void sync(ServerPlayer player) {
        int shift = Backrooms.inside(player.level()) ? shift(player) : -1;
        Integer was = SENT.put(player.getUUID(), shift);
        if (was != null && was == shift) return;
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new OvertimePacket(shift));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SENT.remove(player.getUUID());
            sync(player);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }

    /** Dying wipes it (O7A): they've paid already. */
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (!event.isWasDeath()) return;
        event.getEntity().getPersistentData().remove(TAG);
        if (event.getEntity() instanceof ServerPlayer player) {
            SENT.remove(player.getUUID());
            sync(player);
        }
    }

    // --- the Facsimiles ------------------------------------------------------------------------------------

    /** The shift a Facsimile was made on (0 for any other). */
    public static int shiftOf(Entity e) {
        return e.getPersistentData().getInt(MOB_TAG);
    }

    /**
     * Makes a Facsimile, not yet spawned (placed, not yet finalized), one for {@code player}'s shift: their level as the
     * shift has it (O2A, O5A), and the shift itself for its elite odds, casts and blows.
     */
    public static void prepare(Facsimile f, ServerPlayer player, int shift) {
        int met = StatService.threat(player);   // audit 2026-11-04 finding 6
        MobLevels.preset(f, Overtime.mobLevel(shift, met, ServerConfig.mobLevelScaling()));
        if (shift > 0) f.getPersistentData().putInt(MOB_TAG, shift);
        FightHabits.dress(f, player);   // rf485: hardened against a warm player's habit
    }

    /** Late shifts hit harder (O4A): every blow and cast of a Facsimile made on one. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof Facsimile f)) return;
        if (com.jams.relicforge.leaf.ascend.AscendLost.union(event.getEntity())) return; // New Leaf, Lost: Union Rules
        int shift = shiftOf(f);
        if (shift > 0) event.setAmount((float) (event.getAmount() * Overtime.damage(shift)));
    }

    /** Fewer of its parts make it out of here (O9A). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Facsimile f) || !Backrooms.inside(f.level())) return;
        var random = f.getRandom();
        List<ItemEntity> gone = new ArrayList<>();
        for (ItemEntity drop : event.getDrops()) {
            ItemStack stack = drop.getItem();
            if (!part(stack)) continue;
            int kept = 0;
            for (int i = 0; i < stack.getCount(); i++) if (random.nextDouble() < Overtime.PARTS) kept++;
            if (kept == 0) gone.add(drop);
            else stack.setCount(kept);
        }
        event.getDrops().removeAll(gone);
    }

    /** A Facsimile part: any of the mod's facsimile_ items but the egg. */
    static boolean part(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && RelicForge.MODID.equals(id.getNamespace()) && id.getPath().startsWith("facsimile_")
                && !id.getPath().endsWith("spawn_egg");
    }

    // --- the lights ----------------------------------------------------------------------------------------

    /** Puts out a few lit panels round a player, for longer the later their shift (O12A). */
    static void lights(ServerLevel level, ServerPlayer player, int shift) {
        int cuts = Overtime.cuts(shift);
        if (cuts <= 0) return;
        List<BlockPos> lit = new ArrayList<>();
        BlockPos at = player.blockPosition();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -LIGHTS_REACH; dx <= LIGHTS_REACH; dx++) {
            for (int dz = -LIGHTS_REACH; dz <= LIGHTS_REACH; dz++) {
                for (int dy = -LIGHTS_RISE; dy <= LIGHTS_RISE; dy++) {
                    p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
                    if (!level.isLoaded(p)) continue;
                    BlockState s = level.getBlockState(p);
                    if (s.getBlock() instanceof FluorescentPanelBlock && s.getValue(FluorescentPanelBlock.LIT)) lit.add(p.immutable());
                }
            }
        }
        var random = level.getRandom();
        for (int i = 0; i < cuts && !lit.isEmpty(); i++) {
            BlockPos pos = lit.remove(random.nextInt(lit.size()));
            FluorescentPanelBlock.blackout(level, pos, level.getBlockState(pos), Overtime.darkFor(shift, random.nextDouble()));
        }
    }
}
