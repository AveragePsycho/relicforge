package com.jams.relicforge.workshop;

import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.block.forge.PartsRackBlockEntity;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.assembly.Assembly;
import com.jams.relicforge.core.assembly.AssemblyCompiler;
import com.jams.relicforge.core.assembly.Family;
import com.jams.relicforge.core.assembly.Rigs;
import com.jams.relicforge.core.assembly.Gesture;
import com.jams.relicforge.core.assembly.Part;
import com.jams.relicforge.core.assembly.Profile;
import com.jams.relicforge.core.assembly.Strain;
import com.jams.relicforge.core.assembly.Seat;
import com.jams.relicforge.core.assembly.SeatGame;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.visual.StationMove;
import com.jams.relicforge.core.workshop.Fitting;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.Rig;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.core.workshop.Workmanship;
import com.jams.relicforge.item.ComponentItem;
import com.jams.relicforge.item.FittingItem;
import com.jams.relicforge.network.AssemblyActionPacket;
import com.jams.relicforge.network.AssemblyViewPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Assemblies step 3 (Q16 A): the Assembly Bench, the Fitter's Bench grown. A piece held at it opens the bench screen: the
 * piece on its turntable, its slots, the parts on offer from the pack and the room's Parts Racks, and stat bars with a
 * ghost for each part on offer. Seating a part plays its gesture ({@link SeatGame}), replayed here; the seat it gives
 * (snug, fair, loose) leans what the part gives. Parts come off whole, a fitting a little {@link Fitting#worn worn}; the
 * core never comes off (Q19 A). Every forged weapon, armour piece and tool is finished here (a cast head before the Soul
 * Font, or a finished cast piece any time after); the Assemblies frames (Lockwork and the rest) join in step 4.
 *
 * <p>Sneaking at the bench keeps the old quick fit: the best fitting carried goes in each empty slot, no gestures.
 */
public final class AssemblyBench {
    private AssemblyBench() {}

    private static final double REACH_SQR = 8 * 8;

    /** A smith at a bench: where, which hand holds the piece, the next gesture's seed and window, what the bench has. */
    private record Session(BlockPos pos, InteractionHand hand, long seed, double window, int flags, long openedAt, int depth) {}

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    /** The bench used: opens the screen if the smith holds a piece it works. False when they hold none (the bench's plaque shows). */
    public static boolean open(ServerPlayer player, BlockPos pos) {
        InteractionHand hand = works(player.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : works(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
        if (hand == null) return false;
        ServerLevel level = player.serverLevel();
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/station/fitters_bench");
        Session s = session(player, pos, hand);
        SESSIONS.put(player.getUUID(), s);
        level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6f, 0.8f); // into the vise
        send(player, s);
        return true;
    }

    /** A piece the bench works: a forged piece with fitting slots, or (step 4) a frame whose parts are seated here. */
    private static boolean works(ItemStack stack) {
        return Piece.of(stack) != null || stack.getCount() == 1 && Frames.assembly(stack) != null;
    }

    /**
     * Assemblies: how deep a part tree the bench's vise holds (a muzzle hangs off a barrel off a chamber): a bare or Crude
     * bench 2, Tempered 3, Resonant 4.
     */
    private static int depth(Rig rig) {
        return rig.station().isEmpty() ? 2 : Math.max(2, Math.min(4, 1 + rig.grade()));
    }

    private static Session session(ServerPlayer player, BlockPos pos, InteractionHand hand) {
        ServerLevel level = player.serverLevel();
        Rig rig = Stations.rig(level, pos);
        boolean built = !rig.station().isEmpty();
        // A longer bench steadies the work; a partner crouched at the vise steadies it more (as at the anvil and the pour).
        double window = 1 + 0.1 * Math.max(0, rig.size() - 1);
        if (Coop.partner(player, pos) != null) window *= 1.3;
        int flags = 0;
        if (!built || rig.has("vise")) flags |= AssemblyViewPacket.VISE;
        if (rig.has("strain_gauge")) flags |= AssemblyViewPacket.GAUGE;
        if (rig.has("rune_lamp")) flags |= AssemblyViewPacket.LAMP;
        if (rig.has("test_butt")) flags |= AssemblyViewPacket.BUTT;
        long seed = Seeds.combine(level.getGameTime(), player.getUUID().getLeastSignificantBits() ^ level.getRandom().nextLong());
        return new Session(pos.immutable(), hand, seed, window, flags, level.getGameTime(), depth(rig));
    }

    public static void forget(UUID player) {
        SESSIONS.remove(player);
    }

    // --- what the screen shows ------------------------------------------------------------------------

    private static void send(ServerPlayer player, Session s) {
        ItemStack stack = player.getItemInHand(s.hand);
        if (Frames.is(stack)) {
            sendFrame(player, s, stack);
            return;
        }
        Piece piece = Piece.of(stack);
        if (piece == null) {
            SESSIONS.remove(player.getUUID());
            return;
        }
        List<AssemblyViewPacket.Slot> slots = new ArrayList<>();
        // A forged piece's strain is what its seats add (Q11): every loose seat pulls the dial round.
        double strain = 0;
        for (FittingSlot slot : piece.slots()) {
            Fitting f = piece.fitting(slot);
            if (f != null && f.seat() != null) strain += f.seat().strain;
            slots.add(new AssemblyViewPacket.Slot(slot.id(), 0, "fitting.relicforge.slot." + slot.id(),
                    f == null ? ItemStack.EMPTY : FittingItem.create(f), SeatGame.of(slot).id(),
                    f == null || f.seat() == null ? "" : f.seat().id(), f != null && (s.flags & AssemblyViewPacket.VISE) == 0));
        }
        Map<String, Double> now = piece.stats(stack);
        // Assemblies step 6: a finished melee weapon or tool also takes a Drive or Tool rig (its head is the piece itself)
        Assembly rig = piece instanceof Finished ? RigStacks.assembly(stack) : null;
        List<String> rigKeys = rig == null ? List.of() : rigKeys(rig.family());
        if (rig != null) {
            boolean vise = (s.flags & AssemblyViewPacket.VISE) != 0;
            for (String id : Rigs.slots(rig.family())) {
                Family.Slot fs = rig.family().slot(id);
                Part p = rig.part(id);
                if (p != null && p.seat() != null) strain += p.seat().strain;
                slots.add(new AssemblyViewPacket.Slot(id, 0, "assembly.relicforge.kind." + fs.kind().id(),
                        p == null ? ItemStack.EMPTY : ComponentItem.create(p), fs.kind().gesture.id(),
                        p == null || p.seat() == null ? "" : p.seat().id(), p != null && !vise));
            }
            Profile rp = AssemblyCompiler.compile(rig);
            for (String k : rigKeys) now.put(k, rp.get(k));
        }
        List<String> keys = new ArrayList<>(now.keySet());
        Map<String, Double> max = new HashMap<>(now);
        List<AssemblyViewPacket.Cand> cands = new ArrayList<>();
        for (Offer o : offers(player, s)) {
            if (o.part != null && rig != null) {
                Family.Slot fs = slotFor(rig.family(), o.part);
                if (fs == null || !Rigs.slots(rig.family()).contains(fs.id())) continue;
                boolean fits = fits(rig, fs.id(), o.part, s.depth, (s.flags & AssemblyViewPacket.VISE) != 0);
                Profile with = AssemblyCompiler.compile(fits ? rig.with(fs.id(), o.part.seated(Seat.SNUG)) : rig);
                List<Double> ghost = new ArrayList<>();
                for (String k : keys) {
                    double v = rigKeys.contains(k) ? with.get(k) : now.get(k);
                    ghost.add(v);
                    max.merge(k, v, Math::max);
                }
                cands.add(new AssemblyViewPacket.Cand(fs.id(), o.ref, o.item.copyWithCount(1), fits, ghost));
                if (cands.size() >= 200) break;
                continue;
            }
            if (o.fitting == null) continue;
            FittingSlot slot = o.fitting.slot();
            if (!piece.slots().contains(slot)) continue;
            ItemStack trial = stack.copy();
            Piece.of(trial).seat(trial, o.fitting.seatedAs(Seat.SNUG));
            Map<String, Double> with = Piece.of(trial).stats(trial);
            List<Double> ghost = new ArrayList<>();
            for (String k : keys) {
                double v = rigKeys.contains(k) ? now.get(k) : with.getOrDefault(k, 0.0);
                ghost.add(v);
                max.merge(k, v, Math::max);
            }
            cands.add(new AssemblyViewPacket.Cand(slot.id(), o.ref, o.item.copyWithCount(1), true, ghost));
            if (cands.size() >= 200) break;
        }
        List<AssemblyViewPacket.Stat> stats = new ArrayList<>();
        for (String k : keys) stats.add(new AssemblyViewPacket.Stat(k, now.get(k), full(k, max.get(k))));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new AssemblyViewPacket(s.pos, s.hand == InteractionHand.OFF_HAND,
                s.seed, s.window, s.flags, strain, Math.max(1, slots.size()) * Seat.LOOSE.strain, piece.record(), slots, stats, cands));
    }

    /** A part on offer: where it is, the stack, and the fitting or (step 4) the component it is. */
    private record Offer(String ref, ItemStack item, @Nullable Fitting fitting, @Nullable Part part) {}

    /** Every fitting and component the smith carries and every one hung on a Parts Rack in the bench's room. */
    private static List<Offer> offers(ServerPlayer player, Session s) {
        List<Offer> out = new ArrayList<>();
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack it = inv.getItem(i);
            Fitting f = FittingItem.read(it);
            Part c = f == null ? ComponentItem.read(it) : null;
            if (f != null || c != null) out.add(new Offer("inv:" + i, it, f, c));
        }
        List<BlockPos> racks = racks(player.serverLevel(), s.pos);
        for (int r = 0; r < racks.size(); r++) {
            if (!(player.serverLevel().getBlockEntity(racks.get(r)) instanceof PartsRackBlockEntity rack)) continue;
            for (int i = 0; i < rack.slots(); i++) {
                Fitting f = FittingItem.read(rack.get(i));
                Part c = f == null ? ComponentItem.read(rack.get(i)) : null;
                if (f != null || c != null) out.add(new Offer("rack:" + r + ":" + i, rack.get(i), f, c));
            }
        }
        return out;
    }

    /** The Parts Racks that count for the bench at {@code pos} (in its room, nearest first). */
    private static List<BlockPos> racks(ServerLevel level, BlockPos pos) {
        StationBody.Spec spec = StationBody.of("fitters_bench");
        if (spec == null) return List.of();
        Stations.Layout l = Stations.layout(level, pos, spec);
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < l.partAt().size() && i < l.parts().size(); i++)
            if ("parts_rack".equals(l.parts().get(i)) && level.getBlockEntity(l.partAt().get(i)) instanceof PartsRackBlockEntity) out.add(l.partAt().get(i));
        return out;
    }

    // --- changes -------------------------------------------------------------------------------------

    public static void action(ServerPlayer player, AssemblyActionPacket msg) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.pos.equals(msg.pos())) return;
        if ("close".equals(msg.op())) {
            SESSIONS.remove(player.getUUID());
            return;
        }
        if (player.distanceToSqr(Vec3.atCenterOf(s.pos)) > REACH_SQR) {
            SESSIONS.remove(player.getUUID());
            return;
        }
        ItemStack stack = player.getItemInHand(s.hand);
        if (Frames.is(stack)) {
            if (actionFrame(player, s, msg, stack)) next(player, s);
            return;
        }
        Piece piece = Piece.of(stack);
        if (piece instanceof Finished && FittingSlot.byId(msg.slot()) == null) {
            if (actionRig(player, s, msg, stack)) next(player, s);
            return;
        }
        FittingSlot slot = FittingSlot.byId(msg.slot());
        if (piece == null || slot == null || !piece.slots().contains(slot)) return;
        ServerLevel level = player.serverLevel();
        switch (msg.op()) {
            case "seat" -> {
                Offer o = find(player, s, msg.ref());
                if (o == null || o.fitting == null || o.fitting.slot() != slot) break;
                Fitting there = piece.fitting(slot);
                if (there != null && (s.flags & AssemblyViewPacket.VISE) == 0) break; // only a vise frees a set fitting
                Seat seat = seated(player, s, SeatGame.of(slot), msg.log());
                if (seat == null) break;
                Fitting f = o.fitting.seatedAs(seat);
                o.item.shrink(1);
                rackChanged(level, s, msg.ref());
                if (there != null) give(player, FittingItem.create(there.worn()));
                piece.seat(stack, f);
                sound(level, s.pos, SeatGame.of(slot), seat);
                StationFx.play(level, seat == Seat.SNUG ? StationMove.STRIKE_PERFECT : StationMove.STRIKE_GOOD, StationFx.colour(null),
                        Vec3.atCenterOf(s.pos).add(0, 0.7, 0));
            }
            case "reseat" -> {
                Fitting there = piece.fitting(slot);
                if (there == null) break;
                Seat seat = seated(player, s, SeatGame.of(slot), msg.log());
                if (seat == null) break;
                piece.seat(stack, there.seatedAs(seat));
                sound(level, s.pos, SeatGame.of(slot), seat);
            }
            case "take" -> {
                if ((s.flags & AssemblyViewPacket.VISE) == 0) break;
                Fitting there = piece.take(stack, slot);
                if (there == null) break;
                give(player, FittingItem.create(there.worn()));
                level.playSound(null, s.pos, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.6f, 1.1f);
            }
            default -> {
                return;
            }
        }
        next(player, s);
    }

    /** A new seed for the next gesture, and the bench as it now stands. */
    private static void next(ServerPlayer player, Session s) {
        long now = player.serverLevel().getGameTime();
        Session next = new Session(s.pos, s.hand, Seeds.combine(s.seed, now), s.window, s.flags, now, s.depth);
        SESSIONS.put(player.getUUID(), next);
        send(player, next);
    }

    // --- a frame on the bench (Assemblies step 4) -----------------------------------------------------

    /** The bars a Lockwork build shows: what it hits for, how fast, how far, how wide, how it kicks, what it holds, its zoom. */
    static final List<String> GUN_KEYS = List.of("damage", "rate", "range", "spread", "recoil", "capacity", "zoom");
    /** A Bellows build's bars: what each touch does, how far and wide it reaches, how fast it drinks, what it holds, how strong it lands. */
    static final List<String> SPRAY_KEYS = List.of("damage", "range", "cone", "flow", "tank", "potency");

    /**
     * Each number's full bar: a fixed reach for the kind of number, so bars compare across builds and stats (Jams
     * 2026-12-12: scaled to the best part on offer, every bar read the same with nothing to swap in), stretched only
     * when a build goes past it.
     */
    static final Map<String, Double> FULL = Map.ofEntries(
            Map.entry("damage", 20.0), Map.entry("rate", 20.0), Map.entry("range", 96.0), Map.entry("spread", 6.0),
            Map.entry("recoil", 3.0), Map.entry("capacity", 100.0), Map.entry("zoom", 8.0),
            Map.entry("cone", 90.0), Map.entry("flow", 100.0), Map.entry("tank", 8000.0), Map.entry("potency", 3.0));

    static double full(String key, double best) {
        Double f = FULL.get(key);
        return f == null ? Math.max(1e-6, best * 1.25) : Math.max(f, best * 1.05);
    }

    static List<String> barKeys(Assembly a) {
        return "bellows".equals(a.family().id()) ? SPRAY_KEYS : GUN_KEYS;
    }

    private static void sendFrame(ServerPlayer player, Session s, ItemStack stack) {
        Assembly a = Frames.assembly(stack);
        if (a == null) {
            SESSIONS.remove(player.getUUID());
            return;
        }
        boolean vise = (s.flags & AssemblyViewPacket.VISE) != 0;
        List<AssemblyViewPacket.Slot> slots = new ArrayList<>();
        for (Family.Slot fs : a.family().slots()) {
            Part p = a.part(fs.id());
            slots.add(new AssemblyViewPacket.Slot(fs.id(), Math.max(0, fs.depth() - 1), "assembly.relicforge.kind." + fs.kind().id(),
                    p == null ? ItemStack.EMPTY : ComponentItem.create(p), fs.kind().gesture.id(),
                    p == null || p.seat() == null ? "" : p.seat().id(), p != null && !vise));
        }
        Profile now = AssemblyCompiler.compile(a);
        List<String> keys = barKeys(a);
        Map<String, Double> max = new HashMap<>();
        for (String k : keys) max.put(k, now.get(k));
        List<AssemblyViewPacket.Cand> cands = new ArrayList<>();
        for (Offer o : offers(player, s)) {
            if (o.part == null) continue;
            Family.Slot fs = slotFor(a.family(), o.part);
            if (fs == null) continue;
            boolean fits = fits(a, fs.id(), o.part, s.depth, vise);
            Profile with = fits ? AssemblyCompiler.compile(a.with(fs.id(), o.part.seated(Seat.SNUG))) : now;
            List<Double> ghost = new ArrayList<>();
            for (String k : keys) {
                ghost.add(with.get(k));
                max.merge(k, with.get(k), Math::max);
            }
            cands.add(new AssemblyViewPacket.Cand(fs.id(), o.ref, o.item.copyWithCount(1), fits, ghost));
            if (cands.size() >= 200) break;
        }
        List<AssemblyViewPacket.Stat> stats = new ArrayList<>();
        for (String k : keys) stats.add(new AssemblyViewPacket.Stat(k, now.get(k), full(k, max.get(k))));
        Strain strain = Strain.of(a);
        Workmanship wm = ArtifactNbt.workmanship(stack);
        List<AssemblyViewPacket.Line> record = wm == null ? List.of() : record(wm);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new AssemblyViewPacket(s.pos, s.hand == InteractionHand.OFF_HAND,
                s.seed, s.window, s.flags, strain.total(), Math.max(1e-6, strain.budget()), record, slots, stats, cands));
    }

    /** The slot a component goes in on this family (each kind has one), or null if the family takes none. */
    @Nullable
    static Family.Slot slotFor(Family family, Part p) {
        for (Family.Slot fs : family.slots()) if (fs.kind() == p.kind()) return fs;
        return null;
    }

    /** Whether {@code p} seats in {@code slot}, in place of what is there if the vise can free it (its children stay on). */
    static boolean fits(Assembly a, String slot, Part p, int depth, boolean vise) {
        if (a.has(slot) && !vise) return false;
        // tried on the frame without what's there (its parent stays; its children are put back on after)
        return (a.has(slot) ? a.without(slot) : a).fits(slot, p, depth) == Assembly.Fit.OK;
    }

    /** One change to a frame; true when the frame changed (the bench is sent again). */
    private static boolean actionFrame(ServerPlayer player, Session s, AssemblyActionPacket msg, ItemStack stack) {
        Assembly a = Frames.assembly(stack);
        if (a == null || a.family().slot(msg.slot()) == null) return false;
        String slot = msg.slot();
        boolean vise = (s.flags & AssemblyViewPacket.VISE) != 0;
        ServerLevel level = player.serverLevel();
        Part there = a.part(slot);
        switch (msg.op()) {
            case "seat" -> {
                Offer o = find(player, s, msg.ref());
                if (o == null || o.part == null) return false;
                Family.Slot fs = slotFor(a.family(), o.part);
                if (fs == null || !fs.id().equals(slot) || !fits(a, slot, o.part, s.depth, vise)) return false;
                Gesture g = o.part.kind().gesture;
                Seat seat = seated(player, s, g, msg.log());
                if (seat == null) return false;
                Part seated = o.part.seated(seat);
                o.item.shrink(1);
                rackChanged(level, s, msg.ref());
                if (there != null) give(player, ComponentItem.create(there.seated(null)));
                String maker = a.maker().isEmpty() ? player.getGameProfile().getName() : a.maker();
                Assembly next = a.with(slot, seated);
                Frames.write(stack, new Assembly(next.family(), next.size(), next.rank(), next.material(), next.quality(), maker, next.parts()));
                sound(level, s.pos, g, seat);
                StationFx.play(level, seat == Seat.SNUG ? StationMove.STRIKE_PERFECT : StationMove.STRIKE_GOOD, StationFx.colour(null),
                        Vec3.atCenterOf(s.pos).add(0, 0.7, 0));
                return true;
            }
            case "reseat" -> {
                if (there == null) return false;
                Gesture g = there.kind().gesture;
                Seat seat = seated(player, s, g, msg.log());
                if (seat == null) return false;
                Frames.write(stack, a.with(slot, there.seated(seat)));
                sound(level, s.pos, g, seat);
                return true;
            }
            case "take" -> {
                if (!vise || there == null) return false;
                // a barrel comes off with its muzzle and what hangs under it
                for (String sub : a.under(slot)) {
                    Part p = a.part(sub);
                    if (p != null) give(player, ComponentItem.create(p.seated(null)));
                }
                Frames.write(stack, a.without(slot));
                level.playSound(null, s.pos, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.6f, 1.1f);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** The bars a rig adds to its piece's own: a Drive's blow and charge, a Tool seat's level and charge. */
    static List<String> rigKeys(Family family) {
        return family == Family.DRIVE ? List.of("blow", "reservoir") : List.of("level", "reservoir");
    }

    /**
     * Assemblies step 6: one change to a forged piece's rig (a drive, a reservoir, an Enchant Seat). The head is the piece
     * itself and never comes off; true when the piece changed.
     */
    private static boolean actionRig(ServerPlayer player, Session s, AssemblyActionPacket msg, ItemStack stack) {
        Assembly a = RigStacks.assembly(stack);
        String slot = msg.slot();
        if (a == null || !Rigs.slots(a.family()).contains(slot)) return false;
        boolean vise = (s.flags & AssemblyViewPacket.VISE) != 0;
        ServerLevel level = player.serverLevel();
        Part there = a.part(slot);
        switch (msg.op()) {
            case "seat" -> {
                Offer o = find(player, s, msg.ref());
                if (o == null || o.part == null) return false;
                Family.Slot fs = slotFor(a.family(), o.part);
                if (fs == null || !fs.id().equals(slot) || !fits(a, slot, o.part, s.depth, vise)) return false;
                Gesture g = o.part.kind().gesture;
                Seat seat = seated(player, s, g, msg.log());
                if (seat == null) return false;
                Part seated = o.part.seated(seat);
                o.item.shrink(1);
                rackChanged(level, s, msg.ref());
                if (there != null) give(player, ComponentItem.create(there.seated(null)));
                String maker = a.maker().isEmpty() ? player.getGameProfile().getName() : a.maker();
                Assembly next = a.with(slot, seated);
                RigStacks.write(stack, new Assembly(next.family(), next.size(), next.rank(), next.material(), next.quality(), maker, next.parts()));
                if (seated.kind() == com.jams.relicforge.core.assembly.PartKind.DRIVE)
                    com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/assembly/drive");
                if (seated.kind() == com.jams.relicforge.core.assembly.PartKind.SEAT)
                    com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/assembly/seat");
                sound(level, s.pos, g, seat);
                StationFx.play(level, seat == Seat.SNUG ? StationMove.STRIKE_PERFECT : StationMove.STRIKE_GOOD, StationFx.colour(null),
                        Vec3.atCenterOf(s.pos).add(0, 0.7, 0));
                return true;
            }
            case "reseat" -> {
                if (there == null) return false;
                Gesture g = there.kind().gesture;
                Seat seat = seated(player, s, g, msg.log());
                if (seat == null) return false;
                RigStacks.write(stack, a.with(slot, there.seated(seat)));
                sound(level, s.pos, g, seat);
                return true;
            }
            case "take" -> {
                if (!vise || there == null) return false;
                give(player, ComponentItem.create(there.seated(null)));
                java.util.Map<String, Part> m = new java.util.LinkedHashMap<>(a.parts());
                m.remove(slot); // only the part itself: the head below a drive is the piece and stays
                RigStacks.write(stack, new Assembly(a.family(), a.size(), a.rank(), a.material(), a.quality(), a.maker(), m));
                level.playSound(null, s.pos, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.6f, 1.1f);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** The seat a gesture log gives, replayed here; null when it was too quick to be a hand's. */
    @Nullable
    private static Seat seated(ServerPlayer player, Session s, Gesture g, List<Integer> log) {
        List<SeatGame.Sample> in = new ArrayList<>();
        for (int v : log) in.add(SeatGame.Sample.decode(v));
        long took = player.level().getGameTime() - s.openedAt;
        if (took < Math.min(in.size(), SeatGame.TICKS) / 2) return null;
        return SeatGame.replay(g, s.seed, s.window, in).seat();
    }

    @Nullable
    private static Offer find(ServerPlayer player, Session s, String ref) {
        for (Offer o : offers(player, s)) if (o.ref.equals(ref)) return o;
        return null;
    }

    private static void rackChanged(ServerLevel level, Session s, String ref) {
        if (!ref.startsWith("rack:")) return;
        String[] p = ref.split(":");
        List<BlockPos> racks = racks(level, s.pos);
        try {
            int r = Integer.parseInt(p[1]);
            if (r < racks.size() && level.getBlockEntity(racks.get(r)) instanceof PartsRackBlockEntity rack) rack.changed();
        } catch (NumberFormatException ignored) {
        }
    }

    private static void sound(ServerLevel level, BlockPos pos, Gesture g, Seat seat) {
        SoundEvent e = switch (g) {
            case THREAD, WIND -> SoundEvents.CHAIN_STEP;
            case PEEN -> SoundEvents.ANVIL_USE;
            case BUCKLE -> SoundEvents.ARMOR_EQUIP_LEATHER;
            case SET -> SoundEvents.AMETHYST_BLOCK_PLACE;
            default -> SoundEvents.CHAIN_PLACE;
        };
        level.playSound(null, pos, e, SoundSource.BLOCKS, g == Gesture.PEEN ? 0.3f : 0.8f, seat == Seat.SNUG ? 1.2f : seat == Seat.FAIR ? 1.0f : 0.8f);
        if (seat == Seat.LOOSE) level.playSound(null, pos, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.4f, 0.6f); // a rattle
    }

    private static void give(ServerPlayer player, ItemStack s) {
        if (!player.getInventory().add(s)) player.drop(s, false);
    }

    // --- a forged piece on the bench -----------------------------------------------------------------

    /**
     * A forged piece as the bench works it: a cast head between its shaping and the Soul Font (its fittings on its work
     * state), or a finished cast piece (its fittings on its workmanship, marked as benched once changed here).
     */
    abstract static class Piece {
        abstract List<FittingSlot> slots();

        @Nullable
        abstract Fitting fitting(FittingSlot slot);

        abstract void seat(ItemStack stack, Fitting f);

        @Nullable
        abstract Fitting take(ItemStack stack, FittingSlot slot);

        /** The bars: what the piece gives as it stands. */
        abstract Map<String, Double> stats(ItemStack stack);

        /** The forging record: each step the piece went through and how well it went. */
        abstract List<AssemblyViewPacket.Line> record();

        @Nullable
        static Piece of(ItemStack stack) {
            if (stack.isEmpty() || stack.getCount() != 1) return null;
            if (WorkpieceNbt.is(stack)) {
                WorkState w = WorkpieceNbt.read(stack);
                return FittingService.slots(w).isEmpty() || w.relicCast() ? null : new Work(w);
            }
            Workmanship wm = ArtifactNbt.workmanship(stack);
            if (wm == null) return null;
            ArtifactProfile p = ArtifactNbt.profile(stack);
            if (p == null || FittingSlot.of(p.genome().kind()).isEmpty()) return null;
            return new Finished(p.genome().kind(), wm);
        }
    }

    /** A cast head before the Soul Font. */
    private static final class Work extends Piece {
        private final WorkState w;

        Work(WorkState w) {
            this.w = w;
        }

        @Override
        List<FittingSlot> slots() {
            return FittingService.slots(w);
        }

        @Override
        Fitting fitting(FittingSlot slot) {
            for (Fitting f : w.fittings) if (f.slot() == slot) return f;
            return null;
        }

        @Override
        void seat(ItemStack stack, Fitting f) {
            w.fit(f);
            WorkpieceNbt.write(stack, w);
        }

        @Override
        Fitting take(ItemStack stack, FittingSlot slot) {
            Fitting there = fitting(slot);
            if (there == null) return null;
            w.fittings.remove(there);
            WorkpieceNbt.write(stack, w);
            return there;
        }

        @Override
        Map<String, Double> stats(ItemStack stack) {
            // Before the Soul Font there's no piece to measure: the bars are the work itself and its fittings.
            Map<String, Double> m = new LinkedHashMap<>();
            m.put("integrity", w.integrity);
            m.put("form", w.score(Stage.SHAPE));
            double q = 0;
            for (Fitting f : w.fittings) q += f.seated();
            m.put("fittings", q);
            return m;
        }

        @Override
        List<AssemblyViewPacket.Line> record() {
            List<AssemblyViewPacket.Line> out = new ArrayList<>();
            for (Map.Entry<Stage, Double> e : w.scores.entrySet()) {
                if (e.getKey() == Stage.FIT) continue;
                out.add(new AssemblyViewPacket.Line("screen.relicforge.bench.rec." + e.getKey().name().toLowerCase(java.util.Locale.ROOT), e.getValue()));
            }
            out.add(new AssemblyViewPacket.Line("screen.relicforge.bench.rec.integrity", w.integrity));
            return out;
        }
    }

    /** A finished cast piece. */
    private static final class Finished extends Piece {
        private final ArtifactKind kind;
        private Workmanship wm;

        Finished(ArtifactKind kind, Workmanship wm) {
            this.kind = kind;
            this.wm = wm;
        }

        @Override
        List<FittingSlot> slots() {
            return FittingSlot.of(kind);
        }

        @Override
        Fitting fitting(FittingSlot slot) {
            return wm.fitting(slot);
        }

        @Override
        void seat(ItemStack stack, Fitting f) {
            List<Fitting> fits = new ArrayList<>();
            for (Fitting x : wm.fittings()) if (x.slot() != f.slot()) fits.add(x);
            fits.add(f);
            write(stack, fits);
        }

        @Override
        Fitting take(ItemStack stack, FittingSlot slot) {
            Fitting there = wm.fitting(slot);
            if (there == null) return null;
            List<Fitting> fits = new ArrayList<>(wm.fittings());
            fits.remove(there);
            write(stack, fits);
            return there;
        }

        @Override
        List<AssemblyViewPacket.Line> record() {
            return AssemblyBench.record(wm);
        }

        private void write(ItemStack stack, List<Fitting> fits) {
            wm = wm.refitted(fits);
            stack.getOrCreateTag().putString(ArtifactNbt.WORKMANSHIP, wm.encode());
        }

        @Override
        Map<String, Double> stats(ItemStack stack) {
            Map<String, Double> m = new LinkedHashMap<>();
            ArtifactProfile p = ArtifactNbt.profile(stack);
            if (p == null) return m;
            for (String k : keys(kind)) {
                double v = p.numbers().containsKey(k) ? p.numbers().get(k) : p.stats().getOrDefault(k, 0.0);
                m.put(k, v);
            }
            return m;
        }
    }

    /** A finished piece's record, from its workmanship. */
    static List<AssemblyViewPacket.Line> record(Workmanship wm) {
        List<AssemblyViewPacket.Line> out = new ArrayList<>();
        out.add(new AssemblyViewPacket.Line("screen.relicforge.bench.rec.integrity", wm.integrity()));
        out.add(new AssemblyViewPacket.Line("screen.relicforge.bench.rec.shape", wm.form()));
        if (wm.finish() != null) out.add(new AssemblyViewPacket.Line("screen.relicforge.bench.rec.finish", wm.finishScore()));
        double q = 0;
        int n = 0;
        for (Fitting f : wm.fittings()) {
            q += f.seated();
            n++;
        }
        if (n > 0) out.add(new AssemblyViewPacket.Line("screen.relicforge.bench.rec.fit", q / n));
        return out;
    }

    /** The bars a kind of piece shows. */
    static List<String> keys(ArtifactKind kind) {
        if (kind.armor()) return List.of("armor", "toughness", "knockback_resistance", "resistance", "status_resist", "durability");
        if (kind.trinket()) return List.of("element_power", "mana_regen", "crit_chance", "crit_damage");
        if (kind.category == com.jams.relicforge.core.artifact.ArtifactCategory.TOOL) return List.of("speed", "damage", "stamina_regen", "durability");
        return List.of("damage", "speed", "crit_chance", "crit_damage", "resistance", "durability");
    }
}
