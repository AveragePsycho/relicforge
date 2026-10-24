package com.jams.relicforge.transcend;

import com.jams.relicforge.bearer.BearerEvents;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.rank.Transcendence;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.RiftPacket;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/**
 * A Transcendent relic's own power (design 8A): sneak and Unleash, and the Reflection its bearer beat comes down through
 * a small rift to fight beside them for {@link #SECONDS} seconds, casting the relic's powers, then breaks into light. Its
 * body and moves come from that relic, so nobody else can have it. Long rest, per relic, kept with the player.
 */
public final class ReflectionCall {
    private ReflectionCall() {}

    public static final int SECONDS = 45, REST_SECONDS = 20 * 60;
    /** Its health, times the bearer's. */
    static final double HEALTH = 2.5;
    static final String REST = "relicforge_reflection_rest";

    /** Sneak + Unleash on {@code slot}: true when the press was this (called or refused), false to let Unleash go on. */
    public static boolean press(ServerPlayer p, SpatialCore core, int slot) {
        if (!p.isShiftKeyDown()) return false;
        RelicGenome g = core.genome(slot);
        if (g == null || !Transcendence.is(g)) return false;
        ItemStack stack = core.seatStack(slot);
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.hasUUID(Transcendence.BOUND_TAG) && !tag.getUUID(Transcendence.BOUND_TAG).equals(p.getUUID())) {
            Juice.sound(p, "refuse", 1f, 0.8f);
            return true;
        }
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        CompoundTag kept = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag rests = kept.getCompound(REST);
        String key = Long.toString(g.seed());
        if (rests.getLong(key) > now) {
            Juice.sound(p, "refuse", 1f, 0.8f);
            return true;
        }
        Doppelganger d = ModEntities.DOPPELGANGER.get().create(level);
        if (d == null) return true;
        Vec3 side = p.getLookAngle().multiply(1, 0, 1).normalize().yRot((float) Math.PI / 2);
        Vec3 at = p.position().add(side.scale(2));
        d.moveTo(at.x, p.getY(), at.z, p.getYRot(), 0);
        d.bind(p, SECONDS * 20, 1.0);
        d.makeSpirit(com.jams.relicforge.item.RelicItem.TRANSCENDENT_RGB, false);
        for (EquipmentSlot s : EquipmentSlot.values()) d.setItemSlot(s, p.getItemBySlot(s).copy());
        double health = Math.max(10, p.getMaxHealth() * HEALTH);
        var hp = d.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(health);
        d.setHealth((float) health);
        d.setCustomName(stack.getHoverName().copy());
        level.addFreshEntity(d);
        RelicBearer.get(d).ifPresent(b -> {
            b.markRolled();
            ItemStack lent = stack.copy();
            lent.removeTagKey(Transcendence.BOUND_TAG);
            b.add(lent);
            BearerEvents.armed(d, b);
        });
        rests.putLong(key, now + REST_SECONDS * 20L);
        kept.put(REST, rests);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(p.blockPosition())),
                new RiftPacket(d.getUUID().getMostSignificantBits(), at.x, p.getY() + 1.2 + com.jams.relicforge.core.visual.RiftShape.HALF_HEIGHT * 0.6,
                        at.z, p.getYRot(), 0, 20));
        level.sendParticles(ParticleTypes.END_ROD, at.x, p.getY() + 1, at.z, 50, 0.4, 1, 0.4, 0.1);
        level.playSound(null, d.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 2f, 0.7f);
        return true;
    }
}
