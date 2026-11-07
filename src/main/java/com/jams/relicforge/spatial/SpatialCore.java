package com.jams.relicforge.spatial;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.emblem.Seats;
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
 * <p>Emblems: a slot holds a relic or an emblem; every equipped relic has a <b>seat</b> ({@link Seats}). A plain relic
 * in slot s sits in seat s*6, an emblem's members in seats s*6 to s*6+5. Everything per relic (genome, profile,
 * cooldowns, toggles, mutes, the channel, the selection) is indexed by seat; {@link #getSlot}/{@link #setSlot} and
 * {@link #firstEmpty} talk about slots.
 *
 * Slot contents and resources are saved. Toggles and channels are not: they end on logout and death.
 */
public final class SpatialCore {
    public static final int SLOTS = Seats.SLOTS;
    /** Seats: one per relic an emblem could hold in every slot (Emblems). */
    public static final int SEATS = Seats.SEATS;
    /** Bumped when the saved per-relic arrays went from slots to seats (Emblems). */
    private static final int SEAT_FORMAT = 1;
    /** Trinket slots (depth pass, step 3): two rings, an amulet, a charm. */
    public static final int TRINKETS = 4;
    /** The Kit (sundries, S4 A): three sundries used from the Kit key's fan without swapping hands. */
    public static final int KIT = 3;
    public static final Capability<SpatialCore> CAPABILITY = CapabilityManager.get(new CapabilityToken<>() {});

    private final ItemStack[] slots = new ItemStack[SLOTS];
    private final ItemStack[] trinkets = new ItemStack[TRINKETS];
    private final ItemStack[] kit = new ItemStack[KIT];
    /** The relic in each seat: a plain relic's own stack, or a copy of an emblem member's. */
    private final ItemStack[] seatStacks = new ItemStack[SEATS];
    private final RelicGenome[] genomes = new RelicGenome[SEATS];
    private final CastProfile[] profiles = new CastProfile[SEATS];
    /** Per slot: what its emblem holds, or null for a relic or nothing. */
    private final com.jams.relicforge.item.EmblemNbt.Contents[] emblems = new com.jams.relicforge.item.EmblemNbt.Contents[SLOTS];
    /** Per slot: the emblem member picked last (Q8: picking the emblem picks it again). Saved. */
    private final int[] lastMember = new int[SLOTS];
    /** Resonance of every emblem in the core, scoped to each emblem's own members. */
    private com.jams.relicforge.core.compose.RuleBook emblemBook = com.jams.relicforge.core.compose.RuleBook.EMPTY;

    private final ResourcePool mana = new ResourcePool(com.jams.relicforge.core.stats.StatRules.BASE_MAX_MANA);
    private final ResourcePool stamina = new ResourcePool(com.jams.relicforge.core.stats.StatRules.BASE_MAX_STAMINA);
    /** Resources written as data (rf238, core.resource): rage, heat, souls, charges. Saved; kept through death only if they keep. */
    private final com.jams.relicforge.core.resource.ResourceStore resources = new com.jams.relicforge.core.resource.ResourceStore();
    /** The pool keys of the data resources the relics in the core use, worked out with the loadout. Not saved. */
    private java.util.List<String> resourceKeys = java.util.List.of();
    private boolean resourcesDirty = true;
    private int selected;
    private final int[] cooldowns = new int[SEATS];
    private final boolean[] toggled = new boolean[SEATS];
    private int channeling = -1;
    /** rf472: ticks each seat's channel or toggle has been held, for the lockout after (CooldownRules.held). */
    private final int[] heldTicks = new int[SEATS];
    /** How many shard fusions this player has done; one input to each fusion's seed. Saved. */
    private long shardRolls;

    // Transient casting state (server side only, not saved).
    private int chargingSlot = -1;
    private long chargeStart;
    private final int[] secondaryCooldowns = new int[SEATS];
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
    /** statBook plus artifactBook plus tenetBook plus emblemBook. */
    private com.jams.relicforge.core.compose.RuleBook book = com.jams.relicforge.core.compose.RuleBook.EMPTY;
    /** Reactive and passive seats switched off from the radial menu (bit i for seat i). Saved. */
    private long mutedMask;
    /** rf494: reactive and passive seats set silent from the radial menu: they work, with no sound (artifact.Muffle). Saved. */
    private long silentMask;
    private boolean rolesDirty = true;
    private final int[] reactiveCooldowns = new int[SEATS];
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
        com.jams.relicforge.artifact.Muffle.watch(this); // rf494: its silent relics' cues go out muted
        Arrays.fill(slots, ItemStack.EMPTY);
        Arrays.fill(seatStacks, ItemStack.EMPTY);
        Arrays.fill(trinkets, ItemStack.EMPTY);
        Arrays.fill(kit, ItemStack.EMPTY);
    }

    public static Optional<SpatialCore> get(Player player) {
        return player.getCapability(CAPABILITY).resolve();
    }

    // --- slots ------------------------------------------------------------------------------

    public ItemStack getSlot(int i) {
        return slots[i];
    }

    /** Puts a relic, an emblem or nothing in slot {@code i}; every seat of the slot starts over. */
    public void setSlot(int i, ItemStack stack) {
        slots[i] = stack;
        emblems[i] = com.jams.relicforge.item.EmblemNbt.fromStack(stack).orElse(null);
        java.util.List<ItemStack> members = emblems[i] != null ? emblems[i].members() : java.util.List.of(stack);
        for (int m = 0; m < Seats.MEMBERS; m++) {
            int seat = Seats.seat(i, m);
            seatStacks[seat] = m < members.size() ? members.get(m) : ItemStack.EMPTY;
            genomes[seat] = RelicNbt.fromStack(seatStacks[seat]).orElse(null);
            if (genomes[seat] == null) seatStacks[seat] = ItemStack.EMPTY;
            toggled[seat] = false;
            if (channeling == seat) channeling = -1;
            if (chargingSlot == seat) chargingSlot = -1;
            reactiveCooldowns[seat] = 0;
        }
        mutedMask &= ~Seats.slotMask(i); // a new relic in the slot starts as its stack says (rf494: on, muted or off)
        silentMask &= ~Seats.slotMask(i);
        for (int m = 0; m < Seats.MEMBERS; m++) {
            int seat = Seats.seat(i, m);
            if (genomes[seat] == null || !(genomes[seat].isReactive() || genomes[seat].isPassive())) continue;
            switch (com.jams.relicforge.artifact.PropertyMode.of(seatStacks[seat])) {
                case SILENT -> silentMask |= Seats.bit(seat);
                case OFF -> mutedMask |= Seats.bit(seat);
                default -> { }
            }
        }
        lastMember[i] = 0;
        if (Seats.slot(selected) == i) selected = Seats.first(i);
        refreshEmblemBook();
        for (int m = 0; m < Seats.MEMBERS; m++) {
            int seat = Seats.seat(i, m);
            profiles[seat] = profileOf(seat);
        }
        loadout = RoleLoadout.of(genomes, RelicContent.pool(), mutedMask | leafMask(), book());
        refreshResources();
        rolesDirty = true;
        contentsDirty = true;
        stateDirty = true;
    }

    /** A seat's cast profile as its relic's genome makes it, tuned by its fittings (relic forging rework, R11 A). */
    @Nullable
    private CastProfile profileOf(int seat) {
        if (genomes[seat] == null) return null;
        CastProfile p = CastProfile.of(genomes[seat], RelicContent.pool(), book());
        return com.jams.relicforge.core.workshop.RelicFittings.apply(p, com.jams.relicforge.item.RelicFittingNbt.read(seatStacks[seat]));
    }

    /** The relic in {@code seat}, or null. */
    @Nullable
    public RelicGenome genome(int seat) {
        return genomes[seat];
    }

    @Nullable
    public CastProfile profile(int seat) {
        CastProfile p = com.jams.relicforge.core.leaf.PathRules.cast(profiles[seat], stats.leaf().path(), leafWet);
        // The Ascendancy's cost rules (server side, set each tick by leaf.ascend.AscendHooks).
        if (genomes[seat] != null) {
            double by = com.jams.relicforge.cast.martial.Martial.is(genomes[seat]) ? ascendCost * ascendArtCost : ascendCost;
            if (p != null && p.range() > com.jams.relicforge.core.leaf.PathRules.IRON_REACH) by *= ascendRangedCost;
            p = com.jams.relicforge.core.leaf.PathRules.costing(p, by);
        }
        if (marginKeys.isEmpty() || genomes[seat] == null) return p;
        String element = genomes[seat].elements().isEmpty() ? "" : genomes[seat].elements().get(0);
        return com.jams.relicforge.core.leaf.margin.MarginRules.cast(p, marginKeys, !element.isEmpty() && element.equals(marginLastElement),
                marginTongue != null && !element.equals(marginTongue), marginFalling);
    }

    /** The Margin's Falling Well: Mana is draining, and Mana casts are free (set by leaf.margin.MarginKeys). */
    private boolean marginFalling;

    public void marginFalling(boolean falling) {
        if (falling != marginFalling) stateDirty = true;
        marginFalling = falling;
    }

    public boolean marginFalling() {
        return marginFalling;
    }

    /** The Margin: the element cast last, and the one cast most (Many Ribbons, Single Tongue; set by MarginLive). */
    private String marginLastElement, marginTongue;

    public void marginElements(String last, String most) {
        marginLastElement = last;
        marginTongue = most;
    }

    /** New Leaf, the Margin: the Rubrics and Seals lit now (set by leaf.margin.MarginLive, not saved). */
    private java.util.Set<String> marginKeys = java.util.Set.of();

    public java.util.Set<String> marginKeys() {
        return marginKeys;
    }

    public void marginKeys(java.util.Set<String> keys) {
        marginKeys = java.util.Set.copyOf(keys);
        stateDirty = true;
    }

    /** New Leaf, Tidebound: whether the bearer is in water now (set each tick, not saved). */
    private boolean leafWet;
    /** The Ascendancy's cast cost multipliers: every relic, and martial arts on top. */
    private double ascendCost = 1, ascendArtCost = 1, ascendRangedCost = 1;

    public void ascendCost(double all, double arts, double ranged) {
        ascendCost = all;
        ascendArtCost = arts;
        ascendRangedCost = ranged;
    }

    public void leafWet(boolean wet) {
        leafWet = wet;
    }

    /** The relic stack in {@code seat} (an emblem member's is a copy: it's time-locked, so never write to it). */
    public ItemStack seatStack(int seat) {
        return seatStacks[seat];
    }

    /** Whether slot {@code slot} holds an emblem. */
    public boolean isEmblem(int slot) {
        return emblems[slot] != null;
    }

    /** What the emblem in {@code slot} holds, or null. */
    @Nullable
    public com.jams.relicforge.item.EmblemNbt.Contents emblem(int slot) {
        return emblems[slot];
    }

    /** Whether {@code seat}'s relic is bound in an emblem: time-locked, so it never levels, tallies or changes. */
    public boolean timeLocked(int seat) {
        return emblems[Seats.slot(seat)] != null;
    }

    /** The seat picking slot {@code slot} picks: a relic's own, or its emblem's last-picked member. */
    public int seatOf(int slot) {
        if (emblems[slot] == null) return Seats.first(slot);
        int m = Math.min(lastMember[slot], Math.max(0, emblems[slot].members().size() - 1));
        return Seats.seat(slot, m);
    }

    /** Seats that hold a relic, in order. */
    public java.util.List<Integer> seats() {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int i = 0; i < SEATS; i++) if (genomes[i] != null) out.add(i);
        return out;
    }

    /**
     * The seat beside {@code seat} ({@code dir} -1 before, +1 after): the next member in its emblem, else the nearest end
     * of the slot beside it (a plain relic's, or an empty slot's, first seat). With {@code wrap}, slot 10 sits beside
     * slot 1; without, -1 past either end. A core with no emblems has the slot-beside-slot neighbours it always had.
     */
    public int neighbour(int seat, int dir, boolean wrap) {
        int slot = Seats.slot(seat), m = Seats.member(seat);
        if (emblems[slot] != null) {
            int n = m + dir;
            if (n >= 0 && n < emblems[slot].members().size()) return Seats.seat(slot, n);
        }
        int ns = slot + dir;
        if (wrap) ns = Math.floorMod(ns, SLOTS);
        else if (ns < 0 || ns >= SLOTS) return -1;
        if (emblems[ns] != null && dir < 0) return Seats.seat(ns, Math.max(0, emblems[ns].members().size() - 1));
        return Seats.first(ns);
    }

    private void refreshEmblemBook() {
        com.jams.relicforge.core.compose.RuleBook b = com.jams.relicforge.core.compose.RuleBook.EMPTY;
        for (var e : emblems) {
            if (e != null) b = b.plus(com.jams.relicforge.core.emblem.EmblemRules.book(e.purpose(), e.perMember(), e.seeds(), RelicContent.purposes()));
        }
        emblemBook = b;
        book = statBook.plus(artifactBook).plus(tenetBook).plus(emblemBook);
    }

    /** What a core slot takes: a relic, or an emblem (Emblems). */
    public static boolean fitsSlot(ItemStack stack) {
        return (stack.getItem() instanceof com.jams.relicforge.item.RelicItem && RelicNbt.fromStack(stack).isPresent())
                || (stack.getItem() instanceof com.jams.relicforge.item.EmblemItem && com.jams.relicforge.item.EmblemNbt.isEmblem(stack));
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

    /** Picks the relic in {@code seat} (any seat of an empty slot picks the slot). */
    public void setSelected(int seat) {
        if (!Seats.valid(seat)) return;
        if (genomes[seat] == null) seat = Seats.first(Seats.slot(seat));
        if (emblems[Seats.slot(seat)] != null) lastMember[Seats.slot(seat)] = Seats.member(seat);
        if (seat != selected) {
            selected = seat;
            stateDirty = true;
        }
    }

    /** The slot the selected relic is in. */
    public int selectedSlot() { return Seats.slot(selected); }

    public int cooldown(int i) { return cooldowns[i]; }

    public void setCooldown(int i, int ticks) {
        cooldowns[i] = Math.max(0, ticks);
        stateDirty = true;
    }

    /** Counts every cooldown down by one tick. */
    public void tickCooldowns() {
        for (int i = 0; i < SEATS; i++) {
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
        if (on && !toggled[i]) heldTicks[i] = 0;
        toggled[i] = on;
        stateDirty = true;
    }

    /** rf472: how long seat {@code i}'s channel or toggle has been held (counted by CastingService.tick). */
    public int heldTicks(int i) { return heldTicks[i]; }

    public void tickHeld(int i) {
        if (heldTicks[i] < Integer.MAX_VALUE) heldTicks[i]++;
    }

    public long toggledMask() {
        long mask = 0;
        for (int i = 0; i < SEATS; i++) if (toggled[i]) mask |= Seats.bit(i);
        return mask;
    }

    public int channeling() { return channeling; }

    public void setChanneling(int slot) {
        if (slot >= 0 && slot != channeling) heldTicks[slot] = 0;
        channeling = slot;
        stateDirty = true;
    }

    // --- roles ------------------------------------------------------------------------------

    /** Boons, reserves, riders and reactive slots of what's equipped. */
    public RoleLoadout loadout() { return loadout; }

    /** Rebuilds the loadout (after the axis pool reloads). */
    public void refreshLoadout() {
        refreshEmblemBook();
        for (int i = 0; i < SEATS; i++) profiles[i] = profileOf(i);
        loadout = RoleLoadout.of(genomes, RelicContent.pool(), mutedMask | leafMask(), book());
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
        this.book = statBook.plus(artifactBook).plus(tenetBook).plus(emblemBook);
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

    public ItemStack getKit(int i) {
        return kit[i];
    }

    public void setKit(int i, ItemStack stack) {
        kit[i] = stack;
        contentsDirty = true;
    }

    /** A Kit stack changed in place (a use spent, one back): the client's copy is sent again. */
    public void kitChanged() {
        contentsDirty = true;
    }

    /** Only sundries go in the Kit. */
    public static boolean fitsKit(ItemStack stack) {
        return stack.getItem() instanceof com.jams.relicforge.sundry.SundryItem;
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
        this.book = statBook.plus(artifactBook).plus(tenetBook).plus(emblemBook);
        refreshLoadout();
        stateDirty = true;
    }

    /** New tenet changes (rf119): every relic's profile and the boons are worked out again. */
    public void setTenetBook(com.jams.relicforge.core.compose.RuleBook book) {
        if (book.equals(tenetBook)) return;
        tenetBook = book;
        this.book = statBook.plus(artifactBook).plus(tenetBook).plus(emblemBook);
        refreshLoadout();
        stateDirty = true;
    }

    public long mutedMask() { return mutedMask; }

    public boolean isMuted(int seat) { return ((mutedMask | leafMask()) & Seats.bit(seat)) != 0; }

    /** New Leaf, Few Relics: only the first three slots hold relics; the rest sit dark. */
    public static final int FEW_SLOTS = 3;

    /** The seats a New Leaf Path keeps dark (Few Relics: every seat past the first three slots). */
    public long leafMask() {
        long m = 0;
        // The Margin's Hollow Core: no Emblems; an emblem's seats sit dark.
        if (marginKeys.contains("hollow_core")) for (int s = 0; s < SLOTS; s++) if (emblems[s] != null) m |= Seats.slotMask(s);
        // Scrivener: the last slots sit dark (the worn arrays are the relics).
        if (stats.leaf().walks(com.jams.relicforge.core.leaf.Path.SCRIVENER))
            for (int s = SLOTS - com.jams.relicforge.core.leaf.PathRules.SCRIV_DARK; s < SLOTS; s++) m |= Seats.slotMask(s);
        if (!stats.leaf().walks(com.jams.relicforge.core.leaf.Path.FEW_RELICS)) return m;
        // The Ascendancy's Fourth Hand: the fourth slot stays lit while it holds only Common relics.
        boolean fourth = stats.leaf().ascend().has("fourth_hand") && commonsOnly(FEW_SLOTS);
        for (int s = fourth ? FEW_SLOTS + 1 : FEW_SLOTS; s < SLOTS; s++) m |= Seats.slotMask(s);
        return m;
    }

    /** Whether every relic in slot {@code slot} is Common (and there is at least one). */
    private boolean commonsOnly(int slot) {
        boolean any = false;
        for (int m = 0; m < Seats.MEMBERS; m++) {
            RelicGenome g = genomes[Seats.seat(slot, m)];
            if (g == null) continue;
            if (g.rarity() != com.jams.relicforge.core.relic.Rarity.COMMON) return false;
            any = true;
        }
        return any;
    }

    /** Whether the seat sits dark under the Path walked (no cast, no boon, no reactive). */
    public boolean leafDark(int seat) {
        return (leafMask() & Seats.bit(seat)) != 0;
    }

    public long silentMask() { return silentMask; }

    public boolean isSilent(int seat) { return (silentMask & Seats.bit(seat)) != 0; }

    /** Whether a relic with this seed sits in a silent seat (rf494). */
    public boolean silentSeed(long seed) {
        if (silentMask == 0) return false;
        for (int i = 0; i < SEATS; i++) if (genomes[i] != null && genomes[i].seed() == seed && isSilent(i)) return true;
        return false;
    }

    /**
     * rf494 (Jams): a reactive or passive seat steps on, muted (works with no sound), off, and on again; the relic's
     * stack remembers it. Cast relics can't be (returns false).
     */
    public boolean cycleQuiet(int i) {
        RelicGenome g = genomes[i];
        if (g == null || !(g.isReactive() || g.isPassive())) return false;
        long bit = Seats.bit(i);
        com.jams.relicforge.artifact.PropertyMode next;
        if (isMuted(i)) {
            toggleMuted(i); // off -> on
            next = com.jams.relicforge.artifact.PropertyMode.ON;
        } else if (!isSilent(i)) {
            silentMask |= bit; // on -> muted
            stateDirty = true;
            next = com.jams.relicforge.artifact.PropertyMode.SILENT;
        } else {
            silentMask &= ~bit; // muted -> off
            toggleMuted(i);
            next = com.jams.relicforge.artifact.PropertyMode.OFF;
        }
        // The relic keeps its setting when it's taken out (an emblem's members live in the emblem and don't).
        if (!seatStacks[i].isEmpty()) com.jams.relicforge.artifact.PropertyMode.set(seatStacks[i], next);
        contentsDirty = true;
        return true;
    }

    /** Switches a reactive or passive slot off or back on. Cast relics can't be muted (returns false). */
    public boolean toggleMuted(int i) {
        RelicGenome g = genomes[i];
        if (g == null || !(g.isReactive() || g.isPassive())) return false;
        mutedMask ^= Seats.bit(i);
        refreshLoadout();
        stateDirty = true;
        return true;
    }

    public int reactiveCooldown(int i) { return reactiveCooldowns[i]; }

    public void setReactiveCooldown(int i, int ticks) { reactiveCooldowns[i] = Math.max(0, ticks); }

    /** The other reactive members of {@code seat}'s emblem, which share its reactive cooldown (none outside an emblem). */
    public java.util.List<Integer> reactiveSiblings(int seat) {
        long reactive = 0;
        for (int i = 0; i < SEATS; i++) if (genomes[i] != null && genomes[i].isReactive()) reactive |= Seats.bit(i);
        return com.jams.relicforge.core.emblem.EmblemRules.reactiveSiblings(seat, timeLocked(seat), reactive);
    }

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

    /**
     * A relic stack in the core changed in place (an Arcana deck drew, rf456): send the contents again. An emblem
     * member's stack is a copy, so it goes back into the emblem first, or the client would still see the old one.
     */
    public void markContentsDirty() {
        keepMemberState();
        contentsDirty = true;
    }

    /** Selection, cooldowns, toggles or resources changed in a way the client should see now. */
    public void markStateDirty() {
        stateDirty = true;
    }

    public void markAllDirty() {
        keepMemberState();
        contentsDirty = true;
        resourcesDirty = true;
        artifactsDirty = true;
        stateDirty = true;
    }

    /**
     * Writes each emblem's member stacks back into the emblem item. A bound relic never levels or changes (time-locked),
     * but what its rite keeps on the item while in use (an ossuary's remains, a fold's rooms, set from its panel) still
     * has to last; those writers call {@link #markAllDirty}, which lands here.
     */
    private void keepMemberState() {
        for (int i = 0; i < SLOTS; i++) {
            if (emblems[i] == null || slots[i].getTag() == null) continue;
            net.minecraft.nbt.CompoundTag root = slots[i].getTag().getCompound(com.jams.relicforge.item.EmblemNbt.ROOT);
            ListTag list = new ListTag();
            for (int m = 0; m < emblems[i].members().size(); m++) list.add(seatStacks[Seats.seat(i, m)].save(new CompoundTag()));
            root.put("Members", list);
        }
    }

    /** Returns the current shard roll index and advances it. */
    public long nextShardRoll() {
        return shardRolls++;
    }

    // --- persistence ------------------------------------------------------------------------

    public CompoundTag save() {
        keepMemberState();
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
        tag.putInt("SeatFormat", SEAT_FORMAT);
        tag.putInt("Selected", selected);
        tag.putIntArray("Cooldowns", cooldowns.clone());
        tag.putIntArray("LastMember", lastMember.clone());
        tag.putLong("ShardRolls", shardRolls);
        tag.putLong("MutedSeats", mutedMask);
        tag.putLong("SilentSeats", silentMask);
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
        ListTag kitList = new ListTag();
        for (int i = 0; i < KIT; i++) {
            if (kit[i].isEmpty()) continue;
            CompoundTag st = new CompoundTag();
            st.putByte("Slot", (byte) i);
            kit[i].save(st);
            kitList.add(st);
        }
        tag.put("Kit", kitList);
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
        // Saves from before emblems kept these per slot: each moves onto its slot's first seat.
        boolean seats = tag.getInt("SeatFormat") >= SEAT_FORMAT;
        int sel = tag.getInt("Selected");
        selected = seats ? Math.max(0, Math.min(SEATS - 1, sel)) : Seats.first(Math.max(0, Math.min(SLOTS - 1, sel)));
        int[] cd = tag.getIntArray("Cooldowns");
        for (int i = 0; i < cd.length; i++) {
            int seat = seats ? i : Seats.first(i);
            if (Seats.valid(seat)) cooldowns[seat] = cd[i];
        }
        int[] lm = tag.getIntArray("LastMember");
        for (int i = 0; i < SLOTS && i < lm.length; i++) lastMember[i] = Math.max(0, Math.min(Seats.MEMBERS - 1, lm[i]));
        shardRolls = tag.getLong("ShardRolls");
        mutedMask = seats ? tag.getLong("MutedSeats") : Seats.fromSlotMask(tag.getInt("Muted"));
        silentMask = tag.getLong("SilentSeats");
        stats.load(tag.getCompound("Stats"));
        for (int i = 0; i < TRINKETS; i++) setTrinket(i, ItemStack.EMPTY);
        ListTag trinketList = tag.getList("Trinkets", Tag.TAG_COMPOUND);
        for (int k = 0; k < trinketList.size(); k++) {
            CompoundTag st = trinketList.getCompound(k);
            int i = st.getByte("Slot");
            if (i >= 0 && i < TRINKETS) setTrinket(i, ItemStack.of(st));
        }
        for (int i = 0; i < KIT; i++) setKit(i, ItemStack.EMPTY);
        ListTag kitList = tag.getList("Kit", Tag.TAG_COMPOUND);
        for (int k = 0; k < kitList.size(); k++) {
            CompoundTag st = kitList.getCompound(k);
            int i = st.getByte("Slot");
            if (i >= 0 && i < KIT) setKit(i, ItemStack.of(st));
        }
        refreshLoadout();
        markAllDirty();
    }

    /**
     * Called when the player respawns or returns from the End: relics and selection carry over. Data resources come
     * back from the End as they were; after a {@code death} only those that keep do, the rest start over.
     */
    public void copyFrom(SpatialCore other, boolean death) {
        other.keepMemberState();
        for (int i = 0; i < SLOTS; i++) setSlot(i, other.slots[i].copy());
        selected = other.selected;
        System.arraycopy(other.lastMember, 0, lastMember, 0, SLOTS);
        System.arraycopy(other.cooldowns, 0, cooldowns, 0, SEATS);
        mana.set(other.mana.current(), Double.MAX_VALUE);
        stamina.set(other.stamina.current(), Double.MAX_VALUE);
        var pool = RelicContent.pool();
        resources.copyFrom(other.resources, k -> !death || pool.get(com.jams.relicforge.core.axis.AxisType.RESOURCE,
                com.jams.relicforge.core.resource.ResourceRules.idOf(k)).map(e -> e.resource().keep()).orElse(false));
        shardRolls = other.shardRolls;
        mutedMask = other.mutedMask;
        silentMask = other.silentMask;
        stats.copyFrom(other.stats);
        for (int i = 0; i < TRINKETS; i++) setTrinket(i, other.trinkets[i].copy());
        for (int i = 0; i < KIT; i++) setKit(i, other.kit[i].copy());
        refreshLoadout();
        markAllDirty();
    }
}
