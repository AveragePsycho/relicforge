package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.BodyRunes;
import com.jams.relicforge.core.rune.Focus;
import com.jams.relicforge.core.rune.Ground;
import com.jams.relicforge.core.rune.SlatePanel;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.panel.Panels;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Carving into armour and flesh (armour and flesh awling): the slates of the armour piece in the off hand
 * ("worn:") and of a living body ("flesh:&lt;entity id&gt;"), on the same slate page a block face has
 * ({@link SlatePanel}, told its {@link Ground}). Any awl cuts armour; flesh needs one of the Sanguine (your own body: in the
 * off hand, sneaking), and only your own body, your pets and thralls, or an animal nobody else owns.
 */
public final class BodySlates {
    private BodySlates() {}

    public static final String WORN = "worn:", FLESH = "flesh:";
    private static final double REACH = 6;
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.6f, 0.05f, 0.05f), 1.2f);

    static {
        Panels.resolver(WORN, BodySlates::worn);
        Panels.resolver(FLESH, BodySlates::flesh);
    }

    // --- opening ------------------------------------------------------------------------------------

    /** An awl used in the air: the off hand's armour piece. False: no awl in hand or no armour in the off hand. */
    public static boolean openFromAir(ServerPlayer player) {
        Awl awl = InscriptionService.heldAwl(player);
        if (awl == null) return false;
        if (player.getOffhandItem().getItem() instanceof ArmorItem) {
            Panels.Subject s = worn(player, WORN);
            if (s != null) Panels.open(player, s);
            return true;
        }
        return false;
    }

    /**
     * Your own flesh's slate: a Sanguine awl in the off hand, used while sneaking. The main hand's sneak stays the
     * awl's own (ley dowsing, grooves), so cutting yourself never fights it. False: no Sanguine awl in the off hand.
     */
    public static boolean openOwnFlesh(ServerPlayer player) {
        Awl awl = InscriptionService.awlOf(player.getOffhandItem());
        if (awl == null || !BodyRunes.cutsFlesh(awl)) return false;
        Panels.Subject s = flesh(player, FLESH + player.getId());
        if (s != null) Panels.open(player, s);
        return true;
    }

    /** The awl that cuts {@code target}: your own flesh is cut with the off hand's (Sanguine) awl, anything else with the main hand's. */
    @Nullable
    private static Awl fleshAwl(ServerPlayer player, LivingEntity target) {
        return target == player ? InscriptionService.awlOf(player.getOffhandItem()) : InscriptionService.heldAwl(player);
    }

    private static InteractionHand fleshHand(ServerPlayer player, LivingEntity target) {
        return target == player ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    /** An awl used on a creature (or on yourself): its flesh's slate. */
    public static boolean openFlesh(ServerPlayer player, LivingEntity target) {
        Awl awl = InscriptionService.heldAwl(player);
        if (awl == null) return false;
        if (!BodyRunes.cutsFlesh(awl)) {
            if (target == player || mayCut(player, target)) {
                player.displayClientMessage(Component.translatable("rune.relicforge.error.flesh_awl").withStyle(ChatFormatting.GRAY), true);
                return true;
            }
            return false;
        }
        if (!mayCut(player, target)) {
            player.displayClientMessage(Component.translatable("message.relicforge.rune.flesh_not_yours").withStyle(ChatFormatting.GRAY), true);
            return true;
        }
        Panels.Subject s = flesh(player, FLESH + target.getId());
        if (s != null) Panels.open(player, s);
        return true;
    }

    /** Whose flesh a player may cut: their own, their pets' and thralls', and animals nobody owns. */
    static boolean mayCut(ServerPlayer player, LivingEntity target) {
        if (target == player) return true;
        if (!target.isAlive() || target instanceof Player) return false;
        if (target.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES)) return false;
        if (target instanceof Facsimile f) return player.getUUID().equals(f.thrallOwner());
        if (target instanceof TamableAnimal pet && pet.getOwnerUUID() != null) return player.getUUID().equals(pet.getOwnerUUID());
        if (target.getPersistentData().contains(BodyArray.TAG)) {
            BodyArray a = BodyArrays.flesh(target);
            if (a != null && !a.owner.equals(player.getUUID())) return false;
        }
        return target instanceof Animal;
    }

    // --- the armour piece's slate -------------------------------------------------------------------

    @Nullable
    private static Panels.Subject worn(ServerPlayer player, String id) {
        if (!id.equals(WORN) || !(player.getOffhandItem().getItem() instanceof ArmorItem)) return null;
        return new Panels.Subject() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public Panels.Built build(Map<Integer, Map<String, String>> views) {
                ItemStack piece = player.getOffhandItem();
                Page page = SlatePanel.page(wornState(player, piece), RelicContent.runes(), views.getOrDefault(0, Map.of()));
                return new Panels.Built(new Panel(id, Txt.lit(piece.getHoverName().getString()), 0x8FA3B8, List.of(page)), Map.of(SlatePanel.PAGE, 0));
            }

            @Override
            public void apply(int source, PanelAction action, Map<String, String> view) {
                ItemStack piece = player.getOffhandItem();
                if (!(piece.getItem() instanceof ArmorItem)) return;
                SlatePanel.Change c = SlatePanel.apply(wornState(player, piece), RelicContent.runes(), action, view);
                if (c != null) changeWorn(player, piece, c, view);
                Panels.refresh(player.server, id);
            }
        };
    }

    private static SlatePanel.State wornState(ServerPlayer player, ItemStack piece) {
        BodyArray a = BodyArrays.worn(piece);
        Awl held = InscriptionService.heldAwl(player);
        Awl awl = held != null ? held : a != null ? a.awl : new Awl(0, 0, java.util.Set.of());
        Focus focus = a == null ? null : a.focusInfo();
        double mana = SpatialCore.get(player).map(c -> c.pool(ResourceKind.MANA).current()).orElse(0.0);
        return new SlatePanel.State(slateBlock(piece), a == null ? List.of() : a.strokes, awl, held != null, true, focus,
                focus == null ? null : Txt.lit(a.focus.getHoverName().getString()), a == null ? 0 : a.charge, mana, candidates(player),
                Ground.ARMOUR, 0, 0);
    }

    private static void changeWorn(ServerPlayer player, ItemStack piece, SlatePanel.Change c, Map<String, String> view) {
        ServerLevel level = player.serverLevel();
        BodyArray a = BodyArrays.worn(piece);
        Awl held = InscriptionService.heldAwl(player);
        switch (c.what()) {
            case "crumble" -> {
                bar(player, Component.translatable("message.relicforge.rune.crumble." + c.value()));
                sound(player, SoundEvents.CHAIN_HIT, 0.5f, 1.6f);
            }
            case SlatePanel.CARVE -> {
                if (held == null) return;
                List<Stroke> draft = SlatePanel.draft(view);
                if (a == null) a = new BodyArray(player.getUUID(), held);
                a.owner = player.getUUID();
                a.awl = held;
                a.strokes.addAll(draft);
                BodyArrays.putWorn(piece, a);
                SlatePanel.clearDraft(view);
                player.getMainHandItem().hurtAndBreak(draft.size(), player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
                sound(player, SoundEvents.ANVIL_USE, 0.35f, 1.8f);
                sound(player, SoundEvents.CHAIN_PLACE, 0.9f, 0.8f);
                level.sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.25, 0.15, 0.25, 0.08);
            }
            case SlatePanel.SCRAPE -> {
                if (a == null || a.strokes.isEmpty()) return;
                a.strokes.remove(a.strokes.size() - 1);
                BodyArrays.putWorn(piece, a);
                sound(player, SoundEvents.GRINDSTONE_USE, 0.6f, 1.4f);
            }
            case SlatePanel.FOCUS -> {
                ItemStack relic = takeRelic(player, c.value());
                if (relic == null || (a != null && !a.focus.isEmpty())) return;
                if (a == null) a = new BodyArray(player.getUUID(), held != null ? held : new Awl(0, 0, java.util.Set.of()));
                a.focus = relic.split(1);
                a.color = color(a.focus);
                BodyArrays.putWorn(piece, a);
                sound(player, SoundEvents.AMETHYST_BLOCK_PLACE, 1f, 1.1f);
            }
            case SlatePanel.UNFOCUS -> {
                if (a == null || a.focus.isEmpty()) return;
                give(player, a.focus);
                a.focus = ItemStack.EMPTY;
                a.color = 0;
                BodyArrays.putWorn(piece, a);
                sound(player, SoundEvents.AMETHYST_BLOCK_BREAK, 1f, 1.2f);
            }
            case SlatePanel.POUR -> {
                if (a == null || a.strokes.isEmpty()) return;
                double room = SlatePanel.MAX_CHARGE[a.awl.rank()] - a.charge;
                SpatialCore core = SpatialCore.get(player).orElse(null);
                if (core == null || room <= 0) return;
                double amount = Math.min(SlatePanel.POUR_AMOUNT, Math.min(room, core.pool(ResourceKind.MANA).current()));
                if (amount <= 0 || !core.pool(ResourceKind.MANA).trySpend(amount)) return;
                core.markStateDirty();
                a.charge += amount;
                BodyArrays.putWorn(piece, a);
                sound(player, SoundEvents.BREWING_STAND_BREW, 0.5f, 1.6f);
            }
            default -> {
            }
        }
    }

    // --- the flesh's slate -----------------------------------------------------------------------------

    @Nullable
    private static Panels.Subject flesh(ServerPlayer player, String id) {
        LivingEntity target = target(player, id);
        if (target == null) return null;
        return new Panels.Subject() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public Panels.Built build(Map<Integer, Map<String, String>> views) {
                Page page = SlatePanel.page(fleshState(player, target), RelicContent.runes(), views.getOrDefault(0, Map.of()));
                Component name = target == player ? Component.translatable("panel.relicforge.flesh.yours") : target.getDisplayName();
                return new Panels.Built(new Panel(id, Txt.lit(name.getString()), 0xB0302A, List.of(page)), Map.of(SlatePanel.PAGE, 0));
            }

            @Override
            public void apply(int source, PanelAction action, Map<String, String> view) {
                SlatePanel.Change c = SlatePanel.apply(fleshState(player, target), RelicContent.runes(), action, view);
                if (c != null) changeFlesh(player, target, c, view);
                Panels.refresh(player.server, id);
            }
        };
    }

    @Nullable
    private static LivingEntity target(ServerPlayer player, String id) {
        int eid;
        try {
            eid = Integer.parseInt(id.substring(FLESH.length()));
        } catch (NumberFormatException e) {
            return null;
        }
        Entity e = player.level().getEntity(eid);
        if (!(e instanceof LivingEntity l) || !l.isAlive() || !mayCut(player, l)) return null;
        if (l != player && player.distanceToSqr(l) > REACH * REACH) return null;
        return l;
    }

    private static SlatePanel.State fleshState(ServerPlayer player, LivingEntity target) {
        BodyArray a = BodyArrays.flesh(target);
        Awl held = fleshAwl(player, target);
        Awl awl = held != null ? held : a != null ? a.awl : new Awl(0, 0, java.util.Set.of());
        boolean mine = a == null || a.owner.equals(player.getUUID());
        Focus focus = a == null ? null : a.focusInfo();
        return new SlatePanel.State("minecraft:pink_terracotta", a == null ? List.of() : a.strokes, awl, held != null, mine, focus,
                focus == null ? null : Txt.lit(a.focus.getHoverName().getString()), 0, 0, candidates(player), Ground.FLESH,
                target.getHealth(), BodyArrays.untaxedMax(target));
    }

    private static void changeFlesh(ServerPlayer player, LivingEntity target, SlatePanel.Change c, Map<String, String> view) {
        ServerLevel level = player.serverLevel();
        BodyArray a = BodyArrays.flesh(target);
        Awl held = fleshAwl(player, target);
        if (a != null && !a.owner.equals(player.getUUID())) return;
        switch (c.what()) {
            case "crumble" -> {
                bar(player, Component.translatable("message.relicforge.rune.crumble." + c.value()));
                sound(target, SoundEvents.SLIME_SQUISH_SMALL, 0.5f, 1.4f);
            }
            case SlatePanel.CARVE -> {
                if (held == null || !BodyRunes.cutsFlesh(held)) return;
                List<Stroke> draft = SlatePanel.draft(view);
                if (a == null) a = new BodyArray(player.getUUID(), held);
                a.awl = held;
                a.strokes.addAll(draft);
                SlatePanel.clearDraft(view);
                // The cut itself: it bleeds, never past the floor.
                float cut = (float) (BodyRunes.CUT_PER_RUNE * draft.size());
                float before = target.getHealth();
                target.setHealth((float) Math.max(BodyRunes.MIN_HEALTH, before - cut));
                BodyArrays.putFlesh(target, a);
                com.jams.relicforge.juice.Pain.spent(target, (before - target.getHealth()) / Math.max(1f, target.getMaxHealth()));
                InteractionHand hand = fleshHand(player, target);
                player.getItemInHand(hand).hurtAndBreak(draft.size(), player, p -> p.broadcastBreakEvent(hand));
                sound(target, SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, 1f, 0.7f);
                sound(target, SoundEvents.HONEY_BLOCK_BREAK, 0.6f, 0.6f);
                bleed(level, target, 14);
            }
            case SlatePanel.SCRAPE -> {
                if (a == null || a.strokes.isEmpty()) return;
                a.strokes.remove(a.strokes.size() - 1);
                BodyArrays.putFlesh(target, a);
                sound(target, SoundEvents.HONEY_BLOCK_SLIDE, 0.7f, 1.2f);
                bleed(level, target, 4);
            }
            case SlatePanel.FOCUS -> {
                ItemStack relic = takeRelic(player, c.value());
                if (relic == null || (a != null && !a.focus.isEmpty())) return;
                if (a == null) a = new BodyArray(player.getUUID(), held != null ? held : new Awl(0, 0, java.util.Set.of()));
                a.focus = relic.split(1);
                a.color = color(a.focus);
                BodyArrays.putFlesh(target, a);
                sound(target, SoundEvents.HONEY_BLOCK_PLACE, 1f, 0.8f);
                bleed(level, target, 6);
            }
            case SlatePanel.UNFOCUS -> {
                if (a == null || a.focus.isEmpty()) return;
                give(player, a.focus);
                a.focus = ItemStack.EMPTY;
                a.color = 0;
                BodyArrays.putFlesh(target, a);
                sound(target, SoundEvents.HONEY_BLOCK_BREAK, 1f, 1.1f);
            }
            default -> {
            }
        }
    }

    private static void bleed(ServerLevel level, LivingEntity e, int n) {
        level.sendParticles(BLOOD, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), n, e.getBbWidth() * 0.25, e.getBbHeight() * 0.15,
                e.getBbWidth() * 0.25, 0.02);
    }

    // --- shared -----------------------------------------------------------------------------------------

    /** Relics in the pack (flasks can't be set in a body). */
    private static List<SlatePanel.Candidate> candidates(ServerPlayer player) {
        List<SlatePanel.Candidate> out = new ArrayList<>();
        var inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack s = inv.items.get(i);
            if (s.getItem() instanceof RelicItem && RelicNbt.fromStack(s).isPresent()) out.add(new SlatePanel.Candidate(i, Txt.lit(s.getHoverName().getString())));
        }
        return out;
    }

    @Nullable
    private static ItemStack takeRelic(ServerPlayer player, String slotValue) {
        int slot;
        try {
            slot = Integer.parseInt(slotValue);
        } catch (NumberFormatException e) {
            return null;
        }
        var inv = player.getInventory();
        if (slot < 0 || slot >= inv.items.size()) return null;
        ItemStack s = inv.items.get(slot);
        return s.getItem() instanceof RelicItem && RelicNbt.fromStack(s).isPresent() ? s : null;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    static int color(ItemStack relic) {
        RelicGenome g = RelicNbt.fromStack(relic).orElse(null);
        return g == null ? 0 : VisualProfile.of(g.seed(), g.elements(), g.delivery(), g.rarity().ordinal()).primary();
    }

    /** The slate's background: a block of the piece's own stuff. */
    static String slateBlock(ItemStack piece) {
        String m = "";
        ArtifactProfile p = ArtifactNbt.profile(piece);
        if (p != null) m = p.material().id();
        else if (piece.getItem() instanceof ArmorItem a) m = a.getMaterial().getName();
        m = m.toLowerCase(Locale.ROOT);
        if (m.contains("netherite")) return "minecraft:netherite_block";
        if (m.contains("diamond")) return "minecraft:diamond_block";
        if (m.contains("gold")) return "minecraft:gold_block";
        if (m.contains("copper") || m.contains("bronze")) return "minecraft:cut_copper";
        if (m.contains("leather") || m.contains("hide") || m.contains("cloth") || m.contains("silk")) return "minecraft:brown_terracotta";
        if (m.contains("turtle") || m.contains("scute")) return "minecraft:green_terracotta";
        if (m.contains("bone")) return "minecraft:bone_block";
        if (m.contains("obsidian")) return "minecraft:obsidian";
        return "minecraft:iron_block";
    }

    private static void sound(Entity at, net.minecraft.sounds.SoundEvent s, float volume, float pitch) {
        at.level().playSound(null, at.getX(), at.getY(), at.getZ(), s, SoundSource.PLAYERS, volume, pitch);
    }

    private static void bar(ServerPlayer player, Component msg) {
        player.displayClientMessage(msg.copy().withStyle(ChatFormatting.GRAY), true);
    }
}
