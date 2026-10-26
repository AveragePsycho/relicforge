package com.jams.relicforge.artifact.utility;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.BackroomsPassages;
import com.jams.relicforge.backrooms.OfficeDoorBlock;
import com.jams.relicforge.backrooms.Slipstream;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * The Staff Key (rf322, a utility artifact; Jams's U5 answer): turned in a wooden door out in the world, the door
 * becomes a Backrooms office door for a few seconds, opening onto the Lobby. Whoever uses it in that time goes through,
 * and anyone after the key's holder comes out beside them (the Lobby would scatter a party). Inside the Backrooms, turned
 * in one of the locked office doors, it makes that door a way out for the same few seconds. Then the door is what it was.
 *
 * <p>The way out rides the slipstream (rf380, Jams): not back where you went in, but as far out in the world as you've
 * walked in here, {@link Slipstream#SCALE} times over. A door stands where you come out, paired with the one you came
 * through, the way a Nether portal pairs: for {@link #PAIR_SECONDS} either one leads to the other (a party follows, and
 * you can step back in), then both fade. With nowhere safe to come out, the door leads back where you went in.
 *
 * <p>Nothing is placed for good: every door it opens or stands up is put back when its time is up, or when the server
 * stops; each is written down as it opens ({@link Record}), so one a crash left standing is put back on the next start
 * (rf389). Its chunk stays loaded while it stands, so the world never saves it without the record. While open it can't
 * be broken or blown up. Opening a door outside counts as breaking it, and a door standing
 * up out there as placing one (claims and spawn protection say no; then you come out without a door).
 *
 * <p>A key found in the Backrooms carries its floor's tag (Jams, 2026-10-21): one a Department Head dropped, or one left
 * in a Lost Property, or the Leviathan's. Turned in a wooden door out in the world, a tagged key opens onto its own floor
 * rather than the Lobby; turned in a locked office door on another floor, the door opens onto its floor; on its own floor
 * it leads out, as any key does. An untagged key (a chest's, the Warden's) is the key it always was. The doorway's
 * flicker takes the colour of the floor beyond.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class StaffKey {
    private StaffKey() {}

    /** How long a pair of doors the slipstream joins stays open, from the moment someone first goes through. */
    public static final int PAIR_SECONDS = 60;
    /** The last seconds of a door's time, when it flickers out. */
    private static final int FADE_SECONDS = 5;

    /** What a door the key made does: leads into the Lobby, out along the slipstream, or (stood up out there) back in. */
    private enum Kind { INWARD, OUT, BACK }

    /** Under the stack's tag: the id of the Backrooms floor a key was found on. */
    private static final String TAG = "StaffKeyFloor";

    /** Tags a key with the floor it was found on (any other dimension leaves it untagged). */
    public static ItemStack attune(ItemStack stack, Level level) {
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        if (d != null) stack.getOrCreateTag().putString(TAG, d.id());
        return stack;
    }

    /** The floor a key was found on, or null for an untagged key. */
    @Nullable
    public static BackroomsLevels.Def floor(ItemStack stack) {
        return stack.hasTag() && stack.getTag().contains(TAG) ? BackroomsLevels.byId(stack.getTag().getString(TAG)) : null;
    }

    /** Whether a door onto {@code to} could take anyone there now (the Abyss can be shut by the server config). */
    private static boolean open(BackroomsLevels.Def to) {
        return to != BackroomsLevels.ABYSS || com.jams.relicforge.config.ServerConfig.abyss();
    }

    /** A door the key opened or stood up: both halves as they were, until when, who turned it, and the door it's paired with. */
    private static final class Opened {
        final ResourceKey<Level> dim;
        final BlockPos lower;
        final BlockState wasLower, wasUpper;
        final UUID holder;
        final Kind kind;
        /** For a door inward from a tagged key: the floor it opens onto (null: the Lobby, as an untagged key's). */
        @Nullable BackroomsLevels.Def to;
        long until;
        @Nullable Opened link;

        Opened(ResourceKey<Level> dim, BlockPos lower, BlockState wasLower, BlockState wasUpper, long until, UUID holder, Kind kind) {
            this.dim = dim;
            this.lower = lower;
            this.wasLower = wasLower;
            this.wasUpper = wasUpper;
            this.until = until;
            this.holder = holder;
            this.kind = kind;
        }

        boolean covers(Level level, BlockPos pos) {
            return level.dimension().equals(dim) && (pos.equals(lower) || pos.equals(lower.above()));
        }

        /** Where you stand coming out of it: in front of its face. */
        @Nullable
        Vec3 front(ServerLevel level) {
            BlockState s = level.getBlockState(lower);
            if (!s.is(ModBlocks.OFFICE_DOOR.get())) return null;
            return Vec3.atBottomCenterOf(lower.relative(s.getValue(OfficeDoorBlock.FACING)));
        }
    }

    private static final List<Opened> OPEN = new ArrayList<>();

    /** Keeps a standing door's chunk loaded, so it is only ever saved alongside its {@link Record}. */
    private static final TicketType<ChunkPos> DOOR_TICKET = TicketType.create(RelicForge.MODID + ":staff_key_door", Comparator.comparingLong(ChunkPos::toLong));

    /** Players on their way out along the slipstream, waiting (a few ticks) for the ground out there to load. */
    private record Leaving(UUID player, ServerLevel from, Opened door, Slipstream.Aim aim, long since) {}

    private static final List<Leaving> LEAVING = new ArrayList<>();
    /** Ticks a player waits for the ground out there before the door takes them home instead. */
    private static final int LEAVE_WAIT = 200;

    /** Starts tracking a door the key just made: in memory, in the saved record, with its chunk held loaded. */
    private static void track(ServerLevel level, Opened o) {
        OPEN.add(o);
        ChunkPos cp = new ChunkPos(o.lower);
        level.getChunkSource().addRegionTicket(DOOR_TICKET, cp, 1, cp);
        Record.of(level.getServer()).save(OPEN);
    }

    /**
     * Whether the key turns in this door rather than the door doing what it does: a wooden door out in the world, a
     * locked office door inside. The key has to get there before the door's own use (a wooden door swings open, a locked
     * office door just rattles), so the item checks this first, on both sides ({@code ArtifactUtilityItem.onItemUseFirst}).
     */
    public static boolean turnsIn(Level level, BlockState state) {
        if (Backrooms.inside(level)) {
            return state.is(ModBlocks.OFFICE_DOOR.get()) && !state.getValue(OfficeDoorBlock.EXIT) && !state.getValue(OfficeDoorBlock.PASSAGE);
        }
        return state.is(BlockTags.WOODEN_DOORS) && state.getBlock() instanceof DoorBlock;
    }

    /** Turns the key in the door at {@code pos}: true (and a charge spent by the caller) if it opened. */
    public static InteractionResult use(ServerPlayer player, ServerLevel level, BlockPos pos, int seconds, @Nullable BackroomsLevels.Def tagged) {
        BlockState state = level.getBlockState(pos);
        boolean inside = Backrooms.inside(level);
        if (OPEN.stream().anyMatch(o -> o.covers(level, pos))) return InteractionResult.FAIL;
        if (inside) {
            if (!state.is(ModBlocks.OFFICE_DOOR.get()) || state.getValue(OfficeDoorBlock.EXIT) || state.getValue(OfficeDoorBlock.PASSAGE)) {
                player.displayClientMessage(Component.translatable("message.relicforge.staff_key.locked_inside"), true);
                return InteractionResult.FAIL;
            }
            BlockPos lower = state.getValue(OfficeDoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
            BlockState lo = level.getBlockState(lower), up = level.getBlockState(lower.above());
            if (!lo.is(ModBlocks.OFFICE_DOOR.get()) || !up.is(ModBlocks.OFFICE_DOOR.get())) return InteractionResult.FAIL;
            BackroomsLevels.Def here = BackroomsLevels.of(level);
            if (tagged != null && tagged != here) {
                // A key from another floor: this door opens onto that floor (it looks as locked as before; try it).
                if (!open(tagged)) {
                    player.displayClientMessage(Component.translatable("message.relicforge.backrooms.locked"), true);
                    return InteractionResult.FAIL;
                }
                level.setBlock(lower, lo.setValue(OfficeDoorBlock.PASSAGE, true), Block.UPDATE_CLIENTS);
                level.setBlock(lower.above(), up.setValue(OfficeDoorBlock.PASSAGE, true), Block.UPDATE_CLIENTS);
                Opened o = new Opened(level.dimension(), lower, lo, up, level.getGameTime() + seconds * 20L, player.getUUID(), Kind.INWARD);
                o.to = tagged;
                track(level, o);
                player.displayClientMessage(Component.translatable("message.relicforge.backrooms.passage." + tagged.id()), true);
                level.playSound(null, pos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.9f, 0.7f);
                return InteractionResult.SUCCESS;
            }
            level.setBlock(lower, lo.setValue(OfficeDoorBlock.EXIT, true), Block.UPDATE_CLIENTS);
            level.setBlock(lower.above(), up.setValue(OfficeDoorBlock.EXIT, true), Block.UPDATE_CLIENTS);
            track(level, new Opened(level.dimension(), lower, lo, up, level.getGameTime() + seconds * 20L, player.getUUID(), Kind.OUT));
            player.displayClientMessage(Component.translatable("message.relicforge.staff_key.home"), true);
        } else {
            if (!state.is(BlockTags.WOODEN_DOORS) || !(state.getBlock() instanceof DoorBlock)) {
                player.displayClientMessage(Component.translatable("message.relicforge.staff_key.not_a_door"), true);
                return InteractionResult.FAIL;
            }
            if (tagged != null && !open(tagged)) {
                player.displayClientMessage(Component.translatable("message.relicforge.backrooms.locked"), true);
                return InteractionResult.FAIL;
            }
            BlockPos lower = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
            BlockState lo = level.getBlockState(lower), up = level.getBlockState(lower.above());
            if (!(lo.getBlock() instanceof DoorBlock) || !(up.getBlock() instanceof DoorBlock)) return InteractionResult.FAIL;
            // Claims and spawn protection: changing a door is breaking it.
            if (!player.mayBuild() || !level.mayInteract(player, lower)
                    || MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, lower, lo, player))) {
                player.displayClientMessage(Component.translatable("message.relicforge.staff_key.refused"), true);
                return InteractionResult.FAIL;
            }
            // The office door shows its face where the wooden door's front was (the side it opens away from).
            Direction facing = lo.getValue(DoorBlock.FACING).getOpposite();
            boolean flipped = lo.getValue(DoorBlock.HINGE) == DoorHingeSide.RIGHT;
            BlockState office = ModBlocks.OFFICE_DOOR.get().defaultBlockState().setValue(OfficeDoorBlock.FACING, facing)
                    .setValue(OfficeDoorBlock.FLIPPED, flipped).setValue(OfficeDoorBlock.PASSAGE, true);
            // Upper first, so the wooden door doesn't pop off as an item when its lower half goes.
            level.setBlock(lower.above(), office.setValue(OfficeDoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            level.setBlock(lower, office.setValue(OfficeDoorBlock.HALF, DoubleBlockHalf.LOWER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            Opened o = new Opened(level.dimension(), lower, lo, up, level.getGameTime() + seconds * 20L, player.getUUID(), Kind.INWARD);
            o.to = tagged;
            track(level, o);
            player.displayClientMessage(Component.translatable(tagged == null ? "message.relicforge.staff_key.opened"
                    : "message.relicforge.backrooms.passage." + tagged.id()), true);
        }
        level.playSound(null, pos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.9f, 0.7f);
        level.playSound(null, pos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.7f, 1.6f); // the hum of the lights
        return InteractionResult.SUCCESS;
    }

    /**
     * Going through a door the key made. Onto the Lobby (a tagged key's: its floor): the holder lands as anyone noclipping in would; everyone after
     * comes out beside them, if they're still in the Backrooms. Out: along the slipstream, or to the door already
     * paired with it. Back: through to the Backrooms door it's paired with.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getLevel() instanceof ServerLevel level)) return;
        Opened door = OPEN.stream().filter(o -> o.covers(level, event.getPos())).findFirst().orElse(null);
        if (door == null) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (door.kind == Kind.OUT) {
            // Out of the Backrooms: Leave / Stay first (out() checks the door is still open).
            com.jams.relicforge.backrooms.LeaveConfirm.ask(p, door.lower, () -> out(p, level, door));
            return;
        }
        MinecraftServer server = level.getServer();
        // Next tick: leaving mid-click would send this door's block updates to the dimension you arrive in.
        Runnable go = switch (door.kind) {
            case INWARD -> () -> {
                ServerPlayer holder = server.getPlayerList().getPlayer(door.holder);
                BackroomsLevels.Def to = door.to != null ? door.to : BackroomsLevels.LOBBY;
                // From another floor, a hop like a noclip's; from out in the world, the way in any seepage takes.
                boolean went = Backrooms.inside(p.level()) ? p.level() == level && OPEN.contains(door) && BackroomsPassages.hop(p, to)
                        : Backrooms.drop(p, Backrooms.Cause.SEEPAGE, to);
                if (!went) return;
                // Crews: a holder in a Crew brings their Crew to their side, never a stranger who stepped in behind.
                boolean follows = holder != null && (com.jams.relicforge.party.Crews.of(holder) == null
                        || com.jams.relicforge.party.Crews.same(holder, p));
                if (follows && holder != p && Backrooms.inside(holder.level()) && holder.level() == p.level()) {
                    p.teleportTo(holder.getX(), holder.getY(), holder.getZ());
                }
            };
            case OUT -> () -> {}; // asked above
            case BACK -> () -> back(p, level, door);
        };
        server.tell(new net.minecraft.server.TickTask(server.getTickCount() + 1, go));
    }

    /** Out of the Backrooms through a door the key opened: to its pair, or along the slipstream (standing up the pair). */
    private static void out(ServerPlayer p, ServerLevel level, Opened door) {
        if (p.level() != level || !OPEN.contains(door) || LEAVING.stream().anyMatch(l -> l.player().equals(p.getUUID()))) return;
        level.playSound(null, door.lower, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.8f, 0.8f);
        com.jams.relicforge.blight.LedgerErrands.escaped(p); // rf234
        Opened pair = door.link != null && OPEN.contains(door.link) ? door.link : null;
        ServerLevel there = pair == null ? null : p.server.getLevel(pair.dim);
        Vec3 at = there == null ? null : pair.front(there);
        if (at != null) {
            arrive(p, there, at, there.getBlockState(pair.lower).getValue(OfficeDoorBlock.FACING).toYRot());
            return;
        }
        Slipstream.Aim aim = Slipstream.aim(p);
        if (aim == null) {
            home(p);
            return;
        }
        // The ground out there loads off the main thread (rf389); they step through once it has.
        LEAVING.add(new Leaving(p.getUUID(), level, door, aim, level.getServer().getTickCount()));
        if (aim.ready()) leave(LEAVING.remove(LEAVING.size() - 1), p);
    }

    /** The ground out there has loaded (or never will): out along the slipstream, standing up the pair, or home. */
    private static void leave(Leaving l, ServerPlayer p) {
        Opened door = l.door();
        BlockState office = ModBlocks.OFFICE_DOOR.get().defaultBlockState();
        Slipstream.Landing land = l.aim().ready() ? Slipstream.land(l.aim(), (lv, pos) -> Casters.mayEdit(lv, p, pos, office)) : null;
        if (land == null) {
            home(p);
            return;
        }
        ServerLevel there = land.level();
        long until = l.from().getGameTime() + Math.round(PAIR_SECONDS * 20L * com.jams.relicforge.leaf.LeafEchoes.wayworn(p)); // New Leaf, Wayworn
        door.until = Math.max(door.until, until);
        if (land.door() != null && OPEN.contains(door)) {
            BlockPos lower = land.door();
            BlockState lo = there.getBlockState(lower), up = there.getBlockState(lower.above());
            BlockState from = l.from().getBlockState(door.lower);
            BlockState stood = office.setValue(OfficeDoorBlock.FACING, land.doorFacing()).setValue(OfficeDoorBlock.PASSAGE, true);
            if (from.is(ModBlocks.OFFICE_DOOR.get())) stood = stood.setValue(OfficeDoorBlock.PATTERN, from.getValue(OfficeDoorBlock.PATTERN));
            there.setBlock(lower, stood.setValue(OfficeDoorBlock.HALF, DoubleBlockHalf.LOWER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            there.setBlock(lower.above(), stood.setValue(OfficeDoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            Opened made = new Opened(there.dimension(), lower, lo, up, until, door.holder, Kind.BACK);
            made.link = door;
            door.link = made;
            track(there, made);
        }
        arrive(p, there, land.stand(), land.yaw());
        if (p.level() == there) com.jams.relicforge.advancement.CodeAdvancements.award(p, "personnel/staff_slipstream");
    }

    /** Nowhere safe out there: the door leads back where you went in, as any exit would. */
    private static void home(ServerPlayer p) {
        p.displayClientMessage(Component.translatable("message.relicforge.backrooms.exit"), true);
        DimensionTravel.returnHome(p);
    }

    private static void arrive(ServerPlayer p, ServerLevel there, Vec3 at, float yaw) {
        if (!DimensionTravel.send(p, there.dimension(), at, yaw)) return;
        DimensionTravel.clearReturn(p); // out for good: the way in is spent
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false));
        there.playSound(null, at.x, at.y, at.z, com.jams.relicforge.registry.ModSounds.TRAVEL_HOME.get(), SoundSource.PLAYERS, 0.9f, 1.0f);
        there.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.8f, 0.8f);
        p.displayClientMessage(Component.translatable("message.relicforge.staff_key.slipstream"), true);
    }

    /** Back in through a door the slipstream stood up: out of its Backrooms pair, where you went out. */
    private static void back(ServerPlayer p, ServerLevel level, Opened door) {
        if (p.level() != level || !OPEN.contains(door) || p.isSpectator()) return;
        Opened pair = door.link != null && OPEN.contains(door.link) ? door.link : null;
        ServerLevel there = pair == null ? null : p.server.getLevel(pair.dim);
        Vec3 at = there == null ? null : pair.front(there);
        if (at == null || DimensionTravel.ours(level.dimension())) {
            level.playSound(null, door.lower, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 0.6f);
            p.displayClientMessage(Component.translatable("message.relicforge.backrooms.locked"), true);
            return;
        }
        level.playSound(null, door.lower, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.8f, 0.7f);
        // Going in saves where they stand as the way home, and starts the slipstream's count again from here.
        if (!DimensionTravel.send(p, there.dimension(), at, there.getBlockState(pair.lower).getValue(OfficeDoorBlock.FACING).toYRot())) return;
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false));
        there.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.8f, 0.7f);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level && OPEN.stream().anyMatch(o -> o.covers(level, event.getPos()))) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onExplode(ExplosionEvent.Detonate event) {
        if (OPEN.isEmpty()) return;
        event.getAffectedBlocks().removeIf(pos -> OPEN.stream().anyMatch(o -> o.covers(event.getLevel(), pos)));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        for (Iterator<Leaving> it = LEAVING.iterator(); it.hasNext(); ) {
            Leaving l = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(l.player());
            if (p == null || p.isRemoved() || p.level() != l.from()) {
                it.remove();
                continue;
            }
            if (!l.aim().ready() && server.getTickCount() - l.since() < LEAVE_WAIT) continue;
            it.remove();
            leave(l, p);
            break; // leave() may add to OPEN; one a tick is plenty
        }
        if (OPEN.isEmpty()) return;
        boolean closed = false;
        long now = server.overworld().getGameTime();
        for (Iterator<Opened> it = OPEN.iterator(); it.hasNext(); ) {
            Opened o = it.next();
            ServerLevel level = server.getLevel(o.dim);
            if (level == null) {
                it.remove();
                closed = true;
                continue;
            }
            // A flicker in the doorway while it stands open.
            // A flicker in the doorway while it stands open; in its last seconds it thins to smoke.
            long left = o.until - level.getGameTime();
            if (now % 10 == 0) {
                BlockPos at = o.lower.above();
                boolean fading = left < FADE_SECONDS * 20L;
                if (!fading && o.to != null) {
                    // A tagged key's door flickers the colour of the floor beyond it.
                    int c = com.jams.relicforge.core.backrooms.FloorStock.colour(o.to.id());
                    level.sendParticles(new DustParticleOptions(new Vector3f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f), 1.0f),
                            at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5, 3, 0.35, 0.6, 0.35, 0);
                } else {
                    level.sendParticles(fading ? ParticleTypes.SMOKE : ParticleTypes.WAX_OFF, at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5,
                            fading ? 4 : 2, 0.35, 0.6, 0.35, 0);
                }
            }
            if (left > 0) continue;
            close(level, o);
            it.remove();
            closed = true;
        }
        if (closed) Record.of(server).save(OPEN);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Opened o : OPEN) {
            ServerLevel level = event.getServer().getLevel(o.dim);
            if (level != null) close(level, o);
        }
        OPEN.clear();
        LEAVING.clear();
        Record.of(event.getServer()).save(OPEN);
    }

    /** Doors a crash left standing (the record outlived the server that would have put them back) go back now. */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        OPEN.clear();
        LEAVING.clear();
        MinecraftServer server = event.getServer();
        Record record = Record.of(server);
        if (record.doors.isEmpty()) return;
        int put = 0;
        for (Opened o : record.load(server)) {
            ServerLevel level = server.getLevel(o.dim);
            if (level != null && close(level, o)) put++;
        }
        RelicForge.LOGGER.info("Staff Key: put back {} door(s) left standing when the server last stopped", put);
        record.save(OPEN);
    }

    /** Puts a door back, if it's still the one the key made, and lets its chunk go. True if it was put back. */
    private static boolean close(ServerLevel level, Opened o) {
        ChunkPos cp = new ChunkPos(o.lower);
        level.getChunkSource().removeRegionTicket(DOOR_TICKET, cp, 1, cp);
        BlockState lo = level.getBlockState(o.lower), up = level.getBlockState(o.lower.above());
        if (!lo.is(ModBlocks.OFFICE_DOOR.get()) || !up.is(ModBlocks.OFFICE_DOOR.get())) return false;
        if (o.kind != Kind.OUT) { // an inward door, out here or on another floor, goes back to just what it was
            level.setBlock(o.lower, o.wasLower, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            level.setBlock(o.lower.above(), o.wasUpper, Block.UPDATE_ALL);
        } else {
            level.setBlock(o.lower, lo.setValue(OfficeDoorBlock.EXIT, false), Block.UPDATE_CLIENTS);
            level.setBlock(o.lower.above(), up.setValue(OfficeDoorBlock.EXIT, false), Block.UPDATE_CLIENTS);
        }
        level.playSound(null, o.lower, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.8f, 0.8f);
        if (o.kind == Kind.BACK) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, o.lower.getX() + 0.5, o.lower.getY() + 1, o.lower.getZ() + 0.5, 12, 0.3, 0.7, 0.3, 0.01);
        }
        return true;
    }

    /** The doors standing open, as the world last saved them (rf389): what to put back if the server never got to. */
    static final class Record extends SavedData {
        static final String NAME = RelicForge.MODID + "_staff_key_doors";
        final ListTag doors = new ListTag();

        static Record of(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(Record::read, Record::new, NAME);
        }

        static Record read(CompoundTag tag) {
            Record r = new Record();
            r.doors.addAll(tag.getList("Doors", Tag.TAG_COMPOUND));
            return r;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.put("Doors", doors.copy());
            return tag;
        }

        void save(List<Opened> open) {
            doors.clear();
            for (Opened o : open) {
                CompoundTag t = new CompoundTag();
                t.putString("Dim", o.dim.location().toString());
                t.putLong("Pos", o.lower.asLong());
                t.put("Lower", NbtUtils.writeBlockState(o.wasLower));
                t.put("Upper", NbtUtils.writeBlockState(o.wasUpper));
                t.putString("Kind", o.kind.name());
                doors.add(t);
            }
            setDirty();
        }

        List<Opened> load(MinecraftServer server) {
            var blocks = server.registryAccess().lookupOrThrow(Registries.BLOCK);
            List<Opened> out = new ArrayList<>();
            for (Tag tag : doors) {
                CompoundTag t = (CompoundTag) tag;
                ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
                Kind kind;
                try {
                    kind = Kind.valueOf(t.getString("Kind"));
                } catch (IllegalArgumentException bad) {
                    continue;
                }
                if (dim == null) continue;
                out.add(new Opened(ResourceKey.create(Registries.DIMENSION, dim), BlockPos.of(t.getLong("Pos")),
                        NbtUtils.readBlockState(blocks, t.getCompound("Lower")), NbtUtils.readBlockState(blocks, t.getCompound("Upper")),
                        0, new UUID(0, 0), kind));
            }
            return out;
        }
    }
}
