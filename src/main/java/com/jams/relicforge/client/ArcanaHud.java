package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.arcana.ArcanaService;
import com.jams.relicforge.core.arcana.ArcanaPanel;
import com.jams.relicforge.core.arcana.ArcanaRules;
import com.jams.relicforge.core.arcana.Card;
import com.jams.relicforge.core.arcana.Combo;
import com.jams.relicforge.core.arcana.Deck;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.ArcanaRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * The Arcana hand (rf456): while the picked core relic is a deck, its hand sits to the right of the hotbar as
 * small cards, each its rank and suit pip in the suit's colour (a trump gilded, a major in gold), with empty
 * places for the cards still to come, what the hand makes over it ("Pair x1.6"), and, with the stacked deck,
 * the next card face up beside it. Read straight off the relic stack's NBT, which the core sends after every draw.
 * A hand just played stays a moment, fading, with what it made, so a play reads as one.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ArcanaHud {
    private ArcanaHud() {}

    static final int CARD_W = 15, CARD_H = 21, GAP = 3;
    /** Right of the hotbar, clear of the attack indicator and a left-handed offhand slot. */
    static final int FROM_CENTRE = 91 + 29 + 4;
    /** How long a played hand lingers, fading, in ms. */
    static final long PLAYED_MS = 1600;

    /** The last stack read: its relic tag (by identity: a new stack arrives with every core sync), the deck text, and what was worked out from them. */
    private static Object relicTag = null;
    private static String json = null;
    private static Rite rite = Rite.NONE;
    private static Deck deck = Deck.EMPTY;
    private static Combo combo = Combo.NONE;
    private static double multiplier = 1;
    /** The hand last played (it lingers a moment), what it made, and when it went. */
    private static List<Card> played = List.of();
    private static Combo playedCombo = Combo.NONE;
    private static double playedMultiplier = 1;
    private static long playedAt = Long.MIN_VALUE;

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "arcana_hand", ArcanaHud::render);
    }

    private static boolean read(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        CompoundTag tag = stack.getTag();
        if (tag == null) return false;
        Object root = tag.get(RelicNbt.ROOT);
        if (root == null) return false;
        String text = tag.contains(ArcanaService.DECK) ? tag.getString(ArcanaService.DECK) : "";
        if (root != relicTag) {
            relicTag = root;
            json = null;
            RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
            rite = g == null ? Rite.NONE : g.signature().rite();
        }
        if (!rite.kind().equals(ArcanaRite.ID)) return false;
        if (!text.equals(json)) {
            boolean same = json != null;
            json = text;
            Deck was = deck;
            deck = Deck.fromJson(text);
            // The hand went from held to nothing with the same deck: it was played (a panel shuffle also empties it).
            if (same && !was.hand().isEmpty() && deck.hand().isEmpty() && was.cards().equals(deck.cards())) {
                played = was.handCards();
                playedCombo = combo;
                playedMultiplier = multiplier;
                playedAt = net.minecraft.Util.getMillis();
            }
            List<Card> hand = deck.handCards();
            combo = ArcanaRules.combo(hand);
            multiplier = ArcanaRules.multiplier(hand, combo);
        }
        return true;
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) return;
        if (!read(ClientCoreState.stack(ClientCoreState.selected))) return;
        Font font = mc.font;
        int handMax = rite.integer("hand", ArcanaRules.HAND);
        boolean peek = rite.flag("peek") && deck.next() != null;
        // On a narrow screen the row slides left (never onto the hotbar) rather than off the edge.
        int rowW = handMax * (CARD_W + GAP) - GAP + (peek ? 4 + CARD_W : 0);
        int x = Math.max(width / 2 + 91 + 2, Math.min(width / 2 + FROM_CENTRE, width - rowW - 2)), y = height - CARD_H - 1;
        List<Card> hand = deck.handCards();
        long since = net.minecraft.Util.getMillis() - playedAt;
        boolean lingering = hand.isEmpty() && !played.isEmpty() && since >= 0 && since < PLAYED_MS;
        float fade = lingering ? 1 - since / (float) PLAYED_MS : 0;
        for (int i = 0; i < handMax; i++) {
            int cx = x + i * (CARD_W + GAP);
            if (i < hand.size()) card(g, font, cx, y, hand.get(i), 1f);
            else if (lingering && i < played.size()) card(g, font, cx, y - Math.round((1 - fade) * 6), played.get(i), fade);
            else slot(g, cx, y);
        }
        if (peek) card(g, font, x + handMax * (CARD_W + GAP) + 4, y + 3, deck.next(), 0.55f);
        Component label = null;
        int colour = 0x8A8070;
        if (hand.size() >= 2 || lingering) {
            Combo c = lingering ? playedCombo : combo;
            label = Component.translatable(ArcanaPanel.comboKey(c.kind()))
                    .append(String.format(java.util.Locale.ROOT, " x%.2f", lingering ? playedMultiplier : multiplier));
            colour = c.suit() != null ? c.suit().color() : c.kind() == Combo.Kind.HIGH ? 0xA09880 : 0xF2C14E;
        } else if (peek && hand.isEmpty()) {
            // The stacked deck's cut is only there with an empty hand: say so where the hand is.
            label = Component.translatable("hud.relicforge.arcana.cut");
        } else if (deck.dealt()) {
            label = Component.literal(deck.pile().size() + " / " + deck.cards().size());
        }
        if (label != null) {
            int lx = Math.max(width / 2 + 91 + 2, Math.min(x, width - font.width(label) - 2));
            g.drawString(font, label, lx, y - 10, a(0xFF, lingering ? fade : 1) | colour, true);
        }
    }

    /** An empty place in the hand. */
    private static void slot(GuiGraphics g, int x, int y) {
        g.renderOutline(x, y, CARD_W, CARD_H, 0x60C8A050);
    }

    /** A card face: a dark ground in a brass frame (gold for a trump or major), the face text in the card's colour, at {@code alpha}. */
    private static void card(GuiGraphics g, Font font, int x, int y, Card c, float alpha) {
        int frame = c.isMajor() || c.trump() ? 0xF2C14E : 0x7A5A2E;
        g.fill(x, y, x + CARD_W, y + CARD_H, a(0xE0, alpha) | 0x201810);
        g.renderOutline(x, y, CARD_W, CARD_H, a(0xFF, alpha) | frame);
        String face = c.face();
        float scale = font.width(face) > CARD_W - 2 ? (CARD_W - 2f) / font.width(face) : 1f;
        g.pose().pushPose();
        g.pose().translate(x + CARD_W / 2f, y + CARD_H / 2f - 4 * scale, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, face, -font.width(face) / 2, 0, a(0xFF, alpha) | c.color(), true);
        g.pose().popPose();
    }

    /** {@code full} alpha scaled by {@code alpha}, in the top byte (never so low the font drops it). */
    private static int a(int full, float alpha) {
        return Math.max(0x10, Math.round(full * Math.min(1, alpha))) << 24;
    }
}
