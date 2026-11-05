package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsFurnitureBlock;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.HotelFurnitureBlock;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.secret.ActRules;
import com.jams.relicforge.core.secret.Echo;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerSleepInBedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The tactile pass in game ({@link ActRules}): Facts answered by doing what they say, out in the world. A right act is
 * met by one heavy, far-off clunk only its doer hears (the building noticed); its seal's lamps light wherever its site is,
 * and the last one opens the seal where the act was done. A wrong act is just a bell rung, a door opened.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Acts {
    private Acts() {}

    /** One player's acts in progress: bell strikes, knocks, crouching still, and the rite verbs done lately. */
    private static final class Doing {
        final List<Long> rings = new ArrayList<>(), knocks = new ArrayList<>();
        String ringLevel, knockLevel;
        int knockFacing, knockTime;
        BlockPos knockAt, ringAt;
        Vec3 stillAt;
        int still;
        final Map<Word, int[]> rite = new EnumMap<>(Word.class);   // verb -> {count, first tick}
        String riteLevel;
        long wakeAt = -1;   // lain in a Backrooms bed: got up at this game tick
    }

    private static final Map<UUID, Doing> DOING = new HashMap<>();

    static Doing doing(ServerPlayer p) {
        return DOING.computeIfAbsent(p.getUUID(), k -> new Doing());
    }

    /** The Backrooms level id {@code level} is, or null. */
    @Nullable
    static String levelId(Level level) {
        if (Sampler.is(level)) return Word.LEVEL_IDS[0];   // the Sampler (rf675) reads as the Lobby, its samples say LOBBY
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        return d == null ? null : d.id();
    }

    static boolean live(MinecraftServer server) {
        return !WorldSecrets.off(server);
    }

    /** Whether acts count for {@code p}: the secrets are on, or they're in the Sampler. */
    static boolean live(ServerPlayer p) {
        return Sampler.is(p.level()) || live(p.server);
    }

    /** The Facts an act of {@code p}'s might answer: the Sampler's own samples in there, the world's elsewhere. */
    static List<SecretWeb.Fact> waiting(ServerPlayer p, FactKind kind) {
        return Sampler.is(p.level()) ? Sampler.waiting(p.server, kind) : waiting(p.server, kind);
    }

    static List<SecretWeb.Fact> waiting(MinecraftServer server, FactKind kind) {
        return ActRules.waiting(WorldSecrets.web(server), kind, WorldSecrets.answered(server), WorldSecrets.openSeals(server));
    }

    /** {@code p} did what Fact {@code f} says, at {@code at}: it's answered; the last of its seal's opens it there. */
    static void answer(ServerPlayer p, SecretWeb.Fact f, BlockPos at, Echo.Kind kind, int[] values) {
        if (f.id() < 0) {   // a Sampler sample
            Sampler.solve(p, f.id(), at);
            return;
        }
        MinecraftServer server = p.server;
        if (WorldSecrets.answered(server).contains(f.id())) return;
        WorldSecrets.answer(server, f.id());
        com.jams.relicforge.journey.Journeys.touch(p, "seal_answer");
        Casebook.answered(p, WorldSecrets.web(server), f);   // final review 3
        Echoes.act(p, f.seal(), kind, values);
        p.playNotifySound(com.jams.relicforge.secret.BuildingSounds.LATCH, SoundSource.AMBIENT, 0.5f, 0.4f);
        SecretWeb.Seal seal = WorldSecrets.web(server).seals.get(f.seal());
        if (SealRules.complete(seal, WorldSecrets.answered(server))) Seals.open(server, seal, p.serverLevel(), at);
    }

    // --- bells, doors, beds, fire --------------------------------------------------------------------

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !live(p)) return;
        BlockState s = p.level().getBlockState(event.getPos());
        String level = levelId(p.level());
        Doing d = doing(p);
        long now = p.level().getGameTime();
        if (s.getBlock() instanceof BellBlock || s.is(ModBlocks.HOUSE_BELL.get())) {
            if (!d.rings.isEmpty() && now - d.rings.get(d.rings.size() - 1) < 3) return;   // one strike per press
            if (level == null || !level.equals(d.ringLevel)) d.rings.clear();
            d.ringLevel = level;
            d.ringAt = event.getPos().immutable();
            d.rings.add(now);
            rite(p, Word.RING, level, event.getPos());
        } else if (s.getBlock() instanceof DoorBlock || s.getBlock() instanceof TrapDoorBlock || s.getBlock() instanceof FenceGateBlock
                || s.getBlock() instanceof ChestBlock || s.getBlock() instanceof BarrelBlock) {
            rite(p, Word.OPEN, level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onKnock(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || !live(p)) return;
        String level = levelId(p.level());
        if (level == null) return;
        BlockState s = p.level().getBlockState(event.getPos());
        if (!s.isSolidRender(p.level(), event.getPos())) return;
        Doing d = doing(p);
        long now = p.level().getGameTime();
        if (!d.knocks.isEmpty() && now - d.knocks.get(d.knocks.size() - 1) < 3) return;
        if (!level.equals(d.knockLevel)) d.knocks.clear();
        d.knockLevel = level;
        d.knockAt = event.getPos().immutable();
        d.knockFacing = p.getDirection().get2DDataValue() == 2 ? 0 : p.getDirection() == Direction.EAST ? 1 : p.getDirection() == Direction.SOUTH ? 2 : 3;
        d.knockTime = WorldSecrets.houseHour(p.server);
        d.knocks.add(now);
    }

    @SubscribeEvent
    public static void onSleep(PlayerSleepInBedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        BlockState bed = p.level().getBlockState(event.getPos());
        if (bed.hasProperty(BedBlock.FACING)) slept(p, event.getPos(), bed.getValue(BedBlock.FACING));
    }

    /**
     * A bed in a Backrooms level (rf674). The levels' bed_works is false, so a placed bed would blow up before any
     * sleep event fired, and a hotel bed is furniture: neither could ever be a sleep spot. Here either one is lain
     * in for a few breaths instead (no spawn set, no blast, nobody asked), and that lying down is the act.
     * Low priority: the nap advancement and the Annex/pocket bed rules see the press first.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onBackroomsBed(PlayerInteractEvent.RightClickBlock event) {
        Level world = event.getLevel();
        if (!BackroomsLevels.is(world) && !Sampler.is(world)) return;
        BlockPos pos = event.getPos();
        BlockState s = world.getBlockState(pos);
        Direction head;
        BlockPos at = pos;
        if (s.getBlock() instanceof BedBlock) {
            if (world.dimensionType().bedWorks()) return;
            head = s.getValue(BedBlock.FACING);
            if (s.getValue(BedBlock.PART) == BedPart.FOOT) at = pos.relative(head);
        } else if (s.getBlock() instanceof HotelFurnitureBlock && HotelFurnitureBlock.bed(s)) {
            head = HotelFurnitureBlock.head(s);
            if (BackroomsFurnitureBlock.piece(s) >= Tile.FURN_BED_FOOT_L) at = pos.relative(head);
        } else return;
        event.setCanceled(true);   // both sides: no blast, no item used on it
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isSleeping() || p.isSpectator() || p.isShiftKeyDown()) return;
        if (!world.getBlockState(at).isBed(world, at, p)) at = pos;   // half a bed: lie on what's there
        p.startSleeping(at);
        doing(p).wakeAt = p.level().getGameTime() + LIE_DOWN;
        slept(p, at, head);
    }

    /** How long a Backrooms bed is lain in before the player gets up again (they can get up sooner). */
    static final int LIE_DOWN = 60;

    /** {@code p} lay down in a bed at {@code pos} whose head points {@code head}: sleep spots and SLEEP rites. */
    static void slept(ServerPlayer p, BlockPos pos, Direction head) {
        if (!live(p)) return;
        String level = levelId(p.level());
        if (level == null) return;
        int time = WorldSecrets.houseHour(p.server);
        int facing = dir(head);
        for (SecretWeb.Fact f : waiting(p, FactKind.SLEEP_SPOT))
            if (ActRules.sleep(f.line(), level, facing, time)) answer(p, f, pos, Echo.Kind.PANEL, new int[0]);
        rite(p, Word.SLEEP, level, pos);
    }

    /** A thrown thing burning up: a BURN rite for whoever threw it. */
    @SubscribeEvent
    public static void onBurn(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof ItemEntity ie) || ie.level().isClientSide || ie.getRemovalReason() != Entity.RemovalReason.KILLED) return;
        if (!ie.isOnFire() && !ie.isInLava()) return;
        if (!(ie.getOwner() instanceof ServerPlayer p) || !live(p)) return;
        rite(p, Word.BURN, levelId(ie.level()), ie.blockPosition());
    }

    static int dir(Direction d) {
        return switch (d) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            default -> 3;
        };
    }

    /** One more of {@code verb} done in {@code level}: any rite it completes is answered. */
    static void rite(ServerPlayer p, Word verb, @Nullable String level, BlockPos at) {
        if (level == null) return;
        Doing d = doing(p);
        long now = p.level().getGameTime();
        if (!level.equals(d.riteLevel)) d.rite.clear();
        d.riteLevel = level;
        int[] c = d.rite.get(verb);
        if (c == null || now - c[1] > ActRules.RITE_WINDOW) d.rite.put(verb, c = new int[] {0, (int) now});
        c[0]++;
        for (SecretWeb.Fact f : waiting(p, FactKind.RITE))
            if (ActRules.riteVerb(f.line()) == verb && ActRules.rite(f.line(), verb, level, c[0])) answer(p, f, at, Echo.Kind.PANEL, new int[0]);
    }

    // --- patterns ending, crouching still ------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || DOING.isEmpty()) return;
        MinecraftServer server = event.getServer();
        var it = DOING.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) {
                it.remove();
                continue;
            }
            Doing d = e.getValue();
            long now = p.level().getGameTime();
            if (!d.rings.isEmpty() && now - d.rings.get(d.rings.size() - 1) >= SealRules.PATTERN_END) {
                int[] groups = SealRules.group(d.rings);
                d.rings.clear();
                for (SecretWeb.Fact f : waiting(p, FactKind.BELL_SEQUENCE))
                    if (d.ringLevel != null && ActRules.bell(f.line(), d.ringLevel, groups)) answer(p, f, d.ringAt, Echo.Kind.KNOCK, groups);
            }
            if (!d.knocks.isEmpty() && now - d.knocks.get(d.knocks.size() - 1) >= SealRules.PATTERN_END) {
                int n = d.knocks.size();
                d.knocks.clear();
                for (SecretWeb.Fact f : waiting(p, FactKind.THIN_WALL))
                    if (ActRules.thinWall(f.line(), d.knockLevel, d.knockFacing, d.knockTime, n)) answer(p, f, d.knockAt, Echo.Kind.KNOCK, new int[] {n});
                for (int i = 0; i < n; i++) rite(p, Word.KNOCK, d.knockLevel, d.knockAt);
            }
            if (d.wakeAt >= 0 && now >= d.wakeAt) {
                d.wakeAt = -1;
                if (p.isSleeping()) p.stopSleepInBed(true, false);
            }
            if (server.getTickCount() % 20 == 0) still(p, d);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer p && p.isShiftKeyDown() && p.tickCount % 20 == 0
                && live(p)) doing(p);   // crouching players are looked at once a second (onServerTick)
    }

    /** Once a second: crouching still counts up; the moment it ends (or reaches {@link ActRules#STILL}) is an act. */
    static void still(ServerPlayer p, Doing d) {
        boolean crouched = p.isShiftKeyDown() && p.onGround();
        if (crouched && (d.stillAt == null || d.stillAt.distanceToSqr(p.position()) < 0.04)) {
            if (d.stillAt == null) d.stillAt = p.position();
            d.still++;
            if (d.still == ActRules.STILL) stillMoment(p);
            return;
        }
        if (d.still > 0) stood(p, d.still);
        d.still = 0;
        d.stillAt = crouched ? p.position() : null;
    }

    /** Crouched still for a few seconds: at a spot, or by a door at an hour. */
    static void stillMoment(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        if (level.dimension() == Level.OVERWORLD || Sampler.is(level)) {
            BlockPos spawn = Sampler.is(level) ? Sampler.ORIGIN : level.getSharedSpawnPos();
            for (SecretWeb.Fact f : waiting(p, FactKind.PLACE))
                if (ActRules.atPlace(f.line(), p.getBlockX() - spawn.getX(), p.getBlockZ() - spawn.getZ())) answer(p, f, p.blockPosition(), Echo.Kind.PANEL, new int[0]);
        }
        // The Withheld Index: a Vault's way, crouched at in its own dimension, from that dimension's anchor.
        for (SecretWeb.Fact f : waiting(p, FactKind.WAY)) {
            com.jams.relicforge.core.withheld.Suite v = com.jams.relicforge.withheld.Vaults.suite(WorldSecrets.web(p.server), f);
            if (v == null || com.jams.relicforge.withheld.Vaults.home(p.server, v) != level) continue;
            BlockPos a = com.jams.relicforge.withheld.Vaults.anchor(level);
            if (com.jams.relicforge.core.secret.ActRules.atWay(f.line(), p.getBlockX() - a.getX(), p.getBlockZ() - a.getZ()))
                answer(p, f, p.blockPosition(), Echo.Kind.PANEL, new int[0]);
        }
        String id = levelId(level);
        if (id == null || !byDoor(level, p.blockPosition())) return;
        int time = WorldSecrets.houseHour(level.getServer());
        for (SecretWeb.Fact f : waiting(p, FactKind.HOUR))
            if (ActRules.hour(f.line(), id, time)) answer(p, f, p.blockPosition(), Echo.Kind.PANEL, new int[0]);
    }

    /** Stood up after crouching still {@code seconds}: a wait, and WAIT rites (one a ten seconds). */
    static void stood(ServerPlayer p, int seconds) {
        String id = levelId(p.level());
        if (id == null) return;
        for (SecretWeb.Fact f : waiting(p, FactKind.WAIT_TIME))
            if (ActRules.waited(f.line(), id, seconds)) answer(p, f, p.blockPosition(), Echo.Kind.PANEL, new int[] {seconds});
        for (int i = 0; i < seconds / 10; i++) rite(p, Word.WAIT, id, p.blockPosition());
    }

    /** A door (or a lift's doors) within three blocks. */
    static boolean byDoor(ServerLevel level, BlockPos at) {
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-3, -1, -3), at.offset(3, 2, 3))) {
            BlockState s = level.getBlockState(q);
            if (s.getBlock() instanceof DoorBlock || s.getBlock() instanceof StaffLiftBlock) return true;
        }
        return false;
    }

    // --- told by other systems -----------------------------------------------------------------------

    /** A Department Head of {@code level} landed the room move at {@code move} (name order): its tell, for those in its room. */
    static void headLanded(com.jams.relicforge.entity.DepartmentHead head, String level, int move, int moves) {
        if (!(head.level() instanceof ServerLevel sl) || !live(sl.getServer())) return;
        for (SecretWeb.Fact f : waiting(sl.getServer(), FactKind.HEAD_TELL)) {
            if (!ActRules.headTell(f.line(), level, move, moves)) continue;
            for (ServerPlayer p : sl.players())
                if (!p.isSpectator() && head.inRoom(p, 0)) {
                    answer(p, f, head.blockPosition(), Echo.Kind.PANEL, new int[] {move});
                    break;
                }
        }
    }

    /**
     * {@code p} keyed {@code glyphs} on a lift's call plate at {@code at} (audit Q6 A): a lift call in this level, called in
     * that order, is answered. The lift itself never comes; a far-off chime is all.
     */
    static void called(ServerPlayer p, BlockPos at, int[] glyphs) {
        p.serverLevel().playSound(null, at, com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.BLOCKS, 0.5f, 0.7f);
        if (!live(p)) return;
        String level = levelId(p.level());
        if (level == null) return;
        var script = WorldSecrets.web(p.server).script;
        int[] words = new int[glyphs.length];
        for (int i = 0; i < glyphs.length; i++) {
            Word w = script.word(glyphs[i]);
            words[i] = w == null ? -1 : w.ordinal();
        }
        for (SecretWeb.Fact f : waiting(p, FactKind.LIFT_CALL))
            if (ActRules.liftCall(f.line(), level, words)) answer(p, f, at, Echo.Kind.PANEL, new int[0]);
    }

    /** {@code p} forged an artifact from {@code clutch}: an alloy word whose two materials are in it is answered. */
    static void alloyed(ServerPlayer p, Set<String> clutch, BlockPos at) {
        if (!live(p)) return;
        List<String> ids = new ArrayList<>();
        for (var m : com.jams.relicforge.RelicContent.artifacts().materials()) ids.add(m.id());
        for (SecretWeb.Fact f : waiting(p, FactKind.ALLOY_WORD)) {
            List<String> pair = com.jams.relicforge.core.secret.DeepRules.picks(new int[] {f.line()[0], f.line()[1]}, ids);
            if (pair.size() == 2 && clutch.containsAll(pair)) answer(p, f, at, Echo.Kind.PANEL, new int[0]);
        }
    }

    /** {@code p} sealed a brew of {@code reagents}: a brew order made in its order is answered. */
    static void brewed(ServerPlayer p, List<String> reagents, BlockPos at) {
        if (!live(p)) return;
        List<String> ids = new ArrayList<>();
        for (var r : com.jams.relicforge.RelicContent.reagents().all()) ids.add(r.id());
        for (SecretWeb.Fact f : waiting(p, FactKind.BREW_ORDER)) {
            List<String> want = com.jams.relicforge.core.secret.DeepRules.picks(new int[] {f.line()[0], f.line()[1], f.line()[2]}, ids);
            if (com.jams.relicforge.core.secret.DeepRules.inOrder(reagents, want)) answer(p, f, at, Echo.Kind.PANEL, new int[0]);
        }
    }
}
