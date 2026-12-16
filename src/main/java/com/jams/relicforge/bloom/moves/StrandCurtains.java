package com.jams.relicforge.bloom.moves;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bloom.dress.BloomBlocks;
import com.jams.relicforge.bloom.dress.CurtainBlock;
import com.jams.relicforge.bloom.dress.GrowthBlock;
import com.jams.relicforge.core.bloom.BloomMoveRules;
import com.jams.relicforge.entity.BloomedFacsimile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * A Rooted Dweller's Strand Curtain: strands it hangs across a doorway at head height (thread G's curtain block, which
 * slows whoever pushes through and rustles a noise the Bloom hears). One per Dweller at a time; it withers after
 * {@link BloomMoveRules#STRAND_LIFE}. Cut silently with a blade while crouched (breaking it makes no noise); fire burns it.
 * Never in settled ground.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class StrandCurtains {
    private StrandCurtains() {}

    private record Hung(UUID by, BlockPos pos, long until) {}

    private static final Map<ServerLevel, List<Hung>> HUNG = new WeakHashMap<>();

    static boolean hasOwn(ServerLevel level, net.minecraft.world.entity.Mob b) {
        List<Hung> l = HUNG.get(level);
        if (l == null) return false;
        for (Hung h : l) if (h.by().equals(b.getUUID())) return true;
        return false;
    }

    /** Hangs strands across the doorway at {@code floor} (from its lintel down to head height). */
    static boolean hang(ServerLevel level, net.minecraft.world.entity.Mob b, BlockPos floor, boolean ashen) {
        BlockPos at = floor.above();
        if (!level.getBlockState(at).isAir() || com.jams.relicforge.realm.PlacedBlocks.get(level).settled(at)) return false;
        if (!com.jams.relicforge.cast.Casters.mayEdit(level, b, at, null)) return false;
        BlockState s = BloomBlocks.CURTAIN.get().defaultBlockState().setValue(GrowthBlock.ASHEN, ashen);
        if (!s.canSurvive(level, at)) return false;
        level.setBlock(at, s, 3);
        HUNG.computeIfAbsent(level, k -> new ArrayList<>()).add(new Hung(b.getUUID(), at, level.getGameTime() + BloomMoveRules.STRAND_LIFE));
        level.playSound(null, at, SoundEvents.WEEPING_VINES_PLACE, SoundSource.HOSTILE, 1f, 0.6f);
        return true;
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level) || level.getGameTime() % 40 != 0) return;
        List<Hung> l = HUNG.get(level);
        if (l == null) return;
        long now = level.getGameTime();
        for (Iterator<Hung> it = l.iterator(); it.hasNext(); ) {
            Hung h = it.next();
            boolean there = level.isLoaded(h.pos()) && level.getBlockState(h.pos()).getBlock() instanceof CurtainBlock;
            if (!there) {
                it.remove();
            } else if (now >= h.until()) {
                level.removeBlock(h.pos(), false);
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel l) HUNG.remove(l);
    }
}
