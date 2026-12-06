package com.jams.relicforge.withheld.stacks;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rune.works.ConservatorRules;
import com.jams.relicforge.core.withheld.Reserves;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.dungeon.DungeonKit;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlanner;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.rune.Conservators;
import com.jams.relicforge.secret.WorldSecrets;
import com.jams.relicforge.withheld.Withheld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;

/**
 * The Stacks (Vault dungeons step 4; Jams 2026-11-07 Q1 A): one pocket dimension where every Vault has its own wing,
 * {@link #SPACING} blocks apart. A wing is grown by core.withheld.dungeon.DungeonPlanner from its suite's kit (structure
 * files under {@code structures/withheld/<suite>/}, stand-ins for any kind not built yet) and built a room a tick by
 * {@link WingBuilder}, the Vault's door held shut until it's done. It grows afresh each time its guardian comes back
 * (an in-game week after it fell), once nobody's inside. A standing House order keeps the wing's Fix, Bolt, Dam and
 * Unsnared; its own House Conservator, fed from the Font somewhere in the wing, keeps Hold and Bar.
 *
 * <p>A suite's Vault leads here once its wing is registered ({@link #register}); until then its door works as before.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Stacks {
    private Stacks() {}

    public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, RelicForge.id("stacks"));
    /** Blocks between wings' entries, and the height they're grown round. */
    public static final int SPACING = 1024, Y = 128;
    /** Ticks between passes (regrowth, standing orders). */
    static final int EVERY = 100;
    /** What the standing House order keeps over a whole wing. */
    static final int STANDING = ConservatorRules.Order.FIX.bit() | ConservatorRules.Order.BOLT.bit()
            | ConservatorRules.Order.DAM.bit() | ConservatorRules.Order.UNSNARED.bit();
    /** What the wing's own House Conservator keeps. */
    static final int KEPT = ConservatorRules.Order.HOLD.bit() | ConservatorRules.Order.BAR.bit();
    /** Persistent tag: where a player came into the Stacks from (dim, pos, yaw). */
    static final String CAME = "RelicforgeStacksCame";

    /** The room kits' version: a wing grown from an older one is regrown when it's next empty. */
    static final int KIT = 5;   // 3: plan 03 phase A (Unwoven Knot re-dressed); 4: phase B (the other six generated wings); 5: phase C (Fly Loft, arenas, shortcuts)

    /** What a suite's wing looks like and puts in its rooms. */
    public interface Wing {
        /** Blocks for the rooms code draws (stand-ins and corridors). */
        WingBuilder.Palette palette();

        /** Puts the suite's own things in a room once it's built (its guardian in the arena, its puzzles); by default nothing. */
        default void dress(ServerLevel level, DungeonPlan plan, DungeonPlan.Placed room, BlockPos origin, int growth) {}

        /** What bars the ways on out of a room every wing has (the lamp room, the watch room) till it's done. */
        default net.minecraft.world.level.block.state.BlockState shutter() {
            return com.jams.relicforge.registry.ModBlocks.FILING_SHUTTER.get().defaultBlockState();
        }

        /** Its guardian, woken standing at {@code at} in the arena (the floor's middle); null for none. */
        @Nullable
        default net.minecraft.world.entity.Entity guardian(ServerLevel level, BlockPos at, Suite s) {
            return null;
        }
    }

    private static final Map<Suite, Wing> WINGS = new EnumMap<>(Suite.class);

    /** Registers a suite's wing: its Vault's door leads into the Stacks from now on. */
    public static void register(Suite s, Wing w) {
        WINGS.put(s, w);
    }

    public static boolean has(Suite s) {
        return WINGS.containsKey(s);
    }

    /** The stand-in wing (plain rooms) the test commands grow for a suite with none of its own yet. */
    static final Wing STAND_IN = WingBuilder.Palette::standIn;

    static Wing wing(Suite s) {
        return WINGS.getOrDefault(s, STAND_IN);
    }

    /** Where a wing's entry room is grown from. */
    public static BlockPos origin(Suite s) {
        return new BlockPos(s.ordinal() * SPACING, Y, 0);
    }

    @Nullable
    public static ServerLevel level(MinecraftServer server) {
        return server.getLevel(LEVEL);
    }

    // --- growing ---------------------------------------------------------------------------------------------

    /** Wings being built, a step a tick. */
    private static final Map<Suite, Deque<Runnable>> BUILDING = new EnumMap<>(Suite.class);

    public static boolean building(Suite s) {
        return BUILDING.containsKey(s);
    }

    /**
     * Grows {@code s}'s wing afresh (its next growth): clears the last one's rooms, then builds the new plan a room a
     * tick. False if the kit can't grow one (the old wing stands).
     */
    public static boolean grow(MinecraftServer server, Suite s) {
        ServerLevel level = level(server);
        if (level == null || building(s)) return false;
        StacksData d = StacksData.of(server);
        StacksData.Wing w = d.wing(s);
        int growth = w.growth + 1;
        DungeonKit kit = WingBuilder.kit(server, s);
        DungeonPlan plan = DungeonPlanner.grow(kit, DungeonPlanner.seed(WorldSecrets.of(server).roll(), s.ordinal(), growth), DungeonPlanner.Shape.WING);
        if (plan == null) {
            RelicForge.LOGGER.warn("[Relicforge] the {} wing's kit grew no plan; the old wing stands", s.id);
            return false;
        }
        BlockPos origin = origin(s);
        Deque<Runnable> steps = new ArrayDeque<>();
        // The old rooms go first.
        for (int[] box : java.util.List.copyOf(w.rooms)) steps.add(() -> WingBuilder.clear(level, box));
        steps.add(() -> {
            // The last growth's watches go with their rooms.
            if (w.built) {
                int[] ob = w.bounds;
                for (net.minecraft.world.entity.Mob m : level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                        new net.minecraft.world.phys.AABB(ob[0] - 8, ob[1] - 8, ob[2] - 8, ob[3] + 9, ob[4] + 9, ob[5] + 9),
                        e -> e.getPersistentData().contains(com.jams.relicforge.withheld.stacks.element.MusterPlateBlock.WATCH))) m.discard();
            }
            w.rooms.clear();
            w.built = false;
            Conservators.lift(level, "wing:" + s.id);
            if (w.conservator != null) Conservators.lift(level, com.jams.relicforge.rune.conserve.HouseConservatorBlockEntity.key(w.conservator));
            w.conservator = null;
            d.setDirty();
        });
        WingBuilder b = new WingBuilder(level, plan, origin, wing(s).palette(), s, growth);
        for (DungeonPlan.Placed r : plan.rooms()) steps.add(() -> b.room(r));
        steps.add(b::joins);
        steps.add(b::conduits);
        for (DungeonPlan.Placed r : plan.rooms()) steps.add(() -> {
            b.dress(r);
            wing(s).dress(level, plan, r, origin, growth);
            com.jams.relicforge.withheld.stacks.element.Elements.dress(level, plan, r, origin, wing(s).shutter());
            b.wear(r);
        });
        steps.add(b::shortcuts);
        steps.add(() -> {
            w.growth = growth;
            w.kit = KIT;
            w.built = true;
            w.grownAfter = Withheld.downAt(server, s);
            w.entry = b.entry();
            w.conservator = b.conservator();
            w.arena = b.arena();
            int[] bd = plan.bounds();
            w.bounds = new int[] {origin.getX() + bd[0], origin.getY() + bd[1], origin.getZ() + bd[2], origin.getX() + bd[3], origin.getY() + bd[4], origin.getZ() + bd[5]};
            for (DungeonPlan.Placed r : plan.rooms()) {
                w.rooms.add(new int[] {origin.getX() + r.x(), origin.getY() + r.y(), origin.getZ() + r.z(),
                        origin.getX() + r.x() + r.sx() - 1, origin.getY() + r.y() + r.sy() - 1, origin.getZ() + r.z() + r.sz() - 1});
            }
            w.rooms.addAll(b.passages());   // (cleared with the rooms at the next growth)
            d.setDirty();
            orders(level, s, w);
        });
        BUILDING.put(s, steps);
        return true;
    }

    /** The wing's standing order, and its House Conservator's while its chunk isn't loaded to keep it itself. */
    static void orders(ServerLevel level, Suite s, StacksData.Wing w) {
        if (!w.built) return;
        int[] b = w.bounds;
        Reserves.Box box = new Reserves.Box(b[0] - 1, b[1] - 1, b[2] - 1, b[3] + 1, b[4] + 1, b[5] + 1);
        Conservators.house(level, "wing:" + s.id, box, STANDING, level.getGameTime() + 2L * EVERY);
        if (w.conservator != null && !level.isLoaded(w.conservator)) {
            Conservators.house(level, com.jams.relicforge.rune.conserve.HouseConservatorBlockEntity.key(w.conservator), box, KEPT,
                    level.getGameTime() + 2L * EVERY);
        }
    }

    /** Whether anyone stands in a wing's box. */
    static boolean occupied(ServerLevel level, StacksData.Wing w) {
        int[] b = w.bounds;
        for (ServerPlayer p : level.players()) {
            if (p.getX() >= b[0] - 4 && p.getX() <= b[3] + 5 && p.getZ() >= b[2] - 4 && p.getZ() <= b[5] + 5) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        if (!BUILDING.isEmpty()) {
            for (Map.Entry<Suite, Deque<Runnable>> e : java.util.List.copyOf(BUILDING.entrySet())) {
                Runnable step = e.getValue().poll();
                if (step != null) {
                    try {
                        step.run();
                    } catch (RuntimeException ex) {
                        RelicForge.LOGGER.error("[Relicforge] building the {} wing failed", e.getKey().id, ex);
                        BUILDING.remove(e.getKey());
                        continue;
                    }
                }
                if (e.getValue().isEmpty()) BUILDING.remove(e.getKey());
            }
        }
        if (server.getTickCount() % 20 == 3 && !WorldSecrets.off(server)) {
            ServerLevel level = level(server);
            if (level != null && !level.players().isEmpty()) {
                StacksData d = StacksData.of(server);
                for (Map.Entry<Suite, StacksData.Wing> e : d.wings.entrySet())
                    if (e.getValue().built && has(e.getKey())) fair(level, e.getKey(), e.getValue());
            }
        }
        if (server.getTickCount() % EVERY != 0 || WorldSecrets.off(server)) return;
        ServerLevel level = level(server);
        if (level == null) return;
        StacksData d = StacksData.of(server);
        for (Map.Entry<Suite, StacksData.Wing> e : d.wings.entrySet()) {
            Suite s = e.getKey();
            StacksData.Wing w = e.getValue();
            orders(level, s, w);
            // Its guardian fell since it was grown and is back: a fresh layout, once nobody's inside.
            long down = Withheld.downAt(server, s);
            if (w.built && has(s)) wake(level, s, w);
            if (w.built && has(s) && down > w.grownAfter && Withheld.guardianBack(server, s) && !occupied(level, w) && !building(s)) grow(server, s);
            // A wing grown from an older kit is grown afresh from this one, once nobody's inside (rf797).
            else if (w.built && has(s) && w.kit < KIT && !occupied(level, w) && !building(s)) grow(server, s);
        }
    }

    /** Players nearer the arena than this wake its guardian (when it's back and not standing already). */
    static final int WAKE = 40;

    /** Wakes a wing's guardian in its arena once it's back and someone comes near. */
    static void wake(ServerLevel level, Suite s, StacksData.Wing w) {
        if (w.arena == null || !Withheld.guardianBack(level.getServer(), s) || !level.isLoaded(w.arena)) return;
        boolean near = false;
        for (ServerPlayer p : level.players())
            if (!p.isSpectator() && p.distanceToSqr(Vec3.atCenterOf(w.arena)) <= WAKE * WAKE) near = true;
        if (!near || guarded(level, s, w)) return;
        net.minecraft.world.entity.Entity g = wing(s).guardian(level, w.arena, s);
        if (g == null) return;
        g.getPersistentData().putString(com.jams.relicforge.withheld.Vaults.GUARDIAN, s.id);
        level.playSound(null, w.arena, com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.HOSTILE, 1f, 0.5f);
    }

    /** Whether a living guardian of {@code s} stands anywhere in its wing. */
    static boolean guarded(ServerLevel level, Suite s, StacksData.Wing w) {
        int[] b = w.bounds;
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(b[0] - 8, b[1] - 8, b[2] - 8, b[3] + 9, b[4] + 9, b[5] + 9);
        return !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box,
                e -> e.isAlive() && s.id.equals(e.getPersistentData().getString(com.jams.relicforge.withheld.Vaults.GUARDIAN))).isEmpty();
    }

    /** Seconds a guardian may be unable to reach someone in its arena before the House re-files them to its floor. */
    static final int UNREACHED = 8;
    /** How far from its guardian, in the arena, someone may be re-filed. */
    static final int FAIR = 40;
    /** Each player's seconds out of their guardian's reach. */
    private static final Map<java.util.UUID, Integer> OUT_OF_REACH = new java.util.HashMap<>();

    /**
     * Guardian anti-cheese (Q12 A): a guardian cuts any lead on it and leaves any boat or cart; anyone it can't reach
     * for {@link #UNREACHED} seconds is re-filed to the arena floor, with the Clerk's paper sound.
     */
    static void fair(ServerLevel level, Suite s, StacksData.Wing w) {
        if (w.arena == null || !level.isLoaded(w.arena)) return;
        int[] b = w.bounds;
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(b[0] - 8, b[1] - 8, b[2] - 8, b[3] + 9, b[4] + 9, b[5] + 9);
        int[] a = Rooms.box(level, w.arena);
        net.minecraft.world.phys.AABB room = new net.minecraft.world.phys.AABB(a[0], a[1], a[2], a[3] + 1, a[4] + 1, a[5] + 1);
        for (net.minecraft.world.entity.Mob g : level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, box,
                e -> e.isAlive() && s.id.equals(e.getPersistentData().getString(com.jams.relicforge.withheld.Vaults.GUARDIAN)))) {
            if (g.isLeashed()) g.dropLeash(true, false);
            if (g.isPassenger()) g.stopRiding();
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.isCreative() || !room.contains(p.position()) || g.distanceToSqr(p) > FAIR * FAIR) {
                    OUT_OF_REACH.remove(p.getUUID());
                    continue;
                }
                var path = g.getNavigation().createPath(p, 1);
                boolean reach = path != null && path.canReach() || g.distanceToSqr(p) < 9;
                int out = reach ? 0 : OUT_OF_REACH.getOrDefault(p.getUUID(), 0) + 1;
                if (out < UNREACHED) {
                    OUT_OF_REACH.put(p.getUUID(), out);
                    continue;
                }
                OUT_OF_REACH.remove(p.getUUID());
                Vec3 to = refiled(level, w.arena);
                level.playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.2f, 0.6f);
                p.stopRiding();
                p.teleportTo(to.x, to.y, to.z);
                level.playSound(null, BlockPos.containing(to), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 1.2f, 0.6f);
            }
        }
    }

    /** A clear spot on the arena floor a few blocks from its middle. */
    static Vec3 refiled(ServerLevel level, BlockPos arena) {
        for (int i = 0; i < 12; i++) {
            BlockPos q = arena.offset(level.random.nextInt(9) - 4, 0, level.random.nextInt(9) - 4);
            if (level.getBlockState(q).isAir() && level.getBlockState(q.above()).isAir() && !level.getBlockState(q.below()).isAir())
                return Vec3.atBottomCenterOf(q);
        }
        return Vec3.atBottomCenterOf(arena);
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        BUILDING.clear();
        OUT_OF_REACH.clear();
    }

    // --- in and out ------------------------------------------------------------------------------------------

    /**
     * Through a Vault's open door into its wing (the Vault's Builder.through): the first time, it's grown and the door
     * stays shut until it's built; true when the door took them (or is holding them back).
     */
    public static boolean enter(ServerPlayer p, Suite s, BlockPos door) {
        ServerLevel level = level(p.server);
        if (level == null) return false;
        StacksData.Wing w = StacksData.of(p.server).wing(s);
        if (!w.built) {
            if (!building(s)) grow(p.server, s);
            p.level().playSound(null, door, com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.BLOCKS, 0.7f, 0.5f);
            return true;
        }
        CompoundTag came = new CompoundTag();
        came.putString("Dim", p.level().dimension().location().toString());
        came.putDouble("X", p.getX());
        came.putDouble("Y", p.getY());
        came.putDouble("Z", p.getZ());
        came.putFloat("Yaw", p.getYRot() + 180);
        CompoundTag persisted = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        persisted.put(CAME, came);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        DimensionTravel.soon(p, () -> {
            DimensionTravel.send(p, LEVEL, Vec3.atBottomCenterOf(w.entry), 0);
            level.playSound(null, w.entry, com.jams.relicforge.secret.BuildingSounds.HUM_DROP, SoundSource.BLOCKS, 0.6f, 0.8f);
        }, "the Stacks");
        return true;
    }

    /** Whether {@code s}'s wing stands built. */
    public static boolean built(MinecraftServer server, Suite s) {
        StacksData.Wing w = StacksData.of(server).wings.get(s);
        return w != null && w.built;
    }

    /** For the test command: what stands of a wing. */
    public static String describe(MinecraftServer server, Suite s) {
        StacksData.Wing w = StacksData.of(server).wing(s);
        if (building(s)) return "The " + s.id + " wing is being built (" + BUILDING.get(s).size() + " steps left)";
        if (!w.built) return "The " + s.id + " wing isn't grown" + (has(s) ? "" : "; its Vault's door doesn't lead here yet");
        return "The " + s.id + " wing, growth " + w.growth + ": " + w.rooms.size() + " rooms, entry " + w.entry.toShortString()
                + ", Conservator " + (w.conservator == null ? "none" : w.conservator.toShortString())
                + (has(s) ? "" : "; its Vault's door doesn't lead here yet");
    }

    /** Whether {@code level} is the Stacks. */
    public static boolean is(@Nullable Level level) {
        return level != null && level.dimension().equals(LEVEL);
    }

    /** Out through the wing's way back: to where they came in from (else home). */
    public static void leave(ServerPlayer p) {
        CompoundTag persisted = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag came = persisted.getCompound(CAME);
        ServerLevel to = came.contains("Dim") ? p.server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(came.getString("Dim")))) : null;
        DimensionTravel.soon(p, () -> {
            if (to == null) DimensionTravel.returnHome(p);
            else DimensionTravel.send(p, to.dimension(), new Vec3(came.getDouble("X"), came.getDouble("Y"), came.getDouble("Z")), came.getFloat("Yaw"));
        }, "out of the Stacks");
    }

    /** A hand on a gate: with its key, the whole doorway opens. */
    static void gate(ServerPlayer p, BlockPos pos, int key) {
        ServerLevel level = p.serverLevel();
        Suite s = suiteAt(pos);
        StacksData.Wing w = s == null ? null : StacksData.of(p.server).wing(s);
        ItemStack held = p.getMainHandItem();
        if (w == null || !StacksKeyItem.opens(held, s.id, "key_" + key, w.growth)) {
            level.playSound(null, pos, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.8f, 0.6f);
            return;
        }
        for (BlockPos g : StacksGateBlock.whole(level, pos)) level.setBlock(g, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        if (!p.getAbilities().instabuild) held.shrink(1);
        level.playSound(null, pos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1f, 0.6f);
        level.playSound(null, pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.8f, 0.8f);
    }

    /** The suite whose wing {@code pos} lies in. */
    @Nullable
    public static Suite suiteAt(BlockPos pos) {
        int i = Math.floorDiv(pos.getX() + SPACING / 2, SPACING);
        return i >= 0 && i < Suite.values().length ? Suite.values()[i] : null;
    }

    /** Logging in (or falling out) inside the Stacks: back to the entry of the wing they're in, else home. */
    @Nullable
    static Vec3 rescue(ServerPlayer p) {
        Suite s = suiteAt(p.blockPosition());
        StacksData.Wing w = s == null ? null : StacksData.of(p.server).wings.get(s);
        return w == null || !w.built ? null : Vec3.atBottomCenterOf(w.entry);
    }

    static {   // the event subscriber loads this class at start-up
        DimensionTravel.register(LEVEL, Stacks::rescue);
        // The wings built so far: their Vaults' doors lead here.
        register(Suite.RIGGING, new com.jams.relicforge.withheld.rigging.loft.FlyLoft());
        com.jams.relicforge.withheld.stacks.wings.Wings.registerAll();
    }
}
