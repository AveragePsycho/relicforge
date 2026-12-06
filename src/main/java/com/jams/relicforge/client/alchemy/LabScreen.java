package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.core.ui.ForgeKit;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * Instrument family. An alchemy lab stage's screen (rf113; see {@link MinigameScreen} for what every minigame shares): the brew in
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

    /** Plan 01 phase B: a working beat everyone near sees (the mortar's pestle, the alembic's drip); none in practice. */
    protected void fx(com.jams.relicforge.network.ForgeFxPacket.Kind kind) {
        if (open.practice()) return;
        com.jams.relicforge.network.ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.ForgeFxPacket(open.pos(), kind));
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
    protected boolean cinderWouldSave() {
        var p = net.minecraft.client.Minecraft.getInstance().player;
        if (open.practice() || p == null) return false;
        ItemStack inHand = p.getItemInHand(hand());
        if (!BrewVesselItem.is(inHand)) return false;
        var s = BrewVesselItem.read(inHand);
        return !s.retried.contains(open.stage()) && carriesCinderFor(s.rarity, false);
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
    protected void sendLeave() {
        if (practice()) return;
        ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.LabLeavePacket(open.pos(), open.stage(), open.offhand()));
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

    /** Every reagent's name, plain, for a scene. */
    protected List<String> reagentNames() {
        List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < open.reagents().size(); i++) out.add(reagentName(i).getString());
        return out;
    }

    /** Every reagent as an item to draw: its own item, or a shard for an essence. */
    protected List<com.jams.relicforge.core.guide.Icon> reagentIcons() {
        List<com.jams.relicforge.core.guide.Icon> out = new java.util.ArrayList<>();
        for (String id : open.reagents()) {
            Reagent r = id.startsWith("essence/") ? null : RelicContent.reagents().get(id);
            out.add(r != null ? com.jams.relicforge.core.guide.Icon.of(r.item()) : com.jams.relicforge.core.guide.Icon.shard("common", 1));
        }
        return out;
    }

    /** Hands the scene where the mouse holds the tool (rf210). */
    protected void feedTool(com.jams.relicforge.core.alchemy.scene.LabScene<?> scene) {
        scene.tool(held, mouseX - px, mouseY - py);
    }

    /** Draws a scene in the panel (rf210). */
    protected void drawScene(GuiGraphics g, com.jams.relicforge.core.alchemy.scene.LabScene<?> scene, float partialTick) {
        scene.draw(com.jams.relicforge.client.guide.GuiCanvas.fills(g), px, py, partialTick);
    }

    /** The brew's colour so far, opaque. */
    protected int brewColour() {
        return ForgeKit.BLACK | open.colour();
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
}
