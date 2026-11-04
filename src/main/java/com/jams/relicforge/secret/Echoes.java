package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.Echo;
import com.jams.relicforge.network.EchoPacket;
import com.jams.relicforge.network.ModNetwork;
import com.mojang.authlib.properties.Property;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Echoes (secrets step 9, {@link Echo}): what was done where a seal opened, kept, and replayed at the same hour of any
 * day to whoever is near, by pale figures wearing the openers' heads. Each act on the way (a line keyed, a pattern
 * knocked) is noted by who did it ({@link #act}); when the seal gives, those acts and the people there become its Echo
 * ({@link #record}). Season turn (S26 A): this season's Echoes stay as fainter "last season" ones until the same kind of
 * seal opens again.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Echoes extends SavedData {
    /** One Echo: its kind (a SealKind name, or RELEASE for a cell let out), where, who, what, at what hour. */
    record Stored(String kind, ResourceLocation dim, BlockPos site, List<EchoPacket.Actor> actors, List<Echo.Act> acts, int hour, boolean last) {}

    /** An act on a seal not open yet: what, and who. */
    record Pending(Echo.Kind kind, int[] values, UUID who) {}

    final List<Stored> echoes = new ArrayList<>();
    final Map<Integer, List<Pending>> pending = new HashMap<>();
    /** Who has seen which Echo on which day (not saved: a restart may replay one). */
    private static final Map<UUID, Set<String>> SEEN = new HashMap<>();

    public static Echoes of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Echoes::load, Echoes::new, "relicforge_echoes");
    }

    /** {@code p} answered a Fact of seal {@code seal} at its site (a line, or knocks). */
    static void act(ServerPlayer p, int seal, Echo.Kind kind, int[] values) {
        Echoes d = of(p.server);
        d.pending.computeIfAbsent(seal, k -> new ArrayList<>()).add(new Pending(kind, values.clone(), p.getUUID()));
        d.setDirty();
    }

    /** A seal gave (or a cell was let out) at {@code at}, {@code there} standing round it: its Echo. */
    static void record(MinecraftServer server, String kind, int seal, ServerLevel level, BlockPos at, List<ServerPlayer> there, List<Echo.Act> extra) {
        Echoes d = of(server);
        List<ServerPlayer> who = new ArrayList<>();
        List<Pending> acts = seal >= 0 ? d.pending.getOrDefault(seal, List.of()) : List.of();
        // Those who did the acts first, then whoever else was there.
        for (Pending pa : acts) {
            ServerPlayer p = server.getPlayerList().getPlayer(pa.who());
            if (p != null && !who.contains(p) && there.contains(p)) who.add(p);
        }
        for (ServerPlayer p : there) if (!who.contains(p)) who.add(p);
        while (who.size() > Echo.MOST_ACTORS) who.remove(who.size() - 1);
        List<EchoPacket.Actor> actors = new ArrayList<>();
        Vec3 c = Vec3.atBottomCenterOf(at);
        for (ServerPlayer p : who) {
            Property skin = p.getGameProfile().getProperties().get("textures").stream().findFirst().orElse(null);
            double dx = p.getX() - c.x, dz = p.getZ() - c.z, r = Math.hypot(dx, dz);
            // Stand them where they stood, but near enough to be seen doing it.
            double k = r < 1e-3 ? 0 : Math.max(1.2, Math.min(3, r)) / r;
            if (r < 1e-3) dx = 1.5;
            actors.add(new EchoPacket.Actor(p.getUUID(), p.getGameProfile().getName(), skin == null ? "" : skin.getValue(),
                    skin == null || skin.getSignature() == null ? "" : skin.getSignature(), (float) (dx * k), (float) (dz * k)));
        }
        List<Echo.Act> done = new ArrayList<>();
        for (Pending pa : acts) {
            int actor = 0;
            for (int i = 0; i < who.size(); i++) if (who.get(i).getUUID().equals(pa.who())) actor = i;
            done.add(new Echo.Act(pa.kind(), actor, pa.values()));
        }
        done.addAll(extra);
        d.pending.remove(seal);
        // A new one of a kind takes over last season's.
        d.echoes.removeIf(e -> e.last() && e.kind().equals(kind));
        d.echoes.add(new Stored(kind, level.dimension().location(), at.immutable(), actors, done,
                (int) Math.floorMod(WorldSecrets.houseTime(server), 24000L), false));
        d.setDirty();
    }

    /** Season turn: this season's Echoes become last season's (fainter); last season's that were never replaced go. */
    public static void seasonTurn(MinecraftServer server) {
        Echoes d = of(server);
        d.echoes.removeIf(Stored::last);
        d.echoes.replaceAll(e -> new Stored(e.kind(), e.dim(), e.site(), e.actors(), e.acts(), e.hour(), true));
        d.pending.clear();
        d.setDirty();
        SEEN.clear();
        sendIncidents(server, null);   // the new secret's script
        SkyGlyphs.send(server, null);   // the carriers pass: the new secret's sky lines
    }

    /** Step 9: the Incidents divider's redactions in this world's script, to one player (or everyone). */
    public static void sendIncidents(MinecraftServer server, @javax.annotation.Nullable ServerPlayer to) {
        java.util.Map<String, int[]> glyphs = new java.util.LinkedHashMap<>(com.jams.relicforge.core.secret.Incidents.glyphs(WorldSecrets.web(server).script));
        glyphs.putAll(Carriers.binderGlyphs(server));   // the carriers pass: Binder clues' bars under ordinary pages
        var msg = new com.jams.relicforge.network.IncidentGlyphsPacket(glyphs);
        if (to != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), msg);
        else ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), msg);
    }

    @SubscribeEvent
    public static void onLogin(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sendIncidents(p.server, p);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 40 != 9) return;
        MinecraftServer server = event.getServer();
        Echoes d = of(server);
        if (d.echoes.isEmpty()) return;
        long dayTime = WorldSecrets.houseTime(server), day = Math.floorDiv(dayTime, 24000L);
        // Audit 2026-11-04 finding 12: days gone by are forgotten (a key per echo per day used to stay till a restart).
        if (event.getServer().getTickCount() % 12000 == 9) {
            SEEN.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
            for (Set<String> seen : SEEN.values())
                seen.removeIf(k -> {
                    int h = k.lastIndexOf('#');
                    try {
                        return h < 0 || Long.parseLong(k.substring(h + 1)) < day - 1;
                    } catch (NumberFormatException e) {
                        return true;
                    }
                });
        }
        for (int i = 0; i < d.echoes.size(); i++) {
            Stored e = d.echoes.get(i);
            if (!Echo.inHour(dayTime, e.hour())) continue;
            ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, e.dim()));
            if (level == null) continue;
            // Played once each day it comes round (the day it began in, across midnight).
            String key = e.kind() + "@" + e.site().asLong() + "#" + (dayTime % 24000 < e.hour() ? day - 1 : day);
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.distanceToSqr(Vec3.atCenterOf(e.site())) > (double) Echo.NEAR * Echo.NEAR) continue;
                if (!SEEN.computeIfAbsent(p.getUUID(), k -> new HashSet<>()).add(key)) continue;
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new EchoPacket(e.site(), e.actors(), e.acts(), e.last()));
            }
        }
    }

    /** For the admin command: replays every Echo to {@code p} now, wherever it is in their level. */
    public static int replay(ServerPlayer p) {
        int n = 0;
        for (Stored e : of(p.server).echoes) {
            if (!e.dim().equals(p.level().dimension().location())) continue;
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new EchoPacket(e.site(), e.actors(), e.acts(), e.last()));
            n++;
        }
        return n;
    }

    // --- saving ----------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag l = new ListTag();
        for (Stored e : echoes) {
            CompoundTag t = new CompoundTag();
            t.putString("Kind", e.kind());
            t.putString("Dim", e.dim().toString());
            t.putLong("Site", e.site().asLong());
            t.putInt("Hour", e.hour());
            t.putBoolean("Last", e.last());
            ListTag as = new ListTag();
            for (EchoPacket.Actor a : e.actors()) {
                CompoundTag at = new CompoundTag();
                at.putUUID("Id", a.id());
                at.putString("Name", a.name());
                at.putString("Skin", a.skin());
                at.putString("Sig", a.signature());
                at.putFloat("Dx", a.dx());
                at.putFloat("Dz", a.dz());
                as.add(at);
            }
            t.put("Actors", as);
            t.put("Acts", acts(e.acts()));
            l.add(t);
        }
        tag.put("Echoes", l);
        ListTag pl = new ListTag();
        for (Map.Entry<Integer, List<Pending>> e : pending.entrySet()) {
            for (Pending pa : e.getValue()) {
                CompoundTag t = new CompoundTag();
                t.putInt("Seal", e.getKey());
                t.putString("Kind", pa.kind().name());
                t.putIntArray("Values", pa.values());
                t.putUUID("Who", pa.who());
                pl.add(t);
            }
        }
        tag.put("Pending", pl);
        return tag;
    }

    private static ListTag acts(List<Echo.Act> acts) {
        ListTag l = new ListTag();
        for (Echo.Act a : acts) {
            CompoundTag t = new CompoundTag();
            t.putString("Kind", a.kind().name());
            t.putInt("Actor", a.actor());
            t.putIntArray("Values", a.values());
            l.add(t);
        }
        return l;
    }

    static Echoes load(CompoundTag tag) {
        Echoes d = new Echoes();
        for (Tag x : tag.getList("Echoes", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
            if (dim == null) continue;
            List<EchoPacket.Actor> actors = new ArrayList<>();
            for (Tag y : t.getList("Actors", Tag.TAG_COMPOUND)) {
                CompoundTag a = (CompoundTag) y;
                actors.add(new EchoPacket.Actor(a.getUUID("Id"), a.getString("Name"), a.getString("Skin"), a.getString("Sig"), a.getFloat("Dx"), a.getFloat("Dz")));
            }
            List<Echo.Act> acts = new ArrayList<>();
            for (Tag y : t.getList("Acts", Tag.TAG_COMPOUND)) {
                CompoundTag a = (CompoundTag) y;
                try {
                    acts.add(new Echo.Act(Echo.Kind.valueOf(a.getString("Kind")), a.getInt("Actor"), a.getIntArray("Values")));
                } catch (IllegalArgumentException ignored) {
                }
            }
            d.echoes.add(new Stored(t.getString("Kind"), dim, BlockPos.of(t.getLong("Site")), actors, acts, t.getInt("Hour"), t.getBoolean("Last")));
        }
        for (Tag x : tag.getList("Pending", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            try {
                d.pending.computeIfAbsent(t.getInt("Seal"), k -> new ArrayList<>())
                        .add(new Pending(Echo.Kind.valueOf(t.getString("Kind")), t.getIntArray("Values"), t.getUUID("Who")));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return d;
    }
}
