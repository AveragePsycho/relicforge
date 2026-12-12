package com.jams.relicforge.client.qa;

import com.jams.relicforge.RelicForge;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import com.jams.relicforge.client.CharacterScreen;
import com.jams.relicforge.client.crew.CrewHudMover;
import com.jams.relicforge.client.crew.CrewScreen;
import com.jams.relicforge.client.guide.GuideScreen;
import com.jams.relicforge.client.ui.SettingsScreen;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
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
 * of the mod on its own in daylight, a 7 x 7 wall of every opaque full block (so repetition shows), every item in a
 * GUI grid, every living entity (still, AI off), every structure template on the ground with its top layer lifted off,
 * and the screens that open without server data, then writes {@code screenshots/booth/index.json} beside the pictures, and quits. tools/photo_booth/report.py
 * then looks for the missing-texture checkerboard, reads the log for model errors, and compares the shots with the
 * last run's. Without the property none of this runs.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class PhotoBooth {
    private static final Logger LOG = LogUtils.getLogger();
    static final String PROPERTY = "relicforge.photobooth";
    /** Where single blocks stand, and where walls go up (far enough apart that neither sees the other). */
    static final BlockPos BLOCK = new BlockPos(0, 120, 0), WALL = new BlockPos(1000, 120, 0), MOB = new BlockPos(2000, 120, 0);
    /** Structure scenes stand on the flat world's grass, each in its own spot along x from here. */
    static final BlockPos SCENE = new BlockPos(5000, -60, 0);
    static final int SCENE_STEP = 96;
    /** Ticks and drawn frames to wait after a change before the picture is taken (chunk sections rebuild off-thread). */
    static final int SETTLE_TICKS = 6, SETTLE_FRAMES = 4;
    /** Ticks without a new picture or stage before the booth gives up, says where it stuck, and quits. */
    static final int STALL_TICKS = 20 * 300;
    /** A narrow lens for single blocks and mobs, so one fills most of the frame (about 35 screen px per texel at 720 p);
     *  the wide one for walls and scenes. */
    static final int CLOSE_FOV = 30, WIDE_FOV = 60;

    enum Stage { TITLE, LOADING, SETUP, BLOCKS, WALLS, ITEMS, MOBS, SCENES, SCREENS, FINISH, DONE }

    static Stage stage = Stage.TITLE;
    static int ticks, frames, index, waitTicks, waitFrames;
    static boolean staged;
    static List<Block> blocks = List.of(), walls = new ArrayList<>();
    static List<Item> items = List.of();
    /** Living entity types, with the width and height of a fresh one (camera distance). */
    static final List<EntityType<?>> mobs = new ArrayList<>();
    static final Map<EntityType<?>, float[]> mobSize = new HashMap<>();
    static List<ResourceLocation> scenes = List.of();
    static final java.util.Set<EntityType<?>> noRenderer = new java.util.HashSet<>();
    static Entity shown;
    /** Screens that open without server data (the rest need a packet's contents and are left to later). */
    static final List<Map.Entry<String, Supplier<Screen>>> SCREENS = List.of(
            Map.entry("settings", () -> new SettingsScreen(null)),
            Map.entry("guide", GuideScreen::new),
            Map.entry("character", CharacterScreen::new),
            Map.entry("crew", () -> new CrewScreen(null)),
            Map.entry("crew_hud_mover", () -> new CrewHudMover(null)));
    // The kit fan and radial menu close at once unless their key is held, so they are not photographed.
    static final List<String> index_ = new ArrayList<>();
    static File out;
    static Stage lastStage;
    static int lastIndex, lastProgress;

    public static boolean on() {
        return System.getProperty(PROPERTY) != null && !ScopeProbe.on();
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
                for (String dir : new String[]{"mobs", "scenes", "screens"}) new File(out, dir).mkdirs();
                mc.options.pauseOnLostFocus = false;
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                LevelSettings settings = new LevelSettings("relicforge_booth", GameType.SPECTATOR, false, Difficulty.NORMAL, true,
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
                mc.options.fov().set(CLOSE_FOV); // blocks first; walls and scenes widen it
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
                scenes = server.getStructureManager().listTemplates()
                        .filter(id -> id.getNamespace().equals(RelicForge.MODID)).sorted().toList();
                server.execute(() -> {
                    ServerLevel level = server.overworld();
                    level.setDayTime(6000);
                    for (var e : ForgeRegistries.ENTITY_TYPES.getEntries()) {
                        if (!e.getKey().location().getNamespace().equals(RelicForge.MODID)) continue;
                        try {
                            Entity made = e.getValue().create(level);
                            if (made instanceof LivingEntity) {
                                mobs.add(e.getValue());
                                mobSize.put(e.getValue(), new float[]{made.getBbWidth(), made.getBbHeight()});
                            }
                            if (made != null) made.discard();
                        } catch (Throwable t) {
                            LOG.warn("[photo booth] could not make {}", e.getKey().location(), t);
                        }
                    }
                    mobs.sort((a, b) -> EntityType.getKey(a).compareTo(EntityType.getKey(b)));
                    level.setWeatherParameters(1000000, 0, false, false);
                    for (Block b : blocks) {
                        BlockState s = b.defaultBlockState();
                        if (s.getRenderShape() == RenderShape.MODEL && s.isSolidRender(level, WALL)) walls.add(b);
                    }
                });
                LOG.info("[photo booth] {} blocks, {} items, {} scenes", blocks.size(), items.size(), scenes.size());
                // Every entity type of ours must have a renderer, or the first one drawn crashes the client.
                for (var e : ForgeRegistries.ENTITY_TYPES.getEntries()) {
                    if (!e.getKey().location().getNamespace().equals(RelicForge.MODID)) continue;
                    try {
                        Entity probe = e.getValue().create(mc.level);
                        if (probe != null && mc.getEntityRenderDispatcher().getRenderer(probe) == null) {
                            LOG.error("[photo booth] could not find a renderer for relicforge entity {}: drawing it crashes the client",
                                    e.getKey().location());
                            noRenderer.add(e.getValue());
                        }
                    } catch (Throwable t) {
                        LOG.warn("[photo booth] could not make {} on the client", e.getKey().location(), t);
                    }
                }
                stage = Stage.BLOCKS;
                index = -1; // -1 = the empty booth, the reference report.py tells blank shots by
                staged = false;
            }
            case BLOCKS -> {
                if (index >= blocks.size()) {
                    stage = Stage.WALLS;
                    mc.options.fov().set(WIDE_FOV);
                    index = 0;
                    staged = false;
                    clear(mc, BLOCK, 2);
                    return;
                }
                Block b = index < 0 ? Blocks.AIR : blocks.get(index);
                if (!staged) {
                    if (mc.screen != null) mc.setScreen(null);
                    place(mc, BLOCK, 2, b, false);
                    // Framed on the block's own shape: its centre, and a distance that fits its largest side.
                    AABB box = shapeOf(b);
                    double size = Math.max(1.0, Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())));
                    double d = 2.0 * size / Math.sqrt(2.4 * 2.4 + 1.7 * 1.7 + 2.4 * 2.4);
                    Vec3 c = box.getCenter();
                    look(mc, BLOCK.getX() + c.x, BLOCK.getY() + c.y, BLOCK.getZ() + c.z, 2.4 * d * 1.4, 1.7 * d * 1.4, 2.4 * d * 1.4);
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
                    mobs.removeAll(noRenderer);
                    stage = Stage.MOBS;
                    mc.options.fov().set(CLOSE_FOV);
                    index = 0;
                    staged = false;
                    LOG.info("[photo booth] {} living entity types", mobs.size());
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
            case MOBS -> {
                if (index >= mobs.size()) {
                    unshow(mc);
                    stage = Stage.SCENES;
                    mc.options.fov().set(WIDE_FOV);
                    index = 0;
                    staged = false;
                    return;
                }
                EntityType<?> type = mobs.get(index);
                if (!staged) {
                    float[] wh = mobSize.get(type);
                    double d = 1.9 * Math.max(wh[0], wh[1]) + 1.2; // 30-degree lens
                    look(mc, MOB.getX() + 0.5, MOB.getY() + wh[1] / 2.0, MOB.getZ() + 0.5, d * 0.45, d * 0.3, d * 0.85);
                    show(mc, type);
                    settle(12, 6);
                } else if (settled()) {
                    ResourceLocation id = EntityType.getKey(type);
                    shoot(mc, "mobs/" + id.getPath() + ".png", "mob", id);
                    index++;
                    staged = false;
                }
            }
            case SCENES -> {
                if (index >= scenes.size()) {
                    stage = Stage.SCREENS;
                    index = 0;
                    staged = false;
                    return;
                }
                ResourceLocation id = scenes.get(index);
                if (!staged) {
                    MinecraftServer server = mc.getSingleplayerServer();
                    var template = server.getStructureManager().get(id).orElse(null);
                    if (template == null) {
                        index++;
                        return;
                    }
                    Vec3i size = template.getSize();
                    BlockPos at = SCENE.offset(index * SCENE_STEP, 0, 0);
                    double d = Math.max(size.getX(), Math.max(size.getY(), size.getZ())) * 1.1 + 4;
                    look(mc, at.getX() + size.getX() / 2.0, at.getY() + size.getY() / 2.0, at.getZ() + size.getZ() / 2.0, d * 0.35, d * 0.85, d * 0.7);
                    server.execute(() -> {
                        ServerLevel level = server.overworld();
                        try {
                            StructurePlaceSettings place = new StructurePlaceSettings().addProcessor(JigsawReplacementProcessor.INSTANCE);
                            template.placeInWorld(level, at, at, place, level.random, 2 | 16);
                            // The dollhouse cut: the top layer comes off so the camera sees in.
                            for (int x = 0; x < size.getX(); x++)
                                for (int z = 0; z < size.getZ(); z++)
                                    level.setBlock(at.offset(x, size.getY() - 1, z), Blocks.AIR.defaultBlockState(), 2 | 16);
                        } catch (Throwable t) {
                            LOG.warn("[photo booth] could not place {}", id, t);
                        }
                    });
                    settle(60, 20);
                } else if (settled()) {
                    shoot(mc, "scenes/" + id.getPath().replace('/', '.') + ".png", "scene", id); // Screenshot makes no subfolders
                    index++;
                    staged = false;
                }
            }
            case SCREENS -> {
                if (index >= SCREENS.size()) {
                    mc.setScreen(null);
                    stage = Stage.FINISH;
                    waitTicks = ticks + 40;
                    return;
                }
                var entry = SCREENS.get(index);
                if (!staged) {
                    look(mc, BLOCK.getX() + 0.5, BLOCK.getY() + 0.5, BLOCK.getZ() + 0.5, 2.4, 1.7, 2.4);
                    Screen screen;
                    try {
                        screen = entry.getValue().get();
                        mc.setScreen(screen);
                    } catch (Throwable t) {
                        LOG.warn("[photo booth] could not open screen {}", entry.getKey(), t);
                        index++;
                        return;
                    }
                    settle(10, 6);
                } else if (settled()) {
                    if (mc.screen == null) LOG.warn("[photo booth] screen {} closed itself before its picture", entry.getKey());
                    shoot(mc, "screens/" + entry.getKey() + ".png", "screen", new ResourceLocation(RelicForge.MODID, entry.getKey()));
                    mc.setScreen(null);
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

    /** The block's outline in block space (a full cube when it has none). */
    static AABB shapeOf(Block b) {
        try {
            var shape = b.defaultBlockState().getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (!shape.isEmpty()) return shape.bounds();
        } catch (Throwable ignored) {
        }
        return new AABB(0, 0, 0, 1, 1, 1);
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
                    for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -r, 0), at.offset(r, r, 0))) level.setBlock(p, boothState(b), 2 | 16);
                    // Then let each block dress for its neighbours, as it would when a player builds the wall (wallpaper
                    // skirting only at the foot, panes and fences joined: photo booth grades 2026-12-07).
                    for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -r, 0), at.offset(r, r, 0))) {
                        BlockState s = level.getBlockState(p), d = Block.updateFromNeighbourShapes(s, level, p);
                        if (d != s && !d.isAir()) level.setBlock(p, d, 2 | 16);
                    }
                } else level.setBlock(at, boothState(b), 2 | 16);
            } catch (Throwable t) {
                LOG.warn("[photo booth] could not place {}", key(b), t);
            }
        });
    }

    /** The state to photograph: the default, except that a block drawn per attached face (veins, lichen-like growths)
     *  whose faces are all off gets its north and down faces on, so it shows (photo booth grades 2026-12-07). */
    static BlockState boothState(Block b) {
        BlockState s = b.defaultBlockState();
        boolean any = false, all = true;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            for (net.minecraft.world.level.block.state.properties.Property<?> p : s.getProperties()) {
                if (p.getName().equals(d.getName()) && p instanceof net.minecraft.world.level.block.state.properties.BooleanProperty) {
                    any = true;
                    all &= !s.getValue((net.minecraft.world.level.block.state.properties.BooleanProperty) p);
                }
            }
        }
        if (!any || !all) return s;
        for (net.minecraft.world.level.block.state.properties.Property<?> p : s.getProperties()) {
            if ((p.getName().equals("north") || p.getName().equals("down"))
                    && p instanceof net.minecraft.world.level.block.state.properties.BooleanProperty bp) s = s.setValue(bp, true);
        }
        return s;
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
        settle(SETTLE_TICKS, SETTLE_FRAMES);
    }

    static void settle(int t, int f) {
        staged = true;
        waitTicks = ticks + t;
        waitFrames = frames + f;
    }

    /** Puts a fresh, still {@code type} at MOB facing the camera, in place of the last one. */
    static void show(Minecraft mc, EntityType<?> type) {
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            if (shown != null) shown.discard();
            shown = null;
            try {
                Entity e = type.create(level);
                if (e == null) return;
                e.moveTo(MOB.getX() + 0.5, MOB.getY(), MOB.getZ() + 0.5, -28f, 0f); // yaw 0 faces +z; negative turns toward +x, where the camera is
                e.setYHeadRot(-28f);
                e.setNoGravity(true);
                e.setSilent(true);
                if (e instanceof Mob m) {
                    m.setNoAi(true);
                    m.setPersistenceRequired();
                    m.yBodyRot = -28f;
                }
                level.addFreshEntity(e);
                shown = e;
            } catch (Throwable t) {
                LOG.warn("[photo booth] could not show {}", EntityType.getKey(type), t);
            }
        });
    }

    static void unshow(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            if (shown != null) shown.discard();
            shown = null;
        });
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
