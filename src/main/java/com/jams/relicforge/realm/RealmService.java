package com.jams.relicforge.realm;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.realm.CaptureRules;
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
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import com.jams.relicforge.core.realm.RoomsPanel;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Fold realms, the Minecraft half of {@link com.jams.relicforge.core.rite.PocketRealmRite} (rf58):
 * Corvo's Blanket Fort and everything like it.
 *
 * <ul>
 *   <li><b>Fold</b> (cast with no pocket here): the shape around the caster is copied into a fresh
 *       cell of the pocket dimension, block entities and all, then taken out of the world top-down
 *       without drops; a membrane closes the pocket in, a threshold rune marks the spot, and the
 *       caster steps inside.</li>
 *   <li><b>Enter</b>: cast beside your threshold, use it, or (at Mythic, entry "anywhere") cast anywhere.</li>
 *   <li><b>Leave</b>: cast inside, or use the membrane: back to the threshold (or wherever you went in).</li>
 *   <li><b>Unfold</b>: sneak-cast beside the threshold: the space goes back where it was, with
 *       whatever was built inside; what can't go back (something was built over its spot) drops.</li>
 *   <li><b>Regrow</b> (rf64, on by default): a moved space grows back in the world, bottom up, a moment
 *       after it's taken; blocks players placed don't grow back (rf67, {@link PlacedBlocks}). The
 *       pocket keeps what it took; unfolding then just closes the pocket, and
 *       whatever was stored in its containers drops at the threshold.</li>
 *   <li><b>Joined</b> (rf64, the Mythic quilted motif): each new fold of the relic is sewn onto its
 *       earlier ones, rooms side by side in one cell with the walls between them taken out. Unfolding
 *       one room closes its walls up again.</li>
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

    /** One block to grow back: what was there, and its block entity's data (contents left out). */
    private record Sprout(BlockPos pos, BlockState state, @Nullable CompoundTag tag) {}

    /** A space growing back into the world (in memory: a restart mid-growth leaves the rest unregrown). */
    private static final class Regrowth {
        final ServerLevel level;
        final List<Sprout> sprouts;
        final BlockPos skip;
        final long start;
        final List<BlockPos> placed = new ArrayList<>();
        int next;

        Regrowth(ServerLevel level, List<Sprout> sprouts, BlockPos skip, long start) {
            this.level = level;
            this.sprouts = sprouts;
            this.skip = skip;
            this.start = start;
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
                if (near != null) enter(player, near, true);
            }
            case PocketRealmRite.ENTER_ANYWHERE -> {
                if (!mine.isEmpty()) enter(player, mine.get(mine.size() - 1), false);
            }
            default -> {
                if (mine.size() >= spec.rooms()) {
                    RealmSavedData.Realm first = mine.get(0);
                    BlockPos t = first.threshold();
                    bar(player, Component.translatable("message.relicforge.fold.full", t.getX(), t.getY(), t.getZ()));
                    return;
                }
                if (!cooled(player, data, genome.seed(), spec)) return;
                fold(player, data, genome.seed(), spec);
            }
        }
    }

    /** A threshold was used: its owner and up to its guest count of others may step in. */
    public static void useThreshold(ServerPlayer player, BlockPos pos) {
        RealmSavedData data = RealmSavedData.get(player.server);
        RealmSavedData.Realm realm = data.atThreshold(player.level().dimension(), pos);
        if (realm == null) return;
        if (!realm.owner().equals(player.getUUID())) {
            if (!admits(player, realm)) {
                bar(player, Component.translatable("message.relicforge.fold.private"));
                return;
            }
            long guests = playersIn(player.server, realm).stream().filter(p -> !p.getUUID().equals(realm.owner())).count();
            if (guests >= realm.spec().guests()) {
                bar(player, Component.translatable("message.relicforge.fold.closed"));
                return;
            }
        }
        enter(player, realm, true);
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
        List<RoomsPanel.Room> rooms = new ArrayList<>();
        for (RealmSavedData.Realm r : rooms(data, player, genome)) rooms.add(view(player, r));
        long now = player.server.overworld().getGameTime();
        double left = Math.max(0, (data.lastFold(player.getUUID(), genome.seed()) + spec.cooldownSeconds() * 20L - now) / 20.0);
        return RoomsPanel.page(rooms, spec.rooms(), left, spec.cooldownSeconds(), view);
    }

    /** Carries out what the rooms page asked: rename, change who may enter, or unfold. */
    public static void apply(ServerPlayer player, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
        RealmSavedData data = RealmSavedData.get(player.server);
        List<RealmSavedData.Realm> mine = rooms(data, player, genome);
        List<RoomsPanel.Room> rooms = new ArrayList<>();
        for (RealmSavedData.Realm r : mine) rooms.add(view(player, r));
        RoomsPanel.Change change = RoomsPanel.apply(rooms, action, view);
        if (change == null) return;
        RealmSavedData.Realm realm = mine.stream().filter(r -> r.key().equals(change.room())).findFirst().orElse(null);
        if (realm == null) return;
        switch (change.what()) {
            case RoomsPanel.NAME -> data.replace(realm, realm.named(change.value()));
            case RoomsPanel.ACCESS -> data.replace(realm, realm.withAccess(change.value()));
            case RoomsPanel.UNFOLD -> {
                if (unfoldWhy(player, realm) != null || !cooled(player, data, genome.seed(), realm.spec())) return;
                // From inside, step out first: everyone else then comes out beside you.
                if (player.level().dimension().equals(ModDimensions.POCKET)) leave(player);
                unfold(player.server.getLevel(realm.origin()), data, realm, player);
            }
            default -> {}
        }
    }

    private static List<RealmSavedData.Realm> rooms(RealmSavedData data, ServerPlayer player, RelicGenome genome) {
        return data.of(player.getUUID(), genome.seed()).stream()
                .sorted(Comparator.comparingInt(RealmSavedData.Realm::cell).thenComparingInt(RealmSavedData.Realm::slot)).toList();
    }

    private static RoomsPanel.Room view(ServerPlayer player, RealmSavedData.Realm r) {
        BlockPos t = r.threshold();
        double distance = r.origin().equals(player.level().dimension()) ? Math.sqrt(Vec3.atBottomCenterOf(t).distanceToSqr(player.position())) : -1;
        int inside = playersIn(player.server, r).size();
        return new RoomsPanel.Room(r.key(), r.name(), r.slot(), r.origin().location().getPath(), t.getX(), t.getY(), t.getZ(), distance,
                r.spec().width(), r.spec().height(), r.spec().depth(), inside, r.spec().guests(), r.access(), unfoldWhy(player, r));
    }

    /** Why this player can't unfold this room from where they are (as a cast couldn't), or null. */
    @Nullable
    private static String unfoldWhy(ServerPlayer player, RealmSavedData.Realm r) {
        if (playersIn(player.server, r).contains(player)) return null;
        if (r.origin().equals(player.level().dimension())
                && Vec3.atBottomCenterOf(r.threshold()).distanceToSqr(player.position()) <= THRESHOLD_REACH * THRESHOLD_REACH) return null;
        return "panel.relicforge.rooms.unfold_where";
    }

    /** The membrane was used from inside: out you go. */
    public static void useMembrane(ServerPlayer player) {
        if (player.level().dimension().equals(ModDimensions.POCKET)) leave(player);
    }

    // --- fold, enter, leave, unfold ------------------------------------------------------------------

    private static void fold(ServerPlayer player, RealmSavedData data, long relic, RealmSpec spec) {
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
        for (int[] o : CaptureVolume.placementOrder(spec)) {
            BlockPos at = anchor.offset(vec(CaptureVolume.rotate(o, quarter)));
            BlockState state = world.getBlockState(at);
            BlockEntity be = world.getBlockEntity(at);
            CaptureRules.Verdict verdict = CaptureRules.judge(id(state), state.getDestroySpeed(world, at), be != null);
            if (verdict != CaptureRules.Verdict.TAKE || !mayTake(player, world, at, state)) continue;
            if (spec.regrows()) {
                // Only what nature put there grows back (rf67): a player's block moves into the pocket and
                // leaves its spot empty, so a fold never copies a build.
                if (placed.placed(at)) placed.unmark(at);
                else sprouts.add(new Sprout(at, state, be == null ? null : be.saveWithoutMetadata()));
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
        BlockPos threshold = realm.threshold();
        if (world.getBlockState(threshold).canBeReplaced()) {
            world.setBlock(threshold, ModBlocks.FOLD_THRESHOLD.get().defaultBlockState(), Block.UPDATE_ALL);
        }
        data.add(realm);
        if (slot > 0 || data.inRoom(cell, slot + 1) != null) {
            openSeams(pocket, data.allInCell(cell));
            pocket.playSound(null, home, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.0f, 0.5f);
        }
        if (!sprouts.isEmpty()) REGROWING.add(new Regrowth(world, sprouts, threshold, world.getGameTime() + REGROW_DELAY));
        data.markFold(player.getUUID(), relic, player.server.overworld().getGameTime());
        fx(world, Vec3.atCenterOf(anchor), spec);
        world.playSound(null, anchor, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.2f, 0.6f);
        world.playSound(null, anchor, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.0f, 0.7f);
        enter(player, realm, true);
    }

    private static void enter(ServerPlayer player, RealmSavedData.Realm realm, boolean throughThreshold) {
        ServerLevel pocket = player.server.getLevel(ModDimensions.POCKET);
        if (pocket == null) return;
        BlockPos home = roomAnchor(realm);
        int[] e = RealmLayout.entryPoint(realm.spec(), (x, y, z) -> solid(pocket, home.offset(x, y, z)));
        Vec3 to = Vec3.atBottomCenterOf(home.offset(e[0], e[1], e[2]));
        ServerLevel from = player.serverLevel();
        fx(from, player.position().add(0, 1, 0), realm.spec());
        Vec3 back = Vec3.atBottomCenterOf(realm.threshold());
        if (DimensionTravel.send(player, ModDimensions.POCKET, to, player.getYRot()) && throughThreshold) {
            // Through the threshold, you come back out at it (not wherever the cast caught you).
            DimensionTravel.setReturn(player, realm.origin(), back, player.getYRot());
        }
        pocket.playSound(null, BlockPos.containing(to), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    private static void leave(ServerPlayer player) {
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 1.2f);
        DimensionTravel.returnHome(player);
    }

    /**
     * Folds a realm back into the world: everything inside its box (what was taken and whatever was
     * built since) goes back where it came from, bottom up. A spot something was built on in the
     * meantime keeps what's there; the pocket's block drops there instead. Anyone inside comes out
     * beside the caster.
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
        List<int[]> box = box(spec);
        List<BlockPos> placed = new ArrayList<>();
        for (int[] o : box) {
            BlockPos from = home.offset(vec(o));
            BlockState state = pocket.getBlockState(from);
            if (state.isAir() || state.is(ModBlocks.FOLD_MEMBRANE.get())) continue;
            BlockEntity be = pocket.getBlockEntity(from);
            if (!spec.returns()) {
                // The world has its own blocks there (a copy, or regrown): the pocket just closes, and what
                // was stored in it comes out at the threshold rather than vanishing with it.
                if (be instanceof Container c) Containers.dropContents(world, threshold, c);
                continue;
            }
            BlockPos to = realm.anchor().offset(vec(CaptureVolume.rotate(o, realm.quarter())));
            BlockState there = world.getBlockState(to);
            if (CaptureRules.canReturnOver(id(there), there.canBeReplaced()) && mayTake(caster, world, to, there)) {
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

    /** Grows taken spaces back, bottom up, over {@link #REGROW_TICKS}; never over what's been put there since. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || REGROWING.isEmpty()) return;
        for (Regrowth g : REGROWING) {
            long now = g.level.getGameTime();
            if (now < g.start) continue;
            int per = Math.max(1, (g.sprouts.size() + REGROW_TICKS - 1) / REGROW_TICKS);
            for (int i = 0; i < per && g.next < g.sprouts.size(); i++) {
                Sprout s = g.sprouts.get(g.next++);
                BlockState there = g.level.getBlockState(s.pos());
                if (s.pos().equals(g.skip) || !CaptureRules.canReturnOver(id(there), there.canBeReplaced())) continue;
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

    // --- helpers -------------------------------------------------------------------------------------

    @Nullable
    private static RealmSavedData.Realm nearest(ServerPlayer player, List<RealmSavedData.Realm> realms) {
        RealmSavedData.Realm best = null;
        double bestD = THRESHOLD_REACH * THRESHOLD_REACH;
        for (RealmSavedData.Realm r : realms) {
            if (!r.origin().equals(player.level().dimension())) continue;
            double d = Vec3.atBottomCenterOf(r.threshold()).distanceToSqr(player.position());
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
