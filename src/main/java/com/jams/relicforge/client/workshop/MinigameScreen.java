package com.jams.relicforge.client.workshop;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.ui.FitButton;
import com.jams.relicforge.client.ui.WorkshopSkin;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Instrument family. What every crafting minigame screen shares, the forge's ({@link WorkshopScreen}) and the alchemy lab's
 * (rf113, {@code client.alchemy.LabScreen}): the panel, the title and the hint line, a local shake for hits,
 * sounds, the optional Skip button, and closing once the result is sent. The game itself never pauses: the
 * world goes on around the player. Walking away, or losing the work from the hand, closes it with no result, and
 * so does Escape; for the forge that counts as leaving the stage (rf486, {@link #sendLeave}). Since P13 the first Escape
 * only asks (a small Leave / Stay plaque over the panel, the game held meanwhile); a second Escape or Leave leaves.
 *
 * A finished game shows its results card (rf191: a grade, where the score came from and what cost points, and the
 * personal best, see {@link Bests}) until the player clicks or presses a key. A practice run (sneak with an empty
 * hand at the station) plays the same game on a made-up work and sends nothing back.
 *
 * The panel and the hint strip under it shrink to fit small windows and large GUI scales: the
 * whole screen is drawn at {@link #uiScale} in a virtual space, and mouse input is mapped into it
 * before the subclasses see it (they handle {@link #clicked}, {@link #dragged}, {@link #released}
 * and {@link #scrolled}, never the raw mouse methods).
 */
public abstract class MinigameScreen extends Screen {
    // The Spatial Core's walnut and brass (rf310; was a purple slate).
    protected static final int PANEL = WorkshopSkin.WALNUT, PANEL_EDGE = ForgeFrame.BRASS_DARK, TEXT = ForgeFrame.INK, MUTED = ForgeFrame.MUTED;
    // Workshop review (2026-11-13): the Forge Kit names these; every station screen takes them from here.
    protected static final int GOOD = com.jams.relicforge.core.ui.ForgeKit.GOOD, WARN = com.jams.relicforge.core.ui.ForgeKit.WARN, BAD = com.jams.relicforge.core.ui.ForgeKit.BAD, EMBER = com.jams.relicforge.core.ui.ForgeKit.ACCENT, DEEP = ForgeFrame.FIELD;
    /** A bar's or gauge's frame, an empty pip or track, and a dark well inside a frame. */
    protected static final int FRAME = ForgeFrame.BRASS_DARK, TRACK = ForgeFrame.PLATE, WELL = WorkshopSkin.WELL;

    /** The station tier's window times the accessibility setting. */
    protected final double window;
    protected int panelW = 260, panelH = 210, px, py;
    /** Room under the panel for the hint and the aids line. */
    private static final int STRIP = 68;
    /** Hover text for buttons, drawn inside the scaled space (vanilla Tooltips would land unscaled). */
    private final java.util.Map<Button, Component> tips = new java.util.HashMap<>();
    private float uiScale = 1;
    private float shake;
    private int ticks, closeIn = -1;
    protected Component outcome;
    private boolean sent;
    /** The results card once the game is over (rf191), and how the personal best went. */
    private com.jams.relicforge.core.workshop.StageReport report;
    private double bestBefore = -1;
    private boolean newBest;
    private int reportAt;
    /** P13: the first Escape shows the Leave / Stay plaque; the game holds while it's up. */
    private boolean confirming;
    private int confirmX, confirmY, confirmW, confirmH;

    protected MinigameScreen(Component title, double window) {
        super(title);
        this.window = window * ClientConfig.forgeWindow();
    }

    /** Where the station is: walking more than 8 blocks away closes the screen. */
    protected abstract net.minecraft.core.BlockPos stationPos();

    /** Whether the work is still in the hand the stage was opened with. */
    protected abstract boolean holding(net.minecraft.world.item.ItemStack inHand);

    /** The hand the work is in. */
    protected abstract InteractionHand hand();

    /** How to play, under the panel. */
    protected abstract Component hint();

    /** What widened the window, under the hint. */
    protected abstract List<Component> aids();

    /** Tells the server the player skipped (accessibility). */
    protected abstract void sendSkip();

    /**
     * The game closed before it sent a result (rf486: leaving counts, so Escape is no free second try). The forge and
     * (rf487) the alchemy lab tell the server.
     */
    protected void sendLeave() {
    }

    /**
     * P13: whether leaving now would burn a carried Phoenix Cinder to save the stage (the work is worth saving, see
     * {@code core.workshop.Cinders}, this stage hasn't been retried and a cinder is in the inventory). Said on the
     * Leave plaque.
     */
    protected boolean cinderWouldSave() {
        return false;
    }

    /** P13: whether a carried cinder would burn for {@code rarity} / a relic job, and one is carried. */
    protected static boolean carriesCinderFor(com.jams.relicforge.core.relic.Rarity rarity, boolean relic) {
        var p = Minecraft.getInstance().player;
        return p != null && com.jams.relicforge.core.workshop.Cinders.worthSaving(rarity, relic)
                && p.getInventory().contains(new net.minecraft.world.item.ItemStack(com.jams.relicforge.registry.ModItems.PHOENIX_CINDER.get()));
    }

    /** A practice run: nothing is held, nothing is sent (rf191). */
    protected boolean practice() {
        return false;
    }

    @Override
    protected void init() {
        tips.clear();
        uiScale = Math.min(1f, Math.min((width - 8) / (float) panelW, (height - 8) / (float) (panelH + STRIP)));
        if (uiScale < 1) {
            width = (int) Math.ceil(width / uiScale);
            height = (int) Math.ceil(height / uiScale);
        }
        px = (width - panelW) / 2;
        py = Math.max(4, (height - panelH - STRIP) / 2);
        if (ClientConfig.forgeSkip() && !practice()) {
            addRenderableWidget(button(Component.translatable("screen.relicforge.workshop.skip"), b -> skip(), px + panelW - 74, py + 4, 68, 14));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** A button whose label wraps or shortens to fit it (see {@link FitButton}). */
    protected static Button button(Component label, Button.OnPress press, int x, int y, int w, int h) {
        return new FitButton(x, y, w, h, label, press);
    }

    /** Shows {@code text} while the mouse is over {@code button}. */
    protected Button tip(Button button, Component text) {
        tips.put(button, text);
        return button;
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
        shake *= 0.7f;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (closeIn >= 0) {
            if (--closeIn <= 0) onClose();
            return;
        }
        boolean far = mc.player.distanceToSqr(Vec3.atCenterOf(stationPos())) > 8 * 8;
        // Once the result is in, the card stays up even though the work may have changed in the hand.
        if (far || !sent && !practice() && !holding(mc.player.getItemInHand(hand()))) {
            onClose();
            return;
        }
        if (report != null) return;
        if (!holdGame() && !confirming) tickGame();
    }

    protected abstract void tickGame();

    /** Minigame visual pass: whether the game is played in the bench frame's sunken scene (the forge's games are). */
    protected boolean benchScene() {
        return false;
    }

    /**
     * The surface laid under {@link #drawGame} in the bench scene, for screens whose game doesn't paint its own scene
     * (null for those that do).
     */
    protected com.jams.relicforge.core.workshop.bench.Surfaces.Kind sceneSurface() {
        return null;
    }

    /** The scene box (x, y, w, h) the game draws in when {@link #benchScene}. */
    protected int[] scene() {
        return com.jams.relicforge.core.workshop.bench.BenchFrame.scene(px, py, panelW, panelH);
    }

    /** The screen's canvas for the bench views (core.workshop.view), at the current mouse. */
    protected com.jams.relicforge.client.guide.GuiCanvas canvas(GuiGraphics g, int mouseX, int mouseY) {
        return new com.jams.relicforge.client.guide.GuiCanvas(g, mouseX, mouseY, uiScale);
    }

    /** rf516: true while something plays before the game starts (the forge's twist wheel): the game doesn't tick. */
    protected boolean holdGame() {
        return false;
    }

    /** rf516: drawn over the game, under the results card (the forge's twist wheel and badge). */
    protected void drawOverlay(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    /** rf516: an extra line for the strip under the panel, or null, and its colour. */
    protected Component stripLine() {
        return null;
    }

    protected int stripColour() {
        return WARN;
    }

    protected int ticks() {
        return ticks;
    }

    protected boolean finished() {
        return sent;
    }

    // --- results and feedback ----------------------------------------------------------------

    /**
     * Marks the result sent (once): shows {@code outcomeText} and closes shortly after. False if it was already sent.
     */
    protected boolean markSent(boolean disaster, Component outcomeText) {
        if (sent) return false;
        sent = true;
        outcome = outcomeText;
        closeIn = disaster ? 40 : 25;
        return true;
    }

    /**
     * {@link #markSent} with a results card: the card shows after a short beat and stays until the player clicks or
     * presses a key (or a while passes). {@code game} names the personal best it counts towards.
     */
    protected boolean markSent(boolean disaster, Component outcomeText, com.jams.relicforge.core.workshop.StageReport card, String game) {
        if (!markSent(disaster, outcomeText)) return false;
        if (card == null) return true;
        report = card;
        reportAt = ticks + 12;
        bestBefore = Bests.best(game);
        newBest = !disaster && Bests.record(game, card.score());
        closeIn = 20 * 20;
        return true;
    }

    /** The card is up: any click or key (but Escape, which closes as always) puts it away. */
    private boolean dismissCard() {
        if (report == null || ticks < reportAt + 6) return false;
        onClose();
        return true;
    }

    @Override
    public void removed() {
        super.removed();
        if (!sent && !practice()) {
            sent = true;
            sendLeave();
        }
    }

    private void skip() {
        if (sent) return;
        sent = true;
        sendSkip();
        onClose();
    }

    protected void sound(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    /** A hit: the panel jolts and the camera shakes. */
    protected void hit(float strength) {
        shake = Math.max(shake, strength * 6);
        ScreenFx.shake(strength * 0.5f, 6);
    }

    // --- drawing ------------------------------------------------------------------------------

    // --- input, mapped into the scaled space -------------------------------------------------------

    /**
     * Whether a game is running that leaving would cost (false: Escape just closes, no Leave / Stay). Screens with a setup
     * step that nothing rides on yet (the Casting Forge before Melt) say false there.
     */
    protected boolean underway() {
        return true;
    }

    /** P13: Escape before a result asks first; true when it was taken here. */
    private boolean askLeave() {
        if (sent || practice() || report != null || !underway()) return false;
        if (confirming) {
            onClose();
        } else {
            confirming = true;
            UiSounds.click(0.7f, 0.5f);
        }
        return true;
    }

    private void stay() {
        confirming = false;
        UiSounds.click(1.1f, 0.4f);
    }

    /** The Leave / Stay plaque, centred on the panel over a dimmed game. */
    private void drawConfirm(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(px, py, px + panelW, py + panelH, ForgeKit.Workshop.DIM);
        Component title = Component.translatable("screen.relicforge.workshop.leave");
        Component line = Component.translatable(cinderWouldSave() ? "screen.relicforge.workshop.leave.cinder" : "screen.relicforge.workshop.leave.botched");
        List<net.minecraft.util.FormattedCharSequence> lines = font.split(line, Math.min(200, panelW - 36));
        int w = Math.min(panelW - 20, Math.max(150, lines.stream().mapToInt(font::width).max().orElse(0) + 24));
        int h = 44 + lines.size() * 10;
        int x = px + (panelW - w) / 2, y = py + (panelH - h) / 2;
        confirmX = x; confirmY = y; confirmW = w; confirmH = h;
        ForgeFrame.window(g::fill, x, y, w, h, 7);
        text(g, title, x + 10, y + 7, w - 20, cinderWouldSave() ? EMBER : WARN);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + 10, y + 19 + i * 10, MUTED, false);
        int by = y + h - 18, bw = (w - 30) / 2;
        confirmButton(g, Component.translatable("screen.relicforge.workshop.leave.go"), x + 10, by, bw, mouseX, mouseY, BAD);
        confirmButton(g, Component.translatable("screen.relicforge.workshop.leave.stay"), x + 20 + bw, by, bw, mouseX, mouseY, GOOD);
    }

    private void confirmButton(GuiGraphics g, Component label, int x, int y, int w, int mouseX, int mouseY, int accent) {
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 13;
        ForgeFrame.plaque(g::fill, x, y, w, 13, over ? accent : ForgeFrame.BRASS_DARK);
        int lw = Math.min(w - 6, font.width(label));
        text(g, label, x + (w - lw) / 2, y + 3, w - 6, over ? ForgeKit.WHITE : TEXT);
    }

    /**
     * P13: every key goes through here before the screen (and its subclass's own keys, Space for a strike, A/D for a
     * pace) sees it: Escape before a result asks first, and while the plaque is up Escape or Enter leaves and any
     * other key stays.
     */
    private boolean interceptKey(int key) {
        if (report != null) return false;
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) return askLeave();
        if (!confirming) return false;
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) onClose();
        else stay();
        return true;
    }

    /** Escape's way out (plan 08: the inventory key goes the same way): true when the Leave / Stay plaque took it. */
    public boolean escape() {
        return interceptKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
    }

    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = com.jams.relicforge.RelicForge.MODID, value = net.minecraftforge.api.distmarker.Dist.CLIENT)
    public static final class Keys {
        private Keys() {}

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void onKey(net.minecraftforge.client.event.ScreenEvent.KeyPressed.Pre event) {
            if (event.getScreen() instanceof MinigameScreen m && m.interceptKey(event.getKeyCode())) event.setCanceled(true);
        }
    }

    /** A click while the plaque is up: Leave or Stay (anywhere else is Stay). */
    private boolean confirmClicked(double x, double y) {
        int by = confirmY + confirmH - 18, bw = (confirmW - 30) / 2;
        if (y >= by && y < by + 13 && x >= confirmX + 10 && x < confirmX + 10 + bw) onClose();
        else stay();
        return true;
    }

    @Override
    public final boolean mouseClicked(double x, double y, int button) {
        if (report != null) return dismissCard() || true;
        if (confirming) return confirmClicked(x / uiScale, y / uiScale);
        return clicked(x / uiScale, y / uiScale, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (report != null && key != org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) return dismissCard() || true;
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public final boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return dragged(x / uiScale, y / uiScale, button, dx / uiScale, dy / uiScale);
    }

    @Override
    public final boolean mouseReleased(double x, double y, int button) {
        return released(x / uiScale, y / uiScale, button);
    }

    @Override
    public final boolean mouseScrolled(double x, double y, double delta) {
        return scrolled(x / uiScale, y / uiScale, delta);
    }

    @Override
    public final void mouseMoved(double x, double y) {
        super.mouseMoved(x / uiScale, y / uiScale);
    }

    protected boolean clicked(double x, double y, int button) {
        return super.mouseClicked(x, y, button);
    }

    protected boolean dragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(x, y, button, dx, dy);
    }

    protected boolean released(double x, double y, int button) {
        return super.mouseReleased(x, y, button);
    }

    protected boolean scrolled(double x, double y, double delta) {
        return super.mouseScrolled(x, y, delta);
    }

    @Override
    public void render(GuiGraphics g, int rawX, int rawY, float partialTick) {
        g.pose().pushPose();
        g.pose().scale(uiScale, uiScale, 1);
        int mouseX = (int) (rawX / uiScale), mouseY = (int) (rawY / uiScale);
        renderBackground(g);
        int ox = shake > 0.3f ? (int) ((Math.random() - 0.5) * shake) : 0;
        int oy = shake > 0.3f ? (int) ((Math.random() - 0.5) * shake) : 0;
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0);
        // The title, in brass with its rule, stopping short of the Skip button when there is one.
        int ruleTo = px + panelW - (ClientConfig.forgeSkip() && !practice() ? 80 : 10);
        com.jams.relicforge.client.guide.GuiCanvas gc = new com.jams.relicforge.client.guide.GuiCanvas(g, mouseX, mouseY, uiScale);
        if (benchScene()) {
            // Minigame visual pass: the bench frame, its nameplate and the sunken scene the game is played in.
            com.jams.relicforge.core.workshop.bench.BenchFrame.panel(gc, px, py, panelW, panelH,
                    "=" + font.plainSubstrByWidth(title.getString(), Math.max(20, ruleTo - px - 30)), ruleTo, getClass().getSimpleName().hashCode());
            int[] s = scene();
            gc.clip(s[0], s[1], s[2], s[3]);
            com.jams.relicforge.core.workshop.bench.Surfaces.Kind under = sceneSurface();
            if (under != null) {
                // Screens without a scene of their own still stand on the bench's shared surface and lamp light.
                int seed = getClass().getSimpleName().hashCode() & 0xFFF;
                com.jams.relicforge.core.workshop.bench.Surfaces.fill(gc, under, s[0], s[1], s[2], s[3], seed);
                com.jams.relicforge.core.workshop.bench.Surfaces.light(gc, s[0], s[1], s[2], s[3], 0.45, s[0] + s[2] / 2.0, s[1], 170, ForgeKit.Workshop.LAMP);
            }
            drawGame(g, mouseX, mouseY, partialTick);
            gc.unclip();
            com.jams.relicforge.core.workshop.bench.BenchFrame.bezelShade(gc, s);
        } else {
            WorkshopSkin.window(g, px, py, panelW, panelH, getClass().getSimpleName().hashCode());
            WorkshopSkin.heading(g, font, Component.literal(font.plainSubstrByWidth(title.getString(), Math.max(20, ruleTo - px - 12))), px + 8, py + 7, ruleTo);
            drawGame(g, mouseX, mouseY, partialTick);
        }
        drawOverlay(g, mouseX, mouseY, partialTick);
        if (confirming && !sent) {
            drawConfirm(g, mouseX, mouseY);
        } else if (report != null && ticks >= reportAt) {
            drawCard(g, partialTick);
        } else if (outcome != null) {
            int w = font.width(outcome);
            ForgeFrame.plaque(g::fill, px + panelW / 2 - w / 2 - 6, py + panelH - 30, w + 12, 16, ForgeFrame.BRASS);
            g.drawString(font, outcome, px + panelW / 2 - w / 2, py + panelH - 26, ForgeFrame.INK, false);
        }
        g.pose().popPose();
        drawStrip(g);
        super.render(g, mouseX, mouseY, partialTick);
        // Tooltips sit under the hovered button (vanilla's follow the mouse and, in the scaled
        // space, land in the wrong place, over the canvas). A shortened label shows in full.
        for (var r : renderables) {
            if (!(r instanceof Button b) || !b.visible || !b.isMouseOver(mouseX, mouseY)) continue;
            Component text = tips.get(b);
            if (text == null && b instanceof FitButton f && f.truncated()) text = b.getMessage();
            if (text != null) FitButton.tooltip(g, font, text, b.getX(), b.getY(), b.getWidth(), b.getHeight(), width, height);
            break;
        }
        g.pose().popPose();
    }

    /** The results card over the panel: the grade, the lines, the personal best. */
    private void drawCard(GuiGraphics g, float partialTick) {
        float in = Math.min(1, (ticks - reportAt + partialTick) / 6f);
        g.fill(px, py, px + panelW, py + panelH, ForgeKit.alpha(ForgeKit.Workshop.FADE, (int) (in * 0xB0)));
        int w = Math.min(panelW - 24, 220), lines = report.lines().size();
        int h = 66 + lines * 11, x = px + (panelW - w) / 2, y = py + Math.max(6, (panelH - h) / 2) + (int) ((1 - in) * 10);
        ForgeFrame.window(g::fill, x, y, w, h, report.grade().hashCode());
        String grade = report.grade();
        int gc = switch (grade) {
            case "S" -> ForgeKit.Workshop.GRADE_S;
            case "A" -> GOOD;
            case "B" -> ForgeKit.Workshop.GRADE_B;
            case "C" -> WARN;
            default -> BAD;
        };
        // The grade, struck into a brass seal, with the score beside it.
        com.jams.relicforge.core.workshop.bench.BenchFrame.seal(com.jams.relicforge.client.guide.GuiCanvas.fills(g), grade, x + 22, y + 20, gc, in);
        int tx = x + 42;
        text(g, Component.translatable("report.relicforge.title", title), tx, y + 9, w - 46, TEXT);
        text(g, Component.translatable("report.relicforge.score", Math.round(report.score() * 100) + "%"), tx, y + 21, w - 46, gc);
        ForgeFrame.rule(g::fill, x + 8, x + w - 8, y + 36);
        for (int i = 0; i < lines; i++) {
            var l = report.lines().get(i);
            int c = switch (l.tone()) {
                case GOOD -> GOOD;
                case FAIR -> WARN;
                case POOR -> BAD;
                case PLAIN -> TEXT;
            };
            g.fill(x + 10, y + 43 + i * 11, x + 13, y + 46 + i * 11, c);
            text(g, line(l), x + 17, y + 41 + i * 11, w - 24, TEXT);
        }
        int by = y + 44 + lines * 11;
        Component best = newBest ? Component.translatable(bestBefore < 0 ? "report.relicforge.first" : "report.relicforge.new_best",
                bestBefore < 0 ? "" : Math.round(bestBefore * 100) + "%")
                : Component.translatable("report.relicforge.best", Math.round(bestBefore * 100) + "%", com.jams.relicforge.core.workshop.StageReport.grade(bestBefore));
        text(g, best, x + 10, by, w - 20, newBest ? ForgeKit.Workshop.GRADE_S : MUTED);
        if (practice()) {
            Component p = Component.translatable("report.relicforge.practice");
            text(g, p, x + w - 8 - Math.min(w / 2, font.width(p)), y + 23, w / 2, MUTED);
        }
        if (ticks >= reportAt + 6) {
            Component more = Component.translatable("report.relicforge.dismiss");
            int mw = Math.min(w - 16, font.width(more));
            text(g, more, x + w - 8 - mw, by + 11, mw, ForgeKit.EDGE_HINT);
        }
    }

    /** A results card line; rf516's twist line packs the twist, won or lost, and the change as "id|state|change". */
    private static Component line(com.jams.relicforge.core.workshop.StageReport.Line l) {
        if (l.key().equals("twist")) {
            String[] parts = l.arg().split("\\|");
            if (parts.length == 3) {
                return Component.translatable("report.relicforge.twist." + parts[1],
                        Component.translatable("workshop.relicforge.twist." + parts[0]), parts[2]);
            }
        }
        return Component.translatable(l.langKey(), l.arg());
    }

    /** Under the panel: how to play (up to three lines), and what widened the window. */
    private void drawStrip(GuiGraphics g) {
        Component hint = hint();
        List<net.minecraft.util.FormattedCharSequence> lines = font.split(hint, panelW - 12);
        int n = Math.min(4, lines.size());
        List<Component> aidList = aids();
        boolean aids = !aidList.isEmpty();
        List<net.minecraft.util.FormattedCharSequence> al = List.of();
        if (aids) {
            net.minecraft.network.chat.MutableComponent line = Component.translatable("screen.relicforge.workshop.aids");
            for (Component a : aidList) line.append(" ").append(a);
            al = font.split(line, panelW - 12);
        }
        int na = Math.min(2, al.size());
        Component extra = stripLine();
        int ne = extra == null ? 0 : 1;
        int top = py + panelH + 3, h = (n + na + ne) * 10 + 6;
        ForgeFrame.plaque(g::fill, px, top, panelW, h, ForgeFrame.BRASS_DARK);
        for (int i = 0; i < n; i++) g.drawString(font, lines.get(i), px + 6, top + 4 + i * 10, MUTED, false);
        for (int i = 0; i < na; i++) g.drawString(font, al.get(i), px + 6, top + 4 + (n + i) * 10, GOOD, false);
        if (extra != null) text(g, extra, px + 6, top + 4 + (n + na) * 10, panelW - 12, stripColour());
    }

    protected abstract void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick);

    /** A horizontal meter with a label and a value in percent. */
    protected void meter(GuiGraphics g, int x, int y, int w, double value, int colour, Component label) {
        ForgeFrame.bar(g::fill, x, y, w, 6, value, colour, ForgeFrame.mix(colour, ForgeKit.BLACK, 0.3));
        text(g, label, x, y - 10, px + panelW - 4 - x, MUTED);
    }

    /** Draws {@code text}, cut short with "..." if it would run wider than {@code maxW}. Returns the width drawn. */
    protected int text(GuiGraphics g, Component text, int x, int y, int maxW, int colour) {
        if (font.width(text) <= maxW) {
            g.drawString(font, text, x, y, colour, false);
            return font.width(text);
        }
        String dots = "...";
        String cut = font.plainSubstrByWidth(text.getString(), Math.max(0, maxW - font.width(dots))) + dots;
        g.drawString(font, cut, x, y, colour, false);
        return font.width(cut);
    }

    /** {@link #text} centred on {@code cx}, kept inside the panel. */
    protected void centred(GuiGraphics g, Component text, int cx, int y, int colour) {
        int maxW = panelW - 12, w = Math.min(maxW, font.width(text));
        text(g, text, Math.max(px + 6, Math.min(px + panelW - 6 - w, cx - w / 2)), y, maxW, colour);
    }

    protected static void ring(GuiGraphics g, int cx, int cy, double r, int colour, int thickness) {
        int steps = Math.max(24, (int) (r * 4));
        for (int i = 0; i < steps; i++) {
            double a = Math.PI * 2 * i / steps;
            int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(x - thickness / 2, y - thickness / 2, x + (thickness + 1) / 2, y + (thickness + 1) / 2, colour);
        }
    }

    protected static void line(GuiGraphics g, double x0, double y0, double x1, double y1, int colour, int thickness) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        int steps = Math.max(1, (int) Math.ceil(len));
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            int x = (int) Math.round(x0 + (x1 - x0) * t), y = (int) Math.round(y0 + (y1 - y0) * t);
            g.fill(x - thickness / 2, y - thickness / 2, x + (thickness + 1) / 2, y + (thickness + 1) / 2, colour);
        }
    }

    protected static int lerpColour(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return ForgeKit.BLACK | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }
}
