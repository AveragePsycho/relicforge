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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The carriers pass (rf654), a Fact's FACSIMILE clue: a Facsimile in the clue's level wearing a staff name badge, its
 * line in House Script on the enamel. Read it by looking at it up close (it doesn't stand still for that); kill it and
 * the badge comes off as a Torn Page. One wearer per clue at a time; when it's gone another may pick it up.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Badges {
    private Badges() {}

    static final String CLUE = "relicforge_badge_clue", ROLL = "relicforge_badge_roll", GLYPHS = "relicforge_badge_glyphs";
    /** Odds a Facsimile joining a level with a badge waiting takes it; reading distance. */
    static final double WEAR = 0.3, READ = 5;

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
            if (d.getInt(ROLL) == roll) f.setBadge(d.getIntArray(GLYPHS));
            else {
                d.remove(CLUE);
                f.setBadge(new int[0]);
            }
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
            f.setBadge(glyphs);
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
        ItemStack page = TornPageItem.clue(d.getInt(CLUE), d.getInt(ROLL));
        var e = event.getEntity();
        event.getDrops().add(new ItemEntity(e.level(), e.getX(), e.getY() + 0.5, e.getZ(), page));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 20 != 13) return;
        MinecraftServer server = event.getServer();
        if (WorldSecrets.off(server)) return;
        int roll = WorldSecrets.of(server).roll();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.isSpectator()) continue;
            for (Facsimile f : p.level().getEntitiesOfClass(Facsimile.class, new AABB(p.blockPosition()).inflate(READ), Badges::wearer)) {
                CompoundTag d = f.getPersistentData();
                if (!d.contains(CLUE) || d.getInt(ROLL) != roll) continue;
                Vec3 chest = f.position().add(0, f.getBbHeight() * 0.6, 0);
                if (p.getLookAngle().dot(chest.subtract(p.getEyePosition()).normalize()) < 0.93 || !p.hasLineOfSight(f)) continue;
                Casebook.witnessClue(p, d.getInt(CLUE), d.getIntArray(GLYPHS));
            }
        }
    }
}
