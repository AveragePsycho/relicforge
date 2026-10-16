package com.jams.relicforge.client.pocket;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.artifact.ArtifactTooltip;
import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactNames;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.pocket.PocketFacets;
import com.jams.relicforge.core.pocket.PocketFacets.Facet;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/** Reads what the Pocket's search can match out of a pile's item, in the player's own language. */
public final class Facets {
    private Facets() {}

    public static PocketFacets of(ItemStack stack, boolean kept) {
        PocketFacets.Builder b = PocketFacets.builder(stack.getHoverName().getString()).kept(kept);
        RelicShardItem.rarity(stack).ifPresent(r -> b.rarity(r.ordinal()));
        for (String a : RelicShardItem.affinity(stack)) b.add(Facet.AFFINITY, a, RelicShardItem.affinityName(a).getString());
        RelicNbt.fromStack(stack).ifPresent(g -> relic(b, g));
        ArtifactNbt.fromStack(stack).ifPresent(g -> artifact(b, stack, g));
        return b.build();
    }

    private static void relic(PocketFacets.Builder b, RelicGenome g) {
        b.rarity(g.rarity().ordinal()).level(g.level());
        add(b, Facet.DELIVERY, AxisType.DELIVERY, List.of(g.delivery()));
        add(b, Facet.FORM, AxisType.FORM, List.of(g.form()));
        add(b, Facet.PAYLOAD, AxisType.PAYLOAD, g.payloads());
        add(b, Facet.MOTIF, AxisType.MOTIF, g.activeMotifs());
        add(b, Facet.MODIFIER, AxisType.MODIFIER, g.modifiers());
        add(b, Facet.ELEMENT, AxisType.ELEMENT, g.elements());
        add(b, Facet.ROLE, AxisType.ROLE, g.roles());
    }

    private static void add(PocketFacets.Builder b, Facet f, AxisType axis, List<String> ids) {
        for (String id : ids) if (id != null && !id.isEmpty()) b.add(f, id, RelicItem.entry(axis, id).getString());
    }

    private static void artifact(PocketFacets.Builder b, ItemStack stack, ArtifactGenome g) {
        b.rarity(g.rarity().ordinal());
        if (!g.element().isEmpty()) b.add(Facet.ELEMENT, g.element(), RelicItem.entry(AxisType.ELEMENT, g.element()).getString());
        try {
            ArtifactProfile p = ArtifactNbt.profile(stack);
            b.add(Facet.MATERIAL, g.material(), ArtifactTooltip.materialName(p).getString());
            if (!p.setKey().isEmpty()) b.add(Facet.SET, p.setKey(), RelicItem.pretty(p.setKey().replaceAll(".*:", "")));
        } catch (RuntimeException e) {
            b.add(Facet.MATERIAL, g.material(), RelicItem.pretty(g.material().replaceAll(".*:", "")));
        }
        for (ArtifactGenome.Affix a : g.affixes()) {
            ArtifactAffix affix = RelicContent.artifacts().affixes().stream().filter(x -> x.id().equals(a.id())).findFirst().orElse(null);
            String word = affix == null ? RelicItem.pretty(a.id())
                    : !affix.prefix().isEmpty() ? affix.prefix() : !affix.suffix().isEmpty() ? affix.suffix() : RelicItem.pretty(affix.id());
            b.add(Facet.AFFIX, a.id(), ArtifactNames.fill(word, a.element()));
        }
    }
}
