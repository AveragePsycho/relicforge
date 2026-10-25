package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The player's side of control effects (the server side is in ControlEffects):
 * confused, left and right swap; puppeted, your own movement keys do nothing while the strings
 * pull you; afraid, you can back away but not step forward, and your view shudders with your
 * heartbeat; stunned (rf81), no movement keys at all.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientControlFx {
    private ClientControlFx() {}

    /** rf154: a Behemoth's rider sits inside its chest; drawn there they'd poke out through it, so they aren't. */
    @SubscribeEvent
    public static void onRenderPlayer(net.minecraftforge.client.event.RenderPlayerEvent.Pre event) {
        if (com.jams.relicforge.entity.MutantFacsimile.piloting(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onInput(MovementInputUpdateEvent event) {
        var player = event.getEntity();
        if (player.isCreative() || player.isSpectator()) return;
        Input in = event.getInput();
        if (player.hasEffect(ModEffects.PUPPETED.get()) || player.hasEffect(ModEffects.STUNNED.get())) {
            in.forwardImpulse = 0;
            in.leftImpulse = 0;
            in.jumping = false;
            in.shiftKeyDown = false;
            return;
        }
        if (player.hasEffect(ModEffects.FEARED.get())) in.forwardImpulse = Math.min(0, in.forwardImpulse);
        if (player.hasEffect(ModEffects.CONFUSED.get())) in.leftImpulse = -in.leftImpulse;
    }

    private static boolean rideJumped;
    /** rf162: the view you had before getting into a Behemoth (put back when you get out), null when not in one. */
    private static net.minecraft.client.CameraType beforeBehemoth;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || mc.isPaused()) return;
        // rf127: jumping while riding something that isn't steered the vanilla way (a possessed creature, a Behemoth).
        boolean jump = player.isPassenger() && player.input != null && player.input.jumping;
        // (rf135: and when it comes back up, so a Behemoth knows jump is held: a winged one climbs, a swimming one rises.)
        if (jump != rideJumped && player.isPassenger() && player.getVehicle() instanceof net.minecraft.world.entity.Mob m
                && m.getControllingPassenger() != player) {
            com.jams.relicforge.network.ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.RideJumpPacket(jump));
        }
        rideJumped = jump;
        // rf162: in a Behemoth's chest you see it from behind (third person) by default; your own view comes back after.
        // rf557 (audit P11 E): and so in Metamorph's Apex, a 3-block monster you would otherwise see none of in first person
        boolean piloting = com.jams.relicforge.entity.MutantFacsimile.piloting(player) || com.jams.relicforge.client.shape.ClientShapes.ownApex();
        if (piloting && beforeBehemoth == null) {
            beforeBehemoth = mc.options.getCameraType();
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        } else if (!piloting && beforeBehemoth != null) {
            mc.options.setCameraType(beforeBehemoth);
            beforeBehemoth = null;
        }
        if (!player.hasEffect(ModEffects.FEARED.get())) return;
        if (player.tickCount % 18 == 0) {
            ScreenFx.shake(0.35f, 8);
            // rf80: through the sound gate, so a long fear's heartbeat settles back instead of pounding at full volume.
            com.jams.relicforge.client.vfx.ClientSounds.follow(mc.level, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.WARDEN_HEARTBEAT, net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.3f, player.getId(), 4);
        }
    }
}
