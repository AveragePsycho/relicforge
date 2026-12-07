package com.jams.relicforge.client.qa;

import com.jams.relicforge.RelicForge;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Visual QA layer 3 (2026-12-07): the photo booth. Started with the system property {@code relicforge.photobooth}
 * (gradle {@code runPhotoBooth}, CI's photo booth job), the client makes a flat creative world, photographs every block
 * of the mod on its own in daylight, a 7 x 7 wall of every opaque full block (so repetition shows), and every item in a
 * GUI grid, writes {@code screenshots/booth/index.json} beside the pictures, and quits. tools/photo_booth/report.py
 * then looks for the missing-texture checkerboard, reads the log for model errors, and compares the shots with the
 * last run's. Without the property none of this runs.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class PhotoBooth {
    private static final Logger LOG = LogUtils.getLogger();
    static final String PROPERTY = "relicforge.photobooth";
    /** Where single blocks stand, and where walls go up (far enough apart that neither sees the other). */
    static final BlockPos BLOCK = new BlockPos(0, 120, 0), WALL = new BlockPos(1000, 120, 0);
    /** Ticks and drawn frames to wait after a change before the picture is taken (chunk sections rebuild off-thread). */
    static final int SETTLE_TICKS = 6, SETTLE_FRAMES = 4;
    /** Ticks without a new picture or stage before the booth gives up, says where it stuck, and quits. */
    static final int STALL_TICKS = 20 * 300;

    enum Stage { TITLE, LOADING, SETUP, BLOCKS, WALLS, ITEMS, FINISH, DONE }

    static Stage stage = Stage.TITLE;
    static int ticks, frames, index, waitTicks, waitFrames;
    static boolean staged;
    static List<Block> blocks = List.of(), walls = new ArrayList<>();
    static List<Item> items = List.of();
    static final List<String> index_ = new ArrayList<>();
    static File out;
    static Stage lastStage;
    static int lastIndex, lastProgress;

    public static boolean on() {
        return System.getProperty(PROPERTY) != null;
    }

    @SubscribeEvent
    public static void onFrame(TickEvent.RenderTickEvent e) {
        if (on() && e.phase == TickEvent.Phase.END) frames++;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!on() || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (stage != lastStage || index != lastIndex) {
            lastStage = stage;
            lastIndex = index;
            lastProgress = ticks;
        } else if (stage != Stage.DONE && ticks - lastProgress > STALL_TICKS) {
            LOG.error("[photo booth] stalled in {} at {} (screen {})", stage, index, mc.screen == null ? "none" : mc.screen.getClass().getName());
            finish(mc);
            return;
        }
        try {
            step(mc);
        } catch (Throwable t) {
            LOG.error("[photo booth] failed in {} at {}", stage, index, t);
            finish(mc);
        }
    }

    static void step(Minecraft mc) throws IOException {
        switch (stage) {
            case TITLE -> {
                if (!(mc.screen instanceof TitleScreen)) return;
                out = new File(mc.gameDirectory, "screenshots/booth");
                new File(out, "blocks").mkdirs();
                new File(out, "walls").mkdirs();
                new File(out, "items").mkdirs();
                mc.options.pauseOnLostFocus = false;
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                LevelSettings settings = new LevelSettings("relicforge_booth", GameType.SPECTATOR, false, Difficulty.PEACEFUL, true,
                        rules, WorldDataConfiguration.DEFAULT);
                LOG.info("[photo booth] making the booth world");
                stage = Stage.LOADING;
                mc.createWorldOpenFlows().createFreshLevel("relicforge_booth_" + System.currentTimeMillis(), settings,
                        new WorldOptions(1L, false, false),
                        ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            case LOADING -> {
                if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
                if (waitTicks == 0) waitTicks = ticks + 60;
                if (ticks < waitTicks) return;
                stage = Stage.SETUP;
            }
            case SETUP -> {
                mc.options.hideGui = true;
                mc.options.bobView().set(false);
                mc.options.fov().set(60);
                mc.options.renderDebug = false;
                MinecraftServer server = mc.getSingleplayerServer();
                List<Block> all = new ArrayList<>();
                for (var e : ForgeRegistries.BLOCKS.getEntries())
                    if (e.getKey().location().getNamespace().equals(RelicForge.MODID)) all.add(e.getValue());
                all.sort((a, b) -> key(a).compareTo(key(b)));
                blocks = all;
                List<Item> its = new ArrayList<>();
                for (var e : ForgeRegistries.ITEMS.getEntries())
                    if (e.getKey().location().getNamespace().equals(RelicForge.MODID)) its.add(e.getValue());
                its.sort((a, b) -> ForgeRegistries.ITEMS.getKey(a).compareTo(ForgeRegistries.ITEMS.getKey(b)));
                items = its;
                server.execute(() -> {
                    ServerLevel level = server.overworld();
                    level.setDayTime(6000);
                    level.setWeatherParameters(1000000, 0, false, false);
                    for (Block b : blocks) {
                        BlockState s = b.defaultBlockState();
                        if (s.getRenderShape() == RenderShape.MODEL && s.isSolidRender(level, WALL)) walls.add(b);
                    }
                });
                LOG.info("[photo booth] {} blocks, {} items", blocks.size(), items.size());
                stage = Stage.BLOCKS;
                index = -1; // -1 = the empty booth, the reference report.py tells blank shots by
                staged = false;
            }
            case BLOCKS -> {
                if (index >= blocks.size()) {
                    stage = Stage.WALLS;
                    index = 0;
                    staged = false;
                    clear(mc, BLOCK, 2);
                    return;
                }
                Block b = index < 0 ? Blocks.AIR : blocks.get(index);
                if (!staged) {
                    if (mc.screen != null) mc.setScreen(null);
                    place(mc, BLOCK, 2, b, false);
                    look(mc, BLOCK.getX() + 0.5, BLOCK.getY() + 0.5, BLOCK.getZ() + 0.5, 2.4, 1.7, 2.4);
                    settle();
                } else if (settled()) {
                    if (index < 0) shoot(mc, "blocks/_empty.png", "empty", null);
                    else shoot(mc, "blocks/" + key(b).getPath() + ".png", "block", key(b));
                    index++;
                    staged = false;
                }
            }
            case WALLS -> {
                if (index >= walls.size()) {
                    stage = Stage.ITEMS;
                    index = 0;
                    staged = false;
                    return;
                }
                Block b = walls.get(index);
                if (!staged) {
                    if (mc.screen != null) mc.setScreen(null);
                    place(mc, WALL, 3, b, true);
                    look(mc, WALL.getX() + 0.5, WALL.getY() + 0.5, WALL.getZ() + 0.5, 0.0, 0.0, -7.5);
                    settle();
                } else if (settled()) {
                    shoot(mc, "walls/" + key(b).getPath() + ".png", "wall", key(b));
                    index++;
                    staged = false;
                }
            }
            case ITEMS -> {
                int pages = (items.size() + BoothItems.PER_PAGE - 1) / BoothItems.PER_PAGE;
                if (index >= pages) {
                    mc.setScreen(null);
                    stage = Stage.FINISH;
                    waitTicks = ticks + 40;
                    return;
                }
                if (!staged) {
                    mc.setScreen(new BoothItems(items, index));
                    settle();
                } else if (settled()) {
                    String file = String.format("items/page_%02d.png", index + 1);
                    shoot(mc, file, "items", null);
                    List<Item> page = items.subList(index * BoothItems.PER_PAGE, Math.min(items.size(), (index + 1) * BoothItems.PER_PAGE));
                    StringBuilder ids = new StringBuilder();
                    for (Item it : page) ids.append(ids.length() == 0 ? "" : ",").append('"').append(ForgeRegistries.ITEMS.getKey(it)).append('"');
                    // Where the grid sits in the picture, in window pixels, so report.py can cut out each item.
                    double scale = mc.getWindow().getGuiScale();
                    int gw = mc.getWindow().getGuiScaledWidth(), gh = mc.getWindow().getGuiScaledHeight();
                    int left = (int) ((gw - BoothItems.COLS * BoothItems.CELL) / 2 * scale), top = (int) ((gh - BoothItems.ROWS * BoothItems.CELL) / 2 * scale);
                    index_.set(index_.size() - 1, index_.get(index_.size() - 1).replace("\"id\":null",
                            "\"cols\":" + BoothItems.COLS + ",\"left\":" + left + ",\"top\":" + top + ",\"cell\":" + (int) (BoothItems.CELL * scale)
                                    + ",\"ids\":[" + ids + "]"));
                    index++;
                    staged = false;
                }
            }
            case FINISH -> {
                if (ticks >= waitTicks) finish(mc);
            }
            case DONE -> {}
        }
    }

    static ResourceLocation key(Block b) {
        return ForgeRegistries.BLOCKS.getKey(b);
    }

    /** Puts {@code b} at {@code at} (a wall of it, radius r, in the x-y plane, when {@code wall}), air all round. */
    static void place(Minecraft mc, BlockPos at, int r, Block b, boolean wall) {
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-r - 1, -r - 1, -2), at.offset(r + 1, r + 1, 2)))
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            try {
                if (wall) {
                    for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -r, 0), at.offset(r, r, 0))) level.setBlock(p, b.defaultBlockState(), 2 | 16);
                } else level.setBlock(at, b.defaultBlockState(), 2 | 16);
            } catch (Throwable t) {
                LOG.warn("[photo booth] could not place {}", key(b), t);
            }
        });
    }

    static void clear(Minecraft mc, BlockPos at, int r) {
        place(mc, at, r, Blocks.AIR, false);
    }

    /** Puts the camera at the target plus (dx, dy, dz), looking at the target. */
    static void look(Minecraft mc, double tx, double ty, double tz, double dx, double dy, double dz) {
        double ex = tx + dx, ey = ty + dy, ez = tz + dz;
        double vx = -dx, vy = -dy, vz = -dz, horiz = Math.sqrt(vx * vx + vz * vz);
        float yaw = (float) (Math.toDegrees(Math.atan2(vz, vx)) - 90), pitch = (float) -Math.toDegrees(Math.atan2(vy, horiz));
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayers().get(0);
            p.setGameMode(GameType.SPECTATOR);
            p.teleportTo(server.overworld(), ex, ey - p.getEyeHeight(), ez, yaw, pitch);
        });
    }

    static void settle() {
        staged = true;
        waitTicks = ticks + SETTLE_TICKS;
        waitFrames = frames + SETTLE_FRAMES;
    }

    static boolean settled() {
        return ticks >= waitTicks && frames >= waitFrames;
    }

    static void shoot(Minecraft mc, String file, String kind, ResourceLocation id) {
        Screenshot.grab(mc.gameDirectory, "booth/" + file, mc.getMainRenderTarget(), msg -> {});
        if (index_.size() % 50 == 0) LOG.info("[photo booth] {} pictures, now {} {}", index_.size(), stage, index);
        index_.add("{\"kind\":\"" + kind + "\",\"file\":\"" + file + "\",\"id\":" + (id == null ? "null" : "\"" + id + "\"") + "}");
    }

    static void finish(Minecraft mc) {
        stage = Stage.DONE;
        try {
            if (out != null) Files.writeString(new File(out, "index.json").toPath(), "[\n" + String.join(",\n", index_) + "\n]\n",
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.error("[photo booth] could not write the index", e);
        }
        LOG.info("[photo booth] done: {} pictures", index_.size());
        mc.stop();
    }
}
