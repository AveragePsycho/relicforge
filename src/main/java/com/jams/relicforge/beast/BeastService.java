package com.jams.relicforge.beast;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.beast.BeastBond;
import com.jams.relicforge.core.beast.BeastPanel;
import com.jams.relicforge.core.beast.BeastSpec;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.BoundBeastRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.rite.DominionService;
import com.jams.relicforge.rite.RiteHandler;
import com.jams.relicforge.summon.ThrallService;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Bound Beast in play (cornerstone idea 29, core.rite.BoundBeastRite). The bond is on the relic's stack
 * (core.beast.BeastBond); the cloak, the beast let out and the day's meeting live in memory only, and all end when
 * their bearer logs out. Tails are block props (cast.Props) riding the bearer, so every client carries them along
 * smoothly; the server re-poses them every other tick (eased on the client), swaying, and thrashing harder as the
 * strain climbs. A rampage steers the body itself: it lunges at whatever is nearest that isn't a friend, a pet, a
 * villager or a named creature, and rakes it, and the bearer can cast nothing till it lets go.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BeastService {
    private BeastService() {}

    /** The stack tag holding the bond. */
    public static final String TAG = "RelicBeast";
    /** On the beast while it's out or in its den: no drops, no experience. */
    static final String BEAST = "relicforge_bound_beast";

    private static final UUID SPEED_ID = UUID.fromString("0f6c3b9e-1d2a-4e8b-9a51-6b2c7e4d1a01");
    private static final UUID DAMAGE_ID = UUID.fromString("0f6c3b9e-1d2a-4e8b-9a51-6b2c7e4d1a02");
    private static final UUID ARMOR_ID = UUID.fromString("0f6c3b9e-1d2a-4e8b-9a51-6b2c7e4d1a03");
    private static final UUID BEAST_HEALTH = UUID.fromString("0f6c3b9e-1d2a-4e8b-9a51-6b2c7e4d1a04");
    private static final UUID BEAST_DAMAGE = UUID.fromString("0f6c3b9e-1d2a-4e8b-9a51-6b2c7e4d1a05");

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!(ctx.caster() instanceof ServerPlayer p) || ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            if (MEETINGS.containsKey(p.getUUID())) return Targeting.Hit.none();
            String action = PressBindings.taken(p, ctx.genome());
            BeastSpec spec = BeastSpec.of(rite);
            Cloak c = CLOAKS.get(p.getUUID());
            if (c != null && c.rampage > 0) return Targeting.Hit.none();
            if (BoundBeastRite.RELEASE.equals(action)) {
                release(p, true);
            } else if (BoundBeastRite.LOOSE.equals(action)) {
                if (spec.partner()) loose(p, ctx, spec);
            } else if (BoundBeastRite.RECALL.equals(action)) {
                recall(p.server, p.getUUID(), false);
            } else if (!PARTNERS.containsKey(p.getUUID())) {
                draw(p, ctx, spec);
            }
            return Targeting.Hit.none();
        }

        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (MEETINGS.containsKey(player.getUUID())) return Component.translatable("message.relicforge.bound_beast.inside");
            Cloak c = CLOAKS.get(player.getUUID());
            if (c != null && c.rampage > 0) return Component.translatable("message.relicforge.bound_beast.loose");
            BeastSpec spec = BeastSpec.of(rite);
            if (BoundBeastRite.LOOSE.equals(action)) {
                if (restLeft(player) > 0) return Component.translatable("message.relicforge.bound_beast.resting");
                ItemStack stack = ThrallService.relicStack(player, genome.seed());
                if (!stack.isEmpty() && bond(stack).trust() < BeastSpec.PARTNER_TRUST) return Component.translatable("message.relicforge.bound_beast.wary");
                return null;
            }
            if (BoundBeastRite.DRAW.equals(action) && c != null && c.tails >= spec.maxTails()) return Component.translatable("message.relicforge.bound_beast.full");
            return null;
        }

        @Override
        public List<Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            return BoundBeastRite.actions(CLOAKS.containsKey(player.getUUID()), BeastSpec.of(rite).partner(), PARTNERS.containsKey(player.getUUID()));
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            BeastSpec spec = BeastSpec.of(rite);
            BeastBond bond = bond(stack).on(day(player.server));
            List<Integer> foods = new ArrayList<>();
            for (int i = 0; i < BeastSpec.FOODS.size(); i++) if (carries(player, BeastSpec.FOODS.get(i))) foods.add(i);
            return BeastPanel.page(spec, BeastSpec.kindOf(genome.seed()), bond, now(player), foods);
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            BeastSpec spec = BeastSpec.of(rite);
            String w = action.widget();
            String kind = BeastSpec.kindOf(genome.seed());
            if (w.startsWith(BeastPanel.FEED)) {
                int i;
                try {
                    i = Integer.parseInt(w.substring(BeastPanel.FEED.length()));
                } catch (NumberFormatException e) {
                    return;
                }
                if (i < 0 || i >= BeastSpec.FOODS.size()) return;
                String food = BeastSpec.FOODS.get(i);
                BeastBond bond = bond(stack).on(day(player.server));
                if (!bond.hungry() || !take(player, food)) return;
                setBond(player, stack, bond.feed(food.equals(BeastSpec.favourite(kind)), spec));
                RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.8f, 0.7f);
                if (food.equals(BeastSpec.favourite(kind))) RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), voice(kind, false), SoundSource.PLAYERS, 0.6f, 1.3f);
            } else if (w.equals(BeastPanel.MEET)) {
                meet(player, genome, spec, kind);
            } else if (w.equals(BeastPanel.LEAVE)) {
                Meeting m = MEETINGS.get(player.getUUID());
                if (m != null) endMeeting(player.server, m, 0);
            }
        }
    };

    // --- the bond on the stack -----------------------------------------------------------------------------

    public static BeastBond bond(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TAG) ? BeastBond.NEW : BeastBond.fromJson(tag.getString(TAG));
    }

    static void setBond(Player p, ItemStack stack, BeastBond b) {
        if (stack.isEmpty() || b.equals(bond(stack))) return;
        stack.getOrCreateTag().putString(TAG, b.toJson());
        com.jams.relicforge.spatial.SpatialCore.get(p).ifPresent(com.jams.relicforge.spatial.SpatialCore::markAllDirty);
    }

    private static void changeBond(ServerPlayer p, long seed, java.util.function.UnaryOperator<BeastBond> how) {
        ItemStack stack = ThrallService.relicStack(p, seed);
        if (stack.isEmpty()) return;
        setBond(p, stack, how.apply(bond(stack).on(day(p.server))));
    }

    static long day(MinecraftServer server) {
        return server.overworld().getDayTime() / 24000L;
    }

    private static boolean carries(Player p, String id) {
        Item item = item(id);
        if (item == null) return false;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(item)) return true;
        return false;
    }

    private static boolean take(Player p, String id) {
        Item item = item(id);
        if (item == null) return false;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(item)) {
                s.shrink(1);
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Item item(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key == null ? null : BuiltInRegistries.ITEM.get(key);
    }

    static BeastPanel.Now now(ServerPlayer p) {
        Cloak c = CLOAKS.get(p.getUUID());
        Partner out = PARTNERS.get(p.getUUID());
        long t = p.server.overworld().getGameTime();
        int outSecs = out == null ? 0 : (int) Math.max(1, (out.until - t) / 20);
        return new BeastPanel.Now(c == null ? 0 : c.tails, c == null ? 0 : c.strain, c != null && c.rampage > 0, MEETINGS.containsKey(p.getUUID()),
                outSecs, restLeft(p));
    }

    // --- the beast's look and voice ---------------------------------------------------------------------------

    private static BlockState fur(String kind, boolean tip) {
        return switch (kind) {
            case BeastSpec.FOX -> tip ? Blocks.WHITE_WOOL.defaultBlockState() : Blocks.ORANGE_WOOL.defaultBlockState();
            case BeastSpec.BEAR -> tip ? Blocks.LIGHT_GRAY_WOOL.defaultBlockState() : Blocks.WHITE_WOOL.defaultBlockState();
            case BeastSpec.RAVAGER -> tip ? Blocks.BLACK_WOOL.defaultBlockState() : Blocks.GRAY_WOOL.defaultBlockState();
            default -> tip ? Blocks.WHITE_WOOL.defaultBlockState() : Blocks.LIGHT_GRAY_WOOL.defaultBlockState();
        };
    }

    static SoundEvent voice(String kind, boolean loud) {
        return switch (kind) {
            case BeastSpec.FOX -> loud ? SoundEvents.FOX_SCREECH : SoundEvents.FOX_AGGRO;
            case BeastSpec.BEAR -> loud ? SoundEvents.POLAR_BEAR_WARNING : SoundEvents.POLAR_BEAR_AMBIENT;
            case BeastSpec.RAVAGER -> loud ? SoundEvents.RAVAGER_ROAR : SoundEvents.RAVAGER_AMBIENT;
            default -> loud ? SoundEvents.WOLF_HOWL : SoundEvents.WOLF_GROWL;
        };
    }

    private static EntityType<? extends Mob> body(String kind) {
        return switch (kind) {
            case BeastSpec.FOX -> EntityType.FOX;
            case BeastSpec.BEAR -> EntityType.POLAR_BEAR;
            case BeastSpec.RAVAGER -> EntityType.RAVAGER;
            default -> EntityType.WOLF;
        };
    }

    // --- the cloak -----------------------------------------------------------------------------------------------

    private static final class Cloak {
        final UUID owner;
        final long seed;
        final String kind;
        CastContext ctx;
        BeastSpec spec;
        int tails;
        double strain;
        /** Ticks of rampage left (0: none). */
        int rampage;
        @Nullable LivingEntity prey;
        long nextRake;
        /** When the tails were last made anew (the bearer's tick count). */
        int remade;
        final List<Display.BlockDisplay> props = new ArrayList<>();

        Cloak(ServerPlayer p, CastContext ctx, BeastSpec spec) {
            this.owner = p.getUUID();
            this.seed = ctx.genome().seed();
            this.kind = BeastSpec.kindOf(seed);
            this.ctx = ctx.withIntensity(1.0);
            this.spec = spec;
        }

        int segments() {
            return tails <= 3 ? 3 : 2;
        }
    }

    private static final Map<UUID, Cloak> CLOAKS = new ConcurrentHashMap<>();

    /** Whether {@code p} wears the cloak now. */
    public static boolean cloaked(Player p) {
        return CLOAKS.containsKey(p.getUUID());
    }

    static void draw(ServerPlayer p, CastContext ctx, BeastSpec spec) {
        Cloak c = CLOAKS.get(p.getUUID());
        if (c == null) {
            c = new Cloak(p, ctx, spec);
            CLOAKS.put(p.getUUID(), c);
        } else if (c.seed != ctx.genome().seed()) {
            return;
        }
        if (c.tails >= spec.maxTails()) return;
        c.ctx = ctx.withIntensity(1.0);
        c.spec = spec;
        c.tails++;
        respawnTails(p, c);
        dress(p, c);
        ServerLevel level = p.serverLevel();
        Visuals.send(level, VfxPacket.Kind.SWIRL, ctx.genome(), p.position(), p.position().add(0, p.getBbHeight(), 0), p.getBbWidth(), 1);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), voice(c.kind, c.tails >= 5), SoundSource.PLAYERS, 0.7f + c.tails * 0.05f, 0.8f + 0.04f * c.tails);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/root");
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/bound_beast");
    }

    /** The cloak lets go: tails gone, the body back to itself. */
    static void release(ServerPlayer p, boolean sound) {
        Cloak c = CLOAKS.remove(p.getUUID());
        if (c == null) return;
        for (Display.BlockDisplay d : c.props) Props.remove(d);
        c.props.clear();
        undress(p);
        p.removeEffect(ModEffects.GROWN.get());
        if (sound && p.level() instanceof ServerLevel level) {
            Visuals.send(level, VfxPacket.Kind.BURST, c.ctx.genome(), p.position().add(0, 1, 0), p.position().add(0, 1, 0), 0.6f, 6);
            RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.8f, 0.7f);
        }
    }

    private static void respawnTails(ServerPlayer p, Cloak c) {
        for (Display.BlockDisplay d : c.props) Props.remove(d);
        c.props.clear();
        ServerLevel level = p.serverLevel();
        int segs = c.segments();
        for (int k = 0; k < c.tails; k++) {
            for (int i = 0; i < segs; i++) {
                Display.BlockDisplay d = Props.block(level, p.position(), fur(c.kind, i == segs - 1), 0.25f, new Quaternionf(), false);
                if (d == null) continue;
                d.startRiding(p, true);
                c.props.add(d);
            }
        }
        pose(p, c, 0);
    }

    /** Sets each tail where it hangs now: fanned out behind, curling up, swaying (thrashing as the strain climbs). */
    private static void pose(ServerPlayer p, Cloak c, int ticks) {
        int segs = c.segments();
        if (c.props.size() != c.tails * segs) return;
        float size = p.getBbHeight() / 1.8f * (c.spec.inForm(c.tails) ? 1.35f : 1f);
        double time = p.tickCount;
        double thrash = 0.15 + 0.5 * (c.strain / BeastSpec.STRAIN_MAX) + (c.rampage > 0 ? 0.5 : 0);
        float yaw = (float) Math.toRadians(-p.yBodyRot);
        Quaternionf body = new Quaternionf().rotateY(yaw);
        // The rider sits at the bearer's riding offset; the tails root at the small of the back.
        Vector3f root = new Vector3f(0, (float) (p.getBbHeight() * 0.47 - p.getPassengersRidingOffset()), -0.2f * size);
        double spread = Math.min(150, 25 * (c.tails - 1));
        int n = 0;
        for (int k = 0; k < c.tails; k++) {
            double fan = c.tails == 1 ? 0 : -spread / 2 + spread * k / (c.tails - 1);
            double sway = Math.sin(time * 0.12 + k * 1.7) * thrash;
            Vector3f at = new Vector3f(root);
            for (int i = 0; i < segs; i++) {
                double pitch = Math.toRadians(20 + i * 22) + Math.sin(time * 0.09 + k + i) * thrash * 0.4;
                double turn = Math.toRadians(180 + fan) + sway * (0.6 + i * 0.5);
                Vector3f dir = new Vector3f((float) (Math.sin(turn) * Math.cos(pitch)), (float) Math.sin(pitch), (float) (Math.cos(turn) * Math.cos(pitch)));
                float len = (i == segs - 1 ? 0.32f : 0.38f) * size;
                float wide = (i == segs - 1 ? 0.24f : 0.2f - 0.02f * i) * size;
                Vector3f centre = new Vector3f(at).add(new Vector3f(dir).mul(len / 2));
                Quaternionf along = new Quaternionf().rotateY((float) Math.atan2(dir.x, dir.z)).rotateX((float) -Math.asin(dir.y));
                Props.pose(c.props.get(n++), new Vector3f(centre).rotate(body), new Quaternionf(body).mul(along), new Vector3f(wide, wide, len), ticks);
                at.add(new Vector3f(dir).mul(len * 0.85f));
            }
        }
    }

    /** What the tails give: speed, melee damage and armour for each; the beast's form past {@link BeastSpec#FORM_TAILS}. */
    private static void dress(ServerPlayer p, Cloak c) {
        set(p, Attributes.MOVEMENT_SPEED, SPEED_ID, c.tails * BeastSpec.SPEED, AttributeModifier.Operation.MULTIPLY_BASE);
        set(p, Attributes.ATTACK_DAMAGE, DAMAGE_ID, c.tails * BeastSpec.DAMAGE, AttributeModifier.Operation.MULTIPLY_BASE);
        set(p, Attributes.ARMOR, ARMOR_ID, c.tails * BeastSpec.ARMOR, AttributeModifier.Operation.ADDITION);
    }

    private static void undress(ServerPlayer p) {
        for (var e : List.of(Map.entry(Attributes.MOVEMENT_SPEED, SPEED_ID), Map.entry(Attributes.ATTACK_DAMAGE, DAMAGE_ID), Map.entry(Attributes.ARMOR, ARMOR_ID))) {
            AttributeInstance a = p.getAttribute(e.getKey());
            if (a != null) a.removeModifier(e.getValue());
        }
    }

    private static void set(LivingEntity e, Attribute attr, UUID id, double amount, AttributeModifier.Operation op) {
        AttributeInstance a = e.getAttribute(attr);
        if (a == null) return;
        a.removeModifier(id);
        a.addTransientModifier(new AttributeModifier(id, "relicforge bound beast", amount, op));
    }

    private static void tickCloaks(MinecraftServer server) {
        for (Cloak c : new ArrayList<>(CLOAKS.values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(c.owner);
            if (p == null || !p.isAlive()) {
                CLOAKS.remove(c.owner);
                for (Display.BlockDisplay d : c.props) Props.remove(d);
                continue;
            }
            if (c.rampage > 0) rampageTick(p, c);
            // Tails knocked off (a world change ejects passengers): back on, or made anew, at most once a second.
            boolean gone = c.props.stream().anyMatch(d -> d.isRemoved() || d.level() != p.level());
            if (gone && p.tickCount - c.remade > 20) {
                c.remade = p.tickCount;
                respawnTails(p, c);
            } else if (!gone) {
                for (Display.BlockDisplay d : c.props) if (d.getVehicle() != p && !d.startRiding(p, true)) Props.move(d, p.position());
                if (p.tickCount % 2 == 0) pose(p, c, 3);
            }
            if (p.tickCount % 20 != 0) continue;
            ItemStack stack = ThrallService.relicStack(p, c.seed);
            if (stack.isEmpty()) {
                release(p, true);
                continue;
            }
            if (c.rampage > 0) continue;
            BeastBond bond = bond(stack);
            c.strain = Math.max(0, Math.min(BeastSpec.STRAIN_MAX, c.strain + c.spec.strainPerSecond(c.tails, bond.trust())));
            if (c.spec.inForm(c.tails)) {
                p.addEffect(new MobEffectInstance(ModEffects.GROWN.get(), 40, 0, false, false));
                p.addEffect(new MobEffectInstance(MobEffects.JUMP, 40, 1, false, false));
            }
            // The pull, felt: a heartbeat that quickens past half, and the tails thrash (pose reads the strain).
            if (c.strain > BeastSpec.STRAIN_MAX / 2) {
                float f = (float) (c.strain / BeastSpec.STRAIN_MAX);
                RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.4f + f * 0.6f, 0.8f + f * 0.5f);
            }
            if (c.strain >= BeastSpec.STRAIN_MAX) startRampage(p, c, bond);
        }
    }

    // --- the rampage -------------------------------------------------------------------------------------------

    private static void startRampage(ServerPlayer p, Cloak c, BeastBond bond) {
        c.rampage = c.spec.rampageSeconds(c.tails, bond.trust()) * 20;
        c.prey = null;
        p.addEffect(new MobEffectInstance(ModEffects.SILENCED.get(), c.rampage, 0, false, false));
        RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), voice(c.kind, true), SoundSource.PLAYERS, 1.5f, 0.6f);
        Visuals.send(p.serverLevel(), VfxPacket.Kind.SHOCKWAVE, c.ctx.genome(), p.position().add(0, 0.2, 0), Vec3.ZERO, 3f, 1);
        changeBond(p, c.seed, BeastBond::rampaged);
    }

    /** Whether a rampage would tear into {@code e}: never a friend, someone's pet, a villager or anything named. */
    static boolean prey(ServerPlayer p, LivingEntity e) {
        if (e == p || !e.isAlive() || e.isSpectator() || Allies.of(p, e) || Allies.mount(p, e) || Targeting.disguised(e)) return false;
        if (e instanceof Player) return Allies.foe(p, e);
        if (e instanceof TamableAnimal pet && pet.getOwnerUUID() != null) return false;
        if (e instanceof AbstractVillager || e.hasCustomName() || e.getTags().contains(BEAST)) return false;
        return !(e instanceof net.minecraft.world.entity.decoration.ArmorStand);
    }

    private static void rampageTick(ServerPlayer p, Cloak c) {
        c.rampage--;
        if (c.rampage <= 0) {
            release(p, true);
            c.strain = 0;
            p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200, 0, false, true));
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, false));
            return;
        }
        if (c.prey == null || !c.prey.isAlive() || c.prey.level() != p.level() || p.tickCount % 10 == 0) {
            LivingEntity best = null;
            double bestD = BeastSpec.RAMPAGE_REACH * BeastSpec.RAMPAGE_REACH;
            for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(BeastSpec.RAMPAGE_REACH), e -> prey(p, e))) {
                double d = e.distanceToSqr(p);
                if (d < bestD) {
                    bestD = d;
                    best = e;
                }
            }
            c.prey = best;
        }
        long now = p.level().getGameTime();
        if (c.prey == null) {
            // Nothing to tear: it prowls, turning about.
            if (p.tickCount % 8 == 0 && p.onGround()) {
                double a = p.getRandom().nextDouble() * Math.PI * 2;
                p.setDeltaMovement(Math.cos(a) * 0.35, 0.2, Math.sin(a) * 0.35);
                p.hurtMarked = true;
            }
            return;
        }
        Vec3 to = c.prey.position().subtract(p.position());
        double dist = to.horizontalDistance();
        if (dist > 2.2 && p.tickCount % 2 == 0) {
            Vec3 run = new Vec3(to.x, 0, to.z).normalize().scale(0.55);
            p.setDeltaMovement(run.x, p.onGround() && dist > 4 ? 0.3 : p.getDeltaMovement().y, run.z);
            p.hurtMarked = true;
        }
        if (dist <= 2.8 && now >= c.nextRake) {
            c.nextRake = now + 10;
            p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
            AfflictionService.damage(c.ctx, c.prey, c.ctx.profile().damage() * (0.5 + 0.08 * c.tails));
            Visuals.send(p.serverLevel(), VfxPacket.Kind.SWEEP, c.ctx.genome(), p.getEyePosition(), c.prey.getBoundingBox().getCenter(), 1.2f, 1);
            RelicSounds.play(p.level(), c.prey.getX(), c.prey.getY(), c.prey.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1f, 0.7f);
        }
    }

    // --- the payload and the motif --------------------------------------------------------------------------

    /** beast_claw: a rake for {@code amount} and its armour torn a while. */
    public static void claw(CastContext ctx, LivingEntity target, double amount) {
        AfflictionService.damage(ctx, target, amount);
        target.addEffect(new MobEffectInstance(ModEffects.SHREDDED.get(), 60, 0, false, true), ctx.caster());
        if (target.level() instanceof ServerLevel level) {
            Visuals.send(level, VfxPacket.Kind.SWEEP, ctx.genome(), ctx.caster().getEyePosition(), target.getBoundingBox().getCenter(), 0.9f, 1);
        }
    }

    /** rampage (the motif): struck, the beast answers; a burst of strength and speed, and a lunge at what hit you. */
    public static void rampage(CastContext ctx, @Nullable LivingEntity attacker, int ticks) {
        LivingEntity me = ctx.caster();
        me.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, ticks, 0, false, true));
        me.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, 1, false, true));
        if (attacker != null && attacker != me && attacker.isAlive() && attacker.level() == me.level() && attacker.distanceTo(me) < 10) {
            Vec3 to = attacker.position().subtract(me.position());
            Vec3 jump = new Vec3(to.x, 0, to.z).normalize().scale(0.9);
            me.setDeltaMovement(jump.x, 0.3, jump.z);
            me.hurtMarked = true;
        }
        RelicSounds.play(me.level(), me.getX(), me.getY(), me.getZ(), SoundEvents.WOLF_GROWL, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    // --- the beast as itself (Mythic) ---------------------------------------------------------------------------

    private record Partner(UUID owner, UUID mob, ResourceKey<Level> dim, RelicGenome genome, BeastSpec spec, long until) {}

    private static final Map<UUID, Partner> PARTNERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> REST = new ConcurrentHashMap<>();

    static int restLeft(ServerPlayer p) {
        Long until = REST.get(p.getUUID());
        long now = p.server.overworld().getGameTime();
        return until == null || until <= now ? 0 : (int) Math.max(1, (until - now) / 20);
    }

    static void loose(ServerPlayer p, CastContext ctx, BeastSpec spec) {
        if (PARTNERS.containsKey(p.getUUID()) || restLeft(p) > 0 || CLOAKS.containsKey(p.getUUID())) return;
        ItemStack stack = ThrallService.relicStack(p, ctx.genome().seed());
        if (stack.isEmpty()) return;
        BeastBond bond = bond(stack);
        if (bond.trust() < BeastSpec.PARTNER_TRUST) return;
        String kind = BeastSpec.kindOf(ctx.genome().seed());
        ServerLevel level = p.serverLevel();
        Vec3 at = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(1.5));
        Mob mob = beast(level, kind, at, p.getYRot(), 1 + bond.trust() / 50, ctx.profile().damage() * 0.4);
        if (mob == null) return;
        mob.addEffect(new MobEffectInstance(ModEffects.GROWN.get(), MobEffectInstance.INFINITE_DURATION, 0, false, false));
        int ticks = BeastSpec.PARTNER_SECONDS * 20;
        DominionService.bind(p, ctx.genome(), mob, ticks + 40);
        PARTNERS.put(p.getUUID(), new Partner(p.getUUID(), mob.getUUID(), level.dimension(), ctx.genome(), spec, p.server.overworld().getGameTime() + ticks));
        Visuals.send(level, VfxPacket.Kind.SUMMON, ctx.genome(), at, Vec3.ZERO, mob.getBbWidth(), 1);
        RelicSounds.play(level, at.x, at.y, at.z, voice(kind, true), SoundSource.PLAYERS, 1.2f, 1f);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/bound_beast_mythic");
    }

    /** The beast called back into the relic; {@code fell}: it was beaten, and rests. */
    static void recall(MinecraftServer server, UUID owner, boolean fell) {
        Partner out = PARTNERS.remove(owner);
        if (out == null) return;
        ServerLevel level = server.getLevel(out.dim);
        Entity mob = level == null ? null : level.getEntity(out.mob);
        if (mob != null) {
            if (level != null) Visuals.send(level, VfxPacket.Kind.SWIRL, out.genome, mob.position(), mob.position().add(0, mob.getBbHeight(), 0), mob.getBbWidth(), 1);
            mob.discard();
        }
        if (fell) {
            REST.put(owner, server.overworld().getGameTime() + BeastSpec.PARTNER_REST * 20L);
            ServerPlayer p = server.getPlayerList().getPlayer(owner);
            if (p != null) changeBond(p, out.genome.seed(), BeastBond::fell);
        }
    }

    private static void tickPartners(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        for (Partner out : new ArrayList<>(PARTNERS.values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(out.owner);
            ServerLevel level = server.getLevel(out.dim);
            Entity mob = level == null ? null : level.getEntity(out.mob);
            if (p == null || mob == null || !mob.isAlive() || now >= out.until || p.level() != mob.level() || p.distanceTo(mob) > 48) {
                recall(server, out.owner, false);
            }
        }
    }

    /** A beast body: the kind's creature, grown, tougher by {@code health} times, hitting {@code extra} harder; no drops. */
    @Nullable
    private static Mob beast(ServerLevel level, String kind, Vec3 at, float yaw, double health, double extra) {
        Mob mob = body(kind).create(level);
        if (mob == null) return null;
        mob.moveTo(at.x, at.y, at.z, yaw, 0);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)), MobSpawnType.MOB_SUMMONED, null, null);
        if (mob instanceof net.minecraft.world.entity.AgeableMob baby) baby.setAge(0);
        mob.addTag(BEAST);
        mob.setPersistenceRequired();
        for (EquipmentSlot slot : EquipmentSlot.values()) mob.setDropChance(slot, 0);
        AttributeInstance hp = mob.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.addPermanentModifier(new AttributeModifier(BEAST_HEALTH, "bound beast", health - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
        AttributeInstance dmg = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (dmg != null) dmg.addPermanentModifier(new AttributeModifier(BEAST_DAMAGE, "bound beast", extra, AttributeModifier.Operation.ADDITION));
        mob.setHealth(mob.getMaxHealth());
        return level.addFreshEntity(mob) ? mob : null;
    }

    // --- the meeting place ------------------------------------------------------------------------------------

    static final int DEN_X = 8192, DEN_Y = 120, DEN_Z = -26624, SPACING = 64, SLOTS = 32, DEN_RADIUS = 9, DEN_WALL = 5;

    private static final class Meeting {
        final int slot;
        final UUID owner;
        final long seed;
        final String kind;
        final BeastSpec spec;
        final BlockPos center;
        final long until;
        UUID beast;
        int sat;
        boolean fought;

        Meeting(int slot, ServerPlayer p, long seed, String kind, BeastSpec spec, long now) {
            this.slot = slot;
            this.owner = p.getUUID();
            this.seed = seed;
            this.kind = kind;
            this.spec = spec;
            this.center = new BlockPos(DEN_X + slot * SPACING, DEN_Y, DEN_Z);
            this.until = now + BeastSpec.MEET_SECONDS * 20L;
        }
    }

    private static final Map<UUID, Meeting> MEETINGS = new ConcurrentHashMap<>();

    /** Whether {@code e} is in a beast's den with it, or is the beast there. */
    public static boolean meeting(Entity e) {
        return MEETINGS.containsKey(e.getUUID()) || MEETINGS.values().stream().anyMatch(m -> e.getUUID().equals(m.beast));
    }

    static void meet(ServerPlayer p, RelicGenome genome, BeastSpec spec, String kind) {
        MinecraftServer server = p.server;
        ServerLevel den = server.getLevel(ModDimensions.POCKET);
        ItemStack stack = ThrallService.relicStack(p, genome.seed());
        if (den == null || stack.isEmpty() || MEETINGS.containsKey(p.getUUID()) || CLOAKS.containsKey(p.getUUID()) || PARTNERS.containsKey(p.getUUID())) return;
        if (DimensionTravel.ours(p.level().dimension()) || bond(stack).on(day(server)).met()) return;
        if (com.jams.relicforge.effect.DuelService.duelling(p) || com.jams.relicforge.dream.DreamService.dreaming(p)) return;
        int slot = -1;
        for (int s = 0; s < SLOTS && slot < 0; s++) {
            final int k = s;
            if (MEETINGS.values().stream().noneMatch(m -> m.slot == k)) slot = s;
        }
        if (slot < 0) return;
        Meeting m = new Meeting(slot, p, genome.seed(), kind, spec, server.overworld().getGameTime());
        forceChunks(den, m, true);
        build(den, m);
        Vec3 beastAt = Vec3.atBottomCenterOf(m.center).add(0, 0, 4);
        Mob beast = beast(den, kind, beastAt, 180, 2 + spec.maxTails() * 0.5, 2);
        if (beast == null) {
            teardown(den, m);
            forceChunks(den, m, false);
            return;
        }
        beast.setNoAi(true);
        beast.addEffect(new MobEffectInstance(ModEffects.GROWN.get(), MobEffectInstance.INFINITE_DURATION, 0, false, false));
        m.beast = beast.getUUID();
        if (!DimensionTravel.send(p, ModDimensions.POCKET, Vec3.atBottomCenterOf(m.center).add(0, 0, -4), 0)) {
            teardown(den, m);
            forceChunks(den, m, false);
            return;
        }
        MEETINGS.put(p.getUUID(), m);
        p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false));
        RelicSounds.play(den, beastAt.x, beastAt.y, beastAt.z, voice(kind, false), SoundSource.HOSTILE, 1f, 0.7f);
    }

    private static BlockState[] floor(String kind) {
        return switch (kind) {
            case BeastSpec.FOX -> new BlockState[] {Blocks.PODZOL.defaultBlockState(), Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.MOSS_BLOCK.defaultBlockState()};
            case BeastSpec.BEAR -> new BlockState[] {Blocks.SNOW_BLOCK.defaultBlockState(), Blocks.PACKED_ICE.defaultBlockState(), Blocks.SNOW_BLOCK.defaultBlockState()};
            case BeastSpec.RAVAGER -> new BlockState[] {Blocks.COARSE_DIRT.defaultBlockState(), Blocks.MUD.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState()};
            default -> new BlockState[] {Blocks.COARSE_DIRT.defaultBlockState(), Blocks.PODZOL.defaultBlockState(), Blocks.STONE.defaultBlockState()};
        };
    }

    private static void build(ServerLevel level, Meeting m) {
        java.util.Random rng = new java.util.Random(m.seed);
        BlockState[] floor = floor(m.kind);
        int r = DEN_RADIUS + 1;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist <= DEN_RADIUS) {
                    at.set(m.center.getX() + dx, m.center.getY() - 2, m.center.getZ() + dz);
                    level.setBlock(at, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
                    at.setY(m.center.getY() - 1);
                    level.setBlock(at, floor[rng.nextInt(floor.length)], Block.UPDATE_CLIENTS);
                } else if (dist <= r + 0.5) {
                    for (int dy = -1; dy <= DEN_WALL; dy++) {
                        at.set(m.center.getX() + dx, m.center.getY() + dy, m.center.getZ() + dz);
                        level.setBlock(at, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    private static void teardown(ServerLevel level, Meeting m) {
        int r = DEN_RADIUS + 2;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dy = -2; dy <= DEN_WALL + 1; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    at.set(m.center.getX() + dx, m.center.getY() + dy, m.center.getZ() + dz);
                    if (!level.getBlockState(at).isAir()) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        AABB box = new AABB(m.center).inflate(r + 2, 12, r + 2);
        for (Entity e : level.getEntities((Entity) null, box, e -> !(e instanceof Player))) e.discard();
    }

    private static void forceChunks(ServerLevel level, Meeting m, boolean force) {
        int r = DEN_RADIUS + 2;
        for (int cx = (m.center.getX() - r) >> 4; cx <= (m.center.getX() + r) >> 4; cx++) {
            for (int cz = (m.center.getZ() - r) >> 4; cz <= (m.center.getZ() + r) >> 4; cz++) level.setChunkForced(cx, cz, force);
        }
    }

    private static void tickMeetings(MinecraftServer server) {
        ServerLevel den = server.getLevel(ModDimensions.POCKET);
        long now = server.overworld().getGameTime();
        for (Meeting m : new ArrayList<>(MEETINGS.values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(m.owner);
            Entity e = den == null || m.beast == null ? null : den.getEntity(m.beast);
            if (p == null || den == null || p.level() != den || p.distanceToSqr(Vec3.atBottomCenterOf(m.center)) > 30 * 30 || now >= m.until
                    || !(e instanceof Mob beast) || !beast.isAlive()) {
                if (p != null) endMeeting(server, m, 0);
                else closeMeeting(server, m);
                continue;
            }
            if (m.fought) {
                if (beast.getTarget() != p) beast.setTarget(p);
                if (beast.getHealth() <= beast.getMaxHealth() * BeastSpec.BEATEN_BELOW) endMeeting(server, m, BeastSpec.MEET_WIN);
                continue;
            }
            beast.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, p.getEyePosition());
            // Sitting with it: crouched beside it, still, a while.
            if (p.isCrouching() && p.distanceTo(beast) <= BeastSpec.SIT_REACH) {
                m.sat += 5;
                if (m.sat % 40 == 0) RelicSounds.play(den, beast.getX(), beast.getY(), beast.getZ(), voice(m.kind, false), SoundSource.NEUTRAL, 0.5f, 1.1f);
                if (m.sat >= BeastSpec.SIT_SECONDS * 20) endMeeting(server, m, BeastSpec.MEET_SIT);
            } else {
                m.sat = Math.max(0, m.sat - 5);
            }
        }
    }

    /** The meeting is over: {@code gain} trust (0 for nothing), and back to where they were. */
    static void endMeeting(MinecraftServer server, Meeting m, double gain) {
        ServerPlayer p = server.getPlayerList().getPlayer(m.owner);
        if (p != null) {
            if (gain > 0) changeBond(p, m.seed, b -> b.meet(gain, m.spec));
            if (p.level().dimension().equals(ModDimensions.POCKET)) DimensionTravel.returnHome(p);
            p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 20, 0, false, false));
            if (gain > 0) RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), voice(m.kind, false), SoundSource.PLAYERS, 0.7f, 1.2f);
        }
        closeMeeting(server, m);
    }

    private static void closeMeeting(MinecraftServer server, Meeting m) {
        if (!MEETINGS.remove(m.owner, m)) return;
        ServerLevel den = server.getLevel(ModDimensions.POCKET);
        if (den != null) {
            teardown(den, m);
            forceChunks(den, m, false);
        }
    }

    @Nullable
    private static Meeting meetingWithBeast(UUID beast) {
        for (Meeting m : MEETINGS.values()) if (beast.equals(m.beast)) return m;
        return null;
    }

    // --- events --------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity hurt = event.getEntity();
        if (hurt.level().isClientSide()) return;
        // Struck in its den, the beast fights back.
        Meeting m = meetingWithBeast(hurt.getUUID());
        if (m != null && event.getSource().getEntity() instanceof ServerPlayer p && p.getUUID().equals(m.owner) && !m.fought && hurt instanceof Mob beast) {
            m.fought = true;
            beast.setNoAi(false);
            beast.setTarget(p);
            RelicSounds.play(hurt.level(), hurt.getX(), hurt.getY(), hurt.getZ(), voice(m.kind, true), SoundSource.HOSTILE, 1.2f, 0.8f);
        }
        // In its form, claws sweep round what they hit.
        if (event.getSource().is(DamageTypes.PLAYER_ATTACK) && event.getSource().getEntity() instanceof ServerPlayer p && event.getSource().getDirectEntity() == p) {
            Cloak c = CLOAKS.get(p.getUUID());
            if (c != null && c.spec.inForm(c.tails)) {
                double amount = event.getAmount() * BeastSpec.SWEEP_SHARE;
                for (LivingEntity e : hurt.level().getEntitiesOfClass(LivingEntity.class, hurt.getBoundingBox().inflate(BeastSpec.SWEEP),
                        e -> e != hurt && Allies.foe(p, e) && e.isAlive() && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand))) {
                    AfflictionService.damage(c.ctx, e, amount);
                }
                Visuals.send(p.serverLevel(), VfxPacket.Kind.SWEEP, c.ctx.genome(), p.getEyePosition(), hurt.getBoundingBox().getCenter(), (float) BeastSpec.SWEEP, 1);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide()) return;
        MinecraftServer server = dead.getServer();
        if (server == null) return;
        // A fall in the den only sends you back (with a little trust for having faced it).
        if (dead instanceof ServerPlayer p && MEETINGS.containsKey(p.getUUID())) {
            event.setCanceled(true);
            p.setHealth(Math.max(2, p.getMaxHealth() * 0.25f));
            p.removeAllEffects();
            Meeting m = MEETINGS.get(p.getUUID());
            endMeeting(server, m, m.fought ? BeastSpec.MEET_LOSE : 0);
            return;
        }
        Meeting den = meetingWithBeast(dead.getUUID());
        if (den != null) {
            event.setCanceled(true);
            dead.setHealth(1);
            endMeeting(server, den, BeastSpec.MEET_WIN);
            return;
        }
        // The beast let out, beaten: back in the relic to rest.
        for (Partner out : PARTNERS.values()) {
            if (out.mob.equals(dead.getUUID())) {
                event.setCanceled(true);
                recall(server, out.owner, true);
                return;
            }
        }
        // Kills it was part of: made cloaked, or by the beast itself.
        Entity killer = event.getSource().getEntity();
        Cloak c = killer instanceof ServerPlayer kp ? CLOAKS.get(kp.getUUID()) : null;
        if (c != null && killer instanceof ServerPlayer p && !(dead instanceof Player)) {
            changeBond(p, c.seed, b -> b.kill(c.spec));
        } else if (killer != null && killer.getTags().contains(BEAST)) {
            for (Partner out : PARTNERS.values()) {
                if (!out.mob.equals(killer.getUUID())) continue;
                ServerPlayer p = server.getPlayerList().getPlayer(out.owner);
                if (p != null) changeBond(p, out.genome.seed(), b -> b.kill(out.spec));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        if (event.getEntity().getTags().contains(BEAST)) event.getDrops().clear();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExperience(LivingExperienceDropEvent event) {
        if (event.getEntity().getTags().contains(BEAST)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (!CLOAKS.isEmpty()) tickCloaks(server);
        if (!PARTNERS.isEmpty() && server.getTickCount() % 10 == 0) tickPartners(server);
        if (!MEETINGS.isEmpty() && server.getTickCount() % 5 == 0) tickMeetings(server);
        if (!REST.isEmpty() && server.getTickCount() % 200 == 0) {
            long now = server.overworld().getGameTime();
            REST.values().removeIf(t -> t <= now);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        release(p, false);
        recall(p.server, p.getUUID(), false);
        // Gone mid-meeting: on their next login the pocket's keeper sends them home.
        Meeting m = MEETINGS.get(p.getUUID());
        if (m != null) closeMeeting(p.server, m);
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) recall(p.server, p.getUUID(), false);
    }

    /** rf295's lesson: a crash keeps forced chunks; no meeting outlives a restart, so the strip's are let go on start. */
    @SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        ServerLevel den = event.getServer().getLevel(ModDimensions.POCKET);
        if (den == null) return;
        int minX = (DEN_X - SPACING) >> 4, maxX = (DEN_X + SLOTS * SPACING + SPACING) >> 4;
        int minZ = (DEN_Z - SPACING) >> 4, maxZ = (DEN_Z + SPACING) >> 4;
        for (long packed : den.getForcedChunks().toLongArray()) {
            int cx = ChunkPos.getX(packed), cz = ChunkPos.getZ(packed);
            if (cx >= minX && cx <= maxX && cz >= minZ && cz <= maxZ) den.setChunkForced(cx, cz, false);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        for (UUID id : new ArrayList<>(CLOAKS.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) release(p, false);
        }
        CLOAKS.clear();
        for (UUID id : new ArrayList<>(PARTNERS.keySet())) recall(server, id, false);
        for (Meeting m : new ArrayList<>(MEETINGS.values())) endMeeting(server, m, 0);
        MEETINGS.clear();
        REST.clear();
    }
}
