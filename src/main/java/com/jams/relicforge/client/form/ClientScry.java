package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.compose.IllusionRules;
import com.jams.relicforge.network.ScryPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * Scrying (rf225, effect.Illusions): the local player's view moves into a creature and sees what it sees, through its
 * eyes (a spider's many, an enderman's strange ones, as the game draws them). The player stands still meanwhile;
 * sneaking, being hurt, the time running out, or the creature dying or going far brings the view home. All of it
 * is the client's: the server only says whom to look through.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientScry {
    private ClientScry() {}

    @Nullable private static Entity seen;
    private static int left;
    private static int hurtAtStart;
    /** Sneak was already held when the sight went out: it must be let go before it can bring it back. */
    private static boolean sneakHeld;

    public static boolean active() {
        return seen != null;
    }

    public static void start(ScryPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Entity e = mc.level.getEntity(msg.entityId());
        if (!(e instanceof LivingEntity) || e == mc.player) return;
        if (seen != null) stop();
        seen = e;
        left = msg.ticks();
        hurtAtStart = mc.player.hurtTime;
        sneakHeld = mc.options.keyShift.isDown();
        mc.setCameraEntity(e);
        mc.player.displayClientMessage(Component.translatable("message.relicforge.scry.start", e.getDisplayName()), true);
    }

    public static void stop() {
        Minecraft mc = Minecraft.getInstance();
        Entity was = seen;
        seen = null;
        left = 0;
        // Only take the view back if it's still ours to take: something else may have moved it since.
        if (was != null && mc.player != null && mc.getCameraEntity() == was) mc.setCameraEntity(mc.player);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || seen == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            seen = null;
            return;
        }
        if (mc.isPaused()) return;
        boolean sneak = mc.options.keyShift.isDown();
        if (!sneak) sneakHeld = false;
        boolean hurt = mc.player.hurtTime > hurtAtStart;
        hurtAtStart = Math.min(hurtAtStart, mc.player.hurtTime);
        if (--left <= 0 || sneak && !sneakHeld || hurt || !mc.player.isAlive() || seen.isRemoved() || !seen.isAlive()
                || seen.level() != mc.level || mc.getCameraEntity() != seen
                || seen.distanceToSqr(mc.player) > IllusionRules.SCRY_RANGE * IllusionRules.SCRY_RANGE) {
            stop();
        }
    }

    /** The body left behind stands still while its sight is away. */
    @SubscribeEvent
    public static void input(MovementInputUpdateEvent event) {
        if (seen == null) return;
        var in = event.getInput();
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    /** No striking, mining or using while the sight is away: what's under the crosshair is the creature's. */
    @SubscribeEvent
    public static void interact(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        if (seen == null) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    /** Your own hand and what's in it aren't in a creature's view. */
    @SubscribeEvent
    public static void hand(RenderHandEvent event) {
        if (seen != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            seen = null;
            left = 0;
        }
    }
}
