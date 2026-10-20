package com.jams.relicforge.nav;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.nav.SandTable;
import com.jams.relicforge.core.nav.SurveyRules;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SurveyPacket;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * World Shaper (rf112; Jams: a very, very rare Mythic survey that terraforms by manipulating the miniature, "push
 * and pull"). While your model stands, look at a spot on it: cast raises the real land there, sneak-cast lowers
 * it, a soft mound a couple of blocks high per press ({@link SurveyRules#shapeAmount}), at Mana a block. The real
 * ground heaves with grit and a rumble and the model's columns heave to match. Dug-out blocks drop at your feet.
 *
 * <p>It never touches bedrock or anything unbreakable, block entities (chests and the like), fluids, logs or
 * leaves, and asks the game (spawn protection, claim mods via the break event) before each column.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Shaper {
    private Shaper() {}

    /** A standing World Shaper model, kept server-side so a look can be traced to a column of real land. */
    private static final class Model {
        final ResourceKey<Level> dimension;
        final SurveyPacket shown;
        final SandTable table;
        final int[] heights, colours;
        long until;

        Model(ResourceKey<Level> dimension, SurveyPacket shown, long until) {
            this.dimension = dimension;
            this.shown = shown;
            this.heights = shown.heights().clone();
            this.colours = shown.colours().clone();
            this.table = new SandTable(new double[]{shown.ox(), shown.oy(), shown.oz()}, shown.cx(), shown.cz(),
                    SandTable.span(shown.radius()), heights, colours, List.of(), null, shown.life(), shown.seed());
            this.until = until;
        }
    }

    private static final Map<UUID, Model> MODELS = new HashMap<>();

    /** A World Shaper's map went up (nav.Survey): it can be shaped until it slumps. */
    static void raised(ServerPlayer player, SurveyPacket shown) {
        MODELS.put(player.getUUID(), new Model(player.level().dimension(), shown, player.level().getGameTime() + shown.life()));
    }

    @Nullable
    private static Model model(ServerPlayer player) {
        Model m = MODELS.get(player.getUUID());
        if (m == null) return null;
        if (!m.dimension.equals(player.level().dimension()) || player.level().getGameTime() > m.until) {
            MODELS.remove(player.getUUID());
            return null;
        }
        return m;
    }

    /** The column of the standing model the player is looking at, or null. */
    @Nullable
    private static int[] aim(ServerPlayer player, Model m) {
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        return m.table.aim(new double[]{eye.x, eye.y, eye.z}, new double[]{look.x, look.y, look.z}, SurveyRules.SHAPE_AIM);
    }

    /** Whether a press now would shape (cast bindings ask, so the press means shaping only when it would). */
    public static boolean aimed(ServerPlayer player) {
        Model m = model(player);
        return m != null && aim(player, m) != null;
    }

    public static void shape(ServerPlayer player, boolean raise) {
        Model m = model(player);
        int[] cell = m == null ? null : aim(player, m);
        if (cell == null) return;
        ServerLevel level = player.serverLevel();
        SpatialCore core = SpatialCore.get(player).orElse(null);
        if (core == null) return;
        ResourcePool mana = core.pool(ResourceKind.MANA);
        double[] land = m.table.landAt(cell[0], cell[1]);
        double reach = m.table.span() * SurveyRules.SHAPE_SPREAD;
        List<ItemStack> drops = new ArrayList<>();
        int moved = 0;
        boolean broke = false;
        outer:
        for (int x = (int) Math.floor(land[0] - reach); x <= (int) Math.ceil(land[0] + reach); x++) {
            for (int z = (int) Math.floor(land[1] - reach); z <= (int) Math.ceil(land[1] + reach); z++) {
                int amount = SurveyRules.shapeAmount(x + 0.5 - land[0], z + 0.5 - land[1], reach);
                if (amount <= 0) continue;
                if (!mana.canAfford(SurveyRules.SHAPE_COST * amount)) {
                    broke = true;
                    break outer;
                }
                int done = raise ? raise(level, player, x, z, amount) : lower(level, player, x, z, amount, drops);
                if (done > 0) mana.trySpend(SurveyRules.SHAPE_COST * done);
                moved += done;
            }
        }
        core.markStateDirty();
        if (moved == 0) {
            player.displayClientMessage(Component.translatable(broke ? "message.relicforge.not_enough" : "message.relicforge.shaper.stuck",
                    Component.translatable("resource.relicforge.mana")).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        drop(level, player, drops);
        if (raise) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/world_shaper");
        BlockPos at = BlockPos.containing(land[0], level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(land[0]), (int) Math.floor(land[1])), land[1]);
        level.playSound(null, at, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1.4f, raise ? 0.55f : 0.45f);
        level.playSound(null, at, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 1.2f, 0.5f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SAND_PLACE, SoundSource.PLAYERS, 0.8f, raise ? 1.2f : 0.8f);
        // The model heaves to match the land and stands a while longer.
        Survey.sampleSurface(level, m.shown.cx(), m.shown.cz(), (int) Math.floor(m.shown.cy()), m.table.span(), m.heights, m.colours);
        m.table.reshape(m.heights, m.colours);
        m.until = level.getGameTime() + SurveyRules.SHAPER_TICKS;
        SurveyPacket s = m.shown;
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), new SurveyPacket(s.caster(),
                s.ox(), s.oy(), s.oz(), s.cx(), s.cy(), s.cz(), s.radius(), m.heights.clone(), m.colours.clone(), List.of(), s.mark(),
                List.of(), s.colour(), s.seed(), SurveyRules.SHAPER_TICKS, true));
    }

    /** Whether the game lets this player change this block (spawn protection, claim mods). */
    private static boolean allowed(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        if (!player.mayInteract(level, pos) || level.getServer().isUnderSpawnProtection(level, pos, player)) return false;
        return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player));
    }

    /** Ground that may be moved: solid, breakable, no block entity, no fluid, not a tree. */
    private static boolean movable(ServerLevel level, BlockPos pos, BlockState s) {
        return !s.isAir() && !s.hasBlockEntity() && s.getFluidState().isEmpty() && s.getDestroySpeed(level, pos) >= 0
                && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && s.isCollisionShapeFullBlock(level, pos);
    }

    private static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
    }

    /** Raises column x, z by up to {@code k}: the surface block rides up on a column of what was under it. */
    private static int raise(ServerLevel level, ServerPlayer player, int x, int z, int k) {
        if (!level.hasChunk(x >> 4, z >> 4)) return 0;
        int top = top(level, x, z);
        BlockPos topPos = new BlockPos(x, top, z);
        BlockState surface = level.getBlockState(topPos);
        if (!movable(level, topPos, surface) || !allowed(level, player, topPos, surface)) return 0;
        BlockState under = level.getBlockState(topPos.below());
        BlockState fill = movable(level, topPos.below(), under) ? under : surface;
        int done = 0;
        for (int n = 1; n <= k; n++) {
            BlockPos p = topPos.above(n);
            if (p.getY() >= level.getMaxBuildHeight()) break;
            BlockState there = level.getBlockState(p);
            if (!there.isAir() && !there.canBeReplaced()) break;
            done++;
        }
        if (done == 0) return 0;
        level.setBlock(topPos, fill, Block.UPDATE_ALL);
        for (int n = 1; n < done; n++) level.setBlock(topPos.above(n), fill, Block.UPDATE_ALL);
        level.setBlock(topPos.above(done), surface, Block.UPDATE_ALL);
        // Whatever stood there rides up with it.
        for (Entity e : level.getEntities((Entity) null, new AABB(x, top + 0.5, z, x + 1, top + 1 + done + 0.5, z + 1),
                e -> !e.isPassenger())) {
            e.teleportTo(e.getX(), e.getY() + done, e.getZ());
        }
        grit(level, topPos.above(done), surface);
        return done;
    }

    /** Lowers column x, z by up to {@code k}: the surface block sinks onto what's left, the rest drops as items. */
    private static int lower(ServerLevel level, ServerPlayer player, int x, int z, int k, List<ItemStack> drops) {
        if (!level.hasChunk(x >> 4, z >> 4)) return 0;
        int top = top(level, x, z);
        BlockPos topPos = new BlockPos(x, top, z);
        BlockState surface = level.getBlockState(topPos);
        if (!movable(level, topPos, surface) || !allowed(level, player, topPos, surface)) return 0;
        int done = 0;
        for (int n = 1; n <= k; n++) {
            BlockPos p = topPos.below(n);
            BlockState s = level.getBlockState(p);
            if (p.getY() <= level.getMinBuildHeight() || !movable(level, p, s) || !allowed(level, player, p, s)) break;
            done++;
        }
        if (done == 0) return 0;
        // A plant on top goes (no drop worth keeping).
        BlockState above = level.getBlockState(topPos.above());
        if (!above.isAir() && above.canBeReplaced()) level.setBlock(topPos.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        for (int n = 1; n <= done; n++) {
            BlockPos p = topPos.below(n);
            drops.addAll(Block.getDrops(level.getBlockState(p), level, p, null, player, ItemStack.EMPTY));
        }
        for (int n = 0; n < done; n++) level.setBlock(topPos.below(n), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(topPos.below(done), surface, Block.UPDATE_ALL);
        grit(level, topPos.below(done), surface);
        return done;
    }

    private static void grit(ServerLevel level, BlockPos at, BlockState state) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.getX() + 0.5, at.getY() + 1.05, at.getZ() + 0.5,
                6, 0.35, 0.1, 0.35, 0.15);
    }

    /** Everything dug out, merged into stacks, dropped at the shaper's feet. */
    private static void drop(ServerLevel level, ServerPlayer player, List<ItemStack> drops) {
        List<ItemStack> merged = new ArrayList<>();
        for (ItemStack d : drops) {
            if (d.isEmpty()) continue;
            for (ItemStack m : merged) {
                if (ItemStack.isSameItemSameTags(m, d) && m.getCount() < m.getMaxStackSize()) {
                    int moved = Math.min(d.getCount(), m.getMaxStackSize() - m.getCount());
                    m.grow(moved);
                    d.shrink(moved);
                    if (d.isEmpty()) break;
                }
            }
            if (!d.isEmpty()) merged.add(d.copy());
        }
        for (ItemStack s : merged) {
            ItemEntity item = new ItemEntity(level, player.getX(), player.getY() + 0.5, player.getZ(), s);
            item.setDefaultPickUpDelay();
            level.addFreshEntity(item);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        MODELS.remove(event.getEntity().getUUID());
    }

    public static void clear() {
        MODELS.clear();
    }
}
