package com.jams.relicforge.artifact.utility;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.OfficeDoorBlock;
import com.jams.relicforge.backrooms.Slipstream;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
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
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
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
 * stops. While open it can't be broken or blown up. Opening a door outside counts as breaking it, and a door standing
 * up out there as placing one (claims and spawn protection say no; then you come out without a door).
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

    /** A door the key opened or stood up: both halves as they were, until when, who turned it, and the door it's paired with. */
    private static final class Opened {
        final ResourceKey<Level> dim;
        final BlockPos lower;
        final BlockState wasLower, wasUpper;
        final UUID holder;
        final Kind kind;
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

    /** Turns the key in the door at {@code pos}: true (and a charge spent by the caller) if it opened. */
    public static InteractionResult use(ServerPlayer player, ServerLevel level, BlockPos pos, int seconds) {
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
            level.setBlock(lower, lo.setValue(OfficeDoorBlock.EXIT, true), Block.UPDATE_CLIENTS);
            level.setBlock(lower.above(), up.setValue(OfficeDoorBlock.EXIT, true), Block.UPDATE_CLIENTS);
            OPEN.add(new Opened(level.dimension(), lower, lo, up, level.getGameTime() + seconds * 20L, player.getUUID(), Kind.OUT));
            player.displayClientMessage(Component.translatable("message.relicforge.staff_key.home"), true);
        } else {
            if (!state.is(BlockTags.WOODEN_DOORS) || !(state.getBlock() instanceof DoorBlock)) {
                player.displayClientMessage(Component.translatable("message.relicforge.staff_key.not_a_door"), true);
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
            OPEN.add(new Opened(level.dimension(), lower, lo, up, level.getGameTime() + seconds * 20L, player.getUUID(), Kind.INWARD));
            player.displayClientMessage(Component.translatable("message.relicforge.staff_key.opened"), true);
        }
        level.playSound(null, pos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.9f, 0.7f);
        level.playSound(null, pos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.7f, 1.6f); // the hum of the lights
        return InteractionResult.SUCCESS;
    }

    /**
     * Going through a door the key made. Onto the Lobby: the holder lands as anyone noclipping in would; everyone after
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
        MinecraftServer server = level.getServer();
        // Next tick: leaving mid-click would send this door's block updates to the dimension you arrive in.
        Runnable go = switch (door.kind) {
            case INWARD -> () -> {
                ServerPlayer holder = server.getPlayerList().getPlayer(door.holder);
                if (!Backrooms.drop(p, Backrooms.Cause.SEEPAGE)) return;
                if (holder != null && holder != p && Backrooms.inside(holder.level()) && holder.level() == p.level()) {
                    p.teleportTo(holder.getX(), holder.getY(), holder.getZ());
                }
            };
            case OUT -> () -> out(p, level, door);
            case BACK -> () -> back(p, level, door);
        };
        server.tell(new net.minecraft.server.TickTask(server.getTickCount() + 1, go));
    }

    /** Out of the Backrooms through a door the key opened: to its pair, or along the slipstream (standing up the pair). */
    private static void out(ServerPlayer p, ServerLevel level, Opened door) {
        if (p.level() != level || !OPEN.contains(door)) return;
        level.playSound(null, door.lower, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.8f, 0.8f);
        com.jams.relicforge.blight.LedgerErrands.escaped(p); // rf234
        Opened pair = door.link != null && OPEN.contains(door.link) ? door.link : null;
        ServerLevel there = pair == null ? null : p.server.getLevel(pair.dim);
        Vec3 at = there == null ? null : pair.front(there);
        float yaw = 0;
        if (at != null) {
            yaw = there.getBlockState(pair.lower).getValue(OfficeDoorBlock.FACING).toYRot();
        } else {
            BlockState office = ModBlocks.OFFICE_DOOR.get().defaultBlockState();
            Slipstream.Landing land = Slipstream.land(p, (l, pos) -> Casters.mayEdit(l, p, pos, office));
            if (land == null) {
                // Nowhere safe out there: the door leads back where you went in, as any exit would.
                p.displayClientMessage(Component.translatable("message.relicforge.backrooms.exit"), true);
                DimensionTravel.returnHome(p);
                return;
            }
            there = land.level();
            at = land.stand();
            yaw = land.yaw();
            long until = level.getGameTime() + PAIR_SECONDS * 20L;
            door.until = Math.max(door.until, until);
            if (land.door() != null) {
                BlockPos lower = land.door();
                BlockState lo = there.getBlockState(lower), up = there.getBlockState(lower.above());
                BlockState stood = office.setValue(OfficeDoorBlock.FACING, land.doorFacing()).setValue(OfficeDoorBlock.PASSAGE, true)
                        .setValue(OfficeDoorBlock.PATTERN, level.getBlockState(door.lower).getValue(OfficeDoorBlock.PATTERN));
                there.setBlock(lower, stood.setValue(OfficeDoorBlock.HALF, DoubleBlockHalf.LOWER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                there.setBlock(lower.above(), stood.setValue(OfficeDoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                Opened made = new Opened(there.dimension(), lower, lo, up, until, door.holder, Kind.BACK);
                made.link = door;
                door.link = made;
                OPEN.add(made);
            }
        }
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
        if (event.phase != TickEvent.Phase.END || OPEN.isEmpty()) return;
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        for (Iterator<Opened> it = OPEN.iterator(); it.hasNext(); ) {
            Opened o = it.next();
            ServerLevel level = server.getLevel(o.dim);
            if (level == null) {
                it.remove();
                continue;
            }
            // A flicker in the doorway while it stands open.
            // A flicker in the doorway while it stands open; in its last seconds it thins to smoke.
            long left = o.until - level.getGameTime();
            if (now % 10 == 0) {
                BlockPos at = o.lower.above();
                boolean fading = left < FADE_SECONDS * 20L;
                level.sendParticles(fading ? ParticleTypes.SMOKE : ParticleTypes.WAX_OFF, at.getX() + 0.5, at.getY() + 0.6, at.getZ() + 0.5,
                        fading ? 4 : 2, 0.35, 0.6, 0.35, 0);
            }
            if (left > 0) continue;
            close(level, o);
            it.remove();
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Opened o : OPEN) {
            ServerLevel level = event.getServer().getLevel(o.dim);
            if (level != null) close(level, o);
        }
        OPEN.clear();
    }

    /** Puts a door back, if it's still the one the key made. */
    private static void close(ServerLevel level, Opened o) {
        BlockState lo = level.getBlockState(o.lower), up = level.getBlockState(o.lower.above());
        if (!lo.is(ModBlocks.OFFICE_DOOR.get()) || !up.is(ModBlocks.OFFICE_DOOR.get())) return;
        if (o.kind != Kind.OUT) {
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
    }
}
