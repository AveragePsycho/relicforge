package com.jams.relicforge.client.ui;

import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.ui.SettingsArt;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Instrument family. Relic Forge's client settings (plan 08, part 2): every option in {@link ClientConfig#OPTIONS} on one
 * of five tabs, changed with a lever, a slider or a cycling plaque. Opened from the Mods list's Config button and from
 * the cog on the Spatial Core screen. Drawn by {@link SettingsArt}, so the offline preview draws the same thing; this
 * screen feeds it the options and handles input.
 *
 * <p>A change applies at once, so its effect shows behind the screen where it can; the file is written when the screen
 * closes. Sliders take a drag, the scroll wheel and the arrow keys. Defaults resets the open tab only, after a confirm.
 */
public class SettingsScreen extends Screen {
    private static final int W = SettingsArt.W, H = SettingsArt.H;

    /** Lets the Mods list's Config button open this screen. Client side only: called from the mod's constructor on a client. */
    public static void register(net.minecraftforge.fml.ModLoadingContext context) {
        context.registerExtensionPoint(net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new SettingsScreen(parent)));
    }

    private final Screen parent;
    private final long seed = System.identityHashCode(this);
    private SettingsArt.Tab tab = SettingsArt.Tab.EFFECTS;
    private final int[] scroll = new int[SettingsArt.Tab.values().length];
    /** The row arrows and Enter act on (-1 for none); follows the mouse too. */
    private int focus = -1;
    /** The slider row being dragged, or -1. */
    private int dragging = -1;
    private boolean confirm;
    /** Each lever's place, last tick and this tick (0 off, 1 on), so a flipped lever slides over four ticks. */
    private final Map<String, float[]> levers = new HashMap<>();
    /** What the mouse was over last frame, so hovering onto something ticks once. */
    private String lastHover = "";
    private float uiScale = 1;

    public SettingsScreen(Screen parent) {
        super(Component.translatable(SettingsArt.TITLE));
        this.parent = parent;
    }

    @Override
    protected void init() {
        uiScale = Math.min(1f, Math.min((width - 8) / (float) W, (height - 8) / (float) H));
        if (uiScale < 1) {
            width = (int) Math.ceil(width / uiScale);
            height = (int) Math.ceil(height / uiScale);
        }
        for (ClientConfig.Option o : ClientConfig.OPTIONS) {
            if (o.kind() != SettingsArt.Kind.TOGGLE) continue;
            float at = o.row(0).on() ? 1 : 0;
            levers.put(o.name(), new float[] {at, at});
        }
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    private List<ClientConfig.Option> options() {
        return ClientConfig.options(tab);
    }

    private SettingsArt.View view(int mx, int my, float partial) {
        List<SettingsArt.Row> rows = new ArrayList<>();
        for (ClientConfig.Option o : options()) {
            float[] l = levers.get(o.name());
            rows.add(o.row(l == null ? 0 : l[0] + (l[1] - l[0]) * partial));
        }
        return new SettingsArt.View(tab, rows, scroll[tab.ordinal()], focus, confirm, mx, my);
    }

    private SettingsArt.Hover hover(double rawX, double rawY) {
        return SettingsArt.hit(view((int) (rawX / uiScale), (int) (rawY / uiScale), 0), left(), top());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        for (ClientConfig.Option o : ClientConfig.OPTIONS) {
            float[] l = levers.get(o.name());
            if (l == null) continue;
            float target = o.row(0).on() ? 1 : 0;
            l[0] = l[1];
            l[1] = target > l[1] ? Math.min(target, l[1] + 0.25f) : Math.max(target, l[1] - 0.25f);
        }
    }

    // --- drawing -------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int rawX, int rawY, float partialTick) {
        renderBackground(g);
        g.pose().pushPose();
        g.pose().scale(uiScale, uiScale, 1);
        int mx = (int) (rawX / uiScale), my = (int) (rawY / uiScale);
        SettingsArt.Hover h = SettingsArt.draw(new GuiCanvas(g, mx, my, uiScale), view(mx, my, partialTick), left(), top(), seed);
        g.pose().popPose();
        if (!confirm && h.row() >= 0) focus = h.row();
        // Hovering onto something that can be pressed ticks once.
        String key = h.pressable() ? h.part() + ":" + h.tab() + ":" + h.row() : "";
        if (!key.isEmpty() && !key.equals(lastHover)) UiSounds.tick(0, 1);
        lastHover = key;
    }

    // --- input ---------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double rawX, double rawY, int button) {
        SettingsArt.Hover h = hover(rawX, rawY);
        if (confirm) {
            if (h.part() == SettingsArt.Part.RESET) resetTab();
            else UiSounds.click(1.1f);
            confirm = false;
            return true;
        }
        switch (h.part()) {
            case TAB -> {
                SettingsArt.Tab to = SettingsArt.Tab.values()[h.tab()];
                if (to != tab) {
                    tab = to;
                    focus = -1;
                    UiSounds.click(0.9f);
                }
                return true;
            }
            case DEFAULTS -> {
                confirm = true;
                UiSounds.click(0.7f);
                return true;
            }
            case CONTROL -> {
                press(h.row(), button == 1 ? -1 : 1, rawX);
                return true;
            }
            default -> {
                return super.mouseClicked(rawX, rawY, button);
            }
        }
    }

    /** A press on a row's control: flips a lever, cycles a plaque ({@code dir} -1 goes back), grabs a slider. */
    private void press(int row, int dir, double rawX) {
        List<ClientConfig.Option> opts = options();
        if (row < 0 || row >= opts.size()) return;
        ClientConfig.Option o = opts.get(row);
        SettingsArt.Row r = o.row(0);
        focus = row;
        switch (r.kind()) {
            case TOGGLE -> {
                o.set(r.on() ? 0 : 1);
                UiSounds.click(r.on() ? 0.85f : 1.05f);
            }
            case CYCLE -> {
                o.set(r.value() + dir);
                UiSounds.click(1.1f);
            }
            case SLIDER -> {
                dragging = row;
                slide(o, SettingsArt.sliderValue(r, left(), (int) (rawX / uiScale)));
            }
        }
    }

    /** Moves a slider, ticking higher the further up its range it goes. */
    private void slide(ClientConfig.Option o, double v) {
        SettingsArt.Row r = o.row(0);
        double to = SettingsArt.snap(r, v);
        if (to == r.value()) return;
        o.set(to);
        UiSounds.tick((int) Math.round(SettingsArt.share(r, to) * 10), 11);
    }

    @Override
    public boolean mouseDragged(double rawX, double rawY, int button, double dx, double dy) {
        List<ClientConfig.Option> opts = options();
        if (dragging >= 0 && dragging < opts.size()) {
            ClientConfig.Option o = opts.get(dragging);
            slide(o, SettingsArt.sliderValue(o.row(0), left(), (int) (rawX / uiScale)));
            return true;
        }
        return super.mouseDragged(rawX, rawY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double rawX, double rawY, int button) {
        dragging = -1;
        return super.mouseReleased(rawX, rawY, button);
    }

    @Override
    public boolean mouseScrolled(double rawX, double rawY, double delta) {
        if (confirm) return true;
        SettingsArt.Hover h = hover(rawX, rawY);
        List<ClientConfig.Option> opts = options();
        if (h.part() == SettingsArt.Part.CONTROL && opts.get(h.row()).kind() == SettingsArt.Kind.SLIDER) {
            ClientConfig.Option o = opts.get(h.row());
            slide(o, SettingsArt.nudge(o.row(0), (int) Math.signum(delta)));
            return true;
        }
        int t = tab.ordinal();
        scroll[t] = Math.max(0, Math.min(SettingsArt.maxScroll(opts.size()), scroll[t] - (int) Math.signum(delta)));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (confirm) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) resetTab();
            else UiSounds.click(1.1f);
            confirm = false;
            return true;
        }
        if (minecraft != null && minecraft.options.keyInventory.matches(key, scanCode)) {
            onClose();
            return true;
        }
        List<ClientConfig.Option> opts = options();
        switch (key) {
            case GLFW.GLFW_KEY_TAB -> {
                int n = SettingsArt.Tab.values().length;
                tab = SettingsArt.Tab.values()[Math.floorMod(tab.ordinal() + (hasShiftDown() ? -1 : 1), n)];
                focus = -1;
                UiSounds.click(0.9f);
                return true;
            }
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> {
                if (opts.isEmpty()) return true;
                focus = focus < 0 ? 0 : Math.floorMod(focus + (key == GLFW.GLFW_KEY_DOWN ? 1 : -1), opts.size());
                int t = tab.ordinal();
                if (focus < scroll[t]) scroll[t] = focus;
                if (focus >= scroll[t] + SettingsArt.VISIBLE) scroll[t] = focus - SettingsArt.VISIBLE + 1;
                UiSounds.tick(0, 1);
                return true;
            }
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT -> {
                if (focus < 0 || focus >= opts.size()) return true;
                ClientConfig.Option o = opts.get(focus);
                int dir = key == GLFW.GLFW_KEY_RIGHT ? 1 : -1;
                switch (o.kind()) {
                    case SLIDER -> slide(o, SettingsArt.nudge(o.row(0), dir * (hasShiftDown() ? 5 : 1)));
                    case TOGGLE -> {
                        if (o.row(0).on() != (dir > 0)) press(focus, dir, 0);
                    }
                    case CYCLE -> press(focus, dir, 0);
                }
                return true;
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                if (focus >= 0 && focus < opts.size() && opts.get(focus).kind() != SettingsArt.Kind.SLIDER) press(focus, 1, 0);
                return true;
            }
            default -> {
                return super.keyPressed(key, scanCode, modifiers);
            }
        }
    }

    /** Puts the open tab's options back to how the mod ships. */
    private void resetTab() {
        for (ClientConfig.Option o : options()) o.reset();
        UiSounds.click(0.6f);
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        ClientConfig.save();
        super.removed();
    }
}
