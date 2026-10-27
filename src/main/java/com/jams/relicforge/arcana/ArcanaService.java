package com.jams.relicforge.arcana;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.arcana.ArcanaPanel;
import com.jams.relicforge.core.arcana.ArcanaRules;
import com.jams.relicforge.core.arcana.Card;
import com.jams.relicforge.core.arcana.Combo;
import com.jams.relicforge.core.arcana.Deck;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.ArcanaRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Arcana in the world (rf456, core.rite.ArcanaRite): the deck lives on the relic stack as JSON
 * ({@link #DECK}); casting draws a card (which flickers at what you aim at) or plays the hand, and a hit
 * or kill does the same for a deck that rolled those triggers. The panel page builds the deck from the
 * shards and Facsimile parts in the pack. The rules are all in core.arcana.ArcanaRules: this finds
 * targets and applies the effects through the same primitives payloads use.
 *
 * <p>Companions: the draw payload ({@link #drawFor}) draws for the deck you carry from any relic's hit,
 * and the wild_card modifier deals a joker into the deck for every relic carrying it ({@link #jokers}).
 */
public final class ArcanaService {
    private ArcanaService() {}

    /** On the relic stack: the deck as JSON (core.arcana.Deck). */
    public static final String DECK = "RelicArcana";

    /** Effects a played card may fire with no creature aimed at: they land where it aims, or on you. */
    private static final Set<String> NO_TARGET = Set.of("area", "teleport", "summon", "gravity_well", "revive", "flare", "restore",
            "weather", "time", "reveal");

    public static final RiteHandler HANDLER = new RiteHandler() {
        /** rf456: a press with nothing to do (a cut with one card left): no cast, nothing spent. */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            return ArcanaService.refusal(player, genome, action);
        }

        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
            if (stack.isEmpty()) return Targeting.Hit.none();
            Deck deck = deck(stack, ctx.genome(), rite, p);
            String action = PressBindings.taken(p, ctx.genome());
            int handMax = rite.integer("hand", ArcanaRules.HAND);
            if (action == null) action = deck.hand().size() >= handMax ? ArcanaRules.PLAY_ACTION : ArcanaRules.DRAW_ACTION;
            Aim aim = aim(ctx);
            switch (action) {
                case ArcanaRules.PLAY_ACTION -> play(ctx, p, stack, rite, deck, aim.target(), aim.point());
                case ArcanaRules.CUT_ACTION -> cut(p, stack, deck);
                default -> draw(ctx, p, stack, rite, deck, aim.target(), aim.point(), true);
            }
            return Targeting.Hit.none();
        }

        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (ctx.caster() instanceof ServerPlayer p) {
                ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
                if (stack.isEmpty()) return;
                Deck deck = deck(stack, ctx.genome(), rite, p);
                LivingEntity at = subject.isAlive() ? subject : null;
                // A full hand plays on what set it off; otherwise it draws (and the card flickers there).
                if (deck.hand().size() >= rite.integer("hand", ArcanaRules.HAND)) play(ctx, p, stack, rite, deck, at, subject.position());
                else draw(ctx, p, stack, rite, deck, at, subject.position(), true);
                return;
            }
            // A creature bearing a deck has no pack to build it from: it flickers a card of its own suit.
            if (!subject.isAlive()) return;
            List<Card> starter = ArcanaRules.starter(lead(ctx.genome()), ctx.genome().rarity(), false);
            Card c = starter.get(ctx.level().getRandom().nextInt(starter.size()));
            fire(ctx, ArcanaRules.flicker(c, rite.num("power", 1)), subject, subject.position(), List.of());
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            ItemStack stack = ThrallService.relicStack(player, genome.seed());
            Deck deck = stack.isEmpty() ? Deck.EMPTY : read(stack);
            return ArcanaRules.actions(deck.hand().size(), rite.integer("hand", ArcanaRules.HAND), rite.flag("peek"));
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            return ArcanaPanel.page(deck(stack, genome, rite, player), rite, genome.rarity(), offers(player.getInventory()), view);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            Deck before = deck(stack, genome, rite, player);
            List<ArcanaPanel.Offer> offers = offers(player.getInventory());
            ArcanaPanel.Result r = ArcanaPanel.apply(before, rite, genome.rarity(), offers, action, view, rng(player, "panel"), jokers(player));
            if (r.spent() != null && !spend(player.getInventory(), r.spent())) return; // gone from the pack since the page was built
            if (!r.deck().equals(before)) write(stack, r.deck());
            if (r.spent() != null) sound(player, SoundEvents.BOOK_PAGE_TURN, 0.8f);
        }
    };

    // --- the deck on the stack -------------------------------------------------------------------

    public static Deck read(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(DECK) ? Deck.EMPTY : Deck.fromJson(tag.getString(DECK));
    }

    public static void write(ItemStack stack, Deck deck) {
        stack.getOrCreateTag().putString(DECK, deck.toJson());
    }

    /** The relic's deck, dealing its starter deck the first time it's used. */
    public static Deck deck(ItemStack stack, RelicGenome genome, Rite rite, Player p) {
        Deck d = read(stack);
        if (d.dealt()) return d;
        d = Deck.dealt(ArcanaRules.starter(lead(genome), genome.rarity(), rite.flag("alone")), rng(p, "starter"));
        write(stack, d);
        return d;
    }

    private static String lead(RelicGenome g) {
        return g.elements().isEmpty() ? "" : g.elements().get(0);
    }

    private static SeededRandom rng(Player p, String label) {
        return new SeededRandom(p.getRandom().nextLong()).fork(label);
    }

    /** Jokers the bearer's deck deals in: one per relic they carry with the wild_card modifier. */
    public static int jokers(Player p) {
        int n = 0;
        for (RelicGenome g : SignatureService.equipped(p)) if (g.activeModifiers().contains("wild_card")) n++;
        return n;
    }

    private static void synced(Player p) {
        SpatialCore.get(p).ifPresent(SpatialCore::markContentsDirty);
    }

    // --- aiming ------------------------------------------------------------------------------------

    private record Aim(@Nullable LivingEntity target, Vec3 point) {}

    private static Aim aim(CastContext ctx) {
        Vec3 point = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), ctx.profile().range());
        List<LivingEntity> along = Targeting.alongRay(ctx, ctx.eye(), point);
        LivingEntity t = along.isEmpty() ? null : along.get(0);
        return new Aim(t, t != null ? t.position() : point);
    }

    // --- drawing and playing -------------------------------------------------------------------------

    /** Draws a card into the hand; with {@code flicker} it plays at once, a little, where the deck aims. */
    static void draw(CastContext ctx, ServerPlayer p, ItemStack stack, Rite rite, Deck deck, @Nullable LivingEntity target, Vec3 point,
                     boolean flicker) {
        int handMax = rite.integer("hand", ArcanaRules.HAND);
        Deck.Drawn d = deck.draw(rng(p, "draw"), handMax, jokers(p));
        if (d.card() == null) return; // a press that can't draw is refused before the cast ({@link #refusal})
        write(stack, d.deck());
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/arcana");
        synced(p);
        sound(p, d.reshuffled() ? SoundEvents.BOOK_PUT : SoundEvents.BOOK_PAGE_TURN, d.reshuffled() ? 0.9f : 1.2f);
        if (d.reshuffled()) p.displayClientMessage(Component.translatable("message.relicforge.arcana.reshuffled"), true);
        if (flicker) fire(ctx, ArcanaRules.flicker(d.card(), rite.num("power", 1)), target, point, List.of());
        Visuals.burst(ctx, point.add(0, 1, 0), 6);
        if (d.deck().hand().size() >= handMax) com.jams.relicforge.juice.Juice.sound(p, "draw_ready", 1f, 0.8f);
    }

    /** Plays the hand at the target: its combo, every strike, the majors after. */
    static void play(CastContext ctx, ServerPlayer p, ItemStack stack, Rite rite, Deck deck, @Nullable LivingEntity target, Vec3 point) {
        List<Card> hand = deck.handCards();
        if (hand.isEmpty()) return;
        ArcanaRules.Play play = ArcanaRules.play(hand, rite.num("power", 1));
        Deck after = deck.played();
        if (play.redeal()) {
            // The Wheel of Fortune: a fresh hand straight away.
            int handMax = rite.integer("hand", ArcanaRules.HAND), jokers = jokers(p);
            SeededRandom rng = rng(p, "wheel");
            for (int i = 0; i < handMax; i++) after = after.draw(rng.fork("d" + i), handMax, jokers).deck();
        }
        write(stack, after);
        synced(p);
        List<LivingEntity> chain = play.combo().kind().run() ? chain(ctx, target, point) : List.of();
        for (ArcanaRules.Strike s : play.strikes()) fire(ctx, s, target, point, chain);
        Visuals.ring(ctx, point, play.combo().kind() == Combo.Kind.HIGH ? 1.5 : 3.0);
        announce(p, play, hand);
        if (hand.stream().anyMatch(Card::isMajor)) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/arcana_mythic");
    }

    /** The stacked deck's cut: the top card goes to the bottom (a dry pile is shuffled back first). */
    static void cut(ServerPlayer p, ItemStack stack, Deck deck) {
        Deck from = deck.pile().isEmpty() ? deck.reshuffled(rng(p, "cut"), jokers(p)) : deck;
        Deck after = from.cut();
        if (after.equals(deck)) return; // refused before the cast ({@link #refusal})
        write(stack, after);
        synced(p);
        sound(p, SoundEvents.BOOK_PAGE_TURN, 0.7f);
    }

    /**
     * Why a press of an Arcana relic would do nothing, or null if it would do something: checked before the cast
     * (the handler's refusal), so a cut with one card left, or a draw with nothing left to draw, costs nothing.
     */
    @Nullable
    private static Component refusal(ServerPlayer p, RelicGenome genome, @Nullable String action) {
        Rite rite = genome.signature().rite();
        if (!rite.kind().equals(ArcanaRite.ID) || !rite.trigger().equals(Rite.CAST)) return null;
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (stack.isEmpty()) return null;
        Deck deck = read(stack);
        if (!deck.dealt()) return null; // the first press deals the starter deck
        int handMax = rite.integer("hand", ArcanaRules.HAND);
        if (action == null) action = deck.hand().size() >= handMax ? ArcanaRules.PLAY_ACTION : ArcanaRules.DRAW_ACTION;
        int left = deck.pile().isEmpty() ? deck.discards() + jokers(p) : deck.pile().size();
        return switch (action) {
            case ArcanaRules.PLAY_ACTION -> deck.hand().isEmpty() ? Component.translatable("message.relicforge.arcana.hand_empty") : null;
            case ArcanaRules.CUT_ACTION -> left < 2 ? Component.translatable("message.relicforge.arcana.cut_nothing") : null;
            case ArcanaRules.DRAW_ACTION -> left < 1 ? Component.translatable("message.relicforge.arcana.nothing_left") : null;
            default -> null;
        };
    }

    /** The target, then every foe near it nearest first: a run's cards leap along it. */
    private static List<LivingEntity> chain(CastContext ctx, @Nullable LivingEntity target, Vec3 point) {
        Vec3 from = target != null ? target.position() : point;
        List<LivingEntity> out = new ArrayList<>();
        if (target != null) out.add(target);
        List<LivingEntity> near = new ArrayList<>(Targeting.around(ctx, from, ArcanaRules.RUN_REACH));
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(from)));
        for (LivingEntity e : near) if (!out.contains(e) && Allies.foe(ctx.caster(), e)) out.add(e);
        return out;
    }

    /** One strike: its effects at its power, on its target (a run's slot, everything round it for trips). */
    private static void fire(CastContext ctx, ArcanaRules.Strike s, @Nullable LivingEntity target, Vec3 point, List<LivingEntity> chain) {
        if (s.effects().isEmpty() || s.power() <= 0) return;
        // Deeper: the cards' own hits don't set off this relic's rite again (no endless draws off a hit deck).
        CastContext c = ctx.deeper(s.power());
        LivingEntity t = target;
        if (s.slot() > 0 && !chain.isEmpty()) t = chain.get(s.slot() % chain.size());
        List<LivingEntity> on = new ArrayList<>();
        if (s.around()) {
            Vec3 at = t != null ? t.position() : point;
            for (LivingEntity e : Targeting.around(ctx, at, ArcanaRules.TRIPS_RADIUS)) if (Allies.foe(ctx.caster(), e)) on.add(e);
            if (t != null && !on.contains(t)) on.add(0, t);
        } else if (t != null) {
            on.add(t);
        }
        if (t != null && s.slot() > 0 && target != null && t != target) Visuals.line(ctx, target.position().add(0, 1, 0), t.position().add(0, 1, 0), 8);
        for (EffectSpec e : s.effects()) {
            String who = e.target();
            if (who.equals("self") || who.equals("allies")) {
                EffectPrimitives.apply(c, e, null, ctx.feet());
            } else if (on.isEmpty()) {
                if (NO_TARGET.contains(e.type())) EffectPrimitives.apply(c, e, null, point);
            } else {
                for (LivingEntity x : on) {
                    if (!x.isAlive() || !Allies.pvp(ctx.caster(), x)) continue;
                    if (on.size() > 1) x.invulnerableTime = 0;
                    EffectPrimitives.apply(c, e, x, x.position());
                }
            }
        }
    }

    /** A combo worth naming gets a banner; any hand a chime. */
    private static void announce(ServerPlayer p, ArcanaRules.Play play, List<Card> hand) {
        boolean majors = hand.stream().anyMatch(Card::isMajor);
        Combo.Kind kind = play.combo().kind();
        if (kind.ordinal() < Combo.Kind.PAIR.ordinal() && !majors) {
            sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1.1f);
            return;
        }
        MutableComponent line = Component.empty();
        for (int i = 0; i < hand.size(); i++) {
            if (i > 0) line.append("  ");
            Card c = hand.get(i);
            line.append(Component.literal(c.face()).withStyle(s -> s.withColor(c.color())));
        }
        line.append(Component.literal("  x" + String.format(java.util.Locale.ROOT, "%.2f", play.multiplier())));
        Component title = majors && kind.ordinal() < Combo.Kind.PAIR.ordinal()
                ? Component.translatable(hand.stream().filter(Card::isMajor).findFirst().get().nameKey())
                : Component.translatable(ArcanaPanel.comboKey(kind));
        int rgb = majors ? 0xF2C14E : play.combo().suit() != null ? play.combo().suit().color() : 0xE8DCC0;
        com.jams.relicforge.juice.Juice.banner(p, title, line, rgb, "banner");
    }

    // --- the companions --------------------------------------------------------------------------

    /**
     * The draw payload (primitive draw_card): the caster's deck (the first relic they carry with the arcana
     * rite) draws a card, which flickers at what was hit. Nothing without a deck, or with a full hand.
     */
    public static void drawFor(CastContext ctx, @Nullable LivingEntity target, Vec3 point) {
        if (!(ctx.caster() instanceof ServerPlayer p) || ctx.depth() > 0) return;
        for (RelicGenome g : SignatureService.equipped(p)) {
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(ArcanaRite.ID)) continue;
            ItemStack stack = ThrallService.relicStack(p, g.seed());
            if (stack.isEmpty()) continue;
            Deck deck = deck(stack, g, rite, p);
            if (deck.hand().size() >= rite.integer("hand", ArcanaRules.HAND)) return;
            draw(CastContext.of(p, g, 1.0), p, stack, rite, deck, target, point, true);
            return;
        }
    }

    // --- the pack --------------------------------------------------------------------------------

    /** What in the pack would make a card: shards by rarity and element, Facsimile parts by kind, Kernel shards (rf594). */
    public static List<ArcanaPanel.Offer> offers(Inventory inv) {
        Map<String, ArcanaPanel.Offer> out = new LinkedHashMap<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            ArcanaPanel.Offer o = offer(s);
            if (o == null) continue;
            ArcanaPanel.Offer had = out.get(o.key());
            out.put(o.key(), had == null ? o : new ArcanaPanel.Offer(o.key(), o.rarity(), o.element(), o.part(), had.count() + o.count()));
        }
        return new ArrayList<>(out.values());
    }

    @Nullable
    private static ArcanaPanel.Offer offer(ItemStack s) {
        if (s.getItem() instanceof RelicShardItem) {
            Rarity r = RelicShardItem.rarity(s).orElse(null);
            if (r == null) return null;
            return ArcanaPanel.Offer.shard(r, shardElement(s), s.getCount());
        }
        if (s.is(com.jams.relicforge.registry.ModItems.HEGEMON_KERNEL_SHARD.get())) return ArcanaPanel.Offer.kernel(s.getCount());
        String part = part(s);
        return part == null ? null : ArcanaPanel.Offer.part(part, s.getCount());
    }

    /** The first element among a shard's affinities ("element:fire"), or "". */
    private static String shardElement(ItemStack s) {
        for (String a : RelicShardItem.affinity(s)) if (a.startsWith("element:")) return a.substring("element:".length());
        return "";
    }

    /** A Facsimile part item's part ("relicforge:facsimile_fang" is "fang"), if it makes a card. */
    @Nullable
    private static String part(ItemStack s) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.getItem());
        if (id == null || !id.getNamespace().equals(com.jams.relicforge.RelicForge.MODID) || !id.getPath().startsWith("facsimile_")) return null;
        String part = id.getPath().substring("facsimile_".length());
        return ArcanaRules.PARTS.containsKey(part) ? part : null;
    }

    /** Takes one of {@code o} out of the pack; false if there's none left. */
    private static boolean spend(Inventory inv, ArcanaPanel.Offer o) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            ArcanaPanel.Offer here = offer(s);
            if (here != null && here.key().equals(o.key())) {
                s.shrink(1);
                inv.setChanged();
                return true;
            }
        }
        return false;
    }

    /** A sound at the player, heard by those near. */
    private static void sound(ServerPlayer p, net.minecraft.sounds.SoundEvent sound, float pitch) {
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, 0.8f, pitch);
    }
}
