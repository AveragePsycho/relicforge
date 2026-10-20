package com.jams.relicforge.sigil;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.artifact.ArtifactLoadout;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.artifact.ArtifactRules;
import com.jams.relicforge.artifact.ArtifactService;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.SigilDef;
import com.jams.relicforge.core.artifact.SigilGenome;
import com.jams.relicforge.core.artifact.SigilProfile;
import com.jams.relicforge.core.artifact.Sigils;
import com.jams.relicforge.support.Allies;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Optional;

/**
 * Sigil stones in play (rf270): setting them at an anvil, the Invoke Sigil key, and the Marks Blighted stones put on
 * their wearer. Their stats, modifiers and rules ride on the artifact's own profile (core.artifact.ArtifactProfile),
 * so the loadout, the tooltip and the rule runtime (artifact.ArtifactRules) take them like any affix.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SigilService {
    private SigilService() {}

    /** How far Invoke Sigil looks for what it's aimed at. */
    public static final double INVOKE_RANGE = 24;

    // --- the anvil ---------------------------------------------------------------------------

    /**
     * An artifact on the left, a stone on the right: the artifact with the stone set in it, for levels by the stone's
     * rank. The stone is used up; a full piece loses its oldest stone (the stone's tooltip warns of it).
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void anvil(AnvilUpdateEvent event) {
        if (event.isCanceled()) return;
        ItemStack left = event.getLeft(), right = event.getRight();
        if (!(left.getItem() instanceof ArtifactItem) || !(right.getItem() instanceof SigilStoneItem)) return;
        ArtifactGenome piece = ArtifactNbt.fromStack(left).orElse(null);
        SigilGenome stone = SigilNbt.fromStack(right).orElse(null);
        if (piece == null || stone == null) {
            event.setCanceled(true);
            return;
        }
        Optional<ArtifactGenome> set = Sigils.embed(piece, stone, RelicContent.artifacts());
        if (set.isEmpty()) {
            event.setCanceled(true); // doesn't fit, or the piece already has this sigil
            return;
        }
        ItemStack out = left.copy();
        out.getOrCreateTag().put(ArtifactNbt.ROOT, ArtifactNbt.write(set.get()));
        if (event.getName() == null || event.getName().isBlank()) {
            if (left.hasCustomHoverName()) out.resetHoverName(); // as vanilla: a cleared name field clears the name
        } else if (!event.getName().equals(left.getHoverName().getString())) {
            out.setHoverName(Component.literal(event.getName()));
        }
        event.setOutput(out);
        event.setCost(Sigils.anvilCost(stone.rarity()));
        event.setMaterialCost(1);
    }

    // --- Invoke Sigil ------------------------------------------------------------------------

    /**
     * The Invoke Sigil key: the held weapon's or tool's sigils on a plain press, the worn pieces' and trinkets' when
     * sneaking. Invoke rules fire aimed at what the player looks at (or the block, or the air 24 blocks out); a grow
     * sigil toggles the held weapon's size.
     */
    public static void invoke(ServerPlayer player, boolean worn) {
        if (player.isSpectator() || !player.isAlive()) return;
        boolean any = false;
        // The held piece's grow power answers a plain press.
        if (!worn && SigilPowers.toggleGrow(player)) any = true;
        Aim aim = aim(player);
        // The loadout catches up a tick after a hotbar switch: only the piece really in hand answers a plain press.
        ArtifactGenome held = ArtifactNbt.fromStack(player.getMainHandItem()).orElse(null);
        boolean[] blightedPicked = {false};
        ArtifactRules.Firing f = ArtifactRules.fireOnly(player, SigilDef.INVOKE,
                g -> {
                    boolean take = g.sigil() && (worn ? !g.where().equals("mainhand") : g.where().equals("mainhand") && g.source().genome().equals(held));
                    if (take && blightedSigil(g)) blightedPicked[0] = true;
                    return take;
                },
                aim.target(), aim.point());
        if (f.fired() > 0) any = true;
        if (any) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/sigil");
        // Nothing picked was cooling, so every picked rule went off, the Blighted stone's among them.
        if (f.fired() > 0 && f.waiting() == 0 && blightedPicked[0]) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/blighted_sigil");
        if (!any) {
            Component msg = f.waiting() > 0
                    ? Component.translatable("message.relicforge.sigil.cooling", Math.max(1, (f.readyIn() + 19) / 20))
                    : Component.translatable(worn ? "message.relicforge.sigil.none_worn" : "message.relicforge.sigil.none_held");
            player.displayClientMessage(msg.copy().withStyle(ChatFormatting.GRAY), true);
            com.jams.relicforge.juice.Juice.sound(player, "refuse", f.waiting() > 0 ? 1.1f : 0.9f, 0.7f); // rf442
        }
    }

    /** Whether a sigil gear rule ("<where>/sigil<n>/<id>/<i>") comes from a Blighted stone. */
    private static boolean blightedSigil(com.jams.relicforge.artifact.ArtifactLoadout.GearRule g) {
        int at = g.key().indexOf("/sigil"), end = at < 0 ? -1 : g.key().indexOf('/', at + 1);
        if (end < 0) return false;
        try {
            int n = Integer.parseInt(g.key().substring(at + 6, end));
            return n < g.source().sigils().size() && g.source().sigils().get(n).def().blighted();
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** What an invoke is aimed at: a creature looked at (and where it stands), else the block or the point in the air. */
    public record Aim(LivingEntity target, Vec3 point) {}

    /**
     * Only a foe is a target (never an ally, a pet, or a player PvP spares: invoke rules skip the usual target gate).
     * Aimed at a creature, the point is just short of it, so a step through the rift lands in front of it; at nothing,
     * the point drops to the ground below the far end of the look (or stays in the air over a drop deeper than that).
     */
    public static Aim aim(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 far = eye.add(look.scale(INVOKE_RANGE));
        BlockHitResult block = player.level().clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 to = block.getType() == HitResult.Type.MISS ? far : block.getLocation();
        EntityHitResult ent = ProjectileUtil.getEntityHitResult(player.level(), player, eye, to, new AABB(eye, to).inflate(1),
                e -> com.jams.relicforge.cast.Targeting.body(e) instanceof LivingEntity le && le.isAlive() && !le.isSpectator() && Allies.foe(player, le), 0.4f);
        if (ent != null && com.jams.relicforge.cast.Targeting.body(ent.getEntity()) instanceof LivingEntity le) {
            Vec3 flat = new Vec3(look.x, 0, look.z);
            flat = flat.lengthSqr() < 1e-4 ? Vec3.ZERO : flat.normalize();
            return new Aim(le, le.position().subtract(flat.scale(le.getBbWidth() * 0.5 + 0.8)));
        }
        if (block.getType() != HitResult.Type.MISS) {
            // Stand off the face hit, so a step through the rift doesn't land inside the wall.
            return new Aim(null, to.subtract(look.scale(0.6)));
        }
        BlockHitResult ground = player.level().clip(new ClipContext(far, far.subtract(0, INVOKE_RANGE, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
        return new Aim(null, ground.getType() == HitResult.Type.MISS ? far : ground.getLocation());
    }

    // --- Marks -------------------------------------------------------------------------------

    /**
     * Blighted stones a player has on (worn, held, or in the core's trinket slots): each is a Mark. For the Annex
     * (Attention rises faster with Marks) and the overworld Blight (Hives notice the Marked); 0 for none.
     */
    public static int marks(ServerPlayer player) {
        int n = 0;
        for (ArtifactLoadout.Piece p : ArtifactService.loadout(player).pieces()) {
            for (SigilProfile sp : p.profile().sigils()) if (sp.def().blighted()) n++;
        }
        return n;
    }

    /** The sigils on the pieces a player has on, for whoever needs them (the Annex's rewards, the guide). */
    public static List<SigilProfile> worn(Player player) {
        if (!(player instanceof ServerPlayer sp)) return List.of();
        return ArtifactService.loadout(sp).pieces().stream().flatMap(p -> p.profile().sigils().stream()).toList();
    }
}
