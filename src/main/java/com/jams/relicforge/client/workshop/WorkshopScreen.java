package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.ui.FitButton;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.network.StageResultPacket;
import com.jams.relicforge.workshop.WorkpieceNbt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import com.jams.relicforge.core.workshop.Twist;
import com.jams.relicforge.core.workshop.TwistRun;

import java.util.List;

/**
 * Instrument family. A forge workshop stage's screen (see {@link MinigameScreen} for what every minigame shares): the effects
 * everyone nearby sees ({@link ForgeFxPacket}) and sending the result for the workpiece in hand.
 *
 * <p>rf516: a Fabled or Mythic relic's stage may meet a {@link Twist}. The station's wheel spins first ({@link #SPIN}
 * ticks, the game held), slowing click by click until it lands; the twist's name then sits in the strip under the
 * panel, and when it's settled a jingle or a sad trombone plays and the change floats up over the panel.
 */
public abstract class WorkshopScreen extends MinigameScreen {
    protected final StageOpenPacket open;
    /** rf516: the twist this stage meets, the wheel's faces, and how the twist stood last tick. */
    protected Twist twist;
    private List<Twist> wheel;
    /** Relic forging rework: the tick the wheel starts spinning (a relic cast's twist is known only once it's loaded). */
    private int wheelStart;
    private TwistRun.State lastState;
    private int settledAt = -1, lastFace = -1;
    /** rf516: how long the wheel spins, in ticks, and the pause after it lands before the game starts. */
    public static final int SPIN = 34, LANDED = 10;
    protected static final int GOLD = ForgeKit.Workshop.GOLD, LUCK = ForgeKit.Workshop.LUCK, HAZARD = ForgeKit.Workshop.HAZARD;

    protected WorkshopScreen(StageOpenPacket open) {
        super(Component.translatable("workshop.relicforge.stage." + open.stage().id()), open.window());
        this.open = open;
        this.twist = open.twistKind();
        List<Twist> faces = Twist.wheel(open.stage());
        if (twist.any() && !faces.contains(twist)) faces.add(twist);
        this.wheel = faces;
    }

    /** Ticks since the wheel started. */
    private int wt() {
        return ticks() - wheelStart;
    }

    /**
     * Relic forging rework: a twist that comes once the stage is under way (a relic cast's, decided by what was loaded):
     * the wheel spins from now, the game held meanwhile. Only before any twist has landed.
     */
    protected void lateTwist(Twist t) {
        if (t == null || !t.any() || twist.any()) return;
        twist = t;
        List<Twist> faces = Twist.wheel(open.stage());
        if (!faces.contains(t)) faces.add(t);
        wheel = faces;
        wheelStart = ticks();
        lastFace = -1;
        settledAt = -1;
        lastState = null;
    }

    @Override
    protected boolean benchScene() {
        return true;
    }

    /** rf516: the game's twist run, or null for a stage without one. */
    protected TwistRun twistRun() {
        return null;
    }

    /** rf516: the colour a twist reads in: gold for a chance, green for luck, orange for a hazard. */
    protected static int colour(Twist t) {
        return switch (t.kind) {
            case CHANCE -> GOLD;
            case LUCKY -> LUCK;
            case HAZARD -> HAZARD;
            case NONE -> TEXT;
        };
    }

    @Override
    protected boolean holdGame() {
        return twist.any() && wt() < SPIN + LANDED;
    }

    @Override
    public void tick() {
        super.tick();
        if (!twist.any()) return;
        // The wheel clicks as each face goes by, slower and slower, and sounds the landing.
        if (wt() <= SPIN) {
            int face = face(wt());
            if (face != lastFace && wt() < SPIN) sound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_HAT.value(), 1.2f + 0.6f * wt() / SPIN, 0.5f);
            lastFace = face;
            if (wt() == SPIN) landed();
        }
        TwistRun run = twistRun();
        if (run == null) return;
        TwistRun.State st = run.state();
        if (lastState != null && st != lastState && run.resolved() && twist != Twist.LUCKY) settled(st == TwistRun.State.WON);
        lastState = st;
    }

    private void landed() {
        hit(0.3f);
        switch (twist.kind) {
            case CHANCE -> sound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 1.6f, 0.5f);
            case LUCKY -> {
                sound(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, 1.4f, 1f);
                sound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f, 0.6f);
                settledAt = wt();
            }
            default -> {
                sound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 1f);
                sound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), 0.5f, 0.8f);
            }
        }
    }

    /** The twist is settled: a jingle for a win, a sad trombone for a loss, and the change floats up. */
    private void settled(boolean won) {
        settledAt = wt();
        if (won) {
            sound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value(), 1.5f, 0.8f);
            sound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value(), 2.0f, 0.6f);
            sound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4f, 0.5f);
        } else {
            sound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), 0.8f, 0.8f);
            sound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), 0.6f, 0.7f);
            hit(0.3f);
        }
    }

    /** The face the wheel shows at tick {@code t}: it slows as it goes and stops on the twist at {@link #SPIN}. */
    private double position(double t) {
        double k = Math.min(1, t / SPIN);
        int target = Math.max(0, wheel.indexOf(twist));
        double steps = wheel.size() * 4 + target;
        return steps * (1 - Math.pow(1 - k, 3));
    }

    private int face(double t) {
        return Math.floorMod((int) Math.floor(position(t) + 0.5), wheel.size());
    }

    @Override
    protected void drawOverlay(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Expandable stations: the station's plan beside the panel, where there's room for it.
        com.jams.relicforge.core.workshop.Rig rig = open.rigOf();
        int rw = RigPlan.width(rig);
        if (rw > 0 && px + panelW + 4 + rw <= width) {
            RigPlan.draw(g, font, rig, px + panelW + 4, py + 6, panelH - 12, com.jams.relicforge.core.ui.ForgeFrame.BRASS, ForgeKit.Workshop.RIG_INK);
        }
        if (!twist.any()) return;
        double t = wt() + partialTick;
        if (t < SPIN + LANDED) {
            drawWheel(g, t);
            return;
        }
        if (settledAt >= 0) {
            TwistRun run = twistRun();
            double since = t - settledAt;
            if (since < 36) {
                double d = twist == Twist.LUCKY ? Twist.LUCKY_BONUS : run == null ? 0 : run.delta();
                String change = (d >= 0 ? "+" : "-") + Math.round(Math.abs(d) * 100) + "%";
                int c = d >= 0 ? (twist == Twist.LUCKY ? LUCK : GOLD) : BAD;
                int alpha = (int) (255 * Math.min(1, (36 - since) / 10.0));
                int y = py + 30 - (int) (since * 0.6);
                g.pose().pushPose();
                g.pose().translate(px + panelW / 2f, y, 0);
                g.pose().scale(2, 2, 1);
                Component text = Component.literal(change);
                g.drawString(font, text, -font.width(text) / 2, 0, ForgeKit.alpha(c, alpha), true);
                g.pose().popPose();
            }
        }
    }

    /** The wheel: a plaque across the panel with three faces showing, the middle one framed, spinning to a stop. */
    private void drawWheel(GuiGraphics g, double t) {
        int w = Math.min(panelW - 20, 210), h = 46, x = px + (panelW - w) / 2, y = py + (panelH - h) / 2 - 10;
        g.fill(px, py, px + panelW, py + panelH, ForgeKit.shade(0x90));
        com.jams.relicforge.core.ui.ForgeFrame.window(g::fill, x, y, w, h, 516);
        double pos = position(t);
        int cell = 70, cx = x + w / 2, cy = y + h / 2 - 4;
        double frac = pos - Math.floor(pos);
        int base = (int) Math.floor(pos);
        for (int k = -2; k <= 2; k++) {
            Twist face = wheel.get(Math.floorMod(base + k, wheel.size()));
            int fx = cx + (int) Math.round((k - frac) * cell);
            if (fx < x + 8 || fx > x + w - 8) continue;
            Component name = Component.translatable("workshop.relicforge.twist." + face.id());
            double near = 1 - Math.min(1, Math.abs(k - frac));
            int c = lerpColour(MUTED, colour(face), near);
            g.pose().pushPose();
            g.pose().translate(fx, cy, 0);
            float sc = 0.7f + 0.3f * (float) near;
            g.pose().scale(sc, sc, 1);
            int tw = Math.min(cell * 2 - 8, font.width(name));
            text(g, name, -tw / 2, -4, cell * 2 - 8, c);
            g.pose().popPose();
        }
        // The pointer, and once it has landed, the frame lights up.
        boolean landed = t >= SPIN;
        int fc = landed ? colour(twist) : com.jams.relicforge.core.ui.ForgeFrame.BRASS;
        g.fill(cx - cell / 2, cy - 9, cx + cell / 2, cy - 8, fc);
        g.fill(cx - cell / 2, cy + 8, cx + cell / 2, cy + 9, fc);
        g.fill(cx - 2, y + 3, cx + 3, y + 6, fc);
        Component head = Component.translatable(landed ? "screen.relicforge.workshop.twist.landed" : "screen.relicforge.workshop.twist.spin");
        centred(g, head, cx, y + h - 13, landed ? fc : MUTED);
        if (landed && (int) (t * 2) % 2 == 0) {
            for (int i = 0; i < 6; i++) {
                int sx = x + 6 + (int) (Math.random() * (w - 12)), sy = y + 4 + (int) (Math.random() * (h - 8));
                g.fill(sx, sy, sx + 2, sy + 2, fc);
            }
        }
    }

    @Override
    protected Component stripLine() {
        if (!twist.any() || wt() < SPIN) return null;
        Component name = Component.translatable("workshop.relicforge.twist." + twist.id());
        TwistRun run = twistRun();
        if (twist == Twist.LUCKY || run != null && run.resolved()) {
            boolean won = twist == Twist.LUCKY || run.state() == TwistRun.State.WON;
            return Component.translatable("screen.relicforge.workshop.twist." + (won ? "won" : "lost"), name);
        }
        return Component.translatable("screen.relicforge.workshop.twist.now", name);
    }

    @Override
    protected int stripColour() {
        TwistRun run = twistRun();
        if (run != null && run.state() == TwistRun.State.LOST) return BAD;
        return colour(twist);
    }

    @Override
    protected net.minecraft.core.BlockPos stationPos() {
        return open.pos();
    }

    @Override
    protected boolean holding(net.minecraft.world.item.ItemStack inHand) {
        if (open.practice()) return true;
        // Assemblies: a rune cut into a component at the Inlay Bench keeps the component in hand.
        if (open.options().contains(com.jams.relicforge.workshop.ComponentRunes.TAG)) return inHand.getItem() instanceof com.jams.relicforge.item.ComponentItem;
        // The Lathe and the Stitching Frame turn a plain blank (planks, a log, leather...), not a workpiece: it has to stay
        // in hand, as the server takes it when the game is done (FittingService puts its id at options[3]).
        if (open.stage() == Stage.FIT) {
            var id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(inHand.getItem());
            return !inHand.isEmpty() && id != null && open.options().size() > 3 && id.toString().equals(open.options().get(3));
        }
        // A brew carried to the Resonance Altar (alchemy, rf113) plays the altar's game too.
        return open.job() == StageOpenPacket.BREW_JOB ? com.jams.relicforge.item.BrewVesselItem.is(inHand) : WorkpieceNbt.is(inHand);
    }

    @Override
    protected boolean cinderWouldSave() {
        if (open.practice() || Minecraft.getInstance().player == null) return false;
        net.minecraft.world.item.ItemStack inHand = Minecraft.getInstance().player.getItemInHand(hand());
        if (open.job() == StageOpenPacket.BREW_JOB) {
            if (!com.jams.relicforge.item.BrewVesselItem.is(inHand)) return false;
            var s = com.jams.relicforge.item.BrewVesselItem.read(inHand);
            return (s.open == null || !s.retried.contains(s.open)) && carriesCinderFor(s.rarity, false);
        }
        if (!WorkpieceNbt.is(inHand)) return false;
        var w = WorkpieceNbt.read(inHand);
        return !w.retried.contains(open.stage()) && carriesCinderFor(w.rarity, w.kind.relic());
    }

    @Override
    protected InteractionHand hand() {
        return open.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    @Override
    protected Component hint() {
        return Component.translatable("screen.relicforge.workshop.hint." + open.stage().id());
    }

    @Override
    protected List<Component> aids() {
        return open.aids();
    }

    @Override
    protected boolean practice() {
        return open.practice();
    }

    /** Sends the result (none for a practice run) and shows its results card. */
    protected void send(boolean disaster, double score, double aux, String lean, List<String> picks, List<Double> strengths, int medium,
                        Component outcomeText, com.jams.relicforge.core.workshop.StageReport card) {
        send(disaster, score, aux, lean, picks, strengths, medium, List.of(), List.of(), outcomeText, card);
    }

    protected void send(boolean disaster, double score, double aux, String lean, List<String> picks, List<Double> strengths, int medium,
                        List<Integer> dips, List<String> runes, Component outcomeText, com.jams.relicforge.core.workshop.StageReport card) {
        if (!markSent(disaster, outcomeText, card, open.stage().id())) return;
        if (practice()) return;
        ModNetwork.CHANNEL.sendToServer(new StageResultPacket(open.pos(), open.stage(), open.offhand(), false, disaster, score, aux,
                lean, picks, strengths, medium, dips, runes));
    }

    @Override
    protected void sendSkip() {
        if (practice()) return;
        ModNetwork.CHANNEL.sendToServer(new StageResultPacket(open.pos(), open.stage(), open.offhand(), true, false, 0, 0, "",
                List.of(), List.of(), 0, List.of(), List.of()));
    }

    @Override
    protected void sendLeave() {
        if (practice()) return; // a brew at the altar too: the server hands it to the lab (rf487)
        ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.StageLeavePacket(open.pos(), open.stage(), open.offhand()));
    }

    protected void fx(ForgeFxPacket.Kind kind) {
        if (practice()) return;
        ModNetwork.CHANNEL.sendToServer(new ForgeFxPacket(open.pos(), kind));
    }

    protected static Stage stage(StageOpenPacket p) {
        return p.stage();
    }
}
