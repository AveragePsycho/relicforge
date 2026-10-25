package com.jams.relicforge.research;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.research.Dossier;
import com.jams.relicforge.core.research.Title;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Research (rf398, R10A): the first worn title after the name: "Jams, the Unarmoured", in chat, over the head and in the
 * tab list. The client knows everyone's (sent on join and when one changes) and may hide other players' over their heads
 * (ClientConfig.showTitles).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class TitleNames {
    private TitleNames() {}

    public static final int COLOUR = 0xE8C77A;

    /** The title shown after {@code p}'s name, or null. */
    public static String shown(ServerPlayer p) {
        Dossier dz = ResearchData.of(p.server).peek(p.getUUID());
        Title t = dz == null ? null : dz.shown(Research.renownRank(p));
        return t == null ? null : t.name();
    }

    public static MutableComponent withTitle(Component name, String title) {
        return name.copy().append(Component.literal(", ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(title).withStyle(s -> s.withColor(COLOUR).withItalic(true)));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onName(PlayerEvent.NameFormat event) {
        Player p = event.getEntity();
        String title;
        if (p instanceof ServerPlayer sp) title = shown(sp);
        else if (p.level().isClientSide) title = net.minecraftforge.fml.DistExecutor.unsafeCallWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.research.ClientResearch.nameTitle(p));
        else return;
        if (title != null && !title.isEmpty()) event.setDisplayname(withTitle(event.getDisplayname(), title));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onTabName(PlayerEvent.TabListNameFormat event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        String title = shown(p);
        if (title == null) return;
        Component base = event.getDisplayName() != null ? event.getDisplayName() : p.getName();
        event.setDisplayName(withTitle(base, title));
    }

    /** {@code p}'s shown title changed: their names are worked out again and every client told. */
    public static void refresh(ServerPlayer p) {
        p.refreshDisplayName();
        p.refreshTabListName();
        CompoundTag t = new CompoundTag();
        t.putString("Kind", "names");
        CompoundTag names = new CompoundTag();
        String s = shown(p);
        names.putString(p.getUUID().toString(), s == null ? "" : s);
        t.put("Names", names);
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) Research.send(o, t);
    }

    /** Everyone's shown titles, to a player who just joined. */
    public static void sendAll(ServerPlayer to) {
        CompoundTag t = new CompoundTag();
        t.putString("Kind", "names");
        CompoundTag names = new CompoundTag();
        for (ServerPlayer o : to.server.getPlayerList().getPlayers()) {
            String s = shown(o);
            if (s != null) names.putString(o.getUUID().toString(), s);
        }
        t.put("Names", names);
        Research.send(to, t);
    }
}
