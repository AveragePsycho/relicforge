package com.jams.relicforge.bearer;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A mob's relics: up to three carried relic stacks, a small Mana and Stamina pool, a cooldown per
 * relic, and the live casting state (a wind-up in progress, an active toggle or channel, a
 * conjured weapon in hand). Attached to every {@link net.minecraft.world.entity.Mob}; empty for
 * most of them. Relics, resources, cooldowns and the spawn roll are saved; casting state is not.
 */
public final class RelicBearer {
    public static final Capability<RelicBearer> CAPABILITY = CapabilityManager.get(new CapabilityToken<>() {});

    private final List<ItemStack> relics = new ArrayList<>();
    private final List<RelicGenome> genomes = new ArrayList<>();
    private List<CastProfile> profiles = List.of();
    private AxisPool profilesFor;
    private int[] cooldowns = new int[0];
    /** Reactive relics' own cooldowns (separate from casting), and what the relics add up to beyond casting. */
    private int[] reactiveCooldowns = new int[0];
    private com.jams.relicforge.core.role.RoleLoadout loadout = com.jams.relicforge.core.role.RoleLoadout.EMPTY;
    private AxisPool loadoutFor;
    /** Landing and low-health tracking for reactive relics (not saved). */
    double airPeak = Double.NaN;

    private final ResourcePool mana = new ResourcePool(BearerRules.MAX_MANA);
    private final ResourcePool stamina = new ResourcePool(BearerRules.MAX_STAMINA);
    /** Whether the spawn roll has happened (it happens once, ever). */
    private boolean rolled;
    private boolean elite;

    // Live casting state (not saved).
    int windupSlot = -1;
    int windupTicks, windupTotal;
    int toggled = -1;
    int toggleIdle;
    int channeling = -1;
    int channelTicks;
    /** What the mob held before it conjured a weapon, given back when the weapon dissolves. */
    ItemStack stashed = ItemStack.EMPTY;
    long conjuredUntil = Long.MIN_VALUE;
    /** Game time of the last cast, so a bearer doesn't chain casts back to back. */
    long lastCast = Long.MIN_VALUE / 2;
    /** rf260: a kit stepping on: its slot, the step just cast, its input, and the game time the next step comes. */
    int kitSlot = -1, kitStep;
    String kitInput = "tap";
    long kitNext;
    double kitPower;
    /** rf260: an aimed strike waiting to fall: its slot, where, the game time it falls, and its power. */
    int markSlot = -1;
    net.minecraft.world.phys.Vec3 markAt = net.minecraft.world.phys.Vec3.ZERO;
    long markFalls;
    double markPower;

    public static Optional<RelicBearer> get(Entity entity) {
        return entity.getCapability(CAPABILITY).resolve();
    }

    public static double max(ResourceKind kind) {
        return kind == ResourceKind.MANA ? BearerRules.MAX_MANA : BearerRules.MAX_STAMINA;
    }

    public static double regen(ResourceKind kind) {
        return kind == ResourceKind.MANA ? BearerRules.MANA_REGEN : BearerRules.STAMINA_REGEN;
    }

    public boolean bears() {
        return !relics.isEmpty();
    }

    public boolean rolled() {
        return rolled;
    }

    public void markRolled() {
        rolled = true;
    }

    public boolean elite() {
        return elite;
    }

    public void setElite(boolean elite) {
        this.elite = elite;
    }

    public int count() {
        return relics.size();
    }

    public ItemStack relic(int i) {
        return relics.get(i);
    }

    public RelicGenome genome(int i) {
        return genomes.get(i);
    }

    /** Cast numbers, recomputed whenever a datapack reload replaced the axis pool. */
    public CastProfile profile(int i) {
        AxisPool pool = RelicContent.pool();
        if (profilesFor != pool || profiles.size() != genomes.size()) {
            List<CastProfile> fresh = new ArrayList<>();
            for (RelicGenome g : genomes) fresh.add(CastProfile.of(g, pool));
            profiles = fresh;
            profilesFor = pool;
        }
        return profiles.get(i);
    }

    /** Adds a relic if it reads as one and there's room. */
    public boolean add(ItemStack stack) {
        return add(stack, BearerRules.MAX_RELICS);
    }

    /** As above, with room for {@code max} (a boss bearing what was offered at its altar may carry four, step 8). */
    public boolean add(ItemStack stack, int max) {
        if (relics.size() >= max) return false;
        Optional<RelicGenome> g = RelicNbt.fromStack(stack);
        if (g.isEmpty()) return false;
        relics.add(stack.copy());
        genomes.add(g.get());
        profilesFor = null;
        int[] cd = new int[relics.size()];
        System.arraycopy(cooldowns, 0, cd, 0, Math.min(cooldowns.length, cd.length));
        cooldowns = cd;
        reactiveCooldowns = java.util.Arrays.copyOf(reactiveCooldowns, relics.size());
        loadoutFor = null;
        return true;
    }

    public void clear() {
        relics.clear();
        genomes.clear();
        profilesFor = null;
        cooldowns = new int[0];
        reactiveCooldowns = new int[0];
        loadoutFor = null;
        windupSlot = toggled = channeling = kitSlot = markSlot = -1;
    }

    public ResourcePool pool(ResourceKind kind) {
        return kind == ResourceKind.MANA ? mana : stamina;
    }

    public int cooldown(int i) {
        return i < cooldowns.length ? cooldowns[i] : 0;
    }

    public void setCooldown(int i, int ticks) {
        if (i < cooldowns.length) cooldowns[i] = Math.max(0, ticks);
    }

    /** Boons and reactive relics among what it carries (rebuilt after a datapack reload). */
    public com.jams.relicforge.core.role.RoleLoadout loadout() {
        AxisPool pool = RelicContent.pool();
        if (loadoutFor != pool) {
            loadout = com.jams.relicforge.core.role.RoleLoadout.of(genomes.toArray(new RelicGenome[0]), pool);
            loadoutFor = pool;
        }
        return loadout;
    }

    public int reactiveCooldown(int i) {
        return i < reactiveCooldowns.length ? reactiveCooldowns[i] : 0;
    }

    public void setReactiveCooldown(int i, int ticks) {
        if (i < reactiveCooldowns.length) reactiveCooldowns[i] = Math.max(0, ticks);
    }

    void tickResources() {
        for (int i = 0; i < cooldowns.length; i++) if (cooldowns[i] > 0) cooldowns[i]--;
        for (int i = 0; i < reactiveCooldowns.length; i++) if (reactiveCooldowns[i] > 0) reactiveCooldowns[i]--;
        for (ResourceKind k : ResourceKind.values()) pool(k).regen(regen(k), max(k));
    }

    /** Winding up a relic or holding a channel: its hands are full. */
    public boolean busy() {
        return windingUp() || channeling >= 0 || kitSlot >= 0 || markSlot >= 0;
    }

    /** rf260: a kit stepping on or a marked strike waiting: a stun or a hard hit breaks it off, as it does a wind-up. */
    public boolean pressing() {
        return kitSlot >= 0 || markSlot >= 0;
    }

    public boolean windingUp() {
        return windupSlot >= 0;
    }

    @Nullable
    public RelicGenome active() {
        int s = windupSlot >= 0 ? windupSlot : toggled >= 0 ? toggled : channeling;
        return s >= 0 && s < genomes.size() ? genomes.get(s) : null;
    }

    // --- persistence ----------------------------------------------------------------------------

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Rolled", rolled);
        if (!stashed.isEmpty()) tag.put("Stashed", stashed.save(new CompoundTag()));
        if (!bears()) return tag;
        ListTag list = new ListTag();
        for (ItemStack s : relics) list.add(s.save(new CompoundTag()));
        tag.put("Relics", list);
        tag.putIntArray("Cooldowns", cooldowns.clone());
        tag.putDouble("Mana", mana.current());
        tag.putDouble("Stamina", stamina.current());
        tag.putBoolean("Elite", elite);
        return tag;
    }

    public void load(CompoundTag tag) {
        clear();
        rolled = tag.getBoolean("Rolled");
        ListTag list = tag.getList("Relics", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) add(ItemStack.of(list.getCompound(i)));
        int[] cd = tag.getIntArray("Cooldowns");
        for (int i = 0; i < cooldowns.length && i < cd.length; i++) cooldowns[i] = cd[i];
        mana.set(tag.contains("Mana") ? tag.getDouble("Mana") : BearerRules.MAX_MANA, BearerRules.MAX_MANA);
        stamina.set(tag.contains("Stamina") ? tag.getDouble("Stamina") : BearerRules.MAX_STAMINA, BearerRules.MAX_STAMINA);
        elite = tag.getBoolean("Elite");
        // A weapon conjured before saving is gone on load (conjurings don't persist); give back what it replaced.
        stashed = tag.contains("Stashed") ? ItemStack.of(tag.getCompound("Stashed")) : ItemStack.EMPTY;
    }
}
