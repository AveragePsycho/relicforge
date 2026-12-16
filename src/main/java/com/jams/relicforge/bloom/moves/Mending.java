package com.jams.relicforge.bloom.moves;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.bloom.BloomMoveRules;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A Fruiting Ward's Mend Bloom (E7 A): kin it sprays regrow their broken and lost limbs as fibre over
 * {@link BloomMoveRules#MEND_REGROW}, so crawlers stand back up. Fibre threads off the stumps while it grows.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Mending {
    private Mending() {}

    private static final Map<LivingEntity, Long> GROWING = new WeakHashMap<>();

    public static void start(ServerLevel level, LivingEntity e) {
        var limbs = com.jams.relicforge.gore.Limbs.get(e);
        if (limbs == null || limbs.state() == 0) return;
        GROWING.putIfAbsent(e, level.getGameTime() + BloomMoveRules.MEND_REGROW);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || GROWING.isEmpty()) return;
        for (Iterator<Map.Entry<LivingEntity, Long>> it = GROWING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<LivingEntity, Long> en = it.next();
            LivingEntity e = en.getKey();
            if (!e.isAlive() || !(e.level() instanceof ServerLevel level)) {
                it.remove();
                continue;
            }
            if (level.getGameTime() % 10 == 0) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MUSHROOM_STEM.defaultBlockState()),
                        e.getX(), e.getY(0.5), e.getZ(), 3, 0.3, 0.4, 0.3, 0.02);
            }
            if (level.getGameTime() >= en.getValue()) {
                com.jams.relicforge.gore.GoreEvents.regrowLimbs(e);
                it.remove();
            }
        }
    }
}
