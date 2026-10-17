package com.jams.relicforge.archivist.godbox;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistStageEvent;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.fight.DamageJournal;
import com.jams.relicforge.archivist.fight.FightBlocks;
import com.jams.relicforge.archivist.fight.FightData;
import com.jams.relicforge.archivist.fight.FightRegistry;
import com.jams.relicforge.archivist.fight.TakenGround;
import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.fight.Rewind;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrays;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * The Godbox at work (design 7.2, F9 answer A): undo the fight, not the server. The damage journal plays back a chunk
 * at a time, each chunk bottom up, a few thousand blocks a tick; a block goes back to what it was unless a player has
 * built there since ({@link Rewind#restore}), with whatever was stored in it. Everything the fight spawned goes (its
 * creatures, its shards, the Hives its stations rooted), now or when its chunk next loads. When the last chunk is put
 * back the fight's records are cleared and the Archivist is {@link Stage#CURED}. A restart part way through carries on
 * from the journal, which forgets each chunk as it is put back.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Rewinding {
    private Rewinding() {}

    static final int BUDGET = 3000;

    private static ServerBossEvent bar;
    private static List<Long> queue;
    private static long current = Long.MIN_VALUE;
    private static int[] keys;
    private static int index;

    /** Opens the Godbox: the world starts going back. */
    public static void start(MinecraftServer server, String by) {
        GodboxState gs = GodboxState.of(server);
        if (gs.rewinding) return;
        gs.used = true;
        gs.rewinding = true;
        gs.usedBy = by;
        ServerLevel level = server.overworld();
        gs.total = DamageJournal.of(level).chunkCount();
        gs.setDirty();
        queue = null;
        current = Long.MIN_VALUE;
        // the fight's own: its creatures and shards where they stand, the Hives its stations rooted
        for (ServerLevel l : server.getAllLevels()) {
            List<Entity> gone = new ArrayList<>();
            for (Entity e : l.getAllEntities()) if (FightBlocks.marked(e)) gone.add(e);
            for (Entity e : gone) e.discard();
        }
        FightData d = FightData.of(server);
        Hives hs = Hives.of(level);
        for (long id : d.hives) {
            Hives.Hive h = hs.byId(id);
            if (h != null) Hives.collapse(level, h, null);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.sendSystemMessage(Component.translatable("archivist.relicforge.godbox_opened", by).withStyle(ChatFormatting.GOLD));
            p.playNotifySound(SoundEvents.BEACON_ACTIVATE, SoundSource.MASTER, 1, 0.5f);
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        GodboxState gs = GodboxState.of(server);
        if (!gs.rewinding) {
            if (bar != null) {
                bar.removeAllPlayers();
                bar = null;
            }
            return;
        }
        ServerLevel level = server.overworld();
        DamageJournal j = DamageJournal.of(level);
        if (queue == null) queue = j.chunks();
        if (current != Long.MIN_VALUE) level.getChunkSource().addRegionTicket(HOLD, new ChunkPos(current), 1, new ChunkPos(current)); // renewed
        int budget = BUDGET;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean opened = false;
        while (budget > 0) {
            if (current == Long.MIN_VALUE) {
                if (queue.isEmpty()) {
                    finish(server, gs);
                    return;
                }
                if (opened) break; // at most one chunk loaded a tick
                opened = true;
                current = queue.remove(queue.size() - 1);
                ChunkPos cp = new ChunkPos(current);
                level.getChunkSource().addRegionTicket(HOLD, cp, 1, cp); // kept loaded while it's put back
                level.getChunk(cp.x, cp.z);
                keys = j.entries(current).keySet().toIntArray();
                IntArrays.quickSort(keys, Rewind::compare);
                index = 0;
            }
            Int2ObjectOpenHashMap<DamageJournal.Entry> page = j.entries(current);
            int x0 = ChunkPos.getX(current) << 4, z0 = ChunkPos.getZ(current) << 4;
            while (budget > 0 && index < keys.length) {
                int k = keys[index++];
                DamageJournal.Entry e = page.get(k);
                if (e == null) continue;
                p.set(x0 + Rewind.x(k), Rewind.y(k), z0 + Rewind.z(k));
                put(level, p, e);
                budget--;
            }
            if (index >= keys.length) {
                j.forget(current);
                current = Long.MIN_VALUE;
            }
        }
        progress(server, gs);
    }

    /** Holds a chunk loaded while it's put back; lapses on its own a few seconds after. */
    private static final net.minecraft.server.level.TicketType<ChunkPos> HOLD =
            net.minecraft.server.level.TicketType.create("relicforge_godbox", java.util.Comparator.comparingLong(ChunkPos::toLong), 100);

    /** One block back, unless someone has built there since. */
    static void put(ServerLevel level, BlockPos pos, DamageJournal.Entry e) {
        BlockState now = level.getBlockState(pos);
        boolean replaceable = now.isAir() || now.canBeReplaced() || !now.getFluidState().isEmpty() && now.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
        // The same block counts as the fight's even if it changed state since (snow on grass, leaf distance, wetted farmland).
        if (!Rewind.restore(now.is(e.left.getBlock()), replaceable)) {
            // Someone built over it: what was stored there comes out at the spot, not lost.
            if (e.data != null && e.data.contains("Items", net.minecraft.nbt.Tag.TAG_LIST)) {
                net.minecraft.nbt.ListTag items = e.data.getList("Items", net.minecraft.nbt.Tag.TAG_COMPOUND);
                for (int i = 0; i < items.size(); i++) {
                    net.minecraft.world.item.ItemStack st = net.minecraft.world.item.ItemStack.of(items.getCompound(i));
                    if (!st.isEmpty()) net.minecraft.world.Containers.dropItemStack(level, pos.getX(), pos.getY() + 1, pos.getZ(), st);
                }
            }
            return;
        }
        if (now != e.was) {
            BlockEntity old = level.getBlockEntity(pos);
            if (old != null) net.minecraft.world.Clearable.tryClear(old);
            level.setBlock(pos, e.was, FightBlocks.QUIET);
        }
        if (e.data != null) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null) {
                be.load(e.data);
                be.setChanged();
            }
        }
    }

    private static void progress(MinecraftServer server, GodboxState gs) {
        if (bar == null) {
            bar = new ServerBossEvent(Component.translatable("archivist.relicforge.godbox_bar"), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.PROGRESS);
        }
        int left = DamageJournal.of(server.overworld()).chunkCount();
        bar.setProgress(gs.total <= 0 ? 1 : Math.max(0, Math.min(1, 1 - left / (float) gs.total)));
        if (server.getTickCount() % 40 == 0) for (ServerPlayer p : server.getPlayerList().getPlayers()) bar.addPlayer(p);
    }

    private static void finish(MinecraftServer server, GodboxState gs) {
        gs.rewinding = false;
        gs.setDirty();
        queue = null;
        DamageJournal.of(server.overworld()).clear();
        TakenGround.clear(server);
        FightData.of(server).reset();
        if (bar != null) {
            bar.removeAllPlayers();
            bar = null;
        }
        ArchivistState.stage(server, Stage.CURED);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.sendSystemMessage(Component.translatable("archivist.relicforge.godbox_done").withStyle(ChatFormatting.GOLD));
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1, 0.8f);
        }
    }

    /** Whatever the fight spawned doesn't come back once the Godbox is open. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !FightBlocks.marked(event.getEntity())) return;
        MinecraftServer server = event.getLevel().getServer();
        if (server == null) return;
        if (GodboxState.of(server).used || ArchivistState.of(server).stage() == Stage.CURED) event.setCanceled(true);
    }

    // ---- giving it -------------------------------------------------------------------------------------------------

    /** The fight is won: the world is given its Godbox, in someone's hands (or the next to log in). */
    @SubscribeEvent
    public static void onStage(ArchivistStageEvent event) {
        if (event.to() == Stage.AFTERMATH) give(event.server());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity().getServer() != null && ArchivistState.of(event.getEntity().getServer()).stage() == Stage.AFTERMATH) give(event.getEntity().getServer());
    }

    static void give(MinecraftServer server) {
        GodboxState gs = GodboxState.of(server);
        if (gs.given) return;
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) return;
        ServerPlayer to = players.get(server.overworld().getRandom().nextInt(players.size()));
        give(to);
        gs.given = true;
        gs.setDirty();
        for (ServerPlayer p : players) p.sendSystemMessage(Component.translatable("archivist.relicforge.godbox_given", to.getDisplayName()).withStyle(ChatFormatting.GOLD));
    }

    public static void give(ServerPlayer to) {
        ItemStack box = new ItemStack(FightRegistry.GODBOX.get());
        if (!to.getInventory().add(box)) to.drop(box, false);
    }

    /** Test: forget that the box was given and used (the fight's records are untouched). */
    public static void reset(MinecraftServer server) {
        GodboxState gs = GodboxState.of(server);
        gs.given = false;
        gs.used = false;
        gs.rewinding = false;
        gs.usedBy = "";
        gs.total = 0;
        gs.setDirty();
        queue = null;
        current = Long.MIN_VALUE;
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        queue = null;
        current = Long.MIN_VALUE;
        bar = null;
    }
}
