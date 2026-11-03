package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.ActRules;
import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SecretWeb;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

/**
 * Survey stakes (final review Q2 A, Jams 2026-11-03): once anyone has read a clue of a Place line, a surveyor's stake
 * stands at its spot in the overworld, a pole under a red flag, seen from a good way off, so a near miss on the
 * distance still finds it. It stands where it was put after the line is answered (the building surveyed it, and left
 * it). Nothing points at it. Saved data {@code relicforge_survey_stakes}: the Place Facts read (and whether their
 * stake is up), fate WORLD: a season turn forgets them, and the next secret's lines stake afresh.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SurveyStakes extends SavedData {
    static final String NAME = "relicforge_survey_stakes";
    /** How often waiting stakes look whether their ground is loaded yet (ticks). */
    static final int EVERY = 200;

    /** Place Facts someone has read a clue of, by "roll:fact"; those whose stake is up. */
    final Set<String> read = new HashSet<>(), up = new HashSet<>();

    static SurveyStakes of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(SurveyStakes::load, SurveyStakes::new, NAME);
    }

    static String key(int roll, int fact) {
        return roll + ":" + fact;
    }

    /** Someone read clue {@code clue}: if its line is a Place, its stake goes up (now, or once its ground loads). */
    public static void read(MinecraftServer server, SecretWeb w, int clue) {
        if (clue < 0 || clue >= w.clues.size()) return;
        SecretWeb.Fact f = w.facts.get(w.clues.get(clue).fact());
        if (f.kind() != FactKind.PLACE) return;
        SurveyStakes d = of(server);
        if (d.read.add(key(WorldSecrets.of(server).roll(), f.id()))) {
            d.setDirty();
            raise(server, d, w);
        }
    }

    /** Cards read before stakes stood (an older world): a player's Casebook counts once they're on. */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || WorldSecrets.off(p.server)) return;
        SecretWeb w = WorldSecrets.web(p.server);
        int roll = WorldSecrets.of(p.server).roll();
        for (Evidence e : Casebook.cards(p)) if (e.roll() == roll && e.firsthand()) read(p.server, w, e.clue());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % EVERY != 37) return;
        MinecraftServer server = event.getServer();
        SurveyStakes d = of(server);
        if (d.read.size() > d.up.size() && !WorldSecrets.off(server)) raise(server, d, WorldSecrets.web(server));
    }

    /** Puts up every read stake whose ground is loaded. */
    static void raise(MinecraftServer server, SurveyStakes d, SecretWeb w) {
        ServerLevel level = server.overworld();
        int roll = WorldSecrets.of(server).roll();
        BlockPos spawn = level.getSharedSpawnPos();
        for (SecretWeb.Fact f : w.facts) {
            String k = key(roll, f.id());
            if (f.kind() != FactKind.PLACE || !d.read.contains(k) || d.up.contains(k)) continue;
            int[] o = ActRules.place(f.line());
            int x = spawn.getX() + o[0], z = spawn.getZ() + o[1];
            if (!level.isLoaded(new BlockPos(x, 64, z))) continue;
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
            // On someone's place (a settled chunk) nothing is put up: they live there, they'll find it.
            if (!com.jams.relicforge.realm.PlacedBlocks.get(level).settled(ground)) stake(level, ground);
            d.up.add(k);
            d.setDirty();
        }
    }

    /** The stake: a stone footing, two posts, and a red flag on top. */
    static void stake(ServerLevel level, BlockPos at) {
        BlockState[] pole = {Blocks.COBBLESTONE_WALL.defaultBlockState(), Blocks.SPRUCE_FENCE.defaultBlockState(),
                Blocks.SPRUCE_FENCE.defaultBlockState(), Blocks.RED_BANNER.defaultBlockState().setValue(BannerBlock.ROTATION, 0)};
        for (int i = 0; i < pole.length; i++) {
            BlockPos p = at.above(i);
            if (!level.getBlockState(p).canBeReplaced() && i > 0) return;   // under a ledge: as far as it goes
            level.setBlock(p, pole[i], Block.UPDATE_ALL);
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag r = new ListTag(), u = new ListTag();
        for (String s : read) r.add(net.minecraft.nbt.StringTag.valueOf(s));
        for (String s : up) u.add(net.minecraft.nbt.StringTag.valueOf(s));
        tag.put("Read", r);
        tag.put("Up", u);
        return tag;
    }

    static SurveyStakes load(CompoundTag tag) {
        SurveyStakes d = new SurveyStakes();
        for (Tag t : tag.getList("Read", Tag.TAG_STRING)) d.read.add(t.getAsString());
        for (Tag t : tag.getList("Up", Tag.TAG_STRING)) d.up.add(t.getAsString());
        return d;
    }
}
