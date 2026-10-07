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

    protected void send(boolean disaster, double score, double aux, String lean, List<String> picks, List<Double> strengths, int medium,
                        Component outcomeText) {
        send(disaster, score, aux, lean, picks, strengths, medium, List.of(), outcomeText);
    }

    protected void send(boolean disaster, double score, double aux, String lean, List<String> picks, List<Double> strengths, int medium,
                        List<Integer> dips, Component outcomeText) {
        if (!markSent(disaster, outcomeText)) return;
        ModNetwork.CHANNEL.sendToServer(new StageResultPacket(open.pos(), open.stage(), open.offhand(), false, disaster, score, aux,
                lean, picks, strengths, medium, dips));
    }

    @Override
    protected void sendSkip() {
        ModNetwork.CHANNEL.sendToServer(new StageResultPacket(open.pos(), open.stage(), open.offhand(), true, false, 0, 0, "",
                List.of(), List.of(), 0, List.of()));
    }

    protected void fx(ForgeFxPacket.Kind kind) {
        ModNetwork.CHANNEL.sendToServer(new ForgeFxPacket(open.pos(), kind));
    }

    protected static Stage stage(StageOpenPacket p) {
        return p.stage();
    }
}
