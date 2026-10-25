package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The doors between levels (rf150). A {@link OfficeDoorBlock#PASSAGE passage} door opens onto one of a
 * neighbouring level's own passage doors, and that one, from then on, opens back onto it: the pair is
 * remembered (here, in the overworld's saved data) so the way back is the way you came. Which level a door
 * leads to is fixed by where it is; which door over there it pairs with is found the first time someone
 * goes through. A shuffle can take either door away; the next time someone tries the one that's left,
 * it pairs afresh.
 *
 * <p>Noclipping inside the Backrooms (suffocating in a wall) works the same way without a door: you slip
 * through into a neighbouring level, somewhere.
 */
public final class BackroomsPassages {
    private BackroomsPassages() {}

    /** Where each level's passage doors (and its noclips) lead. */
    private static final Map<String, String[]> EXITS = Map.of(
            "lobby", new String[] {"parkade", "boiler_rooms", "pool_rooms", "mall", "hotel", "school", "library"},
            "parkade", new String[] {"lobby", "boiler_rooms", "mall", "hotel"},
            "boiler_rooms", new String[] {"lobby", "parkade", "pool_rooms", "school"},
            "pool_rooms", new String[] {"lobby", "boiler_rooms", "hotel"},
            "mall", new String[] {"lobby", "parkade", "hotel"},
            "hotel", new String[] {"lobby", "mall", "pool_rooms", "parkade"},
            "school", new String[] {"lobby", "boiler_rooms", "library"},
            "library", new String[] {"lobby", "school", "hotel"},
            // The Abyss's hatches (and a noclip down there) come out in the Pool Rooms. No level picks the Abyss: only the drains
            // go down, and a door paired with a hatch from down here, which leads back the way you came.
            "abyss", new String[] {"pool_rooms"});

    /** Regions tried, in turn, for a door to pair with, and how far out from the level's middle they're picked. */
    private static final int TRIES = 12, REACH = 6;
    /** At most this many chunks of the plan are drawn looking for one (rf318). */
    private static final int CHUNKS = 48;
    /** And at most this many chunks with doors in them are checked in the world. */
    private static final int CHECKS = 3;

    /** A door's lower half in a level. */
    record End(String level, BlockPos pos) {
        String key() {
            return level + "|" + pos.asLong();
        }
    }

    /** The level a passage door at {@code pos} in {@code level} leads to (fixed by where it is). */
    @Nullable
    static String destination(String level, BlockPos pos) {
        String[] to = EXITS.get(level);
        if (to == null) return null;
        long h = Seeds.combine(Seeds.combine(pos.getX(), pos.getY()), pos.getZ());
        return to[(int) Math.floorMod(h, (long) to.length)];
    }

    /** Through a passage door: to its pair, found now if it has none (or its pair has gone). */
    public static void through(ServerPlayer player, ServerLevel level, BlockPos lower) {
        BackroomsLevels.Def from = BackroomsLevels.of(level);
        if (from == null || player.level() != level || player.distanceToSqr(Vec3.atCenterOf(lower)) > 36) return;
        End here = new End(from.id(), lower);
        Links links = links(player.server.overworld());
        End there = links.get(here);
        if (there == null || door(server(player, there.level()), there.pos()) == null) {
            String to = destination(from.id(), lower);
            there = to == null ? null : find(player, to, Seeds.combine(lower.asLong(), level.getGameTime()), links);
            if (there == null) {
                level.playSound(null, lower, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 0.6f);
                player.displayClientMessage(Component.translatable("message.relicforge.backrooms.locked"), true);
                return;
            }
            links.pair(here, there);
        }
        ServerLevel target = server(player, there.level());
        BlockState d = door(target, there.pos());
        if (target == null || d == null) return;
        Direction out = d.getValue(OfficeDoorBlock.FACING);
        BlockPos stand = there.pos().relative(out);
        level.playSound(null, lower, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.8f, 0.7f);
        if (!DimensionTravel.send(player, target.dimension(), new Vec3(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5), out.toYRot())) return;
        target.playSound(null, there.pos(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.8f, 0.7f);
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false));
        player.displayClientMessage(Component.translatable("message.relicforge.backrooms.passage." + there.level()), true);
    }

    /** Noclipping in the Backrooms: through the wall into a neighbouring level, wherever you land. */
    public static boolean noclip(ServerPlayer player) {
        BackroomsLevels.Def from = BackroomsLevels.of(player.level());
        if (from == null) return false;
        String[] to = EXITS.get(from.id());
        if (to == null) return false;
        return hop(player, def(to[player.getRandom().nextInt(to.length)]));
    }

    /**
     * Into level {@code def} from another level, wherever its arrivals put you (a noclip's landing; a tagged Staff Key's
     * door onto its own floor). The way home already saved stands.
     */
    public static boolean hop(ServerPlayer player, @Nullable BackroomsLevels.Def def) {
        LevelPlan plan = def == null ? null : BackroomsLevels.plan(def.id());
        if (plan == null || player.server.getLevel(def.key()) == null) return false;
        long salt = Seeds.combine(player.getUUID().getMostSignificantBits(), player.level().getGameTime());
        int[] a = plan.arrival(salt, BackroomsLevels.epochs(def.id()), BackroomsLevels.near(player.server, def, plan, player, salt));
        if (!DimensionTravel.send(player, def.key(), new Vec3(a[0] + 0.5, a[1], a[2] + 0.5), (float) Math.floorMod(salt, 360))) return false;
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
        player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 80, 0, false, false));
        player.displayClientMessage(Component.translatable("message.relicforge.backrooms.passage." + def.id()), true);
        return true;
    }

    @Nullable
    private static ServerLevel server(ServerPlayer player, String id) {
        BackroomsLevels.Def d = def(id);
        return d == null ? null : player.server.getLevel(d.key());
    }

    @Nullable
    private static BackroomsLevels.Def def(String id) {
        return BackroomsLevels.byId(id);
    }

    /** The passage door's lower half at {@code pos}, as it stands in the world now, or null if it isn't one. */
    @Nullable
    private static BlockState door(@Nullable ServerLevel level, BlockPos pos) {
        if (level == null) return null;
        BlockState s = level.getBlockState(pos); // loads (or draws) the chunk
        if (!(s.getBlock() instanceof OfficeDoorBlock) || !s.getValue(OfficeDoorBlock.PASSAGE)) return null;
        if (s.getValue(OfficeDoorBlock.HALF) != net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) return null;
        if (s.getValue(OfficeDoorBlock.FLIPPED)) return null; // hung upside down: nowhere to stand in front of it
        BlockPos stand = pos.relative(s.getValue(OfficeDoorBlock.FACING));
        if (!level.getBlockState(stand).getCollisionShape(level, stand).isEmpty()) return null;
        if (!level.getBlockState(stand.above()).getCollisionShape(level, stand.above()).isEmpty()) return null;
        return s;
    }

    /**
     * An unpaired passage door in level {@code to}, standing in the world as the plan has it, to pair with. rf318: the
     * plan is drawn one chunk at a time, in a random order through each region tried, and a chunk's doors are only
     * checked in the world (which loads or draws that chunk) once the plan shows some there, at most {@link #CHECKS}
     * chunks; so a passage costs about one chunk's generation, not a dozen whole regions' and every chunk a candidate
     * stood in.
     */
    @Nullable
    private static End find(ServerPlayer player, String to, long salt, Links links) {
        BackroomsLevels.Def def = def(to);
        LevelPlan plan = def == null ? null : BackroomsLevels.plan(to);
        ServerLevel level = def == null ? null : player.server.getLevel(def.key());
        if (plan == null || level == null) return null;
        Epochs epochs = BackroomsLevels.epochs(to);
        int span = plan.span(), budget = CHUNKS, checked = 0;
        for (int t = 0; t < TRIES && budget > 0; t++) {
            long h = Seeds.combine(salt, t);
            int rx = (int) Math.floorMod(h, (long) (2 * REACH + 1)) - REACH;
            int rz = (int) Math.floorMod(h >>> 20, (long) (2 * REACH + 1)) - REACH;
            int cx0 = (rx * span) >> 4, cz0 = (rz * span) >> 4, cx1 = (rx * span + span - 1) >> 4, cz1 = (rz * span + span - 1) >> 4;
            int w = cx1 - cx0 + 1, n = w * (cz1 - cz0 + 1);
            // Every chunk of the region once, from a random start, stepping by a stride prime to the count.
            int start = (int) Math.floorMod(h >>> 30, (long) n), stride = stride(n, h >>> 45);
            for (int i = 0; i < n && budget > 0; i++, budget--) {
                int c = (start + i * stride) % n;
                int cx = cx0 + c % w, cz = cz0 + c / w;
                List<BlockPos> doors = new ArrayList<>();
                plan.fill(cx << 4, cz << 4, 16, 16, epochs, (x, y, z, tile) -> {
                    if (Tile.kind(tile) == Tile.DOOR_LOWER && Tile.passage(tile)) doors.add(new BlockPos(x, y, z));
                });
                if (doors.isEmpty()) continue;
                int first = (int) Math.floorMod(h >>> 40, (long) doors.size());
                for (int j = 0; j < doors.size(); j++) {
                    BlockPos p = doors.get((first + j) % doors.size());
                    End e = new End(to, p);
                    if (links.get(e) == null && door(level, p) != null) return e;
                }
                if (++checked >= CHECKS) return null; // taken or gone: locked, for now (the next try picks elsewhere)
            }
        }
        return null;
    }

    /** A step through {@code n} things that visits each once: one sharing no factor with n. */
    private static int stride(int n, long h) {
        if (n <= 1) return 1;
        int s = 1 + (int) Math.floorMod(h, (long) n);
        while (gcd(s, n) != 1) s = s % n + 1;
        return s;
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    private static Links links(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(Links::load, Links::new, Links.NAME);
    }

    /** The paired doors, both ways round. */
    static final class Links extends SavedData {
        static final String NAME = "relicforge_backrooms_passages";
        private final Map<String, End> pairs = new HashMap<>();

        @Nullable
        End get(End e) {
            return pairs.get(e.key());
        }

        void pair(End a, End b) {
            End oldA = pairs.remove(a.key()), oldB = pairs.remove(b.key());
            if (oldA != null) pairs.remove(oldA.key());
            if (oldB != null) pairs.remove(oldB.key());
            pairs.put(a.key(), b);
            pairs.put(b.key(), a);
            setDirty();
        }

        static Links load(CompoundTag tag) {
            Links l = new Links();
            for (Tag t : tag.getList("Pairs", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                End a = new End(c.getString("A"), BlockPos.of(c.getLong("APos")));
                End b = new End(c.getString("B"), BlockPos.of(c.getLong("BPos")));
                l.pairs.put(a.key(), b);
                l.pairs.put(b.key(), a);
            }
            return l;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            java.util.Set<String> done = new java.util.HashSet<>();
            for (Map.Entry<String, End> e : pairs.entrySet()) {
                End b = e.getValue();
                End a = pairs.get(b.key());
                if (a == null || !a.key().equals(e.getKey()) || done.contains(b.key())) continue;
                done.add(a.key());
                CompoundTag c = new CompoundTag();
                c.putString("A", a.level());
                c.putLong("APos", a.pos().asLong());
                c.putString("B", b.level());
                c.putLong("BPos", b.pos().asLong());
                list.add(c);
            }
            tag.put("Pairs", list);
            return tag;
        }
    }
}
