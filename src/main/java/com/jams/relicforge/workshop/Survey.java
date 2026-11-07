package com.jams.relicforge.workshop;

import com.jams.relicforge.block.RelicForgeBlock;
import com.jams.relicforge.block.WorkshopStationBlock;
import com.jams.relicforge.block.forge.CastingTableBlockEntity;
import com.jams.relicforge.block.forge.KilnPartBlock;
import com.jams.relicforge.core.workshop.Rig;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.WorkshopSurveyPacket;
import com.jams.relicforge.network.WorkshopSurveyPacket.Mark;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.core.ui.ForgeKit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * rf775 (Jams 2026-11-07: "a system to enable players to more easily know what and where additions to their workshops
 * can be made"): the Smith's Square reads a station or a kiln the way the station reads itself, and shows the one player
 * who used it, in the world, where each missing part could go, what counts, and what is close but doesn't, with a card
 * of the station's level and what its next level needs. Nothing goes to chat.
 */
public final class Survey {
    private Survey() {}

    /** How far from the block used the Square looks for the station it belongs to. */
    static final int FIND = 5;
    /** The most free spots shown, nearest the core first, so the ghosts stay readable. */
    static final int MOST_FREE = 12;

    public static void show(ServerPlayer player, BlockPos used) {
        ServerLevel level = player.serverLevel();
        BlockPos core = coreOf(level, used);
        WorkshopSurveyPacket p;
        if (core == null) {
            p = new WorkshopSurveyPacket(used, List.of(), List.of(Component.translatable("workshop.relicforge.survey.none")
                    .withStyle(kit(ForgeKit.WARN))));
        } else if (level.getBlockState(core).getBlock() instanceof RelicForgeBlock) {
            p = kiln(level, core);
        } else {
            p = station(level, core);
        }
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), p);
        level.playSound(null, used, net.minecraft.sounds.SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.5f, 1.3f);
    }

    /** The core the block at {@code used} belongs to: itself, the kiln it walls or feeds, or the nearest station core. */
    @Nullable
    static BlockPos coreOf(Level level, BlockPos used) {
        BlockState s = level.getBlockState(used);
        if (Stations.Kind.of(s) != null) return used.immutable();
        if (s.getBlock() instanceof KilnPartBlock || level.getBlockEntity(used) instanceof CastingTableBlockEntity
                || s.is(ModBlocks.POUR_CHANNEL.get())) {
            BlockPos h = Drains.hearthOf(level, used);
            if (h == null) h = Drains.feeding(level, used);
            if (h != null) return h;
        }
        BlockPos best = null;
        for (BlockPos p : BlockPos.betweenClosed(used.offset(-FIND, -FIND, -FIND), used.offset(FIND, FIND, FIND))) {
            if (Stations.Kind.of(level.getBlockState(p)) == null) continue;
            if (best == null || p.distSqr(used) < best.distSqr(used)) best = p.immutable();
        }
        return best;
    }

    // --- a station with a body -----------------------------------------------------------------------

    static WorkshopSurveyPacket station(Level level, BlockPos core) {
        BlockState state = level.getBlockState(core);
        List<Mark> marks = new ArrayList<>();
        List<Component> card = new ArrayList<>();
        String id = state.getBlock() instanceof WorkshopStationBlock b ? b.station().id() : "";
        StationBody.Spec spec = StationBody.of(id);
        Stations.Reading r = Stations.read(level, core);
        int lvl = r == null ? 0 : r.level();
        card.add(title(Component.translatable("block.relicforge." + id), lvl));
        if (spec == null) {
            // A station on the old ladder (the Attunement Circle): its footing and the next fixture.
            int grade = Stations.grade(level.getBlockState(core.below()));
            card.add(grade(grade));
            if (grade == 0) marks.add(new Mark(core.below().asLong(), WorkshopSurveyPacket.WRONG, List.of("workshop.relicforge.survey.why.footing")));
            ladder(card, r);
            return new WorkshopSurveyPacket(core, marks, card);
        }
        Stations.Layout lay = Stations.layout(level, core, spec);
        Rig rig = lay.rig();
        // The body and its footing.
        for (BlockPos b : lay.body()) {
            marks.add(new Mark(b.asLong(), WorkshopSurveyPacket.COUNTS, List.of()));
            if (Stations.grade(level.getBlockState(b.below())) == 0)
                marks.add(new Mark(b.below().asLong(), WorkshopSurveyPacket.WRONG, List.of("workshop.relicforge.survey.why.footing")));
        }
        // The parts touching it, counted the way StationBody.assemble counts them.
        List<BlockPos> at = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (BlockPos p : lay.touching()) {
            String part = Stations.part(id, level.getBlockState(p));
            if (part != null) {
                at.add(p);
                ids.add(part);
            }
        }
        Map<String, Integer> have = new LinkedHashMap<>();
        int slots = StationBody.slots(rig.grade());
        int used = count(spec, rig, at, ids, have, marks);
        List<String> wanted = wanted(spec, rig, have, used, slots);
        Set<BlockPos> bodySet = new HashSet<>(lay.body());
        int free = 0;
        for (BlockPos p : lay.touching()) {
            if (free >= MOST_FREE || !level.getBlockState(p).isAir()) continue;
            boolean beside = p.getY() == core.getY();
            List<String> labels = new ArrayList<>(wanted);
            // A body block more on the core's layer, while the body has room to grow.
            if (beside && lay.body().size() < spec.maxSize() && !bodySet.contains(p)) labels.add(0, "block.relicforge." + spec.body());
            if (labels.isEmpty()) continue;
            marks.add(new Mark(p.asLong(), WorkshopSurveyPacket.FREE, labels));
            free++;
        }
        card.add(grade(rig.grade()));
        card.add(Component.translatable("workshop.relicforge.survey.body", Component.translatable("block.relicforge." + spec.body()),
                lay.body().size(), spec.maxSize()).withStyle(kit(ForgeKit.MUTED)));
        partsCard(card, spec, rig, have, used, slots);
        return new WorkshopSurveyPacket(core, marks, card);
    }

    /** Marks each found part (at {@code at}, ids {@code ids}, nearest first) as counting or not; returns how many count. */
    static int count(StationBody.Spec spec, Rig rig, List<BlockPos> at, List<String> ids, Map<String, Integer> have, List<Mark> marks) {
        int slots = StationBody.slots(rig.grade()), used = 0;
        for (int i = 0; i < at.size(); i++) {
            BlockPos p = at.get(i);
            String part = ids.get(i);
            StationBody.Part sp = spec.part(part);
            if (sp == null) continue;
            int n = have.getOrDefault(part, 0);
            if (used >= slots) {
                marks.add(new Mark(p.asLong(), WorkshopSurveyPacket.WRONG, List.of("workshop.relicforge.survey.why.slots")));
            } else if (n >= sp.cap(rig.size())) {
                marks.add(new Mark(p.asLong(), WorkshopSurveyPacket.WRONG, List.of("workshop.relicforge.survey.why.cap")));
            } else {
                have.put(part, n + 1);
                used++;
                marks.add(new Mark(p.asLong(), WorkshopSurveyPacket.COUNTS, List.of("guide.relicforge.part." + part)));
            }
        }
        return used;
    }

    /** What would still count in a free spot (the brace last, as the spec lists it). */
    static List<String> wanted(StationBody.Spec spec, Rig rig, Map<String, Integer> have, int used, int slots) {
        List<String> wanted = new ArrayList<>();
        if (used >= slots) return wanted;
        for (StationBody.Part sp : spec.parts()) if (have.getOrDefault(sp.id(), 0) < sp.cap(rig.size())) wanted.add("guide.relicforge.part." + sp.id());
        return wanted;
    }

    private static void partsCard(List<Component> card, StationBody.Spec spec, Rig rig, Map<String, Integer> have, int used, int slots) {
        card.add(Component.translatable("workshop.relicforge.survey.slots", used, slots).withStyle(kit(ForgeKit.MUTED)));
        for (StationBody.Part sp : spec.parts()) {
            int cap = sp.cap(rig.size());
            int n = have.getOrDefault(sp.id(), 0);
            card.add(Component.translatable("workshop.relicforge.survey.part", Component.translatable("guide.relicforge.part." + sp.id()), n, cap)
                    .withStyle(n > 0 ? kit(ForgeKit.COUNTS) : kit(ForgeKit.EDGE_HINT)));
        }
        card.add(next(rig.grade(), used, slots));
    }

    /** What the next level needs: two more parts, or a better footing once every slot is full. */
    static Component next(int grade, int used, int slots) {
        int lvl = StationBody.level(grade, used);
        if (lvl >= StationLevel.MAX) return Component.translatable("workshop.relicforge.survey.next.max").withStyle(kit(ForgeKit.GOOD));
        if (grade <= 0) return Component.translatable("workshop.relicforge.survey.next.footing").withStyle(kit(ForgeKit.WARN));
        if (used + 2 - used % 2 <= slots) {
            int more = 2 - used % 2;
            return Component.translatable("workshop.relicforge.survey.next.parts", more).withStyle(kit(ForgeKit.WARN));
        }
        return Component.translatable("workshop.relicforge.survey.next.grade").withStyle(kit(ForgeKit.WARN));
    }

    // --- the kiln ------------------------------------------------------------------------------------

    static WorkshopSurveyPacket kiln(Level level, BlockPos core) {
        List<Mark> marks = new ArrayList<>();
        List<Component> card = new ArrayList<>();
        Stations.Reading r = Stations.read(level, core);
        int lvl = r == null ? 0 : r.level();
        card.add(title(Component.translatable("block.relicforge.relic_forge"), lvl));
        Stations.Kiln kiln = Stations.kiln(level, core);
        if (kiln == null) {
            card.add(Component.translatable("workshop.relicforge.survey.kiln.no_hollow").withStyle(kit(ForgeKit.WARN)));
            // Where the hollow may be: any side of the forge (rf775, W5 A).
            for (Direction d : Direction.values()) {
                BlockPos n = core.relative(d);
                if (level.getBlockState(n).isAir())
                    marks.add(new Mark(n.asLong(), WorkshopSurveyPacket.FREE, List.of("workshop.relicforge.survey.kiln.hollow_here")));
            }
            return new WorkshopSurveyPacket(core, marks, card);
        }
        Set<BlockPos> cells = kiln.hollow();
        for (BlockPos c : cells) marks.add(new Mark(c.asLong(), WorkshopSurveyPacket.HOLLOW, List.of()));
        // The walls that grade nothing are shown; fittings in them don't grade and are counted as parts below.
        int bad = 0;
        for (BlockPos w : kiln.walls()) {
            BlockState s = level.getBlockState(w);
            if (!Stations.kilnFitting(core, w, s) && Stations.grade(s) == 0) {
                marks.add(new Mark(w.asLong(), WorkshopSurveyPacket.WRONG, List.of("workshop.relicforge.survey.why.wall")));
                bad++;
            }
        }
        Rig rig = kiln.rig();
        StationBody.Spec spec = StationBody.of("relic_forge");
        card.add(Component.translatable("workshop.relicforge.survey.kiln.hollow", cells.size(), cells.size() * Stations.UNITS_PER_BLOCK)
                .withStyle(kit(ForgeKit.MUTED)));
        card.add(grade(rig.grade()));
        if (bad > 0) card.add(Component.translatable("workshop.relicforge.survey.kiln.bad_walls", bad, kiln.walls().size()).withStyle(kit(ForgeKit.WARN)));
        // The pour: drains, faucets, the run, the tables it reaches.
        List<BlockPos> drains = Drains.drains(level, core), faucets = Drains.faucets(level, core);
        var run = Drains.run(level, core);
        List<BlockPos> fed = Drains.positions(run.tables());
        for (BlockPos c : Drains.positions(run.cells())) marks.add(new Mark(c.asLong(), WorkshopSurveyPacket.RUN, List.of()));
        for (BlockPos t : fed) marks.add(new Mark(t.asLong(), WorkshopSurveyPacket.COUNTS, List.of()));
        for (BlockPos d : drains) {
            boolean hasFaucet = false;
            for (BlockPos f : faucets) hasFaucet |= f.distManhattan(d) == 1;
            if (hasFaucet) continue;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos out = d.relative(dir);
                if (!cells.contains(out) && level.getBlockState(out).isAir())
                    marks.add(new Mark(out.asLong(), WorkshopSurveyPacket.FREE, List.of("block.relicforge.faucet")));
            }
        }
        // Tables near the kiln that no faucet reaches.
        int reach = StationLevel.FIXTURE_REACH;
        Set<BlockPos> fedSet = new HashSet<>(fed);
        for (BlockPos p : BlockPos.betweenClosed(core.offset(-reach, -reach, -reach), core.offset(reach, reach, reach))) {
            if (level.getBlockEntity(p) instanceof CastingTableBlockEntity && !fedSet.contains(p))
                marks.add(new Mark(p.asLong(), WorkshopSurveyPacket.WRONG, List.of("workshop.relicforge.survey.why.unfed")));
        }
        card.add(line(!drains.isEmpty(), "workshop.relicforge.survey.kiln.drain", drains.size()));
        card.add(line(!faucets.isEmpty(), "workshop.relicforge.survey.kiln.faucet", faucets.size()));
        card.add(line(!fed.isEmpty(), "workshop.relicforge.survey.kiln.fed", fed.size()));
        card.add(Component.translatable("workshop.relicforge.survey.kiln.tanks", Drains.tanks(level, core).size(),
                Stations.attached(level, core).size()).withStyle(kit(ForgeKit.MUTED)));
        // The kiln's parts, touching its walls, counted as the other stations' are.
        Map<String, Integer> have = new LinkedHashMap<>();
        int slots = StationBody.slots(rig.grade());
        int used = count(spec, rig, kiln.partAt(), kiln.parts(), have, marks);
        List<String> wanted = wanted(spec, rig, have, used, slots);
        // A spy glass only counts set in the wall, so a free spot outside is never one.
        wanted.remove("guide.relicforge.part.spy_glass");
        if (!wanted.isEmpty()) {
            int free = 0;
            for (BlockPos o : kiln.touching()) {
                if (free >= MOST_FREE) break;
                if (kiln.walls().contains(o) || !level.getBlockState(o).isAir()) continue;
                marks.add(new Mark(o.asLong(), WorkshopSurveyPacket.FREE, wanted));
                free++;
            }
        }
        partsCard(card, spec, rig, have, used, slots);
        return new WorkshopSurveyPacket(core, marks, card);
    }

    /** A station on the fixture ladder: the next level's fixture. */
    private static void ladder(List<Component> card, @Nullable Stations.Reading r) {
        if (r == null) return;
        List<Stations.Fixture> fx = Stations.fixtures(r.kind());
        for (int i = 0; i < fx.size() && i < r.fixtures().length; i++) {
            if (r.fixtures()[i]) continue;
            card.add(Component.translatable("workshop.relicforge.survey.next.fixture", i + 2,
                    Component.translatable("workshop.relicforge.fixture." + fx.get(i).id()), fx.get(i).count()).withStyle(kit(ForgeKit.WARN)));
            return;
        }
        if (r.level() >= StationLevel.MAX) card.add(Component.translatable("workshop.relicforge.survey.next.max").withStyle(kit(ForgeKit.GOOD)));
    }

    private static Component title(Component name, int level) {
        return Component.translatable("workshop.relicforge.survey.title", name, level).withStyle(kit(ForgeKit.COUNTS));
    }

    private static Component grade(int grade) {
        String g = grade >= 5 ? "resonant" : grade >= 3 ? "nether" : grade >= 1 ? "stone" : "none";
        return Component.translatable("workshop.relicforge.survey.grade", Component.translatable("workshop.relicforge.survey.grade." + g))
                .withStyle(grade > 0 ? kit(ForgeKit.MUTED) : kit(ForgeKit.WARN));
    }

    private static Component line(boolean ok, String key, int n) {
        return Component.translatable(key, n).withStyle(ok ? kit(ForgeKit.MUTED) : kit(ForgeKit.WARN));
    }

    /** The card's colours are the Forge Kit's (rf775): muted facts, warnings, what counts, good news. */
    private static net.minecraft.network.chat.Style kit(int argb) {
        return net.minecraft.network.chat.Style.EMPTY.withColor(argb & 0xFFFFFF);
    }
}
