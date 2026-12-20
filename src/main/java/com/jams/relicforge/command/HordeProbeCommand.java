package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.horde.CityField;
import com.jams.relicforge.core.horde.FarFigures;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.entity.BloomedProxy;
import com.jams.relicforge.horde.HordeService;
import com.jams.relicforge.horde.StreetHeight;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code /relicforge horde probe} (R1): what the crosshair is on, out to 128 blocks: a crowd body (id, node, height), a
 * far figure (its cell, count, spot height, the heightmap and street heights there), or a hit proxy / Bloomed entity.
 * For telling apart in a playtest what kind of body hangs where (Jams 2026-12-19: frozen bodies at Y300). Op only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HordeProbeCommand {
    private HordeProbeCommand() {}

    static final double REACH = 128;

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("horde").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("probe").executes(HordeProbeCommand::probe))));
    }

    private static int probe(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        HordeService.Instance in = HordeService.get(level);
        long[] figure = {Long.MIN_VALUE, -1};
        List<String> out = lines(level, in, p.getEyePosition(), p.getLookAngle(), p, figure);
        for (String s : out) c.getSource().sendSuccess(() -> Component.literal(s), false);
        // R7: the client prints the light it drew that figure with beside its own level's reading.
        if (figure[1] >= 0)
            com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p),
                    new com.jams.relicforge.network.FarProbePacket(figure[0], (int) figure[1]));
        return out.size();
    }

    /** The probe's lines for a ray from {@code eye} along {@code look} (public for the GameTest). */
    public static List<String> lines(ServerLevel level, HordeService.Instance in, Vec3 eye, Vec3 look, Entity from) {
        return lines(level, in, eye, look, from, null);
    }

    /** As above; {@code figure}, if given, gets the far figure found: {cell key, index} (index -1: none). */
    public static List<String> lines(ServerLevel level, HordeService.Instance in, Vec3 eye, Vec3 look, Entity from, long[] figure) {
        List<String> out = new ArrayList<>();
        Vec3 dir = look.normalize();
        Vec3 end = eye.add(dir.scale(REACH));
        // Entities: hit proxies and Bloomed.
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, from, eye, end, from == null
                        ? new net.minecraft.world.phys.AABB(eye, end).inflate(1) : from.getBoundingBox().expandTowards(dir.scale(REACH)).inflate(1),
                e -> e instanceof BloomedProxy || e instanceof BloomedFacsimile);
        if (eh != null) {
            Entity e = eh.getEntity();
            String kind = e instanceof BloomedProxy ? "hit proxy" : e.getTags().contains(HordeService.TAG) ? "Bloomed (crowd elite)" : "Bloomed entity";
            out.add(String.format("%s #%d at %.2f %.2f %.2f, %.1f blocks", kind, e.getId(), e.getX(), e.getY(), e.getZ(), e.distanceTo(from == null ? e : from)));
        }
        if (in == null) {
            out.add("No horde running in this dimension.");
            return out;
        }
        Horde h = in.director.horde;
        double[] at = new double[3];
        int id = h.raycast(eye.x, eye.y, eye.z, dir.x, dir.y, dir.z, REACH, at);
        if (id >= 0) {
            int i = h.index(id);
            boolean ok = h.valid(i);
            int node = h.node(i);
            var nav = in.director.nav;
            String n = !ok || node < 0 ? "no node" : String.format("node %d,%d,%d (feet %.3f)", nav.x(node), nav.y(node), nav.z(node), nav.footY(node));
            out.add(String.format("Crowd body #%d at %.2f %.3f %.2f, state %d, %s", id, h.x(i), h.y(i), h.z(i), h.state(i), n));
        }
        // Far figures: the nearest figure to the ray in the cells it crosses.
        CityField f = in.director.city;
        boolean night = in.director.nightNow();
        long time = in.director.figureClock();
        it.unimi.dsi.fastutil.longs.LongOpenHashSet seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        double best = 1.5;
        String fig = null;
        for (double t = 0; t <= REACH; t += 2) {
            Vec3 q = eye.add(dir.scale(t));
            long k = CityField.keyAt(q.x, q.z);
            if (!seen.add(k) || f.count(k) <= 0) continue;
            int[] spots = in.director.figureSpots(k);
            int shown = FarFigures.shown(f.count(k), night);
            for (int j = 0; j < shown; j++) {
                double[] pl = FarFigures.place(k, j, spots, night, time);
                if (pl == null) break;
                Vec3 mid = new Vec3(pl[0], pl[1] + 1, pl[2]);
                double along = mid.subtract(eye).dot(dir);
                if (along < 0 || along > REACH) continue;
                double d = mid.distanceTo(eye.add(dir.scale(along)));
                if (d < best) {
                    best = d;
                    int bx = (int) Math.floor(pl[0]), bz = (int) Math.floor(pl[2]);
                    int hm = level.hasChunk(bx >> 4, bz >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) : Integer.MIN_VALUE;
                    // As the spots read it: under a roof, the street below it (the figure's own height + 1 caps the scan).
                    int street = StreetHeight.at(level, bx, bz, in.terrainMinY(), in.terrainMaxY(), (int) pl[1] + 1);
                    fig = String.format("Far figure %d of cell %d,%d (count %d, %d shown%s) at %.1f %d %.1f; heightmap %s, street %s, nav band %d..%d",
                            j, CityField.cellX(k), CityField.cellZ(k), f.count(k), shown, night ? ", night" : "", pl[0], (int) pl[1], pl[2],
                            hm == Integer.MIN_VALUE ? "unloaded" : Integer.toString(hm),
                            street == FarFigures.NO_STAND ? "none" : street == FarFigures.UNLOADED ? "unloaded" : Integer.toString(street),
                            in.terrainMinY(), in.terrainMaxY())
                            + String.format("\n  server light at chest %d %d %d: block %d sky %d (sky darken %d)", bx, (int) pl[1] + 1, bz,
                            level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, new net.minecraft.core.BlockPos(bx, (int) pl[1] + 1, bz)),
                            level.getBrightness(net.minecraft.world.level.LightLayer.SKY, new net.minecraft.core.BlockPos(bx, (int) pl[1] + 1, bz)),
                            level.getSkyDarken())
                            + "\n  " + in.director.figureWhy(k);
                    if (figure != null) { figure[0] = k; figure[1] = j; }
                }
            }
        }
        if (fig != null) for (String l : fig.split("\n")) out.add(l);
        if (out.isEmpty()) out.add("Nothing of the horde on that line within " + (int) REACH + " blocks.");
        return out;
    }
}
