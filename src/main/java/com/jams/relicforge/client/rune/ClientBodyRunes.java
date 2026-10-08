package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rune.Ground;
import com.jams.relicforge.core.rune.SlatePanel;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.network.BodyRunePacket;
import com.jams.relicforge.rune.BodyArray;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Runes carved into bodies as the client knows them (armour and flesh awling): the scars in each creature's
 * flesh (sent by the server), the runes in armour (read off the item), and when each last flared. Drawn by
 * {@link BodyRuneLayer}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientBodyRunes {
    private ClientBodyRunes() {}

    /** A creature's flesh runes, and their colour. */
    record Flesh(List<Stroke> strokes, int color) {}

    private static final Map<Integer, Flesh> FLESH = new HashMap<>();
    /** When each body's runes last flared, by entity id * 8 + slot (0-3 armour, 4 flesh). */
    private static final Map<Long, Long> FLARES = new HashMap<>();
    /** Strokes decoded from armour tags, by their encoded text. */
    private static final Map<String, List<Stroke>> DECODED = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<Stroke>> e) {
            return size() > 256;
        }
    };
    static final float FLARE_TICKS = 24;
    private static final Random RANDOM = new Random();

    public static void receive(BodyRunePacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (!msg.fired()) {
            List<Stroke> strokes = BodyArray.strokes(msg.strokes());
            Flesh old = FLESH.get(msg.entity());
            if (strokes.isEmpty()) FLESH.remove(msg.entity());
            else FLESH.put(msg.entity(), new Flesh(strokes, msg.color()));
            // Fresh cuts flare as they're made.
            if (old == null || strokes.size() > old.strokes().size()) FLARES.put(key(msg.entity(), 4), level.getGameTime());
            return;
        }
        FLARES.put(key(msg.entity(), msg.slot()), level.getGameTime());
        Entity e = level.getEntity(msg.entity());
        if (!(e instanceof LivingEntity l)) return;
        // Sparks of the focus's colour off armour; a spray of blood from flesh.
        boolean flesh = msg.slot() == 4;
        int c = flesh ? 0x9A1010 : msg.color() == 0 ? 0xC8D0D8 : msg.color();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f),
                flesh ? 1.1f : 0.8f);
        double y = l.getY() + l.getBbHeight() * (flesh ? 0.6 : 0.2 + 0.22 * Math.max(0, msg.slot()));
        for (int i = 0; i < 14; i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2, r = l.getBbWidth() * 0.55;
            level.addParticle(dust, l.getX() + Math.cos(a) * r, y + (RANDOM.nextDouble() - 0.5) * 0.3, l.getZ() + Math.sin(a) * r,
                    Math.cos(a) * 0.08, 0.04, Math.sin(a) * 0.08);
        }
    }

    static long key(int entity, int slot) {
        return entity * 8L + slot;
    }

    /** A creature's flesh runes, or null. */
    static Flesh flesh(int entity) {
        return FLESH.get(entity);
    }

    static boolean anyFlesh() {
        return !FLESH.isEmpty();
    }

    /** How bright a body's runes flare now: 1 just fired, fading to 0. */
    static float flare(int entity, int slot, float now) {
        if (FLARES.isEmpty()) return 0;
        Long at = FLARES.get(key(entity, slot));
        if (at == null) return 0;
        float age = now - at;
        if (age < 0 || age > FLARE_TICKS) {
            FLARES.remove(key(entity, slot));
            return 0;
        }
        return 1 - age / FLARE_TICKS;
    }

    /** The runes in an armour piece, decoded once. */
    static List<Stroke> worn(CompoundTag t) {
        String s = t.getString("Strokes");
        if (s.isEmpty()) return List.of();
        return DECODED.computeIfAbsent(s, BodyArray::strokes);
    }

    /** How full an armour piece's runes are of their charge, 0..1. */
    static float fill(CompoundTag t) {
        int rank = Math.max(0, Math.min(4, t.getInt("AwlRank")));
        return (float) Math.min(1, t.getDouble("Charge") / SlatePanel.MAX_CHARGE[rank]);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            FLESH.clear();
            FLARES.clear();
        }
    }

    /** Carved armour says what its runes do. */
    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        CompoundTag t = stack.getItem() instanceof ArmorItem ? stack.getTagElement(BodyArray.TAG) : null;
        if (t == null) return;
        BodyArray a = BodyArray.load(t);
        if (a == null || a.strokes.isEmpty()) return;
        List<Component> tip = event.getToolTip();
        tip.add(Component.translatable("tooltip.relicforge.worn.carved", a.strokes.size()).withStyle(ChatFormatting.GOLD));
        var r = a.compiled(Ground.ARMOUR);
        if (r.program() != null) {
            for (Map<String, Object> line : r.program().lines()) {
                tip.add(Component.literal("  ").append(com.jams.relicforge.client.panel.PanelScreen.text(line)).withStyle(ChatFormatting.YELLOW));
            }
        } else {
            tip.add(Component.translatable("tooltip.relicforge.worn.unfinished").withStyle(ChatFormatting.RED));
        }
        if (!a.focus.isEmpty()) tip.add(Component.translatable("tooltip.relicforge.worn.focus", a.focus.getHoverName()).withStyle(ChatFormatting.AQUA));
        tip.add(Component.translatable("tooltip.relicforge.worn.charge", Math.round(a.charge), Math.round(SlatePanel.MAX_CHARGE[a.awl.rank()]))
                .withStyle(ChatFormatting.BLUE));
    }
}
