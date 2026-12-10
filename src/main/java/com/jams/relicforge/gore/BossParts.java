package com.jams.relicforge.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.LimbRules;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.network.LimbStatePacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * Bosses' breakable parts past the plain limb rules (design "Bosses", approach 6, Jams Q12 A, Q13 A):
 * <ul>
 * <li><b>Phase-gated (arena bosses):</b> a part only takes wounds while the boss is opened up: for {@link #OPEN}
 * ticks after its ward breaks, and while it reels from a part breaking. Closed, its parts shrug blows off.</li>
 * <li><b>Phase breaks:</b> the moment its ward breaks, the part struck hardest since the last break gives way
 * (Broken, never off; never its trunk, never a part already Broken). When it wards itself again at its next stage
 * line, its parts that are still whole or hurt knit back to the top of their stage.</li>
 * <li><b>Trophies:</b> a part's first break (Broken or off) rolls the boss's part trophy table,
 * {@code relicforge:gore_trophies/<entity>}: the trophies it gives are stamped with the boss and the part. A datapack
 * can hang anything else on the same table. One a part, saved, so a reload doesn't pay twice.</li>
 * </ul>
 * Told by the body: the part goes, a heavy crack, the boss reels. Nothing is said.
 */
public final class BossParts {
    private BossParts() {}

    /** Ticks an arena boss stays opened up after its ward breaks, and after a part breaks (it reels). */
    static final int OPEN = 200, REEL = 30;

    /** Whether a blow may wound this boss's parts now. */
    static boolean open(LivingEntity e, Limbs l) {
        return !l.arena || e.level().getGameTime() < l.openUntil;
    }

    /** Its ward just broke (fight.BossFight): opened up, and the part hurt most this phase breaks. */
    public static void wardBroke(LivingEntity boss) {
        Limbs l = GorePlans.resolve(boss);
        if (l == null || !l.arena || boss.level().isClientSide()) return;
        l.openUntil = boss.level().getGameTime() + OPEN;
        int best = -1;
        float most = 0;
        for (int i = 0; i < l.plan.size(); i++) {
            BodyPlan.Role role = l.plan.limb(i).role();
            if (role == BodyPlan.Role.TRUNK || LimbState.stage(l.state, i) >= LimbState.BROKEN) continue;
            // What it took this phase, closed or open.
            float hurt = l.tally[i] + (1 - l.health[i]) * 1e-3f;
            if (hurt > most) {
                most = hurt;
                best = i;
            }
        }
        java.util.Arrays.fill(l.tally, 0);
        if (best < 0) return;
        long before = l.state;
        WoundFamily f = LimbState.family(l.state, best);
        l.health[best] = 0.01f;
        l.state = LimbState.with(l.state, best, LimbState.BROKEN, f == WoundFamily.NONE ? WoundFamily.CRUSH : f, LimbState.side(l.state, best));
        changed(boss, l, before);
    }

    /** A blow on a closed arena boss: counted toward its next phase break. */
    static void tally(Limbs l, int limb, float amount) {
        if (limb >= 0 && limb < l.tally.length) l.tally[limb] += amount;
    }

    /** It warded itself at a stage line: closed, and its unbroken parts knit back to the top of their stage. */
    public static void wardRaised(LivingEntity boss) {
        Limbs l = GorePlans.resolve(boss);
        if (l == null || !l.arena || boss.level().isClientSide()) return;
        l.openUntil = 0;
        for (int i = 0; i < l.plan.size(); i++) {
            int stage = LimbState.stage(l.state, i);
            if (stage == LimbState.WHOLE) l.health[i] = 1f;
            else if (stage == LimbState.HURT) l.health[i] = (float) LimbRules.HURT_BELOW;
        }
    }

    /** After a boss's parts changed (a blow or a phase break): reel, trophies, and everyone watching is told. */
    static void broke(LivingEntity boss, Limbs l, long before, @Nullable DamageSource src) {
        if (!(boss.level() instanceof ServerLevel sl)) return;
        boolean fresh = false;
        for (int i = 0; i < l.plan.size(); i++) {
            if (LimbState.stage(l.state, i) < LimbState.BROKEN || LimbState.stage(before, i) >= LimbState.BROKEN) continue;
            fresh = true;
            if ((l.trophies & (1 << i)) == 0) {
                l.trophies |= 1 << i;
                trophy(sl, boss, l.plan.limb(i).role(), src);
            }
        }
        if (!fresh) return;
        // A break opens it up a moment while it reels.
        if (l.arena) l.openUntil = Math.max(l.openUntil, sl.getGameTime() + REEL);
        sl.playSound(null, boss.getX(), boss.getY() + boss.getBbHeight() * 0.5, boss.getZ(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.4f, 0.6f);
    }

    private static void changed(LivingEntity boss, Limbs l, long before) {
        GoreEvents.stagger(boss, before, l.state);
        broke(boss, l, before, null);
        GoreEvents.applyEffects(boss, l);
        boss.refreshDimensions();
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> boss), new LimbStatePacket(boss.getId(), l.state, l.fluid.ordinal(), true));
    }

    /** Rolls the boss's part trophy table where the part fell and stamps what it gave. */
    static void trophy(ServerLevel sl, LivingEntity boss, BodyPlan.Role role, @Nullable DamageSource src) {
        ResourceLocation type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(boss.getType());
        ResourceLocation id = RelicForge.id("gore_trophies/" + type.getNamespace() + "/" + type.getPath());
        LootTable table = sl.getServer().getLootData().getLootTable(id);
        if (table == LootTable.EMPTY) return;
        DamageSource source = src != null ? src : sl.damageSources().generic();
        LootParams.Builder b = new LootParams.Builder(sl)
                .withParameter(LootContextParams.THIS_ENTITY, boss)
                .withParameter(LootContextParams.ORIGIN, boss.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, source)
                .withOptionalParameter(LootContextParams.KILLER_ENTITY, source.getEntity())
                .withOptionalParameter(LootContextParams.DIRECT_KILLER_ENTITY, source.getDirectEntity());
        if (source.getEntity() instanceof net.minecraft.world.entity.player.Player p) b.withParameter(LootContextParams.LAST_DAMAGE_PLAYER, p);
        for (ItemStack stack : table.getRandomItems(b.create(LootContextParamSets.ENTITY))) {
            if (stack.is(ModItems.BOSS_TROPHY.get())) com.jams.relicforge.item.BossTrophyItem.stamp(stack, boss.getName(), role);
            boss.spawnAtLocation(stack, boss.getBbHeight() * 0.5f);
        }
    }

    /** The trophy's name parts, for the item. */
    static Component partName(BodyPlan.Role role) {
        return Component.translatable("gore.relicforge.part." + role.name().toLowerCase(java.util.Locale.ROOT));
    }
}
