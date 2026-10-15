package com.jams.relicforge.spatial;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModAttributes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.Optional;

/**
 * The player's Spatial Core: ten relic slots plus Mana and Stamina, and the live casting state
 * (selection, cooldowns, active toggles, the channel being held). Server-authoritative; the
 * client gets copies through {@link com.jams.relicforge.network.ModNetwork}.
 *
 * Slot contents and resources are saved. Toggles and channels are not: they end on logout and death.
 */
public final class SpatialCore {
    public static final int SLOTS = 10;
    /** Trinket slots (depth pass, step 3): two rings, an amulet, a charm. */
    public static final int TRINKETS = 4;
    public static final Capability<SpatialCore> CAPABILITY = CapabilityManager.get(new CapabilityToken<>() {});

    private final ItemStack[] slots = new ItemStack[SLOTS];
    private final ItemStack[] trinkets = new ItemStack[TRINKETS];
    private final RelicGenome[] genomes = new RelicGenome[SLOTS];
    private final CastProfile[] profiles = new CastProfile[SLOTS];

    private final ResourcePool mana = new ResourcePool(com.jams.relicforge.core.stats.StatRules.BASE_MAX_MANA);
    private final ResourcePool stamina = new ResourcePool(com.jams.relicforge.core.stats.StatRules.BASE_MAX_STAMINA);
    /** Resources written as data (rf238, core.resource): rage, heat, souls, charges. Saved; kept through death only if they keep. */
    private final com.jams.relicforge.core.resource.ResourceStore resources = new com.jams.relicforge.core.resource.ResourceStore();
    /** The pool keys of the data resources the relics in the core use, worked out with the loadout. Not saved. */
    private java.util.List<String> resourceKeys = java.util.List.of();
    private boolean resourcesDirty = true;
    private int selected;
    private final int[] cooldowns = new int[SLOTS];
    private final boolean[] toggled = new boolean[SLOTS];
    private int channeling = -1;
    /** How many shard fusions this player has done; one input to each fusion's seed. Saved. */
    private long shardRolls;

    // Transient casting state (server side only, not saved).
    private int chargingSlot = -1;
    private long chargeStart;
    private final int[] secondaryCooldowns = new int[SLOTS];
    private long conversionSeed;
    private long conversionUntil = Long.MIN_VALUE;

    // Roles (core.role): what the equipped relics add up to beyond casting, and the live state of
    // reactive relics and movement boons. Server side only, not saved.
    private RoleLoadout loadout = RoleLoadout.EMPTY;
    /** Level, XP, spent points and discoveries (depth pass, step 2). Saved. */
    private final com.jams.relicforge.stats.PlayerStats stats = new com.jams.relicforge.stats.PlayerStats();
    /** How the player's stats change their relics (core.stats.StatBook); set by StatService. Not saved. */
    private com.jams.relicforge.core.compose.RuleBook statBook = com.jams.relicforge.core.compose.RuleBook.EMPTY;
    /** What the worn artifacts lend the relics (relic affixes, set modifiers); set by ArtifactService. Not saved. */
    private com.jams.relicforge.core.compose.RuleBook artifactBook = com.jams.relicforge.core.compose.RuleBook.EMPTY;
    private boolean artifactsDirty = true;
    /** What the equipped relics' tenets lend (rf119: bonds, legacies, kept vows); set by TenetService. Not saved. */
    private com.jams.relicforge.core.compose.RuleBook tenetBook = com.jams.relicforge.core.compose.RuleBook.EMPTY;
    /** statBook plus artifactBook plus tenetBook. */
    private com.jams.relicforge.core.compose.RuleBook book = com.jams.relicforge.core.compose.RuleBook.EMPTY;
    /** Reactive and passive slots switched off from the radial menu (bit i for slot i). Saved. */
    private int mutedMask;
    private boolean rolesDirty = true;
    private final int[] reactiveCooldowns = new int[SLOTS];
    private boolean gliding, clinging;
    /** In True Flight (rf98), and for how many ticks (landing counts only after a moment's grace). */
    private boolean flying;
    private int flightTicks;
    private net.minecraft.world.phys.Vec3 clingNormal = net.minecraft.world.phys.Vec3.ZERO;
    private boolean wasSprinting;
    private int lastMovedTick;
    private double airPeak = Double.NaN;
    private double lastX, lastZ;

    // Sync bookkeeping (server side only, not saved).
    private boolean contentsDirty = true;
    private boolean stateDirty = true;

    public SpatialCore() {
        Arrays.fill(slots, ItemStack.EMPTY);
        Arrays.fill(trinkets, ItemStack.EMPTY);
    }

    public static Optional<SpatialCore> get(Player player) {
        return player.getCapability(CAPABILITY).resolve();
    }

    // --- slots ------------------------------------------------------------------------------

    public ItemStack getSlot(int i) {
        return slots[i];
    }

    public void setSlot(int i, ItemStack stack) {
        slots[i] = stack;
        genomes[i] = RelicNbt.fromStack(stack).orElse(null);
        profiles[i] = genomes[i] == null ? null : CastProfile.of(genomes[i], RelicContent.pool(), book());
        toggled[i] = false;
        if (channeling == i) channeling = -1;
        if (chargingSlot == i) chargingSlot = -1;
        reactiveCooldowns[i] = 0;
        mutedMask &= ~(1 << i); // a new relic in the slot starts on
        loadout = RoleLoadout.of(genomes, RelicContent.pool(), mutedMask, book());
        refreshResources();
        rolesDirty = true;
        contentsDirty = true;
        stateDirty = true;
    }

    @Nullable
    public RelicGenome genome(int i) {
        return genomes[i];
    }

    @Nullable
    public CastProfile profile(int i) {
        return profiles[i];
    }

    public int firstEmpty() {
        for (int i = 0; i < SLOTS; i++) if (slots[i].isEmpty()) return i;
        return -1;
    }

    // --- resources --------------------------------------------------------------------------

    public ResourcePool pool(ResourceKind kind) {
        return kind == ResourceKind.MANA ? mana : stamina;
    }

    public com.jams.relicforge.core.resource.ResourceStore resources() {
        return resources;
    }

    /** The pool keys of the data resources this core's relics use (one per relic for a per-relic resource). */
    public java.util.List<String> resourceKeys() {
        return resourceKeys;
    }

    /** Works out which data resources the relics in the core use; per-relic pools of relics long gone are let go. */
    private void refreshResources() {
        var pool = RelicContent.pool();
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        for (RelicGenome g : genomes) {
            if (g == null) continue;
            for (String id : com.jams.relicforge.core.resource.ResourceRules.uses(g, pool)) {
                var spec = pool.get(com.jams.relicforge.core.axis.AxisType.RESOURCE, id).map(com.jams.relicforge.core.axis.AxisEntry::resource).orElse(null);
                if (spec != null && !spec.isEmpty()) keys.add(com.jams.relicforge.core.resource.ResourceRules.key(id, spec, g.seed()));
            }
        }
        resourceKeys = java.util.List.copyOf(keys);
        resources.trim(k -> k.indexOf('#') >= 0 && !keys.contains(k), com.jams.relicforge.core.resource.ResourceRules.MAX_LOOSE_POOLS);
        resourcesDirty = true;
    }

    public boolean consumeResourcesDirty() {
        boolean d = resourcesDirty;
        resourcesDirty = false;
        return d;
    }

    public void markResourcesDirty() {
        resourcesDirty = true;
    }

    public static double max(Player player, ResourceKind kind) {
        return player.getAttributeValue(kind == ResourceKind.MANA ? ModAttributes.MAX_MANA.get() : ModAttributes.MAX_STAMINA.get());
    }

    public static double regen(Player player, ResourceKind kind) {
        return player.getAttributeValue(kind == ResourceKind.MANA ? ModAttributes.MANA_REGEN.get() : ModAttributes.STAMINA_REGEN.get());
    }

    public void refill(Player player) {
        mana.set(max(player, ResourceKind.MANA), max(player, ResourceKind.MANA));
        stamina.set(max(player, ResourceKind.STAMINA), max(player, ResourceKind.STAMINA));
        stateDirty = true;
    }

    // --- casting state ----------------------------------------------------------------------

    public int selected() { return selected; }

    public void setSelected(int slot) {
        if (slot >= 0 && slot < SLOTS && slot != selected) {
            selected = slot;
            stateDirty = true;
        }
    }

    public int cooldown(int i) { return cooldowns[i]; }

    public void setCooldown(int i, int ticks) {
        cooldowns[i] = Math.max(0, ticks);
        stateDirty = true;
    }

    /** Counts every cooldown down by one tick. */
    public void tickCooldowns() {
        for (int i = 0; i < SLOTS; i++) {
            if (reactiveCooldowns[i] > 0) reactiveCooldowns[i]--;
            if (secondaryCooldowns[i] > 0) secondaryCooldowns[i]--;
            if (cooldowns[i] > 0) {
                cooldowns[i]--;
                if (cooldowns[i] == 0) stateDirty = true;
            }
        }
    }

    public boolean isToggled(int i) { return toggled[i]; }

    public void setToggled(int i, boolean on) {
        toggled[i] = on;
        stateDirty = true;
    }

    public int toggledMask() {
        int mask = 0;
        for (int i = 0; i < SLOTS; i++) if (toggled[i]) mask |= 1 << i;
        return mask;
    }

    public int channeling() { return channeling; }

    public void setChanneling(int slot) {
        channeling = slot;
        stateDirty = true;
    }

    // --- roles ------------------------------------------------------------------------------

    /** Boons, reserves, riders and reactive slots of what's equipped. */
    public RoleLoadout loadout() { return loadout; }

    /** Rebuilds the loadout (after the axis pool reloads). */
    public void refreshLoadout() {
        for (int i = 0; i < SLOTS; i++) profiles[i] = genomes[i] == null ? null : CastProfile.of(genomes[i], RelicContent.pool(), book());
        loadout = RoleLoadout.of(genomes, RelicContent.pool(), mutedMask, book());
        refreshResources();
        rolesDirty = true;
    }

    /** True once after the equipped roles change: reserves and boon modifiers need reapplying. */
    public boolean consumeRolesDirty() {
        boolean d = rolesDirty;
        rolesDirty = false;
        return d;
    }

    public com.jams.relicforge.stats.PlayerStats stats() { return stats; }

    public com.jams.relicforge.core.compose.RuleBook statBook() { return statBook; }

    /** Everything that scales the relics from outside: the stat sheet and the worn artifacts. */
    public com.jams.relicforge.core.compose.RuleBook book() { return book; }

    /** New artifact rules for the relics: profiles and boons are worked out again. */
    public void setArtifactBook(com.jams.relicforge.core.compose.RuleBook book) {
        if (book.equals(artifactBook)) return;
        artifactBook = book;
        this.book = statBook.plus(artifactBook).plus(tenetBook);
        refreshLoadout();
        stateDirty = true;
    }

    // --- trinkets ---------------------------------------------------------------------------

    public ItemStack getTrinket(int i) {
        return trinkets[i];
    }

    public void setTrinket(int i, ItemStack stack) {
        trinkets[i] = stack;
        artifactsDirty = true;
        contentsDirty = true;
    }

    public java.util.List<ItemStack> trinkets() {
        return java.util.List.of(trinkets);
    }

    /** What each trinket slot takes: rings in the first two, then the amulet, then the charm. */
    public static com.jams.relicforge.core.artifact.ArtifactKind trinketKind(int i) {
        return switch (i) {
            case 0, 1 -> com.jams.relicforge.core.artifact.ArtifactKind.RING;
            case 2 -> com.jams.relicforge.core.artifact.ArtifactKind.AMULET;
            default -> com.jams.relicforge.core.artifact.ArtifactKind.CHARM;
        };
    }

    /**
     * Whether a stack can go in trinket slot {@code i}. rf292: the charm slot also takes a Department Head's name badge,
     * pinned on for show (it isn't an artifact, so it adds nothing).
     */
    public static boolean fitsTrinket(int i, ItemStack stack) {
        if (trinketKind(i) == com.jams.relicforge.core.artifact.ArtifactKind.CHARM && stack.getItem() instanceof com.jams.relicforge.item.BossKeepsakeItem) return true;
        return stack.getItem() instanceof com.jams.relicforge.artifact.ArtifactItem a && a.kind() == trinketKind(i)
                && com.jams.relicforge.artifact.ArtifactNbt.fromStack(stack).isPresent();
    }

    /** Equipment or trinkets changed: ArtifactService works the artifacts out again. */
    public void markArtifactsDirty() {
        artifactsDirty = true;
    }

    public boolean consumeArtifactsDirty() {
        boolean d = artifactsDirty;
        artifactsDirty = false;
        return d;
    }

    /** New stat scaling: every relic's profile and the boons are worked out again. */
    public void setStatBook(com.jams.relicforge.core.compose.RuleBook book) {
        if (book.equals(statBook)) return;
        statBook = book;
        this.book = statBook.plus(artifactBook).plus(tenetBook);
        refreshLoadout();
        stateDirty = true;
    }

    /** New tenet changes (rf119): every relic's profile and the boons are worked out again. */
    public void setTenetBook(com.jams.relicforge.core.compose.RuleBook book) {
        if (book.equals(tenetBook)) return;
        tenetBook = book;
        this.book = statBook.plus(artifactBook).plus(tenetBook);
        refreshLoadout();
        stateDirty = true;
    }

    public int mutedMask() { return mutedMask; }

    public boolean isMuted(int i) { return (mutedMask & (1 << i)) != 0; }

    /** Switches a reactive or passive slot off or back on. Cast relics can't be muted (returns false). */
    public boolean toggleMuted(int i) {
        RelicGenome g = genomes[i];
        if (g == null || !(g.isReactive() || g.isPassive())) return false;
        mutedMask ^= 1 << i;
        refreshLoadout();
        stateDirty = true;
        return true;
    }

    public int reactiveCooldown(int i) { return reactiveCooldowns[i]; }

    public void setReactiveCooldown(int i, int ticks) { reactiveCooldowns[i] = Math.max(0, ticks); }

    public boolean flying() { return flying; }

    public int flightTicks() { return flightTicks; }

    public void setFlying(boolean on) {
        flying = on;
        flightTicks = 0;
    }

    public void tickFlight() { flightTicks++; }

    public boolean gliding() { return gliding; }

    public void setGliding(boolean on) { gliding = on; }

    public boolean clinging() { return clinging; }

    /** The wall's outward normal while clinging (for the visuals). */
    public net.minecraft.world.phys.Vec3 clingNormal() { return clingNormal; }

    public void setClingNormal(net.minecraft.world.phys.Vec3 n) { clingNormal = n; }

    public void setClinging(boolean on) { clinging = on; }

    /** Whether the player started sprinting this tick (and remembers that they are). */
    public boolean sprintStarted(boolean sprinting) {
        boolean started = sprinting && !wasSprinting;
        wasSprinting = sprinting;
        return started;
    }

    /** Notes the player's position; returns the tick they last moved on the ground plane. */
    public int trackMovement(double x, double z, int tick) {
        if ((x - lastX) * (x - lastX) + (z - lastZ) * (z - lastZ) > 0.0025) lastMovedTick = tick;
        lastX = x;
        lastZ = z;
        return lastMovedTick;
    }

    public int lastMovedTick() { return lastMovedTick; }

    /**
     * Follows the player through the air: returns how far they came down from their highest point
     * on the tick they land, else 0. Gliding and double jumps don't hide a long drop from this.
     */
    public double landing(boolean onGround, boolean inFluid, double y) {
        if (inFluid) {
            airPeak = Double.NaN;
            return 0;
        }
        if (!onGround) {
            airPeak = Double.isNaN(airPeak) ? y : Math.max(airPeak, y);
            return 0;
        }
        double fell = Double.isNaN(airPeak) ? 0 : airPeak - y;
        airPeak = Double.NaN;
        return Math.max(0, fell);
    }

    // --- overcharge ------------------------------------------------------------------------

    public int chargingSlot() { return chargingSlot; }

    public long chargeStart() { return chargeStart; }

    public void startCharging(int slot, long gameTime) {
        chargingSlot = slot;
        chargeStart = gameTime;
    }

    public void stopCharging() {
        chargingSlot = -1;
    }

    // --- secondary activation -----------------------------------------------------------------

    public int secondaryCooldown(int i) { return secondaryCooldowns[i]; }

    public void setSecondaryCooldown(int i, int ticks) { secondaryCooldowns[i] = Math.max(0, ticks); }

    /** Secondary CONVERT: this relic's damage heals until {@code until}. */
    public void startConversion(long relicSeed, long until) {
        conversionSeed = relicSeed;
        conversionUntil = until;
    }

    public boolean conversionActive(long relicSeed, long gameTime) {
        return conversionSeed == relicSeed && gameTime < conversionUntil;
    }

    public void stopAllSustained() {
        Arrays.fill(toggled, false);
        channeling = -1;
        chargingSlot = -1;
        stateDirty = true;
    }

    // --- sync flags -------------------------------------------------------------------------

    public boolean consumeContentsDirty() {
        boolean d = contentsDirty;
        contentsDirty = false;
        return d;
    }

    public boolean consumeStateDirty() {
        boolean d = stateDirty;
        stateDirty = false;
        return d;
    }

    /** Selection, cooldowns, toggles or resources changed in a way the client should see now. */
    public void markStateDirty() {
        stateDirty = true;
    }

    public void markAllDirty() {
        contentsDirty = true;
        resourcesDirty = true;
        artifactsDirty = true;
        stateDirty = true;
    }

    /** Returns the current shard roll index and advances it. */
    public long nextShardRoll() {
        return shardRolls++;
    }

    // --- persistence ------------------------------------------------------------------------

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (int i = 0; i < SLOTS; i++) {
            if (slots[i].isEmpty()) continue;
            CompoundTag st = new CompoundTag();
            st.putByte("Slot", (byte) i);
            slots[i].save(st);
            list.add(st);
        }
        tag.put("Slots", list);
        tag.putDouble("Mana", mana.current());
        tag.putDouble("Stamina", stamina.current());
        CompoundTag res = new CompoundTag();
        resources.snapshot().forEach((k, v) -> {
            ListTag l = new ListTag();
            for (double d : v) l.add(net.minecraft.nbt.DoubleTag.valueOf(d));
            res.put(k, l);
        });
        tag.put("Resources", res);
        tag.putInt("Selected", selected);
        tag.putIntArray("Cooldowns", cooldowns.clone());
        tag.putLong("ShardRolls", shardRolls);
        tag.putInt("Muted", mutedMask);
        tag.put("Stats", stats.save());
        ListTag trinketList = new ListTag();
        for (int i = 0; i < TRINKETS; i++) {
            if (trinkets[i].isEmpty()) continue;
            CompoundTag st = new CompoundTag();
            st.putByte("Slot", (byte) i);
            trinkets[i].save(st);
            trinketList.add(st);
        }
        tag.put("Trinkets", trinketList);
        return tag;
    }

    public void load(CompoundTag tag) {
        for (int i = 0; i < SLOTS; i++) setSlot(i, ItemStack.EMPTY);
        ListTag list = tag.getList("Slots", Tag.TAG_COMPOUND);
        for (int k = 0; k < list.size(); k++) {
            CompoundTag st = list.getCompound(k);
            int i = st.getByte("Slot");
            if (i >= 0 && i < SLOTS) setSlot(i, ItemStack.of(st));
        }
        // Clamped against real maxima on the first tick.
        mana.set(tag.getDouble("Mana"), Double.MAX_VALUE);
        stamina.set(tag.getDouble("Stamina"), Double.MAX_VALUE);
        java.util.Map<String, double[]> saved = new java.util.LinkedHashMap<>();
        CompoundTag res = tag.getCompound("Resources");
        for (String k : res.getAllKeys()) {
            ListTag l = res.getList(k, Tag.TAG_DOUBLE);
            double[] v = new double[l.size()];
            for (int j = 0; j < v.length; j++) v[j] = l.getDouble(j);
            saved.put(k, v);
        }
        resources.restore(saved);
        selected = Math.max(0, Math.min(SLOTS - 1, tag.getInt("Selected")));
        int[] cd = tag.getIntArray("Cooldowns");
        for (int i = 0; i < SLOTS && i < cd.length; i++) cooldowns[i] = cd[i];
        shardRolls = tag.getLong("ShardRolls");
        mutedMask = tag.getInt("Muted");
        stats.load(tag.getCompound("Stats"));
        for (int i = 0; i < TRINKETS; i++) setTrinket(i, ItemStack.EMPTY);
        ListTag trinketList = tag.getList("Trinkets", Tag.TAG_COMPOUND);
        for (int k = 0; k < trinketList.size(); k++) {
            CompoundTag st = trinketList.getCompound(k);
            int i = st.getByte("Slot");
            if (i >= 0 && i < TRINKETS) setTrinket(i, ItemStack.of(st));
        }
        refreshLoadout();
        markAllDirty();
    }

    /**
     * Called when the player respawns or returns from the End: relics and selection carry over. Data resources come
     * back from the End as they were; after a {@code death} only those that keep do, the rest start over.
     */
    public void copyFrom(SpatialCore other, boolean death) {
        for (int i = 0; i < SLOTS; i++) setSlot(i, other.slots[i].copy());
        selected = other.selected;
        System.arraycopy(other.cooldowns, 0, cooldowns, 0, SLOTS);
        mana.set(other.mana.current(), Double.MAX_VALUE);
        stamina.set(other.stamina.current(), Double.MAX_VALUE);
        var pool = RelicContent.pool();
        resources.copyFrom(other.resources, k -> !death || pool.get(com.jams.relicforge.core.axis.AxisType.RESOURCE,
                com.jams.relicforge.core.resource.ResourceRules.idOf(k)).map(e -> e.resource().keep()).orElse(false));
        shardRolls = other.shardRolls;
        mutedMask = other.mutedMask;
        stats.copyFrom(other.stats);
        for (int i = 0; i < TRINKETS; i++) setTrinket(i, other.trinkets[i].copy());
        refreshLoadout();
        markAllDirty();
    }
}
