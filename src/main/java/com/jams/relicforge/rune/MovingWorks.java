package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.MovingRules;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.TransitPacket;
import com.jams.relicforge.network.WorksFxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Machines that work while they ride a Create contraption (Create integration, layer 3 step C; {@link MovingRules}). The
 * carvings a contraption carries ({@link CarvingMoves}) sleep, except a Bore, a Reaper and a Gather: once a cycle each
 * works the world where it now is, paid from the Mana in Cisterns carried on the same contraption. A Bore digs its hole
 * and the layers under it, a Reaper reaps and replants the plots over its field, a Gather takes loose items into the
 * contraption's storage. What a Bore or Reaper can't put in storage waits in its own output buffer, for when it lands.
 * Every block still goes through the claim check, as a standing machine's does.
 *
 * <p>What a machine needs to work while it moves is marked on its face's tag when it's lifted ({@link #mark}): what it
 * does, and its shape's cells as offsets from its block, since a moving machine can't look its frame over.
 */
public final class MovingWorks {
    private MovingWorks() {}

    private static final String DOES = "RfDoes", CELLS = "RfCells", TIER = "RfTier", SIZE = "RfSize", PROGRESS = "RfProgress";
    private static final String BORE = "bore", REAPER = "reaper", GATHER = "gather", CISTERN = "cistern";

    /** Where the contraption is now: its own blocks' space turned into the world's, and its storage. */
    public interface Placement {
        /** A point in the contraption's own block space, in the world. */
        Vec3 global(Vec3 local);

        /** A direction in the contraption's own space, turned as the contraption is. */
        Vec3 turn(Vec3 dir);

        /** Everything the contraption carries items in (Create's mounted chests and vaults), or null. */
        IItemHandler storage();
    }

    /** Marks a lifted face with what it does while moving, if it's one that can (called by {@link CarvingMoves#lift}). */
    static void mark(CompoundTag t, Inscription ins, BlockPos pos) {
        Works.Role role = ins.worksRole();
        if (role == Works.Role.GATHER) {
            t.putString(DOES, GATHER);
            return;
        }
        if (role != Works.Role.MODULE || ins.module == null || ins.module.shape == null || !ins.module.shape.ok()) return;
        ModuleKind kind = ins.module.shape.kind();
        if (kind == ModuleKind.CISTERN) {
            t.putString(DOES, CISTERN);
            return;
        }
        if (!MovingRules.works(kind)) return;
        t.putString(DOES, kind == ModuleKind.BORE ? BORE : REAPER);
        List<Integer> cells = new ArrayList<>();
        for (Cell c : ins.module.shape.space()) {
            cells.add(c.x() - pos.getX());
            cells.add(c.y() - pos.getY());
            cells.add(c.z() - pos.getZ());
        }
        t.putIntArray(CELLS, cells);
        t.putInt(TIER, ins.module.shape.tier());
        t.putInt(SIZE, ins.module.shape.size());
    }

    /** One face that does something while moving, loaded off its tag for this cycle. */
    private record Live(ListTag list, int index, CompoundTag tag, BlockPos local, Direction face, Inscription ins, String does) {
        void save() {
            CompoundTag fresh = ins.save();
            for (String key : new String[] {"RfFace", DOES, CELLS, TIER, SIZE}) if (tag.contains(key)) fresh.put(key, tag.get(key).copy());
            // A module with empty buffers isn't saved with its inscription, so its time to the next block rides here.
            if (ins.module != null && ins.module.progress > 0) fresh.putDouble(PROGRESS, ins.module.progress);
            list.set(index, fresh);
        }
    }

    /** One cycle of every working machine a contraption carries (its carvings by their block in its own space). */
    public static void cycle(ServerLevel level, Map<BlockPos, ListTag> carried, Placement at) {
        List<Live> machines = new ArrayList<>(), cisterns = new ArrayList<>();
        carried.forEach((local, list) -> {
            for (int i = 0; i < list.size(); i++) {
                if (!(list.get(i) instanceof CompoundTag t) || !t.contains(DOES)) continue;
                Direction face = Direction.byName(t.getString("RfFace"));
                if (face == null) continue;
                Inscription ins = Inscription.load(t);
                if (ins.module == null) ins.module = new ModuleState();
                ins.module.progress = Math.max(ins.module.progress, t.getDouble(PROGRESS));
                Live live = new Live(list, i, t, local, face, ins, t.getString(DOES));
                (CISTERN.equals(live.does) ? cisterns : machines).add(live);
            }
        });
        if (machines.isEmpty() || cisterns.isEmpty()) return;
        double[] mana = new double[cisterns.size()];
        for (int i = 0; i < mana.length; i++) mana[i] = cisterns.get(i).ins.charge;
        double before = MovingRules.held(mana);
        boolean any = false;
        for (Live m : machines) {
            if (MovingRules.held(mana) <= 0) break;
            boolean worked = switch (m.does) {
                case BORE -> bore(level, m, at, mana);
                case REAPER -> reaper(level, m, at, mana);
                case GATHER -> gather(level, m, at, mana);
                default -> false;
            };
            // A Bore or Reaper keeps the time it banked toward its next block, worked or not.
            if (worked || !GATHER.equals(m.does)) m.save();
            any |= worked;
        }
        if (!any && MovingRules.held(mana) == before) return;
        for (int i = 0; i < mana.length; i++) {
            Live c = cisterns.get(i);
            if (c.ins.charge == mana[i]) continue;
            c.ins.charge = mana[i];
            c.save();
        }
    }

    // --- Bore and Reaper ------------------------------------------------------------------------------

    /** Where one of a machine's cells is now, {@code up} blocks along the contraption's own up. */
    private static BlockPos at(Placement at, Live m, int[] cells, int i, int up) {
        Vec3 local = new Vec3(m.local.getX() + cells[i] + 0.5, m.local.getY() + cells[i + 1] + up + 0.5, m.local.getZ() + cells[i + 2] + 0.5);
        return BlockPos.containing(at.global(local));
    }

    private static boolean bore(ServerLevel level, Live m, Placement at, double[] mana) {
        ModuleState s = m.ins.module;
        int[] cells = m.tag.getIntArray(CELLS);
        if (s == null || cells.length < 3) return false;
        int tier = m.tag.getInt(TIER);
        double rate = WorksRules.rate(ModuleKind.BORE, m.tag.getInt(SIZE), tier);
        s.progress = Math.min(s.progress + rate, Math.max(1, rate));
        double cost = WorksRules.manaPerItem(ModuleKind.BORE);
        ItemStack pick = WorksField.pick(tier);
        IItemHandler storage = at.storage();
        int dug = 0;
        BlockPos last = null;
        ItemStack shown = ItemStack.EMPTY;
        for (int i = 0; i + 2 < cells.length && s.progress >= 1; i += 3) {
            for (int k = 0; k < MovingRules.BORE_REACH && s.progress >= 1; k++) {
                BlockPos p = at(at, m, cells, i, -k);
                if (!level.isLoaded(p)) continue;
                BlockState st = level.getBlockState(p);
                if (!WorksField.diggable(st) || st.is(Blocks.BEDROCK) || st.getDestroySpeed(level, p) < 0 || level.getBlockEntity(p) != null) continue;
                if (st.requiresCorrectToolForDrops() && !pick.isCorrectToolForDrops(st)) continue;
                if (s.roomOut() <= 0 || !Machines.allowed(level, m.ins.owner, p, null)) continue;
                if (!MovingRules.pay(mana, cost)) return dug > 0;
                List<ItemStack> drops = Block.getDrops(st, level, p, null, null, pick);
                level.levelEvent(2001, p, Block.getId(st));
                level.removeBlock(p, false);
                InscriptionService.lose(level, p);
                store(storage, s, drops);
                s.progress -= 1;
                dug++;
                last = p;
                shown = drops.isEmpty() ? new ItemStack(st.getBlock()) : drops.get(0);
            }
        }
        if (dug > 0) fx(level, m, at, ModuleKind.BORE, shown, last, dug);
        return dug > 0;
    }

    private static boolean reaper(ServerLevel level, Live m, Placement at, double[] mana) {
        ModuleState s = m.ins.module;
        int[] cells = m.tag.getIntArray(CELLS);
        if (s == null || cells.length < 3) return false;
        double rate = WorksRules.rate(ModuleKind.REAPER, m.tag.getInt(SIZE), m.tag.getInt(TIER));
        s.progress = Math.min(s.progress + rate, Math.max(1, rate));
        double cost = WorksRules.manaPerItem(ModuleKind.REAPER);
        IItemHandler storage = at.storage();
        int plots = cells.length / 3, reaped = 0;
        BlockPos last = null;
        ItemStack shown = ItemStack.EMPTY;
        for (int looked = 0; looked < plots && s.progress >= 1; looked++) {
            int i = Math.floorMod(s.reapAt++, plots) * 3;
            BlockPos p = at(at, m, cells, i, 1);
            if (!level.isLoaded(p) || s.roomOut() <= 0) continue;
            if (MovingRules.held(mana) + 1e-9 < cost) break;
            List<ItemStack> got = WorksField.reap(level, m.ins.owner, p, s);
            if (got == null) continue;
            MovingRules.pay(mana, cost);
            store(storage, s, got);
            s.progress -= 1;
            reaped++;
            last = p;
            if (!got.isEmpty()) shown = got.get(0);
        }
        if (reaped > 0) fx(level, m, at, ModuleKind.REAPER, shown, last, reaped);
        return reaped > 0;
    }

    /** Into the contraption's storage; what won't fit waits in the machine's output buffer. */
    private static void store(IItemHandler storage, ModuleState s, List<ItemStack> drops) {
        for (ItemStack d : drops) {
            ItemStack left = storage == null ? d : ItemHandlerHelper.insertItemStacked(storage, d, false);
            if (!left.isEmpty()) ModuleState.add(s.out, left);
        }
    }

    // --- Gather ----------------------------------------------------------------------------------------

    private static boolean gather(ServerLevel level, Live m, Placement at, double[] mana) {
        IItemHandler storage = at.storage();
        if (storage == null) return false;
        Vec3 dir = at.turn(new Vec3(m.face.getStepX(), m.face.getStepY(), m.face.getStepZ()));
        Vec3 centre = at.global(Vec3.atCenterOf(m.local));
        Vec3 face = centre.add(dir.scale(0.55)), front = centre.add(dir);
        List<ItemEntity> found = level.getEntitiesOfClass(ItemEntity.class, new AABB(BlockPos.containing(front)).inflate(WorksRules.GATHER_REACH),
                e -> e.isAlive() && !e.getItem().isEmpty() && !e.hasPickUpDelay() && !WorksRuntime.deathDrop(e)
                        && seen(level, face, e));
        int left = MovingRules.GATHER_ITEMS, shown = 0;
        boolean took = false;
        for (ItemEntity e : found) {
            if (left <= 0) break;
            ItemStack stack = e.getItem();
            int fits = stack.getCount() - ItemHandlerHelper.insertItemStacked(storage, stack.copyWithCount(Math.min(left, stack.getCount())), true).getCount();
            int afford = (int) Math.floor((MovingRules.held(mana) + 1e-9) / MovingRules.GATHER_MANA);
            int take = Math.min(Math.min(fits, left), afford);
            if (take <= 0) continue;
            MovingRules.pay(mana, take * MovingRules.GATHER_MANA);
            ItemStack moved = stack.split(take), seen = moved.copy();
            ItemStack back = ItemHandlerHelper.insertItemStacked(storage, moved, false);
            if (!back.isEmpty()) stack.grow(back.getCount());
            if (stack.isEmpty()) e.discard();
            else e.setItem(stack);
            left -= take - back.getCount();
            took = true;
            if (shown++ < 4) flyIn(level, e.position().add(0, 0.2, 0), face, seen);
        }
        return took;
    }

    /** A moving Gather reaches only what it can see from its face. */
    private static boolean seen(ServerLevel level, Vec3 from, ItemEntity e) {
        Vec3 to = e.position().add(0, 0.15, 0);
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(e.blockPosition());
    }

    // --- what it shows ---------------------------------------------------------------------------------

    /** The standing machine's puffs, drawn where the keystone is now. */
    private static void fx(ServerLevel level, Live m, Placement at, ModuleKind kind, ItemStack item, BlockPos target, int count) {
        BlockPos pos = BlockPos.containing(at.global(Vec3.atCenterOf(m.local)));
        Vec3 d = at.turn(new Vec3(m.face.getStepX(), m.face.getStepY(), m.face.getStepZ()));
        Direction dir = Direction.getNearest(d.x, d.y, d.z);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(pos)),
                new WorksFxPacket(kind.id, pos.asLong(), (byte) dir.get3DDataValue(), m.tag.getInt(SIZE), item.copyWithCount(1),
                        target == null ? WorksFxPacket.NO_TARGET : target.asLong(), count));
    }

    /** What a moving Gather takes is seen flying in an arc to its face, as a standing one's is. */
    private static void flyIn(ServerLevel level, Vec3 from, Vec3 to, ItemStack got) {
        if (got.isEmpty()) return;
        Vec3 mid = from.add(to).scale(0.5).add(0, 0.6 + from.distanceTo(to) * 0.15, 0);
        float[] pts = TransitPacket.flat(List.of(new double[] {from.x, from.y, from.z}, new double[] {mid.x, mid.y, mid.z},
                new double[] {to.x, to.y, to.z}));
        BlockPos at = BlockPos.containing(to);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(at)),
                new TransitPacket(got.copyWithCount(1), 6 + (int) Math.round(from.distanceTo(to) * 2), pts));
    }
}
