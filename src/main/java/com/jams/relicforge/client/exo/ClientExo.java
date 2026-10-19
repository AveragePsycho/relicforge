package com.jams.relicforge.client.exo;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.exo.ExoMesh;
import com.jams.relicforge.exo.ExoPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Who wears an Exosuit, as the server last said (exo.ExoPacket), with its boxes worked out once. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientExo {
    private ClientExo() {}

    /** One suit: its boxes, colour and state flags. */
    public record Suit(List<ExoMesh.Box> boxes, int colour, int flags, boolean light) {
        public boolean offline() {
            return (flags & ExoPacket.OFFLINE) != 0;
        }

        public boolean planted() {
            return (flags & ExoPacket.PLANTED) != 0;
        }
    }

    private static final Map<Integer, Suit> SUITS = new ConcurrentHashMap<>();

    public static void apply(ExoPacket msg) {
        if (!msg.on()) SUITS.remove(msg.entityId());
        else SUITS.put(msg.entityId(), new Suit(ExoMesh.boxes(msg.modules()), msg.colour(), msg.flags(), msg.light()));
    }

    public static Suit suit(int entityId) {
        return SUITS.get(entityId);
    }

    /** Your own suit's bracer, plates, shield or blade on your arm in first person (vanilla draws the arm after). */
    @SubscribeEvent
    public static void onRenderArm(RenderArmEvent event) {
        AbstractClientPlayer p = event.getPlayer();
        Suit s = SUITS.get(p.getId());
        if (s == null || p.isInvisible()) return;
        if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer r)) return;
        PlayerModel<AbstractClientPlayer> m = r.getModel();
        m.attackTime = 0;
        m.crouching = false;
        m.swimAmount = 0;
        m.setupAnim(p, 0, 0, 0, 0, 0);
        boolean left = event.getArm() == HumanoidArm.LEFT;
        var arm = left ? m.leftArm : m.rightArm;
        arm.xRot = 0;
        event.getPoseStack().pushPose();
        arm.translateAndRotate(event.getPoseStack());
        ExoDraw.part(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), s,
                left ? ExoMesh.Part.ARM_L : ExoMesh.Part.ARM_R, p.tickCount + Minecraft.getInstance().getFrameTime());
        event.getPoseStack().popPose();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        SUITS.clear();
    }
}
