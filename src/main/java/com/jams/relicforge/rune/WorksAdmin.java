package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.warband.WarbandHolds;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** What {@code /relicforge works} reports and does (audit 2026-10-25, P3; command.WorksCommand). */
public final class WorksAdmin {
    /** Most lines one listing prints. */
    private static final int MAX_LINES = 60;

    private WorksAdmin() {}

    /** Works keystones: with no owner, a count per owner; with one, each of theirs. */
    public static List<String> list(MinecraftServer server, @Nullable UUID owner) {
        List<String> out = new ArrayList<>();
        if (owner == null) {
            Map<String, int[]> by = new TreeMap<>();
            for (ServerLevel level : server.getAllLevels()) {
                for (InscriptionData.Face f : InscriptionData.get(level).all()) {
                    Inscription ins = f.inscription();
                    if (ins.wild() || ins.worksRole() != Works.Role.MODULE) continue;
                    int[] n = by.computeIfAbsent(name(server, ins.owner), k -> new int[3]);
                    ModuleKind kind = Works.module(ins.compiled().program());
                    n[kind == ModuleKind.ANCHOR ? 1 : kind.grand() ? 2 : 0]++;
                }
            }
            out.add("Works keystones by owner (modules / Anchors / grand works):");
            by.forEach((who, n) -> out.add("  " + who + ": " + n[0] + " / " + n[1] + " / " + n[2] + asleepNote(server, who)));
            if (by.isEmpty()) out.add("  none");
            return cut(out);
        }
        out.add("Works of " + name(server, owner) + (WorksOwners.asleep(server, owner) ? " (asleep)" : "") + ":");
        for (ServerLevel level : server.getAllLevels()) {
            for (InscriptionData.Face f : InscriptionData.get(level).owned(owner)) {
                Inscription ins = f.inscription();
                if (ins.worksRole() != Works.Role.MODULE) continue;
                ModuleKind kind = Works.module(ins.compiled().program());
                String status = ins.module == null || ins.module.status == null ? "-" : shortKey(ins.module.status);
                out.add("  " + kind.id + " at " + where(level.dimension(), f.pos()) + ": " + status);
            }
        }
        if (out.size() == 1) out.add("  none");
        return cut(out);
    }

    /** Everything keeping chunks loaded with nobody near, by owner, with budget use and the owner's last time online. */
    public static List<String> anchors(MinecraftServer server) {
        Map<UUID, List<String>> by = new TreeMap<>();
        for (Object[] a : WorksRuntime.anchored()) {
            @SuppressWarnings("unchecked") ResourceKey<Level> dim = (ResourceKey<Level>) a[0];
            by.computeIfAbsent((UUID) a[2], k -> new ArrayList<>()).add("Anchor at " + where(dim, (BlockPos) a[1]));
        }
        for (Gatehouses.Open o : Gatehouses.open()) {
            if (!o.ticket && o.landing == null) continue;
            by.computeIfAbsent(o.owner, k -> new ArrayList<>()).add((o.tear ? "Lodestar tear from " : "Gatehouse from ")
                    + where(o.from.dim(), o.from.pos()) + " holding " + where(o.to.dim(), o.landing != null ? o.landing : o.to.pos()));
        }
        for (Object[] h : WarbandHolds.all(server)) {
            ChunkPos c = (ChunkPos) h[1];
            by.computeIfAbsent((UUID) h[2], k -> new ArrayList<>()).add("Warband hold at " + h[0] + " chunk " + c.x + ", " + c.z);
        }
        List<String> out = new ArrayList<>();
        out.add("Chunk holds (budget " + budget() + " chunks per player):");
        by.forEach((owner, lines) -> {
            out.add("  " + name(server, owner) + ": " + ChunkHolds.used(owner) + " chunks, " + seen(server, owner));
            for (String l : lines) out.add("    " + l);
        });
        if (by.isEmpty()) out.add("  none");
        return cut(out);
    }

    /** Puts a player's works to sleep (their holds let go now) or wakes them. */
    public static List<String> sleep(MinecraftServer server, UUID owner, boolean sleep) {
        boolean changed = WorksOwners.sleep(server, owner, sleep);
        String who = name(server, owner);
        if (!changed) return List.of(who + "'s works are already " + (sleep ? "asleep" : "awake"));
        if (!sleep) return List.of(who + "'s works wake on their next cycle");
        int holds = WarbandHolds.releaseAll(server, owner);
        return List.of(who + "'s works are asleep: Anchors and gates let go on their next cycle"
                + (holds > 0 ? ", " + holds + " Warband hold" + (holds == 1 ? "" : "s") + " let go now" : ""));
    }

    private static String budget() {
        int max = com.jams.relicforge.config.ServerConfig.maxHeldChunksPerPlayer();
        return max <= 0 ? "none" : String.valueOf(max);
    }

    private static String seen(MinecraftServer server, UUID owner) {
        if (server.getPlayerList().getPlayer(owner) != null) return "online";
        Long t = WorksOwners.lastSeen(server, owner);
        if (t == null) return "last online: not known";
        long days = Duration.ofMillis(System.currentTimeMillis() - t).toDays();
        return "last online " + (days == 0 ? "today" : days + (days == 1 ? " day ago" : " days ago")) + (WorksOwners.idle(server, owner) ? " (idle: holds let go)" : "");
    }

    private static String asleepNote(MinecraftServer server, String who) {
        for (UUID id : WorksOwners.sleeping(server)) if (name(server, id).equals(who)) return " (asleep)";
        return "";
    }

    static String name(MinecraftServer server, UUID id) {
        var cache = server.getProfileCache();
        var p = cache == null ? java.util.Optional.<com.mojang.authlib.GameProfile>empty() : cache.get(id);
        return p.map(com.mojang.authlib.GameProfile::getName).orElse(id.toString());
    }

    private static String where(ResourceKey<Level> dim, BlockPos pos) {
        return dim.location() + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static String shortKey(String key) {
        int i = key.lastIndexOf('.');
        return i < 0 ? key : key.substring(i + 1);
    }

    private static List<String> cut(List<String> lines) {
        if (lines.size() <= MAX_LINES) return lines;
        List<String> out = new ArrayList<>(lines.subList(0, MAX_LINES));
        out.add("  ... and " + (lines.size() - MAX_LINES) + " more");
        return out;
    }
}
