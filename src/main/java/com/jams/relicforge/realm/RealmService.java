package com.jams.relicforge.realm;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.realm.CaptureRules;
import com.jams.relicforge.core.realm.CaptureVolume;
import com.jams.relicforge.core.realm.RealmGrid;
import com.jams.relicforge.core.realm.RealmLayout;
import com.jams.relicforge.core.realm.RealmSpec;
import com.jams.relicforge.core.relic.RelicGenome;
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
import java.util.List;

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

    static {
        DimensionTravel.register(ModDimensions.POCKET, RealmService::rescue);
    }

    /** Makes sure the pocket's keeper is registered (class loading does it; this just touches the class). */
    public static void init() {}

    // --- casting -------------------------------------------------------------------------------------

    /** A fold relic's cast. */
    public static void cast(ServerPlayer player, RelicGenome genome, Rite rite) {
        RealmSavedData data = RealmSavedData.get(player.server);
        RealmSpec spec = RealmSpec.of(rite);
        // Inside a pocket: cast to step out.
        if (player.level().dimension().equals(ModDimensions.POCKET)) {
            leave(player);
            return;
        }
        List<RealmSavedData.Realm> mine = data.of(player.getUUID(), genome.seed());
        RealmSavedData.Realm near = nearest(player, mine);
        if (near != null && player.isShiftKeyDown()) {
            if (!cooled(player, data, genome.seed(), near.spec())) return;
            unfold(player.server.getLevel(near.origin()), data, near, player);
            return;
        }
        if (near != null) {
            enter(player, near, true);
            return;
        }
        if (!mine.isEmpty() && spec.anywhere()) {
            enter(player, mine.get(mine.size() - 1), false);
            return;
        }
        if (mine.size() >= spec.rooms()) {
            RealmSavedData.Realm first = mine.get(0);
            BlockPos t = first.threshold();
            bar(player, Component.translatable("message.relicforge.fold.full", t.getX(), t.getY(), t.getZ()));
            return;
        }
        if (!cooled(player, data, genome.seed(), spec)) return;
        fold(player, data, genome.seed(), spec);
    }

    /** A threshold was used: its owner and up to its guest count of others may step in. */
    public static void useThreshold(ServerPlayer player, BlockPos pos) {
        RealmSavedData data = RealmSavedData.get(player.server);
        RealmSavedData.Realm realm = data.atThreshold(player.level().dimension(), pos);
        if (realm == null) return;
        if (!realm.owner().equals(player.getUUID())) {
            long guests = playersIn(player.server, realm).stream().filter(p -> !p.getUUID().equals(realm.owner())).count();
            if (guests >= realm.spec().guests()) {
                bar(player, Component.translatable("message.relicforge.fold.closed"));
                return;
            }
        }
        enter(player, realm, true);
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
        int cell = data.allocate();
        BlockPos home = cellAnchor(cell);
        Rotation toLocal = rotation(4 - quarter), toWorld = rotation(quarter);

        // Copy, bottom up, and note what was taken.
        List<int[]> taken = new ArrayList<>();
        for (int[] o : CaptureVolume.placementOrder(spec)) {
            BlockPos at = anchor.offset(vec(CaptureVolume.rotate(o, quarter)));
            BlockState state = world.getBlockState(at);
            BlockEntity be = world.getBlockEntity(at);
            CaptureRules.Verdict verdict = CaptureRules.judge(id(state), state.getDestroySpeed(world, at), be != null);
            if (verdict != CaptureRules.Verdict.TAKE || !mayTake(player, world, at, state)) continue;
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
                world.getGameTime());
        BlockPos threshold = realm.threshold();
        if (world.getBlockState(threshold).canBeReplaced()) {
            world.setBlock(threshold, ModBlocks.FOLD_THRESHOLD.get().defaultBlockState(), Block.UPDATE_ALL);
        }
        data.add(realm);
        data.markFold(player.getUUID(), relic, player.server.overworld().getGameTime());
        fx(world, Vec3.atCenterOf(anchor), spec);
        world.playSound(null, anchor, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.2f, 0.6f);
        world.playSound(null, anchor, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.0f, 0.7f);
        enter(player, realm, true);
    }

    private static void enter(ServerPlayer player, RealmSavedData.Realm realm, boolean throughThreshold) {
        ServerLevel pocket = player.server.getLevel(ModDimensions.POCKET);
        if (pocket == null) return;
        BlockPos home = cellAnchor(realm.cell());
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
        BlockPos home = cellAnchor(realm.cell());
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
            BlockPos to = realm.anchor().offset(vec(CaptureVolume.rotate(o, realm.quarter())));
            BlockState there = world.getBlockState(to);
            if (spec.moves() && CaptureRules.canReturnOver(id(there), there.canBeReplaced()) && mayTake(caster, world, to, there)) {
                place(world, to, state.rotate(pocket, from, toWorld), be);
                placed.add(to);
            } else if (spec.moves()) {
                // No room for it: it drops where it would have gone, contents and all.
                Vec3 at = Vec3.atCenterOf(to);
                for (ItemStack drop : Block.getDrops(state, pocket, from, be)) Containers.dropItemStack(world, at.x, at.y, at.z, drop);
                if (be instanceof Container c) Containers.dropContents(world, to.above(), c);
            }
        }
        for (BlockPos p : placed) world.blockUpdated(p, world.getBlockState(p).getBlock());
        // Empty the cell for the next realm: contents first, so nothing drops in the void.
        for (int y = spec.height(); y >= -2; y--) {
            int hw = Math.max(spec.halfWidth(), spec.halfDepth()) + 1;
            for (int x = -hw; x <= hw; x++) {
                for (int z = -hw; z <= hw; z++) {
                    BlockPos at = home.offset(x, y, z);
                    if (!pocket.getBlockState(at).isAir()) clear(pocket, at);
                }
            }
        }
        data.remove(realm);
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
        RealmSavedData.Realm realm = RealmSavedData.get(player.server).inCell(cell);
        ServerLevel pocket = player.server.getLevel(ModDimensions.POCKET);
        if (realm == null || pocket == null) return null;
        BlockPos home = cellAnchor(cell);
        BlockPos at = BlockPos.containing(player.position());
        // Logging back in where they stood is fine; only the void (or a gone realm) needs a rescue.
        if (RealmGrid.inside(cell, realm.spec(), at.getX(), at.getY(), at.getZ()) && player.getY() > home.getY() - 3) {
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
        return pocket.players().stream().filter(p -> RealmGrid.cellAt(p.getX(), p.getZ()) == realm.cell()).toList();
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

    static BlockPos cellAnchor(int cell) {
        int[] a = RealmGrid.anchor(cell);
        return new BlockPos(a[0], a[1], a[2]);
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
