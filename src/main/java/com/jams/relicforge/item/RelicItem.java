package com.jams.relicforge.item;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.client.ClientHooks;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Leveling;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Every relic is this item; the genome in its NBT says what it is. Right-click to equip it into
 * the Spatial Core. Levelling happens at the altar in the Spatial Core screen.
 */
public class RelicItem extends Item {

    public RelicItem(Properties properties) {
        super(properties);
    }

    /** Right-click equips the relic into the first free Spatial Core slot. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (RelicNbt.fromStack(stack).isEmpty()) return InteractionResultHolder.pass(stack);
        // Sneak and use: the relic's panel (rf83), when it has something to set (the ossuary, a fold's rooms).
        if (player.isShiftKeyDown()) {
            if (level.isClientSide()) return InteractionResultHolder.success(stack);
            // Nether/End step 8: a boss evolution still to pick, or a Knotted relic tied again at a Seam Gate.
            if (player instanceof net.minecraft.server.level.ServerPlayer sp && com.jams.relicforge.evolve.Evolve.use(sp, hand)) {
                return InteractionResultHolder.success(stack);
            }
            if (player instanceof net.minecraft.server.level.ServerPlayer sp && com.jams.relicforge.panel.RelicPanels.offers(sp, stack)) {
                com.jams.relicforge.panel.RelicPanels.open(sp, RelicNbt.fromStack(stack).get().seed());
                return InteractionResultHolder.success(stack);
            }
            com.jams.relicforge.core.relic.RelicGenome held = RelicNbt.fromStack(stack).get();
            if (held.signature().rite().kind().equals(com.jams.relicforge.core.rite.NecromancyRite.ID)) {
                player.displayClientMessage(Component.translatable("message.relicforge.ossuary.empty").withStyle(ChatFormatting.GRAY), true);
                return InteractionResultHolder.success(stack);
            }
        }
        if (level.isClientSide()) return InteractionResultHolder.success(stack);
        return SpatialCore.get(player).map(core -> {
            int slot = core.firstEmpty();
            if (slot < 0) {
                player.displayClientMessage(Component.translatable("message.relicforge.core_full").withStyle(ChatFormatting.RED), true);
                return InteractionResultHolder.fail(stack);
            }
            core.setSlot(slot, stack.copy());
            player.displayClientMessage(Component.translatable("message.relicforge.equipped", getName(stack), slot + 1), true);
            return InteractionResultHolder.consume(ItemStack.EMPTY);
        }).orElse(InteractionResultHolder.pass(stack));
    }

    // --- sacrifice levelling (fed at the Spatial Core screen's altar, see Sacrifice) -------

    /** Progress towards the next level shows as the item bar, in the rarity's colour. */
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return RelicNbt.fromStack(stack).map(g -> RelicNbt.progress(stack, g).sacrificed() > 0).orElse(false);
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return RelicNbt.fromStack(stack).map(g -> {
            Leveling.Progress p = RelicNbt.progress(stack, g);
            return p.needed() == 0 ? 13 : Math.round(13f * p.sacrificed() / p.needed());
        }).orElse(0);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return RelicNbt.fromStack(stack).map(g -> {
            if (com.jams.relicforge.core.rank.Transcendence.is(g)) return TRANSCENDENT_RGB;
            Integer c = color(g.rarity()).getColor();
            return c == null ? 0xFFFFFF : c;
        }).orElse(0xFFFFFF);
    }

    /** Transcendent's white gold (core.rank.Transcendence): no chat colour is near it. */
    public static final int TRANSCENDENT_RGB = 0xFFF1C4;

    /** A relic's own colour: its rarity's, or Transcendent's white gold. */
    public static net.minecraft.network.chat.Style style(RelicGenome g) {
        return com.jams.relicforge.core.rank.Transcendence.is(g)
                ? net.minecraft.network.chat.Style.EMPTY.withColor(TRANSCENDENT_RGB)
                : net.minecraft.network.chat.Style.EMPTY.applyFormat(color(g.rarity()));
    }

    /** The translation key of a relic's rank name: its rarity's, or Transcendent. */
    public static String rankKey(RelicGenome g) {
        return "rarity.relicforge." + (com.jams.relicforge.core.rank.Transcendence.is(g) ? "transcendent" : g.rarity().id());
    }

    public static ChatFormatting color(Rarity rarity) {
        return switch (rarity) {
            case COMMON -> ChatFormatting.WHITE;
            case UNCOMMON -> ChatFormatting.GREEN;
            case RARE -> ChatFormatting.AQUA;
            case FABLED -> ChatFormatting.LIGHT_PURPLE;
            case MYTHIC -> ChatFormatting.GOLD;
        };
    }

    @Override
    public Component getName(ItemStack stack) {
        return RelicNbt.fromStack(stack)
                .<Component>map(g -> Component.literal(g.name()).withStyle(style(g)))
                .orElseGet(() -> super.getName(stack));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return RelicNbt.fromStack(stack).map(g -> g.rarity().atLeast(Rarity.FABLED)).orElse(false);
    }

    /** rf494: a reactive or passive relic's on / muted / off setting, and the key that steps it. */
    private static void quietLine(ItemStack stack, com.jams.relicforge.core.relic.RelicGenome g, List<Component> tooltip) {
        if (!(g.isReactive() || g.isPassive())) return;
        com.jams.relicforge.artifact.PropertyMode mode = com.jams.relicforge.artifact.PropertyMode.of(stack);
        if (mode != com.jams.relicforge.artifact.PropertyMode.ON)
            tooltip.add(Component.translatable("tooltip.relicforge.relic.quiet." + mode.name().toLowerCase(java.util.Locale.ROOT))
                    .withStyle(mode == com.jams.relicforge.artifact.PropertyMode.OFF ? ChatFormatting.RED : ChatFormatting.GRAY));
        tooltip.add(com.jams.relicforge.client.KeyText.translatable("tooltip.relicforge.relic.quiet.toggle").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        RelicNbt.fromStack(stack).ifPresentOrElse(g -> {
                    String demo = RelicNbt.demoId(stack);
                    if (demo != null) {
                        wrap(tooltip, Component.translatable("tooltip.relicforge.demo",
                                com.jams.relicforge.client.KeyText.translatable("demo.relicforge." + demo)).getString(), "", ChatFormatting.GOLD);
                    }
                    com.jams.relicforge.archivist.writing.WritingService.handLine(stack, tooltip); // written with Original Ink
                    describe(stack, g, tooltip, flag.isAdvanced());
                    // Relic forging rework (R11 A): its bezel, lens and coil.
                    for (com.jams.relicforge.core.workshop.Fitting f : RelicFittingNbt.read(stack)) {
                        tooltip.add(Component.literal("  ").append(FittingItem.describe(f))
                                .append(" " + Math.round(f.quality() * 100) + "%").withStyle(ChatFormatting.GRAY));
                    }
                    com.jams.relicforge.withheld.StruckLines.tooltip(stack, tooltip);   // the Withheld Index's struck lines
                    com.jams.relicforge.withheld.confiscation.Shelf.tooltip(stack, tooltip);   // a Confiscation relic's Lost Property
                    // rf279: where it came from, for a relic given by a Department Head.
                    String from = provenance(stack);
                    if (!from.isEmpty()) {
                        String said = stack.getTag() != null && stack.getTag().getBoolean(RECLAIMED) ? "tooltip.relicforge.reclaimed" : "tooltip.relicforge.provenance";
                        wrap(tooltip, Component.translatable(said, Component.translatable(from)).getString(), "",
                                ChatFormatting.DARK_AQUA);
                    }
                    floorLines(stack, g, level, from.isEmpty(), tooltip);
                    purposeLine(g, tooltip);
                    quietLine(stack, g, tooltip); // rf494
                    explain(g, tooltip, com.jams.relicforge.strange.Unread.read(stack));
                },
                () -> tooltip.add(Component.translatable("tooltip.relicforge.blank").withStyle(ChatFormatting.DARK_GRAY)));
    }

    /** Emblems: the purposes it serves, so a player can see which emblem it could join. */
    static void purposeLine(RelicGenome g, List<Component> tooltip) {
        List<String> ps = com.jams.relicforge.RelicContent.purposes().purposesOf(g, com.jams.relicforge.RelicContent.pool());
        if (ps.isEmpty()) return;
        net.minecraft.network.chat.MutableComponent names = Component.empty();
        for (int i = 0; i < ps.size(); i++) {
            if (i > 0) names.append(Component.literal(", ").withStyle(ChatFormatting.GRAY));
            names.append(EmblemItem.purposeName(ps.get(i)));
        }
        tooltip.add(Component.translatable("tooltip.relicforge.purpose", names).withStyle(ChatFormatting.GRAY));
    }

    /** The stack tag marking a relic as taken from a floor's Lost Property (rf281). */
    public static final String HANDED_IN = "HandedIn";

    /**
     * rf281 (Jams, 93A): a floor relic says, in its floor's colour, where it was found (or handed in), and what it does on
     * its own floor, lit while you're there.
     */
    static void floorLines(ItemStack stack, RelicGenome g, @Nullable Level level, boolean say, List<Component> tooltip) {
        com.jams.relicforge.core.backrooms.FloorStock.Floor floor = floorOf(g);
        if (floor == null) return;
        Component name = Component.translatable(floor.nameKey());
        if (say) {
            String key = stack.getTag() != null && stack.getTag().getBoolean(HANDED_IN) ? "tooltip.relicforge.floor.handed_in" : "tooltip.relicforge.floor.found";
            wrapRgb(tooltip, Component.translatable(key, name).getString(), floor.colour());
        }
        boolean here = level != null && com.jams.relicforge.cast.MotifRuntime.home(g, level);
        String home = Component.translatable("tooltip.relicforge.floor.home", name,
                Math.round((com.jams.relicforge.core.backrooms.FloorStock.HOME_POWER - 1) * 100),
                Math.round(com.jams.relicforge.core.backrooms.FloorStock.HOME_REFUND * 100)).getString();
        if (here) wrapRgb(tooltip, home, floor.colour());
        else wrap(tooltip, home, "", ChatFormatting.DARK_GRAY);
    }

    /** The Backrooms floor a relic's provenance belongs to (its stock's, or its Department Head's), or null (rf281). */
    @Nullable
    public static com.jams.relicforge.core.backrooms.FloorStock.Floor floorOf(RelicGenome g) {
        for (String o : com.jams.relicforge.core.axis.Provenance.originsOf(g, com.jams.relicforge.RelicContent.pool())) {
            com.jams.relicforge.core.backrooms.FloorStock.Floor f = com.jams.relicforge.core.backrooms.FloorStock.ofOrigin(o);
            if (f != null) return f;
        }
        return null;
    }

    private static void wrapRgb(List<Component> tooltip, String text, int rgb) {
        List<Component> lines = new java.util.ArrayList<>();
        wrap(lines, text, "", ChatFormatting.WHITE);
        net.minecraft.network.chat.TextColor colour = net.minecraft.network.chat.TextColor.fromRgb(rgb);
        for (Component c : lines) tooltip.add(c.copy().withStyle(st -> st.withColor(colour)));
    }

    /** The stack tag naming who a relic came from (rf279): a title or a lang key, "the Custodian of Floor 4". */
    public static final String PROVENANCE = "Provenance";

    /** Marks a relic as given by {@code title} (a lang key or plain words), shown as "Requisitioned from ..."; "" clears it. */
    public static void setProvenance(ItemStack stack, String title) {
        if (title == null || title.isEmpty()) {
            if (stack.getTag() != null) stack.getTag().remove(PROVENANCE);
        } else {
            stack.getOrCreateTag().putString(PROVENANCE, title);
        }
    }

    /** The stack tag marking a relic as Reclaimed from the Annex's Index (step 7): its provenance says whose it was. */
    public static final String RECLAIMED = "Reclaimed";

    /** Marks a relic as Reclaimed from the Annex's Index, taken from {@code from} (a player's name, or a world's). */
    public static void setReclaimed(ItemStack stack, String from) {
        setProvenance(stack, from);
        stack.getOrCreateTag().putBoolean(RECLAIMED, true);
    }

    /** Who a relic came from, or "". */
    public static String provenance(ItemStack stack) {
        return stack.getTag() != null && stack.getTag().contains(PROVENANCE, net.minecraft.nbt.Tag.TAG_STRING)
                ? stack.getTag().getString(PROVENANCE) : "";
    }

    // --- plain-language explanation (the translation layer) -------------------------------

    private static final int WRAP = 46;

    /** Shift shows what the relic actually does, with its real numbers; otherwise a hint. */
    public static void explain(RelicGenome g, List<Component> tooltip) {
        explain(g, tooltip, Integer.MAX_VALUE);
    }

    /**
     * As above, for a relic cast {@code read} times: an Unread one (strange side, RM15) shows only that share of its
     * lines, the rest blacked out, until it has been cast its motif's full count.
     */
    public static void explain(RelicGenome g, List<Component> tooltip, int read) {
        Boolean shift = DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> ClientHooks::shiftDown);
        if (shift == null || !shift) {
            tooltip.add(Component.translatable("tooltip.relicforge.explain_hint").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            return;
        }
        tooltip.add(Component.translatable("tooltip.relicforge.explain_header").withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE));
        // rf239: numbers that grow with level are shown at the holder's own.
        Integer level = DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> ClientHooks::level);
        List<PowerExplainer.Line> lines = PowerExplainer.explain(g, RelicContent.pool(), level == null ? 1 : level);
        int full = com.jams.relicforge.strange.Unread.casts(g);
        int shown = full <= 0 || read >= full ? lines.size() : lines.size() * Math.max(0, read) / full;
        if (shown < lines.size()) tooltip.add(Component.translatable("tooltip.relicforge.unread", Math.max(0, read), full)
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        for (int i = 0; i < lines.size(); i++) {
            PowerExplainer.Line line = lines.get(i);
            Object[] args = line.args().stream().map(RelicItem::argument).toArray();
            String text = Component.translatable(line.key(), args).getString();
            if (i >= shown) {
                wrap(tooltip, "\u2588".repeat(Math.max(4, Math.min(36, text.length() / 2))), "• ", ChatFormatting.DARK_GRAY);
                continue;
            }
            wrap(tooltip, text, "• ", colour(line.section()));
        }
        explainSignature(g, tooltip);
        explainRank(g, tooltip);
    }

    /** A Mythic's calamity with its real numbers, and a price and what it buys (rf124). */
    public static void explainRank(RelicGenome g, List<Component> tooltip) {
        com.jams.relicforge.core.rank.RankTraits rank = g.rank();
        if (rank.hasCalamity()) {
            tooltip.add(Component.translatable("tooltip.relicforge.calamity_header", com.jams.relicforge.core.rank.Calamities.name(rank.calamity()))
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.UNDERLINE));
            double damage = com.jams.relicforge.core.cast.CastProfile.of(g, RelicContent.pool()).damage();
            wrap(tooltip, com.jams.relicforge.client.KeyText.translatable("calamity.relicforge.unleash",
                    com.jams.relicforge.core.signature.SignatureText.percent(com.jams.relicforge.core.rank.RankRules.CALAMITY_COST),
                    com.jams.relicforge.core.rank.RankRules.restSeconds(g)).getString(), "• ", ChatFormatting.GOLD);
            com.jams.relicforge.core.rank.Calamities.get(rank.calamity().kind()).ifPresent(k -> {
                for (com.jams.relicforge.core.signature.SignatureText.Line line : k.explain(rank.calamity(), damage)) {
                    Object[] args = line.args().stream().map(RelicItem::argument).toArray();
                    if (line.key().endsWith(".burnout")) args = new Object[]{String.valueOf(com.jams.relicforge.core.rank.RankRules.burnoutSeconds(g))};
                    wrap(tooltip, Component.translatable(line.key(), args).getString(), "• ", ChatFormatting.GOLD);
                }
            });
        }
        if (rank.hasBargain()) {
            tooltip.add(Component.translatable("tooltip.relicforge.bargain_header").withStyle(ChatFormatting.RED, ChatFormatting.UNDERLINE));
            wrap(tooltip, Component.translatable("bargain.relicforge." + rank.bargain() + ".price").getString(), "• ", ChatFormatting.RED);
            wrap(tooltip, Component.translatable("bargain.relicforge.power",
                    com.jams.relicforge.core.signature.SignatureText.percent(com.jams.relicforge.core.rank.RankRules.BARGAIN_POWER - 1)).getString(),
                    "• ", ChatFormatting.RED);
        }
        if (rank.hasGraft()) {
            // The Annex, step 7c: what the Blight's touch gives, and what it costs.
            int grown = (int) Math.round((com.jams.relicforge.core.rank.Grafts.growth(g.level()) - 1) * 100);
            tooltip.add(Component.translatable("tooltip.relicforge.graft_header").withStyle(ChatFormatting.AQUA, ChatFormatting.UNDERLINE));
            wrap(tooltip, Component.translatable("relicforge.graft." + rank.graft() + ".desc").getString(), "• ", ChatFormatting.AQUA);
            if (grown > 0) wrap(tooltip, Component.translatable("tooltip.relicforge.graft_grown", grown).getString(), "• ", ChatFormatting.AQUA);
            wrap(tooltip, Component.translatable("tooltip.relicforge.mark",
                    com.jams.relicforge.core.rank.Grafts.MARK_NOTICE, com.jams.relicforge.core.rank.Grafts.MARK_STRAIN).getString(), "• ", ChatFormatting.DARK_AQUA);
        }
        explainEvolution(g, tooltip);
        if (com.jams.relicforge.core.rank.RankRules.awakened(g)) {
            wrap(tooltip, Component.translatable("tooltip.relicforge.awakened_explain",
                    com.jams.relicforge.core.signature.SignatureText.percent(com.jams.relicforge.core.rank.RankRules.AWAKEN_SIGNATURE - 1)).getString(),
                    "• ", ChatFormatting.GOLD);
        }
    }

    /** A boss evolution (Nether/End step 8): what the Wither burnt off or the Dragon tied, or that it's still to pick. */
    static void explainEvolution(RelicGenome g, List<Component> tooltip) {
        String kind = com.jams.relicforge.core.rank.Evolutions.kind(g);
        if (kind.isEmpty()) return;
        boolean ashen = kind.equals(com.jams.relicforge.core.rank.Evolutions.ASHEN);
        ChatFormatting c = ashen ? ChatFormatting.DARK_GRAY : ChatFormatting.LIGHT_PURPLE;
        tooltip.add(Component.translatable("tooltip.relicforge.evolution_header." + kind).withStyle(c, ChatFormatting.UNDERLINE));
        String line;
        Object[] args = new Object[0];
        if (com.jams.relicforge.core.rank.Evolutions.unpicked(g)) {
            line = "tooltip.relicforge.evolution." + kind + ".unpicked";
        } else if (kind.equals(com.jams.relicforge.core.rank.Evolutions.BLOOM_TAKEN)) {
            line = "tooltip.relicforge.evolution.bloom_taken";
        } else if (!ashen) {
            line = "tooltip.relicforge.evolution.knotted";
            args = new Object[]{com.jams.relicforge.core.signature.SignatureText.percent(com.jams.relicforge.core.rank.Evolutions.KNOT_SHARE)};
        } else if (com.jams.relicforge.core.rank.Evolutions.ashen(g, com.jams.relicforge.core.rank.Evolutions.BARGAIN)) {
            line = "tooltip.relicforge.evolution.ashen.bargain";
            args = new Object[]{com.jams.relicforge.core.signature.SignatureText.percent(com.jams.relicforge.core.rank.RankRules.BARGAIN_POWER - 1)};
        } else if (com.jams.relicforge.core.rank.Evolutions.ashen(g, com.jams.relicforge.core.rank.Evolutions.BURNOUT)) {
            line = "tooltip.relicforge.evolution.ashen.burnout";
        } else {
            line = "tooltip.relicforge.evolution.ashen.entry";
            args = new Object[]{Component.translatable("relicforge.payload." + com.jams.relicforge.core.rank.Evolutions.burntEntry(g)).getString()};
        }
        wrap(tooltip, Component.translatable(line, args).getString(), "• ", c);
    }

    /** The signature's rules with real numbers (rf50), under its name. */
    public static void explainSignature(RelicGenome g, List<Component> tooltip) {
        com.jams.relicforge.core.signature.Signature sig = com.jams.relicforge.core.rank.RankRules.signature(g);
        if (sig.inert()) return;
        ChatFormatting c = signatureColour(sig);
        tooltip.add(Component.translatable("tooltip.relicforge.signature_header", sig.name()).withStyle(c, ChatFormatting.UNDERLINE));
        if (sig.asleep(g.rarity(), g.level())) {
            wrap(tooltip, Component.translatable("signature.relicforge.asleep", com.jams.relicforge.core.signature.Signature.WAKE_LEVEL).getString(),
                    "• ", ChatFormatting.GRAY);
        }
        double damage = com.jams.relicforge.core.cast.CastProfile.of(g, RelicContent.pool()).damage();
        for (com.jams.relicforge.core.signature.SignatureText.Line line : com.jams.relicforge.core.signature.SignatureText.explain(sig, damage)) {
            wrap(tooltip, Component.translatable(line.key(), line.args().stream().map(RelicItem::argument).toArray()).getString(), "• ", c);
        }
    }

    /** A signature's colour: affliction and brand teal, blessing and vow pink, rite and legacy gold, bond aqua (rf119), imprint green (rf120), aura yellow (rf121). */
    public static ChatFormatting signatureColour(com.jams.relicforge.core.signature.Signature sig) {
        return switch (sig.kindId()) {
            case "rite", "legacy" -> ChatFormatting.GOLD;
            case "blessing", "vow" -> ChatFormatting.LIGHT_PURPLE;
            case "bond" -> ChatFormatting.AQUA;
            case "imprint" -> ChatFormatting.GREEN;
            case "aura" -> ChatFormatting.YELLOW;
            default -> ChatFormatting.DARK_AQUA;
        };
    }

    public static Object argument(Object arg) {
        if (arg instanceof PowerExplainer.Key k) return Component.translatable(k.key(), k.args().stream().map(RelicItem::argument).toArray());
        if (arg instanceof PowerExplainer.Literal l) return Component.literal(l.text());
        if (arg instanceof PowerExplainer.Named n) return Component.translatableWithFallback(n.key(), n.fallback());
        if (arg instanceof PowerExplainer.ItemName n) {
            net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                    net.minecraft.resources.ResourceLocation.tryParse(n.id()));
            return item == null || item == net.minecraft.world.item.Items.AIR ? Component.literal(n.id()) : item.getDescription();
        }
        return String.valueOf(arg);
    }

    private static ChatFormatting colour(PowerExplainer.Section section) {
        return switch (section) {
            case ROLE -> ChatFormatting.GOLD;
            case CAST -> ChatFormatting.YELLOW;
            case DELIVERY -> ChatFormatting.WHITE;
            case DAMAGE -> ChatFormatting.RED;
            case EFFECT -> ChatFormatting.AQUA;
            case AFFLICTION -> ChatFormatting.DARK_AQUA;
            case MOTIF -> ChatFormatting.LIGHT_PURPLE;
            case MODIFIER -> ChatFormatting.GRAY;
        };
    }

    /** Tooltips don't wrap on their own: break long lines at word boundaries, indenting the rest. */
    public static void wrap(List<Component> tooltip, String text, String bullet, ChatFormatting colour) {
        text = com.jams.relicforge.client.KeyText.fill(text); // rf558: rite and explainer lines name keys as bound
        String prefix = bullet;
        String indent = " ".repeat(bullet.length() * 2);
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && prefix.length() + line.length() + 1 + word.length() > WRAP) {
                tooltip.add(Component.literal(prefix + line).withStyle(colour));
                prefix = indent;
                line = new StringBuilder();
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) tooltip.add(Component.literal(prefix + line).withStyle(colour));
    }

    /** A relic's parts, one line an axis (sundries show their relic the same way). */
    public static void parts(RelicGenome g, List<Component> tooltip) {
        if (!g.roles().equals(com.jams.relicforge.core.role.Roles.DEFAULT)) tooltip.add(line("roles", AxisType.ROLE, g.roles()));
        if (!g.boon().isEmpty()) tooltip.add(line("boon", AxisType.BOON, List.of(g.boon())));
        if (!g.trigger().isEmpty()) tooltip.add(line("trigger", AxisType.TRIGGER, List.of(g.trigger())));
        if (g.hasDelivery()) {
            tooltip.add(line("delivery", AxisType.DELIVERY, List.of(g.delivery())));
            if (g.hasForm()) tooltip.add(line("form", AxisType.FORM, List.of(g.form())));
            tooltip.add(line("payloads", AxisType.PAYLOAD, g.payloads()));
        }
        if (!g.activeMotifs().isEmpty()) tooltip.add(line("motifs", AxisType.MOTIF, g.activeMotifs()));
        if (!g.activeModifiers().isEmpty()) tooltip.add(line("modifiers", AxisType.MODIFIER, g.activeModifiers()));
        tooltip.add(line("elements", AxisType.ELEMENT, g.elements()));
    }

    private static void describe(ItemStack stack, RelicGenome g, List<Component> tooltip, boolean advanced) {
        tooltip.add(Component.translatable("tooltip.relicforge.rank", Component.translatable(rankKey(g)), g.level())
                .withStyle(style(g)));
        Leveling.Progress progress = RelicNbt.progress(stack, g);
        tooltip.add(progress.maxed()
                ? Component.translatable("tooltip.relicforge.max_level").withStyle(ChatFormatting.DARK_GRAY)
                : Component.translatable("tooltip.relicforge.progress", progress.sacrificed(), progress.needed())
                        .withStyle(ChatFormatting.DARK_GRAY));
        parts(g, tooltip);

        EffectProfile fx = EffectProfile.of(g, RelicContent.pool());
        if (fx.stacking()) {
            tooltip.add(!fx.hasPayoff()
                    ? Component.translatable("tooltip.relicforge.affliction", fx.stackName()).withStyle(ChatFormatting.DARK_AQUA)
                    : Component.translatable("tooltip.relicforge.affliction_payoff", fx.stackName(), fx.threshold(), fx.payoffName())
                            .withStyle(ChatFormatting.DARK_AQUA));
        }
        com.jams.relicforge.core.signature.Signature sig = g.signature();
        if (!sig.inert()) {
            boolean asleep = sig.asleep(g.rarity(), g.level());
            tooltip.add(Component.translatable("tooltip.relicforge.signature." + sig.kindId(), sig.name())
                    .withStyle(asleep ? ChatFormatting.DARK_GRAY : signatureColour(sig)));
            if (asleep) {
                tooltip.add(Component.translatable("tooltip.relicforge.signature_asleep", com.jams.relicforge.core.signature.Signature.WAKE_LEVEL)
                        .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            } else if (sig.is(com.jams.relicforge.core.signature.Tenet.LEGACY)) {
                // rf119: how far its legacy has grown, from the tally kept on the item.
                com.jams.relicforge.core.signature.Tenet t = sig.tenet();
                double tally = com.jams.relicforge.effect.TenetService.tally(stack);
                tooltip.add(Component.translatable("tooltip.relicforge.legacy_tally",
                                String.format(Locale.ROOT, "%.0f", tally),
                                com.jams.relicforge.core.signature.Tenets.steps(t, tally, ""),
                                com.jams.relicforge.core.signature.Tenets.maxSteps(t, ""))
                        .withStyle(ChatFormatting.GOLD));
            }
        }
        // rf124: what the rank adds: a Mythic's calamity, a price, and the awakening at level 15.
        com.jams.relicforge.core.rank.RankTraits rank = g.rank();
        if (rank.hasCalamity()) {
            tooltip.add(Component.translatable("tooltip.relicforge.calamity",
                    com.jams.relicforge.core.rank.Calamities.name(rank.calamity()),
                    Component.translatable("calamity.relicforge." + rank.calamity().kind())).withStyle(ChatFormatting.GOLD));
        }
        if (rank.hasBargain()) {
            tooltip.add(Component.translatable("tooltip.relicforge.bargain",
                    Component.translatable("bargain.relicforge." + rank.bargain())).withStyle(ChatFormatting.RED));
        }
        if (rank.hasGraft()) {
            tooltip.add(Component.translatable("tooltip.relicforge.graft",
                    Component.translatable("relicforge.graft." + rank.graft())).withStyle(ChatFormatting.AQUA));
        }
        if (rank.evolved()) {
            boolean ashen = com.jams.relicforge.core.rank.Evolutions.kind(g).equals(com.jams.relicforge.core.rank.Evolutions.ASHEN);
            tooltip.add(Component.translatable("tooltip.relicforge.evolved." + com.jams.relicforge.core.rank.Evolutions.kind(g))
                    .withStyle(ashen ? ChatFormatting.DARK_GRAY : ChatFormatting.LIGHT_PURPLE));
        }
        if (g.rarity().atLeast(Rarity.FABLED)) {
            tooltip.add(com.jams.relicforge.core.rank.RankRules.awakened(g)
                    ? Component.translatable("tooltip.relicforge.awakened").withStyle(ChatFormatting.GOLD)
                    : Component.translatable("tooltip.relicforge.awakens", com.jams.relicforge.core.rank.RankRules.AWAKEN_LEVEL)
                            .withStyle(ChatFormatting.DARK_GRAY));
        }
        String twinOf = com.jams.relicforge.rank.TwinBond.twinName(stack); // rf127
        if (twinOf != null) {
            tooltip.add(Component.translatable("tooltip.relicforge.twin", twinOf).withStyle(ChatFormatting.LIGHT_PURPLE));
            tooltip.add(Component.translatable("tooltip.relicforge.twin_hint").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
        }
        if (com.jams.relicforge.core.rank.ForgeHeart.is(g)) { // rf126
            tooltip.add(Component.translatable("tooltip.relicforge.forge_heart", Sacrifice.heartFed(stack),
                    com.jams.relicforge.core.rank.ForgeHeart.CAP).withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        if (fx.secondary() != null) {
            tooltip.add(Component.translatable("tooltip.relicforge.secondary." + fx.secondary().name().toLowerCase(Locale.ROOT))
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
        if (fx.overcharge()) tooltip.add(Component.translatable("tooltip.relicforge.overcharge").withStyle(ChatFormatting.DARK_AQUA));
        String delivery = g.delivery();
        if (delivery.equals("touch")) {
            int strikes = com.jams.relicforge.cast.Infusions.BASE_STRIKES
                    + com.jams.relicforge.core.cast.CastProfile.of(g, RelicContent.pool()).extraTargets();
            tooltip.add(Component.translatable("tooltip.relicforge.delivery_hint.touch", strikes).withStyle(ChatFormatting.DARK_AQUA));
        } else if (g.hasForm() && !delivery.equals("orbiting_constructs")) {
            tooltip.add(Component.translatable("tooltip.relicforge.conjure_hint." + com.jams.relicforge.item.ConjuredItem.kindKey(g))
                    .withStyle(ChatFormatting.DARK_AQUA));
        } else if (com.jams.relicforge.core.martial.MartialArt.is(delivery)) {
            tooltip.add(com.jams.relicforge.client.KeyText.translatable("tooltip.relicforge.delivery_hint." + delivery).withStyle(ChatFormatting.DARK_AQUA));
        } else if (List.of("dash_strike", "blink", "wall", "rampart", "ground_trap", "sweeping_arc", "sentinel", "fold", "raise_dead", "bloodshaping", "recall", "waygate", "veil", "vanish", "survey", "waymark", "world_shaper", "metamorph", "resize",
                "call_storm", "orbiting_constructs", "domain_expansion", "grapple", "telekinesis", "kinesis", "roll_the_bones", "deal", "sonar",
                "atlas", "dreamwalk", "seal", "polarity", "prism", "flash_marks",
                "box_in", "mind_reach", "muster", "inscribe", "star_call", "rigging", "confiscate", "plumb", "cradle", "ballast", "ablative", "refile").contains(delivery)) {
            tooltip.add(com.jams.relicforge.client.KeyText.translatable("tooltip.relicforge.delivery_hint." + delivery).withStyle(ChatFormatting.DARK_AQUA));
        }

        // rf122: the shapes a metamorph relic can grow (and a Mythic one's full body).
        if (delivery.equals(com.jams.relicforge.core.shape.ShapeRoll.DELIVERY)) {
            net.minecraft.network.chat.MutableComponent shapes = Component.empty();
            List<com.jams.relicforge.core.shape.Shape> rolled = com.jams.relicforge.core.shape.ShapeRoll.roll(g, RelicContent.bodies(), com.jams.relicforge.shape.ShapeService.bloomShapes(g));
            for (int i = 0; i < rolled.size(); i++) {
                if (i > 0) shapes.append(", ");
                shapes.append(Component.translatable("shape.relicforge." + rolled.get(i).id));
            }
            if (com.jams.relicforge.core.shape.ShapeRoll.hasApex(g)) shapes.append(", ").append(Component.translatable("shape.relicforge.apex"));
            tooltip.add(Component.translatable("tooltip.relicforge.shapes", shapes).withStyle(ChatFormatting.DARK_RED));
        }

        // A necromancer's ossuary (rf58): what it holds, and the body its next thrall wears.
        com.jams.relicforge.core.summon.Ossuary ossuary = com.jams.relicforge.summon.ThrallService.ossuary(stack);
        if (!ossuary.isEmpty()) {
            com.jams.relicforge.core.summon.Remains base = ossuary.remains().get(ossuary.recipe().baseIn(ossuary.remains().size()));
            tooltip.add(Component.translatable("tooltip.relicforge.ossuary", ossuary.remains().size(), Component.translatable(base.name()),
                    ossuary.recipe().grafts().size()).withStyle(ChatFormatting.DARK_GREEN));
        }

        com.jams.relicforge.phoenix.PhoenixService.tooltip(stack, g, tooltip); // cornerstone 36: asleep or awake

        for (Mutation m : g.dormant()) {
            if (m.isActiveAt(g.level())) {
                tooltip.add(Component.translatable("tooltip.relicforge.shift", m.unlockLevel(), mutationText(m)).withStyle(ChatFormatting.GOLD));
            } else {
                tooltip.add(Component.translatable("tooltip.relicforge.shift_hidden", m.unlockLevel()).withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        if (g.isForged()) {
            tooltip.add(Component.translatable("tooltip.relicforge.forged", g.lineage().size()).withStyle(ChatFormatting.DARK_PURPLE));
        }
        if (advanced) {
            tooltip.add(Component.literal(String.format(Locale.ROOT, "seed %016x  potency %.2f", g.seed(), g.potency()))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    public static Component mutationText(Mutation m) {
        return m.kind() == Mutation.Kind.ADD_ENTRY
                ? entry(m.axis(), m.entryId())
                : Component.translatable("mutation.relicforge." + m.kind().id());
    }

    private static Component line(String label, AxisType axis, List<String> ids) {
        MutableComponent values = Component.empty();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) values.append(", ");
            values.append(entry(axis, ids.get(i)));
        }
        return Component.translatable("tooltip.relicforge." + label, values).withStyle(ChatFormatting.GRAY);
    }

    /** Translation key per entry, falling back to a prettified id so new entries never show raw keys. */
    public static MutableComponent entry(AxisType axis, String id) {
        // A datapack element without a lang line goes by the name in its element block (rf206).
        String fallback = axis == AxisType.ELEMENT ? ElementBook.name(id) : pretty(id);
        return Component.translatableWithFallback("relicforge." + axis.id() + "." + id, fallback);
    }

    public static String pretty(String id) {
        StringBuilder sb = new StringBuilder();
        for (String word : id.split("_")) {
            if (word.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }
}
