package com.jams.relicforge.withheld;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.WithheldRules;
import com.jams.relicforge.secret.WorldSecrets;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Withheld Index in a world (core.withheld.WithheldRules): which suites are filed, where each Vault stands, when
 * its guardian last fell, and who has taken a card from its drawer. All of it belongs to one secret: a season turn
 * (a new roll) clears it, so the Vaults move and reseal with the new web, while relics that already carry withheld
 * entries keep them (Q9 A, no retroactive nerf).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Withheld extends SavedData {
    static final String NAME = "relicforge_withheld";

    /** A Vault's door: its dimension and lower block. */
    public record Spot(ResourceLocation dim, BlockPos pos) {}

    int roll = -1;
    final Map<Suite, Long> filed = new EnumMap<>(Suite.class);
    final Map<Suite, String> filedBy = new EnumMap<>(Suite.class);
    final Map<Suite, Long> guardianDown = new EnumMap<>(Suite.class);
    final Map<Suite, Set<UUID>> drawers = new EnumMap<>(Suite.class);
    final Map<Suite, Spot> vaults = new EnumMap<>(Suite.class);
    /** Each Vault's waymarks that are up (or can't be): a bit a mark (Waymarks). */
    final Map<Suite, Integer> marks = new EnumMap<>(Suite.class);
    /** Which build of each Vault's entrance stands (Vaults.Builder.shape; none recorded = 0, the first). */
    final Map<Suite, Integer> shapes = new EnumMap<>(Suite.class);

    public static Withheld of(MinecraftServer server) {
        Withheld d = server.overworld().getDataStorage().computeIfAbsent(Withheld::load, Withheld::new, NAME);
        int r = WorldSecrets.of(server).roll();
        if (d.roll != r) {
            d.roll = r;
            d.filed.clear();
            d.filedBy.clear();
            d.guardianDown.clear();
            d.drawers.clear();
            d.vaults.clear();
            d.marks.clear();
            d.shapes.clear();
            d.setDirty();
        }
        return d;
    }

    /** Whether a suite is filed in this world (with the secrets off, every built suite is). */
    public static boolean filed(MinecraftServer server, Suite s) {
        if (!Suite.BUILT.contains(s)) return false;
        return WorldSecrets.off(server) || of(server).filed.containsKey(s);
    }

    /** The filed suites. */
    public static Set<Suite> filedSet(MinecraftServer server) {
        Set<Suite> out = EnumSet.noneOf(Suite.class);
        for (Suite s : Suite.BUILT) if (filed(server, s)) out.add(s);
        return out;
    }

    /**
     * Files a suite for the whole world (its Index Cabinet opened). Everyone hears a far drawer slide shut; every struck
     * line of it goes back on its relic the next time its owner carries it. False if it already was.
     */
    public static boolean file(MinecraftServer server, Suite s, String by) {
        Withheld d = of(server);
        if (d.filed.containsKey(s)) return false;
        d.filed.put(s, server.overworld().getGameTime());
        d.filedBy.put(s, by);
        d.setDirty();
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            o.playNotifySound(com.jams.relicforge.secret.BuildingSounds.BOLT, SoundSource.AMBIENT, 0.5f, 0.45f);
            o.playNotifySound(com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.AMBIENT, 0.35f, 0.6f);
            StruckLines.merge(o);
            com.jams.relicforge.advancement.CodeAdvancements.award(o, "incidents/filed_" + s.id);
        }
        return true;
    }

    /** Where a suite's Vault door stands this roll, or null if it isn't built yet. */
    @Nullable
    public static Spot vault(MinecraftServer server, Suite s) {
        return of(server).vaults.get(s);
    }

    public static void built(MinecraftServer server, Suite s, Spot spot) {
        Withheld d = of(server);
        d.vaults.put(s, spot);
        d.setDirty();
    }

    /** Which build of a Vault's entrance stands (0 if none was recorded). */
    public static int shape(MinecraftServer server, Suite s) {
        return of(server).shapes.getOrDefault(s, 0);
    }

    static void shaped(MinecraftServer server, Suite s, int shape) {
        Withheld d = of(server);
        d.shapes.put(s, shape);
        d.setDirty();
    }

    /** Its waymarks put up again (its entrance was rebuilt, and its marks with it). */
    static void remark(MinecraftServer server, Suite s) {
        Withheld d = of(server);
        if (d.marks.remove(s) != null) d.setDirty();
    }

    /** Whether a suite's guardian is up (never fought, or back after its week). */
    public static boolean guardianBack(MinecraftServer server, Suite s) {
        Long down = of(server).guardianDown.get(s);
        return WithheldRules.guardianBack(down == null ? 0 : down, server.overworld().getGameTime());
    }

    /** When a suite's guardian last fell (overworld game time), or 0 if it never has this roll. */
    public static long downAt(MinecraftServer server, Suite s) {
        Long down = of(server).guardianDown.get(s);
        return down == null ? 0 : down;
    }

    /** A suite's guardian fell: it stays down an in-game week (Q10 B). */
    public static void guardianFell(MinecraftServer server, Suite s) {
        Withheld d = of(server);
        d.guardianDown.put(s, Math.max(1, server.overworld().getGameTime()));
        d.setDirty();
    }

    /** Whether {@code id} has taken their card from a suite's drawer. */
    public static boolean tookCard(MinecraftServer server, Suite s, UUID id) {
        Set<UUID> t = of(server).drawers.get(s);
        return t != null && t.contains(id);
    }

    /** Marks {@code id}'s card taken; false if it already was. */
    static boolean takeCard(MinecraftServer server, Suite s, UUID id) {
        Withheld d = of(server);
        boolean added = d.drawers.computeIfAbsent(s, k -> new HashSet<>()).add(id);
        if (added) d.setDirty();
        return added;
    }

    /** For the admin commands: shut a suite again (unfiled, guardian up, drawers full). */
    public static void reset(MinecraftServer server, Suite s) {
        Withheld d = of(server);
        d.filed.remove(s);
        d.filedBy.remove(s);
        d.guardianDown.remove(s);
        d.drawers.remove(s);
        d.setDirty();
    }

    // --- events --------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if ((p.tickCount + p.getId()) % StruckLines.EVERY != 0 || Suite.BUILT.isEmpty()) return;
        StruckLines.merge(p);
        // Q12 A: a filed suite's page is written into everyone's guide (a late joiner's too), by its Incidents page.
        for (Suite s : filedSet(p.server)) com.jams.relicforge.advancement.CodeAdvancements.award(p, "incidents/filed_" + s.id);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || Suite.BUILT.isEmpty()) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % Vaults.TELL_EVERY == 3) Vaults.tells(server);
        if (server.getTickCount() % Vaults.EVERY != 17) return;
        Vaults.pass(server);
        if (!WorldSecrets.off(server)) Waymarks.pass(server);
    }

    // --- saving --------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("Roll", roll);
        ListTag list = new ListTag();
        for (Suite s : Suite.values()) {
            if (!filed.containsKey(s) && !guardianDown.containsKey(s) && !drawers.containsKey(s) && !vaults.containsKey(s)) continue;
            CompoundTag t = new CompoundTag();
            t.putString("Suite", s.id);
            if (filed.containsKey(s)) {
                t.putLong("Filed", filed.get(s));
                t.putString("By", filedBy.getOrDefault(s, ""));
            }
            if (guardianDown.containsKey(s)) t.putLong("Down", guardianDown.get(s));
            if (drawers.containsKey(s)) {
                ListTag ids = new ListTag();
                for (UUID u : drawers.get(s)) {
                    CompoundTag x = new CompoundTag();
                    x.putUUID("Id", u);
                    ids.add(x);
                }
                t.put("Drawers", ids);
            }
            Spot v = vaults.get(s);
            if (v != null) {
                t.putString("Dim", v.dim().toString());
                t.putLong("Pos", v.pos().asLong());
            }
            if (marks.containsKey(s)) t.putInt("Marks", marks.get(s));
            if (shapes.containsKey(s)) t.putInt("Shape", shapes.get(s));
            list.add(t);
        }
        tag.put("Suites", list);
        return tag;
    }

    static Withheld load(CompoundTag tag) {
        Withheld d = new Withheld();
        d.roll = tag.contains("Roll") ? tag.getInt("Roll") : -1;
        for (Tag x : tag.getList("Suites", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            Suite s = Suite.byId(t.getString("Suite"));
            if (s == null) continue;
            if (t.contains("Filed")) {
                d.filed.put(s, t.getLong("Filed"));
                d.filedBy.put(s, t.getString("By"));
            }
            if (t.contains("Down")) d.guardianDown.put(s, t.getLong("Down"));
            if (t.contains("Drawers")) {
                Set<UUID> ids = new HashSet<>();
                for (Tag y : t.getList("Drawers", Tag.TAG_COMPOUND)) ids.add(((CompoundTag) y).getUUID("Id"));
                d.drawers.put(s, ids);
            }
            if (t.contains("Marks")) d.marks.put(s, t.getInt("Marks"));
            if (t.contains("Shape")) d.shapes.put(s, t.getInt("Shape"));
            if (t.contains("Dim")) d.vaults.put(s, new Spot(new ResourceLocation(t.getString("Dim")), BlockPos.of(t.getLong("Pos"))));
        }
        return d;
    }
}
