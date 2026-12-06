package com.jams.relicforge.withheld;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.WithheldRules;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.List;

/**
 * An Index Card (Withheld Index, Q7 A): a stiff punched card from a Vault's cabinet, one per player per Vault. Pressed
 * to a Forge Anvil it's spent, and the next relic its holder forges is built round one of its suite's entries (at the
 * forged relic's own rank; a cornerstone only from the rank it needs).
 */
@Mod.EventBusSubscriber(modid = com.jams.relicforge.RelicForge.MODID)
public class IndexCardItem extends Item {
    /** The player data marking a card pressed to an anvil: the suite's id. */
    static final String READY = "relicforge_index_ready";

    public IndexCardItem(Properties p) {
        super(p);
    }

    public static ItemStack of(Suite s) {
        ItemStack st = new ItemStack(ModItems.INDEX_CARD.get());
        st.getOrCreateTag().putString("Suite", s.id);
        return st;
    }

    @Nullable
    public static Suite suite(ItemStack st) {
        CompoundTag t = st.getTag();
        return t == null ? null : Suite.byId(t.getString("Suite"));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        Suite s = suite(stack);
        if (s != null) tooltip.add(Component.translatable("item.relicforge.index_card.suite", Component.translatable("withheld.relicforge." + s.id)).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public Component getName(ItemStack stack) {
        Suite s = suite(stack);
        return s == null ? super.getName(stack) : Component.translatable("item.relicforge.index_card.named", Component.translatable("withheld.relicforge." + s.id));
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        ItemStack held = event.getItemStack();
        if (!(held.getItem() instanceof IndexCardItem)) return;
        if (!p.level().getBlockState(event.getPos()).is(ModBlocks.FORGE_ANVIL.get())) return;
        Suite s = suite(held);
        if (s == null) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        p.getPersistentData().putString(READY, s.id);
        if (!p.getAbilities().instabuild) held.shrink(1);
        ServerLevel level = p.serverLevel();
        Vec3 c = Vec3.atCenterOf(event.getPos());
        level.playSound(null, event.getPos(), SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.35f, 1.7f);
        level.playSound(null, event.getPos(), SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 0.7f);
        SceneFx.play(level, SceneVerb.RISE, SceneLook.HOUSE_INK, new Vec3(c.x, c.y + 0.7, c.z), 0.45f, 7); // was ENCHANT
    }

    /**
     * A relic {@code p} just forged at rank {@code rarity}: if they pressed a card to the anvil first, a relic of the same
     * rank and potency built round one of the card's suite's entries instead (the readiness is spent either way).
     */
    public static RelicGenome forged(ServerPlayer p, RelicGenome made, Rarity rarity) {
        CompoundTag d = p.getPersistentData();
        if (!d.contains(READY)) return made;
        Suite s = Suite.byId(d.getString(READY));
        d.remove(READY);
        if (s == null) return made;
        List<AxisEntry> can = WithheldRules.carded(RelicContent.pool(), s, rarity);
        if (can.isEmpty()) return made;
        SeededRandom rng = new SeededRandom(made.seed() ^ 0x1D3C_A2D5L);
        AxisEntry e = rng.pick(can);
        RelicGenome out = RelicContent.generator().generateWith(rarity, made.seed(), java.util.Set.of(), e);
        if (out == null) return made;
        p.serverLevel().playSound(null, p.blockPosition(), com.jams.relicforge.secret.BuildingSounds.LATCH, SoundSource.PLAYERS, 0.6f, 1.1f);
        return out.withPotency(made.potency());
    }
}
