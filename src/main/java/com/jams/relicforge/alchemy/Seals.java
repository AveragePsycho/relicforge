package com.jams.relicforge.alchemy;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.alchemy.SealPanel;
import com.jams.relicforge.core.alchemy.SealRunes;
import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.SlatePanel;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.item.FlaskItem;
import com.jams.relicforge.panel.Panels;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.rune.InscriptionService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Rune seals (rf114). At the Sealing Bench, with an awl in hand and flasks in the off hand, runes are pressed into
 * the flasks' wax ({@link SealPanel}, read by {@link SealRunes}). A sealed flask in the hotbar or off hand then goes
 * off on its own when its When rune trips: a draught drinks itself, a splash flask bursts at its bearer's feet, an
 * oil coats the blade in hand. One flask from the stack each time, then the seal rests for {@link SealRunes#REST}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Seals {
    private Seals() {}

    public static final String PREFIX = "seal:", TAG = "RelicforgeSeal";
    private static final double REACH_SQR = 8 * 8;
    private static final int SIGHT_TICKS = 10;

    static {
        Panels.resolver(PREFIX, Seals::subject);
    }

    // --- the seal on a flask ---------------------------------------------------------------------

    /** A seal as stamped on a flask: what was pressed, and what it reads as. */
    public record Stamp(List<Stroke> strokes, String when, double arg, double power, double toxic, int delay, int every) {}

    @Nullable
    public static Stamp stamp(ItemStack stack) {
        CompoundTag t = stack.getTagElement(TAG);
        if (t == null || !(stack.getItem() instanceof FlaskItem)) return null;
        List<Stroke> strokes = new ArrayList<>();
        for (String s : t.getString("Strokes").split("\\|")) {
            Stroke st = s.isEmpty() ? null : Stroke.decode(s);
            if (st != null) strokes.add(st);
        }
        return new Stamp(strokes, t.getString("When"), t.getDouble("Arg"), t.getDouble("Power"), t.getDouble("Toxic"), t.getInt("Delay"),
                Math.max(1, t.getInt("Every")));
    }

    static void press(ItemStack stack, List<Stroke> strokes, SealRunes.Seal seal) {
        CompoundTag t = stack.getOrCreateTagElement(TAG);
        t.putString("Strokes", String.join("|", strokes.stream().map(Stroke::encode).toList()));
        t.putString("When", seal.when());
        t.putDouble("Arg", seal.arg());
        t.putDouble("Power", seal.power());
        t.putDouble("Toxic", seal.toxic());
        t.putInt("Delay", seal.delayTicks());
        t.putInt("Every", seal.every());
    }

    /** The tooltip lines of a sealed flask. */
    public static List<Component> lines(ItemStack stack, Form form) {
        Stamp s = stamp(stack);
        if (s == null) return List.of();
        String arg = s.when().equals("wounded") ? Math.round(s.arg() * 100) + "%" : fmt(s.arg());
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable("tooltip.relicforge.seal." + form.id(), Component.translatable("tooltip.relicforge.seal.when." + s.when(), arg))
                .withStyle(ChatFormatting.GOLD));
        if (s.power() != 1) out.add(Component.translatable("tooltip.relicforge.seal.twists",
                Component.translatable("rune.relicforge.seal.amplify", fmt(s.power()), fmt(s.toxic()))).withStyle(ChatFormatting.YELLOW));
        if (s.delay() > 0) out.add(Component.translatable("tooltip.relicforge.seal.twists",
                Component.translatable("rune.relicforge.how.delay", fmt(s.delay() / 20.0))).withStyle(ChatFormatting.YELLOW));
        if (s.every() > 1) out.add(Component.translatable("tooltip.relicforge.seal.twists",
                Component.translatable("rune.relicforge.how.every", s.every())).withStyle(ChatFormatting.YELLOW));
        out.add(Component.translatable("tooltip.relicforge.seal.hotbar").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? Long.toString(Math.round(v)) : Double.toString(Math.round(v * 100) / 100.0);
    }

    // --- the bench's panel -----------------------------------------------------------------------------

    /** Used the Sealing Bench: opens the seal panel when an awl is in hand. False: not this player's business. */
    public static boolean openAt(ServerPlayer player, BlockPos pos) {
        if (InscriptionService.heldAwl(player) == null) return false;
        if (!sealable(player.getOffhandItem())) {
            player.displayClientMessage(Component.translatable("message.relicforge.seal.needs_flasks").withStyle(ChatFormatting.YELLOW), true);
            return true;
        }
        Panels.Subject s = subject(player, PREFIX + pos.asLong());
        if (s != null) Panels.open(player, s);
        return true;
    }

    private static boolean sealable(ItemStack stack) {
        return stack.getItem() instanceof FlaskItem && BrewNbt.fromStack(stack).isPresent();
    }

    @Nullable
    private static Panels.Subject subject(ServerPlayer player, String id) {
        BlockPos pos;
        try {
            pos = BlockPos.of(Long.parseLong(id.substring(PREFIX.length())));
        } catch (NumberFormatException e) {
            return null;
        }
        if (!player.level().getBlockState(pos).is(ModBlocks.SEALING_BENCH.get())) return null;
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > REACH_SQR) return null;
        return new Panels.Subject() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public Panels.Built build(Map<Integer, Map<String, String>> views) {
                SealPanel.State s = state(player);
                Page page = s == null ? new Page(SealPanel.PAGE, Txt.of("panel.relicforge.seal"),
                        com.jams.relicforge.core.ui.panel.Widgets.text(Txt.of("message.relicforge.seal.needs_flasks")))
                        : SealPanel.page(s, RelicContent.runes(), views.getOrDefault(0, Map.of()));
                return new Panels.Built(new Panel(id, Txt.of("block.relicforge.sealing_bench"), 0xC9A23A, List.of(page)), Map.of(SealPanel.PAGE, 0));
            }

            @Override
            public void apply(int source, PanelAction action, Map<String, String> view) {
                SealPanel.State s = state(player);
                if (s == null) return;
                SlatePanel.Change c = SealPanel.apply(s, RelicContent.runes(), action, view);
                if (c != null) change(player, pos, s, c, view);
            }
        };
    }

    @Nullable
    private static SealPanel.State state(ServerPlayer player) {
        ItemStack flasks = player.getOffhandItem();
        Awl awl = InscriptionService.heldAwl(player);
        Brew brew = BrewNbt.fromStack(flasks).orElse(null);
        if (awl == null || brew == null || !(flasks.getItem() instanceof FlaskItem)) return null;
        Stamp st = stamp(flasks);
        return new SealPanel.State(st == null ? List.of() : st.strokes(), awl, Txt.lit(flasks.getHoverName().getString()), brew.form(),
                flasks.getCount());
    }

    private static void change(ServerPlayer player, BlockPos pos, SealPanel.State s, SlatePanel.Change c, Map<String, String> view) {
        ServerLevel level = player.serverLevel();
        ItemStack flasks = player.getOffhandItem();
        switch (c.what()) {
            case "crumble" -> {
                player.displayClientMessage(Component.translatable("message.relicforge.rune.crumble." + c.value()).withStyle(ChatFormatting.GRAY), true);
                level.playSound(null, pos, SoundEvents.HONEYCOMB_WAX_ON, SoundSource.BLOCKS, 0.4f, 0.6f);
            }
            case SealPanel.PRESS -> {
                List<Stroke> draft = SlatePanel.draft(view);
                List<Stroke> all = new ArrayList<>(s.carved());
                all.addAll(draft);
                SealRunes.Result r = SealRunes.compile(all, RelicContent.runes(), s.awl());
                if (r.seal() == null) return;
                press(flasks, all, r.seal());
                SlatePanel.clearDraft(view);
                player.getMainHandItem().hurtAndBreak(draft.size(), player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
                level.playSound(null, pos, SoundEvents.HONEYCOMB_WAX_ON, SoundSource.BLOCKS, 1f, 0.8f);
                level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.6f, 1.4f);
                level.sendParticles(ParticleTypes.WAX_ON, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 12, 0.3, 0.1, 0.3, 0.02);
                player.displayClientMessage(Component.translatable("message.relicforge.seal.pressed", flasks.getCount())
                        .withStyle(ChatFormatting.GOLD), true);
                com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/sealed");
            }
            case SealPanel.BREAK -> {
                flasks.removeTagKey(TAG);
                level.playSound(null, pos, SoundEvents.HONEYCOMB_WAX_ON, SoundSource.BLOCKS, 1f, 1.5f);
                level.sendParticles(ParticleTypes.WAX_OFF, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 12, 0.3, 0.1, 0.3, 0.02);
                player.displayClientMessage(Component.translatable("message.relicforge.seal.broken").withStyle(ChatFormatting.GRAY), true);
            }
            default -> {
            }
        }
        Panels.refresh(player.server, PREFIX + pos.asLong());
    }

    // --- going off -----------------------------------------------------------------------------------

    /** What a player's seals saw last look, so each trigger fires on the change. */
    private static final class Watch {
        double health = 1;
        boolean burning;
        double sight = Double.MAX_VALUE;
        final Map<String, Long> rest = new HashMap<>();
        final Map<String, Integer> counts = new HashMap<>();
    }

    private static final Map<UUID, Watch> WATCH = new HashMap<>();

    /** Hotbar slots and the off hand. */
    private static List<Integer> slots(Inventory inv) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < Inventory.getSelectionSize(); i++) if (stamp(inv.items.get(i)) != null) out.add(i);
        if (stamp(inv.offhand.get(0)) != null) out.add(-1);
        return out;
    }

    private static ItemStack at(Inventory inv, int slot) {
        return slot < 0 ? inv.offhand.get(0) : inv.items.get(slot);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer p)) return;
        List<Integer> slots = slots(p.getInventory());
        Watch w = WATCH.get(p.getUUID());
        if (slots.isEmpty() && w == null) return;
        if (w == null) WATCH.put(p.getUUID(), w = new Watch());
        double health = p.getHealth() / Math.max(1, p.getMaxHealth());
        boolean burning = p.isOnFire();
        double sight = w.sight;
        boolean looked = p.tickCount % SIGHT_TICKS == 0;
        if (looked) sight = slots.stream().anyMatch(i -> "sight".equals(stamp(at(p.getInventory(), i)).when())) ? nearestSeen(p) : Double.MAX_VALUE;
        if (p.isAlive()) {
            for (int slot : slots) {
                Stamp s = stamp(at(p.getInventory(), slot));
                boolean go = switch (s.when()) {
                    case "wounded" -> SealRunes.crossed(w.health, health, s.arg());
                    case "burning" -> burning && !w.burning;
                    case "sight" -> looked && sight <= s.arg() && w.sight > s.arg();
                    case "pulse" -> p.tickCount % Math.max(20, (int) Math.round(s.arg() * 20)) == 0;
                    default -> false;
                };
                if (go) fire(p, w, slot, s);
            }
        }
        w.health = health;
        w.burning = burning;
        w.sight = sight;
    }

    /** How far off the nearest enemy in plain sight is. */
    private static double nearestSeen(ServerPlayer p) {
        double best = Double.MAX_VALUE;
        for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32), m -> m instanceof Enemy && m.isAlive())) {
            double d = m.distanceTo(p);
            if (d < best && p.hasLineOfSight(m)) best = d;
        }
        return best;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void struck(LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getAmount() > 0 && !event.isCanceled()) all(p, "struck");
    }

    /** The bearer cast a relic (CastingService). */
    public static void cast(ServerPlayer p) {
        all(p, "cast");
    }

    private static void all(ServerPlayer p, String when) {
        List<Integer> slots = slots(p.getInventory());
        if (slots.isEmpty()) return;
        Watch w = WATCH.computeIfAbsent(p.getUUID(), u -> new Watch());
        for (int slot : slots) {
            Stamp s = stamp(at(p.getInventory(), slot));
            if (when.equals(s.when())) fire(p, w, slot, s);
        }
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        WATCH.remove(event.getEntity().getUUID());
    }

    /** One flask off the stack in {@code slot} goes off, unless the seal is resting, waiting its count, or can't. */
    private static void fire(ServerPlayer p, Watch w, int slot, Stamp s) {
        ItemStack stack = at(p.getInventory(), slot);
        Brew brew = BrewNbt.fromStack(stack).orElse(null);
        if (brew == null) return;
        long now = p.level().getGameTime();
        String key = brew.seed() + "/" + stack.getTagElement(TAG);
        if (now < w.rest.getOrDefault(key, 0L)) return;
        if (s.every() > 1 && w.counts.merge(key, 1, Integer::sum) % s.every() != 0) return;
        w.rest.put(key, now + SealRunes.REST);
        Component name = stack.getHoverName();
        if (brew.form() == Form.DRAUGHT && AlchemyService.poisoned(p)) {
            p.displayClientMessage(Component.translatable("message.relicforge.seal.too_toxic", name).withStyle(ChatFormatting.DARK_GREEN), true);
            return;
        }
        if (brew.form() == Form.OIL && !FlaskItem.isWeapon(p.getMainHandItem())) {
            p.displayClientMessage(Component.translatable("message.relicforge.seal.no_blade", name).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        double strength = brew.freshness(BrewNbt.daysOld(stack, now)) * s.power();
        if (!p.getAbilities().instabuild) stack.shrink(1);
        ServerLevel level = p.serverLevel();
        // The wax cracks now; what's inside follows after any delay.
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.HONEYCOMB_WAX_ON, SoundSource.PLAYERS, 0.9f, 1.6f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.GLASS_HIT, SoundSource.PLAYERS, 0.5f, 1.8f);
        level.sendParticles(ParticleTypes.WAX_OFF, p.getX(), p.getY() + 1.0, p.getZ(), 8, 0.3, 0.3, 0.3, 0.05);
        p.displayClientMessage(Component.translatable("message.relicforge.seal.fired", name).withStyle(ChatFormatting.GOLD), true);
        Runnable go = () -> release(p, brew, s, strength);
        if (s.delay() > 0) RelicScheduler.later(s.delay(), go);
        else go.run();
    }

    private static void release(ServerPlayer p, Brew brew, Stamp s, double strength) {
        if (!p.isAlive() || p.hasDisconnected()) return;
        switch (brew.form()) {
            case DRAUGHT -> {
                AlchemyService.drink(p, brew, strength, s.toxic());
                AlchemyEvents.discovered(p, brew);
                bottle(p);
            }
            case SPLASH -> AlchemyService.splash(p.serverLevel(), p.position().add(0, 0.2, 0), brew, p, strength);
            case OIL -> {
                ItemStack weapon = p.getMainHandItem();
                if (FlaskItem.isWeapon(weapon)) AlchemyService.coat(p, weapon, brew);
                bottle(p);
            }
        }
    }

    private static void bottle(ServerPlayer p) {
        if (p.getAbilities().instabuild) return;
        if (!p.getInventory().add(new ItemStack(Items.GLASS_BOTTLE))) p.drop(new ItemStack(Items.GLASS_BOTTLE), false);
    }
}
