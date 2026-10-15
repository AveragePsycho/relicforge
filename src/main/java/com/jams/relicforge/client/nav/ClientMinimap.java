package com.jams.relicforge.client.nav;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.ClientCoreState;
import com.jams.relicforge.client.HudCorners;
import com.jams.relicforge.client.form.ClientSurvey;
import com.jams.relicforge.client.form.ClientTruesight;
import com.jams.relicforge.client.form.ClientVanish;
import com.jams.relicforge.core.nav.MapMotif;
import com.jams.relicforge.core.nav.MinimapRules;
import com.jams.relicforge.core.nav.Sense;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The Minimap relic (rf386), a passive navigation relic: while its boon works, a map of the land around you sits in a
 * corner of the screen in a walnut and brass frame, with you in the middle and your waymark's flag on it. Under a roof
 * (or in a dimension with one) it's a floor plan of your level, as the survey's sand table is. Its motifs
 * ({@link MapMotif}) each add one thing: creatures, players, ore, containers, spawners, your grave and home, a bearings
 * plaque, turning with you, chunk lines, footsteps, dark ground, incoming shots, contours, or twice the land.
 *
 * <p>The land is a texture sampled from the chunks the client already has, {@link MinimapRules#ROWS_PER_TICK} rows a
 * tick, and swapped in whole when a pass ends; it covers more than the map shows so walking and turning never reach
 * its edge. Marks are drawn on top each frame. Nothing here asks the server for anything but home (WaymarkPacket).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientMinimap {
    private ClientMinimap() {}

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Overlay {
        private Overlay() {}

        @SubscribeEvent
        public static void register(RegisterGuiOverlaysEvent event) {
            event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "minimap", ClientMinimap::render);
        }
    }

    private static final int T = MinimapRules.TEXTURE;
    private static final ResourceLocation LAND = new ResourceLocation(RelicForge.MODID, "minimap/land");
    /** Land not loaded yet: left clear, so the frame's dark field shows. */
    private static final int UNLOADED = 0;
    private static final int VOID = 0xFF0E0B09;

    // --- what the working minimap relic gives ----------------------------------------------------

    private static boolean active;
    private static double radius = 32;
    private static List<MapMotif> motifs = List.of();

    // --- the land texture ------------------------------------------------------------------------

    private static DynamicTexture texture;
    private static final int[] WORK = new int[T * T];
    /** The pass being sampled: its middle (world x, z), blocks per texel, and whether it's a slice at {@code passSliceY}. */
    private static double passX, passZ, passBpp;
    private static boolean passSlice, passShadows, passContours;
    private static int passSliceY, row = -1;
    /** The pass on screen. */
    private static double shownX, shownZ, shownBpp;
    private static boolean shown;

    // --- marks found a while at a time -------------------------------------------------------------

    private record Pin(BlockPos pos, int colour) {}

    private static List<Pin> veins = List.of(), caches = List.of(), spawners = List.of();
    private static final List<Pin> SCANNING = new ArrayList<>();
    private static BlockPos scanCentre;
    private static int scanCursor = -1;
    private static final Map<ResourceLocation, MinimapRules.Footsteps> STEPS = new HashMap<>();
    private static long ticks;

    /** Where the map was drawn last frame: which corner and its bottom (0 when not drawn), for {@link HudCorners}. */
    private static boolean drawnRight;
    private static int drawnBottom;

    /** The bottom of the map block in that corner last frame (0 when it isn't there). */
    public static int bottom(boolean right) {
        return drawnBottom > 0 && drawnRight == right ? drawnBottom : 0;
    }

    public static boolean has(MapMotif m) {
        return motifs.contains(m);
    }

    // --- ticking ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        shown = false;
        row = -1;
        veins = caches = spawners = List.of();
        scanCursor = -1;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            active = false;
            STEPS.clear();
            return;
        }
        ticks++;
        RoleLoadout.Boon boon = ClientCoreState.loadout().boon("minimap");
        RelicGenome g = boon == null ? null : ClientCoreState.genome(boon.slot());
        active = boon != null;
        if (!active) {
            drawnBottom = 0;
            return;
        }
        motifs = g == null ? List.of() : MapMotif.of(g.activeMotifs());
        radius = MinimapRules.radius(boon.magnitude(), motifs);
        sampleRows(mc.level, mc.player);
        if (has(MapMotif.LODES)) scanOre(mc.level, mc.player);
        if (ticks % 20 == 0 && (has(MapMotif.HOARDS) || has(MapMotif.CAGES))) findBlockEntities(mc.level, mc.player);
        if (has(MapMotif.FOOTSTEPS)) {
            STEPS.computeIfAbsent(mc.level.dimension().location(), k -> new MinimapRules.Footsteps())
                    .walk(mc.player.getX(), mc.player.getZ(), ticks);
        }
    }

    /** A few rows of the land a tick; at the end of a pass the texture is swapped in whole. */
    private static void sampleRows(ClientLevel level, Player player) {
        if (row < 0) {
            passX = Math.floor(player.getX()) + 0.5;
            passZ = Math.floor(player.getZ()) + 0.5;
            passBpp = MinimapRules.blocksPerTexel(radius);
            passSlice = roofed(level, player);
            passSliceY = player.getBlockY();
            passShadows = has(MapMotif.SHADOWS);
            passContours = has(MapMotif.CONTOURS);
            row = 0;
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        double left = passX - T / 2.0 * passBpp, top = passZ - T / 2.0 * passBpp;
        int end = Math.min(T, row + MinimapRules.ROWS_PER_TICK);
        for (int v = row; v < end; v++) {
            int bz = (int) Math.floor(top + (v + 0.5) * passBpp);
            for (int u = 0; u < T; u++) {
                int bx = (int) Math.floor(left + (u + 0.5) * passBpp);
                WORK[v * T + u] = passSlice ? slice(level, bx, bz, p, u, v) : surface(level, bx, bz, p, u, v);
            }
        }
        row = end;
        if (row >= T) {
            upload();
            shownX = passX;
            shownZ = passZ;
            shownBpp = passBpp;
            shown = true;
            row = -1;
        }
    }

    /** Under a roof: the player's column and four around it all have land well over their head (or the dimension has a ceiling). */
    private static boolean roofed(ClientLevel level, Player player) {
        if (level.dimensionType().hasCeiling()) return true;
        int y = player.getBlockY(), x = player.getBlockX(), z = player.getBlockZ();
        int[][] around = {{0, 0}, {6, 0}, {-6, 0}, {0, 6}, {0, -6}};
        for (int[] o : around) {
            Integer top = surfaceY(level, x + o[0], z + o[1]);
            if (top == null || top <= y + 3) return false;
        }
        return true;
    }

    private static Integer surfaceY(ClientLevel level, int bx, int bz) {
        LevelChunk chunk = level.getChunkSource().getChunk(bx >> 4, bz >> 4, false);
        if (chunk == null) return null;
        return chunk.getHeight(Heightmap.Types.WORLD_SURFACE, bx & 15, bz & 15);
    }

    /** The open map: the top block's map colour, lit or shadowed by the land north of it, water by its depth. */
    private static int surface(ClientLevel level, int bx, int bz, BlockPos.MutableBlockPos p, int u, int v) {
        LevelChunk chunk = level.getChunkSource().getChunk(bx >> 4, bz >> 4, false);
        if (chunk == null) return UNLOADED;
        int min = level.getMinBuildHeight();
        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, bx & 15, bz & 15);
        p.set(bx, y, bz);
        BlockState s = chunk.getBlockState(p);
        while (y > min && s.getMapColor(level, p) == MapColor.NONE) {
            p.set(bx, --y, bz);
            s = chunk.getBlockState(p);
        }
        MapColor mc = s.getMapColor(level, p);
        if (mc == MapColor.NONE) return VOID;
        int rgb;
        if (s.getFluidState().is(FluidTags.WATER)) {
            int depth = 0;
            while (depth < 10 && y - depth > min && chunk.getBlockState(p.set(bx, y - depth, bz)).getFluidState().is(FluidTags.WATER)) depth++;
            rgb = MinimapRules.water(mc.col, depth);
        } else {
            Integer north = surfaceY(level, bx, bz - 1);
            rgb = MinimapRules.shade(mc.col, MinimapRules.relief(y, north == null ? y : north));
            if (passContours) {
                Integer west = surfaceY(level, bx - 1, bz);
                rgb = MinimapRules.heightTint(rgb, y, level.getSeaLevel());
                if (MinimapRules.contour(y, north == null ? y : north, west == null ? y : west)) rgb = MinimapRules.shade(rgb, 0.72);
            }
            if (passShadows && MinimapRules.hatch(u, v) && spawnable(level, chunk, p.set(bx, y, bz))) {
                rgb = MinimapRules.mix(rgb, MinimapRules.SHADOW_RED, 0.7);
            }
        }
        return 0xFF000000 | rgb;
    }

    /** Under a roof: the floor at your level (darker the further down it is), walls at head height dark. */
    private static int slice(ClientLevel level, int bx, int bz, BlockPos.MutableBlockPos p, int u, int v) {
        LevelChunk chunk = level.getChunkSource().getChunk(bx >> 4, bz >> 4, false);
        if (chunk == null) return UNLOADED;
        int y0 = passSliceY;
        if (solid(chunk, p, bx, y0, bz) && solid(chunk, p, bx, y0 + 1, bz)) {
            BlockState wall = chunk.getBlockState(p.set(bx, y0 + 1, bz));
            MapColor mc = wall.getMapColor(level, p);
            return 0xFF000000 | MinimapRules.sliceWall(mc == MapColor.NONE ? 0x707070 : mc.col);
        }
        for (int d = 0; d <= MinimapRules.SLICE_DEPTH; d++) {
            int y = y0 - d;
            if (y < level.getMinBuildHeight()) break;
            BlockState s = chunk.getBlockState(p.set(bx, y, bz));
            boolean water = s.getFluidState().is(FluidTags.WATER);
            if (!(water || s.blocksMotion() || s.getFluidState().is(FluidTags.LAVA))) continue;
            MapColor mc = s.getMapColor(level, p);
            int rgb = MinimapRules.sliceFloor(mc == MapColor.NONE ? 0x707070 : mc.col, Math.max(0, d - 1));
            if (passShadows && !water && MinimapRules.hatch(u, v) && spawnable(level, chunk, p.set(bx, y, bz))) {
                rgb = MinimapRules.mix(rgb, MinimapRules.SHADOW_RED, 0.7);
            }
            return 0xFF000000 | rgb;
        }
        return VOID;
    }

    private static boolean solid(LevelChunk chunk, BlockPos.MutableBlockPos p, int x, int y, int z) {
        return chunk.getBlockState(p.set(x, y, z)).blocksMotion();
    }

    /** A sturdy top with no light on the block above it (sky light darkened by the hour counts). */
    private static boolean spawnable(ClientLevel level, LevelChunk chunk, BlockPos.MutableBlockPos floor) {
        BlockState s = chunk.getBlockState(floor);
        if (!s.isFaceSturdy(level, floor, Direction.UP)) return false;
        BlockPos above = floor.above();
        if (chunk.getBlockState(above).blocksMotion()) return false;
        return level.getRawBrightness(above, level.getSkyDarken()) == 0;
    }

    private static void upload() {
        Minecraft mc = Minecraft.getInstance();
        if (texture == null) {
            texture = new DynamicTexture(T, T, true);
            mc.getTextureManager().register(LAND, texture);
        }
        NativeImage img = texture.getPixels();
        if (img == null) return;
        for (int v = 0; v < T; v++) {
            for (int u = 0; u < T; u++) {
                int argb = WORK[v * T + u];
                // NativeImage keeps ABGR.
                int abgr = (argb & 0xFF00FF00) | ((argb >> 16) & 0xFF) | ((argb & 0xFF) << 16);
                img.setPixelRGBA(u, v, abgr);
            }
        }
        texture.upload();
    }

    /** Lodes: ore within reach, one pin a vein, a few columns a tick. */
    private static void scanOre(ClientLevel level, Player player) {
        int reach = Sense.ORE_REACH, side = reach * 2 + 1;
        if (scanCursor < 0) {
            scanCentre = player.blockPosition();
            SCANNING.clear();
            scanCursor = 0;
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int end = Math.min(side * side, scanCursor + 160);
        for (int i = scanCursor; i < end; i++) {
            int x = scanCentre.getX() - reach + i % side, z = scanCentre.getZ() - reach + i / side;
            LevelChunk chunk = level.getChunkSource().getChunk(x >> 4, z >> 4, false);
            if (chunk == null) continue;
            for (int dy = -Sense.ORE_DEPTH; dy <= Sense.ORE_DEPTH; dy++) {
                p.set(x, scanCentre.getY() + dy, z);
                BlockState s = chunk.getBlockState(p);
                if (s.isAir()) continue;
                String path = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
                if (Sense.oreRank(path) < 0) continue;
                boolean same = false;
                for (Pin v : SCANNING) {
                    if (v.pos().closerThan(p, Sense.VEIN + 0.5)) {
                        same = true;
                        break;
                    }
                }
                if (!same && SCANNING.size() < 48) {
                    MapColor mc = s.getMapColor(level, p);
                    SCANNING.add(new Pin(p.immutable(), Sense.oreColour(path, mc == MapColor.NONE ? 0xE0C050 : mc.col)));
                }
            }
        }
        scanCursor = end;
        if (scanCursor >= side * side) {
            veins = List.copyOf(SCANNING);
            scanCursor = -1;
        }
    }

    /** Hoards and cages: containers and spawners in the chunks the map covers. */
    private static void findBlockEntities(ClientLevel level, Player player) {
        List<Pin> boxes = new ArrayList<>(), cages = new ArrayList<>();
        int r = (int) Math.ceil(radius * 1.5);
        int x0 = (player.getBlockX() - r) >> 4, x1 = (player.getBlockX() + r) >> 4;
        int z0 = (player.getBlockZ() - r) >> 4, z1 = (player.getBlockZ() + r) >> 4;
        for (int cx = x0; cx <= x1; cx++) {
            for (int cz = z0; cz <= z1; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    int dy = Math.abs(be.getBlockPos().getY() - player.getBlockY());
                    if (be instanceof SpawnerBlockEntity && dy <= 32 && cages.size() < 32) cages.add(new Pin(be.getBlockPos(), 0xB0B8C0));
                    else if (be instanceof Container && dy <= 32 && boxes.size() < 96) boxes.add(new Pin(be.getBlockPos(), 0xC89A4A));
                }
            }
        }
        caches = boxes;
        spawners = cages;
    }

    // --- drawing ---------------------------------------------------------------------------------

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (!active || mc.player == null || mc.level == null || mc.options.hideGui || mc.options.renderDebug
                || (mc.screen != null && !(mc.screen instanceof ChatScreen))) {
            drawnBottom = 0;
            return;
        }
        int size = ClientConfig.minimapSize();
        // Top left; top right (under the status effect icons) if asked, or when a narrow window has put the relic panel top left.
        boolean right = ClientConfig.minimapRight() || HudCorners.panelInCorner(mc, width, height);
        int x = right ? width - size - 8 : 8;
        int y = right ? Math.max(8, HudCorners.effectsBottom(mc) + 6) : 8;
        Player me = mc.player;
        Vec3 at = me.getPosition(partialTick);
        float yaw = me.getViewYRot(partialTick);
        double turn = MinimapRules.turn(yaw, has(MapMotif.HELM));
        double ppb = size / (2 * radius);
        double half = size / 2.0;
        int cx = x + size / 2, cy = y + size / 2;

        ForgeFrame.window(g::fill, x - 5, y - 5, size + 10, size + 10, 0x6D61L);
        g.fill(x, y, x + size, y + size, ForgeFrame.FIELD);
        g.enableScissor(x, y, x + size, y + size);

        // The land, turned and slid under you.
        if (shown && texture != null) {
            RenderSystem.enableBlend();
            g.pose().pushPose();
            g.pose().translate(x + half, y + half, 0);
            g.pose().mulPose(Axis.ZP.rotation((float) turn));
            float texel = (float) (ppb * shownBpp);
            g.pose().scale(texel, texel, 1);
            g.pose().translate((float) (-(at.x - shownX) / shownBpp), (float) (-(at.z - shownZ) / shownBpp), 0);
            g.blit(LAND, -T / 2, -T / 2, 0f, 0f, T, T, T, T);
            g.pose().popPose();
            RenderSystem.disableBlend();
        }

        // Lines and trails turn with the land.
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotation((float) turn));
        if (has(MapMotif.CHARTS)) chunkLines(g, at, ppb, size);
        if (has(MapMotif.FOOTSTEPS)) footsteps(g, mc.level, at, ppb, size);
        g.pose().popPose();

        // Marks stay upright.
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        if (has(MapMotif.CAGES)) for (Pin s : spawners) cage(g, at, s, turn, ppb, half);
        if (has(MapMotif.HOARDS)) for (Pin c : caches) blockPin(g, at, c, turn, ppb, half, PinShape.BOX);
        if (has(MapMotif.LODES)) for (Pin v : veins) blockPin(g, at, v, turn, ppb, half, PinShape.GEM);
        creatures(g, mc, at, yaw, turn, ppb, half);
        if (has(MapMotif.WARNING)) warning(g, mc, at, yaw, turn, ppb, half);
        far(g, mc.font, at, ClientSurvey.stake(), turn, ppb, half, PinShape.FLAG, 0xD83A2A);
        if (has(MapMotif.HEARTH)) far(g, mc.font, at, ClientSurvey.home(), turn, ppb, half, PinShape.HEARTH, 0xF0A040);
        if (has(MapMotif.FALLEN)) {
            Optional<GlobalPos> grave = me.getLastDeathLocation();
            if (grave.isPresent() && grave.get().dimension().equals(mc.level.dimension())) {
                far(g, mc.font, at, grave.get().pos(), turn, ppb, half, PinShape.CROSS, 0xE8E0D0);
            }
        }
        north(g, mc.font, turn, half);
        // You, in the middle: an arrow the way you face (always up when the map turns with you).
        g.pose().pushPose();
        g.pose().mulPose(Axis.ZP.rotation((float) (turn + Math.toRadians(yaw + 180))));
        arrow(g, 0xFF000000 | 0xE8C77A, 0xFF3A2410);
        g.pose().popPose();
        g.pose().popPose();

        g.disableScissor();
        ForgeFrame.outline(g::fill, x - 1, y - 1, size + 2, size + 2, ForgeFrame.BRASS_DARK);

        int bottom = y + size + 5;
        if (has(MapMotif.BEARINGS)) bottom = bearings(g, mc, at, yaw, x, bottom + 3, size);
        drawnRight = right;
        drawnBottom = bottom;
    }

    private enum PinShape { BOX, GEM, CROSS, HEARTH, FLAG }

    /** Chunk borders, a pixel wide, faint (rotated pose, centred on you). */
    private static void chunkLines(GuiGraphics g, Vec3 at, double ppb, int size) {
        int reach = (int) Math.ceil(size * 0.75 / ppb);
        int x0 = Math.floorDiv((int) Math.floor(at.x) - reach, 16), x1 = Math.floorDiv((int) Math.floor(at.x) + reach, 16) + 1;
        int z0 = Math.floorDiv((int) Math.floor(at.z) - reach, 16), z1 = Math.floorDiv((int) Math.floor(at.z) + reach, 16) + 1;
        int span = size; // half the diagonal and then some, so turned lines reach the corners
        for (int c = x0; c <= x1; c++) {
            int lx = (int) Math.round((c * 16 - at.x) * ppb);
            g.fill(lx, -span, lx + 1, span, 0x40F2E3B8);
        }
        for (int c = z0; c <= z1; c++) {
            int lz = (int) Math.round((c * 16 - at.z) * ppb);
            g.fill(-span, lz, span, lz + 1, 0x40F2E3B8);
        }
    }

    private static void footsteps(GuiGraphics g, ClientLevel level, Vec3 at, double ppb, int size) {
        MinimapRules.Footsteps steps = STEPS.get(level.dimension().location());
        if (steps == null) return;
        for (MinimapRules.Footsteps.Step s : steps.steps()) {
            int sx = (int) Math.round((s.x() - at.x) * ppb), sz = (int) Math.round((s.z() - at.z) * ppb);
            if (Math.abs(sx) > size || Math.abs(sz) > size) continue;
            int alpha = (int) Math.round(MinimapRules.Footsteps.fade(s, ticks) * 0xD0);
            g.fill(sx, sz, sx + 1, sz + 1, (alpha << 24) | 0xF4E6C0);
        }
    }

    /** Where a world spot lands on the map (from its middle, upright pose), or null if it's off it. */
    private static double[] place(Vec3 at, double wx, double wz, double turn, double ppb, double half) {
        double[] s = MinimapRules.toScreen(wx - at.x, wz - at.z, turn, ppb);
        return MinimapRules.onMap(s[0], s[1], half - 1) ? s : null;
    }

    private static void blockPin(GuiGraphics g, Vec3 at, Pin pin, double turn, double ppb, double half, PinShape shape) {
        double[] s = place(at, pin.pos().getX() + 0.5, pin.pos().getZ() + 0.5, turn, ppb, half);
        if (s == null) return;
        glyph(g, (int) Math.round(s[0]), (int) Math.round(s[1]), shape, 0xFF000000 | pin.colour(), depthAlpha(pin.pos().getY() + 0.5 - at.y));
    }

    private static void cage(GuiGraphics g, Vec3 at, Pin pin, double turn, double ppb, double half) {
        double[] s = MinimapRules.toScreen(pin.pos().getX() + 0.5 - at.x, pin.pos().getZ() + 0.5 - at.z, turn, ppb);
        // The ring it wakes inside, dotted.
        double r = MinimapRules.SPAWNER_RANGE * ppb;
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI * 2 / 48;
            int px = (int) Math.round(s[0] + Math.cos(a) * r), pz = (int) Math.round(s[1] + Math.sin(a) * r);
            if ((i & 1) == 0 && MinimapRules.onMap(px, pz, half)) g.fill(px, pz, px + 1, pz + 1, 0x70D04040);
        }
        if (!MinimapRules.onMap(s[0], s[1], half - 1)) return;
        int x = (int) Math.round(s[0]), y = (int) Math.round(s[1]);
        g.fill(x - 2, y - 2, x + 3, y + 3, 0xFF15110D);
        for (int i = -1; i <= 1; i += 2) g.fill(x + i, y - 2, x + i + 1, y + 3, 0xFF000000 | pin.colour());
        g.fill(x - 2, y - 2, x + 3, y - 1, 0xFF000000 | pin.colour());
        g.fill(x - 2, y + 2, x + 3, y + 3, 0xFF000000 | pin.colour());
        g.fill(x, y, x + 1, y + 1, 0xFFE05030);
    }

    /** Pips for creatures and players (the watch, herd and kin motifs). */
    private static void creatures(GuiGraphics g, Minecraft mc, Vec3 at, float yaw, double turn, double ppb, double half) {
        boolean watch = has(MapMotif.WATCH), herd = has(MapMotif.HERD), kin = has(MapMotif.KIN);
        if (!watch && !herd && !kin) return;
        double reach = radius * 1.5;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == mc.player || !(e instanceof LivingEntity le) || !le.isAlive() || e instanceof ArmorStand) continue;
            if (Math.abs(e.getX() - at.x) > reach || Math.abs(e.getZ() - at.z) > reach) continue;
            if (hiddenFromMap(e)) continue;
            Vec3 p = e.getPosition(mc.getFrameTime());
            double[] s = place(at, p.x, p.z, turn, ppb, half);
            if (s == null) continue;
            int sx = (int) Math.round(s[0]), sy = (int) Math.round(s[1]);
            double alpha = depthAlpha(p.y - at.y);
            if (e instanceof Player other) {
                if (!kin) continue;
                g.pose().pushPose();
                g.pose().translate(sx, sy, 0);
                g.pose().mulPose(Axis.ZP.rotation((float) (turn + Math.toRadians(other.getViewYRot(mc.getFrameTime()) + 180))));
                g.pose().scale(0.8f, 0.8f, 1);
                arrow(g, withAlpha(0xFF6EA8F0, alpha), withAlpha(0xFF0E1C38, alpha));
                g.pose().popPose();
                if (p.distanceTo(at) <= MinimapRules.NAME_REACH) {
                    String name = other.getGameProfile().getName();
                    g.pose().pushPose();
                    g.pose().translate(sx, sy + 4, 0);
                    g.pose().scale(0.5f, 0.5f, 1);
                    g.drawString(mc.font, name, -mc.font.width(name) / 2, 0, withAlpha(0xFFBFD8FF, alpha), true);
                    g.pose().popPose();
                }
            } else if (e instanceof Enemy) {
                if (!watch) continue;
                // One coming at you pulses.
                Vec3 to = at.subtract(p);
                boolean closing = to.lengthSqr() < 24 * 24 && e.getDeltaMovement().dot(to.normalize()) > 0.04 && (ticks / 4) % 2 == 0;
                if (closing) g.fill(sx - 3, sy - 3, sx + 4, sy + 4, withAlpha(0x90FF5040, alpha));
                pip(g, sx, sy, withAlpha(0xFFE04030, alpha));
            } else if (herd) {
                boolean mine = e instanceof TamableAnimal t && t.isOwnedBy(mc.player);
                pip(g, sx, sy, withAlpha(mine ? 0xFF70D870 : 0xFFE6DCC4, alpha));
            }
        }
    }

    /** Invisible, vanished and disguised things stay off the map unless truesight sees them. */
    private static boolean hiddenFromMap(Entity e) {
        boolean hidden = e.isInvisible() || ClientVanish.hidden(e)
                || e instanceof com.jams.relicforge.entity.MimicFacsimile m && m.disguised();
        return hidden && !ClientTruesight.sees(e);
    }

    /** Warning: shots streak along their path; the rim flashes toward monsters close behind you. */
    private static void warning(GuiGraphics g, Minecraft mc, Vec3 at, float yaw, double turn, double ppb, double half) {
        double reach = radius * 1.5;
        boolean flash = (ticks / 3) % 2 == 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (Math.abs(e.getX() - at.x) > reach || Math.abs(e.getZ() - at.z) > reach) continue;
            if (e instanceof Projectile shot) {
                if (shot.getOwner() == mc.player || e.onGround() || e.getDeltaMovement().lengthSqr() < 0.01) continue;
                Vec3 v = e.getDeltaMovement();
                for (int i = 0; i < 6; i++) {
                    double[] s = place(at, e.getX() - v.x * i, e.getZ() - v.z * i, turn, ppb, half);
                    if (s == null) continue;
                    int a = 0xF0 - i * 0x24;
                    g.fill((int) Math.round(s[0]), (int) Math.round(s[1]), (int) Math.round(s[0]) + 1, (int) Math.round(s[1]) + 1, (a << 24) | 0xFFB040);
                }
            } else if (e instanceof Enemy && e instanceof LivingEntity le && le.isAlive() && !hiddenFromMap(e) && flash
                    && MinimapRules.behind(e.getX() - at.x, e.getZ() - at.z, yaw)) {
                double[] s = MinimapRules.toScreen(e.getX() - at.x, e.getZ() - at.z, turn, 1);
                double len = Math.max(1e-6, Math.max(Math.abs(s[0]), Math.abs(s[1])));
                double[] edge = MinimapRules.rim(s[0] / len * half * 2, s[1] / len * half * 2, half - 2);
                int ex = (int) Math.round(edge[0]), ey = (int) Math.round(edge[1]);
                boolean side = Math.abs(edge[0]) > Math.abs(edge[1]);
                if (side) g.fill(ex - 1, ey - 5, ex + 2, ey + 6, 0xD0FF3020);
                else g.fill(ex - 5, ey - 1, ex + 6, ey + 2, 0xD0FF3020);
            }
        }
    }

    /** A mark that may be far off (waymark, home, grave): on the map where it is, else on the rim with how far. */
    private static void far(GuiGraphics g, Font font, Vec3 at, BlockPos pos, double turn, double ppb, double half, PinShape shape, int rgb) {
        if (pos == null) return;
        double dx = pos.getX() + 0.5 - at.x, dz = pos.getZ() + 0.5 - at.z;
        double[] s = MinimapRules.toScreen(dx, dz, turn, ppb);
        double[] r = MinimapRules.rim(s[0], s[1], half - 4);
        int x = (int) Math.round(r[0]), y = (int) Math.round(r[1]);
        glyph(g, x, y, shape, 0xFF000000 | rgb, r[2] > 0 ? 0.85 : 1);
        if (r[2] > 0) {
            String d = MinimapRules.distance(Math.sqrt(dx * dx + dz * dz));
            g.pose().pushPose();
            // The distance sits inward of the mark, so it never runs off the map.
            g.pose().translate(x - Math.signum(r[0]) * 6, y - Math.signum(r[1]) * 6, 0);
            g.pose().scale(0.5f, 0.5f, 1);
            g.drawString(font, d, -font.width(d) / 2, -4, 0xFFF2E3B8, true);
            g.pose().popPose();
        }
    }

    private static void north(GuiGraphics g, Font font, double turn, double half) {
        double[] s = MinimapRules.toScreen(0, -1, turn, 1);
        double[] r = MinimapRules.rim(s[0] * half * 2, s[1] * half * 2, half - 4);
        g.pose().pushPose();
        g.pose().translate(r[0], r[1], 0);
        g.pose().scale(0.75f, 0.75f, 1);
        String n = Component.translatable("minimap.relicforge.north").getString();
        g.drawString(font, n, -font.width(n) / 2, -4, 0xFFE8C77A, true);
        g.pose().popPose();
    }

    private static int bearings(GuiGraphics g, Minecraft mc, Vec3 at, float yaw, int x, int y, int size) {
        BlockPos feet = BlockPos.containing(at);
        Component line = Component.translatable("minimap.relicforge.bearings", feet.getX(), feet.getY(), feet.getZ(),
                Component.translatable("minimap.relicforge.facing." + MinimapRules.facing(yaw)));
        Component biome = mc.level.getBiome(feet).unwrapKey()
                .map(k -> (Component) Component.translatable(Util.makeDescriptionId("biome", k.location())))
                .orElse(Component.empty());
        Component chunk = has(MapMotif.CHARTS)
                ? Component.translatable("minimap.relicforge.chunk", feet.getX() >> 4, feet.getZ() >> 4) : null;
        int lines = chunk == null ? 2 : 3;
        int h = 4 + 9 + (lines - 1) * 7 + 2;
        ForgeFrame.plaque(g::fill, x - 5, y, size + 10, h, 0xB08A48);
        Font font = mc.font;
        g.drawString(font, HudCorners.fit(font, line, size + 4), x - 2, y + 4, ForgeFrame.INK, true);
        drawSmall(g, font, biome, x - 2, y + 14, size + 4);
        if (chunk != null) drawSmall(g, font, chunk, x - 2, y + 21, size + 4);
        return y + h + 1;
    }

    private static void drawSmall(GuiGraphics g, Font font, Component text, int x, int y, int room) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(font, HudCorners.fit(font, text, Math.round(room / 0.75f)), 0, 0, ForgeFrame.MUTED, true);
        g.pose().popPose();
    }

    // --- glyphs ----------------------------------------------------------------------------------

    /** Full strength near your level, fainter well above or below you. */
    private static double depthAlpha(double dy) {
        return Math.abs(dy) <= MinimapRules.PIP_DEPTH ? 1 : 0.45;
    }

    private static int withAlpha(int argb, double alpha) {
        int a = (int) Math.round(((argb >>> 24) & 0xFF) * alpha);
        return (a << 24) | (argb & 0xFFFFFF);
    }

    private static void pip(GuiGraphics g, int x, int y, int argb) {
        g.fill(x - 2, y - 2, x + 2, y + 2, withAlpha(0xFF100C08, ((argb >>> 24) & 0xFF) / 255.0));
        g.fill(x - 1, y - 1, x + 1, y + 1, argb);
    }

    /** An arrow pointing up (the pose turns it): a brass chevron with a dark edge. */
    private static void arrow(GuiGraphics g, int fill, int edge) {
        g.fill(-1, -4, 1, -3, edge);
        g.fill(-2, -3, 2, -1, edge);
        g.fill(-3, -1, 3, 1, edge);
        g.fill(-4, 1, 4, 3, edge);
        g.fill(-4, 3, -1, 4, edge);
        g.fill(1, 3, 4, 4, edge);
        g.fill(0, -3, 1, -1, fill);
        g.fill(-1, -2, 1, 1, fill);
        g.fill(-2, 0, 2, 2, fill);
        g.fill(-3, 1, -1, 3, fill);
        g.fill(1, 1, 3, 3, fill);
    }

    private static void glyph(GuiGraphics g, int x, int y, PinShape shape, int argb, double alpha) {
        int c = withAlpha(argb, alpha), dark = withAlpha(0xFF100C08, alpha);
        switch (shape) {
            case BOX -> {
                g.fill(x - 2, y - 2, x + 2, y + 2, dark);
                g.fill(x - 1, y - 1, x + 1, y + 1, c);
                g.fill(x - 1, y - 1, x + 1, y - 0, withAlpha(0xFF6A4A22, alpha));
            }
            case GEM -> {
                g.fill(x, y - 3, x + 1, y + 4, dark);
                g.fill(x - 1, y - 2, x + 2, y + 3, dark);
                g.fill(x - 2, y - 1, x + 3, y + 2, dark);
                g.fill(x, y - 2, x + 1, y + 3, c);
                g.fill(x - 1, y - 1, x + 2, y + 2, c);
                g.fill(x, y - 1, x + 1, y, withAlpha(0xFFFFFFFF, alpha * 0.8));
            }
            case CROSS -> {
                g.fill(x - 1, y - 4, x + 2, y + 4, dark);
                g.fill(x - 3, y - 2, x + 4, y + 1, dark);
                g.fill(x, y - 3, x + 1, y + 3, c);
                g.fill(x - 2, y - 1, x + 3, y, c);
            }
            case HEARTH -> {
                g.fill(x - 3, y - 1, x + 4, y + 4, dark);
                g.fill(x - 2, y - 3, x + 3, y - 1, dark);
                g.fill(x - 1, y - 4, x + 2, y - 3, dark);
                g.fill(x - 2, y, x + 3, y + 3, c);
                g.fill(x - 1, y - 2, x + 2, y, c);
                g.fill(x, y + 1, x + 1, y + 3, withAlpha(0xFF3A1A08, alpha));
            }
            case FLAG -> {
                g.fill(x - 1, y - 5, x + 1, y + 3, dark);
                g.fill(x, y - 5, x + 1, y + 2, withAlpha(0xFFB08A60, alpha));
                g.fill(x + 1, y - 6, x + 6, y - 1, dark);
                g.fill(x + 1, y - 5, x + 5, y - 2, c);
            }
        }
    }
}
