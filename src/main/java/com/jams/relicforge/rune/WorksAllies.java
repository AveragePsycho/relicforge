package com.jams.relicforge.rune;

import com.jams.relicforge.party.Crews;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.scores.Team;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Who counts as on a works' carver's side, the one answer every work asks (audit 2026-10-25 P2): the carver, their pets,
 * thralls, summons and dominated creatures, their Crew-mates (and those mates' creatures), and those on the carver's
 * scoreboard team. All of it holds with the carver offline: Crews are kept by id, teams are read through the profile
 * cache. Allies use works and help with the rite and the writ; only the carver changes a work's settings.
 */
public final class WorksAllies {
    private WorksAllies() {}

    /** Whether {@code e} is on {@code owner}'s side. */
    public static boolean ally(MinecraftServer server, UUID owner, @Nullable Entity e) {
        if (e == null || owner == null) return false;
        UUID side = Crews.side(e);
        if (owner.equals(side) || owner.equals(e.getUUID())) return true;
        ServerPlayer o = server.getPlayerList().getPlayer(owner);
        if (e instanceof LivingEntity l && com.jams.relicforge.rite.WaygateService.friend(owner, o, l)) return true;
        if (side != null && Crews.of(server).same(owner, side)) return true;
        return sameTeam(server, owner, o, e);
    }

    /** {@link #ally}, or an operator: who an estate or gate lets in. */
    public static boolean admits(MinecraftServer server, UUID owner, @Nullable Entity e) {
        return ally(server, owner, e) || e instanceof ServerPlayer p && p.hasPermissions(2);
    }

    /** Whether {@code p} may change {@code owner}'s work's settings: the carver alone (or a creative builder). */
    public static boolean mayEdit(UUID owner, ServerPlayer p) {
        return owner.equals(p.getUUID()) || p.getAbilities().instabuild;
    }

    /** On the owner's scoreboard team (asked by name with them away). Entities without a team never are. */
    private static boolean sameTeam(MinecraftServer server, UUID owner, @Nullable ServerPlayer o, Entity e) {
        Team t = e.getTeam();
        if (t == null) return false;
        if (o != null) return o.isAlliedTo(e);
        String name = server.getProfileCache() == null ? null
                : server.getProfileCache().get(owner).map(com.mojang.authlib.GameProfile::getName).orElse(null);
        return name != null && t == server.getScoreboard().getPlayersTeam(name);
    }
}
