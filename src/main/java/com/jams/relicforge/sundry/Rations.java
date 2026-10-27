package com.jams.relicforge.sundry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * A ration's boon, lent for a while (design v2.1: a passive roll in a body you eat). It's lent the way a Reliquary Choir
 * lends a boon (rune.Choirs), so BoonService applies it as it would a worn relic's; the server-side boons only, which is
 * why the sundry pool keeps rations to those (core.sundry.SundryPool.RATION_BOONS). Kept with the player through a relog
 * and a death, until it runs out.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Rations {
    private Rations() {}

    static final String KEY = "RelicforgeRations";
    /** The persistent-data key, for Choirs to see whether anything is lent at all. */
    public static final String KEY_NAME = KEY;
    /** One ration's boon at a time per boon: eating a second of the same boon starts its time over. */
    public static final int MAX_LENT = 6;

    /** How long a ration of this rank lends its boon: two minutes, a minute more a rank. */
    public static int seconds(RelicGenome relic) {
        return 120 + 60 * relic.rarity().ordinal();
    }

    /** Eaten: {@code relic}'s boon for its time. */
    static void lend(ServerPlayer p, RelicGenome relic) {
        long until = p.level().getGameTime() + seconds(relic) * 20L;
        ListTag list = p.getPersistentData().getList(KEY, Tag.TAG_COMPOUND);
        ListTag kept = new ListTag();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            if (t.getLong("Until") <= p.level().getGameTime()) continue;
            if (RelicNbt.read(t.getCompound("Relic")).map(g -> g.boon().equals(relic.boon())).orElse(true)) continue;
            kept.add(t);
        }
        while (kept.size() >= MAX_LENT) kept.remove(0);
        CompoundTag t = new CompoundTag();
        t.put("Relic", RelicNbt.write(relic));
        t.putLong("Until", until);
        kept.add(t);
        p.getPersistentData().put(KEY, kept);
        com.jams.relicforge.rune.Choirs.refresh(p);
    }

    /** The boons lent to {@code p} still running at {@code now}, as relics (for Choirs' loadout). */
    public static List<RelicGenome> lent(ServerPlayer p, long now) {
        if (!p.getPersistentData().contains(KEY)) return List.of();
        ListTag list = p.getPersistentData().getList(KEY, Tag.TAG_COMPOUND);
        List<RelicGenome> out = new ArrayList<>();
        boolean stale = false;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            if (t.getLong("Until") <= now) {
                stale = true;
                continue;
            }
            RelicNbt.read(t.getCompound("Relic")).ifPresent(out::add);
        }
        if (stale) {
            ListTag kept = new ListTag();
            for (int i = 0; i < list.size(); i++) if (list.getCompound(i).getLong("Until") > now) kept.add(list.getCompound(i));
            if (kept.isEmpty()) p.getPersistentData().remove(KEY);
            else p.getPersistentData().put(KEY, kept);
        }
        return out;
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag old = event.getOriginal().getPersistentData();
        if (old.contains(KEY)) event.getEntity().getPersistentData().put(KEY, old.getList(KEY, Tag.TAG_COMPOUND).copy());
    }
}
