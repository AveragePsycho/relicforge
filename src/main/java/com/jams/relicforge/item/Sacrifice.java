package com.jams.relicforge.item;

import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.Leveling;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * Sacrifice levelling: relics fed to a target relic count towards its next level. Used by the
 * Spatial Core screen's altar; the screen previews with {@link #preview} so what it shows and
 * what the server does come from the same rules.
 */
public final class Sacrifice {
    private Sacrifice() {}

    /**
     * What a relic is worth as a sacrifice: its rank's worth ({@link Leveling#fodderWorth}, P13), plus half the
     * sacrifices already poured into it, so feeding a levelled relic to another isn't a total loss.
     */
    public static int value(ItemStack stack, RelicGenome genome) {
        Leveling.Progress p = RelicNbt.progress(stack, genome);
        return Leveling.fodderWorth(genome.rarity()) + (Leveling.totalToReach(genome.level()) + p.sacrificed()) / 2;
    }

    /** Whether a relic may be fed to another: a Transcendent one never is. */
    public static boolean fodder(RelicGenome g) {
        return com.jams.relicforge.core.rank.Transcendence.allows(g, com.jams.relicforge.core.rank.Transcendence.Use.FEED);
    }

    /** Outcome of feeding {@code fodder} (in order) to {@code target}: progress after, and how many get used. */
    public record Plan(Leveling.Progress before, Leveling.Progress after, int used) {
        public boolean levelled() {
            return after.level() > before.level();
        }
    }

    public static Optional<Plan> preview(ItemStack target, List<ItemStack> fodder) {
        return preview(target, fodder, 1);
    }

    /** {@link #preview(ItemStack, List)}, each relic fed worth {@code worth} times as much (New Leaf, Hungry Core). */
    public static Optional<Plan> preview(ItemStack target, List<ItemStack> fodder, double worth) {
        Optional<RelicGenome> genome = RelicNbt.fromStack(target);
        if (genome.isEmpty()) return Optional.empty();
        Leveling.Progress before = RelicNbt.progress(target, genome.get());
        Leveling.Progress p = before;
        int used = 0;
        for (ItemStack f : fodder) {
            if (p.maxed()) break;
            Optional<RelicGenome> fg = RelicNbt.fromStack(f);
            if (fg.isEmpty() || !fodder(fg.get())) continue;
            p = Leveling.sacrifice(p, Leveling.accepted(p, (int) Math.ceil(value(f, fg.get()) * Math.max(1, worth) - 1e-9)));
            used++;
        }
        return Optional.of(new Plan(before, p, used));
    }

    /**
     * Server side: applies the plan to the target stack and empties the fodder that was used.
     * Fodder past the level cap is left where it is. Returns the plan, or empty if nothing happened.
     */
    public static Optional<Plan> perform(ServerPlayer player, ItemStack target, List<ItemStack> fodder,
                                         java.util.function.IntConsumer clearFodder) {
        // A Lattice Ingot on the pyre (the Annex, step 7c): the Blight touches the relic first.
        int ingot = touchSlot(target, fodder);
        boolean touched = ingot >= 0 && touch(player, target);
        if (touched) clearFodder.accept(ingot);
        Optional<RelicGenome> genome = RelicNbt.fromStack(target);
        Optional<Plan> plan = preview(target, fodder, com.jams.relicforge.leaf.LeafEchoes.sacrifice(player));
        if (genome.isEmpty() || plan.isEmpty() || plan.get().used() == 0) return touched ? plan : Optional.empty();
        int cleared = 0;
        List<RelicGenome> eaten = new java.util.ArrayList<>();
        for (int i = 0; i < fodder.size() && cleared < plan.get().used(); i++) {
            Optional<RelicGenome> fg = RelicNbt.fromStack(fodder.get(i));
            if (fg.isPresent() && fodder(fg.get())) {
                eaten.add(fg.get());
                clearFodder.accept(i);
                cleared++;
            }
        }
        RelicNbt.setProgress(target, genome.get(), plan.get().after());
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/sacrifice");
        if (eaten.stream().anyMatch(g -> g.rarity() == com.jams.relicforge.core.relic.Rarity.MYTHIC)) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/no_refunds");
        // rf126: a Forge Heart keeps an entry of each relic it eats.
        if (com.jams.relicforge.core.rank.ForgeHeart.is(genome.get())) feast(player, target, genome.get(), eaten);
        // Feeding relics at the altar is assimilation too (depth pass, step 2).
        int levels = plan.get().after().level() - plan.get().before().level();
        if (levels > 0) com.jams.relicforge.stats.StatService.award(player, (long) levels * com.jams.relicforge.core.stats.Assimilation.PER_ALTAR_LEVEL);
        if (player.level() instanceof ServerLevel level) feedback(player, level, genome.get(), plan.get());
        if (levels > 0) com.jams.relicforge.blight.LedgerErrands.tempered(player, plan.get().after().level()); // rf234
        return plan;
    }

    // --- the Blight's touch (the Annex, step 7c) -------------------------------------------------------------------

    /** Whether a pyre offering is a Lattice Ingot, which touches the altar's relic instead of feeding it. */
    public static boolean touches(ItemStack stack) {
        return stack.is(com.jams.relicforge.registry.ModItems.LATTICE_INGOT.get());
    }

    /** The pyre slot of the Lattice Ingot that would touch {@code target}, or -1 (no ingot, or it's touched already). */
    public static int touchSlot(ItemStack target, List<ItemStack> fodder) {
        Optional<RelicGenome> g = RelicNbt.fromStack(target);
        if (g.isEmpty() || !com.jams.relicforge.core.rank.Grafts.touchable(g.get().rank())) return -1;
        for (int i = 0; i < fodder.size(); i++) if (touches(fodder.get(i))) return i;
        return -1;
    }

    /** The Blight touches {@code target}: a Graft, rolled now, and its Mark with it. */
    private static boolean touch(ServerPlayer player, ItemStack target) {
        Optional<RelicGenome> g = RelicNbt.fromStack(target);
        if (g.isEmpty() || !com.jams.relicforge.core.rank.Grafts.touchable(g.get().rank())) return false;
        String graft = com.jams.relicforge.core.rank.Grafts.roll(player.getRandom().nextLong());
        RelicGenome now = g.get().withRank(g.get().rank().withGraft(graft));
        target.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(now));
        // P4: a banner, not chat.
        com.jams.relicforge.juice.Juice.banner(player, Component.translatable("relicforge.graft." + graft), name(g.get()), 0x6FE0D8, "banner");
        if (player.level() instanceof ServerLevel level) {
            Vec3 chest = player.position().add(0, player.getBbHeight() * 0.6, 0);
            level.playSound(null, player.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 1.2f, 0.7f);
            level.playSound(null, player.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8f, 1.4f);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, chest.x, chest.y, chest.z, 30, 0.4, 0.5, 0.4, 0.04);
        }
        return true;
    }

    /** Stack tag counting what a Forge Heart has eaten. */
    public static final String HEART = "RelicHeartFed";

    public static int heartFed(ItemStack stack) {
        return stack.getTag() == null ? 0 : stack.getTag().getInt(HEART);
    }

    private static void feast(ServerPlayer player, ItemStack target, RelicGenome heart, List<RelicGenome> meals) {
        RelicGenome now = heart;
        int fed = heartFed(target);
        for (RelicGenome food : meals) {
            var meal = com.jams.relicforge.core.rank.ForgeHeart.feed(now, food, fed, com.jams.relicforge.RelicContent.pool());
            if (meal.isEmpty()) continue;
            now = meal.get().after();
            fed++;
            // P13: a plaque under the crosshair, not a chat line (the last meal shows when several are eaten at once).
            com.jams.relicforge.juice.Juice.plaque(player, name(heart).copy(), Component.translatable("message.relicforge.forge_heart.ate",
                    name(heart), Component.translatable("relicforge." + meal.get().axis().id() + "." + meal.get().entry()), name(food)),
                    0xD070E0);
        }
        if (now == heart) {
            if (fed >= com.jams.relicforge.core.rank.ForgeHeart.CAP) player.displayClientMessage(
                    Component.translatable("message.relicforge.forge_heart.full", name(heart)).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        target.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(now));
        target.getOrCreateTag().putInt(HEART, fed);
        if (player.level() instanceof ServerLevel level) {
            Vec3 chest = player.position().add(0, player.getBbHeight() * 0.6, 0);
            level.playSound(null, player.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.8f, 0.6f);
            level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2f, 0.8f);
            Visuals.send(level, VfxPacket.Kind.RUPTURE, now, chest, chest, 2.0f, 1);
        }
    }

    private static void feedback(ServerPlayer player, ServerLevel level, RelicGenome genome, Plan plan) {
        RelicGenome now = genome.withLevel(plan.after().level());
        Vec3 chest = player.position().add(0, player.getBbHeight() * 0.6, 0);
        level.playSound(null, player.blockPosition(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1f, 0.9f);
        Visuals.send(level, VfxPacket.Kind.CHARGE, now, chest, chest, 0.8f, 1);
        if (!plan.levelled()) return;

        level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
        Visuals.send(level, VfxPacket.Kind.RUPTURE, now, chest, chest, 1.2f, 1);
        // rf442: the moment across the screen, in the relic's colour (P4: the chat line that repeated it is gone).
        com.jams.relicforge.juice.Juice.banner(player, Component.translatable("message.relicforge.juice.level", plan.after().level()),
                name(genome), com.jams.relicforge.juice.JuiceItems.color(genome.rarity()), "banner");
        for (Mutation m : genome.dormant()) {
            if (m.unlockLevel() > plan.before().level() && m.unlockLevel() <= plan.after().level()) {
                level.playSound(null, player.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.6f, 1.4f);
                Visuals.send(level, VfxPacket.Kind.RUPTURE, now, chest, chest, 2.5f, 1);
                com.jams.relicforge.juice.Juice.banner(player, Component.translatable("message.relicforge.juice.awakened"),
                        RelicItem.mutationText(m), 0xD58CFF, "banner");
            }
        }
    }

    private static Component name(RelicGenome g) {
        return Component.literal(g.name()).withStyle(RelicItem.color(g.rarity()));
    }
}
