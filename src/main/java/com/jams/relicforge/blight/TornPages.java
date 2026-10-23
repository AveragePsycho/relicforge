package com.jams.relicforge.blight;

import com.jams.relicforge.core.blight.TornPageSet;
import com.jams.relicforge.item.TornPageItem;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Where the Encroachment pages turn up (mid-game E1, {@link TornPageSet}): a Hold floor's Knot cut (now and then), a
 * Throne's Sovereign fallen, and a Hegemon unmade in a Spire's Crucible or under a Throne. Everyone there (and the
 * Crew-mates with them) finds their own next page, dropped for them alone to pick up. Nothing is said: a page lies there.
 * Underbelly Holds and the Annex's own Crucibles leave none (they come after).
 */
public final class TornPages {
    private TornPages() {}

    /** In each player's kept data (it outlives death): the Encroachment pages they've found, bit n-1 for page n. */
    static final String FOUND = "relicforge_encroachment_found";

    /** A Hold floor's Knot was cut at {@code pos}: maybe a page, the same answer for the same floor. */
    static void knotCut(ServerLevel level, Holds.Hold hold, Holds.Floor floor, BlockPos pos) {
        if (hold.annex >= 0) return;
        if (RandomSource.create(hold.seed * 31 + floor.index * 7919L + 17).nextDouble() >= TornPageSet.FLOOR_CHANCE) return;
        List<ServerPlayer> near = new ArrayList<>();
        Vec3 at = Vec3.atCenterOf(pos);
        for (ServerPlayer p : level.players())
            if (!p.isSpectator() && p.isAlive() && p.position().distanceTo(at) <= TornPageSet.NEAR_KNOT) near.add(p);
        found(present(near, at), at);
    }

    /** A Throne's Sovereign fell: everyone below finds a page, at their feet. */
    static void dethroned(Holds.Hold hold, List<ServerPlayer> below) {
        if (hold.annex >= 0) return;
        found(below, null);
    }

    /** A Hegemon was unmade in a Crucible: those inside (and their Crew-mates near) find a page, at the Crucible's heart. */
    static void unmade(Crucibles.Crucible c, List<ServerPlayer> inside, Vec3 at) {
        if (c.source != Crucibles.Source.CONVERGENCE && c.source != Crucibles.Source.ASCENSION) return;
        found(present(inside, at), at);
    }

    /**
     * Each of {@code players} who hasn't found every page finds their next, dropped at {@code at} (null: at their feet)
     * for them alone.
     */
    public static void found(Collection<ServerPlayer> players, Vec3 at) {
        for (ServerPlayer p : new LinkedHashSet<>(players)) {
            int mask = found(p);
            int n = TornPageSet.next(mask);
            if (n == 0) continue;
            store(p, TornPageSet.with(mask, n));
            drop(p, at != null ? at : p.position(), TornPageItem.of(n));
        }
    }

    /** The pages {@code p} has found (bit n-1 for page n). */
    public static int found(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getInt(FOUND);
    }

    private static void store(ServerPlayer p, int mask) {
        CompoundTag kept = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        kept.putInt(FOUND, mask);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
    }

    /**
     * Those taking part and their Crew-mates near ({@code Crews.near}, the research presence rule), each once.
     * TODO(mid-game spine): the shared Spine.present once it is on master.
     */
    private static List<ServerPlayer> present(Collection<ServerPlayer> actors, Vec3 at) {
        LinkedHashSet<ServerPlayer> out = new LinkedHashSet<>();
        for (ServerPlayer a : actors) out.addAll(com.jams.relicforge.party.Crews.near(a, at, com.jams.relicforge.core.party.CrewRules.SHARE_RANGE));
        return new ArrayList<>(out);
    }

    private static void drop(ServerPlayer owner, Vec3 at, ItemStack stack) {
        ItemEntity item = new ItemEntity(owner.level(), at.x, at.y + 0.5, at.z, stack);
        item.setTarget(owner.getUUID());
        item.setDefaultPickUpDelay();
        item.setUnlimitedLifetime();
        owner.level().addFreshEntity(item);
    }
}
