package com.jams.relicforge.client.archivist.writing;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.archivist.writing.WritingOpenPacket;
import com.jams.relicforge.archivist.writing.WritingService;
import com.jams.relicforge.archivist.writing.WritingSubmitPacket;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.archivist.writing.ArtifactWriting;
import com.jams.relicforge.core.archivist.writing.RelicWriting;
import com.jams.relicforge.core.archivist.writing.WritingDraft;
import com.jams.relicforge.core.archivist.writing.WritingSheet;
import com.jams.relicforge.core.archivist.writing.WritingView;
import com.jams.relicforge.core.archivist.writing.WritingWords;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Document family. Original Ink and Vellum on screen (the Archivist finale, section 8): {@link WritingView} drawn through the guide's
 * canvas, shrunk to fit small windows. Every change is read through the rules here at once ({@link RelicWriting},
 * {@link ArtifactWriting}), so what's shown is what the server will take; the right-hand column is the piece's real
 * tooltip with its full explanation, and hovering an option shows the piece written with it. A draft is kept while the
 * seed it was drawn on holds, so closing the screen loses nothing.
 */
public class WritingScreen extends Screen {
    /** Drafts kept between openings, by kind, while their seed holds. */
    private static final Map<WritingDraft.Kind, WritingDraft> KEPT = new EnumMap<>(WritingDraft.Kind.class);

    private final WritingDraft.Kind kind;
    private final RelicWriting relics = new RelicWriting(RelicContent.pool());
    private final ArtifactWriting artifacts = new ArtifactWriting(RelicContent.artifacts());
    private final WritingView view;
    private WritingDraft draft;
    private float uiScale = 1;
    private int px, py;
    private String previewKey = null;

    private WritingScreen(WritingOpenPacket open) {
        super(Component.translatable(open.kind() == WritingDraft.Kind.RELIC ? "item.relicforge.original_ink" : "item.relicforge.vellum"));
        kind = open.kind();
        WritingDraft kept = KEPT.get(kind);
        if (kept != null && kept.seed() == open.seed()) {
            draft = kept;
        } else {
            // A blank leaf starts at the top: Mythic (and a Perfect piece). Everything can be written down from there.
            draft = WritingDraft.blank(kind, open.seed()).with("rank", "mythic");
            if (kind == WritingDraft.Kind.ARTIFACT) draft = draft.with(ArtifactWriting.QUALITY, "perfect");
        }
        WritingWords words = new WritingWords(k -> Language.getInstance().has(k) ? Language.getInstance().getOrDefault(k) : null,
                RelicContent.artifacts());
        WritingSheet sheet = resolve(draft);
        draft = sheet.draft();
        view = new WritingView(kind, words, sheet, open.count());
        refresh();
    }

    /** A packet from the server: open the writing, say a draft was refused, or close it once written. */
    public static void receive(WritingOpenPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        WritingScreen open = mc.screen instanceof WritingScreen w && w.kind == msg.kind() ? w : null;
        switch (msg.state()) {
            case OPEN -> {
                if (open != null && open.draft.seed() == msg.seed()) open.view.ink(msg.count());
                else mc.setScreen(new WritingScreen(msg));
            }
            case REFUSED -> {
                if (open == null) return;
                open.view.ink(msg.count());
                open.view.status(Component.translatable("message.relicforge.writing.refused").getString());
                if (open.draft.seed() != msg.seed()) open.reseed(msg.seed());
            }
            case WRITTEN -> {
                KEPT.remove(msg.kind());
                if (open != null) {
                    open.spent = true;
                    open.onClose();
                }
            }
        }
    }

    private WritingSheet resolve(WritingDraft d) {
        return kind == WritingDraft.Kind.RELIC ? relics.resolve(d) : artifacts.resolve(d);
    }

    /** The server dealt a new seed (the old one was spent elsewhere): the same choices on it. */
    private void reseed(long seed) {
        draft = new WritingDraft(kind, seed, draft.values());
        apply(null);
    }

    @Override
    protected void init() {
        uiScale = Math.min(1f, Math.min((width - 8) / (float) WritingView.W, (height - 8) / (float) WritingView.H));
        int w = (int) Math.ceil(width / uiScale), h = (int) Math.ceil(height / uiScale);
        px = (w - WritingView.W) / 2;
        py = (h - WritingView.H) / 2;
    }

    @Override
    public void tick() {
        view.tick();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Set once the draft is written, so closing does not keep it. */
    private boolean spent;

    /** Called however the screen goes (closed, or replaced by another), so the draft is kept either way. */
    @Override
    public void removed() {
        if (!spent) KEPT.put(kind, draft);
        super.removed();
    }

    // --- input ------------------------------------------------------------------------------------------------------

    private double vx(double x) {
        return x / uiScale - px;
    }

    private double vy(double y) {
        return y / uiScale - py;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0) {
            WritingView.Action a = view.click(vx(x), vy(y));
            boolean inside = vx(x) >= 0 && vy(y) >= 0 && vx(x) < WritingView.W && vy(y) < WritingView.H;
            if (a != null) {
                act(a);
                return true;
            }
            if (inside) return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        WritingView.Action a = view.drag(vx(x), vy(y));
        if (a != null) {
            draft = draft.with(a.line(), a.value());
            apply(null);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        view.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        view.scroll(vx(x), vy(y), delta);
        return true;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        WritingView.Action a = view.typed(c);
        if (a != null) {
            draft = draft.with(a.line(), a.value());
            apply(null);
            return true;
        }
        return super.charTyped(c, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        WritingView.Action a = switch (key) {
            case GLFW.GLFW_KEY_BACKSPACE -> view.backspace(hasControlDown());
            case GLFW.GLFW_KEY_UP -> view.arrow(0, -1);
            case GLFW.GLFW_KEY_DOWN -> view.arrow(0, 1);
            case GLFW.GLFW_KEY_LEFT -> view.arrow(-1, 0);
            case GLFW.GLFW_KEY_RIGHT -> view.arrow(1, 0);
            default -> null;
        };
        if (a != null) {
            act(a);
            return true;
        }
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) return true;
        // While the name is being typed, keys are letters, not the screen's own (the inventory key, say).
        if (view.typing() && key != GLFW.GLFW_KEY_ESCAPE) return true;
        return super.keyPressed(key, scan, modifiers);
    }

    private void act(WritingView.Action a) {
        Minecraft mc = Minecraft.getInstance();
        if (a.kind() == WritingView.Action.Kind.WRITE) {
            ModNetwork.CHANNEL.sendToServer(new WritingSubmitPacket(draft));
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ArchivistSounds.PAGES, 0.7f, 0.8f));
            return;
        }
        draft = draft.with(a.line(), a.value());
        WritingSheet.Line l = view.sheet().line(a.line());
        boolean typing = l != null && l.form() == WritingSheet.Form.TEXT;
        if (!typing) UiSounds.click(1.4f, 0.35f);
        apply(a);
    }

    /** Reads the draft through the rules, hands the view its new sheet, and works out the preview again. */
    private void apply(WritingView.Action a) {
        WritingSheet sheet = resolve(draft);
        draft = sheet.draft();
        view.status("");
        view.setSheet(sheet);
        if (a != null) view.applied();
        refresh();
    }

    private void refresh() {
        if (kind == WritingDraft.Kind.RELIC) {
            view.defaultName(relics.defaultName(draft));
            int k = (int) Math.round(draft.number(RelicWriting.SIGNATURE, 0));
            view.signatureName(relics.signature(draft, k).map(s -> s.name()).orElse(""));
        } else {
            view.defaultName(artifacts.defaultName(draft));
        }
        previewKey = null;
    }

    // --- the preview ------------------------------------------------------------------------------------------------

    /** The piece as written, with the hovered option tried on it if there is one. */
    private void updatePreview() {
        String hovered = view.hovered();
        String line = view.selected();
        String key = draft.values() + "|" + line + "=" + hovered;
        if (key.equals(previewKey)) return;
        previewKey = key;
        WritingDraft d = hovered.isEmpty() ? draft : draft.with(line, hovered);
        ItemStack stack = ItemStack.EMPTY;
        RelicGenome relic = null;
        if (kind == WritingDraft.Kind.RELIC) {
            Optional<RelicGenome> g = relics.preview(d);
            if (g.isPresent()) {
                relic = g.get();
                stack = RelicNbt.toStack(relic);
            }
        } else {
            stack = artifacts.preview(d).map(ArtifactNbt::toStack).orElse(ItemStack.EMPTY);
        }
        if (stack.isEmpty()) {
            view.preview(List.of());
            return;
        }
        stack.getOrCreateTag().putBoolean(WritingService.HAND, true);
        Minecraft mc = Minecraft.getInstance();
        List<Component> lines = new ArrayList<>(stack.getTooltipLines(mc.player, TooltipFlag.NORMAL));
        if (relic != null) {
            // The whole explanation, always: the writer is choosing by it (the item hides it behind shift).
            String hint = Component.translatable("tooltip.relicforge.explain_hint").getString();
            String header = Component.translatable("tooltip.relicforge.explain_header").getString();
            boolean shown = lines.stream().anyMatch(c -> c.getString().equals(header));
            lines.removeIf(c -> c.getString().equals(hint));
            if (!shown) {
                lines.add(Component.translatable("tooltip.relicforge.explain_header").withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE));
                for (PowerExplainer.Line pl : PowerExplainer.explain(relic, RelicContent.pool(), 1)) {
                    Object[] args = pl.args().stream().map(RelicItem::argument).toArray();
                    lines.add(Component.literal("• " + com.jams.relicforge.client.KeyText.fill(Component.translatable(pl.key(), args).getString())).withStyle(ChatFormatting.GRAY));
                }
                RelicItem.explainSignature(relic, lines);
                RelicItem.explainRank(relic, lines);
            }
        }
        view.preview(wrap(lines, WritingView.PREVIEW_WIDTH - 8));
    }

    /** Tooltip lines re-broken to the preview column, each keeping its colour. */
    private static List<WritingView.PreviewLine> wrap(List<Component> lines, int width) {
        Font font = Minecraft.getInstance().font;
        List<WritingView.PreviewLine> out = new ArrayList<>();
        for (Component c : lines) {
            int rgb = colour(c);
            String text = c.getString();
            if (text.isBlank()) {
                out.add(new WritingView.PreviewLine("", rgb));
                continue;
            }
            for (FormattedText part : font.getSplitter().splitLines(text, width, Style.EMPTY)) out.add(new WritingView.PreviewLine(part.getString(), rgb));
        }
        return out;
    }

    /** A line's colour: its own, else its first coloured part's, else tooltip grey. */
    private static int colour(Component c) {
        TextColor own = c.getStyle().getColor();
        if (own != null) return own.getValue();
        for (Component s : c.getSiblings()) {
            if (s.getStyle().getColor() != null) return s.getStyle().getColor().getValue();
        }
        return com.jams.relicforge.core.archivist.writing.WritingView.TOOLTIP_GREY;
    }

    // --- drawing ------------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int rawX, int rawY, float partialTick) {
        renderBackground(g);
        g.pose().pushPose();
        g.pose().scale(uiScale, uiScale, 1);
        double mx = rawX / uiScale, my = rawY / uiScale;
        GuiCanvas canvas = new GuiCanvas(g, mx, my, uiScale);
        view.draw(canvas, px, py, mx, my);
        updatePreview();
        canvas.drawTooltip((int) Math.ceil(width / uiScale));
        g.pose().popPose();
    }
}
