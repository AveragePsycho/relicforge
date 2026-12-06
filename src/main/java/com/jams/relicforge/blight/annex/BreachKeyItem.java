package com.jams.relicforge.blight.annex;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.KeyRisk;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * A Breach Key (part 5, section 3): made from a Hegemon Kernel, it opens a Breach Gate onto a fresh region of the Annex
 * at its tier. Used up when it opens a gate. Its tier is in its tag ("Tier", 1 when missing); its seed ("Seed") picks
 * the region, a fresh one each time when it has none. Step 5: the risks it carries ("Risks", {@link KeyRisk} bits) raise its
 * region's pay and strain; keys drop from a region's main site rolled with them, and the Bargainer's imprints change them.
 */
public class BreachKeyItem extends Item {
    public static final String TIER = "Tier", SEED = "Seed", RISKS = "Risks", FILED = "Filed";
    /** End step 6 (NE13): Lattice Filings file a key up a tier, this many a tier, at most this many tiers a key. */
    public static final int FILINGS_PER_TIER = 8, MOST_FILED = 2;

    /** How many tiers Filings have raised this key. */
    public static int filed(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null ? t.getInt(FILED) : 0;
    }

    public BreachKeyItem(Properties properties) {
        super(properties);
    }

    public static int tier(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null && t.contains(TIER) ? Math.max(1, Math.min(Breaches.MAX_TIER, t.getInt(TIER))) : 1;
    }

    public static ItemStack of(Item item, int tier) {
        ItemStack s = new ItemStack(item);
        s.getOrCreateTag().putInt(TIER, Math.max(1, tier));
        return s;
    }

    public static ItemStack of(Item item, int tier, Set<KeyRisk> risks) {
        ItemStack s = of(item, tier);
        if (!risks.isEmpty()) s.getOrCreateTag().putInt(RISKS, KeyRisk.bits(risks));
        return s;
    }

    public static Set<KeyRisk> risks(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return KeyRisk.of(t != null ? t.getInt(RISKS) : 0);
    }

    public static void risks(ItemStack stack, Set<KeyRisk> risks) {
        if (risks.isEmpty()) {
            if (stack.getTag() != null) stack.getTag().remove(RISKS);
        } else stack.getOrCreateTag().putInt(RISKS, KeyRisk.bits(risks));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState s = level.getBlockState(pos);
        if (!s.is(ModBlocks.BREACH_GATE.get())) return InteractionResult.PASS;
        if (s.getValue(BreachGateBlock.OPEN)) return InteractionResult.FAIL;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (level.dimension().equals(Breaches.ANNEX)) return InteractionResult.FAIL;
        // End step 6 (NE13): the Annex's own Seam in the Interstice opens a Breach one tier higher than the key.
        int bonus = com.jams.relicforge.config.ServerConfig.intersticeBreachBonus() && com.jams.relicforge.interstice.IntersticeWorld.annexSeam(server, pos) ? 1 : 0;
        // Mid-game spine (H1, G7): a gate only takes a key from someone who has met the Blight's own answer (a Courier
        // or a Hegemon). Anyone may still follow a Crew-mate through one that's open. No words: the key thunks off.
        if (ctx.getPlayer() instanceof net.minecraft.server.level.ServerPlayer sp && !sp.getAbilities().instabuild
                && !com.jams.relicforge.blight.spine.Spine.attuned(sp)) {
            com.jams.relicforge.juice.Juice.refused(sp, -1, com.jams.relicforge.core.juice.JuiceRules.Refusal.OTHER);
            server.playSound(null, pos, net.minecraft.sounds.SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), net.minecraft.sounds.SoundSource.BLOCKS, 1.2f, 0.6f);
            SceneFx.play(server, SceneVerb.PUFF, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5), 0.45f, 4); // was SMOKE
            return InteractionResult.FAIL;
        }
        // Secrets step 10: the Breach word. Until it's cut into a gate's frame, no key takes; it thunks off, kept.
        if (com.jams.relicforge.secret.DeepSeals.gateHeld(server.getServer())) {
            server.playSound(null, pos, net.minecraft.sounds.SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), net.minecraft.sounds.SoundSource.BLOCKS, 1.2f, 0.4f);
            SceneFx.play(server, SceneVerb.PUFF, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5), 0.45f, 4); // was SMOKE
            return InteractionResult.FAIL;
        }
        ItemStack stack = ctx.getItemInHand();
        CompoundTag t = stack.getTag();
        long seed = t != null && t.contains(SEED) ? t.getLong(SEED) : server.getRandom().nextLong();
        Set<KeyRisk> risks = risks(stack);
        int tier = tier(stack) + bonus;
        if (!Breaches.of(server.getServer()).openGate(server, pos, seed, tier, KeyRisk.bits(risks))) return InteractionResult.FAIL;
        if (ctx.getPlayer() instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.journey.Journeys.touch(sp, "breach");
        if (ctx.getPlayer() != null) {
            ctx.getPlayer().displayClientMessage(Component.translatable("annex.relicforge.gate_opened", tier, AnnexPlan.strain(tier) + KeyRisk.strain(risks)), true);
            if (!ctx.getPlayer().getAbilities().instabuild) stack.shrink(1);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return tier(stack) > 1 || !risks(stack).isEmpty();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        int tier = tier(stack);
        Set<KeyRisk> risks = risks(stack);
        tip.add(Component.translatable("item.relicforge.breach_key.tier", tier, AnnexPlan.strain(tier) + KeyRisk.strain(risks)).withStyle(ChatFormatting.AQUA));
        if (!risks.isEmpty()) {
            tip.add(Component.translatable("item.relicforge.breach_key.pay", String.format(java.util.Locale.ROOT, "%.2f", KeyRisk.pay(risks)))
                    .withStyle(ChatFormatting.GOLD));
            for (KeyRisk r : risks)
                tip.add(Component.literal(" ").append(Component.translatable("annex.relicforge.risk." + r.key())).withStyle(ChatFormatting.RED)
                        .append(Component.literal(": ").withStyle(ChatFormatting.DARK_GRAY))
                        .append(Component.translatable("annex.relicforge.risk." + r.key() + ".desc").withStyle(ChatFormatting.GRAY)));
        }
        if (filed(stack) > 0) tip.add(Component.translatable("item.relicforge.breach_key.filed", filed(stack)).withStyle(ChatFormatting.DARK_AQUA));
        tip.add(Component.translatable("item.relicforge.breach_key.desc").withStyle(ChatFormatting.GRAY));
    }
}
