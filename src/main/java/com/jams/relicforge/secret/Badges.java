package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.Carrier;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.item.TornPageItem;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The carriers pass (rf654), a Fact's FACSIMILE clue: a Facsimile in the clue's level carries it, nothing showing (Jams
 * 2026-11-04: the badge floated beside them; now it's a page in its pockets). Kill it and the clue drops as a Torn
 * Page. One carrier per clue at a time; when it's gone another may pick it up.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Badges {
    private Badges() {}

    static final String CLUE = "relicforge_badge_clue", ROLL = "relicforge_badge_roll", GLYPHS = "relicforge_badge_glyphs";
    /** Odds a Facsimile joining a level with a clue waiting takes it. */
    static final double WEAR = 0.3;

    static boolean wearer(net.minecraft.world.entity.Entity e) {
        return e instanceof Facsimile f && f.getType() == ModEntities.FACSIMILE.get();
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !wearer(event.getEntity())) return;
        Facsimile f = (Facsimile) event.getEntity();
        MinecraftServer server = level.getServer();
        if (WorldSecrets.off(server)) return;
        CompoundTag d = f.getPersistentData();
        int roll = WorldSecrets.of(server).roll();
        if (d.contains(CLUE)) {
            f.setBadge(new int[0]);   // worn as a badge before 2026-11-04: carried out of sight now
            if (d.getInt(ROLL) != roll) d.remove(CLUE);
            return;
        }
        if (level.getRandom().nextDouble() >= WEAR) return;
        Clues data = Clues.of(server);
        SecretWeb w = WorldSecrets.web(server);
        for (SecretWeb.Clue c : Carriers.on(server, Carrier.FACSIMILE)) {
            if (data.worn.contains(c.id()) || !Clues.fits(level, SealRules.home(w, c))) continue;
            int[] glyphs = Clues.loud(server, c.id()) ? com.jams.relicforge.core.secret.Reactions.plain(w, c) : w.glyphs(c);
            d.putInt(CLUE, c.id());
            d.putInt(ROLL, roll);
            d.putIntArray(GLYPHS, glyphs);
            data.worn.add(c.id());
            data.setDirty();
            return;
        }
    }

    /** Gone for good (killed, despawned): the badge is free for another. */
    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !wearer(event.getEntity())) return;
        var reason = event.getEntity().getRemovalReason();
        if (reason == null || !reason.shouldDestroy()) return;
        CompoundTag d = event.getEntity().getPersistentData();
        if (!d.contains(CLUE)) return;
        Clues data = Clues.of(level.getServer());
        if (data.worn.remove(d.getInt(CLUE))) data.setDirty();
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (!wearer(event.getEntity()) || event.getEntity().level().isClientSide) return;
        CompoundTag d = event.getEntity().getPersistentData();
        if (!d.contains(CLUE)) return;
        if (d.getInt(ROLL) != WorldSecrets.of(event.getEntity().getServer()).roll()) return;
        ItemStack page = TornPageItem.clue(d.getInt(CLUE), d.getInt(ROLL));
        var e = event.getEntity();
        event.getDrops().add(new ItemEntity(e.level(), e.getX(), e.getY() + 0.5, e.getZ(), page));
    }
}
