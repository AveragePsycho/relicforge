package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.guide.demo.BuildDemo;
import com.jams.relicforge.core.ui.ForgeKit;
import net.createmod.catnip.gui.ScreenOpener;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.TextElementBuilder;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.EntityElement;
import net.createmod.catnip.math.Pointing;
import com.jams.relicforge.core.rune.Stroke;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * The Ponder plugin: one scene per {@link BuildDemo} (each workshop station built block by block, and a whole foundry),
 * played from its steps over its schematic ({@code assets/relicforge/ponder/<id>.nbt}), filed under the "Workshop" tag.
 * Only {@link PonderCompat} reaches this class, and only when Ponder is installed.
 */
final class PonderScenes implements PonderPlugin {
    private PonderScenes() {}

    static final ResourceLocation WORKSHOP = RelicForge.id("workshop");

    static void register() {
        PonderIndex.addPlugin(new PonderScenes());
    }

    static void open(ResourceLocation id, ItemStack stack) {
        if (PonderIndex.getSceneAccess().doScenesExistForId(id)) ScreenOpener.open(PonderUI.of(stack));
    }

    @Override
    public String getModId() {
        return RelicForge.MODID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        for (BuildDemo demo : BuildDemo.scenes()) {
            if (!PonderHooks.playable(demo)) continue;
            List<ResourceLocation> components = items(demo);
            if (components.isEmpty()) continue;
            helper.forComponents(components).addStoryBoard(RelicForge.id(demo.id()), (scene, util) -> play(demo, scene, util), RelicForge.id(demo.tag()));
        }
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        Item icon = ForgeRegistries.ITEMS.getValue(RelicForge.id("relic_forge"));
        var tag = helper.registerTag("workshop").title("Workshop").description("Building out Relicforge's forge stations, kilns and foundries").addToIndex();
        if (icon != null) tag.item(icon, true, false);
        tag.register();
        // rf798: the Awl's scenes filed by topic, each topic with its own rune icon and the Awl as its main item. Opened
        // from a topic, the Awl's scenes start at that topic's first; the items listed open their own scenes.
        Item awl = ForgeRegistries.ITEMS.getValue(RelicForge.id("artifact_awl"));
        String[][] topics = {
                {com.jams.relicforge.core.guide.demo.AwlDemo.ARRAYS, "Rune Arrays", "Carving runes with an Awl, and how an array casts"},
                {com.jams.relicforge.core.guide.demo.AwlDemo.MACHINES, "Runework Machines", "Building machines from frame stone and writing their writs"},
                {com.jams.relicforge.core.guide.demo.AwlDemo.ITEMS, "Moving Items", "Channels and the ports that send, take, gather and sort items"},
                {com.jams.relicforge.core.guide.demo.AwlDemo.MANA, "Making and Storing Mana", "Mana Kilns, Conduits and Cisterns"},
                {com.jams.relicforge.core.guide.demo.AwlDemo.FRAMES_ORE, "Ore and Metal Machines", "The frames that wash, sift, grind, press, cast, chill, melt and mine"},
                {com.jams.relicforge.core.guide.demo.AwlDemo.FRAMES_CRAFT, "Craft and Upkeep Machines", "The frames that distil, etch, condense, bind, farm, mend and signal"}};
        for (String[] t : topics) {
            var topic = helper.registerTag(t[0]).title(t[1]).description(t[2]).idAsIcon().addToIndex();
            if (awl != null) topic.item(awl, false, true);
            topic.register();
        }
        List<String> all = new ArrayList<>(List.of("workshop"));
        all.addAll(com.jams.relicforge.core.guide.demo.AwlDemo.TOPICS);
        // Create integration: the Governor's and Brazier's topic, only with Create installed.
        if (com.jams.relicforge.compat.create.CreateCompat.installed()) {
            var gears = helper.registerTag(com.jams.relicforge.core.guide.demo.AwlDemo.GEARS).title("Gears and Mana")
                    .description("Turning Create's shafts and heating its Basins with Mana").addToIndex();
            Item brazier = ForgeRegistries.ITEMS.getValue(RelicForge.id("mana_brazier"));
            if (brazier != null) gears.item(brazier, true, false);
            gears.register();
            all.add(com.jams.relicforge.core.guide.demo.AwlDemo.GEARS);
        }
        for (String filed : all) {
            var add = helper.addToTag(RelicForge.id(filed));
            List<ResourceLocation> seen = new ArrayList<>();
            for (BuildDemo demo : BuildDemo.scenes()) {
                if (!demo.tag().equals(filed) || !PonderHooks.playable(demo)) continue;
                List<String> on = new ArrayList<>(List.of(demo.component()));
                on.addAll(com.jams.relicforge.core.guide.demo.AwlDemo.alsoOn(demo.id()));
                for (String c : on) {
                    ResourceLocation item = RelicForge.id(c);
                    if (!seen.contains(item) && ForgeRegistries.ITEMS.containsKey(item)) {
                        seen.add(item);
                        add.add(item);
                    }
                }
            }
        }
    }

    /** rf790: each scene's runes (the element drawing them), made afresh each time the scene starts. */
    private static final java.util.Map<PonderScene, PonderRunes> RUNES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The scene's components that are items in this game (a part's block may have no item). */
    private static List<ResourceLocation> items(BuildDemo demo) {
        List<ResourceLocation> out = new ArrayList<>();
        for (String c : demo.components()) {
            ResourceLocation id = RelicForge.id(c);
            if (ForgeRegistries.ITEMS.containsKey(id)) out.add(id);
        }
        return out;
    }

    /** rf788: each scene's line now, for the guide's player to write beside it (Ponder's own bubbles are screen-sized). */
    private static final java.util.Map<PonderScene, String> CAPTIONS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    static String caption(PonderScene scene) {
        return CAPTIONS.get(scene);
    }

    /**
     * A lang line as written, not yet formatted: BuildDemo.render fills its arguments itself. (I18n.get formats with no
     * arguments, and a line with a %s comes back as "Format error: ...", which the guide showed, Jams 2026-11-09.)
     */
    private static String raw(String key) {
        return net.minecraft.locale.Language.getInstance().getOrDefault(key);
    }

    /** Plays a demo's steps through Ponder. */
    static void play(BuildDemo demo, SceneBuilder scene, SceneBuildingUtil util) {
        scene.title(demo.id(), BuildDemo.render(demo.title(), PonderScenes::raw));
        scene.addInstruction(ps -> CAPTIONS.remove(ps));
        boolean carves = demo.steps().stream().anyMatch(st -> st instanceof BuildDemo.Carve || st instanceof BuildDemo.Pour || st instanceof BuildDemo.Writ
                || st instanceof BuildDemo.Groove);
        if (carves) {
            java.util.Map<BlockPos, BlockState> states = new java.util.HashMap<>();
            for (BuildDemo.Block b : demo.blocks()) {
                Block block = ForgeRegistries.BLOCKS.getValue(b.id().contains(":") ? new ResourceLocation(b.id()) : RelicForge.id(b.id()));
                if (block != null) states.put(new BlockPos(b.x(), b.y(), b.z()), block.defaultBlockState());
            }
            scene.addInstruction(ps -> {
                PonderRunes r = new PonderRunes(states);
                RUNES.put(ps, r);
                ps.addElement(r);
            });
        }
        java.util.Map<String, Float> fills = new java.util.HashMap<>();
        java.util.Map<String, String> writs = new java.util.HashMap<>();
        java.util.Map<String, ElementLink<EntityElement>> mobs = new java.util.HashMap<>();
        scene.configureBasePlate(0, 0, demo.plate());
        // Wide plates and tall builds (a Kiln, a 7-wide wheel) are scaled down to fit the view, top and sides (Jams 2026-11-09).
        int top = 1;
        for (BuildDemo.Block b : demo.blocks()) top = Math.max(top, b.y() + 1);
        float fit = Math.min(1f, Math.min(7f / demo.plate(), 4.2f / top));
        if (fit < 1f) scene.scaleSceneView(fit);
        scene.showBasePlate();
        scene.idle(10);
        int outlines = 0;
        for (BuildDemo.Step step : demo.steps()) {
            if (step instanceof BuildDemo.Show s) {
                scene.world().showSection(select(util, s.at()), Direction.DOWN);
                scene.idle(6);
            } else if (step instanceof BuildDemo.Text t) {
                int[] at = t.at();
                String line = BuildDemo.render(t.say(), PonderScenes::raw);
                scene.addInstruction(ps -> CAPTIONS.put(ps, line));
                TextElementBuilder text = scene.overlay().showText(t.ticks())
                        .text(line)
                        .pointAt(util.vector().topOf(at[0], at[1], at[2]))
                        .placeNearTarget();
                if (t.keyframe()) text.attachKeyFrame();
                scene.idle(t.ticks() + BuildDemo.GAP);
            } else if (step instanceof BuildDemo.Outline o) {
                scene.overlay().showOutline(palette(o.colour()), "outline" + outlines++, select(util, o.at()), o.ticks());
            } else if (step instanceof BuildDemo.Success s) {
                scene.effects().indicateSuccess(util.grid().at(s.at()[0], s.at()[1], s.at()[2]));
            } else if (step instanceof BuildDemo.Wait w) {
                scene.idle(w.ticks());
            } else if (step instanceof BuildDemo.Carve c) {
                BlockPos pos = new BlockPos(c.at()[0], c.at()[1], c.at()[2]);
                Direction dir = Direction.from3DDataValue(c.face());
                Stroke stroke = Stroke.decode(c.stroke());
                for (int i = 1; i <= c.ticks(); i++) {
                    double drawn = i / (double) c.ticks();
                    scene.addInstruction(ps -> runes(ps).carve(pos, dir, stroke, drawn));
                    scene.idle(1);
                }
            } else if (step instanceof BuildDemo.Pour p) {
                BlockPos pos = new BlockPos(p.at()[0], p.at()[1], p.at()[2]);
                Direction dir = Direction.from3DDataValue(p.face());
                String key = pos.asLong() + "/" + p.face();
                float from = fills.getOrDefault(key, 0f);
                fills.put(key, p.to());
                for (int i = 1; i <= p.ticks(); i++) {
                    float f = from + (p.to() - from) * i / p.ticks();
                    scene.addInstruction(ps -> runes(ps).pour(pos, dir, f, p.colour()));
                    scene.idle(1);
                }
            } else if (step instanceof BuildDemo.Hand h) {
                BlockPos pos = new BlockPos(h.at()[0], h.at()[1], h.at()[2]);
                Item item = ForgeRegistries.ITEMS.getValue(h.item().contains(":") ? new ResourceLocation(h.item()) : RelicForge.id(h.item()));
                var input = scene.overlay().showControls(util.vector().blockSurface(pos, Direction.from3DDataValue(h.face())), Pointing.DOWN, h.ticks())
                        .rightClick();
                if (item != null) input.withItem(new ItemStack(item));
                scene.idle(h.ticks());
            } else if (step instanceof BuildDemo.Walk w) {
                walk(scene, w, mobs);
            } else if (step instanceof BuildDemo.Writ w) {
                writ(scene, w, writs);
            } else if (step instanceof BuildDemo.Groove g) {
                BlockPos pos = new BlockPos(g.at()[0], g.at()[1], g.at()[2]);
                Direction dir = Direction.from3DDataValue(g.face());
                for (int i = 1; i <= g.ticks(); i++) {
                    double drawn = i / (double) g.ticks();
                    scene.addInstruction(ps -> runes(ps).groove(pos, dir, g.lines(), drawn, g.word()));
                    scene.idle(1);
                }
            } else if (step instanceof BuildDemo.Slide sl) {
                slide(scene, sl, mobs);
            } else if (step instanceof BuildDemo.Hang hg) {
                // rf794: an item frame hung on a block's face, holding what a Filter lets through.
                BlockPos pos = new BlockPos(hg.at()[0], hg.at()[1], hg.at()[2]);
                Direction dir = Direction.from3DDataValue(hg.face());
                Item item = ForgeRegistries.ITEMS.getValue(hg.item().contains(":") ? new ResourceLocation(hg.item()) : RelicForge.id(hg.item()));
                scene.world().createEntity(level -> {
                    var f = new net.minecraft.world.entity.decoration.ItemFrame(level, pos.relative(dir), dir);
                    if (item != null) f.setItem(new ItemStack(item), false);
                    return f;
                });
                scene.idle(5);
            } else if (step instanceof BuildDemo.Spin sp) {
                // Create integration: only Create's scene builder can turn a shaft.
                if (PonderHooks.spinner != null) PonderHooks.spinner.spin(scene, select(util, sp.at()), sp.rpm());
                scene.idle(10);
            } else if (step instanceof BuildDemo.Power pw) {
                // rf801: a lever thrown or a lamp lit.
                scene.world().toggleRedstonePower(select(util, pw.at()));
                scene.idle(5);
            }
        }
        scene.markAsFinished();
    }

    /**
     * rf791: a writ taking its new look: cells it didn't have cut one after another, a glyph's grooves running along its
     * dots, the rest changed at once. Worked out as the scene is put together, when the game's glyphs are loaded.
     */
    private static void writ(SceneBuilder scene, BuildDemo.Writ w, java.util.Map<String, String> writs) {
        BlockPos pos = new BlockPos(w.at()[0], w.at()[1], w.at()[2]);
        Direction dir = Direction.from3DDataValue(w.face());
        String[] now = com.jams.relicforge.core.guide.demo.AwlDemo.writ(w.writ(), w.ran());
        String key = pos.asLong() + "/" + w.face();
        java.util.Set<String> had = new java.util.HashSet<>();
        for (String c : cells(writs.getOrDefault(key, ""))) had.add(same(c));
        writs.put(key, now[0]);
        List<String> cells = cells(now[0]);
        List<Integer> fresh = new ArrayList<>();
        // The seal isn't cut: it's the keystone's own rune, there from the start.
        for (int i = 0; i < cells.size(); i++) if (!had.contains(same(cells.get(i))) && !seal(cells.get(i))) fresh.add(i);
        int colour = Integer.parseInt(now[2]);
        if (fresh.isEmpty() || w.ticks() <= 1) {
            scene.addInstruction(ps -> runes(ps).writ(pos, dir, now[0], now[1], colour, -1, 0));
            scene.idle(1);
            return;
        }
        int per = Math.max(1, w.ticks() / fresh.size());
        for (int k = 0; k < fresh.size(); k++) {
            // What's on the wall while the k-th new glyph goes in: the old cells and the new ones cut so far.
            java.util.Set<Integer> later = new java.util.HashSet<>(fresh.subList(k + 1, fresh.size()));
            List<String> shown = new ArrayList<>();
            int cutting = -1;
            for (int i = 0; i < cells.size(); i++) {
                if (later.contains(i)) continue;
                if (i == fresh.get(k)) cutting = shown.size();
                shown.add(cells.get(i));
            }
            String joined = String.join("|", shown);
            int at = cutting;
            for (int t = 1; t <= per; t++) {
                double part = Math.min(1, t / (per * 0.8));
                scene.addInstruction(ps -> runes(ps).writ(pos, dir, joined, "", colour, at, part));
                scene.idle(1);
            }
        }
        scene.addInstruction(ps -> runes(ps).writ(pos, dir, now[0], now[1], colour, -1, 0));
    }

    private static List<String> cells(String encoded) {
        return encoded.isEmpty() ? List.of() : List.of(encoded.split("\\|"));
    }

    private static boolean seal(String cell) {
        String[] q = cell.split(":", 5);
        return q.length == 5 && q[3].equals("s");
    }

    /** A cell's place and stroke ("col:row:mark:look:stroke" less its mark and look): the same glyph however it reads. */
    private static String same(String cell) {
        String[] q = cell.split(":", 5);
        return q.length < 5 ? cell : q[0] + ":" + q[1] + ":" + q[4];
    }

    /** rf795: the scene's runes, or null for a scene that has none (no Runic Awling beats). */
    static PonderRunes runesOf(PonderScene ps) {
        return RUNES.get(ps);
    }

    private static PonderRunes runes(PonderScene ps) {
        PonderRunes r = RUNES.get(ps);
        // A scene played before its runes were set up has nothing to draw on (shouldn't happen: they're its first beat).
        return r != null ? r : new PonderRunes(java.util.Map.of());
    }

    /** rf792: an item sliding along a groove's run, point to point at an even pace, bobbing as a dropped item does. */
    private static void slide(SceneBuilder scene, BuildDemo.Slide sl, java.util.Map<String, ElementLink<EntityElement>> mobs) {
        double[][] pts = sl.points();
        if (pts.length < 2) return;
        Item item = ForgeRegistries.ITEMS.getValue(sl.item().contains(":") ? new ResourceLocation(sl.item()) : RelicForge.id(sl.item()));
        if (item == null) return;
        ElementLink<EntityElement> link = mobs.get(sl.name());
        if (link == null) {
            double[] a = pts[0];
            link = scene.world().createEntity(level -> {
                net.minecraft.world.entity.item.ItemEntity e = new net.minecraft.world.entity.item.ItemEntity(level, a[0], a[1], a[2], new ItemStack(item));
                e.setNoGravity(true);
                e.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                e.setPickUpDelay(32767);
                return e;
            });
            mobs.put(sl.name(), link);
        }
        double total = 0;
        double[] lens = new double[pts.length - 1];
        for (int i = 0; i + 1 < pts.length; i++) {
            lens[i] = Math.sqrt(Math.pow(pts[i + 1][0] - pts[i][0], 2) + Math.pow(pts[i + 1][1] - pts[i][1], 2) + Math.pow(pts[i + 1][2] - pts[i][2], 2));
            total += lens[i];
        }
        ElementLink<EntityElement> it = link;
        for (int t = 1; t <= sl.ticks(); t++) {
            double along = total * t / sl.ticks();
            int seg = 0;
            while (seg < lens.length - 1 && along > lens[seg]) along -= lens[seg++];
            double f = lens[seg] < 1e-9 ? 1 : Math.min(1, along / lens[seg]);
            double[] a = pts[seg], b = pts[seg + 1];
            double x = a[0] + (b[0] - a[0]) * f, y = a[1] + (b[1] - a[1]) * f, z = a[2] + (b[2] - a[2]) * f;
            scene.world().modifyEntity(it, e -> {
                e.setOldPosAndRot();
                e.setPos(x, y, z);
                e.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            });
            scene.idle(1);
        }
    }

    /** A creature walking a straight line a tick at a time, facing where it goes, legs swinging. */
    private static void walk(SceneBuilder scene, BuildDemo.Walk w, java.util.Map<String, ElementLink<EntityElement>> mobs) {
        double[] a = w.from(), b = w.to();
        float yaw = (float) Math.toDegrees(Math.atan2(-(b[0] - a[0]), b[2] - a[2]));
        ElementLink<EntityElement> link = mobs.get(w.name());
        if (link == null) {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(w.entity()));
            if (type == null) return;
            link = scene.world().createEntity(level -> {
                Entity e = type.create(level);
                if (e == null) return null;
                e.setPos(a[0], a[1], a[2]);
                e.setOldPosAndRot();
                face(e, yaw);
                return e;
            });
            mobs.put(w.name(), link);
        }
        ElementLink<EntityElement> mob = link;
        for (int i = 1; i <= w.ticks(); i++) {
            double t = i / (double) w.ticks();
            double x = a[0] + (b[0] - a[0]) * t, y = a[1] + (b[1] - a[1]) * t, z = a[2] + (b[2] - a[2]) * t;
            scene.world().modifyEntity(mob, e -> {
                e.setOldPosAndRot();
                e.setPos(x, y, z);
                face(e, yaw);
                if (e instanceof net.minecraft.world.entity.LivingEntity l) l.walkAnimation.update(0.6f, 0.4f);
            });
            scene.idle(1);
        }
    }

    private static void face(Entity e, float yaw) {
        e.setYRot(yaw);
        e.setYHeadRot(yaw);
        if (e instanceof net.minecraft.world.entity.LivingEntity l) {
            l.yBodyRot = yaw;
            l.yBodyRotO = yaw;
            l.yHeadRotO = yaw;
        }
    }

    private static Selection select(SceneBuildingUtil util, List<int[]> at) {
        Selection sel = null;
        for (int[] p : at) {
            Selection one = util.select().position(p[0], p[1], p[2]);
            sel = sel == null ? one : sel.add(one);
        }
        return sel;
    }

    /** The lens colours in Ponder's palette: free green, counts gold, not counting red. */
    private static PonderPalette palette(int colour) {
        if (colour == ForgeKit.FREE) return PonderPalette.GREEN;
        if (colour == ForgeKit.NOT_COUNTING) return PonderPalette.RED;
        if (colour == ForgeKit.COUNTS) return PonderPalette.OUTPUT;
        return PonderPalette.WHITE;
    }
}
