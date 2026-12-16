package com.jams.relicforge.bloom.relic;

import com.jams.relicforge.bloom.BloomSites;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.core.infected.BloomStrain;
import com.jams.relicforge.core.rank.Evolutions;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bloom-taken relics (E2 A): when a serum clears Rooting, one Rare or better relic in your core may come back Bloom-taken,
 * its motif now the motif of the strain whose district you rooted in. One evolution per relic, ever (core.rank.Evolutions),
 * so an Ashen or Knotted relic never is, and none is taken twice. The Bulwark and the Quillgunner have no motif of their
 * own: a Bulwark district gives Last Breath (it holds to the end), a Quillgunner's Keen Ear (a marksman's ear).
 */
public final class BloomTaken {
    private BloomTaken() {}

    /** How often a serum through Rooting takes a relic at all. */
    public static final double CHANCE = 0.5;

    /** The strain of the district each player was last in while Rooting. */
    private static final Map<UUID, BloomStrain> ROOTED_IN = new java.util.HashMap<>();

    /** Each second a player is Rooting: where they are rooting, if in a Bloom city. */
    public static void rooting(ServerPlayer p) {
        if (!CityBiomes.city(p.serverLevel(), p.blockPosition())) return;
        ROOTED_IN.put(p.getUUID(), BloomSites.kindAt(p.serverLevel(), p.blockPosition(), p.getUUID().getLeastSignificantBits()).strain());
    }

    /** The motif a strain's district gives. */
    public static String motifOf(BloomStrain s) {
        return switch (s) {
            case DWELLER -> "unseen";
            case WARD, BULWARK -> "last_breath";
            case STACK -> "vented";
            case BLIND, QUILLGUNNER -> "keen_ear";
        };
    }

    /** A serum cleared Rooting: maybe one relic in the core comes back Bloom-taken. */
    public static void serum(ServerPlayer p) {
        BloomStrain strain = ROOTED_IN.remove(p.getUUID());
        if (strain == null || p.getRandom().nextDouble() >= CHANCE) return;
        SpatialCore.get(p).ifPresent(core -> {
            List<Integer> can = new ArrayList<>();
            for (int i = 0; i < SpatialCore.SLOTS; i++) {
                ItemStack st = core.getSlot(i);
                if (com.jams.relicforge.item.EmblemNbt.fromStack(st).isPresent()) continue;
                RelicGenome g = RelicNbt.fromStack(st).orElse(null);
                if (g != null && g.rarity().atLeast(Rarity.RARE) && g.rank().evolution().isEmpty()) can.add(i);
            }
            if (can.isEmpty()) return;
            int slot = can.get(p.getRandom().nextInt(can.size()));
            ItemStack st = core.getSlot(slot);
            RelicGenome g = RelicNbt.fromStack(st).orElseThrow();
            ItemStack out = st.copy();
            out.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(take(g, motifOf(strain))));
            core.setSlot(slot, out);
            core.markStateDirty();
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WEEPING_VINES_PLACE, SoundSource.PLAYERS, 1f, 0.5f);
            p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.SPORE_BLOSSOM_AIR, p.getX(), p.getY() + 1, p.getZ(),
                    30, 0.4, 0.6, 0.4, 0.01);
        });
    }

    /** {@code g} Bloom-taken: its first motif is now {@code motif} (added if it had none). */
    public static RelicGenome take(RelicGenome g, String motif) {
        List<String> motifs = new ArrayList<>(g.motifs());
        motifs.remove(motif);
        if (motifs.isEmpty()) motifs.add(motif);
        else motifs.set(0, motif);
        return g.withEntries(g.payloads(), motifs).withRank(g.rank().withEvolution(Evolutions.BLOOM_TAKEN));
    }
}
