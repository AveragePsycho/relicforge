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
 * The Arcana hand (rf443): while the picked core relic is a deck, its hand sits to the right of the hotbar as
 * small cards, each its rank and suit pip in the suit's colour (a trump gilded, a major in gold), with empty
 * places for the cards still to come, what the hand makes over it ("Pair x1.6"), and, with the stacked deck,
 * the next card face up beside it. Read straight off the relic stack's NBT, which the core sends after every draw.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ArcanaHud {
    private ArcanaHud() {}

    static final int CARD_W = 15, CARD_H = 21, GAP = 3;
    /** Right of the hotbar, clear of the attack indicator. */
    static final int FROM_CENTRE = 91 + 26;

    /** The last stack read: its relic tag (by identity: a new stack arrives with every core sync), the deck text, and what was worked out from them. */
    private static Object relicTag = null;
    private static String json = null;
    private static Rite rite = Rite.NONE;
    private static Deck deck = Deck.EMPTY;
    private static Combo combo = Combo.NONE;
    private static double multiplier = 1;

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
            json = text;
            deck = Deck.fromJson(text);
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
        int x = width / 2 + FROM_CENTRE, y = height - CARD_H - 1;
        List<Card> hand = deck.handCards();
        for (int i = 0; i < handMax; i++) {
            int cx = x + i * (CARD_W + GAP);
            if (i < hand.size()) card(g, font, cx, y, hand.get(i), false);
            else slot(g, cx, y);
        }
        if (rite.flag("peek") && deck.next() != null) card(g, font, x + handMax * (CARD_W + GAP) + 4, y + 3, deck.next(), true);
        if (hand.size() >= 2) {
            Component makes = Component.translatable(ArcanaPanel.comboKey(combo.kind()))
                    .append(String.format(java.util.Locale.ROOT, " x%.2f", multiplier));
            int colour = combo.suit() != null ? combo.suit().color() : combo.kind() == Combo.Kind.HIGH ? 0xA09880 : 0xF2C14E;
            g.drawString(font, makes, x, y - 10, 0xFF000000 | colour, true);
        } else if (deck.dealt()) {
            g.drawString(font, deck.pile().size() + " / " + deck.cards().size(), x, y - 10, 0xFF8A8070, true);
        }
    }

    /** An empty place in the hand. */
    private static void slot(GuiGraphics g, int x, int y) {
        g.renderOutline(x, y, CARD_W, CARD_H, 0x60C8A050);
    }

    /** A card face: a parchment ground in a brass frame, the face text in the card's colour. */
    private static void card(GuiGraphics g, Font font, int x, int y, Card c, boolean dim) {
        int frame = c.isMajor() || c.trump() ? 0xFFF2C14E : 0xFF7A5A2E;
        g.fill(x, y, x + CARD_W, y + CARD_H, dim ? 0xA0141008 : 0xE0201810);
        g.renderOutline(x, y, CARD_W, CARD_H, dim ? 0x80705030 : frame);
        String face = c.face();
        float scale = font.width(face) > CARD_W - 2 ? (CARD_W - 2f) / font.width(face) : 1f;
        g.pose().pushPose();
        g.pose().translate(x + CARD_W / 2f, y + CARD_H / 2f - 4 * scale, 0);
        g.pose().scale(scale, scale, 1);
        int colour = (dim ? 0x90000000 : 0xFF000000) | c.color();
        g.drawString(font, face, -font.width(face) / 2, 0, colour, true);
        g.pose().popPose();
    }
}
