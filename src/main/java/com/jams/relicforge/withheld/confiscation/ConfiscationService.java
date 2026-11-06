package com.jams.relicforge.withheld.confiscation;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.ConfiscationRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.withheld.ConfiscationRules;
import com.jams.relicforge.core.withheld.ConfiscationRules.Lot;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Confiscation in play (core.rite.ConfiscationRite, Withheld Index S2). Takes go onto the relic's Lost Property shelf
 * ({@link Shelf}, on its stack); a reissue takes the newest lot off it and puts it on the bearer; a return hurls it at a
 * creature; the Amnesty hands the whole shelf out to everyone near on the bearer's side. Lots go to auction (vanish)
 * three in-game days after they were taken.
 */
public final class ConfiscationService {
    private ConfiscationService() {}

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
            if (stack.isEmpty()) return Targeting.Hit.none();
            long now = p.level().getGameTime();
            List<Lot> shelf = Shelf.fresh(Shelf.read(stack), now);
            String action = PressBindings.taken(p, ctx.genome());
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
            LivingEntity aimed = com.jams.relicforge.withheld.rigging.RiggingService.aimedAt(p);
            if (ConfiscationRite.TAKE.equals(action) && aimed != null) {
                Lot lot = ConfiscationFx.take(ctx, aimed, (int) Math.round(rite.num("held", 30) * 20));
                EffectRunner.resolve(ctx, List.of(aimed), aimed.position(), false);
                if (lot != null) {
                    save(p, stack, ConfiscationRules.shelve(shelf, lot, rite.integer("slots", 2)));
                    Shelf.logKind(stack, lot);
                    com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/confiscation");
                }
                return Targeting.Hit.none();
            }
            if (shelf.isEmpty()) return Targeting.Hit.none();
            Lot newest = shelf.get(shelf.size() - 1);
            List<Lot> rest = shelf.subList(0, shelf.size() - 1);
            if (ConfiscationRite.RETURN.equals(action) && aimed != null && rite.flag("returns")) {
                ConfiscationFx.returnTo(ctx, aimed, newest, rite.num("share", 0.5));
                save(p, stack, rest);
                return Targeting.Hit.none();
            }
            if (ConfiscationRite.AMNESTY.equals(action) && rite.flag("amnesty")) {
                List<LivingEntity> side = new ArrayList<>(Allies.near(p, p.position(), ConfiscationRules.AMNESTY_REACH));
                if (!side.contains(p)) side.add(0, p);
                for (Lot l : shelf) for (LivingEntity e : side) ConfiscationFx.reissue(e, l, ConfiscationRules.REISSUE_TICKS);
                save(p, stack, List.of());
                RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 0.6f);
                com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/confiscation_mythic");
                return Targeting.Hit.none();
            }
            if (ConfiscationRite.REISSUE.equals(action)) {
                ConfiscationFx.reissue(p, newest, ConfiscationRules.REISSUE_TICKS);
                save(p, stack, rest);
            }
            return Targeting.Hit.none();
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            List<Lot> shelf = Shelf.fresh(Shelf.read(stack), player.level().getGameTime());
            boolean full = shelf.size() >= rite.integer("slots", 2);
            return ConfiscationRite.actions(com.jams.relicforge.withheld.rigging.RiggingService.aimedAt(player) != null, !shelf.isEmpty(),
                    rite.flag("returns"), rite.flag("amnesty") && full);
        }

        @Override
        public com.jams.relicforge.core.ui.panel.Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite,
                java.util.Map<String, String> view) {
            long now = player.level().getGameTime();
            return com.jams.relicforge.core.withheld.WithheldPages.shelf(Shelf.fresh(Shelf.read(stack), now), rite.integer("slots", 2), now,
                    rite.flag("returns"), rite.flag("amnesty"), Shelf.ledger(stack));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, com.jams.relicforge.core.ui.panel.PanelAction action,
                java.util.Map<String, String> view) {
            List<Lot> shelf = Shelf.fresh(Shelf.read(stack), player.level().getGameTime());
            String w = action.widget();
            if (w.equals(com.jams.relicforge.core.withheld.WithheldPages.AMNESTY) && rite.flag("amnesty") && shelf.size() >= rite.integer("slots", 2)) {
                List<LivingEntity> side = new ArrayList<>(Allies.near(player, player.position(), ConfiscationRules.AMNESTY_REACH));
                if (!side.contains(player)) side.add(0, player);
                for (Lot l : shelf) for (LivingEntity e : side) ConfiscationFx.reissue(e, l, ConfiscationRules.REISSUE_TICKS);
                save(player, stack, List.of());
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 0.6f);
                com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/confiscation_mythic");
                return;
            }
            if (!w.startsWith(com.jams.relicforge.core.withheld.WithheldPages.REISSUE)) return;
            try {
                int i = Integer.parseInt(w.substring(com.jams.relicforge.core.withheld.WithheldPages.REISSUE.length()));
                if (i < 0 || i >= shelf.size()) return;
                List<Lot> rest = new ArrayList<>(shelf);
                ConfiscationFx.reissue(player, rest.remove(i), ConfiscationRules.REISSUE_TICKS);
                save(player, stack, rest);
            } catch (NumberFormatException ignored) {
                // A stale press: nothing to reissue.
            }
        }
    };

    static void save(ServerPlayer p, ItemStack stack, List<Lot> shelf) {
        Shelf.write(stack, shelf);
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
        p.playNotifySound(SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 0.6f, 1.2f);
    }
}
