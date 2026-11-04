package com.jams.relicforge.stats;

import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatBook;
import com.jams.relicforge.core.stats.StatRules;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StatsPacket;
import com.jams.relicforge.registry.ModAttributes;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.network.PacketDistributor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps a player's stats live (server side, ticked with the Spatial Core): spent points become
 * modifiers on the core attributes, the core attributes feed the derived stats (more modifiers),
 * and the derived stats become the rule book that scales their relics. Also pays out Assimilation
 * XP, levels up, regenerates health, and pays for discoveries.
 *
 * <p>Every modifier is transient and rebuilt from the saved points, so nothing piles up in the save
 * and gear from other mods simply adds on top.
 */
public final class StatService {
    private StatService() {}

    public static void tick(ServerPlayer player, SpatialCore core) {
        PlayerStats st = core.stats();
        com.jams.relicforge.leaf.margin.MarginLive.tick(player, st); // the Margin's sometimes-Glosses and crew Glosses
        boolean dirty = st.consumeDirty();
        boolean second = player.tickCount % 20 == 0;
        if (!dirty && !second) return;

        // Points onto the core attributes.
        for (Attribute a : Attribute.values()) {
            modifier(player, ModAttributes.CORE.get(a).get(), uuid("points/" + a.id()), "assimilation", st.spent(a),
                    AttributeModifier.Operation.ADDITION);
        }
        // Core attributes onto the derived stats.
        var attributes = StatValues.attributes(player);
        com.jams.relicforge.core.leaf.margin.MarginRules.attributes(attributes, core.marginKeys()); // the Margin's Wit to Speed
        Map<String, Double> fed = StatRules.fromAttributes(attributes);
        if (core.marginKeys().contains("heavy_casting")) { // the Margin's Heavy Casting
            var noIntellect = new java.util.EnumMap<>(attributes);
            noIntellect.put(Attribute.INTELLECT, 0.0);
            fed = new java.util.HashMap<>(fed);
            com.jams.relicforge.core.leaf.margin.MarginRules.heavyCasting(fed, StatRules.fromAttributes(noIntellect));
        }
        for (Stats.Def d : Stats.all()) {
            net.minecraft.world.entity.ai.attributes.Attribute target = ModAttributes.statAttribute(d.id());
            if (target == null) continue;
            AttributeModifier.Operation op = d.kind() == Stats.Kind.MULTIPLIER
                    ? AttributeModifier.Operation.MULTIPLY_BASE : AttributeModifier.Operation.ADDITION;
            modifier(player, target, uuid("feed/" + d.id()), "attributes", fed.getOrDefault(d.id(), 0.0), op);
        }
        // New Leaf's Margin: what the inked places give, as modifiers of their own.
        Map<String, Double> margin = new java.util.HashMap<>(com.jams.relicforge.leaf.margin.MarginService.steady(st));
        com.jams.relicforge.leaf.margin.MarginLive.now(player, st).forEach((k, v) -> margin.merge(k, v, Double::sum));
        // The Rubrics and Seals that change stats (Hollow Core's toughness, Turn Aside's speed into armour).
        if (core.marginKeys().contains("melded")) { // the Margin's Melded: every element resistance up to the highest
            Map<String, Double> own = new java.util.HashMap<>();
            for (String e : Stats.ELEMENTS) own.put(Stats.resistance(e), ownValue(player, Stats.resistance(e)));
            com.jams.relicforge.core.leaf.margin.MarginRules.melded(margin, own);
        }
        if (!core.marginKeys().isEmpty())
            com.jams.relicforge.core.leaf.margin.MarginRules.stats(margin, core.marginKeys(), moveElse(player) + margin.getOrDefault(Stats.MOVE_SPEED, 0.0),
                    com.jams.relicforge.leaf.margin.MarginKeys.sustaining(core));
        for (Stats.Def d : Stats.all()) {
            net.minecraft.world.entity.ai.attributes.Attribute target = ModAttributes.statAttribute(d.id());
            if (target == null) continue;
            AttributeModifier.Operation op = d.kind() == Stats.Kind.MULTIPLIER
                    ? AttributeModifier.Operation.MULTIPLY_BASE : AttributeModifier.Operation.ADDITION;
            modifier(player, target, uuid("margin/" + d.id()), "margin", margin.getOrDefault(d.id(), 0.0), op);
        }
        // Derived stats onto the relics.
        core.setStatBook(StatBook.of(StatValues.derived(player)));

        if (second) {
            double regen = StatValues.raw(player, Stats.HEALTH_REGEN);
            // Out of the fight only: five seconds unhurt.
            if (regen > 0 && player.isAlive() && player.getHealth() < player.getMaxHealth()
                    && st.outOfCombat(player.level().getGameTime())
                    && com.jams.relicforge.leaf.margin.MarginKeys.regenerates(player, regen)) player.heal((float) regen);
            discover(player, core);
        }
        if (dirty) sync(player, core);
    }

    /** A player's Assimilation level (1 without a core). */
    public static int level(ServerPlayer player) {
        return Assimilation.levelFor(xp(player));
    }

    /** What each New Leaf page adds to {@link #threat}: the Margin, an Illumination and Paragon behind it. */
    public static final int THREAT_PER_PAGE = 4;

    /**
     * Audit 2026-11-04 finding 6: how strong the world should take a player to be, for mob, Hive and Overtime scaling.
     * A New Leaf sets XP back to nothing but keeps the gear, the Margin and the Illumination, so it reads the highest
     * level ever reached (Paragon past 60 counted as {@link com.jams.relicforge.core.blight.HiveGrowth#level} does) and
     * adds {@link #THREAT_PER_PAGE} a page.
     */
    public static int threat(ServerPlayer player) {
        return SpatialCore.get(player).map(core -> {
            var st = core.stats();
            int now = com.jams.relicforge.core.blight.HiveGrowth.level(st.xp());
            return Math.max(now, st.peak()) + THREAT_PER_PAGE * st.leaf().leaves();
        }).orElse(1);
    }

    /** A player's Assimilation XP (0 without a core). */
    public static long xp(ServerPlayer player) {
        return SpatialCore.get(player).map(core -> core.stats().xp()).orElse(0L);
    }

    /** XP for something done; levels up with a flourish. */
    public static void award(ServerPlayer player, long xp) {
        if (xp <= 0) return;
        SpatialCore.get(player).ifPresent(core -> {
            PlayerStats st = core.stats();
            // New Leaf: every page turned makes the same deed worth less (+30% to earn a level, per page).
            // The Mentor Echo: an ally who stood higher, close by, makes it go further.
            long mentored = Math.round(xp * com.jams.relicforge.leaf.LeafEchoes.mentored(player, st.level()));
            long earned = com.jams.relicforge.core.leaf.Leaves.afterPenalty(mentored, st.leaf().leaves());
            int gained = st.addXp(earned);
            player.displayClientMessage(Component.translatable("message.relicforge.assimilation_xp", earned).withStyle(ChatFormatting.DARK_AQUA), true);
            if (gained > 0) levelUp(player, st);
            if (gained > 0 && st.level() >= 10) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/level_10");
            if (gained > 0 && st.level() >= 30) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/level_30");
            // Guide pass (2026-10-27): 20 opens the Blight, 50 writes the New Leaf page, 60 turns one.
            for (int at : new int[] {20, 40, 50, 60})
                if (gained > 0 && st.level() >= at) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/level_" + at);
            if (com.jams.relicforge.core.leaf.Leaves.paragon(st.xp()) > 0) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/paragon");
            sync(player, core);
        });
    }

    private static void levelUp(ServerPlayer player, PlayerStats st) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1f, 0.7f);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 1.2f);
        player.serverLevel().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + 1, player.getZ(), 40, 0.5, 0.8, 0.5, 0.3);
        com.jams.relicforge.juice.Juice.banner(player, Component.translatable("message.relicforge.juice.assimilation", st.level()), // rf442
                Component.translatable("message.relicforge.juice.assimilation_line", st.unspent(), Component.keybind("key.relicforge.character")),
                0xD58CFF, null); // P4: the banner carries the key; the chat line that repeated it is gone
    }

    /** Each new axis entry in the core pays out once. */
    private static void discover(ServerPlayer player, SpatialCore core) {
        PlayerStats st = core.stats();
        List<String> found = new ArrayList<>();
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = core.genome(i);
            if (g == null) continue;
            for (String key : entries(g)) if (st.discover(key)) found.add(key);
        }
        if (found.isEmpty()) return;
        // New Leaf, Second Sight: first finds pay more.
        long xp = Math.round(found.size() * Assimilation.DISCOVERY * com.jams.relicforge.leaf.LeafEchoes.firstFind(player));
        award(player, xp);
        // P4: action bar, not chat (after the award, whose own XP line would cover it).
        player.displayClientMessage(Component.translatable("message.relicforge.discovered", found.size(), xp).withStyle(ChatFormatting.AQUA), true);
    }

    static List<String> entries(RelicGenome g) {
        List<String> out = new ArrayList<>();
        if (!g.delivery().isEmpty()) out.add("delivery:" + g.delivery());
        if (g.hasForm()) out.add("form:" + g.form());
        for (String p : g.payloads()) out.add("payload:" + p);
        for (String m : g.motifs()) out.add("motif:" + m);
        for (String m : g.modifiers()) out.add("modifier:" + m);
        for (String e : g.elements()) out.add("element:" + e);
        for (String r : g.roles()) out.add("role:" + r);
        if (!g.boon().isEmpty()) out.add("boon:" + g.boon());
        if (!g.trigger().isEmpty()) out.add("trigger:" + g.trigger());
        return out;
    }

    public static void sync(ServerPlayer player, SpatialCore core) {
        PlayerStats st = core.stats();
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StatsPacket(st.xp(), st.spentArray(), st.leaf().leaves(),
                st.leaf().path() == null ? "" : st.leaf().path().id(), echoBits(st)));
    }

    /** New Leaf: the Echoes carried, one bit per Echo (for the client's previews). */
    private static int echoBits(PlayerStats st) {
        int bits = 0;
        for (com.jams.relicforge.core.leaf.Echo e : st.leaf().echoes()) bits |= 1 << e.ordinal();
        return bits;
    }

    /** A derived stat's value without the Margin's own modifier on it. */
    private static double ownValue(ServerPlayer player, String stat) {
        double raw = StatValues.raw(player, stat);
        var target = ModAttributes.statAttribute(stat);
        AttributeInstance inst = target == null ? null : player.getAttribute(target);
        AttributeModifier mine = inst == null ? null : inst.getModifier(uuid("margin/" + stat));
        return raw - (mine == null || mine.getOperation() != AttributeModifier.Operation.ADDITION ? 0 : mine.getAmount());
    }

    /** Move speed from everything but the Margin (the multiplying modifiers on movement speed, sprinting left out). */
    private static double moveElse(ServerPlayer player) {
        AttributeInstance inst = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if (inst == null) return 0;
        UUID own = uuid("margin/" + Stats.MOVE_SPEED);
        UUID sprint = UUID.fromString("662A6B8D-DA3E-4C1C-8813-96EA6097278D");
        double sum = 0;
        for (AttributeModifier m : inst.getModifiers(AttributeModifier.Operation.MULTIPLY_BASE))
            if (!m.getId().equals(own) && !m.getId().equals(sprint)) sum += m.getAmount();
        return sum;
    }

    static UUID uuid(String name) {
        return UUID.nameUUIDFromBytes(("relicforge:" + name).getBytes(StandardCharsets.UTF_8));
    }

    private static void modifier(ServerPlayer player, net.minecraft.world.entity.ai.attributes.Attribute attribute, UUID id, String name,
                                 double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = player.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier current = inst.getModifier(id);
        if (current != null && Math.abs(current.getAmount() - amount) < 1e-9 && current.getOperation() == op) return;
        if (current != null) inst.removeModifier(id);
        if (Math.abs(amount) > 1e-9) inst.addTransientModifier(new AttributeModifier(id, name, amount, op));
    }
}
