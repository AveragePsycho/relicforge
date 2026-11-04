package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rune.works.GrandWrits;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.network.GrandLostPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Writ Leaves and the world's lost words (design automation/inscriptions/writs-design.md section 7). Each world loses
 * two or three words of each grand work's writ ({@link GrandWrits#lost}, from its seed); a Leaf shows one of them. A
 * Leaf comes blank out of loot and is written the first time it's carried, so a Leaf from any chest or boss names this
 * world's words. Players learn where the lost chambers are (not what fills them) when they join, so the Smith's Guide
 * can show those chambers scratched out.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WritLeaves {
    private WritLeaves() {}

    /**
     * A Leaf's chance in a treasure-tier chest, in a Department Head's or the Leviathan's drop, in a Hold's vault and
     * in an Annex site's prize (the Archivist finale gives one to everyone who took part).
     */
    public static final double CHEST_CHANCE = 0.04, BOSS_CHANCE = 0.35, VAULT_CHANCE = 0.25, ANNEX_CHANCE = 0.30;

    /** A blank Leaf (written when first carried). */
    public static ItemStack blank() {
        return new ItemStack(ModItems.WRIT_LEAF.get());
    }

    public static boolean read(ItemStack st) {
        return st.getTag() != null && st.getTag().contains("Word");
    }

    public static String kind(ItemStack st) {
        return st.getTag() == null ? "" : st.getTag().getString("Kind");
    }

    public static int writ(ItemStack st) {
        return st.getTag() == null ? 0 : st.getTag().getInt("Writ");
    }

    public static int chamber(ItemStack st) {
        return st.getTag() == null ? 0 : st.getTag().getInt("Chamber");
    }

    public static String word(ItemStack st) {
        return st.getTag() == null ? "" : st.getTag().getString("Word");
    }

    /** Writes one of this world's lost words, of a grand work at random, on a blank Leaf. */
    public static void fill(ItemStack st, ServerLevel level) {
        fill(st, level, null);
    }

    /** P14b (Q26 A): how much likelier a lost word is of a grand kind the reader owns or stands near. */
    static final int LEAN = 6;
    /** How near (in chunks) a grand work counts as near the reader. */
    static final int NEAR_CHUNKS = 6;

    /**
     * P14b (Q26 A): as {@link #fill(ItemStack, ServerLevel)}, but leaning toward grand kinds {@code reader} has carved
     * or stands near, so a Leaf found mid-build tends to help the build (written when first carried).
     */
    public static void fill(ItemStack st, ServerLevel level, @javax.annotation.Nullable net.minecraft.world.entity.player.Player reader) {
        java.util.Set<ModuleKind> lean = reader == null ? java.util.Set.of() : near(level, reader);
        if (!lean.isEmpty()) {
            List<GrandWrits.Lost> all = new ArrayList<>();
            List<ModuleKind> kinds = new ArrayList<>();
            List<Integer> weights = new ArrayList<>();
            long seed = level.getServer().overworld().getSeed();
            int total = 0;
            for (ModuleKind k : ModuleKind.values()) {
                if (!k.grand()) continue;
                for (GrandWrits.Lost l : GrandWrits.lost(k, seed, RelicContent.writs())) {
                    int wgt = lean.contains(k) ? LEAN : 1;
                    all.add(l);
                    kinds.add(k);
                    weights.add(wgt);
                    total += wgt;
                }
            }
            if (all.isEmpty()) return;
            int roll = level.random.nextInt(total), i = 0;
            while (roll >= weights.get(i)) roll -= weights.get(i++);
            write(st, kinds.get(i), all.get(i));
            return;
        }
        fillAny(st, level);
    }

    /** Grand kinds the reader owns anywhere in this level, or that stand within {@link #NEAR_CHUNKS} of them. */
    private static java.util.Set<ModuleKind> near(ServerLevel level, net.minecraft.world.entity.player.Player reader) {
        java.util.Set<ModuleKind> out = java.util.EnumSet.noneOf(ModuleKind.class);
        InscriptionData data = InscriptionData.get(level);
        int cx = reader.chunkPosition().x, cz = reader.chunkPosition().z;
        for (InscriptionData.Face f : data.all()) {
            Inscription ins = f.inscription();
            if (!ins.live()) continue;
            ModuleKind k = com.jams.relicforge.core.rune.works.Works.module(ins.compiled().program());
            if (k == null || !k.grand()) continue;
            boolean mine = reader.getUUID().equals(ins.owner);
            boolean close = Math.abs((f.pos().getX() >> 4) - cx) <= NEAR_CHUNKS && Math.abs((f.pos().getZ() >> 4) - cz) <= NEAR_CHUNKS;
            if (mine || close) out.add(k);
        }
        return out;
    }

    private static void write(ItemStack st, ModuleKind kind, GrandWrits.Lost l) {
        CompoundTag t = st.getOrCreateTag();
        t.putString("Kind", kind.id);
        t.putInt("Writ", l.writ());
        t.putInt("Chamber", l.chamber());
        t.putString("Word", l.word());
    }

    private static void fillAny(ItemStack st, ServerLevel level) {
        List<GrandWrits.Lost> all = new ArrayList<>();
        List<ModuleKind> kinds = new ArrayList<>();
        long seed = level.getServer().overworld().getSeed();
        for (ModuleKind k : ModuleKind.values()) {
            if (!k.grand()) continue;
            for (GrandWrits.Lost l : GrandWrits.lost(k, seed, RelicContent.writs())) {
                all.add(l);
                kinds.add(k);
            }
        }
        if (all.isEmpty()) return;
        RandomSource r = level.random;
        int i = r.nextInt(all.size());
        GrandWrits.Lost l = all.get(i);
        CompoundTag t = st.getOrCreateTag();
        t.putString("Kind", kinds.get(i).id);
        t.putInt("Writ", l.writ());
        t.putInt("Chamber", l.chamber());
        t.putString("Word", l.word());
    }

    /** Secrets (the unwritten glyphs): a Leaf for every one of this world's lost words. */
    public static List<ItemStack> all(ServerLevel level) {
        List<ItemStack> out = new ArrayList<>();
        long seed = level.getServer().overworld().getSeed();
        for (ModuleKind k : ModuleKind.values()) {
            if (!k.grand()) continue;
            for (GrandWrits.Lost l : GrandWrits.lost(k, seed, RelicContent.writs())) {
                ItemStack st = blank();
                CompoundTag t = st.getOrCreateTag();
                t.putString("Kind", k.id);
                t.putInt("Writ", l.writ());
                t.putInt("Chamber", l.chamber());
                t.putString("Word", l.word());
                out.add(st);
            }
        }
        return out;
    }

    /** Where this world's lost chambers are, as the guide needs them: "kind:writ.chamber,..." between ";" (never the words). */
    static String places(MinecraftServer server) {
        long seed = server.overworld().getSeed();
        List<String> out = new ArrayList<>();
        for (ModuleKind k : ModuleKind.values()) {
            if (!k.grand()) continue;
            List<String> at = new ArrayList<>();
            for (GrandWrits.Lost l : GrandWrits.lost(k, seed, RelicContent.writs())) at.add(l.writ() + "." + l.chamber());
            if (!at.isEmpty()) out.add(k.id + ":" + String.join(",", at));
        }
        return String.join(";", out);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new GrandLostPacket(places(p.server)));
        }
    }
}
