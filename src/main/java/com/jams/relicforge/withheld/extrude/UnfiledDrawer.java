package com.jams.relicforge.withheld.extrude;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.withheld.ExtrudeRules;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.secret.OffPlan;
import com.jams.relicforge.secret.RecordsCabinetBlock;
import com.jams.relicforge.secret.WorldSecrets;
import com.jams.relicforge.secret.lab.LabRegistry;
import com.jams.relicforge.withheld.IndexCabinetBlock;
import com.jams.relicforge.withheld.VaultDoorBlock;
import com.jams.relicforge.withheld.Vaults;
import com.jams.relicforge.withheld.Withheld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * V8, the Unfiled Drawer (Withheld Index): a filing drawer the size of a room, slid out of the south wall of one Off-Plan
 * floor in the Redacted stratum. Which floor is the seal's lead, its missing-floor Fact ("FLOOR n NOT OPEN": B3n, a
 * boss floor's number moved on one, {@link ExtrudeRules#depth}). Every trip down gets its own copy of a floor, so the
 * drawer is built in each copy of that floor as the trip is drawn ({@link OffPlan#ride} calls {@link #ride}); the Vault
 * is whichever drawer players are at.
 *
 * <p>No guardian: the drawer itself fights. While it's back (each in-game week), anyone inside it is punched at by its
 * walls until they've lived through {@link ExtrudeRules#FIGHT} ticks in there; then it goes still and the cabinet opens.
 * Its runners grind now and then (the tell).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class UnfiledDrawer extends SavedData implements Vaults.Builder {
    public static final UnfiledDrawer INSTANCE = new UnfiledDrawer();
    /** The drawer, in floor-local blocks: from this far east of the floor's base, this wide, this deep out of the wall. */
    static final int WEST = 9, WIDE = 9, DEEP = 5, TALL = 4;
    /** The marker the drawer's fight is kept on (an unseen stand in its back wall), and the ticks lived through so far. */
    public static final String RUNNERS = "relicforge_drawer_runner", LIVED = "relicforge_drawer_lived";

    final Map<Integer, BlockPos> drawers = new HashMap<>();
    int roll;

    static UnfiledDrawer of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(UnfiledDrawer::load, UnfiledDrawer::new, "relicforge_unfiled_drawer");
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Roll", roll);
        ListTag l = new ListTag();
        for (Map.Entry<Integer, BlockPos> e : drawers.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putInt("Slot", e.getKey());
            t.putLong("Door", e.getValue().asLong());
            l.add(t);
        }
        tag.put("Drawers", l);
        return tag;
    }

    static UnfiledDrawer load(CompoundTag tag) {
        UnfiledDrawer d = new UnfiledDrawer();
        d.roll = tag.getInt("Roll");
        for (Tag raw : tag.getList("Drawers", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            d.drawers.put(t.getInt("Slot"), BlockPos.of(t.getLong("Door")));
        }
        return d;
    }

    // --- the builder: built per trip by the Off-Plan lift, not by the framework ----------------------------

    @Nullable
    @Override
    public ServerLevel level(MinecraftServer server, Suite suite) {
        return server.getLevel(OffPlan.level());
    }

    @Nullable
    @Override
    public BlockPos site(MinecraftServer server, Suite suite) {
        return null;
    }

    @Nullable
    @Override
    public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
        return null;
    }

    @Override
    public boolean entry(Level level, BlockPos lower) {
        if (!(level instanceof ServerLevel sl) || level.dimension() != OffPlan.level()) return false;
        return of(sl.getServer()).drawers.containsValue(lower);
    }

    /** The Off-Plan floor the drawer is on this roll, or -1 (its lead isn't a missing floor, or it isn't built). */
    public static int depth(MinecraftServer server) {
        if (!Suite.BUILT.contains(Suite.EXTRUDE)) return -1;
        SecretWeb.Seal seal = Vaults.seal(server, Suite.EXTRUDE);
        if (seal == null) return -1;
        SecretWeb.Fact lead = WorldSecrets.web(server).facts.get(seal.facts()[0]);
        if (lead.kind() != FactKind.MISSING_FLOOR || lead.line().length < 3) return -1;
        return ExtrudeRules.depth(lead.line()[2]);
    }

    /** A trip has drawn {@code slot}'s floor: if it's the drawer's floor, the drawer goes in. */
    public static void ride(ServerLevel level, int slot, OffPlanLevel.Floor f, int[] origin) {
        MinecraftServer server = level.getServer();
        OffPlanLevel.UNFILED = depth(server);
        if (f.boss || f.depth != OffPlanLevel.UNFILED) return;
        UnfiledDrawer d = of(server);
        int r = WorldSecrets.of(server).roll();
        if (d.roll != r) {
            d.roll = r;
            d.drawers.clear();
        }
        if (d.drawers.containsKey(slot)) return;
        BlockPos door = put(level, f, origin);
        d.drawers.put(slot, door);
        d.setDirty();
        Withheld.built(server, Suite.EXTRUDE, new Withheld.Spot(level.dimension().location(), door));
    }

    /** Builds the drawer out of the floor's south wall; returns its door (in the drawer's front, facing north). */
    static BlockPos put(ServerLevel level, OffPlanLevel.Floor f, int[] o) {
        int x0 = o[0] + f.base + WEST, x1 = x0 + WIDE - 1;
        int back = o[1] + f.base + f.size - 1, front = back - DEEP;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = front >> 4; cz <= back >> 4; cz++) level.getChunk(cx, cz);
        BlockState alloy = LabRegistry.ALLOY.get().defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockState face = ModBlocks.RECORDS_CABINET.get().defaultBlockState().setValue(RecordsCabinetBlock.FACING, Direction.NORTH);
        int mid = (x0 + x1) / 2;
        for (int x = x0; x <= x1; x++)
            for (int z = front; z <= back; z++)
                for (int y = 1; y <= TALL; y++) {
                    BlockPos q = new BlockPos(x, y, z);
                    boolean shell = x == x0 || x == x1 || z == back || y == TALL;
                    if (z == front) level.setBlock(q, y == TALL ? alloy : face, Block.UPDATE_CLIENTS);
                    else if (shell) level.setBlock(q, alloy, Block.UPDATE_CLIENTS);
                    else level.setBlock(q, y == 1 ? Blocks.WHITE_CARPET.defaultBlockState() : air, Block.UPDATE_CLIENTS);
                }
        // Its handle: a bar of iron across the front over the door.
        level.setBlock(new BlockPos(mid - 1, 3, front - 1), Blocks.IRON_BARS.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(new BlockPos(mid + 1, 3, front - 1), Blocks.IRON_BARS.defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockPos door = new BlockPos(mid, 1, front);
        VaultDoorBlock.place(level, door, Direction.NORTH, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        level.setBlock(new BlockPos(mid, 1, back - 1), ModBlocks.INDEX_CABINET.get().defaultBlockState().setValue(IndexCabinetBlock.FACING, Direction.NORTH),
                Block.UPDATE_CLIENTS);
        return door.immutable();
    }

    /** The drawer's inside, from its door. */
    static AABB inside(BlockPos door) {
        int half = WIDE / 2 - 1;
        return new AABB(door.getX() - half, 1, door.getZ() + 1, door.getX() + half + 1, TALL, door.getZ() + DEEP);
    }

    // --- the fight: the drawer's own walls ------------------------------------------------------------------

    @Nullable
    @Override
    public Entity guardian(ServerLevel level, BlockPos door, Suite suite) {
        ArmorStand s = EntityType.ARMOR_STAND.create(level);
        if (s == null) return null;
        BlockPos at = new BlockPos(door.getX(), 2, door.getZ() + DEEP);
        s.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        s.setInvisible(true);
        s.setInvulnerable(true);
        s.setNoGravity(true);
        s.setSilent(true);
        s.getPersistentData().putLong(RUNNERS, door.asLong());
        level.addFreshEntity(s);
        RelicSounds.play(level, door.getX(), door.getY(), door.getZ(), SoundEvents.PISTON_CONTRACT, SoundSource.HOSTILE, 1.5f, 0.4f);
        return s;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Suite.BUILT.contains(Suite.EXTRUDE)) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 200 == 7) OffPlanLevel.UNFILED = depth(server);
        ServerLevel level = server.getLevel(OffPlan.level());
        if (level == null || level.players().isEmpty() || WorldSecrets.off(server)) return;
        UnfiledDrawer d = of(server);
        if (d.drawers.isEmpty()) return;
        // The Vault is the drawer players are at.
        if (server.getTickCount() % 40 == 13) {
            Withheld.Spot v = Withheld.vault(server, Suite.EXTRUDE);
            for (BlockPos door : d.drawers.values()) {
                boolean near = false;
                for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.distanceToSqr(Vec3.atCenterOf(door)) < 64 * 64) near = true;
                if (near && (v == null || !v.pos().equals(door))) {
                    Withheld.built(server, Suite.EXTRUDE, new Withheld.Spot(level.dimension().location(), door));
                    break;
                }
            }
        }
        if (server.getTickCount() % ExtrudeRules.BEAT != 0) return;
        for (ArmorStand s : level.getEntitiesOfClass(ArmorStand.class, everywhere(level), e -> e.getPersistentData().contains(RUNNERS))) {
            BlockPos door = BlockPos.of(s.getPersistentData().getLong(RUNNERS));
            AABB in = inside(door);
            boolean any = false;
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.isCreative() || !in.contains(p.position())) continue;
                any = true;
                punch(level, door, p);
            }
            if (!any) continue;
            int lived = s.getPersistentData().getInt(LIVED) + ExtrudeRules.BEAT;
            s.getPersistentData().putInt(LIVED, lived);
            if (lived >= ExtrudeRules.FIGHT) {
                Withheld.guardianFell(server, Suite.EXTRUDE);
                RelicSounds.play(level, door.getX(), door.getY(), door.getZ(), com.jams.relicforge.secret.BuildingSounds.HUM_BACK, SoundSource.HOSTILE, 1f, 0.6f);
                RelicSounds.play(level, door.getX(), door.getY(), door.getZ(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.HOSTILE, 1.5f, 0.4f);
                s.discard();
            }
        }
    }

    /** Where in the Off-Plan dimension a drawer's marker can be (round the players there). */
    static AABB everywhere(ServerLevel level) {
        AABB box = null;
        for (ServerPlayer p : level.players()) {
            AABB b = p.getBoundingBox().inflate(48);
            box = box == null ? b : box.minmax(b);
        }
        return box == null ? new AABB(0, 0, 0, 0, 0, 0) : box;
    }

    /** One of the drawer's walls punches at {@code p}: straight into them if they're against it, else a block juts out at them. */
    public static void punch(ServerLevel level, BlockPos door, ServerPlayer p) {
        Direction[] sides = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        Direction d = sides[level.random.nextInt(4)];
        BlockPos c = p.blockPosition();
        BlockPos wall = c;
        int r = 0;
        while (r < WIDE && !ExtrudeFx.solid(level, wall.relative(d))) { wall = wall.relative(d); r++; }
        BlockPos into = wall;
        wall = wall.relative(d);
        Vec3 away = Vec3.atLowerCornerOf(d.getOpposite().getNormal());
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 1.2f, 0.6f);
        if (r == 0) {
            p.push(away.x * 0.9, 0.2, away.z * 0.9);
            p.hurtMarked = true;
            p.hurt(level.damageSources().cramming(), 5);
            return;
        }
        if (ExtrudeFx.punchOut(null, level, wall, into) && into.distSqr(c) <= 2) {
            p.push(away.x * 0.6, 0.1, away.z * 0.6);
            p.hurtMarked = true;
            p.hurt(level.damageSources().cramming(), 3);
        }
    }

    @SubscribeEvent
    public static void onStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        OffPlanLevel.UNFILED = -1;
    }

    /** The tell: now and then its runners grind, a drawer being pulled that nobody's pulling. */
    @Override
    public void tell(ServerLevel level, BlockPos door, Suite suite) {
        if (level.getGameTime() / 20 % 8 != 0) return;
        RelicSounds.play(level, door.getX() + 0.5, door.getY() + 1, door.getZ() + 2.5, SoundEvents.GRINDSTONE_USE, SoundSource.AMBIENT, 0.8f, 0.4f);
        RelicSounds.play(level, door.getX() + 0.5, door.getY() + 1, door.getZ() + 2.5, SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.AMBIENT, 0.6f, 0.5f);
    }
}
