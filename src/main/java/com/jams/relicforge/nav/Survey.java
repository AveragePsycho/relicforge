package com.jams.relicforge.nav;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.nav.SandTable;
import com.jams.relicforge.core.nav.Sense;
import com.jams.relicforge.core.nav.SurveyRules;
import com.jams.relicforge.core.nav.Trail;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ClewPacket;
import com.jams.relicforge.network.SurveyPacket;
import com.jams.relicforge.network.WaymarkPacket;
import net.minecraftforge.event.entity.player.PlayerSetSpawnEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Navigation (rf101; Jams chose a cast relic): a {@code survey} relic. Casting raises a sand map of the land
 * around you with pins in it for everyone and everything near ({@link SandTable}), rolls a ball of thread along
 * the walking route to your waymark ({@link Trail}, {@code core.nav.Clew}) and sends a ring of dust out over the
 * ground that settles on whatever it finds. Sneak-casting (or {@code /waymark x y z}) drives the waymark stake.
 * The waymark is kept on the player (persistent data), per dimension it was set in, and survives death.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Survey {
    private Survey() {}

    private static final String WAYMARK = "relicforge.waymark";
    private static final int MAX_PINS = 48;

    public static void cast(ServerPlayer player, RelicGenome genome) {
        ServerLevel level = player.serverLevel();
        // rf109: what the relic's senses ask for (core.nav.Sense).
        List<Sense> senses = Sense.of(genome.payloads());
        // rf112: World Shaper (a Mythic survey) shows a smaller patch, close enough to shape.
        boolean shaper = genome.delivery().equals("world_shaper");
        double radius = (shaper ? SurveyRules.SHAPER_RADIUS : SurveyRules.radius(genome.rarity())) * Sense.rangeScale(senses);
        double span = SandTable.span(radius);
        int n = SandTable.CELLS;
        int[] heights = new int[n * n], colours = new int[n * n];
        boolean roofed = level.dimensionType().hasCeiling();
        int py = player.getBlockY();
        // Underground, under a roof or in the Backrooms the map is a slice (Jams): a floor plan of the level you're
        // on. Look steeply down or up while casting for the level below or above.
        boolean slice = roofed || underground(level, player);
        if (slice) {
            span = Math.min(span, SurveyRules.SLICE_SPAN * Sense.rangeScale(senses));
            radius = span * n / 2;
            float pitch = player.getXRot();
            int layer = py + (pitch > SurveyRules.SLICE_TILT ? -SurveyRules.SLICE_STEP : pitch < -SurveyRules.SLICE_TILT ? SurveyRules.SLICE_STEP : 0);
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    int x = (int) Math.floor(player.getX() + (i + 0.5 - n / 2.0) * span);
                    int z = (int) Math.floor(player.getZ() + (j + 0.5 - n / 2.0) * span);
                    sliceCell(level, x, layer, z, heights, colours, j * n + i);
                }
            }
        }
        if (!slice) sampleSurface(level, player.getX(), player.getZ(), py, span, heights, colours);
        // The model stands on the ground a couple of blocks in front of you.
        Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 at = player.position().add(look.scale(2.2));
        BlockPos floor = floorNear(level, BlockPos.containing(at.x, player.getY() + 1, at.z));
        double[] origin = floor == null ? new double[]{player.getX(), player.getY(), player.getZ()}
                : new double[]{at.x, floor.getY(), at.z};

        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius, slice ? SurveyRules.SLICE_STEP + 2 : 48, radius),
                e -> e.isAlive() && !e.isSpectator() && e != player && !com.jams.relicforge.stealth.Vanish.hidden(e));
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
        List<SandTable.Pin> pins = new ArrayList<>();
        pins.add(new SandTable.Pin(SandTable.PinKind.SELF, player.getId(), player.getX(), player.getZ()));
        List<Integer> dusted = new ArrayList<>();
        List<LivingEntity> sensed = new ArrayList<>();
        // Quarry and kin narrow the creature pins to what they seek, and let the caster sense it through walls a while
        // (rf495: their own sense, client.SenseRenderer, rather than a glow everyone sees).
        boolean onlyHostile = senses.contains(Sense.QUARRY), onlyKin = senses.contains(Sense.KIN);
        for (LivingEntity e : near) {
            if (pins.size() > MAX_PINS) break;
            SandTable.PinKind kind = e instanceof Player ? SandTable.PinKind.PLAYER
                    : e instanceof Enemy ? SandTable.PinKind.HOSTILE : SandTable.PinKind.PASSIVE;
            boolean sought = (onlyHostile && kind == SandTable.PinKind.HOSTILE) || (onlyKin && kind == SandTable.PinKind.PLAYER);
            if ((onlyHostile || onlyKin) && !sought) continue;
            pins.add(new SandTable.Pin(kind, e.getId(), e.getX(), e.getZ()));
            dusted.add(e.getId());
            if (sought) sensed.add(e);
        }
        com.jams.relicforge.effect.Illusions.mark(player, sensed, Sense.GLOW_TICKS, 0);
        BlockPos centre = player.blockPosition();
        if (senses.contains(Sense.PROSPECT)) {
            for (Seek.Vein v : Seek.veins(level, centre, (int) Math.min(radius, Sense.ORE_SCAN), 24)) {
                pins.add(new SandTable.Pin(SandTable.PinKind.ORE, -1, v.pos().getX() + 0.5, v.pos().getZ() + 0.5, v.colour()));
            }
        }
        if (senses.contains(Sense.CACHE)) {
            for (BlockPos c : Seek.caches(level, centre, (int) radius, 24)) {
                pins.add(new SandTable.Pin(SandTable.PinKind.CACHE, -1, c.getX() + 0.5, c.getZ() + 0.5));
            }
        }
        BlockPos grave = senses.contains(Sense.GRAVE) ? Seek.grave(player) : null;
        if (grave != null) pins.add(new SandTable.Pin(SandTable.PinKind.GRAVE, -1, grave.getX() + 0.5, grave.getZ() + 0.5));
        BlockPos home = senses.contains(Sense.HEARTH) ? Seek.home(player) : null;
        if (home != null) pins.add(new SandTable.Pin(SandTable.PinKind.HOME, -1, home.getX() + 0.5, home.getZ() + 0.5));

        // The map shows your waymark's flag if you have one; the thread to it is the waymark relic's.
        BlockPos mark = waymark(player);
        VisualProfile look2 = VisualProfile.of(genome.seed(), genome.elements(), genome.delivery(), genome.rarity().ordinal());
        int life = shaper && !slice ? SurveyRules.SHAPER_TICKS : SurveyRules.TABLE_TICKS;
        SurveyPacket packet = new SurveyPacket(
                player.getId(), origin[0], origin[1], origin[2], player.getX(), player.getY(), player.getZ(), radius, heights, colours,
                pins, mark == null ? null : new int[]{mark.getX(), mark.getY(), mark.getZ()}, dusted,
                look2.primary(), level.getGameTime() ^ genome.seed(), life, false);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), packet);
        if (shaper && !slice) Shaper.raised(player, packet);
        else if (shaper) {
            player.displayClientMessage(Component.translatable("message.relicforge.shaper.open_sky").withStyle(ChatFormatting.GRAY), true);
        }
        level.playSound(null, origin[0], origin[1], origin[2], SoundEvents.SAND_BREAK, SoundSource.PLAYERS, 1.0f, 0.6f);
        level.playSound(null, origin[0], origin[1], origin[2], SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 0.8f, 0.8f);
    }

    /**
     * A Scrying Orrery's sense (rf404): the same sand table, raised in front of the player's sight wherever it is, with
     * the ore veins, caches and creatures round it, and {@code extra} pins (Hives and Holds). Coloured {@code colour}.
     */
    public static void scry(ServerPlayer player, double radius, int colour, long seed, List<SandTable.Pin> extra) {
        ServerLevel level = player.serverLevel();
        double span = SandTable.span(radius);
        int n = SandTable.CELLS;
        int[] heights = new int[n * n], colours = new int[n * n];
        int py = player.getBlockY();
        boolean slice = level.dimensionType().hasCeiling() || underground(level, player);
        if (slice) {
            span = Math.min(span, SurveyRules.SLICE_SPAN);
            radius = span * n / 2;
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    int x = (int) Math.floor(player.getX() + (i + 0.5 - n / 2.0) * span);
                    int z = (int) Math.floor(player.getZ() + (j + 0.5 - n / 2.0) * span);
                    sliceCell(level, x, py, z, heights, colours, j * n + i);
                }
            }
        } else {
            sampleSurface(level, player.getX(), player.getZ(), py, span, heights, colours);
        }
        // Your sight floats: the table hangs in the air a little in front of and under it.
        Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 at = player.position().add(look.scale(2.2)).add(0, -0.6, 0);
        List<SandTable.Pin> pins = new ArrayList<>();
        pins.add(new SandTable.Pin(SandTable.PinKind.SELF, player.getId(), player.getX(), player.getZ()));
        List<Integer> dusted = new ArrayList<>();
        List<LivingEntity> sensed = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius, 48, radius),
                e -> e.isAlive() && !e.isSpectator() && e != player && !com.jams.relicforge.stealth.Vanish.hidden(e))) {
            if (pins.size() > 64) break;
            SandTable.PinKind kind = e instanceof Player ? SandTable.PinKind.PLAYER
                    : e instanceof Enemy ? SandTable.PinKind.HOSTILE : SandTable.PinKind.PASSIVE;
            pins.add(new SandTable.Pin(kind, e.getId(), e.getX(), e.getZ()));
            dusted.add(e.getId());
        }
        BlockPos centre = player.blockPosition();
        for (Seek.Vein v : Seek.veins(level, centre, (int) Math.min(radius, Sense.ORE_SCAN), 24)) {
            pins.add(new SandTable.Pin(SandTable.PinKind.ORE, -1, v.pos().getX() + 0.5, v.pos().getZ() + 0.5, v.colour()));
        }
        for (BlockPos c : Seek.caches(level, centre, (int) radius, 24)) {
            pins.add(new SandTable.Pin(SandTable.PinKind.CACHE, -1, c.getX() + 0.5, c.getZ() + 0.5));
        }
        pins.addAll(extra);
        SurveyPacket packet = new SurveyPacket(player.getId(), at.x, at.y, at.z, player.getX(), player.getY(), player.getZ(), radius,
                heights, colours, pins, null, dusted, colour, level.getGameTime() ^ seed, SurveyRules.TABLE_TICKS, false);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 0.7f);
    }

    /** The land's height and colour per column of a surface map centred on cx, cz. */
    static void sampleSurface(ServerLevel level, double cx, double cz, int py, double span, int[] heights, int[] colours) {
        int n = SandTable.CELLS;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int x = (int) Math.floor(cx + (i + 0.5 - n / 2.0) * span);
                int z = (int) Math.floor(cz + (j + 0.5 - n / 2.0) * span);
                BlockPos top = surface(level, x, z, py, false);
                int k = j * n + i;
                if (top == null) {
                    heights[k] = py - 8;
                    colours[k] = 0x2A2622;
                    continue;
                }
                heights[k] = top.getY();
                BlockState s = level.getBlockState(top);
                MapColor mc = s.getMapColor(level, top);
                colours[k] = mc == MapColor.NONE ? 0x8A8A8A : mc.col;
            }
        }
    }

    /** Underground: open sky is well above you (or the sky can't be seen from where you stand). */
    private static boolean underground(ServerLevel level, ServerPlayer player) {
        BlockPos at = player.blockPosition();
        return !level.canSeeSky(at.above())
                && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) > at.getY() + SurveyRules.SLICE_DEPTH;
    }

    /**
     * One column of a slice at {@code layer} (feet height): a wall stands tall in the stone's own colour, cut
     * clean and a shade paler on top; open ground sits at its floor (a pit or step down shows lower) in the
     * floor's colour, darkened so the passages read.
     */
    private static void sliceCell(ServerLevel level, int x, int layer, int z, int[] heights, int[] colours, int k) {
        if (!level.hasChunkAt(new BlockPos(x, layer, z))) {
            heights[k] = layer;
            colours[k] = 0x2A2622;
            return;
        }
        int solid = 0;
        BlockPos wall = null;
        for (int dy = 0; dy < 3; dy++) {
            if (solid(level, x, layer + dy, z)) {
                solid++;
                if (wall == null) wall = new BlockPos(x, layer + dy, z);
            }
        }
        if (solid >= 2) {
            heights[k] = layer + SurveyRules.SLICE_WALL;
            colours[k] = shade(colourOf(level, wall), 1.15);
            return;
        }
        for (int dy = 0; dy >= -SurveyRules.SLICE_STEP; dy--) {
            if (solid(level, x, layer + dy - 1, z)) {
                heights[k] = layer + dy - 1;
                colours[k] = shade(colourOf(level, new BlockPos(x, layer + dy - 1, z)), 0.8);
                return;
            }
        }
        // A drop deeper than the slice: dark.
        heights[k] = layer - SurveyRules.SLICE_STEP - 2;
        colours[k] = 0x1A1816;
    }

    private static int colourOf(ServerLevel level, BlockPos p) {
        MapColor mc = level.getBlockState(p).getMapColor(level, p);
        return mc == MapColor.NONE ? 0x8A8A8A : mc.col;
    }

    private static int shade(int rgb, double k) {
        int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * k), g = (int) Math.min(255, ((rgb >> 8) & 0xFF) * k), b = (int) Math.min(255, (rgb & 0xFF) * k);
        return (r << 16) | (g << 8) | b;
    }

    /** The top block of the land at x, z (a cave's floor under a roof, searched near your height). */
    private static BlockPos surface(ServerLevel level, int x, int z, int nearY, boolean roofed) {
        if (!level.hasChunkAt(new BlockPos(x, nearY, z))) return null;
        if (!roofed) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            return new BlockPos(x, y, z);
        }
        for (int y = nearY + 12; y > nearY - 40; y--) {
            BlockPos p = new BlockPos(x, y, z);
            if (!level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()) return p;
        }
        return null;
    }

    /** The top of the ground at or under {@code from} (the model's floor), or null if none is close. */
    private static BlockPos floorNear(ServerLevel level, BlockPos from) {
        for (int dy = 0; dy > -6; dy--) {
            BlockPos p = from.above(dy);
            if (!solid(level, p.getX(), p.getY(), p.getZ())) {
                if (solid(level, p.getX(), p.getY() - 1, p.getZ())) return p;
            } else if (dy == 0) {
                return null;
            }
        }
        return null;
    }

    private static boolean solid(ServerLevel level, int x, int y, int z) {
        BlockPos p = new BlockPos(x, y, z);
        if (!level.hasChunkAt(p)) return true;
        return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    // --- the waymark -----------------------------------------------------------------------------

    /**
     * The waymark relic's cast (rf107, split from the survey at Jams's ask): a ball of thread rolls along the
     * walking route to your stake. With no stake in this dimension yet, the cast drives one instead.
     */
    public static void thread(ServerPlayer player, RelicGenome genome) {
        // rf109: a destination sense leads the thread somewhere else; far sight searches further.
        List<Sense> senses = Sense.of(genome.payloads());
        Sense dest = Sense.destination(senses);
        BlockPos mark = dest == null ? waymark(player) : destination(player, dest);
        if (mark == null) {
            if (dest == null) {
                mark(player);
            } else {
                player.displayClientMessage(Component.translatable("message.relicforge.waymark.nothing." + dest.id).withStyle(ChatFormatting.GRAY), true);
            }
            return;
        }
        ServerLevel level = player.serverLevel();
        Trail.Route r = Trail.find((x, y, z) -> solid(level, x, y, z),
                new int[]{player.getBlockX(), player.getBlockY(), player.getBlockZ()}, new int[]{mark.getX(), mark.getY(), mark.getZ()},
                (int) (Trail.REACH * Sense.rangeScale(senses)));
        if (r.points().size() < 2) {
            player.displayClientMessage(Component.translatable("message.relicforge.waymark.no_way").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        VisualProfile look = VisualProfile.of(genome.seed(), genome.elements(), genome.delivery(), genome.rarity().ordinal());
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new ClewPacket(r.points(), r.arrives(), look.primary()));
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.0f, 0.8f);
        if (!r.arrives()) {
            player.displayClientMessage(Component.translatable("message.relicforge.waymark.partway").withStyle(ChatFormatting.GRAY), true);
        }
    }

    /** Where a destination sense leads, or null if it finds nothing. */
    private static BlockPos destination(ServerPlayer player, Sense dest) {
        return switch (dest) {
            case QUARRY, KIN -> {
                LivingEntity e = Seek.nearest(player, dest == Sense.KIN, dest == Sense.KIN ? Sense.KIN_REACH : Sense.SEEK_REACH);
                yield e == null ? null : e.blockPosition();
            }
            case PROSPECT -> {
                List<Seek.Vein> v = Seek.veins(player.serverLevel(), player.blockPosition(), Sense.ORE_REACH, 1);
                yield v.isEmpty() ? null : v.get(0).pos();
            }
            case CACHE -> {
                List<BlockPos> c = Seek.caches(player.serverLevel(), player.blockPosition(), Sense.SEEK_REACH, 1);
                yield c.isEmpty() ? null : c.get(0);
            }
            case GRAVE -> Seek.grave(player);
            case HEARTH -> Seek.home(player);
            case FARSIGHT -> null;
        };
    }

    /** Sneak-cast with a waymark relic: drive the stake where you're looking (or where you stand). */
    public static void mark(ServerPlayer player) {
        HitResult hit = player.pick(SurveyRules.WAYMARK_REACH, 1f, false);
        BlockPos at = hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK
                ? b.getBlockPos().relative(b.getDirection()) : player.blockPosition();
        setWaymark(player, at);
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/waymark");
    }

    public static void setWaymark(ServerPlayer player, BlockPos at) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", at.getX());
        tag.putInt("y", at.getY());
        tag.putInt("z", at.getZ());
        tag.putString("dim", player.level().dimension().location().toString());
        player.getPersistentData().put(WAYMARK, tag);
        sync(player);
        player.level().playSound(null, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, SoundEvents.WOOD_HIT, SoundSource.PLAYERS, 1.0f, 0.7f);
        player.displayClientMessage(Component.translatable("message.relicforge.waymark.set", at.getX(), at.getY(), at.getZ())
                .withStyle(ChatFormatting.GOLD), true);
    }

    public static void clearWaymark(ServerPlayer player) {
        player.getPersistentData().remove(WAYMARK);
        sync(player);
    }

    /** This player's waymark, if they set one in the dimension they're in now. */
    public static BlockPos waymark(ServerPlayer player) {
        if (!player.getPersistentData().contains(WAYMARK)) return null;
        CompoundTag t = player.getPersistentData().getCompound(WAYMARK);
        if (!t.getString("dim").equals(player.level().dimension().location().toString())) return null;
        return new BlockPos(t.getInt("x"), t.getInt("y"), t.getInt("z"));
    }

    /** Tells the player's client where their stake stands (nothing if it's in another dimension), and where home is (rf386). */
    public static void sync(ServerPlayer player) {
        sync(player, Seek.home(player));
    }

    private static void sync(ServerPlayer player, BlockPos home) {
        BlockPos at = waymark(player);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                (at == null ? WaymarkPacket.NONE : new WaymarkPacket(true, at.getX(), at.getY(), at.getZ())).withHome(home));
    }

    /** rf386: a new bed (or a cleared one) moves the minimap's hearth pin. The event comes before the spawn is set. */
    @SubscribeEvent
    public static void onSetSpawn(PlayerSetSpawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        BlockPos home;
        if (event.getNewSpawn() != null && event.getSpawnLevel().equals(sp.level().dimension())) home = event.getNewSpawn();
        else if (event.getNewSpawn() == null && sp.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) home = sp.serverLevel().getSharedSpawnPos();
        else if (event.getNewSpawn() == null) home = null;
        else home = Seek.home(sp);
        sync(sp, home);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) sync(sp);
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) sync(sp);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) sync(sp);
    }

    /** {@code /waymark x y z} sets it by coordinates (anyone may), {@code /waymark clear} pulls it up. */
    @SubscribeEvent
    public static void onCommands(net.minecraftforge.event.RegisterCommandsEvent event) {
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("waymark")
                .then(net.minecraft.commands.Commands.literal("clear").executes(c -> {
                    clearWaymark(c.getSource().getPlayerOrException());
                    c.getSource().sendSuccess(() -> Component.translatable("message.relicforge.waymark.cleared"), false);
                    return 1;
                }))
                .then(net.minecraft.commands.Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                        .executes(c -> {
                            setWaymark(c.getSource().getPlayerOrException(),
                                    net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "pos"));
                            return 1;
                        })));
    }

    /** The waymark outlives death. */
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag old = event.getOriginal().getPersistentData();
        if (old.contains(WAYMARK)) event.getEntity().getPersistentData().put(WAYMARK, old.getCompound(WAYMARK).copy());
    }
}
