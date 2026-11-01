package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Seal sites set into the Backrooms the way clues are (lazily, near a player in the right level), one per seal, kept
 * for the season: a Department Head's portrait (its weakness) and a thin wall (a thin place). Saved data
 * {@code relicforge_seal_sites}, fate WORLD.
 * <ul>
 *   <li><b>A Head's weakness</b> ({@link SealRules#weakness}): answered at the portrait. Open, the Head of that level is
 *   left open for a few seconds after landing one of its room moves, taking {@link SealRules#OPEN_DAMAGE} times the
 *   damage; a soft crack of its plating is the only tell.</li>
 *   <li><b>A thin place</b>: two blocks of a level's wall that are wallpaper over nothing. Its lines only take at the
 *   time of day its wall is thin ({@link SealRules#thinHour}); open, a bare hand on it lets you through, onto the first
 *   Off-Plan floor, and back out the same wall.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SealSites extends SavedData {
    /** Ticks between placing passes. */
    static final int EVERY = 400;

    /** Where each seal's site stands (by seal id). */
    final Map<Integer, Clues.Spot> spots = new HashMap<>();
    int roll;

    public static SealSites of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(SealSites::load, SealSites::new, "relicforge_seal_sites");
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Roll", roll);
        ListTag list = new ListTag();
        for (Map.Entry<Integer, Clues.Spot> e : spots.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putInt("Seal", e.getKey());
            t.putString("Dim", e.getValue().dim().toString());
            t.putLong("Pos", e.getValue().pos().asLong());
            list.add(t);
        }
        tag.put("Spots", list);
        return tag;
    }

    static SealSites load(CompoundTag tag) {
        SealSites d = new SealSites();
        d.roll = tag.getInt("Roll");
        for (Tag x : tag.getList("Spots", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            d.spots.put(t.getInt("Seal"), new Clues.Spot(new ResourceLocation(t.getString("Dim")), BlockPos.of(t.getLong("Pos"))));
        }
        return d;
    }

    /** Season turn: the new roll's sites go up afresh (the old ones are left where they stand, dead). */
    void sync(MinecraftServer server) {
        int r = WorldSecrets.of(server).roll();
        if (roll == r) return;
        roll = r;
        spots.clear();
        setDirty();
    }

    // --- placing -------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 31 || WorldSecrets.off(server)) return;
        pass(server);
    }

    /** Sets up any site whose level a player stands in and that isn't up yet (or was lost to a regrown region). */
    public static int pass(MinecraftServer server) {
        SealSites d = of(server);
        d.sync(server);
        SecretWeb w = WorldSecrets.web(server);
        RandomSource rng = server.overworld().getRandom();
        int set = 0;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.isSpectator() || !(p.level() instanceof ServerLevel level)) continue;
            BackroomsLevels.Def def = BackroomsLevels.of(level);
            if (def == null) continue;
            for (SecretWeb.Seal s : w.seals) {
                SealRules.Site site = SealRules.site(s.kind());
                if (site != SealRules.Site.HEAD && site != SealRules.Site.THIN) continue;
                if (!def.id().equals(level(w, s)) || standing(server, d, s.id())) continue;
                BlockPos at = Clues.wallSpot(level, p, rng);
                if (at == null) continue;
                Direction facing = Clues.facing(level, at);
                if (facing == null) continue;
                if (site == SealRules.Site.HEAD) {
                    level.setBlock(at, ModBlocks.HEAD_PORTRAIT.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing), Block.UPDATE_ALL);
                    d.spots.put(s.id(), new Clues.Spot(level.dimension().location(), at.immutable()));
                } else {
                    // The wall behind the spot, feet and head: wallpaper over nothing.
                    BlockPos head = at.relative(facing.getOpposite()), feet = head.below();
                    if (!level.getBlockState(feet).isSolidRender(level, feet) || level.getBlockEntity(feet) != null || level.getBlockEntity(head) != null) continue;
                    BlockState thin = ModBlocks.THIN_WALL.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing);
                    level.setBlock(feet, thin, Block.UPDATE_ALL);
                    level.setBlock(head, thin, Block.UPDATE_ALL);
                    d.spots.put(s.id(), new Clues.Spot(level.dimension().location(), feet.immutable()));
                }
                d.setDirty();
                set++;
            }
        }
        return set;
    }

    static String level(SecretWeb w, SecretWeb.Seal s) {
        return SealRules.siteLevel(w, s, s.kind() == SealKind.HEAD_WEAKNESS ? FactKind.HEAD_TELL : FactKind.THIN_WALL);
    }

    /** Whether seal {@code id}'s site is still up (unloaded counts as up). */
    static boolean standing(MinecraftServer server, SealSites d, int id) {
        Clues.Spot s = d.spots.get(id);
        if (s == null) return false;
        ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, s.dim()));
        if (level == null || !level.isLoaded(s.pos())) return true;
        BlockState st = level.getBlockState(s.pos());
        if (st.is(ModBlocks.HEAD_PORTRAIT.get()) || st.is(ModBlocks.THIN_WALL.get())) return true;
        d.spots.remove(id);
        d.setDirty();
        return false;
    }

    // --- the thin place ------------------------------------------------------------------------------

    /** The thin-place seal whose wall is at {@code pos} (either block), or null. */
    @Nullable
    static SecretWeb.Seal thinAt(MinecraftServer server, Level level, BlockPos pos) {
        SecretWeb w = WorldSecrets.web(server);
        SealSites d = of(server);
        for (Map.Entry<Integer, Clues.Spot> e : d.spots.entrySet()) {
            Clues.Spot s = e.getValue();
            if (!s.dim().equals(level.dimension().location())) continue;
            if (!s.pos().equals(pos) && !s.pos().above().equals(pos)) continue;
            if (e.getKey() < w.seals.size() && w.seals.get(e.getKey()).kind() == SealKind.THIN_PLACE) return w.seals.get(e.getKey());
        }
        return null;
    }

    /** Whether a thin wall's lines take now: at the time of day its wall is thin. */
    static boolean thinNow(MinecraftServer server, Level level, BlockPos pos) {
        SecretWeb.Seal s = thinAt(server, level, pos);
        if (s == null) return false;
        int h = SealRules.thinHour(WorldSecrets.web(server), s);
        return h < 0 || SealRules.timeOfDay(level.getDayTime()) == h;
    }

    /** A bare hand on a thin wall at {@code lower}: shut, its panel; open, through it onto the first Off-Plan floor. */
    public static void thin(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        BlockPos lower = level.getBlockState(pos.below()).is(ModBlocks.THIN_WALL.get()) ? pos.below() : pos;
        SecretWeb.Seal s = thinAt(p.server, level, lower);
        if (s == null) return;
        if (!WorldSecrets.openSeals(p.server).contains(s.id())) {
            Seals.panel(p, lower, SealRules.Site.THIN);
            return;
        }
        level.playSound(null, lower, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 0.8f, 0.5f);
        CompoundTag from = new CompoundTag();
        from.putString("Dim", level.dimension().location().toString());
        from.putLong("Pos", lower.asLong());
        OffPlan.ride(p.server, 1, List.of(p), from);
    }

    // --- the Head's weakness -------------------------------------------------------------------------

    /**
     * {@code head} just landed room move {@code move}: if a weakness seal for its level is open and that's the move, it's
     * open for the weakness's seconds (kept on the Head as a game time).
     */
    public static void landed(DepartmentHead head, String move) {
        if (!(head.level() instanceof ServerLevel sl) || head.acting() != null) return;
        MinecraftServer server = sl.getServer();
        if (WorldSecrets.off(server)) return;
        SecretWeb w = WorldSecrets.web(server);
        Set<Integer> open = WorldSecrets.openSeals(server);
        List<String> moves = new ArrayList<>(head.roomMoves());
        if (moves.isEmpty()) return;
        java.util.Collections.sort(moves);
        if (!moves.contains(move)) return;
        Acts.headLanded(head, head.levelId(), moves.indexOf(move), moves.size());
        for (SecretWeb.Seal s : w.seals) {
            if (s.kind() != SealKind.HEAD_WEAKNESS || !open.contains(s.id())) continue;
            SealRules.Weakness k = SealRules.weakness(w, s);
            int seconds = k.level().equals(head.levelId()) ? k.opens(moves.indexOf(move), moves.size()) : 0;
            if (seconds <= 0) continue;
            head.getPersistentData().putLong(OPEN_UNTIL, sl.getGameTime() + 20L * seconds);
            sl.playSound(null, head.blockPosition(), SoundEvents.SHIELD_BREAK, SoundSource.HOSTILE, 0.8f, 0.6f);
            return;
        }
    }

    static final String OPEN_UNTIL = "relicforge_open_until";

    /** Damage to a Head, made more while it's open. */
    public static float hurt(DepartmentHead head, float amount) {
        long until = head.getPersistentData().getLong(OPEN_UNTIL);
        return until > 0 && head.level().getGameTime() < until ? amount * SealRules.OPEN_DAMAGE : amount;
    }
}
