package com.jams.relicforge.dome;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.BackroomsPalette;
import com.jams.relicforge.block.PremisesPassageBlock;
import com.jams.relicforge.block.PremisesWallBlock;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.network.DomePacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builds the dome's wall ({@link Dome}) and keeps players inside it (rf333).
 *
 * <ul>
 * <li>New chunks are built by {@link DomeWallFeature} as they generate: the wall from bedrock to the build limit, a
 * flattened service apron in front of it, and nothing beyond.</li>
 * <li>Chunks generated before the wall existed are walled in when they load: the wall and the empty beyond, a few
 * columns a tick, but no apron (that would flatten whatever was built there).</li>
 * <li>Anyone flying over the top is turned back at the wall's line; anyone stuck inside the wall noclips into the
 * Backrooms (or, with accidental entry off, is put back in front of it); anyone beyond is brought back, with whatever
 * they ride. Creative and spectating players go where they like.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DomeWall {
    private DomeWall() {}

    /** Columns rebuilt per tick while walling in old chunks. */
    static final int COLUMNS_PER_TICK = 32;
    /** Players are turned back this far inside the wall's line when above the build limit. */
    static final double OVER_MARGIN = 1.0;

    /** Writes one block. */
    interface Writer {
        void set(BlockPos pos, BlockState state);
    }

    // ---- building ------------------------------------------------------------------------------------------------

    /** Whether any of this chunk is apron, wall or beyond. */
    static boolean touches(ChunkPos cp, int radius) {
        return far(cp) >= radius - Dome.APRON - Dome.BLEND;
    }

    /** The chunk's farthest column from the centre. */
    static double far(ChunkPos cp) {
        double x = Math.max(Math.abs(cp.getMinBlockX()), Math.abs(cp.getMaxBlockX())) + 0.5;
        double z = Math.max(Math.abs(cp.getMinBlockZ()), Math.abs(cp.getMaxBlockZ())) + 0.5;
        return Dome.r(x, z);
    }

    /** Builds column x,z of a chunk: beyond, wall, apron (when {@code apron}) or nothing. */
    static void column(ChunkAccess chunk, Writer w, int x, int z, int radius, boolean apron, int seaLevel) {
        int minY = chunk.getMinBuildHeight(), maxY = chunk.getMaxBuildHeight();
        double r = Dome.column(x, z);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        if (r >= radius + Dome.THICK) {
            for (int y = minY; y < maxY; y++) {
                if (!chunk.getBlockState(p.set(x, y, z)).isAir()) w.set(p, Blocks.AIR.defaultBlockState());
            }
            return;
        }
        PremisesWallBlock wall = ModBlocks.PREMISES_WALL.get();
        int u = Dome.around(x, z, radius), top = maxY - Dome.APRON_Y;
        // a stair pillar breaking the wall, half in it and half out on the apron (rf334), its stair going down too (rf335)
        if (r >= radius - Pillar.OUT && r < radius - Pillar.OUT + Pillar.WIDE) {
            int s = Pillar.covering(u, radius);
            if (s != Integer.MIN_VALUE) {
                pillarColumn(w, x, z, u - s, (int) Math.floor(r - (radius - Pillar.OUT)), minY, maxY, top,
                        Pillar.depth(Dome.APRON_Y - minY), Pillar.boiler(s), p);
                return;
            }
        }
        Leak.Site leak = Leak.near(u, radius);
        if (r >= radius) {
            boolean front = r < radius + 1, face = r < radius + 2;
            int facing = inward(x, z);
            for (int y = minY; y < maxY; y++) {
                int v = y - Dome.APRON_Y;
                BlockState state;
                if (leak != null && face && v >= 0 && v < top - 6 && Leak.covers(leak, u, v)) {
                    // a patch gone over to the Backrooms (rf335): the level's own wall on the face, a doorway at its foot
                    if (front && Leak.doorway(leak, u, v)) state = ModBlocks.PREMISES_PASSAGE.get().to(PremisesPassageBlock.Leads.of(leak.level()));
                    else if (front) state = BackroomsPalette.state(Leak.tile(leak, u, v, facing));
                    else state = wall.part(WallFace.Part.CONCRETE);
                } else if (front && WallFace.recessed(u, v, top)) {
                    state = Blocks.AIR.defaultBlockState(); // the bays between the fins are set back a block
                } else {
                    state = wall.part(face ? WallFace.at(u, v, top) : WallFace.Part.CONCRETE);
                }
                w.set(p.set(x, y, z), state);
            }
            return;
        }
        if (!apron || r < radius - Dome.APRON - Dome.BLEND) return;
        apronColumn(chunk, w, x, z, r, radius, seaLevel, leak != null && Leak.onApron(leak, u, (int) Math.floor(radius - r)) ? leak : null, p);
    }

    /** The way the wall's face looks at x, z (in towards the centre), as a Backrooms tile direction. */
    static int inward(int x, int z) {
        double th = Math.atan2(z + 0.5, x + 0.5);
        double dx = -Math.cos(th), dz = -Math.sin(th);
        if (Math.abs(dx) > Math.abs(dz)) return dx > 0 ? Tile.E : Tile.W;
        return dz > 0 ? Tile.S : Tile.N;
    }

    /** One column of a stair pillar, {@code a} along the wall and {@code b} back from its face, every block of it. */
    private static void pillarColumn(Writer w, int x, int z, int a, int b, int minY, int maxY, int top, int depth, boolean boiler, BlockPos.MutableBlockPos p) {
        PremisesWallBlock wall = ModBlocks.PREMISES_WALL.get();
        boolean outside = a == 0 || a == Pillar.WIDE - 1 || b == 0;
        double th = Math.atan2(z + 0.5, x + 0.5);
        for (int y = minY; y < maxY; y++) {
            int v = y - Dome.APRON_Y;
            Pillar.Piece piece = Pillar.at(a, b, v, top, depth, boiler);
            BlockState state = switch (piece.kind()) {
                case NONE, SHELL -> wall.part(outside && v >= 0 ? (Math.floorMod(v + 1, Pillar.FLIGHT) == 0 ? WallFace.Part.BAND : WallFace.Part.PILASTER) : WallFace.Part.CONCRETE);
                case LAMP -> wall.part(WallFace.Part.LAMP);
                case WINDOW -> wall.part(WallFace.Part.SLIT);
                case SEALED -> wall.part(WallFace.Part.LOUVRE);
                case BOILER_DOOR -> ModBlocks.PREMISES_PASSAGE.get().to(PremisesPassageBlock.Leads.BOILER_ROOMS);
                case ROOF -> wall.part(WallFace.Part.LEDGE);
                case PASSAGE -> ModBlocks.PREMISES_PASSAGE.get().defaultBlockState();
                case FLOOR -> Blocks.SMOOTH_STONE.defaultBlockState();
                case LANDING -> Blocks.POLISHED_ANDESITE.defaultBlockState();
                case STEP -> Blocks.POLISHED_ANDESITE_STAIRS.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.StairBlock.FACING, climb(th, piece.dir()));
                case RAIL -> Blocks.IRON_BARS.defaultBlockState();
                case DOOR_GAP, AIR -> Blocks.AIR.defaultBlockState();
            };
            w.set(p.set(x, y, z), state);
        }
    }

    /** The world direction a pillar's step climbs: 0 along the wall (+a), 1 into it (+b), 2 and 3 back. */
    static net.minecraft.core.Direction climb(double th, int dir) {
        double ax = -Math.sin(th), az = Math.cos(th), bx = Math.cos(th), bz = Math.sin(th);
        double dx = switch (dir) { case 0 -> ax; case 1 -> bx; case 2 -> -ax; default -> -bx; };
        double dz = switch (dir) { case 0 -> az; case 1 -> bz; case 2 -> -az; default -> -bz; };
        return net.minecraft.core.Direction.getNearest(dx, 0, dz);
    }

    /** The ground eases from where it was to the apron's level over the blend, then lies flat to the wall. */
    private static void apronColumn(ChunkAccess chunk, Writer w, int x, int z, double r, int radius, int seaLevel, Leak.Site leak, BlockPos.MutableBlockPos p) {
        int maxY = chunk.getMaxBuildHeight();
        float k = (float) Math.min(1, (r - (radius - Dome.APRON - Dome.BLEND)) / Dome.BLEND);
        k = k * k * (3 - 2 * k);
        // the ground: the top solid block, not a tree or a plant on it
        int ground = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        while (ground > chunk.getMinBuildHeight()) {
            BlockState s = chunk.getBlockState(p.set(x, ground, z));
            if (s.isAir() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.canBeReplaced() || !s.getFluidState().isEmpty()) ground--;
            else break;
        }
        BlockState top = chunk.getBlockState(p.set(x, ground, z));
        boolean flat = k >= 0.999f;
        int t = Math.round(ground + (Dome.APRON_Y - 1 - ground) * k);   // standing on the apron, you are at the pattern's foot
        if (flat) top = Math.round(r) % 8 == 0 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.POLISHED_ANDESITE.defaultBlockState();
        // in front of a leak, its floor creeps out over the apron (rf335)
        if (flat && leak != null) top = BackroomsPalette.state(Leak.floor(leak));
        // above the new ground: air, or water where the sea was
        for (int y = t + 1; y < maxY; y++) {
            BlockState s = chunk.getBlockState(p.set(x, y, z));
            if (s.isAir()) continue;
            if (y <= seaLevel && !s.getFluidState().isEmpty()) {
                if (!s.is(Blocks.WATER)) w.set(p, Blocks.WATER.defaultBlockState());
            } else {
                w.set(p, Blocks.AIR.defaultBlockState());
            }
        }
        // raised ground is filled in below its top
        boolean grassy = top.is(Blocks.GRASS_BLOCK);
        for (int y = ground + 1; y < t; y++) {
            w.set(p.set(x, y, z), grassy && y >= t - 3 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState());
        }
        if (t != ground || flat) w.set(p.set(x, t, z), top);
        if (flat) {
            for (int y = t - 3; y < t; y++) w.set(p.set(x, y, z), Blocks.STONE.defaultBlockState());
        }
    }

    /** Builds every column of a chunk that is being generated. */
    static void build(ChunkAccess chunk, int radius, int seaLevel) {
        ChunkPos cp = chunk.getPos();
        Writer w = (pos, state) -> chunk.setBlockState(pos, state, false);
        for (int x = cp.getMinBlockX(); x <= cp.getMaxBlockX(); x++) {
            for (int z = cp.getMinBlockZ(); z <= cp.getMaxBlockZ(); z++) column(chunk, w, x, z, radius, true, seaLevel);
        }
    }

    // ---- walling in old chunks -----------------------------------------------------------------------------------

    /** Old chunks being walled in, and how many of their columns are done. */
    private static final Map<Long, Integer> PENDING = new LinkedHashMap<>();
    /** Containers and other block entities the wall has cleared from the old chunk being walled in (rf389: said in the log). */
    private static int erasedHere;

    /** Whether a loaded chunk still needs its wall: its farthest column, the one most surely wall or beyond, says. */
    static boolean unbuilt(LevelChunk chunk, int radius) {
        ChunkPos cp = chunk.getPos();
        double far = far(cp);
        if (far < radius) return false;
        int x = cp.getMinBlockX() < 0 ? cp.getMinBlockX() : cp.getMaxBlockX();
        int z = cp.getMinBlockZ() < 0 ? cp.getMinBlockZ() : cp.getMaxBlockZ();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        if (Dome.column(x, z) >= radius + Dome.THICK) {
            return !chunk.getBlockState(p.set(x, chunk.getMinBuildHeight(), z)).isAir()
                    || !chunk.getBlockState(p.set(x, Dome.APRON_Y - 8, z)).isAir();
        }
        return !chunk.getBlockState(p.set(x, chunk.getMinBuildHeight(), z)).is(ModBlocks.PREMISES_WALL.get())
                || !chunk.getBlockState(p.set(x, chunk.getMaxBuildHeight() - 1, z)).is(ModBlocks.PREMISES_WALL.get());
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        if (!(event.getChunk() instanceof LevelChunk chunk) || !Dome.wall()) return;
        int radius = Dome.radius();
        if (!touches(chunk.getPos(), radius) || !unbuilt(chunk, radius)) return;
        synchronized (PENDING) {
            PENDING.putIfAbsent(chunk.getPos().toLong(), 0);
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        long key;
        int done;
        synchronized (PENDING) {
            if (PENDING.isEmpty()) return;
            var first = PENDING.entrySet().iterator().next();
            key = first.getKey();
            done = first.getValue();
        }
        ChunkPos cp = new ChunkPos(key);
        LevelChunk chunk = level.getChunkSource().getChunkNow(cp.x, cp.z);
        if (chunk == null || !Dome.wall()) {
            synchronized (PENDING) {
                PENDING.remove(key);
            }
            return;
        }
        int radius = Dome.radius();
        Writer w = (pos, state) -> {
            // a chest, a furnace, a sign: somebody built here, and the wall is about to take it
            if (chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK) != null) erasedHere++;
            level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        };
        if (done == 0) erasedHere = 0;
        int end = Math.min(256, done + COLUMNS_PER_TICK);
        try {
            for (int i = done; i < end; i++) {
                column(chunk, w, cp.getMinBlockX() + (i & 15), cp.getMinBlockZ() + (i >> 4), radius, false, level.getSeaLevel());
            }
        } catch (RuntimeException e) {
            RelicForge.LOGGER.error("Couldn't build the dome wall in chunk {}: {}", cp, e.toString());
            end = 256;
        }
        if (end >= 256) {
            RelicForge.LOGGER.debug("Walled in old chunk {} at the dome's wall (radius {}); everything past the wall's face there is gone", cp, radius);
            if (erasedHere > 0) {
                RelicForge.LOGGER.warn("The dome wall cleared {} container(s) or other block entities in chunk {} (blocks {}..{}, {}..{}), "
                        + "with their contents. Set dome.wall = false in relicforge-server.toml (or raise wallRadius) to keep builds out there.",
                        erasedHere, cp, cp.getMinBlockX(), cp.getMaxBlockX(), cp.getMinBlockZ(), cp.getMaxBlockZ());
            }
        }
        synchronized (PENDING) {
            if (end >= 256) PENDING.remove(key);
            else PENDING.put(key, end);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        synchronized (PENDING) {
            PENDING.clear();
        }
    }

    // ---- keeping people in ---------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player.isSpectator()) return;
        if (!(player.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || !Dome.wall()) return;
        int radius = Dome.radius();
        double r = Dome.r(player.getX(), player.getZ());
        if (r < radius - 2 * OVER_MARGIN) return;
        // creative players (builders, admins) may go where they like (rf389); the wall itself still stands
        if (player.isCreative()) return;
        // stuck in the wall: you noclip through it into what's behind
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        if (level.getBlockState(eye).is(ModBlocks.PREMISES_WALL.get())) {
            Entity mount = player.isPassenger() ? player.getRootVehicle() : null;
            if (Backrooms.accidents()) {
                player.stopRiding();
                if (Backrooms.drop(player, Backrooms.Cause.NOCLIP)) {
                    if (mount != null) setDown(level, mount, radius); // not left buried in the wall
                    return;
                }
            }
            inFront(level, player, radius);
            return;
        }
        // beyond it (a pearl, a chorus fruit, a command): back in front of it
        boolean inPillar = r < radius - Pillar.OUT + Pillar.WIDE
                && Pillar.covering(Dome.around((int) Math.floor(player.getX()), (int) Math.floor(player.getZ()), radius), radius) != Integer.MIN_VALUE;
        // rf419: the Archivist's wall cracks are open to walk in as far as the dark at their end
        if (r >= radius + 2 && !inPillar && !com.jams.relicforge.archivist.fight.WallCracks.inside(level.getServer(), player.getX(), player.getY(), player.getZ())) {
            inFront(level, player, radius);
            return;
        }
        if (r >= radius + 2 && !inPillar) com.jams.relicforge.advancement.CodeAdvancements.award(player, "beyond/crack"); // walked into a split crack
        // over the top: turned back at the wall's line
        Entity mover = player.getRootVehicle();
        if (r >= radius - OVER_MARGIN && mover.getY() >= level.getMaxBuildHeight() - 1) turnBack(player, mover, r, radius);
    }

    /** Moves whoever is riding back inside the wall's line, keeping height, and takes away their outward speed. */
    static void turnBack(ServerPlayer player, Entity mover, double r, int radius) {
        double nx = mover.getX() / r, nz = mover.getZ() / r;
        double to = radius - OVER_MARGIN - 0.25;
        Vec3 v = mover.getDeltaMovement();
        double out = v.x * nx + v.z * nz;
        if (out > 0) v = v.subtract(nx * out, 0, nz * out);
        v = v.add(-nx * 0.15, 0, -nz * 0.15);
        mover.teleportTo(nx * to, mover.getY(), nz * to);
        mover.setDeltaMovement(v);
        mover.hurtMarked = true;
        if (player.tickCount % 40 == 0) player.displayClientMessage(Component.translatable("message.relicforge.dome.over"), true);
    }

    /** Puts a player down on the ground a few blocks in front of the wall, on their line out from the centre. */
    static void inFront(ServerLevel level, ServerPlayer player, int radius) {
        // what they rode out there comes back with them (rf389), set down beside them rather than left past the wall
        Entity mount = player.isPassenger() ? player.getRootVehicle() : null;
        if (mount != null) {
            player.stopRiding();
            setDown(level, mount, radius);
        }
        setDown(level, player, radius);
        player.displayClientMessage(Component.translatable("message.relicforge.dome.beyond"), true);
    }

    /** Sets an entity down on the ground a few blocks in front of the wall, on its line out from the centre, at rest. */
    static void setDown(ServerLevel level, Entity e, int radius) {
        double r = Math.max(1, Dome.r(e.getX(), e.getZ()));
        double to = radius - 4;
        int x = (int) Math.floor(e.getX() / r * to), z = (int) Math.floor(e.getZ() / r * to);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        e.ejectPassengers();
        e.teleportTo(x + 0.5, y, z + 0.5);
        e.setDeltaMovement(Vec3.ZERO);
        e.fallDistance = 0;
        e.hurtMarked = true;
    }

    // ---- portals ------------------------------------------------------------------------------------------------

    /** Entities being moved by {@link #reroute}, whose own trip mustn't be caught again. */
    private static final java.util.Set<java.util.UUID> REROUTING = new java.util.HashSet<>();
    /** Nether portals come out at least this far inside the wall. */
    static final int PORTAL_MARGIN = 32;

    /**
     * A Nether portal whose way out would land past the wall (1 block of Nether is 8 out here) comes out inside it
     * instead: the trip is put off a tick and made again to the nearest point that far inside, finding or building
     * a portal there as vanilla would.
     */
    @SubscribeEvent
    public static void onTravel(net.minecraftforge.event.entity.EntityTravelToDimensionEvent event) {
        Entity e = event.getEntity();
        if (event.getDimension() != Level.OVERWORLD || e.level().dimension() != Level.NETHER || !Dome.wall()) return;
        if (!(e.level() instanceof ServerLevel from) || REROUTING.contains(e.getUUID())) return;
        ServerLevel to = from.getServer().getLevel(Level.OVERWORLD);
        if (to == null) return;
        double scale = net.minecraft.world.level.dimension.DimensionType.getTeleportationScale(from.dimensionType(), to.dimensionType());
        double x = e.getX() * scale, z = e.getZ() * scale, r = Dome.r(x, z);
        int inside = Dome.radius() - PORTAL_MARGIN;
        if (r <= inside) return;
        event.setCanceled(true);
        BlockPos target = BlockPos.containing(x / r * inside, e.getY(), z / r * inside);
        net.minecraft.core.Direction.Axis axis = from.getBlockState(e.blockPosition())
                .getOptionalValue(net.minecraft.world.level.block.NetherPortalBlock.AXIS).orElse(net.minecraft.core.Direction.Axis.X);
        from.getServer().tell(new net.minecraft.server.TickTask(from.getServer().getTickCount() + 1, () -> reroute(e, to, target, axis)));
    }

    static void reroute(Entity e, ServerLevel to, BlockPos target, net.minecraft.core.Direction.Axis axis) {
        if (e.isRemoved() || e.level().dimension() != Level.NETHER) return;
        REROUTING.add(e.getUUID());
        try {
            e.changeDimension(to, new net.minecraftforge.common.util.ITeleporter() {
                @Override
                public net.minecraft.world.level.portal.PortalInfo getPortalInfo(Entity entity, ServerLevel dest,
                        java.util.function.Function<ServerLevel, net.minecraft.world.level.portal.PortalInfo> vanilla) {
                    var forcer = dest.getPortalForcer();
                    var found = forcer.findPortalAround(target, false, dest.getWorldBorder());
                    if (found.isEmpty()) found = forcer.createPortal(target, axis);
                    if (found.isEmpty()) {
                        int y = dest.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target.getX(), target.getZ());
                        return new net.minecraft.world.level.portal.PortalInfo(new Vec3(target.getX() + 0.5, y, target.getZ() + 0.5),
                                entity.getDeltaMovement(), entity.getYRot(), entity.getXRot());
                    }
                    return net.minecraft.world.level.portal.PortalShape.createPortalInfo(dest, found.get(), axis, new Vec3(0.5, 0, 0),
                            entity, entity.getDeltaMovement(), entity.getYRot(), entity.getXRot());
                }

                @Override
                public boolean playTeleportSound(ServerPlayer player, ServerLevel sourceWorld, ServerLevel destWorld) {
                    return true;
                }
            });
        } finally {
            REROUTING.remove(e.getUUID());
        }
    }

    // ---- telling clients -----------------------------------------------------------------------------------------

    static DomePacket packet() {
        return new DomePacket(Dome.wall(), Dome.radius());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet());
    }

    /** A server config reload reaches everyone at once. */
    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void onReload(ModConfigEvent.Reloading event) {
            if (event.getConfig().getType() != net.minecraftforge.fml.config.ModConfig.Type.SERVER) return;
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null) server.execute(() -> ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), packet()));
        }
    }
}
