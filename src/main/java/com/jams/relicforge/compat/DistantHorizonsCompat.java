package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.dome.Dome;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiChunkProcessingEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;

/**
 * Distant Horizons and the dome's wall (rf341). DH builds its far-off terrain (LODs) from chunks it reads off disk or
 * generates itself, and a chunk only gets its wall, and the nothing beyond it, from the {@code dome_wall} feature or
 * when a player loads it ({@code DomeWall}'s retrofit). Wherever DH got a chunk some other way (saved before the wall,
 * or generated without the feature), its LOD showed the land carrying on past the wall. DH lets mods change blocks as
 * it turns a chunk into an LOD ({@code DhApiChunkProcessingEvent}): everything past the wall is turned to air there,
 * and so is anything in the wall's own thickness that isn't the wall, so the far wall is whatever the chunk built or,
 * failing that, the wall the sky paints behind it. Reached only when DH is installed, and bound by reflection.
 */
public final class DistantHorizonsCompat {
    private DistantHorizonsCompat() {}

    public static void init() {
        if (ModList.get() == null || !ModList.get().isLoaded("distanthorizons")) return;
        try {
            Hide.bind();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            RelicForge.LOGGER.warn("Relicforge: couldn't hook Distant Horizons; its far terrain may show land past the dome's wall", e);
        }
        checkRoughPatch();
    }

    /**
     * Says in the log whether {@code DhRoughSurfaceMixin} made it into DH's rough generator: the mixin fails quietly
     * (DH is optional), so without this a missing patch only shows as land past the wall.
     */
    private static void checkRoughPatch() {
        // the Forge copy first: in DH's merged Fabric/Forge jar the plain name is the Fabric copy, which won't load here
        String base = "com.seibel.distanthorizons.common.wrappers.worldGeneration.DhRoughSurfaceGenerator";
        Throwable last = null;
        for (String name : new String[] {base + "_forge", base + "_forge2", base}) {
            try {
                Class<?> rough = Class.forName(name, false, DistantHorizonsCompat.class.getClassLoader());
                boolean patched = false;
                for (java.lang.reflect.Method m : rough.getDeclaredMethods()) patched |= m.getName().contains("hidePastWall");
                if (patched) RelicForge.LOGGER.info("Relicforge: Distant Horizons rough LOD patch applied ({})", rough.getSimpleName());
                else RelicForge.LOGGER.warn("Relicforge: Distant Horizons rough LOD patch NOT applied to {}; rough LODs will show land past the wall", rough.getSimpleName());
                return;
            } catch (ReflectiveOperationException | LinkageError e) {
                last = e;
            }
        }
        RelicForge.LOGGER.warn("Relicforge: couldn't find Distant Horizons' rough generator to check the patch: {}", String.valueOf(last));
    }

    /** Whether the wall is up, and its radius, on whichever side DH is building LODs. */
    static int radius() {
        if (Dome.clientWall()) return Dome.clientRadius();
        // a server here (single player, or DH on a dedicated server) knows; a client of someone else's server goes by its word
        if (net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer() == null) return -1;
        try {
            return ServerConfig.domeWall() ? ServerConfig.domeRadius() : -1;
        } catch (IllegalStateException notLoaded) {
            return -1;
        }
    }

    private static volatile java.lang.reflect.Method levelWrapper;
    private static volatile java.util.Set<String> backroomsDims;
    private static volatile boolean saidGenOff, saidGenFail;

    /**
     * Whether DH's level {@code dhLevel} (one of its own level objects) sits in a Backrooms level with distant
     * generation turned off there ({@code backrooms.distantHorizonsGeneration}, off by default): the levels hang in
     * close fog and shuffle and regrow as you go, so generating them far off only cost CPU. Asked by
     * {@code DhLevelWorldGenMixin} every DH tick.
     */
    public static boolean generationOff(Object dhLevel) {
        try {
            if (ServerConfig.backroomsDhGeneration()) return false;
            java.lang.reflect.Method m = levelWrapper;
            if (m == null) {
                m = Class.forName("com.seibel.distanthorizons.core.level.IDhLevel", false, dhLevel.getClass().getClassLoader())
                        .getMethod("getLevelWrapper");
                levelWrapper = m;
            }
            if (!(m.invoke(dhLevel) instanceof com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper w)) return false;
            java.util.Set<String> dims = backroomsDims;
            if (dims == null) {
                dims = new java.util.HashSet<>();
                for (var d : com.jams.relicforge.backrooms.BackroomsLevels.all()) dims.add(d.key().location().toString());
                backroomsDims = dims;
            }
            String dim = w.getDimensionName();
            // DH may prefix a server-keyed name ("key@dimension"), as its own ignore list allows for
            if (dim != null && dim.indexOf('@') >= 0) dim = dim.substring(dim.indexOf('@') + 1);
            boolean off = dims.contains(dim);
            if (off && !saidGenOff) {
                saidGenOff = true;
                RelicForge.LOGGER.info("Relicforge: Distant Horizons distant generation off in the Backrooms (first {})", dim);
            }
            return off;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (!saidGenFail) {
                saidGenFail = true;
                RelicForge.LOGGER.warn("Relicforge: couldn't tell which dimension a Distant Horizons level is in; its distant generation runs as usual", e);
            }
            return false;
        }
    }

    private static volatile java.lang.reflect.Field roughLevel;
    private static volatile boolean saidRough, saidRoughCalled, saidOwn, saidDark;

    /**
     * DH's rough surface generator (far LODs guessed from the terrain noise, {@code DhRoughSurfaceMixin}), just before
     * DH takes a finished patch {@code source}:
     * <ul>
     * <li>In a dimension Relicforge generates itself (the Annex, the Backrooms levels) the guess is wrong: those
     * generators have no terrain noise, so DH saw solid ground nowhere and laid a flat floor at the bottom of the world.
     * Every column is emptied instead, and the real chunks DH builds next fill the LODs in (rf349).</li>
     * <li>The guess always lights the ground as if under open sky, which in a dimension without skylight (the Annex,
     * the Nether) made far LODs far brighter than the ground around you; their skylight is put to 0, as DH does for
     * LODs built from real chunks (rf349).</li>
     * <li>In the overworld, every column whose centre is past the dome's wall is emptied (rf344).</li>
     * </ul>
     * Emptied columns keep their height span so DH sees a plain air column.
     */
    public static void fixRough(Object generator, int chunkMinX, int chunkMinZ, byte detail,
                                com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource source) {
        try {
            if (source == null) return;
            net.minecraft.server.level.ServerLevel level = level(generator);
            String dim = level == null ? null : level.dimension().location().toString();
            int radius = radius();
            if (!saidRoughCalled) {
                saidRoughCalled = true;
                RelicForge.LOGGER.info("Relicforge: Distant Horizons rough LODs reach the patch ({}, wall radius {}, detail {})", dim, radius, detail);
            }
            if (level == null) return;
            if (level.getChunkSource().getGenerator().getClass().getName().startsWith("com.jams.relicforge.")) {
                if (empty(source, (x, z) -> true) > 0 && !saidOwn) {
                    saidOwn = true;
                    RelicForge.LOGGER.info("Relicforge: Distant Horizons rough LODs left empty in {} (its generator has no terrain noise)", dim);
                }
                return;
            }
            if (!level.dimensionType().hasSkyLight() && darken(source) > 0 && !saidDark) {
                saidDark = true;
                RelicForge.LOGGER.info("Relicforge: Distant Horizons rough LODs lit without sky in {}", dim);
            }
            if (radius <= 0 || !"minecraft:overworld".equals(dim)) return;
            int step = 1 << detail, width = source.getWidthInDataColumns();
            int x0 = chunkMinX * 16, z0 = chunkMinZ * 16, span = width * step;
            // a patch wholly inside the wall is left alone at once
            double far = Dome.r(Math.max(Math.abs(x0), Math.abs(x0 + span)), Math.max(Math.abs(z0), Math.abs(z0 + span)));
            if (far < radius) return;
            int hidden = empty(source, (x, z) -> Dome.r(x0 + x * step + step * 0.5, z0 + z * step + step * 0.5) >= radius);
            if (hidden > 0 && !saidRough) {
                saidRough = true;
                RelicForge.LOGGER.info("Relicforge: Distant Horizons rough LODs hide land past the wall (first near {}, {})", x0, z0);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (!saidRough) {
                saidRough = true;
                RelicForge.LOGGER.warn("Relicforge: couldn't adjust Distant Horizons' rough LODs", e);
            }
        }
    }

    private interface Columns {
        boolean pick(int x, int z);
    }

    /** Turns the picked columns of {@code source} into one air span each; how many it changed. */
    private static int empty(com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource source, Columns pick)
            throws ReflectiveOperationException {
        IDhApiBlockStateWrapper air = Hide.air();
        if (air == null) return 0;
        int width = source.getWidthInDataColumns(), changed = 0;
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                if (!pick.pick(x, z)) continue;
                var column = source.getApiDataPointColumn(x, z);
                if (column == null || column.isEmpty()) continue;
                int bottom = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
                for (var point : column) {
                    bottom = Math.min(bottom, point.bottomYBlockPos);
                    top = Math.max(top, point.topYBlockPos);
                }
                if (top <= bottom) continue;
                var empty = new java.util.ArrayList<com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint>(1);
                empty.add(com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint.create((byte) 0, 0, 15, bottom, top, air, column.get(0).biomeWrapper));
                source.setApiDataPointColumn(x, z, com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep.SURFACE, empty);
                changed++;
            }
        }
        return changed;
    }

    /** Puts the skylight of every point in {@code source} to 0; how many columns it changed. */
    private static int darken(com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource source) {
        int width = source.getWidthInDataColumns(), changed = 0;
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                var column = source.getApiDataPointColumn(x, z);
                if (column == null || column.isEmpty()) continue;
                boolean lit = false;
                for (var point : column) lit |= point.skyLightLevel > 0;
                if (!lit) continue;
                var dark = new java.util.ArrayList<com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint>(column.size());
                for (var p : column) {
                    dark.add(com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint.create(p.detailLevel, p.blockLightLevel, 0,
                            p.bottomYBlockPos, p.topYBlockPos, p.blockStateWrapper, p.biomeWrapper));
                }
                source.setApiDataPointColumn(x, z, com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep.SURFACE, dark);
                changed++;
            }
        }
        return changed;
    }

    /** The level a DH rough generator works for, read from its level wrapper. */
    private static net.minecraft.server.level.ServerLevel level(Object generator) throws ReflectiveOperationException {
        java.lang.reflect.Field f = roughLevel;
        if (f == null) {
            f = generator.getClass().getDeclaredField("serverLevelWrapper");
            f.setAccessible(true);
            roughLevel = f;
        }
        Object wrapper = f.get(generator);
        if (wrapper == null) return null;
        java.lang.reflect.Method get = wrapper.getClass().getMethod("getWrappedMcObject");
        get.setAccessible(true);
        return get.invoke(wrapper) instanceof net.minecraft.server.level.ServerLevel l ? l : null;
    }

    /** The DH event itself: only loaded once DH is known to be there. */
    static final class Hide extends DhApiChunkProcessingEvent {
        private static IDhApiBlockStateWrapper air;
        /** One log line each the first time DH asks and the first time a block is hidden, to tell in a log whether the hook works. */
        private static volatile boolean saidAsked, saidHid;

        static void bind() throws ReflectiveOperationException {
            Class<?> api = Class.forName("com.seibel.distanthorizons.api.DhApi");
            Object events = api.getField("events").get(null);
            for (java.lang.reflect.Method m : events.getClass().getMethods()) {
                if (m.getName().equals("bind") && m.getParameterCount() == 2) {
                    m.invoke(events, DhApiChunkProcessingEvent.class, new Hide());
                    RelicForge.LOGGER.info("Relicforge: Distant Horizons hooked, LODs end at the dome's wall");
                    return;
                }
            }
            throw new NoSuchMethodException("DhApi.events.bind");
        }

        static IDhApiBlockStateWrapper air() throws ReflectiveOperationException {
            if (air == null) {
                Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
                Object factory = delayed.getField("wrapperFactory").get(null);
                if (factory == null) return null;
                air = (IDhApiBlockStateWrapper) factory.getClass().getMethod("getAirBlockStateWrapper").invoke(factory);
            }
            return air;
        }

        @Override
        public void blockOrBiomeChangedDuringChunkProcessing(DhApiEventParam<EventParam> event) {
            EventParam p = event.value;
            if (p == null || p.currentBlock == null || p.currentBlock.isAir()) return;
            int radius = radius();
            if (!saidAsked) {
                saidAsked = true;
                RelicForge.LOGGER.info("Relicforge: Distant Horizons is building LODs ({}, wall radius {})",
                        p.levelWrapper == null ? "no level" : p.levelWrapper.getDimensionName(), radius);
            }
            if (radius <= 0) return;
            // whole chunks short of the wall's thickness are left alone at once
            int cx = p.chunkX * 16, cz = p.chunkZ * 16;
            double far = Dome.r(Math.max(Math.abs(cx), Math.abs(cx + 15)) + 0.5, Math.max(Math.abs(cz), Math.abs(cz + 15)) + 0.5);
            if (far < radius) return;
            double r = Dome.column(cx + p.relativeBlockPosX, cz + p.relativeBlockPosZ);
            if (r < radius) return;
            if (!"minecraft:overworld".equals(p.levelWrapper == null ? null : p.levelWrapper.getDimensionName())) return;
            if (r < radius + Dome.THICK && ours(p.currentBlock)) return; // the wall itself, leaks and doors included
            try {
                IDhApiBlockStateWrapper a = air();
                if (a != null) {
                    p.setBlockOverride(a);
                    if (!saidHid) {
                        saidHid = true;
                        RelicForge.LOGGER.info("Relicforge: Distant Horizons LODs hide land past the wall (first at {}, {})",
                                cx + p.relativeBlockPosX, cz + p.relativeBlockPosZ);
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                if (!saidHid) {
                    saidHid = true;
                    RelicForge.LOGGER.warn("Relicforge: couldn't hide land past the wall in Distant Horizons' LODs", e);
                }
            }
        }

        private static boolean ours(IDhApiBlockStateWrapper block) {
            Object mc = block.getWrappedMcObject();
            return mc instanceof BlockState s && RelicForge.MODID.equals(BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace());
        }
    }
}
