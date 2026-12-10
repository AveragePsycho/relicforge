package com.jams.relicforge.workshop;

import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.block.forge.PartsRackBlockEntity;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.assembly.Gesture;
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
    private record Session(BlockPos pos, InteractionHand hand, long seed, double window, int flags, long openedAt) {}

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    /** The bench used: opens the screen if the smith holds a piece it works. False when they hold none (the bench's plaque shows). */
    public static boolean open(ServerPlayer player, BlockPos pos) {
        InteractionHand hand = Piece.of(player.getMainHandItem()) != null ? InteractionHand.MAIN_HAND
                : Piece.of(player.getOffhandItem()) != null ? InteractionHand.OFF_HAND : null;
        if (hand == null) return false;
        ServerLevel level = player.serverLevel();
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/station/fitters_bench");
        Session s = session(player, pos, hand);
        SESSIONS.put(player.getUUID(), s);
        level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6f, 0.8f); // into the vise
        send(player, s);
        return true;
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
        return new Session(pos.immutable(), hand, seed, window, flags, level.getGameTime());
    }

    public static void forget(UUID player) {
        SESSIONS.remove(player);
    }

    // --- what the screen shows ------------------------------------------------------------------------

    private static void send(ServerPlayer player, Session s) {
        ItemStack stack = player.getItemInHand(s.hand);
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
        List<String> keys = new ArrayList<>(now.keySet());
        Map<String, Double> max = new HashMap<>(now);
        List<AssemblyViewPacket.Cand> cands = new ArrayList<>();
        for (Offer o : offers(player, s)) {
            FittingSlot slot = o.fitting.slot();
            if (!piece.slots().contains(slot)) continue;
            ItemStack trial = stack.copy();
            Piece.of(trial).seat(trial, o.fitting.seatedAs(Seat.SNUG));
            Map<String, Double> with = Piece.of(trial).stats(trial);
            List<Double> ghost = new ArrayList<>();
            for (String k : keys) {
                double v = with.getOrDefault(k, 0.0);
                ghost.add(v);
                max.merge(k, v, Math::max);
            }
            cands.add(new AssemblyViewPacket.Cand(slot.id(), o.ref, o.item.copyWithCount(1), true, ghost));
            if (cands.size() >= 200) break;
        }
        List<AssemblyViewPacket.Stat> stats = new ArrayList<>();
        for (String k : keys) stats.add(new AssemblyViewPacket.Stat(k, now.get(k), Math.max(1e-6, max.get(k) * 1.25)));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new AssemblyViewPacket(s.pos, s.hand == InteractionHand.OFF_HAND,
                s.seed, s.window, s.flags, strain, Math.max(1, piece.slots().size()) * Seat.LOOSE.strain, piece.record(), slots, stats, cands));
    }

    /** A part on offer: where it is, the stack, and the fitting it is. */
    private record Offer(String ref, ItemStack item, Fitting fitting) {}

    /** Every fitting the smith carries and every one hung on a Parts Rack in the bench's room. */
    private static List<Offer> offers(ServerPlayer player, Session s) {
        List<Offer> out = new ArrayList<>();
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack it = inv.getItem(i);
            Fitting f = FittingItem.read(it);
            if (f != null) out.add(new Offer("inv:" + i, it, f));
        }
        List<BlockPos> racks = racks(player.serverLevel(), s.pos);
        for (int r = 0; r < racks.size(); r++) {
            if (!(player.serverLevel().getBlockEntity(racks.get(r)) instanceof PartsRackBlockEntity rack)) continue;
            for (int i = 0; i < rack.slots(); i++) {
                Fitting f = FittingItem.read(rack.get(i));
                if (f != null) out.add(new Offer("rack:" + r + ":" + i, rack.get(i), f));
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
        Piece piece = Piece.of(stack);
        FittingSlot slot = FittingSlot.byId(msg.slot());
        if (piece == null || slot == null || !piece.slots().contains(slot)) return;
        ServerLevel level = player.serverLevel();
        switch (msg.op()) {
            case "seat" -> {
                Offer o = find(player, s, msg.ref());
                if (o == null || o.fitting.slot() != slot) break;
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
        // a new seed for the next gesture, and the bench as it now stands
        Session next = new Session(s.pos, s.hand, Seeds.combine(s.seed, level.getGameTime()), s.window, s.flags, level.getGameTime());
        SESSIONS.put(player.getUUID(), next);
        send(player, next);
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
