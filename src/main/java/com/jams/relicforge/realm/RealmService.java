package com.jams.relicforge.realm;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.BackroomsPalette;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.realm.CaptureRules;
import com.jams.relicforge.core.realm.FreshGround;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.realm.CaptureVolume;
import com.jams.relicforge.core.realm.RealmGrid;
import com.jams.relicforge.core.realm.RealmLayout;
import com.jams.relicforge.core.realm.RealmSpec;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.PocketRealmRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import com.jams.relicforge.core.realm.Doorstep;
import com.jams.relicforge.core.realm.RoomsPanel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Fold realms, the Minecraft half of {@link com.jams.relicforge.core.rite.PocketRealmRite} (rf58):
 * Corvo's Blanket Fort and everything like it.
 *
 * <ul>
 *   <li><b>Fold</b> (cast with no pocket here): the shape around the caster is copied into a fresh
 *       cell of the pocket dimension, block entities and all, then taken out of the world top-down
 *       without drops; a membrane closes the pocket in, the spot becomes the room's threshold, and the
 *       caster steps inside. (Until rf142 a rune block marked the threshold; the relic panel shows where
 *       it is now, and old runes take themselves away.)</li>
 *   <li><b>Enter</b>: cast beside your threshold, or (at Mythic, entry "anywhere") cast anywhere. Admitted
 *       players crouching beside you come along (rf142).</li>
 *   <li><b>Leave</b>: cast inside, or use the membrane: back to the threshold (or wherever you went in).</li>
 *   <li><b>Unfold</b>: sneak-cast beside the threshold: the space goes back where it was, with
 *       whatever was built inside; what can't go back (something was built over its spot) drops.</li>
 *   <li><b>Regrow</b> (rf64, on by default): a moved space grows back in the world, bottom up, a moment
 *       after it's taken; blocks players placed don't grow back (rf67, {@link PlacedBlocks}). The
 *       pocket keeps what it took. Unfolding puts the room back over the regrown ground (rf237; before,
 *       it just closed the pocket and the room was lost).</li>
 *   <li><b>Fresh ground</b> (rf153): what grows back isn't a copy of what was there but new ground from far off
 *       in the same world, fitted to the hole's rim ({@link DonorGround}); rarely, mostly at Fabled and
 *       Mythic, a scrap of the Backrooms seeps in instead, for three days ({@link Seeps}).</li>
 *   <li><b>Joined</b> (rf64, the Mythic quilted motif): each new fold of the relic is sewn onto its
 *       earlier ones, rooms side by side in one cell with the walls between them taken out. Unfolding
 *       one room closes its walls up again.</li>
 *   <li><b>Panel</b> (rf142, besides rf83's name, access and unfold): step into the room picked, pitch its
 *       threshold where you stand ({@link RoomLinks}), send its guests out; at Fabled and Mythic anchor
 *       doors to it. Walking through an open anchored door steps you in (at its door inside, if one is
 *       anchored, else the room's usual spot); walking through that door inside brings you out at it.</li>
 * </ul>
 * Block placing and breaking in the world asks the usual permission ({@link BlockEvent.BreakEvent}),
 * so spawn protection and claim mods can keep a fold out of what isn't yours.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RealmService {
    private RealmService() {}

    /** How close to a threshold you have to be to enter or unfold it by casting. */
    public static final double THRESHOLD_REACH = 5;
    /** Writes that neither drop items nor knock on neighbours while a realm moves; the move tidies up after. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    /** Ticks after a fold before the world starts growing back, and how long the regrowth takes. */
    static final int REGROW_DELAY = 20, REGROW_TICKS = 60;
    /** How long a regrowth waits on its fresh ground (rf153) before growing back what was there instead. */
    static final int FRESH_WAIT = 200;

    /** One block to grow back: what was there, and its block entity's data (contents left out). */
    private record Sprout(BlockPos pos, BlockState state, @Nullable CompoundTag tag) {}

    /** A space growing back into the world (saved with the world since polish package 4: a restart mid-growth carries on). */
    private static final class Regrowth {
        final ServerLevel level;
        List<Sprout> sprouts;
        /** New ground being grown far off (rf153): what goes where, once it's ready; null when there's none coming. */
        @Nullable CompletableFuture<Map<BlockPos, BlockState>> fresh;
        /** What the new ground was asked for, so a restart can ask again. */
        @Nullable List<BlockPos> freshAt;
        long freshSeed;
        /** A seep fading (rf153): its own blocks may be grown over. */
        boolean fading;
        final BlockPos skip;
        long start;
        final List<BlockPos> placed = new ArrayList<>();
        int next;

        Regrowth(ServerLevel level, List<Sprout> sprouts, BlockPos skip, long start) {
            this.level = level;
            this.sprouts = sprouts;
            this.skip = skip;
            this.start = start;
        }

        /** Asks for new ground over these positions (rf153). */
        void growFresh(List<BlockPos> volume, long seed) {
            freshAt = volume;
            freshSeed = seed;
            fresh = DonorGround.grow(level, volume, seed, PlacedBlocks.get(level)::placed);
        }
    }

    private static final List<Regrowth> REGROWING = new CopyOnWriteArrayList<>();

    static {
        DimensionTravel.register(ModDimensions.POCKET, RealmService::rescue);
    }

    /** Makes sure the pocket's keeper is registered (class loading does it; this just touches the class). */
    public static void init() {}

    // --- casting -------------------------------------------------------------------------------------

    /**
     * What a cast of this fold relic could do from where its bearer stands (rf72): see
     * {@link PocketRealmRite#actions}; {@link com.jams.relicforge.cast.PressBindings} gives them their inputs.
     */
    public static List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
        RealmSavedData data = RealmSavedData.get(player.server);
        List<RealmSavedData.Realm> mine = data.of(player.getUUID(), genome.seed());
        boolean inside = player.level().dimension().equals(ModDimensions.POCKET);
        return PocketRealmRite.actions(new PocketRealmRite.Where(inside, !inside && nearest(player, mine) != null, !mine.isEmpty(),
                RealmSpec.of(rite).anywhere()));
    }

    /** A fold relic's cast: does whatever this press was bound to (cast steps in, sneak-cast folds, ...). */
    public static void cast(ServerPlayer player, RelicGenome genome, Rite rite) {
        RealmSavedData data = RealmSavedData.get(player.server);
        RealmSpec spec = RealmSpec.of(rite);
        String action = com.jams.relicforge.cast.PressBindings.taken(player, genome);
        if (action == null) action = player.level().dimension().equals(ModDimensions.POCKET) ? PocketRealmRite.LEAVE : PocketRealmRite.FOLD;
        List<RealmSavedData.Realm> mine = data.of(player.getUUID(), genome.seed());
        RealmSavedData.Realm near = nearest(player, mine);
        switch (action) {
            case PocketRealmRite.LEAVE -> leave(player);
            case PocketRealmRite.UNFOLD -> {
                if (near == null || !cooled(player, data, genome.seed(), near.spec())) return;
                unfold(player.server.getLevel(near.origin()), data, near, player);
            }
            case PocketRealmRite.ENTER -> {
                if (near != null) withCompany(player, near, true);
            }
            case PocketRealmRite.ENTER_ANYWHERE -> {
                if (!mine.isEmpty()) withCompany(player, mine.get(mine.size() - 1), false);
            }
            default -> {
                if (mine.size() >= spec.rooms()) {
                    RealmSavedData.Realm first = mine.get(0);
                    BlockPos t = entrance(player.server, first).pos();
                    bar(player, Component.translatable("message.relicforge.fold.full", t.getX(), t.getY(), t.getZ()));
                    return;
                }
                if (!cooled(player, data, genome.seed(), spec)) return;
                fold(player, data, genome.seed(), spec, genome.rarity());
            }
        }
    }

    /** An old threshold rune (before rf142) was used: it steps you in as it always did, then takes itself away. */
    public static void useThreshold(ServerPlayer player, BlockPos pos) {
        RealmSavedData data = RealmSavedData.get(player.server);
        RealmSavedData.Realm realm = data.atThreshold(player.level().dimension(), pos);
        player.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        if (realm == null || !mayStepIn(player, realm, true)) return;
        enter(player, realm, true);
    }

    /** Its owner may always step in; anyone else if its access admits them and there's guest room (says why not). */
    private static boolean mayStepIn(ServerPlayer player, RealmSavedData.Realm realm, boolean say) {
        if (realm.owner().equals(player.getUUID())) return true;
        if (!admits(player, realm)) {
            if (say) bar(player, Component.translatable("message.relicforge.fold.private"));
            return false;
        }
        long guests = playersIn(player.server, realm).stream().filter(p -> !p.getUUID().equals(realm.owner())).count();
        if (guests >= realm.spec().guests()) {
            if (say) bar(player, Component.translatable("message.relicforge.fold.closed"));
            return false;
        }
        return true;
    }

    /** Players this close to the owner, crouching, come in with them (rf142: guests' way in now the rune is gone). */
    static final double COMPANY_REACH = 3;

    /** The owner steps in, and admitted players crouching beside them come too, up to its guest count. */
    private static void withCompany(ServerPlayer owner, RealmSavedData.Realm realm, boolean throughThreshold) {
        List<ServerPlayer> company = new ArrayList<>();
        if (!DimensionTravel.ours(owner.level().dimension())) {
            for (ServerPlayer p : owner.serverLevel().players()) {
                if (p == owner || !p.isShiftKeyDown() || p.isSpectator() || p.distanceToSqr(owner) > COMPANY_REACH * COMPANY_REACH) continue;
                if (company.size() + guestsIn(owner.server, realm) >= realm.spec().guests() || !admits(p, realm)) continue;
                company.add(p);
            }
        }
        enter(owner, realm, throughThreshold);
        for (ServerPlayer p : company) {
            enter(p, realm, false);
            p.displayClientMessage(Component.translatable("message.relicforge.fold.company", owner.getDisplayName())
                    .withStyle(ChatFormatting.GRAY), true);
        }
    }

    private static int guestsIn(net.minecraft.server.MinecraftServer server, RealmSavedData.Realm realm) {
        return (int) playersIn(server, realm).stream().filter(p -> !p.getUUID().equals(realm.owner())).count();
    }

    /** Whether a room's access lets this guest (not its owner) in (rf83; the guest limit still applies). */
    private static boolean admits(ServerPlayer guest, RealmSavedData.Realm realm) {
        return switch (realm.access()) {
            case RoomsPanel.ACCESS_OWNER -> false;
            case RoomsPanel.ACCESS_ALLIES -> {
                ServerPlayer owner = guest.server.getPlayerList().getPlayer(realm.owner());
                yield owner != null && owner.isAlliedTo(guest);
            }
            default -> true;
        };
    }

    // --- the relic panel's rooms page (rf83) -----------------------------------------------------------

    /** The rooms page of a fold relic's panel: every room it holds for this player, west to east. */
    public static Page panel(ServerPlayer player, RelicGenome genome, Rite rite, Map<String, String> view) {
        RealmSavedData data = RealmSavedData.get(player.server);
        RealmSpec spec = RealmSpec.of(rite);
        List<RealmSavedData.Realm> mine = rooms(data, player, genome);
        List<RoomsPanel.Room> rooms = new ArrayList<>();
        for (RealmSavedData.Realm r : mine) rooms.add(view(player, r));
        long now = player.server.overworld().getGameTime();
        double left = Math.max(0, (data.lastFold(player.getUUID(), genome.seed()) + spec.cooldownSeconds() * 20L - now) / 20.0);
        return RoomsPanel.page(rooms, spec.rooms(), left, spec.cooldownSeconds(), doorways(player, genome, rite, data, mine), view);
    }

    /** Carries out what the rooms page asked: rename, change who may enter, or unfold. */
    public static void apply(ServerPlayer player, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
        RealmSavedData data = RealmSavedData.get(player.server);
        List<RealmSavedData.Realm> mine = rooms(data, player, genome);
        List<RoomsPanel.Room> rooms = new ArrayList<>();
        for (RealmSavedData.Realm r : mine) rooms.add(view(player, r));
        RoomsPanel.Doorways doors = doorways(player, genome, rite, data, mine);
        RoomsPanel.Change change = RoomsPanel.apply(rooms, doors, action, view);
        if (change == null) return;
        RealmSavedData.Realm realm = mine.stream().filter(r -> r.key().equals(change.room())).findFirst().orElse(null);
        if (realm == null) return;
        RoomLinks links = RoomLinks.get(player.server);
        switch (change.what()) {
            case RoomsPanel.NAME -> data.replace(realm, realm.named(change.value()));
            case RoomsPanel.ACCESS -> data.replace(realm, realm.withAccess(change.value()));
            case RoomsPanel.UNFOLD -> {
                if (unfoldWhy(player, realm) != null || !cooled(player, data, genome.seed(), realm.spec())) return;
                // From inside, step out first: everyone else then comes out beside you.
                if (player.level().dimension().equals(ModDimensions.POCKET)) leave(player);
                unfold(player.server.getLevel(realm.origin()), data, realm, player);
            }
            case RoomsPanel.ENTER -> {
                if (enterWhy(player, realm) != null) return;
                if (player.level().dimension().equals(ModDimensions.POCKET)) enter(player, realm, false); // from room to room
                else withCompany(player, realm, nearEntrance(player, realm));
            }
            case RoomsPanel.PITCH -> {
                if (pitchWhy(player) != null) return;
                links.pitch(realm.key(), new RoomLinks.Spot(player.level().dimension(), player.blockPosition(), player.getDirection().get2DDataValue()));
                fx(player.serverLevel(), player.position().add(0, 0.5, 0), realm.spec());
                player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.0f, 0.7f);
                bar(player, Component.translatable("message.relicforge.fold.pitched"));
            }
            case RoomsPanel.EVICT -> {
                for (ServerPlayer p : playersIn(player.server, realm)) {
                    if (p.getUUID().equals(realm.owner())) continue;
                    leave(p);
                    bar(p, Component.translatable("message.relicforge.fold.evicted"));
                }
            }
            case RoomsPanel.ANCHOR -> anchor(player, genome, links, realm, change.value());
            case RoomsPanel.DOOR_NAME -> {
                int cut = change.value().indexOf('|');
                RoomLinks.Doorway d = cut < 0 ? null : links.get(change.value().substring(0, cut));
                if (d != null && d.room().equals(realm.key())) links.replace(d.named(change.value().substring(cut + 1)));
            }
            case RoomsPanel.DOOR_REMOVE -> {
                RoomLinks.Doorway d = links.get(change.value());
                if (d != null && d.room().equals(realm.key())) links.remove(d.key());
            }
            default -> {}
        }
    }

    private static List<RealmSavedData.Realm> rooms(RealmSavedData data, ServerPlayer player, RelicGenome genome) {
        return data.of(player.getUUID(), genome.seed()).stream()
                .sorted(Comparator.comparingInt(RealmSavedData.Realm::cell).thenComparingInt(RealmSavedData.Realm::slot)).toList();
    }

    private static RoomsPanel.Room view(ServerPlayer player, RealmSavedData.Realm r) {
        RoomLinks.Spot e = entrance(player.server, r);
        BlockPos t = e.pos();
        double distance = e.dimension().equals(player.level().dimension()) ? Math.sqrt(Vec3.atBottomCenterOf(t).distanceToSqr(player.position())) : -1;
        int inside = playersIn(player.server, r).size();
        return new RoomsPanel.Room(r.key(), r.name(), r.slot(), e.dimension().location().getPath(), t.getX(), t.getY(), t.getZ(), distance,
                r.spec().width(), r.spec().height(), r.spec().depth(), inside, r.spec().guests(), r.access(), unfoldWhy(player, r),
                enterWhy(player, r), pitchWhy(player), guestsIn(player.server, r));
    }

    /** Why this player can't unfold this room from where they are (as a cast couldn't), or null. */
    @Nullable
    private static String unfoldWhy(ServerPlayer player, RealmSavedData.Realm r) {
        if (playersIn(player.server, r).contains(player)) return null;
        if (nearEntrance(player, r)) return null;
        return "panel.relicforge.rooms.unfold_where";
    }

    /**
     * Why this player can't step into this room from the panel (rf142), or null: from its threshold, from
     * anywhere at Mythic, or from another of the relic's rooms (room to room).
     */
    @Nullable
    private static String enterWhy(ServerPlayer player, RealmSavedData.Realm r) {
        if (playersIn(player.server, r).contains(player)) return "panel.relicforge.rooms.enter_inside";
        ResourceKey<Level> here = player.level().dimension();
        if (here.equals(ModDimensions.POCKET)) {
            int cell = RealmGrid.cellAt(player.getX(), player.getZ());
            RealmSavedData data = RealmSavedData.get(player.server);
            boolean ours = data.of(player.getUUID(), r.relic()).stream().anyMatch(o -> o.cell() == cell);
            return ours ? null : "panel.relicforge.rooms.enter_where";
        }
        if (DimensionTravel.ours(here)) return "panel.relicforge.rooms.enter_where";
        if (r.spec().anywhere() || nearEntrance(player, r)) return null;
        return "panel.relicforge.rooms.enter_where";
    }

    /** Why a threshold can't be pitched where this player stands (rf142), or null. */
    @Nullable
    private static String pitchWhy(ServerPlayer player) {
        if (DimensionTravel.ours(player.level().dimension())) return "panel.relicforge.rooms.pitch_not_here";
        if (!player.onGround()) return "panel.relicforge.rooms.pitch_ground";
        return null;
    }

    /** Whether this player stands within reach of the room's threshold. */
    private static boolean nearEntrance(ServerPlayer player, RealmSavedData.Realm r) {
        RoomLinks.Spot e = entrance(player.server, r);
        return e.dimension().equals(player.level().dimension())
                && Vec3.atBottomCenterOf(e.pos()).distanceToSqr(player.position()) <= THRESHOLD_REACH * THRESHOLD_REACH;
    }

    /** Where a room's threshold is: where it was pitched (rf142), else where its space was taken. */
    static RoomLinks.Spot entrance(net.minecraft.server.MinecraftServer server, RealmSavedData.Realm r) {
        RoomLinks.Spot s = RoomLinks.get(server).pitched(r.key());
        return s != null ? s : new RoomLinks.Spot(r.origin(), r.threshold(), r.quarter());
    }

    // --- doorways (rf142) -------------------------------------------------------------------------------

    /** How far off a door can be and still be anchored by looking at it. */
    static final double ANCHOR_REACH = 5;

    /** What the rooms page knows of the relic's doorways, and of the door the player is looking at. */
    private static RoomsPanel.Doorways doorways(ServerPlayer player, RelicGenome genome, Rite rite, RealmSavedData data,
                                                List<RealmSavedData.Realm> mine) {
        int max = Doorstep.limit(rite, genome.rarity());
        if (max <= 0) return RoomsPanel.Doorways.NONE;
        RoomLinks links = RoomLinks.get(player.server);
        Map<String, List<RoomsPanel.Door>> byRoom = new java.util.HashMap<>();
        for (RoomLinks.Doorway d : links.of(player.getUUID(), genome.seed())) {
            BlockPos p = d.door().pos();
            ServerLevel level = player.server.getLevel(d.door().dimension());
            boolean here = d.door().dimension().equals(player.level().dimension());
            boolean missing = level == null || level.isLoaded(p) && !isDoor(level.getBlockState(p));
            byRoom.computeIfAbsent(d.room(), k -> new ArrayList<>()).add(new RoomsPanel.Door(d.key(), d.name(),
                    d.door().dimension().location().getPath(), p.getX(), p.getY(), p.getZ(),
                    here ? Math.sqrt(Vec3.atBottomCenterOf(p).distanceToSqr(player.position())) : -1, d.inner() != null, missing));
        }
        BlockPos door = lookedAtDoor(player);
        if (door == null) return new RoomsPanel.Doorways(max, byRoom, RoomsPanel.LOOK_NONE, "", null);
        ResourceKey<Level> here = player.level().dimension();
        if (here.equals(ModDimensions.POCKET)) {
            int cell = RealmGrid.cellAt(door.getX() + 0.5, door.getZ() + 0.5);
            RealmSavedData.Realm in = cell < 0 ? null : data.inCell(cell);
            if (in != null && in.spec().joined()) {
                RealmSavedData.Realm room = data.inRoom(cell, RealmGrid.slotAt(cell, in.spec(), door.getX() + 0.5));
                if (room != null) in = room;
            }
            if (in == null || !mine.contains(in)) return new RoomsPanel.Doorways(max, byRoom, RoomsPanel.LOOK_INNER, "", "panel.relicforge.rooms.anchor_not_yours");
            String why = links.innerAt(here, door) != null ? "panel.relicforge.rooms.anchor_taken" : null;
            return new RoomsPanel.Doorways(max, byRoom, RoomsPanel.LOOK_INNER, in.key(), why);
        }
        String why = null;
        if (DimensionTravel.ours(here)) why = "panel.relicforge.rooms.anchor_not_here";
        else if (links.outerAt(here, door) != null) why = "panel.relicforge.rooms.anchor_taken";
        else if (!player.mayBuild() || !player.serverLevel().mayInteract(player, door)) why = "panel.relicforge.rooms.anchor_not_yours";
        return new RoomsPanel.Doorways(max, byRoom, RoomsPanel.LOOK_WORLD, "", why);
    }

    /** Anchors the door the player is looking at: a new doorway into {@code realm}, or the way back out of doorway {@code key}. */
    private static void anchor(ServerPlayer player, RelicGenome genome, RoomLinks links, RealmSavedData.Realm realm, String key) {
        BlockPos door = lookedAtDoor(player);
        if (door == null) return;
        BlockState state = player.level().getBlockState(door);
        int side = Doorstep.side(state.getValue(DoorBlock.FACING).get2DDataValue(),
                player.getX() - (door.getX() + 0.5), player.getZ() - (door.getZ() + 0.5));
        RoomLinks.Spot spot = new RoomLinks.Spot(player.level().dimension(), door, side);
        if (key.isEmpty()) {
            links.add(player.getUUID(), genome.seed(), realm.key(), spot);
        } else {
            RoomLinks.Doorway d = links.get(key);
            if (d == null || !d.room().equals(realm.key()) || !player.level().dimension().equals(ModDimensions.POCKET)) return;
            links.replace(d.withInner(spot));
        }
        ServerLevel level = player.serverLevel();
        Vec3 c = Vec3.atCenterOf(door.above());
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y - 0.5, c.z, 40, 0.3, 0.8, 0.3, 0.03);
        level.playSound(null, door, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8f, 1.4f);
        bar(player, Component.translatable(key.isEmpty() ? "message.relicforge.fold.anchored" : "message.relicforge.fold.anchored_inner"));
    }

    /** The lower half of the door the player is looking at (within reach), or null. */
    @Nullable
    private static BlockPos lookedAtDoor(ServerPlayer player) {
        HitResult hit = player.pick(ANCHOR_REACH, 1.0f, false);
        if (!(hit instanceof BlockHitResult bh) || hit.getType() != HitResult.Type.BLOCK) return null;
        BlockState state = player.level().getBlockState(bh.getBlockPos());
        if (!isDoor(state)) return null;
        return state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? bh.getBlockPos().below() : bh.getBlockPos();
    }

    private static boolean isDoor(BlockState state) {
        return state.getBlock() instanceof DoorBlock;
    }

    /** Players standing in an open doorway they've already been carried through (they must step out first). */
    private static final Set<UUID> IN_DOORWAY = ConcurrentHashMap.newKeySet();

    /** Walking through an open anchored door: in through a world door, out through a door inside. */
    @SubscribeEvent
    public static void onDoorway(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player.isSpectator()) return;
        BlockPos at = player.blockPosition();
        BlockState state = player.level().getBlockState(at);
        if (!isDoor(state)) {
            IN_DOORWAY.remove(player.getUUID());
            return;
        }
        if (!state.getValue(DoorBlock.OPEN) || !IN_DOORWAY.add(player.getUUID())) return;
        RoomLinks links = RoomLinks.get(player.server);
        ResourceKey<Level> here = player.level().dimension();
        if (here.equals(ModDimensions.POCKET)) {
            RoomLinks.Doorway d = links.innerAt(here, at);
            if (d != null) outThrough(player, d);
        } else {
            RoomLinks.Doorway d = links.outerAt(here, at);
            if (d != null) inThrough(player, d);
        }
    }

    private static void inThrough(ServerPlayer player, RoomLinks.Doorway d) {
        RealmSavedData data = RealmSavedData.get(player.server);
        RealmSavedData.Realm realm = data.realms().stream().filter(r -> r.key().equals(d.room())).findFirst().orElse(null);
        ServerLevel pocket = player.server.getLevel(ModDimensions.POCKET);
        if (realm == null || pocket == null || !mayStepIn(player, realm, true)) return;
        Vec3 to;
        float yaw;
        if (d.inner() != null && isDoor(pocket.getBlockState(d.inner().pos()))) {
            to = doorstep(d.inner());
            yaw = Direction.from2DDataValue(d.inner().side()).toYRot();
        } else {
            BlockPos home = roomAnchor(realm);
            int[] e = RealmLayout.entryPoint(realm.spec(), (x, y, z) -> solid(pocket, home.offset(x, y, z)));
            to = Vec3.atBottomCenterOf(home.offset(e[0], e[1], e[2]));
            yaw = player.getYRot();
        }
        ServerLevel from = player.serverLevel();
        from.playSound(null, player.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8f, 1.1f);
        from.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 30, 0.3, 0.8, 0.3, 0.03);
        if (DimensionTravel.send(player, ModDimensions.POCKET, to, yaw)) {
            // Out through the membrane or a cast, you come back out on this door's step.
            DimensionTravel.setReturn(player, d.door().dimension(), doorstep(d.door()), Direction.from2DDataValue(d.door().side()).toYRot());
        }
        pocket.playSound(null, BlockPos.containing(to), SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.PLAYERS, 0.8f, 0.8f);
    }

    private static void outThrough(ServerPlayer player, RoomLinks.Doorway d) {
        ServerLevel world = player.server.getLevel(d.door().dimension());
        if (world == null) return;
        if (!isDoor(world.getBlockState(d.door().pos()))) {
            bar(player, Component.translatable("message.relicforge.fold.door_gone"));
            return;
        }
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8f, 1.2f);
        Vec3 to = doorstep(d.door());
        if (DimensionTravel.send(player, d.door().dimension(), to, Direction.from2DDataValue(d.door().side()).toYRot())) {
            DimensionTravel.clearReturn(player);
            world.playSound(null, BlockPos.containing(to), SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.PLAYERS, 0.8f, 0.8f);
        }
    }

    /** Where you stand arriving at a door: its doorstep, the block in front of it on its anchored side. */
    private static Vec3 doorstep(RoomLinks.Spot door) {
        int[] st = Doorstep.step(door.side());
        return Vec3.atBottomCenterOf(door.pos().offset(st[0], 0, st[1]));
    }

    /** The membrane was used from inside: out you go. */
    public static void useMembrane(ServerPlayer player) {
        if (player.level().dimension().equals(ModDimensions.POCKET)) leave(player);
    }

    // --- fold, enter, leave, unfold ------------------------------------------------------------------

    private static void fold(ServerPlayer player, RealmSavedData data, long relic, RealmSpec spec, Rarity rarity) {
        ServerLevel world = player.serverLevel();
        ServerLevel pocket = player.server.getLevel(ModDimensions.POCKET);
        if (pocket == null) {
            bar(player, Component.translatable("message.relicforge.fold.no_pocket"));
            return;
        }
        int quarter = player.getDirection().get2DDataValue(); // south 0, west 1, north 2, east 3: CaptureVolume#rotate
        BlockPos anchor = player.blockPosition();
        // Joined (quilted): sewn onto the relic's earlier pocket, in the next free room of its cell.
        List<RealmSavedData.Realm> earlier = data.of(player.getUUID(), relic);
        int cell, slot;
        if (spec.joined() && !earlier.isEmpty()) {
            cell = earlier.get(0).cell();
            slot = data.freeSlot(cell);
            if (slot >= RealmGrid.maxSlots(spec)) {
                bar(player, Component.translatable("message.relicforge.fold.seam_full"));
                return;
            }
        } else {
            cell = data.allocate();
            slot = 0;
        }
        BlockPos home = roomAnchor(cell, slot, spec);
        Rotation toLocal = rotation(4 - quarter), toWorld = rotation(quarter);

        // Copy, bottom up, and note what was taken (and, if it regrows, what to grow back).
        List<int[]> taken = new ArrayList<>();
        List<Sprout> sprouts = new ArrayList<>();
        PlacedBlocks placed = PlacedBlocks.get(world);
        // Where fresh ground may grow (rf153): what nature had there, and the open air it may rise into.
        List<BlockPos> ground = new ArrayList<>(), open = new ArrayList<>();
        boolean built = false;
        for (int[] o : CaptureVolume.placementOrder(spec)) {
            BlockPos at = anchor.offset(vec(CaptureVolume.rotate(o, quarter)));
            BlockState state = world.getBlockState(at);
            BlockEntity be = world.getBlockEntity(at);
            CaptureRules.Verdict verdict = CaptureRules.judge(id(state), state.getDestroySpeed(world, at), be != null);
            if (verdict == CaptureRules.Verdict.EMPTY && spec.regrows() && mayTake(player, world, at, state)) open.add(at);
            if (verdict != CaptureRules.Verdict.TAKE || !mayTake(player, world, at, state)) continue;
            if (spec.regrows()) {
                // Only what nature put there grows back (rf67): a player's block moves into the pocket and
                // leaves its spot empty, so a fold never copies a build.
                if (placed.placed(at)) {
                    placed.unmark(at);
                    built = true;
                } else {
                    sprouts.add(new Sprout(at, state, be == null ? null : be.saveWithoutMetadata()));
                    ground.add(at);
                }
            }
            place(pocket, home.offset(vec(o)), state.rotate(world, at, toLocal), be);
            taken.add(o);
        }
        // Take it out of the world, top down (moving only; a copy leaves the world alone).
        if (spec.moves()) {
            taken.sort(Comparator.comparingInt(o -> -o[1]));
            for (int[] o : taken) clear(world, anchor.offset(vec(CaptureVolume.rotate(o, quarter))));
            for (int[] o : taken) world.blockUpdated(anchor.offset(vec(CaptureVolume.rotate(o, quarter))), Blocks.AIR);
        }
        // Close it in, mark the spot, remember it.
        BlockState membrane = ModBlocks.FOLD_MEMBRANE.get().defaultBlockState();
        for (int[] o : RealmLayout.membrane(spec)) {
            BlockPos at = home.offset(vec(o));
            if (pocket.getBlockState(at).isAir()) pocket.setBlock(at, membrane, Block.UPDATE_CLIENTS);
        }
        RealmSavedData.Realm realm = new RealmSavedData.Realm(player.getUUID(), relic, cell, spec, world.dimension(), anchor, quarter,
                world.getGameTime(), slot);
        // No rune marks the threshold any more (rf142): the relic panel says where it is.
        data.add(realm);
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/fold");
        if (slot > 0) com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/fold_mythic"); // quilted onto an earlier room
        if (slot > 0 || data.inRoom(cell, slot + 1) != null) {
            openSeams(pocket, data.allInCell(cell));
            pocket.playSound(null, home, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.0f, 0.5f);
        }
        regrow(player, world, anchor, sprouts, ground, open, built, rarity, Seeds.combine(relic, world.getGameTime()));
        data.markFold(player.getUUID(), relic, player.server.overworld().getGameTime());
        fx(world, Vec3.atCenterOf(anchor), spec);
        world.playSound(null, anchor, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.2f, 0.6f);
        world.playSound(null, anchor, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.0f, 0.7f);
        withCompany(player, realm, true);
    }

    private static void enter(ServerPlayer player, RealmSavedData.Realm realm, boolean throughThreshold) {
        ServerLevel pocket = player.server.getLevel(ModDimensions.POCKET);
        if (pocket == null) return;
        BlockPos home = roomAnchor(realm);
        int[] e = RealmLayout.entryPoint(realm.spec(), (x, y, z) -> solid(pocket, home.offset(x, y, z)));
        Vec3 to = Vec3.atBottomCenterOf(home.offset(e[0], e[1], e[2]));
        ServerLevel from = player.serverLevel();
        fx(from, player.position().add(0, 1, 0), realm.spec());
        RoomLinks.Spot entrance = entrance(player.server, realm);
        Vec3 back = Vec3.atBottomCenterOf(entrance.pos());
        if (DimensionTravel.send(player, ModDimensions.POCKET, to, player.getYRot()) && throughThreshold) {
            // Through the threshold, you come back out at it (not wherever the cast caught you).
            DimensionTravel.setReturn(player, entrance.dimension(), back, player.getYRot());
        }
        pocket.playSound(null, BlockPos.containing(to), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    private static void leave(ServerPlayer player) {
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 1.2f);
        DimensionTravel.returnHome(player);
    }

    /**
     * Folds a realm back into the world: everything inside its box (what was taken and whatever was
     * built since) goes back where it came from, bottom up. Ground that grew back (or seeped) since gives
     * way to it (rf237; until then a regrown room was just closed, and everything in it lost). A spot
     * a player built on in the meantime keeps what's there; the pocket's block drops there instead.
     * Anyone inside comes out beside the caster. A copy just closes its pocket.
     */
    private static void unfold(@Nullable ServerLevel world, RealmSavedData data, RealmSavedData.Realm realm, ServerPlayer caster) {
        ServerLevel pocket = caster.server.getLevel(ModDimensions.POCKET);
        if (world == null || pocket == null) return;
        for (ServerPlayer p : playersIn(caster.server, realm)) {
            DimensionTravel.returnHome(p);
            if (p.level() == world) p.teleportTo(world, caster.getX(), caster.getY(), caster.getZ(), p.getYRot(), p.getXRot());
        }
        RealmSpec spec = realm.spec();
        BlockPos home = roomAnchor(realm);
        Rotation toWorld = rotation(realm.quarter());
        BlockPos threshold = realm.threshold();
        if (world.getBlockState(threshold).is(ModBlocks.FOLD_THRESHOLD.get())) world.setBlock(threshold, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        // What was stored comes out where the threshold stands now (pitched elsewhere, rf142, or where it was taken).
        RoomLinks.Spot entrance = entrance(caster.server, realm);
        ServerLevel dropLevel = caster.server.getLevel(entrance.dimension());
        if (dropLevel == null) {
            dropLevel = world;
            entrance = new RoomLinks.Spot(world.dimension(), threshold, 0);
        }
        List<int[]> box = box(spec);
        List<BlockPos> placed = new ArrayList<>();
        PlacedBlocks built = PlacedBlocks.get(world);
        if (spec.goesBack()) {
            // The room is coming back (rf237): stop the ground still growing there, and anything seeped there.
            Set<BlockPos> volume = new HashSet<>();
            for (int[] o : CaptureVolume.placementOrder(spec)) volume.add(realm.anchor().offset(vec(CaptureVolume.rotate(o, realm.quarter()))));
            REGROWING.removeIf(g -> g.level == world && g.sprouts.stream().anyMatch(sp -> volume.contains(sp.pos())));
            Seeps.get(caster.server).forget(world.dimension(), volume);
            if (spec.regrows()) {
                // Where the room has air, what grew back there gives way, top down; what players built stays.
                List<int[]> down = new ArrayList<>(CaptureVolume.placementOrder(spec));
                Collections.reverse(down);
                for (int[] o : down) {
                    BlockState mine = pocket.getBlockState(home.offset(vec(o)));
                    if (!mine.isAir() && !mine.is(ModBlocks.FOLD_MEMBRANE.get())) continue;
                    BlockPos to = realm.anchor().offset(vec(CaptureVolume.rotate(o, realm.quarter())));
                    BlockState there = world.getBlockState(to);
                    if (there.isAir() || !regrown(caster, world, built, to, there)) continue;
                    if (world.getBlockEntity(to) instanceof Container c) Containers.dropContents(world, to, c);
                    clear(world, to);
                    placed.add(to);
                }
            }
        }
        for (int[] o : box) {
            BlockPos from = home.offset(vec(o));
            BlockState state = pocket.getBlockState(from);
            if (state.isAir() || state.is(ModBlocks.FOLD_MEMBRANE.get())) continue;
            BlockEntity be = pocket.getBlockEntity(from);
            if (!spec.goesBack()) {
                // A copy: the world kept its own blocks, so the pocket just closes, and what was stored in it
                // comes out at the threshold rather than vanishing with it.
                if (be instanceof Container c) Containers.dropContents(dropLevel, entrance.pos(), c);
                continue;
            }
            BlockPos to = realm.anchor().offset(vec(CaptureVolume.rotate(o, realm.quarter())));
            BlockState there = world.getBlockState(to);
            boolean overGrowth = spec.regrows() && !there.isAir() && regrown(caster, world, built, to, there);
            if (overGrowth && world.getBlockEntity(to) instanceof Container c) Containers.dropContents(world, to.above(), c);
            if (overGrowth || CaptureRules.canReturnOver(id(there), there.canBeReplaced()) && mayTake(caster, world, to, there)) {
                place(world, to, state.rotate(pocket, from, toWorld), be);
                placed.add(to);
            } else {
                // No room for it: it drops where it would have gone, contents and all.
                Vec3 at = Vec3.atCenterOf(to);
                for (ItemStack drop : Block.getDrops(state, pocket, from, be)) Containers.dropItemStack(world, at.x, at.y, at.z, drop);
                if (be instanceof Container c) Containers.dropContents(world, to.above(), c);
            }
        }
        for (BlockPos p : placed) world.blockUpdated(p, world.getBlockState(p).getBlock());
        // Empty the room for the next realm: contents first, so nothing drops in the void. Only this room
        // and its walls: joined rooms beside it stay, and get their walls back below.
        for (int y = spec.height(); y >= -2; y--) {
            int hw = spec.halfWidth() + 1, hd = spec.halfDepth() + 1;
            for (int x = -hw; x <= hw; x++) {
                for (int z = -hd; z <= hd; z++) {
                    BlockPos at = home.offset(x, y, z);
                    if (!pocket.getBlockState(at).isAir()) clear(pocket, at);
                }
            }
        }
        data.remove(realm);
        RoomLinks.get(caster.server).forget(realm.key());
        reseal(pocket, data.allInCell(realm.cell()));
        data.markFold(realm.owner(), realm.relic(), caster.server.overworld().getGameTime());
        fx(world, Vec3.atCenterOf(realm.anchor()), spec);
        world.playSound(null, realm.anchor(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.2f, 0.5f);
        world.playSound(null, realm.anchor(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1.0f, 0.6f);
    }

    // --- inside a pocket ------------------------------------------------------------------------------

    /** Where someone in the pocket dimension belongs: their cell's entry, or home if it's gone. */
    @Nullable
    private static Vec3 rescue(ServerPlayer player) {
        Vec3 held = com.jams.relicforge.blight.Holds.rescue(player); // a Blight Hold's floor grown in the pocket
        if (held != null) return held;
        int cell = RealmGrid.cellAt(player.getX(), player.getZ());
        if (cell < 0) return null;
        RealmSavedData data = RealmSavedData.get(player.server);
        RealmSavedData.Realm realm = data.inCell(cell);
        ServerLevel pocket = player.server.getLevel(ModDimensions.POCKET);
        if (realm == null || pocket == null) return null;
        RealmSavedData.Realm room = data.inRoom(cell, RealmGrid.slotAt(cell, realm.spec(), player.getX()));
        if (room != null) realm = room;
        BlockPos home = roomAnchor(realm);
        BlockPos at = BlockPos.containing(player.position());
        // Logging back in where they stood is fine; only the void (or a gone realm) needs a rescue.
        if (RealmGrid.inside(cell, realm.slot(), realm.spec(), at.getX(), at.getY(), at.getZ()) && player.getY() > home.getY() - 3) {
            return player.position();
        }
        int[] e = RealmLayout.entryPoint(realm.spec(), (x, y, z) -> solid(pocket, home.offset(x, y, z)));
        return Vec3.atBottomCenterOf(home.offset(e[0], e[1], e[2]));
    }

    /** Sanctuary: the pocket heals whoever is in it. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player.tickCount % 20 != 0) return;
        if (!player.level().dimension().equals(ModDimensions.POCKET)) return;
        int cell = RealmGrid.cellAt(player.getX(), player.getZ());
        RealmSavedData.Realm realm = cell < 0 ? null : RealmSavedData.get(player.server).inCell(cell);
        if (realm != null && realm.spec().sanctuary() > 0 && player.getHealth() < player.getMaxHealth()) {
            player.heal((float) (player.getMaxHealth() * realm.spec().sanctuary()));
        }
    }

    public static List<ServerPlayer> playersIn(net.minecraft.server.MinecraftServer server, RealmSavedData.Realm realm) {
        ServerLevel pocket = server.getLevel(ModDimensions.POCKET);
        if (pocket == null) return List.of();
        return pocket.players().stream().filter(p -> RealmGrid.cellAt(p.getX(), p.getZ()) == realm.cell()
                && (!realm.spec().joined() || RealmGrid.slotAt(realm.cell(), realm.spec(), p.getX()) == realm.slot())).toList();
    }

    // --- regrowth and joined rooms (rf64) -------------------------------------------------------------

    /**
     * What grows back where a fold took the world (rf153). Not what was there: new ground from far off in the
     * same world, its surface raised or sunk to meet the hole's rim ({@link DonorGround}); or, rarely and
     * mostly for Fabled and Mythic relics, a scrap of the Backrooms ({@link Seeps}). Near a build only the
     * taken ground itself grows back (no new ground rises into the air round someone's house), and nothing
     * seeps; in the Backrooms and the pocket what was there grows back, as before.
     */
    private static void regrow(ServerPlayer player, ServerLevel world, BlockPos anchor, List<Sprout> sprouts, List<BlockPos> ground,
                               List<BlockPos> open, boolean built, Rarity rarity, long seed) {
        if (ground.isEmpty() && sprouts.isEmpty()) return;
        long start = world.getGameTime() + REGROW_DELAY;
        if (Backrooms.inside(world) || world.dimension().equals(ModDimensions.POCKET)) {
            if (!sprouts.isEmpty()) REGROWING.add(new Regrowth(world, sprouts, null, start));
            return;
        }
        PlacedBlocks placed = PlacedBlocks.get(world);
        List<BlockPos> volume = new ArrayList<>(ground);
        boolean clear = !built && !nearBuild(placed, ground);
        if (clear) volume.addAll(open);
        if (clear && !volume.isEmpty() && Seeps.rolls(player, rarity)) {
            List<Sprout> seep = seep(world, volume, sprouts, seed);
            if (seep != null) {
                REGROWING.add(new Regrowth(world, seep, null, start));
                Seeps.get(player.server).add(world, seed, volume);
                return;
            }
        }
        // Where the caster stood stays open: it's where they (and their guests) come back out.
        volume.removeIf(p -> p.equals(anchor) || p.equals(anchor.above()));
        Regrowth g = new Regrowth(world, sprouts, null, start);
        g.growFresh(volume, seed);
        REGROWING.add(g);
    }

    /** Whether players built anything in or right round the columns of these positions. */
    private static boolean nearBuild(PlacedBlocks placed, List<BlockPos> positions) {
        if (positions.isEmpty()) return false;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : positions) {
            x0 = Math.min(x0, p.getX());
            z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX());
            z1 = Math.max(z1, p.getZ());
        }
        return placed.anyIn(x0 - 2, z0 - 2, x1 + 2, z1 + 2);
    }

    /**
     * The Backrooms seeping into the taken volume ({@link FreshGround#seep}, rf157): the ground that was taken,
     * copied back wrong in wallpaper and carpet, with an unlocked door; null if there's nowhere to put the door.
     */
    @Nullable
    private static List<Sprout> seep(ServerLevel world, List<BlockPos> volume, List<Sprout> taken, long seed) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : volume) {
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        // The box, with a ring of the world round it (where the copy meets the air, and the door's step).
        x0--; y0--; z0--; x1++; y1++; z1++;
        int sx = x1 - x0 + 1, sy = y1 - y0 + 1, sz = z1 - z0 + 1;
        boolean[] in = new boolean[sx * sy * sz];
        byte[] was = new byte[in.length];
        Map<BlockPos, BlockState> before = new HashMap<>();
        for (Sprout t : taken) before.put(t.pos(), t.state());
        for (BlockPos p : volume) in[(p.getX() - x0) + sx * ((p.getZ() - z0) + sz * (p.getY() - y0))] = true;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
            int i = x + sx * (z + sz * y);
            m.set(x0 + x, y0 + y, z0 + z);
            BlockState st = in[i] ? before.getOrDefault(m.immutable(), Blocks.AIR.defaultBlockState()) : world.getBlockState(m);
            was[i] = st.getFluidState().is(net.minecraft.tags.FluidTags.WATER) ? FreshGround.WET
                    : st.getCollisionShape(world, m).isEmpty() ? FreshGround.OPEN : FreshGround.SOLID;
        }
        int[] tiles = FreshGround.seep(was, in, sx, sy, sz, seed);
        if (tiles == null) return null;
        List<Sprout> out = new ArrayList<>();
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int t = tiles[x + sx * (z + sz * y)];
                    if (t == FreshGround.OUTSIDE || t == Tile.AIR) continue;
                    out.add(new Sprout(new BlockPos(x0 + x, y0 + y, z0 + z), BackroomsPalette.state(t), null));
                }
            }
        }
        return out;
    }

    /** A seep's time is up (rf153): the world grows over it with new ground (or, failing that, it just goes). */
    static void fade(ServerLevel level, List<BlockPos> positions, long seed) {
        List<BlockPos> sorted = new ArrayList<>(positions);
        sorted.sort(Comparator.comparingInt(BlockPos::getY));
        List<Sprout> gone = new ArrayList<>();
        for (BlockPos p : sorted) gone.add(new Sprout(p, Blocks.AIR.defaultBlockState(), null));
        Regrowth g = new Regrowth(level, gone, null, level.getGameTime());
        g.fading = true;
        g.growFresh(sorted, Seeds.combine(seed, 1));
        REGROWING.add(g);
        level.playSound(null, sorted.get(sorted.size() / 2), SoundEvents.AMBIENT_CAVE.value(), SoundSource.BLOCKS, 0.8f, 0.6f);
    }

    /** Fresh ground, ready: what grows, bottom up (air only where a fading seep has to go). */
    private static List<Sprout> freshSprouts(Map<BlockPos, BlockState> ground, boolean fading) {
        List<Sprout> out = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> e : ground.entrySet()) {
            if (fading || !e.getValue().isAir()) out.add(new Sprout(e.getKey(), e.getValue(), null));
        }
        out.sort(Comparator.<Sprout>comparingInt(s -> s.pos().getY()).thenComparingInt(s -> s.pos().getX()).thenComparingInt(s -> s.pos().getZ()));
        return out;
    }

    /** Grows taken spaces back, bottom up, over {@link #REGROW_TICKS}; never over what's been put there since. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (REGROWING.isEmpty()) {
            // Once more after the last one finishes, so the save doesn't keep it.
            if (regrowSaved) Pending.get(event.getServer()).setDirty();
            regrowSaved = false;
            return;
        }
        Pending.get(event.getServer()).setDirty();
        regrowSaved = true;
        for (Regrowth g : REGROWING) {
            long now = g.level.getGameTime();
            if (now < g.start) continue;
            if (g.fresh != null) {
                if (!g.fresh.isDone() && now < g.start + FRESH_WAIT) continue;
                Map<BlockPos, BlockState> ground = g.fresh.getNow(null);
                g.fresh = null;
                g.freshAt = null;
                if (ground != null) g.sprouts = freshSprouts(ground, g.fading);
                if (g.sprouts.isEmpty()) {
                    REGROWING.remove(g);
                    continue;
                }
            }
            int per = Math.max(1, (g.sprouts.size() + REGROW_TICKS - 1) / REGROW_TICKS);
            for (int i = 0; i < per && g.next < g.sprouts.size(); i++) {
                Sprout s = g.sprouts.get(g.next++);
                BlockState there = g.level.getBlockState(s.pos());
                if (s.pos().equals(g.skip)) continue;
                if (!CaptureRules.canReturnOver(id(there), there.canBeReplaced()) && !(g.fading && Seeps.seepBlock(there))) continue;
                // New ground doesn't grow into anyone standing there.
                if (!s.state().getCollisionShape(g.level, s.pos()).isEmpty()
                        && !g.level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(s.pos())).isEmpty()) continue;
                g.level.setBlock(s.pos(), s.state(), QUIET);
                if (s.tag() != null) {
                    BlockEntity be = g.level.getBlockEntity(s.pos());
                    if (be != null) {
                        be.load(s.tag());
                        Clearable.tryClear(be); // the contents went to the pocket; the world grows back the furniture
                        be.setChanged();
                    }
                }
                g.placed.add(s.pos());
                if (g.level.getRandom().nextFloat() < 0.15f) {
                    Vec3 c = Vec3.atCenterOf(s.pos());
                    g.level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.x, c.y + 0.4, c.z, 1, 0.3, 0.2, 0.3, 0);
                }
            }
            if ((now - g.start) % 10 == 0 && g.next < g.sprouts.size()) {
                BlockPos at = g.sprouts.get(g.next).pos();
                g.level.playSound(null, at, SoundEvents.ROOTED_DIRT_PLACE, SoundSource.BLOCKS, 0.6f, 0.8f + 0.4f * g.next / g.sprouts.size());
            }
            if (g.next >= g.sprouts.size()) {
                for (BlockPos p : g.placed) g.level.blockUpdated(p, g.level.getBlockState(p).getBlock());
                REGROWING.remove(g);
            }
        }
    }

    /** Takes out the walls between neighbouring joined rooms, so they're one space. */
    private static void openSeams(ServerLevel pocket, List<RealmSavedData.Realm> rooms) {
        for (RealmSavedData.Realm r : rooms) {
            boolean eastward = rooms.stream().anyMatch(o -> o.slot() == r.slot() + 1);
            if (!eastward) continue;
            BlockPos home = roomAnchor(r);
            for (int[] o : RealmLayout.seam(r.spec())) {
                BlockPos at = home.offset(vec(o));
                if (pocket.getBlockState(at).is(ModBlocks.FOLD_MEMBRANE.get())) pocket.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Closes the rooms left in a cell back in (a room beside them was unfolded), then reopens what still joins. */
    private static void reseal(ServerLevel pocket, List<RealmSavedData.Realm> rooms) {
        if (rooms.isEmpty()) return;
        BlockState membrane = ModBlocks.FOLD_MEMBRANE.get().defaultBlockState();
        for (RealmSavedData.Realm r : rooms) {
            BlockPos home = roomAnchor(r);
            for (int[] o : RealmLayout.membrane(r.spec())) {
                BlockPos at = home.offset(vec(o));
                if (pocket.getBlockState(at).isAir()) pocket.setBlock(at, membrane, Block.UPDATE_CLIENTS);
            }
        }
        openSeams(pocket, rooms);
    }

    // --- regrowth across a restart (polish package 4) --------------------------------------------------

    /** Whether the save holds regrowth (so it's written once more, empty, after the last finishes). */
    private static boolean regrowSaved;

    /**
     * The spaces still growing back, saved with the overworld: before, a restart in the few seconds a regrowth
     * takes left the rest of the hole in the world for good. New ground still being grown far off is asked for
     * again after the restart (or, failing that in time, what was there grows back, as before).
     */
    private static final class Pending extends SavedData {
        static final String NAME = "relicforge_regrowth";
        CompoundTag loaded;

        static Pending get(net.minecraft.server.MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(Pending::load, Pending::new, NAME);
        }

        static Pending load(CompoundTag tag) {
            Pending p = new Pending();
            p.loaded = tag;
            return p;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            for (Regrowth g : REGROWING) list.add(write(g));
            tag.put("Regrowing", list);
            return tag;
        }
    }

    private static CompoundTag write(Regrowth g) {
        CompoundTag t = new CompoundTag();
        t.putString("Level", g.level.dimension().location().toString());
        t.putLong("Start", g.start);
        t.putInt("Next", g.next);
        t.putBoolean("Fading", g.fading);
        if (g.skip != null) t.putLong("Skip", g.skip.asLong());
        // The states once each (a palette), then one index per sprout.
        Map<BlockState, Integer> palette = new HashMap<>();
        ListTag states = new ListTag(), tags = new ListTag();
        long[] at = new long[g.sprouts.size()];
        int[] which = new int[at.length];
        for (int i = 0; i < at.length; i++) {
            Sprout s = g.sprouts.get(i);
            at[i] = s.pos().asLong();
            which[i] = palette.computeIfAbsent(s.state(), st -> {
                states.add(NbtUtils.writeBlockState(st));
                return states.size() - 1;
            });
            if (s.tag() != null) {
                CompoundTag e = new CompoundTag();
                e.putInt("I", i);
                e.put("Tag", s.tag());
                tags.add(e);
            }
        }
        t.put("States", states);
        t.putLongArray("At", at);
        t.putIntArray("Which", which);
        if (!tags.isEmpty()) t.put("Tags", tags);
        t.putLongArray("Placed", g.placed.stream().mapToLong(BlockPos::asLong).toArray());
        if (g.fresh != null && g.freshAt != null) {
            t.putLongArray("FreshAt", g.freshAt.stream().mapToLong(BlockPos::asLong).toArray());
            t.putLong("FreshSeed", g.freshSeed);
        }
        return t;
    }

    @Nullable
    private static Regrowth read(net.minecraft.server.MinecraftServer server, CompoundTag t) {
        ResourceLocation id = ResourceLocation.tryParse(t.getString("Level"));
        ServerLevel level = id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
        if (level == null) return null;
        ListTag states = t.getList("States", Tag.TAG_COMPOUND);
        List<BlockState> palette = new ArrayList<>();
        for (int i = 0; i < states.size(); i++) palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), states.getCompound(i)));
        Map<Integer, CompoundTag> tags = new HashMap<>();
        ListTag tl = t.getList("Tags", Tag.TAG_COMPOUND);
        for (int i = 0; i < tl.size(); i++) tags.put(tl.getCompound(i).getInt("I"), tl.getCompound(i).getCompound("Tag"));
        long[] at = t.getLongArray("At");
        int[] which = t.getIntArray("Which");
        if (which.length != at.length) return null;
        List<Sprout> sprouts = new ArrayList<>(at.length);
        for (int i = 0; i < at.length; i++) {
            if (which[i] < 0 || which[i] >= palette.size()) return null;
            sprouts.add(new Sprout(BlockPos.of(at[i]), palette.get(which[i]), tags.get(i)));
        }
        Regrowth g = new Regrowth(level, sprouts, t.contains("Skip") ? BlockPos.of(t.getLong("Skip")) : null, t.getLong("Start"));
        g.next = Math.min(t.getInt("Next"), sprouts.size());
        g.fading = t.getBoolean("Fading");
        for (long p : t.getLongArray("Placed")) g.placed.add(BlockPos.of(p));
        if (t.contains("FreshAt")) {
            List<BlockPos> volume = new ArrayList<>();
            for (long p : t.getLongArray("FreshAt")) volume.add(BlockPos.of(p));
            // Its wait for the new ground starts again from now.
            g.start = Math.max(g.start, level.getGameTime());
            g.growFresh(volume, t.getLong("FreshSeed"));
        }
        return g;
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        REGROWING.clear();
        Pending p = Pending.get(event.getServer());
        if (p.loaded == null) return;
        ListTag list = p.loaded.getList("Regrowing", Tag.TAG_COMPOUND);
        p.loaded = null;
        for (int i = 0; i < list.size(); i++) {
            Regrowth g = read(event.getServer(), list.getCompound(i));
            if (g != null) REGROWING.add(g);
        }
        regrowSaved = !REGROWING.isEmpty();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        REGROWING.clear();
        regrowSaved = false;
    }

    // --- helpers -------------------------------------------------------------------------------------

    @Nullable
    private static RealmSavedData.Realm nearest(ServerPlayer player, List<RealmSavedData.Realm> realms) {
        RealmSavedData.Realm best = null;
        double bestD = THRESHOLD_REACH * THRESHOLD_REACH;
        for (RealmSavedData.Realm r : realms) {
            RoomLinks.Spot e = entrance(player.server, r);
            if (!e.dimension().equals(player.level().dimension())) continue;
            double d = Vec3.atBottomCenterOf(e.pos()).distanceToSqr(player.position());
            if (d <= bestD) {
                bestD = d;
                best = r;
            }
        }
        return best;
    }

    private static boolean cooled(ServerPlayer player, RealmSavedData data, long relic, RealmSpec spec) {
        long now = player.server.overworld().getGameTime();
        long ready = data.lastFold(player.getUUID(), relic) + spec.cooldownSeconds() * 20L;
        if (now >= ready) return true;
        bar(player, Component.translatable("message.relicforge.fold.cooldown", (ready - now + 19) / 20));
        return false;
    }

    /**
     * Whether a block where a room is going back is the world's own regrowth (rf237): ground that grew back
     * or seeped after the fold, which the room may take its place over. Not what players built since, and
     * nothing a fold couldn't have taken (bedrock, portals) or the caster may not touch.
     */
    private static boolean regrown(ServerPlayer caster, ServerLevel world, PlacedBlocks built, BlockPos at, BlockState there) {
        if (built.placed(at)) return false;
        if (CaptureRules.judge(id(there), there.getDestroySpeed(world, at), world.getBlockEntity(at) != null) != CaptureRules.Verdict.TAKE) return false;
        return mayTake(caster, world, at, there);
    }

    /** May this player take (or put back over) this block? Spawn protection, adventure mode and claim mods say. */
    private static boolean mayTake(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return false;
        if (state.isAir()) return true;
        return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player));
    }

    /** Puts a block (and a copy of its block entity's data) at a spot, quietly. */
    private static void place(ServerLevel level, BlockPos at, BlockState state, @Nullable BlockEntity from) {
        level.setBlock(at, state, QUIET);
        if (from == null) return;
        CompoundTag tag = from.saveWithoutMetadata();
        BlockEntity be = level.getBlockEntity(at);
        if (be != null) {
            be.load(tag);
            be.setChanged();
        }
    }

    /** Empties a spot without dropping anything (its block entity's contents go with the copy). */
    private static void clear(ServerLevel level, BlockPos at) {
        BlockEntity be = level.getBlockEntity(at);
        if (be != null) Clearable.tryClear(be);
        level.setBlock(at, Blocks.AIR.defaultBlockState(), QUIET);
    }

    private static boolean solid(ServerLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return !s.getCollisionShape(level, at).isEmpty();
    }

    /** Every offset in the realm's box, bottom up (the shape and the spaces around it the membrane holds). */
    private static List<int[]> box(RealmSpec spec) {
        List<int[]> out = new ArrayList<>();
        for (int y = -1; y <= spec.height() - 2; y++) {
            for (int x = -spec.halfWidth(); x <= spec.halfWidth(); x++) {
                for (int z = -spec.halfDepth(); z <= spec.halfDepth(); z++) out.add(new int[]{x, y, z});
            }
        }
        return out;
    }

    static BlockPos roomAnchor(int cell, int slot, RealmSpec spec) {
        int[] a = RealmGrid.anchor(cell, slot, spec);
        return new BlockPos(a[0], a[1], a[2]);
    }

    static BlockPos roomAnchor(RealmSavedData.Realm r) {
        return roomAnchor(r.cell(), r.slot(), r.spec());
    }

    private static BlockPos vec(int[] o) {
        return new BlockPos(o[0], o[1], o[2]);
    }

    private static Rotation rotation(int quarter) {
        return switch (Math.floorMod(quarter, 4)) {
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static String id(BlockState state) {
        var key = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        return key == null ? "minecraft:air" : key.toString();
    }

    private static void fx(ServerLevel level, Vec3 at, RealmSpec spec) {
        double r = Math.max(spec.halfWidth(), spec.halfDepth());
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 60 + (int) (r * 12), r * 0.5, spec.height() * 0.3, r * 0.5, 0.05);
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 20, r * 0.4, 1, r * 0.4, 0.02);
    }

    private static void bar(ServerPlayer player, Component message) {
        player.displayClientMessage(message.copy().withStyle(ChatFormatting.GRAY), true);
    }
}
