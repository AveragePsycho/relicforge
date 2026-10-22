package com.jams.relicforge.client.workshop;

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

import java.util.List;

/**
 * A forge workshop stage's screen (see {@link MinigameScreen} for what every minigame shares): the effects
 * everyone nearby sees ({@link ForgeFxPacket}) and sending the result for the workpiece in hand.
 */
public abstract class WorkshopScreen extends MinigameScreen {
    protected final StageOpenPacket open;

    protected WorkshopScreen(StageOpenPacket open) {
        super(Component.translatable("workshop.relicforge.stage." + open.stage().id()), open.window());
        this.open = open;
    }

    @Override
    protected net.minecraft.core.BlockPos stationPos() {
        return open.pos();
    }

    @Override
    protected boolean holding(net.minecraft.world.item.ItemStack inHand) {
        if (open.practice()) return true;
        // A brew carried to the Resonance Altar (alchemy, rf113) plays the altar's game too.
        return open.job() == StageOpenPacket.BREW_JOB ? com.jams.relicforge.item.BrewVesselItem.is(inHand) : WorkpieceNbt.is(inHand);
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
