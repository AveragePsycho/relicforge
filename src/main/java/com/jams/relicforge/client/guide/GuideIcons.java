package com.jams.relicforge.client.guide;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.workshop.WorkpieceNbt;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The guide's {@link Icon}s as real item stacks: a relic or shard of the rank asked for (the relic
 * a real one, so its tooltip reads true), a workshop block in its tier, an artifact of a kind,
 * material and rank, a workpiece at a heat, a worn tool. Made once and kept; a workpiece's heat is
 * set fresh each time it's asked for, since the demos cool it.
 */
final class GuideIcons {
    private GuideIcons() {}

    private static final Map<Icon, ItemStack> CACHE = new HashMap<>();

    static ItemStack stack(Icon icon) {
        ItemStack s = CACHE.computeIfAbsent(icon, GuideIcons::make);
        if (icon.path().equals("workpiece") && !s.isEmpty()) setHeat(s, icon.detail());
        return s;
    }

    private static ItemStack make(Icon icon) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(icon.item()));
        if (item == null || item == Items.AIR) return ItemStack.EMPTY;
        int count = Math.max(1, Math.min(64, icon.count()));
        String d = icon.detail();
        try {
            switch (icon.path()) {
                case "relic" -> {
                    Rarity r = Rarity.byId(d.isEmpty() ? "common" : d);
                    ItemStack s = RelicNbt.toStack(RelicContent.generator().generate(r, 0x5EEDL + r.ordinal() * 7919L, Set.of()));
                    s.setCount(count);
                    return s;
                }
                case "relic_shard" -> {
                    return RelicShardItem.create(Rarity.byId(d.isEmpty() ? "common" : d), Set.of(), count);
                }
                case "flask" -> {
                    if (!d.startsWith("sample:")) break;
                    String[] p = d.split(":");
                    var samples = com.jams.relicforge.core.alchemy.SampleBrews.all();
                    ItemStack s = com.jams.relicforge.item.FlaskItem.of(samples.get(Math.floorMod(Integer.parseInt(p[1]), samples.size())), 0);
                    if (p.length > 2 && p[2].equals("sealed")) {
                        // A Wounded seal, as the guide's seal page presses it.
                        CompoundTag t = s.getOrCreateTagElement(com.jams.relicforge.alchemy.Seals.TAG);
                        t.putString("When", "wounded");
                        t.putDouble("Arg", 0.4);
                        t.putDouble("Power", 1);
                        t.putDouble("Toxic", 1);
                        t.putInt("Every", 1);
                    }
                    s.setCount(count);
                    return s;
                }
                default -> {
                }
            }
            if (item instanceof com.jams.relicforge.item.GritItem && !d.isEmpty()) {
                // Grit, dust or slurry of a source ("minecraft:iron_ingot"), tinted as it is in the world.
                return com.jams.relicforge.item.GritItem.of(item, d, count);
            }
            if (icon.path().startsWith("artifact_") && !d.isEmpty()) {
                String[] p = d.split(":");
                ArtifactKind kind = ArtifactKind.byId(p[0]);
                var bases = RelicContent.artifacts().bases(kind);
                String base = p.length > 3 ? p[3] : bases.isEmpty() ? "" : bases.get(0).id();
                ItemStack s = ArtifactNbt.toStack(new ArtifactGenome(1, Rarity.byId(p.length > 2 ? p[2] : "common"), Quality.FINE, kind, base,
                        p.length > 1 ? p[1] : "iron", "", List.of(), List.of(), List.of(), ""));
                return s;
            }
        } catch (RuntimeException e) {
            // A rank or kind the game doesn't know: just the plain item.
        }
        ItemStack s = new ItemStack(item, count);
        if (d.startsWith("damage:") && s.isDamageableItem()) {
            double f = Double.parseDouble(d.substring(7));
            s.setDamageValue((int) Math.round(Math.max(0, Math.min(0.99, f)) * s.getMaxDamage()));
        } else if (!d.isEmpty() && com.jams.relicforge.registry.ModBlocks.workshop().stream().anyMatch(b -> b.asItem() == item)) {
            s.getOrCreateTagElement("BlockStateTag").putString("tier", d);
        }
        return s;
    }

    /** Stamps when a workpiece was heated so that it reads {@code heat} (0..1) now. */
    private static void setHeat(ItemStack s, String detail) {
        double heat;
        try {
            heat = Double.parseDouble(detail);
        } catch (NumberFormatException e) {
            heat = 0.5;
        }
        var level = Minecraft.getInstance().level;
        long now = level == null ? 0 : level.getGameTime();
        CompoundTag t = s.getOrCreateTagElement(WorkpieceNbt.ROOT);
        t.putLong("HeatedAt", now - Math.round((1 - Math.max(0, Math.min(1, heat))) * WorkpieceNbt.COOL_TICKS));
    }
}
