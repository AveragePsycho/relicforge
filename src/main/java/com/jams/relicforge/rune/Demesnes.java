package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.Estates;
import com.jams.relicforge.core.rune.works.GateMouth;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksPanel;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Demesne (grand works step 6, rf412; design automation/grand-runeworks-design.md 2.8, Jams G4A, G10A): a Deed Hall,
 * a Resonant doorway frame like a Gatehouse's with a Lattice Ingot framed on its keystone, opens onto its carver's own
 * estate in the demesne dimension. The estate starts as one chunk of land (the Hall's wake pays for it) and grows a
 * chunk at a time round its middle, each paid for out of the Mana the Hall takes in ({@link GrandRules#demesneChunk}),
 * up to the size set on its page. Its land is one of {@link Estates.Land}, chosen by the Hall's focus relic when the
 * estate is first claimed; regrowing it (as the focus now calls for) clears everything built there and costs
 * {@link GrandRules#DEMESNE_REGROW}. Its page also fixes the estate's time of day and weather, as its visitors see
 * them. Its carver and their allies walk through; a rift by the estate's landing takes them back out. Past the grown
 * land a mist turns walkers back. One estate per player, however many Halls open onto it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Demesnes {
    private Demesnes() {}

    static {
        DimensionTravel.register(ModDimensions.DEMESNE, Demesnes::rescue);
    }

    /** Makes sure the demesne's keeper is registered (class loading does it). */
    public static void init() {}

    /** Works setting: the game time a regrow was first pressed (pressed again soon after, it's asked for). */
    static final String ARMED = "regrow_armed";
    /** Works setting: the time and weather this Hall last set on its estate. */
    static final String SKY = "demesne_sky";
    /** Ticks a first press of Regrow waits for the second. */
    static final int CONFIRM = 200;
    /** Columns of land grown a tick. */
    static final int COLUMNS = 32;
    /** Ticks someone just through a door or rift waits before another takes them. */
    static final int REST = 40;

    /** An open Deed Hall: its opening, whose estate, and the game time (of its level) it holds until. */
    private record Door(ResourceKey<Level> dim, GateMouth mouth, UUID owner, long until) {}

    private static final Map<String, Door> DOORS = new HashMap<>();
    private static final Map<UUID, Long> RESTING = new HashMap<>();
    private static long ticks;

    /** The chunk being grown: whose estate, which chunk of its spiral, and how many of its columns are done. */
    private static final class Job {
        final UUID owner;
        final int chunk;
        int column;

        Job(UUID owner, int chunk) {
            this.owner = owner;
            this.chunk = chunk;
        }
    }

    private static Job job;

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        if (DimensionTravel.ours(c.level.dimension())) {
            m.status = "works.relicforge.status.demesne_here";
            idle(c, n);
            return;
        }
        if (!core(c.level, n.pos)) {
            m.status = "works.relicforge.status.demesne_core";
            idle(c, n);
            return;
        }
        MinecraftServer server = c.level.getServer();
        DemesneData data = DemesneData.get(server);
        DemesneData.Estate e = data.of(n.ins.owner);
        if (e == null) {
            // Its wake paid for the first chunk.
            e = data.claim(n.ins.owner, server.overworld().getSeed());
            e.land = Estates.Land.of(focusElements(n.ins));
        }
        // Its sky is the estate's: a Hall sets it only when its own page changes it, so two Halls don't fight over it.
        String time = GrandRules.demesneSky(n.ins.settings.get(WorksPanel.DEMESNE_TIME), GrandRules.DEMESNE_TIMES);
        String weather = GrandRules.demesneSky(n.ins.settings.get(WorksPanel.DEMESNE_WEATHER), GrandRules.DEMESNE_WEATHERS);
        String sky = time + "|" + weather;
        // P4: a first Regrow press not followed up in time goes back to the plain button.
        if (n.ins.settings.containsKey(WorksPanel.DEMESNE_ARMED_TO)) {
            long armed = 0;
            try {
                armed = Long.parseLong(n.ins.settings.getOrDefault(ARMED, "0"));
            } catch (NumberFormatException ex) {
                armed = 0;
            }
            long now = server.overworld().getGameTime();
            if (armed == 0 || now - armed > CONFIRM || now < armed) {
                n.ins.settings.remove(ARMED);
                n.ins.settings.remove(WorksPanel.DEMESNE_ARMED_TO);
                c.data.setDirty();
            }
        }
        if (!sky.equals(n.ins.settings.get(SKY))) {
            n.ins.settings.put(SKY, sky);
            e.time = time;
            e.weather = weather;
            c.data.setDirty();
        }
        int target = WorksPanel.demesneSize(n.ins.settings.get(WorksPanel.DEMESNE_SIZE));
        // While it has growing (or a regrowing) to pay for, every drop of Mana it takes goes into the estate.
        if (e.regrow != null || e.chunks < target) {
            double before = n.ins.charge;
            e.fund += n.ins.charge;
            n.ins.charge = 0;
            WorksRuntime.syncCharge(c, n, before);
        }
        if (e.regrow != null) {
            if (e.fund >= GrandRules.DEMESNE_REGROW) {
                e.fund -= GrandRules.DEMESNE_REGROW;
                regrow(server, e);
            }
        } else {
            while (e.chunks < Math.min(target, Estates.MOST) && e.fund >= GrandRules.demesneChunk(e.chunks + 1)) {
                e.fund -= GrandRules.demesneChunk(e.chunks + 1);
                e.chunks++;
            }
        }
        data.setDirty();
        if (e.built < 1) {
            m.status = "works.relicforge.status.demesne_first";
            idle(c, n);
            return;
        }
        GateMouth mouth = GateMouth.of(m.shape, n.face.side());
        if (mouth == null) return;
        DOORS.put(key(c.level, n), new Door(c.level.dimension(), mouth, n.ins.owner, c.now + 2L * com.jams.relicforge.core.rune.works.WorksRules.CYCLE_TICKS));
        m.status = e.regrow != null ? "works.relicforge.status.demesne_saving"
                : e.built < e.chunks ? "works.relicforge.status.demesne_growing" : "works.relicforge.status.demesne_open";
    }

    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        DOORS.remove(key(c.level, n));
    }

    private static String key(ServerLevel level, WorksRuntime.Node n) {
        return level.dimension().location() + "|" + n.pos.asLong() + "|" + n.dir.get3DDataValue();
    }

    /** Whether a Lattice Ingot is framed on its keystone block. */
    static boolean core(ServerLevel level, BlockPos key) {
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(key).inflate(1))) {
            if (f.getPos().relative(f.getDirection().getOpposite()).equals(key) && f.getItem().is(ModItems.LATTICE_INGOT.get())) return true;
        }
        return false;
    }

    private static List<String> focusElements(Inscription ins) {
        RelicGenome g = ins.focusGenome();
        return g == null ? List.of() : g.elements();
    }

    /** Its land starts again as the regrowing asked: every grown chunk cleared and grown afresh, the middle first. */
    private static void regrow(MinecraftServer server, DemesneData.Estate e) {
        e.land = e.regrow;
        e.regrow = null;
        e.built = 0;
        e.clearing = true;
        if (job != null && job.owner.equals(e.owner)) job = null;
    }

    static boolean isDemesne(Inscription ins) {
        return ins != null && ins.worksRole() == Works.Role.MODULE && Works.module(ins.compiled().program()) == ModuleKind.DEMESNE;
    }

    // --- its page ------------------------------------------------------------------------------------------

    /** Regrow, from its page: the first press warns, a second soon after asks for it (paid as Mana comes in). */
    static void action(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, Inscription ins, String widget) {
        if (!isDemesne(ins) || !WorksPanel.DEMESNE_REGROW.equals(widget)) return;
        ModuleState m = ins.module;
        DemesneData data = DemesneData.get(level.getServer());
        DemesneData.Estate e = data.of(ins.owner);
        if (m == null || m.shape == null || !m.shape.ok() || !m.awake || e == null || !GrandWorks.enabled(ModuleKind.DEMESNE)) {
            Gatehouses.tell(player, "message.relicforge.demesne.not_ready");
            return;
        }
        long now = level.getGameTime(), armed;
        try {
            armed = Long.parseLong(ins.settings.getOrDefault(ARMED, "0"));
        } catch (NumberFormatException ex) {
            armed = 0;
        }
        Estates.Land to = Estates.Land.of(focusElements(ins));
        if (armed == 0 || now - armed > CONFIRM || now < armed) {
            // P4: the button itself turns red and asks (WorksPanel), with a warning note; no chat line.
            ins.settings.put(ARMED, Long.toString(now));
            ins.settings.put(WorksPanel.DEMESNE_ARMED_TO, to.id);
            InscriptionData.get(level).setDirty();
            com.jams.relicforge.juice.Juice.sound(player, "warn", 0.8f, 0.8f);
            return;
        }
        ins.settings.remove(ARMED);
        ins.settings.remove(WorksPanel.DEMESNE_ARMED_TO);
        InscriptionData.get(level).setDirty();
        e.regrow = to;
        data.setDirty();
        Gatehouses.tell(player, "message.relicforge.demesne.regrow_asked", (double) Math.round(GrandRules.DEMESNE_REGROW));
        level.playSound(null, pos, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1f, 0.6f);
    }

    static void notes(ServerLevel level, BlockPos pos, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.demesne_core"));
        DemesneData.Estate e = DemesneData.get(level.getServer()).of(ins.owner);
        if (e == null) {
            notes.add(Txt.of("works.relicforge.note.demesne_none"));
            return;
        }
        notes.add(Txt.of("works.relicforge.note.demesne_land", Txt.of("biome.relicforge.demesne_" + e.land.id)));
        notes.add(Txt.of("works.relicforge.note.demesne_size", (double) e.built, (double) e.chunks,
                (double) WorksPanel.demesneSize(ins.settings.get(WorksPanel.DEMESNE_SIZE))));
        if (e.regrow != null) {
            notes.add(Txt.of("works.relicforge.note.demesne_regrowing", Txt.of("biome.relicforge.demesne_" + e.regrow.id),
                    (double) Math.round(Math.max(0, GrandRules.DEMESNE_REGROW - e.fund))));
        } else if (e.chunks < Estates.MOST) {
            notes.add(Txt.of("works.relicforge.note.demesne_next", (double) Math.round(GrandRules.demesneChunk(e.chunks + 1)), (double) Math.round(e.fund)));
        }
        Estates.Land focus = Estates.Land.of(focusElements(ins));
        if (focus != e.land && e.regrow == null) notes.add(Txt.of("works.relicforge.note.demesne_focus", Txt.of("biome.relicforge.demesne_" + focus.id)));
    }

    // --- the estate ----------------------------------------------------------------------------------------

    /** Its middle block column: {x, z}. */
    static int[] middle(DemesneData.Estate e) {
        int[] c = e.centre();
        return new int[] {c[0] * 16 + 8, c[1] * 16 + 8};
    }

    /** Where its visitors come in: on the ground (or whatever's been built there) at its middle, facing its rift. */
    static Vec3 landing(ServerLevel d, DemesneData.Estate e) {
        int[] mid = middle(e);
        d.getChunk(mid[0] >> 4, mid[1] >> 4);
        int y = d.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, mid[0], mid[1]);
        if (y <= Estates.FLOOR + 1) y = Estates.height(e.land, e.seed, mid[0], mid[1], mid[0], mid[1]) + 1;
        return new Vec3(mid[0] + 0.5, y, mid[1] + 0.5);
    }

    /** Its way out: a rift standing a few blocks north of its landing, {x, y, z} of its foot. */
    static int[] rift(DemesneData.Estate e) {
        int[] mid = middle(e);
        int x = mid[0], z = mid[1] - 5;
        int y = Estates.height(e.land, e.seed, x, z, mid[0], mid[1]) + 1;
        if (e.land == Estates.Land.SHALLOWS) y = Math.max(y, Estates.SEA + 1);
        return new int[] {x, y, z};
    }

    private static AABB riftBox(int[] r) {
        return new AABB(r[0] - 0.5, r[1], r[2] + 0.2, r[0] + 1.5, r[1] + 3, r[2] + 0.8);
    }

    /** The estate whose square {@code pos} lies in, or null. */
    static DemesneData.Estate estateAt(MinecraftServer server, BlockPos pos) {
        return DemesneData.get(server).at(Estates.indexAt(pos.getX() >> 4, pos.getZ() >> 4));
    }

    /**
     * Whether {@code e} may be in {@code owner}'s estate: the owner, their pets and thralls, and their allies (with the
     * owner away, those on the owner's team). Operators always.
     */
    public static boolean admits(MinecraftServer server, UUID owner, net.minecraft.world.entity.LivingEntity e) {
        return ally(server, owner, e) || e instanceof ServerPlayer p && p.hasPermissions(2);
    }

    /** {@code owner} themselves, their pets and thralls, and their allies (with the owner away, those on the owner's team). */
    public static boolean ally(MinecraftServer server, UUID owner, net.minecraft.world.entity.LivingEntity e) {
        ServerPlayer o = server.getPlayerList().getPlayer(owner);
        if (com.jams.relicforge.rite.WaygateService.friend(owner, o, e)) return true;
        if (o != null || e.getTeam() == null) return false;
        String name = server.getProfileCache() == null ? null
                : server.getProfileCache().get(owner).map(com.mojang.authlib.GameProfile::getName).orElse(null);
        return name != null && e.getTeam() == server.getScoreboard().getPlayersTeam(name);
    }

    /** Whether {@code e} may come out of a gate at {@code pos} in {@code level}: in the demesne, only into an estate that admits them. */
    public static boolean admitsAt(ServerLevel level, BlockPos pos, net.minecraft.world.entity.LivingEntity e) {
        if (!level.dimension().equals(ModDimensions.DEMESNE)) return true;
        DemesneData.Estate estate = estateAt(level.getServer(), pos);
        return estate != null && admits(level.getServer(), estate.owner, e);
    }

    /** Logging in or falling out inside the demesne: back to the landing of the estate they're in, else home. */
    private static Vec3 rescue(ServerPlayer player) {
        DemesneData.Estate e = estateAt(player.server, player.blockPosition());
        if (e == null || !admits(player.server, e.owner, player)) return null;
        return e.built < 1 && !e.clearing ? null : landing(player.serverLevel(), e);
    }

    // --- every tick ----------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        ticks++;
        if (!DOORS.isEmpty() && ticks % 2 == 0) doors(server);
        ServerLevel d = server.getLevel(ModDimensions.DEMESNE);
        if (d == null) return;
        grow(server, d);
        if (!d.players().isEmpty()) visitors(server, d);
        if (!RESTING.isEmpty()) RESTING.values().removeIf(until -> until < ticks);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        DOORS.clear();
        RESTING.clear();
        job = null;
    }

    /** Whoever may steps through an open Deed Hall into its estate. */
    private static void doors(MinecraftServer server) {
        Iterator<Door> it = DOORS.values().iterator();
        while (it.hasNext()) {
            Door door = it.next();
            ServerLevel level = server.getLevel(door.dim);
            if (level == null || door.until < level.getGameTime()) {
                it.remove();
                continue;
            }
            GateMouth in = door.mouth;
            double[] c = in.centre();
            BlockPos at = BlockPos.containing(c[0], c[1], c[2]);
            if (!level.isPositionEntityTicking(at)) continue;
            if (ticks % 10 == 0) draw(level, in);
            if (ticks % 80 == 0) level.playSound(null, at, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.6f, 1.3f);
            Side across = in.across();
            double hx = Math.abs(across.dx) * in.w() / 2.0 + Math.abs(in.normal().dx) * 0.5;
            double hz = Math.abs(across.dz) * in.w() / 2.0 + Math.abs(in.normal().dz) * 0.5;
            AABB box = new AABB(c[0] - hx, in.y0() - 0.5, c[2] - hz, c[0] + hx, in.y0() + in.h(), c[2] + hz);
            ServerPlayer owner = server.getPlayerList().getPlayer(door.owner);
            for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, box, p -> p.isAlive() && !p.isSpectator())) {
                if (RESTING.containsKey(p.getUUID()) || !in.inside(p.getX(), p.getY(), p.getZ())) continue;
                if (!com.jams.relicforge.rite.WaygateService.friend(door.owner, owner, p)) {
                    RESTING.put(p.getUUID(), ticks + REST);
                    p.displayClientMessage(Component.translatable("message.relicforge.demesne.barred"), true);
                    continue;
                }
                enter(server, level, in, p, door.owner);
            }
        }
    }

    /** Takes {@code p} through a Hall into {@code owner}'s estate; coming back out puts them in front of the Hall they used. */
    private static void enter(MinecraftServer server, ServerLevel from, GateMouth in, ServerPlayer p, UUID owner) {
        ServerLevel d = server.getLevel(ModDimensions.DEMESNE);
        DemesneData.Estate e = DemesneData.get(server).of(owner);
        if (d == null || e == null || e.built < 1) return;
        // Back out the side they came in from, facing away from the Hall.
        double side = in.depth(p.xo, p.zo) < 0 ? -1 : 1;
        double[] c = in.centre();
        Vec3 back = new Vec3(c[0] + in.normal().dx * side * (GateMouth.CLEAR + 0.5), in.y0(), c[2] + in.normal().dz * side * (GateMouth.CLEAR + 0.5));
        float away = (float) Math.toDegrees(Math.atan2(-in.normal().dx * side, in.normal().dz * side));
        Vec3 was = p.position();
        if (!DimensionTravel.send(p, ModDimensions.DEMESNE, landing(d, e), 180f)) return;
        DimensionTravel.setReturn(p, from.dimension(), back, away);
        RESTING.put(p.getUUID(), ticks + REST);
        from.playSound(null, was.x, was.y, was.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.2f);
        d.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.2f);
    }

    /** A Hall's opening shimmers. */
    private static void draw(ServerLevel level, GateMouth in) {
        Side across = in.across();
        for (int i = 0; i < 6 + in.w() * in.h(); i++) {
            double u = (level.random.nextDouble() - 0.5) * in.w();
            double y = in.y0() + level.random.nextDouble() * in.h();
            level.sendParticles(i % 5 == 0 ? ParticleTypes.END_ROD : ParticleTypes.PORTAL, in.cx() + across.dx * u, y, in.cz() + across.dz * u, 1, 0, 0, 0, 0.01);
        }
    }

    /** Players out in the demesne: their sky, the mist at the edge of the grown land, and the rift home. */
    private static void visitors(MinecraftServer server, ServerLevel d) {
        DemesneData data = DemesneData.get(server);
        java.util.Set<DemesneData.Estate> drawn = new java.util.HashSet<>();
        for (ServerPlayer p : List.copyOf(d.players())) {
            DemesneData.Estate e = data.at(Estates.indexAt(p.blockPosition().getX() >> 4, p.blockPosition().getZ() >> 4));
            if (e == null || !admits(server, e.owner, p)) {
                if (ticks % 20 == 0 && !p.isSpectator()) {
                    if (e != null) p.displayClientMessage(Component.translatable("message.relicforge.demesne.barred"), true);
                    DimensionTravel.returnHome(p);
                }
                continue;
            }
            // Regrowing, its land is gone for a moment: they're set on the new landing once its middle is back.
            if (e.built < 1) {
                if (!e.clearing && ticks % 20 == 0 && !p.isSpectator()) DimensionTravel.returnHome(p);
                continue;
            }
            sky(d, p, e);
            if (p.isSpectator()) continue;
            if (ticks % 5 == 0) edge(d, p, e);
            int[] r = rift(e);
            if (ticks % 10 == 0 && drawn.add(e)) drawRift(d, r);
            if (!RESTING.containsKey(p.getUUID()) && p.getBoundingBox().intersects(riftBox(r))) {
                RESTING.put(p.getUUID(), ticks + REST);
                d.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 0.9f);
                DimensionTravel.returnHome(p);
            }
        }
    }

    /** The estate's own time and weather, sent over the world's each tick (the server's own stay the world's). */
    private static void sky(ServerLevel d, ServerPlayer p, DemesneData.Estate e) {
        long day = GrandRules.demesneDayTime(e.time);
        if (day >= 0) p.connection.send(new ClientboundSetTimePacket(d.getGameTime(), day, false));
        float rain, thunder;
        switch (e.weather) {
            case "clear" -> {
                rain = 0;
                thunder = 0;
            }
            case "rain" -> {
                rain = 1;
                thunder = 0;
            }
            case "storm" -> {
                rain = 1;
                thunder = 1;
            }
            default -> {
                // Following the world: put it right now and then, in case it was fixed a moment ago.
                if (ticks % 20 != 0) return;
                rain = d.getRainLevel(1f);
                thunder = d.getThunderLevel(1f);
            }
        }
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, rain));
        p.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, thunder));
    }

    /** Past the grown land the mist turns them back toward the landing; far past it, it sets them down there. */
    private static void edge(ServerLevel d, ServerPlayer p, DemesneData.Estate e) {
        int[] c = e.centre();
        int dx = (p.blockPosition().getX() >> 4) - c[0], dz = (p.blockPosition().getZ() >> 4) - c[1];
        if (Estates.grown(e.built, dx, dz)) return;
        Vec3 home = landing(d, e);
        int[] last = Estates.spiral(e.built - 1);
        int ring = Math.max(Math.abs(last[0]), Math.abs(last[1]));
        if (Math.max(Math.abs(dx), Math.abs(dz)) > ring + 2) {
            p.teleportTo(d, home.x, home.y, home.z, p.getYRot(), p.getXRot());
            p.fallDistance = 0;
            return;
        }
        Vec3 to = new Vec3(home.x - p.getX(), 0, home.z - p.getZ()).normalize().scale(0.7);
        p.setDeltaMovement(to.x, Math.max(p.getDeltaMovement().y, 0.25), to.z);
        p.fallDistance = 0;
        p.connection.send(new ClientboundSetEntityMotionPacket(p));
        d.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 1, p.getZ(), 12, 0.8, 0.8, 0.8, 0.02);
        if (ticks % 40 == 0) p.displayClientMessage(Component.translatable("message.relicforge.demesne.mist"), true);
    }

    private static void drawRift(ServerLevel d, int[] r) {
        for (int i = 0; i < 10; i++) {
            d.sendParticles(i % 4 == 0 ? ParticleTypes.END_ROD : ParticleTypes.REVERSE_PORTAL,
                    r[0] - 0.5 + d.random.nextDouble() * 2, r[1] + d.random.nextDouble() * 3, r[2] + 0.5, 1, 0, 0, 0, 0.01);
        }
    }

    // --- growing the land ----------------------------------------------------------------------------------

    /** Grows the next waiting chunk of any estate, {@link #COLUMNS} columns a tick. */
    private static void grow(MinecraftServer server, ServerLevel d) {
        DemesneData data = DemesneData.get(server);
        if (job == null) {
            // A regrowing estate's land goes first: its visitors are waiting on it.
            for (DemesneData.Estate e : data.all()) {
                if (e.built < e.chunks && (job == null || e.clearing && e.built == 0)) job = new Job(e.owner, e.built);
            }
            if (job == null) return;
        }
        DemesneData.Estate e = data.of(job.owner);
        if (e == null || e.built != job.chunk) {
            job = null;
            return;
        }
        int[] c = e.centre(), o = Estates.spiral(job.chunk), mid = middle(e);
        int cx = c[0] + o[0], cz = c[1] + o[1];
        LevelChunk chunk = d.getChunk(cx, cz);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = 0; k < COLUMNS && job.column < 256; k++, job.column++) {
            column(d, e, cx * 16 + (job.column & 15), cz * 16 + (job.column >> 4), mid, at);
        }
        if (job.column < 256) return;
        decorate(d, e, cx, cz, mid);
        biome(d, e, chunk);
        e.built++;
        boolean first = job.chunk == 0 && e.clearing;
        if (e.built >= e.chunks) e.clearing = false;
        data.setDirty();
        job = null;
        // Regrown under them: whoever is in the estate stands on its new landing.
        if (first) {
            Vec3 home = landing(d, e);
            for (ServerPlayer p : List.copyOf(d.players())) {
                if (estateAt(server, p.blockPosition()) == e) p.teleportTo(d, home.x, home.y, home.z, p.getYRot(), p.getXRot());
            }
        }
    }

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** One column of land: bedrock, stone, the land's own under-layer and top, and (regrowing) clear air above. */
    private static void column(ServerLevel d, DemesneData.Estate e, int x, int z, int[] mid, BlockPos.MutableBlockPos at) {
        Estates.Land land = e.land;
        int h = Estates.height(land, e.seed, x, z, mid[0], mid[1]);
        double roll = Estates.hash(e.seed + 7, x, z);
        for (int y = Estates.FLOOR; y <= h; y++) {
            BlockState s;
            if (y == Estates.FLOOR) s = Blocks.BEDROCK.defaultBlockState();
            else if (y == h) s = top(land, h, roll);
            else if (y > h - 4) s = under(land, h);
            else if (land == Estates.Land.BASALT) s = Blocks.BLACKSTONE.defaultBlockState();
            else s = y < 8 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.STONE.defaultBlockState();
            put(d, at.set(x, y, z), s);
        }
        int above = h + 1;
        if (land == Estates.Land.SHALLOWS) {
            for (; above <= Estates.SEA; above++) put(d, at.set(x, above, z), Blocks.WATER.defaultBlockState());
        } else if (land == Estates.Land.TUNDRA && d.getBlockState(at.set(x, h, z)).is(Blocks.GRASS_BLOCK)) {
            put(d, at.set(x, above++, z), Blocks.SNOW.defaultBlockState());
        }
        if (!e.clearing) return;
        for (int y = above; y <= Estates.TOP; y++) {
            if (!d.getBlockState(at.set(x, y, z)).isAir()) put(d, at, Blocks.AIR.defaultBlockState());
        }
    }

    private static void put(ServerLevel d, BlockPos at, BlockState s) {
        if (d.getBlockState(at) != s) d.setBlock(at, s, FLAGS);
    }

    private static BlockState top(Estates.Land land, int h, double roll) {
        return switch (land) {
            case MEADOW, FOREST -> Blocks.GRASS_BLOCK.defaultBlockState();
            case HILLS -> h >= 76 ? Blocks.STONE.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
            case TUNDRA -> roll < 0.05 ? Blocks.PACKED_ICE.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState().setValue(SnowyDirtBlock.SNOWY, true);
            case BASALT -> roll < 0.06 ? Blocks.MAGMA_BLOCK.defaultBlockState() : roll < 0.55 ? Blocks.BASALT.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState();
            case SHALLOWS -> h >= Estates.SEA + 2 ? Blocks.GRASS_BLOCK.defaultBlockState()
                    : roll < 0.12 ? Blocks.GRAVEL.defaultBlockState() : roll < 0.18 ? Blocks.CLAY.defaultBlockState() : Blocks.SAND.defaultBlockState();
        };
    }

    private static BlockState under(Estates.Land land, int h) {
        return switch (land) {
            case MEADOW, FOREST, TUNDRA -> Blocks.DIRT.defaultBlockState();
            case HILLS -> h >= 76 ? Blocks.STONE.defaultBlockState() : Blocks.DIRT.defaultBlockState();
            case BASALT -> Blocks.BASALT.defaultBlockState();
            case SHALLOWS -> h >= Estates.SEA + 2 ? Blocks.DIRT.defaultBlockState() : Blocks.SAND.defaultBlockState();
        };
    }

    /** Trees, grass and flowers, sea grass or basalt pillars on a newly grown chunk, the same each time it's grown. */
    private static void decorate(ServerLevel d, DemesneData.Estate e, int cx, int cz, int[] mid) {
        RandomSource rnd = RandomSource.create(e.seed ^ (cx * 341873128712L + cz * 132897987541L));
        switch (e.land) {
            case FOREST -> {
                for (int i = 0; i < 7; i++) {
                    float r = rnd.nextFloat();
                    tree(d, e, rnd, cx, cz, mid, r < 0.25f ? "birch" : r < 0.35f ? "fancy_oak" : "oak");
                }
                plants(d, e, rnd, cx, cz, mid, 10);
            }
            case MEADOW -> {
                if (rnd.nextFloat() < 0.3f) tree(d, e, rnd, cx, cz, mid, "oak");
                plants(d, e, rnd, cx, cz, mid, 24);
            }
            case HILLS -> {
                for (int i = 0; i < 2; i++) if (rnd.nextFloat() < 0.6f) tree(d, e, rnd, cx, cz, mid, "oak");
                plants(d, e, rnd, cx, cz, mid, 12);
            }
            case TUNDRA -> {
                for (int i = 0; i < 2; i++) if (rnd.nextFloat() < 0.5f) tree(d, e, rnd, cx, cz, mid, "spruce");
            }
            case SHALLOWS -> {
                if (rnd.nextFloat() < 0.4f) tree(d, e, rnd, cx, cz, mid, "oak");
                plants(d, e, rnd, cx, cz, mid, 6);
                for (int i = 0; i < 12; i++) {
                    int x = cx * 16 + rnd.nextInt(16), z = cz * 16 + rnd.nextInt(16);
                    int h = Estates.height(e.land, e.seed, x, z, mid[0], mid[1]);
                    if (h < Estates.SEA - 1) put(d, new BlockPos(x, h + 1, z), Blocks.SEAGRASS.defaultBlockState());
                }
            }
            case BASALT -> {
                for (int i = 0; i < 2; i++) {
                    int x = cx * 16 + 2 + rnd.nextInt(12), z = cz * 16 + 2 + rnd.nextInt(12);
                    int h = Estates.height(e.land, e.seed, x, z, mid[0], mid[1]);
                    int tall = 2 + rnd.nextInt(5);
                    for (int y = 1; y <= tall; y++) put(d, new BlockPos(x, h + y, z), Blocks.BASALT.defaultBlockState());
                }
            }
        }
    }

    /** A vanilla tree of {@code kind} on open grass somewhere in the chunk (not the landing or the rift). */
    private static void tree(ServerLevel d, DemesneData.Estate e, RandomSource rnd, int cx, int cz, int[] mid, String kind) {
        int x = cx * 16 + 2 + rnd.nextInt(12), z = cz * 16 + 2 + rnd.nextInt(12);
        if (Math.abs(x - mid[0]) <= 3 && z >= mid[1] - 7 && z <= mid[1] + 3) return;
        int h = Estates.height(e.land, e.seed, x, z, mid[0], mid[1]);
        BlockPos at = new BlockPos(x, h + 1, z);
        BlockState ground = d.getBlockState(at.below());
        if (!ground.is(Blocks.GRASS_BLOCK) || !d.getBlockState(at).isAir() && !d.getBlockState(at).is(Blocks.SNOW)) return;
        d.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)
                .getHolder(ResourceKey.create(Registries.CONFIGURED_FEATURE, new ResourceLocation(kind)))
                .ifPresent(f -> {
                    ConfiguredFeature<?, ?> feature = f.value();
                    feature.place(d, d.getChunkSource().getGenerator(), rnd, at);
                });
    }

    /** Grass and flowers on open grass. */
    private static void plants(ServerLevel d, DemesneData.Estate e, RandomSource rnd, int cx, int cz, int[] mid, int n) {
        Block[] kinds = {Blocks.GRASS, Blocks.GRASS, Blocks.GRASS, Blocks.DANDELION, Blocks.POPPY, Blocks.CORNFLOWER, Blocks.OXEYE_DAISY};
        for (int i = 0; i < n; i++) {
            int x = cx * 16 + rnd.nextInt(16), z = cz * 16 + rnd.nextInt(16);
            int h = Estates.height(e.land, e.seed, x, z, mid[0], mid[1]);
            BlockPos at = new BlockPos(x, h + 1, z);
            if (d.getBlockState(at.below()).is(Blocks.GRASS_BLOCK) && d.getBlockState(at).isAir()) put(d, at, kinds[rnd.nextInt(kinds.length)].defaultBlockState());
        }
    }

    /** The chunk takes its land's biome, and whoever can see it is told. */
    private static void biome(ServerLevel d, DemesneData.Estate e, LevelChunk chunk) {
        Holder<Biome> b = d.registryAccess().registryOrThrow(Registries.BIOME)
                .getHolder(ResourceKey.create(Registries.BIOME, RelicForge.id("demesne_" + e.land.id))).orElse(null);
        if (b == null) return;
        chunk.fillBiomesFromNoise((x, y, z, sampler) -> b, d.getChunkSource().randomState().sampler());
        chunk.setUnsaved(true);
        ClientboundChunksBiomesPacket packet = ClientboundChunksBiomesPacket.forChunks(List.of(chunk));
        for (ServerPlayer p : d.getChunkSource().chunkMap.getPlayers(chunk.getPos(), false)) p.connection.send(packet);
    }
}
