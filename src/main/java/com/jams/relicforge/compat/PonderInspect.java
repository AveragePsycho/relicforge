package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.guide.demo.InspectText;
import com.jams.relicforge.core.guide.visual.WritDemo;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * rf795 (Jams 2026-11-09): Ponder's identify mode names what's carved. Pointing at a carved block adds its runes under the
 * block's name (each with what it does); pointing at a writ names the glyph under the cursor, its grade and what it does,
 * and lights its cell. Ponder keeps the hovered block in PonderUI's private fields, so they're read by reflection: a
 * Ponder that renames them just shows its own tooltip, as before.
 */
final class PonderInspect {
    private PonderInspect() {}

    private static Field identify, item, block, tags;
    private static boolean broken;
    /** The tooltip stack Ponder shows this frame, and the lines that go under it. */
    private static ItemStack shown;
    private static List<Component> lines = List.of();

    static void register() {
        try {
            identify = field("identifyMode");
            item = field("hoveredTooltipItem");
            block = field("hoveredBlockPos");
        } catch (ReflectiveOperationException | RuntimeException ex) {
            RelicForge.LOGGER.warn("Ponder: identify mode won't name runes ({})", ex.toString());
            return;
        }
        try {
            tags = field("tagButtons");
            MinecraftForge.EVENT_BUS.addListener(PonderInspect::layout);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            RelicForge.LOGGER.warn("Ponder: topic buttons stay in one column ({})", ex.toString());
        }
        MinecraftForge.EVENT_BUS.addListener(PonderInspect::frame);
        MinecraftForge.EVENT_BUS.addListener(PonderInspect::tooltip);
    }

    private static Field field(String name) throws NoSuchFieldException {
        Field f = PonderUI.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    /** rf802: a Ponder screen's topic buttons, wrapped into columns where one would run into the bottom bar. */
    private static void layout(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PonderUI ui)) return;
        try {
            if (!(tags.get(ui) instanceof List<?> buttons)) return;
            for (int i = 0; i < buttons.size(); i++) {
                if (!(buttons.get(i) instanceof net.minecraft.client.gui.components.AbstractWidget w)) continue;
                int[] at = com.jams.relicforge.core.guide.demo.Inspect.tagSpot(i, buttons.size(), ui.height);
                w.setX(at[0]);
                w.setY(at[1]);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            RelicForge.LOGGER.warn("Ponder: topic buttons stay in one column ({})", ex.toString());
        }
    }

    /** Each frame of a Ponder screen: what identify mode points at, made ready for the tooltip. */
    private static void frame(ScreenEvent.Render.Pre event) {
        if (broken || !(event.getScreen() instanceof PonderUI ui)) return;
        shown = null;
        lines = List.of();
        try {
            PonderScene scene = ui.getActiveScene();
            PonderRunes runes = scene == null ? null : PonderScenes.runesOf(scene);
            if (runes == null) return;
            if (!identify.getBoolean(ui)) {
                runes.unlook();
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            var w = mc.getWindow();
            double mx = mc.mouseHandler.xpos() * w.getGuiScaledWidth() / w.getScreenWidth();
            double my = mc.mouseHandler.ypos() * w.getGuiScaledHeight() / w.getScreenHeight();
            Vec3 a = scene.getTransform().screenToScene(mx, my, 1000, 0), b = scene.getTransform().screenToScene(mx, my, -100, 0);
            Object look = runes.look(new double[] {a.x, a.y, a.z}, new double[] {b.x, b.y, b.z}, (BlockPos) block.get(ui));
            List<InspectText.Line> text = look instanceof PonderRunes.WritLook wl
                    ? InspectText.writ(wl.cells(), wl.cell(), wl.u(), wl.v(), WritDemo.runes(), WritDemo.writs())
                    : look instanceof PonderRunes.FaceLook fl ? InspectText.face(fl.strokes(), fl.near(), fl.word(), WritDemo.runes()) : List.of();
            if (text.isEmpty()) return;
            ItemStack stack = (ItemStack) item.get(ui);
            if (stack == null || stack.isEmpty()) {
                // The base plate's blocks have no tooltip of their own in Ponder: give the carved one its block's.
                BlockPos pos = (BlockPos) block.get(ui);
                var it = scene.getWorld().getBlockState(pos).getBlock().asItem();
                stack = new ItemStack(it == Items.AIR ? Items.STONE : it);
                item.set(ui, stack);
            }
            shown = stack;
            lines = components(text, mc);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            broken = true; // a Ponder we don't match: leave its identify mode as it is
            RelicForge.LOGGER.warn("Ponder: identify mode won't name runes ({})", ex.toString());
        }
    }

    /** The carved block's lines, under its name in the tooltip Ponder draws. */
    private static void tooltip(ItemTooltipEvent event) {
        if (shown == null || event.getItemStack() != shown || lines.isEmpty()) return;
        if (!(Minecraft.getInstance().screen instanceof PonderUI)) return;
        event.getToolTip().addAll(lines);
    }

    private static List<Component> components(List<InspectText.Line> text, Minecraft mc) {
        List<Component> out = new ArrayList<>();
        for (InspectText.Line l : text) {
            Object[] args = new Object[l.args().size()];
            for (int i = 0; i < args.length; i++) {
                String a = l.args().get(i);
                args[i] = a.startsWith("=") ? Component.literal(a.substring(1)) : Component.translatable(a);
            }
            MutableComponent c = Component.translatable(l.key(), args);
            switch (l.kind()) {
                case NAME -> out.add(c.withStyle(ChatFormatting.GOLD));
                case GRADE -> out.add(c.withStyle(ChatFormatting.DARK_AQUA));
                case LIST -> out.add(Component.literal("  ").append(c).withStyle(ChatFormatting.GRAY));
                case TEXT, WARN -> {
                    ChatFormatting colour = l.kind() == InspectText.Kind.WARN ? ChatFormatting.RED : ChatFormatting.GRAY;
                    for (var part : mc.font.getSplitter().splitLines(c, 180, Style.EMPTY))
                        out.add(Component.literal(part.getString()).withStyle(colour));
                }
            }
        }
        return out;
    }
}
