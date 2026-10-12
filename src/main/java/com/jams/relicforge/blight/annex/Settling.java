package com.jams.relicforge.blight.annex;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexRules;
import com.mojang.brigadier.ParseResults;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerSetSpawnEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.Iterator;
import java.util.Map;

/**
 * Why you can't live in the Annex (part 5, section 7; step 2). No spawn there: beds and anchors crumble. It takes what
 * you build: a block you place is noted, and once it has stood a while the Annex takes it back (containers with what's
 * in them). No forced loading. The one exception is a lit Ward Lantern's bubble.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Settling {
    private Settling() {}

    private static boolean annex(net.minecraft.world.level.Level level) {
        return level.dimension().equals(Breaches.ANNEX);
    }

    // --- no spawn ----------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!annex(event.getLevel())) return;
        BlockState s = event.getLevel().getBlockState(event.getPos());
        if (!(s.getBlock() instanceof BedBlock) && !(s.getBlock() instanceof RespawnAnchorBlock)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        crumble(level, event.getPos());
        event.getEntity().displayClientMessage(Component.translatable("annex.relicforge.bed"), true);
    }

    @SubscribeEvent
    public static void onSetSpawn(PlayerSetSpawnEvent event) {
        if (Breaches.ANNEX.equals(event.getSpawnLevel()) && !event.isForced()) event.setCanceled(true);
    }

    /** A block the Annex takes: it flakes away into the Annex's blue. */
    static void crumble(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof Clearable c) c.clearContent(); // what's in it goes with it
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        int c = Aspect.ANNEX.colour;
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 1.2f);
        level.sendParticles(dust, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 14, 0.35, 0.35, 0.35, 0);
        level.sendParticles(ParticleTypes.ASH, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.02);
        level.playSound(null, pos, SoundEvents.SCULK_BLOCK_BREAK, SoundSource.BLOCKS, 0.8f, 0.6f);
    }

    // --- it takes what you build -------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !annex(level)) return;
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isCreative()) return;
        BlockState s = event.getPlacedBlock();
        if (s.getBlock() instanceof WardLanternBlock) return;
        Breaches b = Breaches.of(level.getServer());
        Breaches.Region r = b.at(event.getPos());
        if (r == null) return;
        long key = event.getPos().asLong();
        r.placed.remove(key);
        r.placed.put(key, level.getGameTime());
        if (fromHaul(p, s)) r.placedOwn.remove(key);
        else r.placedOwn.add(key);
        // Past the cap, the oldest are taken at once.
        Iterator<Long> it = r.placed.keySet().iterator();
        while (r.placed.size() > AnnexRules.PLACED_CAP && it.hasNext()) {
            long old = it.next();
            it.remove();
            r.placedOwn.remove(old);
            BlockPos q = BlockPos.of(old);
            if (level.isLoaded(q) && takeable(level.getBlockState(q))) crumble(level, q);
        }
        b.setDirty();
    }

    /** Whether the block was placed from haul (the stack in hand that places it is marked). */
    private static boolean fromHaul(ServerPlayer p, BlockState placed) {
        for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
            net.minecraft.world.item.ItemStack held = p.getItemInHand(hand);
            if (held.getItem() instanceof net.minecraft.world.item.BlockItem bi && bi.getBlock() == placed.getBlock()) return Haul.is(held);
        }
        return false;
    }

    /** What the Annex never takes as a placed block: a death cache or a Lantern that has since stood on the spot. */
    private static boolean takeable(BlockState s) {
        return !s.isAir() && !(s.getBlock() instanceof AnnexCacheBlock) && !(s.getBlock() instanceof WardLanternBlock);
    }

    /** Own blocks broken by a player in the Annex lately: their drops are that player's (position, then who and when). */
    private static final Map<Long, Object[]> BROKEN = new java.util.concurrent.ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !annex(level) || !(event.getPlayer() instanceof ServerPlayer p)) return;
        BlockState s = event.getState();
        if (s.getBlock() instanceof WardLanternBlock && !p.isCreative()) {
            // A lit or spent Lantern is gone when it's taken down; it can't be carried off and lit again.
            event.setCanceled(true);
            crumble(level, event.getPos());
            return;
        }
        Breaches b = Breaches.of(level.getServer());
        Breaches.Region r = b.at(event.getPos());
        if (r == null) return;
        long key = event.getPos().asLong();
        if (r.placed.remove(key) == null) return;
        if (r.placedOwn.remove(key)) BROKEN.put(key, new Object[]{p.getUUID(), level.getGameTime()});
        b.setDirty();
    }

    /** Drops of an own block just broken are thrown by its owner, so picking them up doesn't make them haul. */
    @SubscribeEvent
    public static void onJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if (BROKEN.isEmpty() || !(event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item)
                || !(event.getLevel() instanceof ServerLevel level) || !annex(level)) return;
        long now = level.getGameTime();
        BROKEN.values().removeIf(v -> now - (Long) v[1] > 2);
        Object[] who = BROKEN.get(BlockPos.containing(item.getX(), item.getY(), item.getZ()).asLong());
        if (who != null) item.setThrower((java.util.UUID) who[0]);
    }

    /** Every second, in a region with players: the oldest placed blocks that have stood long enough are taken. */
    static boolean take(ServerLevel annex, Breaches.Region r) {
        if (r.placed.isEmpty()) return false;
        long now = annex.getGameTime();
        boolean noticed = r.attention.stage().ordinal() >= com.jams.relicforge.core.blight.annex.Attention.Stage.NOTICED.ordinal();
        if (!noticed) return false;
        int taken = 0;
        boolean changed = false;
        Iterator<Map.Entry<Long, Long>> it = r.placed.entrySet().iterator();
        while (it.hasNext() && taken < AnnexRules.TAKES_PER_SECOND) {
            Map.Entry<Long, Long> e = it.next();
            if (!AnnexRules.taken(e.getValue(), now, true)) break; // in placing order, so the rest are younger
            BlockPos pos = BlockPos.of(e.getKey());
            if (!annex.isLoaded(pos)) continue;
            if (r.inBubble(pos, now)) continue; // the Lantern's bubble keeps it for now
            it.remove();
            r.placedOwn.remove(e.getKey());
            changed = true;
            if (!takeable(annex.getBlockState(pos))) continue;
            crumble(annex, pos);
            taken++;
        }
        return changed;
    }

    // --- no forced loading -------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onCommand(CommandEvent event) {
        ParseResults<CommandSourceStack> parse = event.getParseResults();
        String cmd = parse.getReader().getString().trim();
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        if (!cmd.startsWith("forceload")) return;
        CommandSourceStack src = parse.getContext().getSource();
        if (!annex(src.getLevel())) return;
        event.setCanceled(true);
        src.sendFailure(Component.translatable("annex.relicforge.no_forceload"));
    }

    /** Every second: chunks forced in the Annex (by a command run from elsewhere, or anything else) are let go. */
    static void unforce(ServerLevel annex) {
        if (annex.getForcedChunks().isEmpty()) return;
        for (long l : annex.getForcedChunks().toLongArray()) annex.setChunkForced(ChunkPos.getX(l), ChunkPos.getZ(l), false);
    }
}
