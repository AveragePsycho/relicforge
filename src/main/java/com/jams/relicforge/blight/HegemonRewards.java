package com.jams.relicforge.blight;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.blight.block.HegemonModelBlock;
import com.jams.relicforge.core.blight.BlightLoot;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.entity.BlightHegemon;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.stats.StatService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Set;

/**
 * What a Hegemon pays when it is unmade (part 3 section 11, rf230): Assimilation XP to everyone in its Crucible (three
 * levels at each one's level since the XP balancing pass), three relics and three artifacts ranked its strain + 60, six
 * ichor, its Kernel and its Model where it fell; and the region
 * pushes back (every Hive within 512 of where it came from loses 20 start strain).
 */
public final class HegemonRewards {
    private HegemonRewards() {}

    public static final int RELICS = 3, ICHOR = 6, PUSH_BACK = 20, PUSH_REACH = 512;

    static void paid(ServerLevel level, Crucibles.Crucible c, BlightHegemon h) {
        HegemonGenome g = h.genome();
        int strain = g != null ? g.strain() : c.strain + c.fed;
        List<ServerPlayer> in = Crucibles.inside(level, c);
        for (ServerPlayer p : in) {
            // XP balancing pass (X4): three levels at each one's level, half for a second Hegemon.
            com.jams.relicforge.stats.KillPay.boss(List.of(p), com.jams.relicforge.core.stats.XpRules.Boss.HEGEMON, null, 0);
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.7f);
        }
        BlockPos at = c.centre().above();
        SeededRandom rng = new SeededRandom(level.getRandom().nextLong());
        int ranked = strain + 60;
        for (int i = 0; i < RELICS; i++) {
            RelicGenome r = RelicContent.generator().generate(BlightLoot.hegemonRarity(ranked, rng), rng.nextLong(), Set.of());
            int lvl = BlightLoot.level(ranked);
            drop(level, at, RelicNbt.toStack(lvl > 1 ? r.withLevel(lvl) : r));
            BlightRewards.artifact(rng, BlightLoot.hegemonRarity(ranked, rng)).ifPresent(s -> drop(level, at, s));
        }
        drop(level, at, new ItemStack(ModItems.BLIGHT_ICHOR.get(), ICHOR));
        drop(level, at, new ItemStack(ModItems.HEGEMON_KERNEL.get()));
        ItemStack sigil = com.jams.relicforge.sigil.SigilDrops.hegemon(rng.nextLong()); // rf270: a sigil stone
        if (!sigil.isEmpty()) drop(level, at, sigil);
        if (g != null) drop(level, at, HegemonModelBlock.of(g));
        // P4: a title-only banner for those who fought it; the drops lie in plain sight (was a chat line saying where).
        Component msg = Component.translatable("blight.relicforge.hegemon_unmade", g != null ? g.name() : h.getDisplayName().getString());
        for (ServerPlayer p : in) com.jams.relicforge.juice.Juice.banner(p, msg, null, 0xFFC860, "banner");
        TornPages.unmade(c, in, net.minecraft.world.phys.Vec3.atCenterOf(at)); // mid-game E1: a Spire's or a Throne's
        pushBack(level, c);
    }

    /** Every Hive within reach of where it came from (a Hold's Heart, a Spire's foot) starts 20 strain lower. */
    private static void pushBack(ServerLevel level, Crucibles.Crucible c) {
        if (c.anchor == null || c.anchorDim == null) return;
        ServerLevel home = level.getServer().getLevel(c.anchorDim);
        if (home == null) return;
        Hives hs = Hives.of(home);
        int n = 0;
        for (Hives.Hive hv : hs.all()) {
            if (!hv.heart.closerThan(c.anchor, PUSH_REACH)) continue;
            hv.start = Math.max(0, hv.start - PUSH_BACK);
            n++;
        }
        if (n == 0) return;
        hs.setDirty(); // P4: no chat explaining it; the Hives round about are simply weaker
    }

    private static void drop(ServerLevel level, BlockPos at, ItemStack s) {
        ItemEntity e = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, s);
        e.setDeltaMovement((level.random.nextDouble() - 0.5) * 0.3, 0.35, (level.random.nextDouble() - 0.5) * 0.3);
        e.setUnlimitedLifetime();
        level.addFreshEntity(e);
    }
}
