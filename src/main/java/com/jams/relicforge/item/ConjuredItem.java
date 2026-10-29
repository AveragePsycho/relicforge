package com.jams.relicforge.item;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.cast.Conjured;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.visual.VisualProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * A conjured relic in item form: the weapon, throwable, trap or structure a conjured cast hands
 * you. One item type per form (so each has its own look); the relic's genome rides in the NBT
 * along with who conjured it and when it dissolves.
 *
 * Lifecycle (see {@link Conjured} for the server side):
 *  - It dissolves when its time runs out, in an inventory or on the ground.
 *  - Only its conjurer can hold it; with shared_conjuring, so can the conjurer's allies.
 *  - It can't be stored or given away: tossed (unless shared), left in a container when it closes,
 *    or picked up by a mob, it comes apart. It never drops on death and can't be enchanted.
 *  - Stack count is its charges.
 */
public class ConjuredItem extends Item {
    public static final String ROOT = "Conjured";

    private final String form;

    /** Client game time, for the countdown bar (set by client.vfx.ConjuredFx every tick). */
    public static volatile long clientTime;

    public ConjuredItem(Properties properties, String form) {
        super(properties);
        this.form = form;
    }

    public String form() {
        return form;
    }

    // --- NBT --------------------------------------------------------------------------------

    public static ItemStack create(Item item, RelicGenome genome, UUID owner, long now, int lifetime, double power, int count) {
        count = com.jams.relicforge.leaf.ascend.AscendPhantom.charges(owner, item, count); // Phantom Arms' Quick Hands
        ItemStack stack = new ItemStack(item, Math.max(1, count));
        CompoundTag t = new CompoundTag();
        t.put("Relic", RelicNbt.write(genome));
        t.putUUID("Owner", owner);
        if (item instanceof ConjuredWeaponItem) lifetime = com.jams.relicforge.leaf.ascend.AscendWarden.armsLife(owner, lifetime); // the Warden's Standing Arms
        lifetime = com.jams.relicforge.leaf.ascend.AscendPhantom.life(owner, lifetime); // Phantom Arms: never fades
        t.putLong("Expires", now + lifetime);
        t.putInt("Lifetime", lifetime);
        t.putDouble("Power", power);
        stack.getOrCreateTag().put(ROOT, t);
        return stack;
    }

    @Nullable
    private static CompoundTag root(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(ROOT, Tag.TAG_COMPOUND) ? tag.getCompound(ROOT) : null;
    }

    public static boolean isConjured(ItemStack stack) {
        return stack.getItem() instanceof ConjuredItem && root(stack) != null;
    }

    /** Genomes are read often (attributes, rendering); parsing is cached per relic tag. */
    private static final Map<CompoundTag, RelicGenome> CACHE = Collections.synchronizedMap(new WeakHashMap<>());

    public static Optional<RelicGenome> genome(ItemStack stack) {
        CompoundTag t = root(stack);
        if (t == null || !t.contains("Relic", Tag.TAG_COMPOUND)) return Optional.empty();
        CompoundTag relic = t.getCompound("Relic");
        RelicGenome cached = CACHE.get(relic);
        if (cached != null) return Optional.of(cached);
        Optional<RelicGenome> g = RelicNbt.read(relic);
        g.ifPresent(v -> CACHE.put(relic, v));
        return g;
    }

    @Nullable
    public static ConjuredSpec spec(ItemStack stack) {
        return genome(stack).map(g -> ConjuredSpec.of(g, RelicContent.pool())).orElse(null);
    }

    @Nullable
    public static UUID owner(ItemStack stack) {
        CompoundTag t = root(stack);
        return t != null && t.hasUUID("Owner") ? t.getUUID("Owner") : null;
    }

    public static long expires(ItemStack stack) {
        CompoundTag t = root(stack);
        return t == null ? 0 : t.getLong("Expires");
    }

    public static int lifetime(ItemStack stack) {
        CompoundTag t = root(stack);
        return t == null ? 1 : Math.max(1, t.getInt("Lifetime"));
    }

    /** The cast's strength when it was conjured (an overcharged conjure makes stronger items). */
    public static double power(ItemStack stack) {
        CompoundTag t = root(stack);
        return t == null || !t.contains("Power") ? 1.0 : t.getDouble("Power");
    }

    public static long sourceSeed(ItemStack stack) {
        return genome(stack).map(RelicGenome::seed).orElse(0L);
    }

    /** The conjurer, or (with shared_conjuring) one of the conjurer's allies. */
    public static boolean mayUse(Player holder, ItemStack stack) {
        UUID owner = owner(stack);
        if (owner == null) return false;
        if (owner.equals(holder.getUUID())) return true;
        ConjuredSpec spec = spec(stack);
        if (spec == null || !spec.shared()) return false;
        Player conjurer = holder.level().getPlayerByUUID(owner);
        return conjurer != null && conjurer.isAlliedTo(holder);
    }

    /** "wielded", "throwable", "trap" or "placeable", for tooltip keys. */
    public static String kindKey(RelicGenome g) {
        ConjuredSpec spec = ConjuredSpec.of(g, RelicContent.pool());
        return spec == null ? "wielded" : spec.kind().name().toLowerCase(Locale.ROOT);
    }

    // --- lifecycle --------------------------------------------------------------------------

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide() || !(level instanceof ServerLevel server)) return;
        if (root(stack) == null) {
            stack.setCount(0); // a blank conjured item (e.g. from /give) has nothing to hold together
            return;
        }
        if (server.getGameTime() >= expires(stack)) {
            Conjured.dissolve(server, stack, entity, true);
        } else if (entity instanceof Player p && !p.isCreative() && !mayUse(p, stack)) {
            p.displayClientMessage(Component.translatable("message.relicforge.conjured_rejects").withStyle(ChatFormatting.GRAY), true);
            Conjured.dissolve(server, stack, entity, false);
        }
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (entity.level() instanceof ServerLevel server && (root(stack) == null || server.getGameTime() >= expires(stack))) {
            Conjured.dissolve(server, stack, entity, true);
            entity.discard();
            return true;
        }
        return false;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return false;
    }

    // --- display ----------------------------------------------------------------------------

    @Override
    public Component getName(ItemStack stack) {
        return genome(stack).<Component>map(g -> Component.literal(g.name()).withStyle(RelicItem.color(g.rarity())))
                .orElseGet(() -> super.getName(stack));
    }

    /** The bar counts down the time left, in the relic's own colour. */
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return root(stack) != null;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        long left = expires(stack) - clientTime;
        return Math.max(0, Math.min(13, Math.round(13f * left / lifetime(stack))));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        long left = expires(stack) - clientTime;
        if (left < 60 && (clientTime / 4) % 2 == 0) return 0xFFFFFF; // flickers in its last three seconds
        return genome(stack).map(ConjuredItem::colorOf).orElse(0xFFFFFF);
    }

    /** The relic's procedural primary colour (same as its gem), tinting the conjured item's glow. */
    public static int colorOf(RelicGenome g) {
        return VisualProfile.of(g.seed(), g.elements(), g.delivery(), g.rarity().ordinal()).primary();
    }

    /**
     * Which use line a conjured item's tooltip shows: its look's, or (rf242) for a weapon with another weapon's trick,
     * that weapon's ("plain" for none).
     */
    private static String useOf(RelicGenome g, ConjuredSpec spec) {
        // rf252: a form written as data may have a use line of its own.
        if (!com.jams.relicforge.core.conjure.FormSpec.builtIn(g.form())
                && net.minecraft.locale.Language.getInstance().has("tooltip.relicforge.form_use." + g.form())) return g.form();
        if (spec.kind() != ConjuredSpec.Kind.WIELDED || spec.trick().equals(com.jams.relicforge.core.conjure.FormSpec.trickOf(spec.form()))) {
            return spec.form();
        }
        String from = com.jams.relicforge.core.conjure.FormSpec.TRICKS.getOrDefault(spec.trick(), "");
        return from.isEmpty() ? "plain" : from;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        genome(stack).ifPresentOrElse(g -> {
            ConjuredSpec spec = ConjuredSpec.of(g, RelicContent.pool());
            tooltip.add(Component.translatable("tooltip.relicforge.conjured_form",
                    RelicItem.entry(AxisType.FORM, g.form()),
                    Component.translatable("rarity.relicforge." + g.rarity().id())).withStyle(RelicItem.color(g.rarity())));
            long left = Math.max(0, expires(stack) - clientTime);
            tooltip.add(Component.translatable("tooltip.relicforge.conjured_time", String.format(Locale.ROOT, "%.0f", left / 20.0))
                    .withStyle(ChatFormatting.GRAY));
            if (spec != null) {
                RelicItem.wrap(tooltip, Component.translatable("tooltip.relicforge.form_use." + useOf(g, spec)).getString(), "", ChatFormatting.DARK_AQUA);
                if (spec.shared()) tooltip.add(Component.translatable("tooltip.relicforge.conjured_shared").withStyle(ChatFormatting.DARK_GRAY));
            }
            RelicItem.explain(g, tooltip);
        }, () -> tooltip.add(Component.translatable("tooltip.relicforge.blank").withStyle(ChatFormatting.DARK_GRAY)));
    }

    /** Server-side helper for subclasses: the holder as the caster, if they may use it. */
    @Nullable
    protected static ServerPlayer user(Entity entity, ItemStack stack) {
        return entity instanceof ServerPlayer p && (p.isCreative() || mayUse(p, stack)) ? p : null;
    }
}
