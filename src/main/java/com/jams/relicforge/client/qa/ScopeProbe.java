package com.jams.relicforge.client.qa;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.gun.ScopeView;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.io.File;

/**
 * QA probe for the picture-in-picture scope (Jams 2026-12-11: in the scope, cows show through leaves and water drops
 * out). Started with the environment variable {@code RELICFORGE_SCOPEPROBE} on the photo booth's run, it builds a
 * small range on a flat world (a leaf wall and a stone wall with a cow hidden behind each, a pond with a sand bed, a
 * cow in the open), then photographs the main view, the scope's own pass at several powers and timings, and the main
 * view narrowed to the same power as the reference the scope should match. Pictures go to screenshots/scope/.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ScopeProbe {
    private ScopeProbe() {}

    private static final Logger LOG = LogUtils.getLogger();

    public static boolean on() {
        String v = System.getenv("RELICFORGE_SCOPEPROBE");
        return v != null && !v.isEmpty();
    }

    enum Stage { TITLE, LOADING, BUILD, WAIT, SHOTS, DONE }

    static Stage stage = Stage.TITLE;
    static int ticks, wait, shot, frameWait;
    /** The power the main view is narrowed to for a reference shot, or 0. */
    static double refMag;
    static boolean early;

    /** Each shot: name, what, power. what: main, scope, ref, early. */
    static final Object[][] SHOTS = {
            {"main", "main", 1.0},
            {"scope1", "scope", 1.0},
            {"scope4", "scope", 4.0},
            {"half4", "half", 4.0},
            {"half4_again", "half", 4.0},
            {"scope4_again", "scope", 4.0},
            {"ref4", "ref", 4.0},
            {"early4", "early", 4.0},
            {"scope8", "scope", 8.0},
            {"ref8", "ref", 8.0},
            {"look_pond", "pond", 0.0},
            {"scope4_pond", "scope", 4.0},
            {"ref4_pond", "ref", 4.0},
    };

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!on() || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (ticks > 20 * 600 && stage != Stage.DONE) {
            LOG.error("[scope probe] stalled in {}", stage);
            stage = Stage.DONE;
            mc.stop();
            return;
        }
        try {
            switch (stage) {
                case TITLE -> {
                    if (!(mc.screen instanceof TitleScreen)) return;
                    new File(mc.gameDirectory, "screenshots/scope").mkdirs();
                    mc.options.pauseOnLostFocus = false;
                    GameRules rules = new GameRules();
                    rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                    LevelSettings settings = new LevelSettings("relicforge_scope", GameType.SPECTATOR, false, Difficulty.PEACEFUL, true,
                            rules, WorldDataConfiguration.DEFAULT);
                    stage = Stage.LOADING;
                    mc.createWorldOpenFlows().createFreshLevel("relicforge_scope_" + System.currentTimeMillis(), settings,
                            new WorldOptions(1L, false, false),
                            ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                }
                case LOADING -> {
                    if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
                    if (wait == 0) wait = ticks + 60;
                    if (ticks < wait) return;
                    build(mc);
                    stage = Stage.WAIT;
                    wait = ticks + 200;
                }
                case WAIT -> {
                    if (ticks < wait) return;
                    stage = Stage.SHOTS;
                    shot = 0;
                    frameWait = 0;
                }
                default -> {}
            }
        } catch (Throwable t) {
            LOG.error("[scope probe] failed in {}", stage, t);
            stage = Stage.DONE;
            mc.stop();
        }
    }

    static final int GROUND = -60; // flat world: grass top at -61, stand at -60

    static void build(Minecraft mc) {
        mc.options.bobView().set(false);
        mc.options.fov().set(70);
        mc.options.renderDistance().set(8);
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(6000);
            level.setWeatherParameters(1000000, 0, false, false);
            BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            // leaf wall, two thick, a cow hidden behind it
            for (int x = -4; x <= 4; x++)
                for (int y = GROUND; y < GROUND + 7; y++)
                    for (int z = 40; z <= 41; z++) level.setBlock(new BlockPos(x, y, z), leaves, 3);
            // stone wall, a cow hidden behind it
            for (int x = 8; x <= 12; x++)
                for (int y = GROUND; y < GROUND + 5; y++) level.setBlock(new BlockPos(x, y, 40), Blocks.STONE.defaultBlockState(), 3);
            // a tree in front, at 30
            for (int y = GROUND; y < GROUND + 5; y++) level.setBlock(new BlockPos(-8, y, 30), Blocks.OAK_LOG.defaultBlockState(), 3);
            for (int x = -10; x <= -6; x++)
                for (int y = GROUND + 3; y < GROUND + 7; y++)
                    for (int z = 28; z <= 32; z++)
                        if (level.getBlockState(new BlockPos(x, y, z)).isAir()) level.setBlock(new BlockPos(x, y, z), leaves, 3);
            // pond off to the side (x 20..34, z 20..40), sand bed two deep
            for (int x = 20; x <= 34; x++)
                for (int z = 20; z <= 40; z++) {
                    level.setBlock(new BlockPos(x, GROUND - 3, z), Blocks.SAND.defaultBlockState(), 3);
                    level.setBlock(new BlockPos(x, GROUND - 2, z), Blocks.WATER.defaultBlockState(), 3);
                    level.setBlock(new BlockPos(x, GROUND - 1, z), Blocks.WATER.defaultBlockState(), 3);
                }
            cow(level, 0.5, 46.5);
            cow(level, 10.5, 46.5);
            cow(level, -2.5, 36.5); // in the open, in front of the leaf wall
            ServerPlayer p = server.getPlayerList().getPlayers().get(0);
            p.setGameMode(GameType.SPECTATOR);
            face(p, level, 0.5, 0.5, 0.5, 40.5);
        });
    }

    static void cow(ServerLevel level, double x, double z) {
        Cow c = EntityType.COW.create(level);
        if (c == null) return;
        c.moveTo(x, GROUND, z, 0, 0);
        c.setNoAi(true);
        c.setSilent(true);
        c.setPersistenceRequired();
        level.addFreshEntity(c);
    }

    /** Stands the player at (x, z) looking level at (tx, z+...). */
    static void face(ServerPlayer p, ServerLevel level, double x, double z, double tx, double tz) {
        double dx = tx - x, dz = tz - z;
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
        p.teleportTo(level, x, GROUND, z, yaw, 2f);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!on() || refMag <= 0 || !event.usedConfiguredFov()) return;
        double base = event.getFOV();
        event.setFOV(Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(base) / 2) / refMag)));
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (!on() || stage != Stage.SHOTS || e.phase != TickEvent.Phase.START || !early) return;
        early = false;
        Minecraft mc = Minecraft.getInstance();
        Object[] s = SHOTS[shot];
        RenderTarget t = ScopeView.probe(e.renderTickTime, (Double) s[2]);
        grab(mc, (String) s[0], t);
        next();
    }

    /** Shots are taken in the HUD's pre stage, where the scope's own pass runs. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGui(RenderGuiEvent.Pre e) {
        if (!on() || stage != Stage.SHOTS) return;
        Minecraft mc = Minecraft.getInstance();
        if (frameWait > 0) {
            frameWait--;
            return;
        }
        if (shot >= SHOTS.length) {
            LOG.info("[scope probe] done");
            stage = Stage.DONE;
            mc.stop();
            return;
        }
        Object[] s = SHOTS[shot];
        String name = (String) s[0], what = (String) s[1];
        double m = (Double) s[2];
        float pt = e.getPartialTick();
        switch (what) {
            case "main" -> {
                grab(mc, name, mc.getMainRenderTarget());
                next();
            }
            case "scope" -> {
                grab(mc, name, ScopeView.probe(pt, m));
                next();
            }
            case "half" -> {
                // the picture smaller than the window, as on a 1440p+ screen (the pass caps it at 720 rows)
                ScopeView.probeScale = 0.5;
                logStages = true;
                try {
                    grab(mc, name, ScopeView.probe(pt, m));
                } finally {
                    ScopeView.probeScale = 0;
                    logStages = false;
                }
                next();
            }
            case "ref" -> {
                if (refMag != m) {
                    refMag = m;
                    frameWait = 3;
                    return;
                }
                grab(mc, name, mc.getMainRenderTarget());
                refMag = 0;
                next();
            }
            case "early" -> {
                early = true;
                frameWait = 0;
            }
            case "pond" -> {
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> face(server.getPlayerList().getPlayers().get(0), server.overworld(), 27.5, 0.5, 27.5, 30.5));
                shot++;
                frameWait = 40;
            }
            default -> next();
        }
    }

    static boolean logStages;

    /** Logs the GL viewport at each level stage of the scope's pass (it must stay the picture's size). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onStage(net.minecraftforge.client.event.RenderLevelStageEvent e) {
        if (!on() || !logStages || !ScopeView.drawingNow()) return;
        int[] v = new int[4];
        org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_VIEWPORT, v);
        int fb = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        LOG.info("[scope probe] stage {} viewport {} {} {} {} fb {}", e.getStage(), v[0], v[1], v[2], v[3], fb);
    }

    static void next() {
        shot++;
        frameWait = 3;
    }

    static void grab(Minecraft mc, String name, RenderTarget t) {
        if (t == null) {
            LOG.error("[scope probe] {}: no picture (the scope pass failed)", name);
            return;
        }
        LOG.info("[scope probe] {} {}x{}", name, t.width, t.height);
        Screenshot.grab(mc.gameDirectory, "scope/" + name + ".png", t, msg -> {});
    }
}
