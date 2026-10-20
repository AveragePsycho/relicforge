package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Bargainers;
import com.jams.relicforge.blight.Ledger;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Bargainer (rf232, answer 13C): a wanderer who comes to players the Ledger has heard of. He trades for Blight
 * Ichor, more as your Renown grows, each customer their own stock (what they've bought stays bought); sneak and use him
 * and he opens his book of the big contracts, at half again the board's pay. He leaves after a day and a half.
 */
public class Bargainer extends WanderingTrader {
    /** Each customer's stock, kept while he stays. */
    private final Map<UUID, MerchantOffers> stock = new HashMap<>();

    public Bargainer(EntityType<? extends WanderingTrader> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.5);
    }

    /** Stocked for each customer as they come (see {@link #mobInteract}), not once for everyone. */
    @Override
    protected void updateTrades() {}

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!isAlive() || isTrading() || isBaby()) return super.mobInteract(player, hand);
        if (player.isShiftKeyDown()) {
            if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp) {
                playAmbientSound();
                Ledger.open(sp, blockPosition(), LedgerView.BARGAINER);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (player instanceof ServerPlayer sp) offers = stock.computeIfAbsent(sp.getUUID(), k -> Bargainers.stock(sp, this));
        return super.mobInteract(player, hand);
    }

    @Override
    public void notifyTrade(net.minecraft.world.item.trading.MerchantOffer offer) {
        super.notifyTrade(offer);
        if (getTradingPlayer() instanceof ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "ledger/bargainer");
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        CompoundTag s = new CompoundTag();
        stock.forEach((k, v) -> s.put(k.toString(), v.createTag()));
        tag.put("Stock", s);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        CompoundTag s = tag.getCompound("Stock");
        for (String k : s.getAllKeys()) {
            try {
                stock.put(UUID.fromString(k), new MerchantOffers(s.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }
}
