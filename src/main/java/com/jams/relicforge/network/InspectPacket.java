package com.jams.relicforge.network;

import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.registry.ModAttributes;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.StatValues;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server to client (Crews, G5A): a Crew-mate's build as it stands, for the read-only Inspect screen: their character
 * sheet's numbers, their Spatial Core's relics and trinkets, what they wear and hold, and the titles they wear. Taken
 * once when asked; nothing streams while the screen is open.
 *
 * @param spent  points spent per attribute (Attribute order)
 * @param attrs  attribute totals (Attribute order)
 * @param pools  max Mana, Mana regen, max Stamina, Stamina regen (the sheet's real numbers)
 * @param core   the core's relic slots then its trinkets
 * @param gear   head, chest, legs, feet, main hand, off hand, then worn trinkets (Curios)
 * @param titles worn titles' names and rank colours
 */
public record InspectPacket(UUID id, String name, long xp, int[] spent, double[] attrs, Map<String, Double> derived, double[] pools,
                            List<ItemStack> core, List<ItemStack> gear, List<String> titles, int[] titleColours) {
    private static final int MAX_ITEMS = 48, MAX_STATS = 128;

    public static InspectPacket of(ServerPlayer p) {
        int[] spent = new int[Attribute.values().length];
        long xp = 0;
        List<ItemStack> core = new ArrayList<>();
        List<ItemStack> trinkets = new ArrayList<>();
        SpatialCore sc = SpatialCore.get(p).orElse(null);
        if (sc != null) {
            xp = sc.stats().xp();
            for (Attribute a : Attribute.values()) spent[a.ordinal()] = sc.stats().spent(a);
            for (int i = 0; i < SpatialCore.SLOTS; i++) core.add(sc.getSlot(i).copy());
            for (int i = 0; i < SpatialCore.TRINKETS; i++) {
                core.add(sc.getTrinket(i).copy());
                trinkets.add(sc.getTrinket(i));
            }
        }
        double[] attrs = new double[Attribute.values().length];
        StatValues.attributes(p).forEach((a, v) -> attrs[a.ordinal()] = v);
        Map<String, Double> derived = new LinkedHashMap<>(StatValues.derived(p));
        double[] pools = {pool(p, ModAttributes.MAX_MANA.get()), pool(p, ModAttributes.MANA_REGEN.get()),
                pool(p, ModAttributes.MAX_STAMINA.get()), pool(p, ModAttributes.STAMINA_REGEN.get())};
        List<ItemStack> gear = new ArrayList<>();
        for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) gear.add(p.getItemBySlot(s).copy());
        List<ItemStack> worn = com.jams.relicforge.compat.CuriosCompat.withCurios(p, List.of());
        for (ItemStack s : worn) if (!s.isEmpty()) gear.add(s.copy());
        List<String> titles = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        for (var t : com.jams.relicforge.research.Research.wearing(p)) {
            titles.add(t.name());
            colours.add(com.jams.relicforge.juice.JuiceItems.color(t.rank()));
        }
        return new InspectPacket(p.getUUID(), p.getGameProfile().getName(), xp, spent, attrs, derived, pools, core, gear, titles,
                colours.stream().mapToInt(Integer::intValue).toArray());
    }

    private static double pool(ServerPlayer p, net.minecraft.world.entity.ai.attributes.Attribute attr) {
        AttributeInstance inst = p.getAttribute(attr);
        return inst == null ? Double.NaN : inst.getValue();
    }

    /** The derived stats as the sheet wants them, every stat present. */
    public Map<String, Double> derivedFull() {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Stats.Def d : Stats.all()) out.put(d.id(), derived.getOrDefault(d.id(), d.base()));
        return out;
    }

    public Map<Attribute, Double> attributes() {
        Map<Attribute, Double> out = new EnumMap<>(Attribute.class);
        for (Attribute a : Attribute.values()) out.put(a, attrs[a.ordinal()]);
        return out;
    }

    public static void encode(InspectPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.id);
        buf.writeUtf(msg.name, 32);
        buf.writeVarLong(msg.xp);
        buf.writeVarIntArray(msg.spent);
        buf.writeVarInt(msg.attrs.length);
        for (double d : msg.attrs) buf.writeDouble(d);
        int n = Math.min(MAX_STATS, msg.derived.size());
        buf.writeVarInt(n);
        int i = 0;
        for (Map.Entry<String, Double> e : msg.derived.entrySet()) {
            if (i++ >= n) break;
            buf.writeUtf(e.getKey(), 64);
            buf.writeDouble(e.getValue());
        }
        for (int k = 0; k < 4; k++) buf.writeDouble(msg.pools[k]);
        items(buf, msg.core);
        items(buf, msg.gear);
        n = Math.min(8, msg.titles.size());
        buf.writeVarInt(n);
        for (int k = 0; k < n; k++) {
            buf.writeUtf(msg.titles.get(k), 96);
            buf.writeInt(msg.titleColours[k]);
        }
    }

    private static void items(FriendlyByteBuf buf, List<ItemStack> list) {
        int n = Math.min(MAX_ITEMS, list.size());
        buf.writeVarInt(n);
        for (int k = 0; k < n; k++) buf.writeItem(list.get(k));
    }

    private static List<ItemStack> items(FriendlyByteBuf buf) {
        int n = Math.min(MAX_ITEMS, buf.readVarInt());
        List<ItemStack> out = new ArrayList<>(n);
        for (int k = 0; k < n; k++) out.add(buf.readItem());
        return out;
    }

    public static InspectPacket decode(FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        String name = buf.readUtf(32);
        long xp = buf.readVarLong();
        int[] spent = buf.readVarIntArray(16);
        int na = Math.min(16, buf.readVarInt());
        double[] attrs = new double[Attribute.values().length];
        for (int k = 0; k < na; k++) {
            double d = buf.readDouble();
            if (k < attrs.length) attrs[k] = d;
        }
        int n = Math.min(MAX_STATS, buf.readVarInt());
        Map<String, Double> derived = new LinkedHashMap<>();
        for (int k = 0; k < n; k++) derived.put(buf.readUtf(64), buf.readDouble());
        double[] pools = new double[4];
        for (int k = 0; k < 4; k++) pools[k] = buf.readDouble();
        List<ItemStack> core = items(buf), gear = items(buf);
        n = Math.min(8, buf.readVarInt());
        List<String> titles = new ArrayList<>();
        int[] colours = new int[n];
        for (int k = 0; k < n; k++) {
            titles.add(buf.readUtf(96));
            colours[k] = buf.readInt();
        }
        int[] fullSpent = new int[Attribute.values().length];
        System.arraycopy(spent, 0, fullSpent, 0, Math.min(spent.length, fullSpent.length));
        return new InspectPacket(id, name, xp, fullSpent, attrs, derived, pools, core, gear, titles, colours);
    }

    public static void handle(InspectPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.crew.InspectScreen.open(msg));
    }
}
