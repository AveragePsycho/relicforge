package com.jams.relicforge.secret.lab;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/**
 * A Seared Lens ("a working lab" step 5, M8 A): an amethyst shard that went through an overloaded lens array's beam.
 * Pressed to a shut seal's site, it burns through one of the seal's lamps and is spent (secret.Seals.burn). One more
 * way through a seal; never the Hive cell's valve, which has its own (the mains).
 */
public class SearedLensItem extends Item {
    public SearedLensItem(Properties p) {
        super(p);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(ctx.getPlayer() instanceof ServerPlayer p)) return InteractionResult.PASS;
        if (!com.jams.relicforge.secret.Seals.burn(p, ctx.getClickedPos())) return InteractionResult.PASS;
        if (!p.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }
}
