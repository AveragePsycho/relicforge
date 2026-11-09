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
        for (BuildDemo demo : BuildDemo.all()) {
            List<ResourceLocation> components = items(demo);
            if (components.isEmpty()) continue;
            helper.forComponents(components).addStoryBoard(RelicForge.id(demo.id()), (scene, util) -> play(demo, scene, util), WORKSHOP);
        }
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        Item icon = ForgeRegistries.ITEMS.getValue(RelicForge.id("relic_forge"));
        var tag = helper.registerTag("workshop").title("Workshop").description("Building out Relicforge's forge stations, kilns and foundries").addToIndex();
        if (icon != null) tag.item(icon, true, false);
        tag.register();
        var add = helper.addToTag(WORKSHOP);
        List<ResourceLocation> seen = new ArrayList<>();
        for (BuildDemo demo : BuildDemo.all()) {
            ResourceLocation core = RelicForge.id(demo.component());
            if (!seen.contains(core) && ForgeRegistries.ITEMS.containsKey(core)) {
                seen.add(core);
                add.add(core);
            }
        }
    }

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
            }
        }
        scene.markAsFinished();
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
