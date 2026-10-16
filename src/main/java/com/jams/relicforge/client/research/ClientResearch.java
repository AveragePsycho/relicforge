package com.jams.relicforge.client.research;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactTooltip;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.research.Conduct;
import com.jams.relicforge.core.research.Finding;
import com.jams.relicforge.core.research.ResearchPage;
import com.jams.relicforge.core.research.TitleMark;
import com.jams.relicforge.core.research.TitleProfile;
import com.jams.relicforge.core.research.TitleTheme;
import com.jams.relicforge.core.research.Writeup;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraftforge.registries.ForgeRegistries;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.research.ResearchData;
import com.jams.relicforge.research.Writeups;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Research (rf398) on the client: the local player's worn titles (their loadout), everyone's shown titles, the toasts. */
public final class ClientResearch {
    private ClientResearch() {}

    private static List<Title> worn = List.of();
    private static final Map<UUID, String> NAMES = new HashMap<>();

    public static void handle(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        switch (t.getString("Kind")) {
            case "toast" -> {
                Grade g = Grade.byId(t.getString("Grade"));
                if (g == null) return;
                Component title = t.contains("Title") ? Component.translatable(t.getBoolean("Grown") ? "research.relicforge.toast.grown"
                        : "research.relicforge.toast.title", t.getString("Title")) : null;
                mc.getToasts().addToast(new ResearchToast(g, Writeups.of(t.getString("Deed")), title, t.getBoolean("Owed")));
            }
            case "self" -> {
                List<Title> l = new ArrayList<>();
                for (Tag x : t.getList("Worn", Tag.TAG_COMPOUND)) {
                    Title ti = ResearchData.title((CompoundTag) x);
                    if (ti != null) l.add(ti);
                }
                worn = List.copyOf(l);
            }
            case "names" -> {
                CompoundTag n = t.getCompound("Names");
                for (String k : n.getAllKeys()) {
                    try {
                        UUID id = UUID.fromString(k);
                        String s = n.getString(k);
                        if (s.isEmpty()) NAMES.remove(id);
                        else NAMES.put(id, s);
                        if (mc.level != null) {
                            Player p = mc.level.getPlayerByUUID(id);
                            if (p != null) p.refreshDisplayName();
                        }
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            default -> { }
        }
    }

    /** The local player's worn titles (empty for anyone else: the client only knows its own). */
    public static List<Title> worn(Player p) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && p.getUUID().equals(mc.player.getUUID()) ? worn : List.of();
    }

    /** The title shown after a player's name here, or null; other players' are hidden when the setting says so. */
    public static String nameTitle(Player p) {
        Minecraft mc = Minecraft.getInstance();
        boolean self = mc.player != null && p.getUUID().equals(mc.player.getUUID());
        if (!self && !ClientConfig.showTitles()) return null;
        return NAMES.get(p.getUUID());
    }

    /**
     * The Ledger's Research and Titles pages in words (the book draws offline, so the client translates for it):
     * write-ups and places of the Findings, each title's deed and conduct, and its boon and quirk lines.
     */
    public static ResearchPage words(ResearchPage r) {
        Map<String, String> w = new HashMap<>();
        Map<String, List<ResearchPage.Line>> lines = new HashMap<>();
        for (int i = 0; i < r.findings().size(); i++) {
            Finding f = r.findings().get(i);
            w.put("f" + i, Writeups.of(Writeup.of(f)).getString());
            w.put("p" + i, Writeups.place(f.place()).getString());
        }
        for (Title t : r.titles()) {
            if (!t.deed().isEmpty()) w.put("t:" + t.key(), Writeups.of(t.deed()).getString());
            TitleTheme theme = RelicContent.titles().get(t.theme());
            if (theme == null) continue;
            Conduct c = Conduct.byId(theme.conduct());
            if (c != null) w.put("c:" + t.key(), Component.translatable(c.langKey()).getString());
            lines.put(t.key(), lines(t, theme));
        }
        return r.withWords(w, lines);
    }

    /** A title's boon as artifact lines, then each quirk's sentence (and its numbers, if it has any). */
    static List<ResearchPage.Line> lines(Title t, TitleTheme theme) {
        List<ResearchPage.Line> out = new ArrayList<>();
        ArtifactProfile p = TitleProfile.of(t, theme, true);
        if (p == null) return out;
        boolean hasBoon = t.boon() >= 0 && t.boon() < theme.boons().size();
        for (int i = 0; i < p.affixes().size(); i++) {
            ArtifactProfile.Rolled r = p.affixes().get(i);
            boolean boon = hasBoon && i == 0;
            if (!boon) {
                int q = t.quirks().get(i - (hasBoon ? 1 : 0));
                String text = q >= 0 && q < theme.quirks().size() ? theme.quirks().get(q).text() : "";
                if (!text.isEmpty()) for (String l : wrap(Component.translatable(text).getString())) out.add(new ResearchPage.Line(l, false));
            }
            List<Component> tip = new ArrayList<>();
            for (ArtifactProfile.Line l : r.stats()) tip.add(ArtifactTooltip.stat(l));
            for (ProfileModifier m : r.modifiers()) tip.add(ArtifactTooltip.modifier(m));
            for (MotifRule rule : r.rules())
                ArtifactTooltip.rule(rule, p.relic(), r.affix().kind() == ArtifactAffix.Kind.RELIC, ChatFormatting.GOLD, tip);
            for (Component c : tip) for (String l : wrap((boon ? "" : "  ") + c.getString())) out.add(new ResearchPage.Line(l, boon));
            if (i == 0) marks(t, theme, out);
        }
        if (p.affixes().isEmpty()) marks(t, theme, out);
        return out;
    }

    /** rf401: a title's marks, "+24% fire damage", "-18% damage taken from undead", "+21% Max Health". */
    static void marks(Title t, TitleTheme theme, List<ResearchPage.Line> out) {
        for (TitleMark.Worn m : TitleMark.of(t, theme)) out.add(new ResearchPage.Line(mark(m).getString(), true));
    }

    public static Component mark(TitleMark.Worn m) {
        long pct = Math.round(m.share() * 100);
        String amount = (pct >= 0 ? "+" : "") + pct + "%";
        String of = m.of();
        return switch (m.kind()) {
            case ATTRIBUTE -> {
                ResourceLocation id = ResourceLocation.tryParse(of);
                Attribute a = id == null ? null : ForgeRegistries.ATTRIBUTES.getValue(id);
                yield Component.translatable("title.relicforge.mark.attribute", amount,
                        a == null ? Component.literal(of) : Component.translatable(a.getDescriptionId()));
            }
            case DEALT -> of.startsWith("vs:") ? Component.translatable("title.relicforge.mark.dealt_vs", amount, foe(of.substring(3)))
                    : Component.translatable("title.relicforge.mark.dealt", amount, damageKind(of));
            case TAKEN -> of.startsWith("from:") ? Component.translatable("title.relicforge.mark.taken_from", amount, foe(of.substring(5)))
                    : Component.translatable("title.relicforge.mark.taken", amount, damageKind(of));
        };
    }

    private static Component damageKind(String of) {
        if (TitleMark.KINDS.contains(of)) return Component.translatable("title.relicforge.mark.kind." + of);
        ResourceLocation id = ResourceLocation.tryParse(of);
        return Component.literal(id == null ? of : id.getPath().replace('_', ' '));
    }

    private static Component foe(String tag) {
        return Component.translatableWithFallback("title.relicforge.mark.foe." + tag.replace(':', '.'), tag.replace('_', ' '));
    }

    private static List<String> wrap(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > 58) {
                out.add(line.toString());
                line = new StringBuilder("  ");
            }
            if (line.length() > 0 && !line.toString().isBlank()) line.append(' ');
            line.append(word);
        }
        if (!line.toString().isBlank()) out.add(line.toString());
        return out;
    }

    public static void clear() {
        worn = List.of();
        NAMES.clear();
    }
}
