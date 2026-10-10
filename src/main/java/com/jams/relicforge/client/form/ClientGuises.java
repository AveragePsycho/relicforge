package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.GuisePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

/**
 * Shapes on the client (rf223, effect.Guises): a player in a shape is drawn as a stand-in creature of that kind that
 * walks, turns, looks, crouches and flinches with them. The stand-in is never added to the level; it only borrows
 * the player's place for each frame. Truesight sees the player through it, and first person is left as it is.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientGuises {
    private ClientGuises() {}

    private static final Map<Integer, LivingEntity> STAND_INS = new HashMap<>();

    public static void apply(GuisePacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (msg.entity().isEmpty() || level == null) {
            STAND_INS.remove(msg.entityId());
            return;
        }
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.tryParse(msg.entity()));
        Entity made = type == null ? null : type.create(level);
        if (made instanceof LivingEntity living) {
            if (living instanceof Mob mob) mob.setNoAi(true);
            living.setSilent(true);
            STAND_INS.put(msg.entityId(), living);
        } else {
            STAND_INS.remove(msg.entityId());
        }
    }

    /** Copies where the player is, how they face and move, onto their stand-in. */
    private static void follow(LivingEntity in, Player p) {
        in.xo = p.xo;
        in.yo = p.yo;
        in.zo = p.zo;
        in.setPos(p.getX(), p.getY(), p.getZ());
        in.xOld = p.xOld;
        in.yOld = p.yOld;
        in.zOld = p.zOld;
        in.yRotO = p.yRotO;
        in.setYRot(p.getYRot());
        in.xRotO = p.xRotO;
        in.setXRot(p.getXRot());
        in.yBodyRotO = p.yBodyRotO;
        in.yBodyRot = p.yBodyRot;
        in.yHeadRotO = p.yHeadRotO;
        in.yHeadRot = p.yHeadRot;
        in.setOnGround(p.onGround());
        in.setShiftKeyDown(p.isShiftKeyDown());
        in.setSprinting(p.isSprinting());
        in.setSwimming(p.isSwimming());
        in.hurtTime = p.hurtTime;
        in.hurtDuration = p.hurtDuration;
        in.deathTime = p.deathTime;
        in.swinging = p.swinging;
        in.swingTime = p.swingTime;
        in.attackAnim = p.attackAnim;
        in.oAttackAnim = p.oAttackAnim;
        in.tickCount = p.tickCount;
        in.setInvisible(p.isInvisible());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || STAND_INS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        for (var en : STAND_INS.entrySet()) {
            if (!(mc.level.getEntity(en.getKey()) instanceof Player p)) continue;
            LivingEntity in = en.getValue();
            // Legs swing as the player walks: the same sums vanilla runs for every creature.
            float moved = (float) Math.sqrt(Math.pow(p.getX() - p.xo, 2) + Math.pow(p.getZ() - p.zo, 2));
            in.walkAnimation.update(Math.min(moved * 4.0f, 1.0f), 0.4f);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void render(RenderPlayerEvent.Pre event) {
        if (event.isCanceled()) return;
        Player p = event.getEntity();
        LivingEntity in = STAND_INS.get(p.getId());
        if (in == null || ClientTruesight.sees(p)) return;
        event.setCanceled(true);
        follow(in, p);
        float yaw = net.minecraft.util.Mth.lerp(event.getPartialTick(), p.yRotO, p.getYRot());
        Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(in)
                .render(in, yaw, event.getPartialTick(), event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) STAND_INS.clear();
    }
}
