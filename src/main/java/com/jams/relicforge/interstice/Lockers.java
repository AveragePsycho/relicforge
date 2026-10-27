package com.jams.relicforge.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.realm.PlacedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * End cities as the Splicers' old quarters (Nether/End expansion 4.6, step 5). Each city gets one Splice Locker, opened
 * once by each player (loot, blueprints), and a shulker box of real loot that bites whoever first lifts its lid: one of
 * the Interstice's mimics that never got up. Put in when a player first comes near the city, on its own floor, never
 * in a city anyone has built in.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Lockers {
    private Lockers() {}

    public static final ResourceLocation LOOT = RelicForge.id("chests/splice_locker");
    /** The biting box holds the city's own treasure. */
    static final ResourceLocation BOX_LOOT = new ResourceLocation("minecraft", "chests/end_city_treasure");
    /** How often (ticks) and how far round each player (chunks) cities are looked for. */
    static final int EVERY = 200, REACH = 4;
    /** A bite: damage, and how long the lid's levitation holds. */
    static final float BITE = 6;
    static final int LIFT = 30;

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.dimension() != Level.END) return;
        if (level.getGameTime() % EVERY != 41 || !ServerConfig.intersticeSplicers()) return;
        for (ServerPlayer p : level.players()) {
            ChunkPos at = p.chunkPosition();
            for (int dx = -REACH; dx <= REACH; dx++) {
                for (int dz = -REACH; dz <= REACH; dz++) {
                    ChunkAccess c = level.getChunkSource().getChunkNow(at.x + dx, at.z + dz);
                    if (c != null) stockCities(level, c);
                }
            }
        }
    }

    private static void stockCities(ServerLevel level, ChunkAccess chunk) {
        for (Map.Entry<Structure, StructureStart> e : chunk.getAllStarts().entrySet()) {
            StructureStart start = e.getValue();
            if (!start.isValid()) continue;
            var key = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getResourceKey(e.getKey());
            if (key.isEmpty() || !key.get().equals(BuiltinStructures.END_CITY)) continue;
            long city = chunk.getPos().toLong();
            IntersticeData d = IntersticeData.of(level.getServer());
            if (d.stocked(city)) continue;
            stock(level, start, city, d);
        }
    }

    /** Puts the city's locker and its biting box in, once all of it is loaded; marks it stocked either way it's decided. */
    static void stock(ServerLevel level, StructureStart start, long city, IntersticeData d) {
        BoundingBox all = start.getBoundingBox();
        for (int x = all.minX() >> 4; x <= all.maxX() >> 4; x++) {
            for (int z = all.minZ() >> 4; z <= all.maxZ() >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return; // come back when the whole city is in
            }
        }
        d.stock(city);
        if (PlacedBlocks.get(level).anyIn(all.minX(), all.minZ(), all.maxX(), all.maxZ())) return;
        RandomSource rng = RandomSource.create(city ^ 0x5911CE10CCE5L);
        List<StructurePiece> pieces = new ArrayList<>(start.getPieces());
        java.util.Collections.shuffle(pieces, new java.util.Random(rng.nextLong()));
        BlockPos locker = null, box = null;
        for (StructurePiece piece : pieces) {
            BlockPos at = floorSpot(level, piece.getBoundingBox(), rng, true);
            if (at == null) continue;
            if (locker == null) {
                locker = at;
                level.setBlock(at, IntersticeRegistry.SPLICE_LOCKER.get().defaultBlockState()
                        .setValue(HorizontalDirectionalBlock.FACING, facing(level, at)), 3);
            } else if (box == null && at.distManhattan(locker) > 6) {
                box = at;
                BlockState s = ShulkerBoxBlock.getBlockByColor(DyeColor.PURPLE).defaultBlockState().setValue(ShulkerBoxBlock.FACING, Direction.UP);
                level.setBlock(at, s, 3);
                if (level.getBlockEntity(at) instanceof ShulkerBoxBlockEntity be) be.setLootTable(BOX_LOOT, rng.nextLong());
                break;
            }
        }
    }

    /** A spot on a piece's purpur or end-stone-brick floor, open over it, with a wall beside it; or null. */
    @Nullable
    static BlockPos floorSpot(ServerLevel level, BoundingBox b, RandomSource rng, boolean wall) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int tries = 0; tries < 48; tries++) {
            m.set(b.minX() + rng.nextInt(b.getXSpan()), b.minY() + rng.nextInt(b.getYSpan()), b.minZ() + rng.nextInt(b.getZSpan()));
            if (!level.isLoaded(m) || !level.getBlockState(m).isAir() || !level.getBlockState(m.above()).isAir()) continue;
            BlockState under = level.getBlockState(m.below());
            if (!under.is(Blocks.PURPUR_BLOCK) && !under.is(Blocks.PURPUR_PILLAR) && !under.is(Blocks.END_STONE_BRICKS)) continue;
            if (wall && facing(level, m) == null) continue;
            return m.immutable();
        }
        return null;
    }

    /** The way to face from {@code at}: away from a wall beside it, or null with none. */
    @Nullable
    static Direction facing(ServerLevel level, BlockPos at) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos w = at.relative(d);
            if (level.getBlockState(w).isFaceSturdy(level, w, d.getOpposite()) && level.getBlockState(at.relative(d.getOpposite())).isAir()) {
                return d.getOpposite();
            }
        }
        return null;
    }

    /** A player opens a locker: their own share, once. */
    static void open(ServerLevel level, BlockPos pos, ServerPlayer player) {
        if (!IntersticeData.of(level.getServer()).open(pos.asLong(), player.getUUID())) {
            level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.7f, 1.1f);
            return;
        }
        NetherEndDeeds.award(player, "interstice/locker");
        LootTable table = level.getServer().getLootData().getLootTable(LOOT);
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .withParameter(LootContextParams.THIS_ENTITY, player).withLuck(player.getLuck()).create(LootContextParamSets.CHEST);
        for (ItemStack stack : table.getRandomItems(params)) {
            if (!player.getInventory().add(stack)) player.drop(stack, false);
        }
        level.playSound(null, pos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.9f, 1.3f);
        level.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 0.6f, 0.7f);
    }

    /** A shulker box in an End city nobody placed: the first to open it gets bitten (it still opens). */
    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.END || !(event.getEntity() instanceof ServerPlayer p)) return;
        BlockPos pos = event.getPos();
        if (!(level.getBlockState(pos).getBlock() instanceof ShulkerBoxBlock) || p.isSpectator() || p.isCreative()) return;
        if (!ServerConfig.intersticeSplicers() || PlacedBlocks.get(level).placed(pos)) return;
        if (!level.structureManager().getStructureWithPieceAt(pos, BuiltinStructures.END_CITY).isValid()) return;
        if (!IntersticeData.of(level.getServer()).bite(pos.asLong())) return;
        level.playSound(null, pos, SoundEvents.SHULKER_BOX_CLOSE, SoundSource.HOSTILE, 1f, 0.6f);
        level.playSound(null, pos, SoundEvents.SHULKER_HURT_CLOSED, SoundSource.HOSTILE, 1f, 0.8f);
        p.hurt(level.damageSources().magic(), BITE);
        p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, LIFT, 0));
    }
}
