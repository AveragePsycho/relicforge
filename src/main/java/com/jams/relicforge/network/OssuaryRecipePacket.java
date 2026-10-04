package com.jams.relicforge.network;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.NecromancyRite;
import com.jams.relicforge.core.summon.Ossuary;
import com.jams.relicforge.core.summon.ThrallRecipe;
import com.jams.relicforge.core.summon.ThrallSpec;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Client to server (rf58): the necromancer shaped their next thrall at the ossuary screen. The
 * server checks the relic in that hand can (a necromancy rite with an ossuary), trims the recipe to
 * what it holds and to its graft limit, and saves it on the stack.
 */
public record OssuaryRecipePacket(boolean offhand, String recipe) {
    public static void encode(OssuaryRecipePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.offhand);
        buf.writeUtf(msg.recipe, 4096);
    }

    public static OssuaryRecipePacket decode(FriendlyByteBuf buf) {
        return new OssuaryRecipePacket(buf.readBoolean(), buf.readUtf(4096));
    }

    public static void handle(OssuaryRecipePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) return;
        ItemStack stack = player.getItemInHand(msg.offhand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
        if (g == null || !g.signature().rite().kind().equals(NecromancyRite.ID)) return;
        ThrallSpec spec = ThrallSpec.of(g.signature().rite());
        Ossuary o = ThrallService.ossuary(stack);
        if (o.isEmpty()) return;
        ThrallRecipe r;
        try {
            r = ThrallRecipe.fromMap((Map<?, ?>) Json.parseObject(msg.recipe)).within(o.remains().size());
        } catch (RuntimeException e) {
            return;
        }
        if (r.grafts().size() > spec.grafts()) r = new ThrallRecipe(r.base(), r.grafts().subList(0, spec.grafts()));
        ThrallService.setOssuary(stack, o.withRecipe(r));
    }
}
