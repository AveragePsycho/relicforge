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
        // rf789: Runic Awling's scenes, filed under the Awl.
        Item awl = ForgeRegistries.ITEMS.getValue(RelicForge.id("artifact_awl"));
        var runes = helper.registerTag("runic_awling").title("Runic Awling").description("Carving rune arrays with an Awl, and what they do").addToIndex();
        if (awl != null) runes.item(awl, true, false);
        runes.register();
        for (String filed : List.of("workshop", "runic_awling")) {
            var add = helper.addToTag(RelicForge.id(filed));
            List<ResourceLocation> seen = new ArrayList<>();
            for (BuildDemo demo : BuildDemo.scenes()) {
                if (!demo.tag().equals(filed)) continue;
                ResourceLocation core = RelicForge.id(demo.component());
                if (!seen.contains(core) && ForgeRegistries.ITEMS.containsKey(core)) {
                    seen.add(core);
                    add.add(core);
                }
            }
        }
    }

    /** rf789: each scene's runes (the element drawing them), made afresh each time the scene starts. */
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
        boolean carves = demo.steps().stream().anyMatch(st -> st instanceof BuildDemo.Carve || st instanceof BuildDemo.Pour);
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
        java.util.Map<String, ElementLink<EntityElement>> mobs = new java.util.HashMap<>();
        scene.configureBasePlate(0, 0, demo.plate());
        if (demo.plate() > 7) scene.scaleSceneView(7f / demo.plate());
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
            }
        }
        scene.markAsFinished();
    }

    private static PonderRunes runes(PonderScene ps) {
        PonderRunes r = RUNES.get(ps);
        // A scene played before its runes were set up has nothing to draw on (shouldn't happen: they're its first beat).
        return r != null ? r : new PonderRunes(java.util.Map.of());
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
