package com.jams.relicforge.client.crew;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.party.CrewRules;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.network.CrewActionPacket;
import com.jams.relicforge.network.CrewStatusPacket;
import com.jams.relicforge.network.CrewSyncPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Instrument family. The Crew page (Crews, G13A), opened from the character sheet: the Crew's name (the leader can change it), its members
 * with their level and health and, for a Crew-mate who's here, Inspect; the leader's Lead and Out on each; the offers
 * waiting for you; and everyone online in your dimension, to offer a place to. Drawn in the forge's walnut and brass.
 */
public final class CrewScreen extends Screen {
    private static final int W = 300, H = 214, ROW = 16, LIST_TOP = 44, LIST_BOTTOM = H - 30;

    @Nullable
    private final Screen back;
    private final long seed = System.identityHashCode(this);
    private EditBox name;
    private int scroll;

    /** A plate to click: where it is, and what it does. */
    private record Button(int x, int y, int w, int h, Runnable act) {}

    private final List<Button> buttons = new ArrayList<>();

    public CrewScreen(@Nullable Screen back) {
        super(Component.translatable("screen.relicforge.crew"));
        this.back = back;
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    @Override
    protected void init() {
        name = new EditBox(font, left() + 14, top() + 26, 150, 10, Component.translatable("screen.relicforge.crew.name"));
        name.setBordered(false);
        name.setMaxLength(CrewRules.NAME_MAX);
        name.setTextColor(ForgeFrame.INK);
        CrewSyncPacket c = ClientCrew.crew();
        name.setValue(c == null ? "" : c.name());
        addWidget(name);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(back);
    }

    private static void send(CrewActionPacket.Action a, @Nullable UUID who) {
        ModNetwork.CHANNEL.sendToServer(new CrewActionPacket(a, who, ""));
    }

    // --- drawing ---------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        buttons.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        GuiCanvas c = new GuiCanvas(g, mx, my, 1);
        int x = left(), y = top();
        ForgeFrame.window(c::fill, x, y, W, H, seed);
        Component title = Component.translatable("screen.relicforge.crew");
        int tw = font.width(title);
        g.drawString(font, title, x + W / 2 - tw / 2, y + 9, ForgeFrame.BRASS_LIGHT, true);
        ForgeFrame.rule(c::fill, x + 10, x + W / 2 - tw / 2 - 8, y + 13);
        ForgeFrame.rule(c::fill, x + W / 2 + tw / 2 + 8, x + W - 10, y + 13);

        boolean in = ClientCrew.inCrew();
        CrewSyncPacket crew = ClientCrew.crew();
        if (!ClientCrew.leader() && name.isFocused()) name.setFocused(false);
        // The name: the leader's to change (Enter keeps it), anyone else's to read.
        int swatch = ForgeKit.BLACK | (in ? ClientCrew.colour() : ForgeKit.Crew.SWATCH_NONE);
        c.fill(x + 10, y + 24, x + 12, y + 37, swatch);
        if (in && ClientCrew.leader()) {
            if (!name.isFocused() && !name.getValue().equals(crew.name())) name.setValue(crew.name());
            c.fill(x + 13, y + 24, x + 168, y + 37, ForgeFrame.FIELD);
            ForgeFrame.outline(c::fill, x + 13, y + 24, 155, 13, name.isFocused() ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
            name.render(g, mx, my, pt);
        } else {
            Component n = in ? Component.literal(crew.name()) : Component.translatable("screen.relicforge.crew.none");
            g.drawString(font, n, x + 16, y + 27, in ? ForgeFrame.INK : ForgeFrame.MUTED, false);
        }
        if (in) {
            Component size = Component.translatable("screen.relicforge.crew.size", crew.members().size(), crew.cap());
            g.drawString(font, size, x + W - 12 - font.width(size), y + 27, ForgeFrame.MUTED, false);
        }

        // The list: members, then offers, then everyone you could offer a place to.
        int listTop = y + LIST_TOP, listBottom = y + LIST_BOTTOM;
        g.enableScissor(x + 6, listTop, x + W - 6, listBottom);
        int ry = listTop - scroll;
        if (in) {
            ry = heading(c, g, "screen.relicforge.crew.members", x, ry);
            for (CrewSyncPacket.Member m : crew.members()) ry = member(c, g, m, x, ry, mx, my, listTop, listBottom);
        }
        if (!ClientCrew.offers().isEmpty()) {
            ry = heading(c, g, "screen.relicforge.crew.offers", x, ry);
            for (CrewSyncPacket.OfferView o : ClientCrew.offers()) ry = offer(c, g, o, x, ry, mx, my, listTop, listBottom);
        }
        List<PlayerInfo> others = invitable(mc);
        if (!others.isEmpty() && (!in || crew.members().size() < crew.cap())) {
            ry = heading(c, g, "screen.relicforge.crew.invite", x, ry);
            for (PlayerInfo p : others) ry = player(c, g, p, x, ry, mx, my, listTop, listBottom);
        }
        if (!in && ClientCrew.offers().isEmpty() && others.isEmpty()) {
            g.drawWordWrap(font, Component.translatable("screen.relicforge.crew.alone"), x + 14, ry + 4, W - 28, ForgeFrame.MUTED);
            ry += 30;
        }
        g.disableScissor();
        int content = ry + scroll - listTop;
        int maxScroll = Math.max(0, content - (listBottom - listTop));
        scroll = Mth.clamp(scroll, 0, maxScroll);
        if (maxScroll > 0) {
            int view = listBottom - listTop, bh = Math.max(10, view * view / content);
            int by = listTop + (view - bh) * scroll / maxScroll;
            c.fill(x + W - 9, listTop, x + W - 7, listBottom, ForgeKit.shade(0x40));
            c.fill(x + W - 9, by, x + W - 7, by + bh, ForgeFrame.BRASS);
        }

        // The foot: leaving, or how long before you may join again.
        int fy = y + H - 22;
        ForgeFrame.rule(c::fill, x + 10, x + W - 10, fy - 4);
        if (in) plate(c, g, "screen.relicforge.crew.leave", x + W - 12 - 60, fy, 60, mx, my, () -> send(CrewActionPacket.Action.LEAVE, null), true);
        // Placing the Crew frames on the HUD.
        plate(c, g, "screen.relicforge.crew.move", x + W - 12 - (in ? 60 + 6 : 0) - 60, fy, 60, mx, my,
                () -> { if (minecraft != null) minecraft.setScreen(new CrewHudMover(this)); }, true);
        int lock = ClientCrew.lockLeft();
        if (lock > 0) {
            int secs = (lock + 19) / 20;
            g.drawString(font, Component.translatable("screen.relicforge.crew.locked", secs / 60, String.format("%02d", secs % 60)),
                    x + 12, fy + 3, ForgeFrame.MUTED, false);
        }
        super.render(g, mx, my, pt);
    }

    private int heading(GuiCanvas c, GuiGraphics g, String key, int x, int ry) {
        Component t = Component.translatable(key);
        g.drawString(font, t, x + 12, ry + 4, ForgeFrame.BRASS, false);
        ForgeFrame.rule(c::fill, x + 16 + font.width(t), x + W - 12, ry + 7);
        return ry + 14;
    }

    private boolean visible(int ry, int top, int bottom) {
        return ry + ROW > top && ry < bottom;
    }

    private int member(GuiCanvas c, GuiGraphics g, CrewSyncPacket.Member m, int x, int ry, int mx, int my, int top, int bottom) {
        if (!visible(ry, top, bottom)) return ry + ROW;
        Minecraft mc = Minecraft.getInstance();
        boolean me = mc.player != null && mc.player.getUUID().equals(m.id());
        CrewSyncPacket crew = ClientCrew.crew();
        boolean leader = crew != null && m.id().equals(crew.leader());
        c.fill(x + 10, ry, x + W - 12, ry + ROW - 1, me ? ForgeKit.Crew.ME : ForgeKit.light(0x10));
        int nx = x + 14;
        if (leader) { // the lead: a small brass diamond
            c.fill(nx + 2, ry + 4, nx + 3, ry + 5, ForgeFrame.BRASS_LIGHT);
            c.fill(nx + 1, ry + 5, nx + 4, ry + 8, ForgeFrame.BRASS_LIGHT);
            c.fill(nx + 2, ry + 8, nx + 3, ry + 9, ForgeFrame.BRASS_LIGHT);
        }
        nx += 7;
        g.drawString(font, m.name(), nx, ry + 4, m.online() ? ForgeFrame.INK : ForgeFrame.MUTED, false);
        int bx = nx + 78;
        CrewStatusPacket.Status s = ClientCrew.status(m.id());
        if (!m.online()) {
            g.drawString(font, Component.translatable("screen.relicforge.crew.away"), bx, ry + 4, ForgeFrame.MUTED, false);
        } else if (s != null) {
            g.drawString(font, Component.translatable("screen.relicforge.crew.level", s.level()), bx, ry + 4, ForgeKit.Crew.LEVEL, false);
            ForgeFrame.bar(c::fill, bx + 34, ry + 6, 40, 3, s.maxHealth() <= 0 ? 0 : s.health() / s.maxHealth(),
                    s.downed() > 0 ? ForgeKit.Crew.DOWNED : ForgeKit.Crew.HEALTH, ForgeKit.Crew.HEALTH_BACK);
        }
        int px = x + W - 14;
        if (ClientCrew.leader() && !me) {
            px -= 30;
            plate(c, g, "screen.relicforge.crew.kick", px, ry + 1, 28, mx, my, () -> send(CrewActionPacket.Action.KICK, m.id()), true);
            px -= 32;
            plate(c, g, "screen.relicforge.crew.promote", px, ry + 1, 30, mx, my, () -> send(CrewActionPacket.Action.PROMOTE, m.id()), true);
        }
        if (!me && m.online()) {
            px -= 46;
            plate(c, g, "screen.relicforge.crew.inspect", px, ry + 1, 44, mx, my, () -> send(CrewActionPacket.Action.INSPECT, m.id()), true);
        }
        return ry + ROW;
    }

    private int offer(GuiCanvas c, GuiGraphics g, CrewSyncPacket.OfferView o, int x, int ry, int mx, int my, int top, int bottom) {
        if (!visible(ry, top, bottom)) return ry + ROW;
        c.fill(x + 10, ry, x + W - 12, ry + ROW - 1, ForgeKit.light(0x10));
        Component what = o.crew().isEmpty() ? Component.translatable("screen.relicforge.crew.offer_new", o.name())
                : Component.translatable("screen.relicforge.crew.offer_join", o.name(), o.crew());
        g.drawString(font, what, x + 14, ry + 4, ForgeFrame.INK, false);
        int secs = (ClientCrew.ticksLeft(o) + 19) / 20;
        int px = x + W - 14 - 40;
        plate(c, g, "screen.relicforge.crew.ignore", px, ry + 1, 38, mx, my, () -> send(CrewActionPacket.Action.IGNORE, o.from()), true);
        px -= 40;
        plate(c, g, "screen.relicforge.crew.accept", px, ry + 1, 38, mx, my, () -> send(CrewActionPacket.Action.ACCEPT, o.from()), ClientCrew.lockLeft() <= 0);
        g.drawString(font, secs + "s", px - 4 - font.width(secs + "s"), ry + 4, ForgeFrame.MUTED, false);
        return ry + ROW;
    }

    private int player(GuiCanvas c, GuiGraphics g, PlayerInfo p, int x, int ry, int mx, int my, int top, int bottom) {
        if (!visible(ry, top, bottom)) return ry + ROW;
        c.fill(x + 10, ry, x + W - 12, ry + ROW - 1, ForgeKit.light(0x0A));
        g.drawString(font, p.getProfile().getName(), x + 21, ry + 4, ForgeFrame.INK, false);
        UUID id = p.getProfile().getId();
        plate(c, g, "screen.relicforge.crew.offer", x + W - 14 - 44, ry + 1, 42, mx, my, () -> send(CrewActionPacket.Action.INVITE, id),
                ClientCrew.lockLeft() <= 0 || ClientCrew.inCrew());
        return ry + ROW;
    }

    /** Everyone online and in this dimension who isn't in the Crew already (the server checks again). */
    private static List<PlayerInfo> invitable(Minecraft mc) {
        List<PlayerInfo> out = new ArrayList<>();
        if (mc.getConnection() == null || mc.level == null || mc.player == null) return out;
        for (PlayerInfo p : mc.getConnection().getOnlinePlayers()) {
            UUID id = p.getProfile().getId();
            if (id.equals(mc.player.getUUID()) || ClientCrew.mate(id)) continue;
            if (mc.level.getPlayerByUUID(id) == null) continue; // not in this dimension (or out of sight on a big server)
            out.add(p);
        }
        out.sort(Comparator.comparing(p -> p.getProfile().getName(), String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /** A small plate button; records where it is for clicks when {@code enabled}. */
    private void plate(GuiCanvas c, GuiGraphics g, String key, int x, int y, int w, int mx, int my, Runnable act, boolean enabled) {
        int h = ROW - 3;
        boolean over = enabled && mx >= x && mx < x + w && my >= y && my < y + h;
        c.fill(x, y, x + w, y + h, over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        ForgeFrame.outline(c::fill, x, y, w, h, over ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        Component t = Component.translatable(key);
        g.drawString(font, t, x + w / 2 - font.width(t) / 2, y + 3, enabled ? (over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.INK) : ForgeFrame.MUTED, false);
        if (enabled) buttons.add(new Button(x, y, w, h, act));
    }

    // --- input ------------------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int listTop = top() + LIST_TOP, listBottom = top() + LIST_BOTTOM;
            for (Button b : List.copyOf(buttons)) {
                if (mx < b.x || mx >= b.x + b.w || my < b.y || my >= b.y + b.h) continue;
                boolean inList = b.y >= listTop - ROW && b.y < listBottom;
                if (inList && (my < listTop || my >= listBottom)) continue; // scrolled out of view
                UiSounds.click(1f, 0.25f);
                b.act.run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scroll = Math.max(0, scroll - (int) Math.signum(delta) * ROW);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (name.isFocused()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                ModNetwork.CHANNEL.sendToServer(new CrewActionPacket(CrewActionPacket.Action.RENAME, null, name.getValue()));
                name.setFocused(false);
                return true;
            }
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                name.setFocused(false);
                return true;
            }
            name.keyPressed(key, scan, mods);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char ch, int mods) {
        if (name.isFocused()) return name.charTyped(ch, mods);
        return super.charTyped(ch, mods);
    }
}
