package com.jams.relicforge.evolve;

import com.jams.relicforge.core.rank.Calamities;
import com.jams.relicforge.core.rank.Evolutions;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Picking a boss evolution (Nether/End step 8, core.rank.Evolutions): sneak and use a relic whose evolution is still to be
 * picked, and a choice screen asks what an Ashen relic burns off or which relic in the core a Knotted one is tied to. A
 * Knotted relic already tied is tied again the same way beside an open Seam Gate, for a Knot Scale. The relic is checked
 * again when the answer comes: still in that hand, still waiting on that pick.
 */
public final class Evolve {
    private Evolve() {}

    /** How near an open Seam Gate a Knotted relic is tied again. */
    static final double GATE_REACH = 6;

    /** Sneak-use of a relic: whether this took it (an evolution to pick, or a knot to tie again). */
    public static boolean use(ServerPlayer p, InteractionHand hand) {
        ItemStack stack = p.getItemInHand(hand);
        RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
        if (g == null || !g.rank().evolved()) return false;
        String kind = Evolutions.kind(g);
        if (Evolutions.unpicked(g)) {
            if (kind.equals(Evolutions.ASHEN)) ashen(p, hand, g);
            else knot(p, hand, g, false);
            return true;
        }
        if (kind.equals(Evolutions.KNOTTED) && com.jams.relicforge.rune.Gatehouses.nearSeamGate(p.level(), p.position(), GATE_REACH)) {
            if (scales(p) <= 0) {
                refuse(p);
                return true;
            }
            knot(p, hand, g, true);
            return true;
        }
        return false;
    }

    /** What an Ashen relic burns off: its price, one entry, or a third of its calamity's burnout. */
    static void ashen(ServerPlayer p, InteractionHand hand, RelicGenome g) {
        List<String> choices = Evolutions.ashenChoices(g);
        if (choices.isEmpty()) {
            refuse(p);
            return;
        }
        List<Component> options = new ArrayList<>();
        for (String c : choices) {
            if (c.equals(Evolutions.BARGAIN)) {
                options.add(Component.translatable("evolve.relicforge.ashen.bargain", Component.translatable("bargain.relicforge." + g.rank().bargain())));
            } else if (c.equals(Evolutions.BURNOUT)) {
                options.add(Component.translatable("evolve.relicforge.ashen.burnout", Calamities.name(g.rank().calamity())));
            } else {
                String id = c.substring(Evolutions.ENTRY.length() + 1);
                options.add(Component.translatable("evolve.relicforge.ashen.entry", Component.translatable("relicforge.payload." + id)));
            }
        }
        Choices.ask(p, Component.translatable("evolve.relicforge.ashen.title"), options, i -> {
            ItemStack now = p.getItemInHand(hand);
            RelicGenome still = RelicNbt.fromStack(now).orElse(null);
            if (still == null || still.seed() != g.seed() || !still.rank().evolution().equals(Evolutions.ASHEN)) return;
            if (!Evolutions.ashenChoices(still).equals(choices)) return;
            now.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(Evolutions.burn(still, choices.get(i))));
            ServerLevel level = p.serverLevel();
            level.sendParticles(ParticleTypes.LARGE_SMOKE, p.getX(), p.getY() + 1.2, p.getZ(), 14, 0.25, 0.25, 0.25, 0.02);
            level.sendParticles(ParticleTypes.LAVA, p.getX(), p.getY() + 1.2, p.getZ(), 6, 0.2, 0.2, 0.2, 0);
            level.playSound(null, p.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.8f, 0.6f);
            level.playSound(null, p.blockPosition(), SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.4f, 1.4f);
            com.jams.relicforge.interstice.NetherEndDeeds.award(p, "plenum/ashen");
        });
    }

    /** Which relic in the core a Knotted relic is tied to ({@code again}: beside a Seam Gate, for a Knot Scale). */
    static void knot(ServerPlayer p, InteractionHand hand, RelicGenome g, boolean again) {
        SpatialCore core = SpatialCore.get(p).orElse(null);
        List<RelicGenome> partners = new ArrayList<>();
        List<Component> options = new ArrayList<>();
        if (core != null) {
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome o = core.genome(i);
                if (o == null || !Evolutions.tieable(g, o) || o.seed() == Evolutions.partner(g)) continue;
                if (partners.stream().anyMatch(x -> x.seed() == o.seed())) continue;
                partners.add(o);
                options.add(RelicNbt.toStack(o).getHoverName());
            }
        }
        if (partners.isEmpty()) {
            refuse(p);
            return;
        }
        String asked = g.rank().evolution();
        Choices.ask(p, Component.translatable("evolve.relicforge.knotted.title"), options, i -> {
            ItemStack now = p.getItemInHand(hand);
            RelicGenome still = RelicNbt.fromStack(now).orElse(null);
            if (still == null || still.seed() != g.seed() || !still.rank().evolution().equals(asked)) return;
            if (again && (scales(p) <= 0 || !com.jams.relicforge.rune.Gatehouses.nearSeamGate(p.level(), p.position(), GATE_REACH))) return;
            RelicGenome partner = partners.get(i);
            if (SpatialCore.get(p).map(c -> Knots.partner(c, partner.seed())).orElse(null) == null) return; // taken out since
            if (again) spendScale(p);
            now.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(Evolutions.tie(still, partner)));
            ServerLevel level = p.serverLevel();
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, p.getX(), p.getY() + 1.2, p.getZ(), 24, 0.3, 0.3, 0.3, 0.05);
            level.playSound(null, p.blockPosition(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.6f, 1.3f);
            level.playSound(null, p.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.9f, 0.7f);
            com.jams.relicforge.interstice.NetherEndDeeds.award(p, "interstice/knotted");
        });
    }

    private static int scales(ServerPlayer p) {
        if (p.isCreative()) return 1;
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (s.is(com.jams.relicforge.interstice.IntersticeRegistry.KNOT_SCALE.get())) n += s.getCount();
        return n;
    }

    private static void spendScale(ServerPlayer p) {
        if (p.isCreative()) return;
        for (ItemStack s : p.getInventory().items) {
            if (s.is(com.jams.relicforge.interstice.IntersticeRegistry.KNOT_SCALE.get())) {
                s.shrink(1);
                return;
            }
        }
    }

    /** Nothing to pick: a dull thunk, nothing said. */
    private static void refuse(ServerPlayer p) {
        p.level().playSound(null, p.blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.6f, 0.6f);
    }
}
