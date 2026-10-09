package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.client.workshop.MinigameScreen;
import com.jams.relicforge.core.alchemy.Reagent;
import com.jams.relicforge.item.BrewVesselItem;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.network.LabOpenPacket;
import com.jams.relicforge.network.LabResultPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * An alchemy lab stage's screen (rf113; see {@link MinigameScreen} for what every minigame shares): the brew in
 * hand, the reagents' names, and sending the result. The pestle and the stirring rod are turned by circling the
 * mouse inside the bowl (or holding A/D for a steady pace).
 */
public abstract class LabScreen extends MinigameScreen {
    protected final LabOpenPacket open;
    private double lastAngle = Double.NaN;
    private double mouseX, mouseY;
    private boolean held;
    protected boolean keyLeft, keyRight;

    protected LabScreen(LabOpenPacket open) {
        super(Component.translatable("alchemy.relicforge.stage." + open.stage().id()), open.window());
        this.open = open;
    }

    @Override
    protected BlockPos stationPos() {
        return open.pos();
    }

    @Override
    protected boolean holding(ItemStack inHand) {
        return open.practice() || BrewVesselItem.is(inHand);
    }

    @Override
    protected InteractionHand hand() {
        return open.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    @Override
    protected Component hint() {
        return Component.translatable("screen.relicforge.alchemy.hint." + open.stage().id());
    }

    @Override
    protected List<Component> aids() {
        return open.aids();
    }

    protected void send(double score, int aux, Component outcomeText) {
        send(score, aux, outcomeText, com.jams.relicforge.core.workshop.StageReport.of(score).build());
    }

    /** Sends the result (none for a practice run) and shows its results card. */
    protected void send(double score, int aux, Component outcomeText, com.jams.relicforge.core.workshop.StageReport card) {
        if (!markSent(false, outcomeText, card, "lab_" + open.stage().id())) return;
        if (practice()) return;
        ModNetwork.CHANNEL.sendToServer(new LabResultPacket(open.pos(), open.stage(), open.offhand(), false, score, aux));
    }

    @Override
    protected boolean practice() {
        return open.practice();
    }

    @Override
    protected void sendSkip() {
        if (practice()) return;
        ModNetwork.CHANNEL.sendToServer(new LabResultPacket(open.pos(), open.stage(), open.offhand(), true, 0, 0));
    }

    /** A reagent's name: the item's, or "Fire essence" for a shard's. */
    protected Component reagentName(int i) {
        if (i < 0 || i >= open.reagents().size()) return Component.empty();
        String id = open.reagents().get(i);
        if (id.startsWith("essence/")) {
            String[] parts = id.split("/");
            String el = parts.length > 1 ? parts[1] : "pure";
            return Component.translatable("alchemy.relicforge.essence", el.equals("pure") ? Component.translatable("alchemy.relicforge.essence.pure")
                    : RelicItem.entry(com.jams.relicforge.core.axis.AxisType.ELEMENT, el));
        }
        Reagent r = RelicContent.reagents().get(id);
        if (r != null) {
            var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(r.item()));
            if (item != null) return new ItemStack(item).getHoverName();
        }
        return Component.literal(RelicItem.pretty(id));
    }

    /** The brew's colour so far, opaque. */
    protected int brewColour() {
        return 0xFF000000 | open.colour();
    }

    /** A colour of the wheel (hue 0..1), opaque. */
    protected static int hueColour(double hue, float saturation, float value) {
        return 0xFF000000 | Mth.hsvToRgb((float) (((hue % 1) + 1) % 1), saturation, value);
    }

    // --- circling the mouse ------------------------------------------------------------------------

    /** The bowl the mouse circles in: its centre and radius. */
    protected abstract int bowlX();

    protected abstract int bowlY();

    protected abstract int bowlR();

    /**
     * How far round the bowl the tool went this tick, in radians: the mouse's angle change while the button is held
     * inside the bowl, or a steady pace while A or D is held.
     */
    protected double circling() {
        double speed = 0;
        if (keyLeft || keyRight) speed = 0.3;
        if (held) {
            double a = Math.atan2(mouseY - bowlY(), mouseX - bowlX());
            if (!Double.isNaN(lastAngle)) {
                double d = a - lastAngle;
                while (d > Math.PI) d -= Math.PI * 2;
                while (d < -Math.PI) d += Math.PI * 2;
                speed = Math.max(speed, Math.abs(d));
            }
            lastAngle = a;
        } else {
            lastAngle = Double.NaN;
        }
        return speed;
    }

    /** The tool's head: under the mouse while held, else circling on its own. */
    protected double[] toolAt(float partialTick, double autoAngle) {
        double r = bowlR() * 0.55;
        if (held) {
            double dx = mouseX - bowlX(), dy = mouseY - bowlY(), d = Math.hypot(dx, dy);
            double k = d > r ? r / d : 1;
            return new double[]{bowlX() + dx * k, bowlY() + dy * k};
        }
        return new double[]{bowlX() + Math.cos(autoAngle) * r, bowlY() + Math.sin(autoAngle) * r * 0.6};
    }

    protected boolean inBowl(double x, double y) {
        return Math.hypot(x - bowlX(), y - bowlY()) <= bowlR() + 6;
    }

    @Override
    protected boolean clicked(double x, double y, int button) {
        if (super.clicked(x, y, button)) return true;
        if (button == 0 && inBowl(x, y)) {
            held = true;
            mouseX = x;
            mouseY = y;
            lastAngle = Double.NaN;
            return true;
        }
        return false;
    }

    @Override
    protected boolean dragged(double x, double y, int button, double dx, double dy) {
        if (held) {
            mouseX = x;
            mouseY = y;
            return true;
        }
        return super.dragged(x, y, button, dx, dy);
    }

    @Override
    protected boolean released(double x, double y, int button) {
        held = false;
        return super.released(x, y, button);
    }

    protected boolean toolHeld() {
        return held;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_A || key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT) {
            keyLeft = true;
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_D || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT) {
            keyRight = true;
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_A || key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT) keyLeft = false;
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_D || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT) keyRight = false;
        return super.keyReleased(key, scan, mods);
    }

    // --- drawing helpers ---------------------------------------------------------------------------

    /** A filled disc. */
    protected static void disc(GuiGraphics g, int cx, int cy, double r, int colour) {
        int ri = (int) Math.ceil(r);
        for (int dy = -ri; dy <= ri; dy++) {
            int w = (int) Math.floor(Math.sqrt(Math.max(0, r * r - dy * dy)));
            if (w > 0) g.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, colour);
        }
    }

    /** A filled ellipse. */
    protected static void oval(GuiGraphics g, int cx, int cy, double rx, double ry, int colour) {
        int ri = (int) Math.ceil(ry);
        for (int dy = -ri; dy <= ri; dy++) {
            double t = 1 - (dy * dy) / (ry * ry);
            if (t <= 0) continue;
            int w = (int) Math.floor(rx * Math.sqrt(t));
            g.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, colour);
        }
    }

    /** The reagents down the side: done ones with their score's colour, the current one bright. */
    protected void reagentList(GuiGraphics g, int x, int y, int w, int current, java.util.function.IntToDoubleFunction scoreOf, int rows) {
        int n = open.reagents().size();
        int first = Math.max(0, Math.min(n - rows, current - rows / 2));
        for (int k = 0; k < Math.min(rows, n); k++) {
            int i = first + k;
            int yy = y + k * 11;
            int colour = i == current ? 0xFFFFFFFF : i < current ? MUTED : TEXT;
            if (i < current) {
                double s = scoreOf.applyAsDouble(i);
                g.fill(x, yy + 1, x + 5, yy + 7, s >= 0.85 ? GOOD : s >= 0.5 ? WARN : BAD);
            } else if (i == current) {
                g.drawString(font, "›", x, yy, EMBER, false);
            }
            text(g, reagentName(i), x + 8, yy, w - 8, colour);
        }
    }
}
