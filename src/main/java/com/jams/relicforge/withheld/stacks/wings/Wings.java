package com.jams.relicforge.withheld.stacks.wings;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.withheld.ExtrudeRules;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.withheld.Withheld;
import com.jams.relicforge.withheld.extrude.UnfiledDrawer;
import com.jams.relicforge.withheld.stacks.HouseWing;
import com.jams.relicforge.withheld.stacks.Rooms;
import com.jams.relicforge.withheld.stacks.Stacks;
import com.jams.relicforge.withheld.stacks.WingBuilder;
import com.jams.relicforge.withheld.stacks.puzzle.SignoffSheetBlock;
import com.jams.relicforge.withheld.stacks.puzzle.ValveBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The other seven Vaults' wings in the Stacks (Vault dungeons step 6), each in its suite's look with its own puzzle
 * (rooms in {@code structures/withheld/<suite>/}, drafted by tools/gen_wing_rooms.py):
 * V2 the Works in Progress (sign-off sheets in order), V3 the Crawlspace (valves till none hiss), V4 the Loom (tie every
 * strand peg at once), V5 the Compartments (flood or blow ballast to cross), V6 the Plating Shop (conveyors through
 * presses), V7 Off the Plan (the cell numbered one more than exists), V8 the Drawers (drawers pulled out into steps).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Wings {
    private Wings() {}

    static BlockState b(Block block) {
        return block.defaultBlockState();
    }

    /** Called once, by the Stacks: every wing but the Fly Loft. */
    public static void registerAll() {
        Stacks.register(Suite.CONFISCATION, new HouseWing(() -> new WingBuilder.Palette(b(ModBlocks.BACKROOMS_WALLPAPER.get()),
                b(ModBlocks.BACKROOMS_CARPET.get()), b(ModBlocks.BACKROOMS_CEILING.get()), b(ModBlocks.FLUORESCENT_PANEL.get())),
                Set.of("puzzle_signoff", "puzzle_signoff_long"), ModBlocks.SHEETING) {
            @Override
            protected void dressed(ServerLevel level, DungeonPlan plan, DungeonPlan.Placed room, String name, BlockPos origin, int growth) {
                if (name.startsWith("puzzle_signoff")) shuffleSheets(level, room, origin, new Random(plan.seed() * 31 + room.index()));
            }
        });
        Stacks.register(Suite.PIPEWORK, new HouseWing(() -> new WingBuilder.Palette(b(Blocks.POLISHED_BLACKSTONE_BRICKS), b(Blocks.SMOOTH_BASALT),
                b(Blocks.BLACKSTONE), b(Blocks.SHROOMLIGHT)), Set.of("puzzle_valves", "puzzle_valves_gallery"), ModBlocks.PIPE_GRATE) {
            @Override
            protected void dressed(ServerLevel level, DungeonPlan plan, DungeonPlan.Placed room, String name, BlockPos origin, int growth) {
                if (name.startsWith("puzzle_valves")) setValves(level, room, origin, new Random(plan.seed() * 37 + room.index()));
            }
        });
        Stacks.register(Suite.CRADLE, new HouseWing(() -> new WingBuilder.Palette(b(Blocks.END_STONE_BRICKS), b(Blocks.PURPUR_BLOCK),
                b(Blocks.END_STONE_BRICKS), b(Blocks.PEARLESCENT_FROGLIGHT)), Set.of("puzzle_strands", "puzzle_strands_span"), ModBlocks.WOVEN_SCREEN));
        Stacks.register(Suite.BALLAST, new HouseWing(() -> new WingBuilder.Palette(b(Blocks.WAXED_WEATHERED_CUT_COPPER),
                b(Blocks.WAXED_CUT_COPPER), b(Blocks.IRON_BLOCK), b(Blocks.SEA_LANTERN)), Set.of(), ModBlocks.PIPE_GRATE));
        Stacks.register(Suite.ABLATIVE, new HouseWing(() -> new WingBuilder.Palette(b(Blocks.POLISHED_DEEPSLATE), b(Blocks.DEEPSLATE_TILES),
                b(Blocks.DEEPSLATE_TILES), b(Blocks.VERDANT_FROGLIGHT)), Set.of(), ModBlocks.PIPE_GRATE));
        Stacks.register(Suite.REFILING, new HouseWing(() -> new WingBuilder.Palette(b(Blocks.BLACK_CONCRETE), b(ModBlocks.BACKROOMS_CARPET.get()),
                b(ModBlocks.BACKROOMS_CEILING.get()), b(ModBlocks.FLUORESCENT_PANEL.get())), Set.of("puzzle_cells", "puzzle_cells_wide"),
                ModBlocks.FILING_SHUTTER));
        Stacks.register(Suite.EXTRUDE, new HouseWing(() -> new WingBuilder.Palette(b(Blocks.OAK_PLANKS), b(Blocks.WHITE_WOOL),
                b(Blocks.SMOOTH_STONE), b(Blocks.OCHRE_FROGLIGHT)), Set.of(), ModBlocks.FILING_SHUTTER) {
            @Nullable
            @Override
            public Entity guardian(ServerLevel level, BlockPos at, Suite s) {
                return drawerMarker(level, at);
            }
        });
    }

    /** Every block of {@code room} in the world. */
    static Iterable<BlockPos> cells(DungeonPlan.Placed room, BlockPos origin) {
        BlockPos c = origin.offset(room.x(), room.y(), room.z());
        return BlockPos.betweenClosed(c, c.offset(room.sx() - 1, room.sy() - 1, room.sz() - 1));
    }

    /** V2: the sheets' numbers dealt out afresh each growth, so the order has to be read off them. */
    static void shuffleSheets(ServerLevel level, DungeonPlan.Placed room, BlockPos origin, Random rng) {
        List<BlockPos> sheets = new ArrayList<>();
        for (BlockPos p : cells(room, origin)) if (level.getBlockState(p).getBlock() instanceof SignoffSheetBlock) sheets.add(p.immutable());
        List<Integer> numbers = new ArrayList<>();
        for (int i = 1; i <= sheets.size(); i++) numbers.add(Math.min(4, i));
        Collections.shuffle(numbers, rng);
        for (int i = 0; i < sheets.size(); i++)
            level.setBlock(sheets.get(i), level.getBlockState(sheets.get(i)).setValue(SignoffSheetBlock.NUMBER, numbers.get(i))
                    .setValue(SignoffSheetBlock.SIGNED, false), Block.UPDATE_CLIENTS);
    }

    /** V3: which way each valve should stand, and how it starts (at least one wrong). */
    static void setValves(ServerLevel level, DungeonPlan.Placed room, BlockPos origin, Random rng) {
        List<BlockPos> valves = new ArrayList<>();
        for (BlockPos p : cells(room, origin)) if (level.getBlockState(p).getBlock() instanceof ValveBlock) valves.add(p.immutable());
        int wrong = valves.isEmpty() ? -1 : rng.nextInt(valves.size());
        for (int i = 0; i < valves.size(); i++) {
            boolean want = rng.nextBoolean(), open = i == wrong ? !want : rng.nextBoolean();
            level.setBlock(valves.get(i), level.getBlockState(valves.get(i)).setValue(ValveBlock.WANT, want).setValue(ValveBlock.OPEN, open),
                    Block.UPDATE_CLIENTS);
        }
    }

    // --- V8: the Drawers' own walls, in the arena ------------------------------------------------------------

    /** The Unfiled Drawer has no body: a marker in the arena, and the arena's walls fight while anyone's in it. */
    static Entity drawerMarker(ServerLevel level, BlockPos at) {
        ArmorStand s = EntityType.ARMOR_STAND.create(level);
        if (s == null) return null;
        s.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 0, 0);
        s.setInvisible(true);
        s.setInvulnerable(true);
        s.setNoGravity(true);
        s.setSilent(true);
        s.getPersistentData().putLong(UnfiledDrawer.RUNNERS, at.asLong());
        level.addFreshEntity(s);
        level.playSound(null, at, SoundEvents.PISTON_CONTRACT, SoundSource.HOSTILE, 1.5f, 0.4f);
        return s;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % ExtrudeRules.BEAT != 0) return;
        ServerLevel level = Stacks.level(server);
        if (level == null || level.players().isEmpty()) return;
        AABB near = null;
        for (ServerPlayer p : level.players()) near = near == null ? p.getBoundingBox().inflate(48) : near.minmax(p.getBoundingBox().inflate(48));
        for (ArmorStand s : level.getEntitiesOfClass(ArmorStand.class, near, e -> e.getPersistentData().contains(UnfiledDrawer.RUNNERS))) {
            int[] b = Rooms.box(level, s.blockPosition());
            AABB in = new AABB(b[0] + 1, b[1] + 1, b[2] + 1, b[3], b[4], b[5]);
            boolean any = false;
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.isCreative() || !in.contains(p.position())) continue;
                any = true;
                UnfiledDrawer.punch(level, s.blockPosition(), p);
            }
            if (!any) continue;
            int lived = s.getPersistentData().getInt(UnfiledDrawer.LIVED) + ExtrudeRules.BEAT;
            s.getPersistentData().putInt(UnfiledDrawer.LIVED, lived);
            if (lived >= ExtrudeRules.FIGHT) {
                Withheld.guardianFell(server, Suite.EXTRUDE);
                level.playSound(null, s.blockPosition(), com.jams.relicforge.secret.BuildingSounds.HUM_BACK, SoundSource.HOSTILE, 1f, 0.6f);
                level.playSound(null, s.blockPosition(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.HOSTILE, 1.5f, 0.4f);
                s.discard();
            }
        }
    }
}
