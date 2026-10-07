package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.TelekinesisPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * What a telekinetic grip looks like (rf80c; server side in effect.Telekinesis), with no glow: the
 * ground it was lifted from heaves and tears, a bubble of bent air hangs round it while held, grit and
 * clods drop off it, and a throw leaves a crack of air behind it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class Grip {
    private Grip() {}

    static final int TIMEOUT = 25;

    private static final class Held {
        final int entityId;
        final boolean block;
        int heard, age;
        /** What it was lifted off: grit falls of the same stuff. */
        BlockState ground;
        BlockPos groundPos;

        Held(int entityId, boolean block) {
            this.entityId = entityId;
            this.block = block;
        }
    }

    private static final Map<Integer, Held> HELD = new HashMap<>();

    public static void receive(TelekinesisPacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Entity e = level.getEntity(msg.entityId());
        Held h = HELD.get(msg.entityId());
        if (msg.mode() != TelekinesisPacket.GRIP) {
            HELD.remove(msg.entityId());
            if (msg.mode() == TelekinesisPacket.THROW && e != null) {
                Vec3 at = e.getBoundingBox().getCenter();
                AirDistortion.wave(at, 2.5f, 0.6f, false);
                ScreenFx.shake(0.2f, 4);
            }
            return;
        }
        if (e == null) return;
        if (h == null) {
            h = new Held(msg.entityId(), msg.block());
            HELD.put(msg.entityId(), h);
            lift(level, h, e);
            final int id = msg.entityId();
            float size = (float) Math.max(0.7, Math.max(e.getBbWidth(), e.getBbHeight()) * 0.75);
            AirDistortion.lens(() -> {
                Held now = HELD.get(id);
                ClientLevel lv = Minecraft.getInstance().level;
                Entity at = lv == null || now == null ? null : lv.getEntity(id);
                return at == null ? null : at.getBoundingBox().getCenter();
            }, size, 0.45f);
        }
        h.heard = 0;
    }

    /** The moment of lifting: the ground under it heaves and tears, and clods fly up with it. */
    private static void lift(ClientLevel level, Held h, Entity e) {
        Vec3 feet = e.position();
        BlockPos under = Rubble.groundBlock(level, feet.add(0, h.block ? -0.6 : 0, 0));
        if (e instanceof FallingBlockEntity fb) {
            h.ground = fb.getBlockState();
            h.groundPos = fb.blockPosition();
        } else if (under != null) {
            h.ground = level.getBlockState(under);
            h.groundPos = under;
        }
        if (under != null) {
            Heave.start(level, Vec3.atCenterOf(under).add(0, 0.5, 0), 2.2f, 0.5f);
            BlockState s = level.getBlockState(under);
            for (int i = 0; i < 7; i++) {
                Vec3 v = new Vec3((Fx.RANDOM.nextFloat() - 0.5) * 0.18, 0.25 + Fx.RANDOM.nextFloat() * 0.2, (Fx.RANDOM.nextFloat() - 0.5) * 0.18);
                Rubble.throwChunk(level, s, under, Vec3.atCenterOf(under).add(0, 0.55, 0), v, 0.1f + Fx.RANDOM.nextFloat() * 0.12f, 40);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) HELD.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            HELD.clear();
            return;
        }
        if (mc.isPaused() || HELD.isEmpty()) return;
        Iterator<Held> it = HELD.values().iterator();
        while (it.hasNext()) {
            Held h = it.next();
            Entity e = level.getEntity(h.entityId);
            if (++h.heard > TIMEOUT || e == null || !e.isAlive()) {
                it.remove();
                continue;
            }
            h.age++;
            // Grit and the odd clod drop off it as it hangs.
            if (h.ground != null && h.age < 60 && Fx.RANDOM.nextInt(h.age < 20 ? 2 : 5) == 0) {
                var box = e.getBoundingBox();
                Vec3 at = new Vec3(box.minX + Fx.RANDOM.nextDouble() * box.getXsize(), box.minY + 0.05,
                        box.minZ + Fx.RANDOM.nextDouble() * box.getZsize());
                Rubble.throwChunk(level, h.ground, h.groundPos, at, e.getDeltaMovement().scale(0.5), 0.05f + Fx.RANDOM.nextFloat() * 0.07f, 30);
            }
        }
    }
}
