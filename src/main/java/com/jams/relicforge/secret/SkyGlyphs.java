package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.Carrier;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SkyGlyphsPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The carriers pass (rf654), a Fact's SKY clue: one of the overworld's sky screens that, at one hour of the day, drops
 * its picture and shows a line of House Script, flickering. Each line has its own place on the dome (a bearing and a
 * height, the same all season). Whoever looks straight at it while it shows, under open sky, has read it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SkyGlyphs {
    private SkyGlyphs() {}

    /** How close to looking straight at a line counts (cosine). */
    static final double LOOK = 0.985;

    static List<SkyGlyphsPacket.Line> lines(MinecraftServer server, List<SecretWeb.Clue> out) {
        List<SkyGlyphsPacket.Line> lines = new ArrayList<>();
        SecretWeb w = WorldSecrets.web(server);
        int roll = WorldSecrets.of(server).roll();
        for (SecretWeb.Clue c : Carriers.on(server, Carrier.SKY)) {
            int[] glyphs = Clues.loud(server, c.id()) ? com.jams.relicforge.core.secret.Reactions.plain(w, c) : w.glyphs(c);
            float yaw = Math.floorMod(roll * 61 + c.id() * 137, 360);
            float elevation = 30 + Math.floorMod(roll * 7 + c.id() * 29, 35);
            lines.add(new SkyGlyphsPacket.Line(glyphs, SealRules.clueHour(w, c), yaw, elevation));
            if (out != null) out.add(c);
        }
        return lines;
    }

    /** The sky's lines to one player (or everyone). */
    public static void send(MinecraftServer server, @Nullable ServerPlayer to) {
        // With the secrets off there are no lines, but the House clocks on the walls still want the building's time.
        SkyGlyphsPacket msg = new SkyGlyphsPacket(WorldSecrets.off(server) ? List.of() : lines(server, null), WorldSecrets.houseOffset(server));
        if (to != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), msg);
        else ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), msg);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) send(p.server, p);
    }

    /** Which way a line on the dome lies from anywhere under it (the sky is far). */
    public static Vec3 dir(float yaw, float elevation) {
        double y = Math.toRadians(yaw), e = Math.toRadians(elevation);
        return new Vec3(-Math.sin(y) * Math.cos(e), Math.sin(e), Math.cos(y) * Math.cos(e));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 20 != 7) return;
        MinecraftServer server = event.getServer();
        if (WorldSecrets.off(server)) return;
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (!p.isSpectator() && p.level().dimension() == Level.OVERWORLD && p.getXRot() < -15) out.add(p);
        if (out.isEmpty()) return;
        List<SecretWeb.Clue> clues = new ArrayList<>();
        List<SkyGlyphsPacket.Line> lines = lines(server, clues);
        long dayTime = WorldSecrets.houseTime(server);
        for (int i = 0; i < lines.size(); i++) {
            SkyGlyphsPacket.Line l = lines.get(i);
            if (!com.jams.relicforge.core.secret.SkyRules.showing(com.jams.relicforge.core.secret.SkyRules.seed(l.yaw(), l.elevation()), l.hour(), dayTime)) continue;
            Vec3 d = dir(l.yaw(), l.elevation());
            for (ServerPlayer p : out) {
                if (p.getLookAngle().dot(d) < LOOK || !p.level().canSeeSky(BlockPos.containing(p.getEyePosition()))) continue;
                Casebook.witnessClue(p, clues.get(i).id(), l.glyphs());
            }
        }
    }
}
