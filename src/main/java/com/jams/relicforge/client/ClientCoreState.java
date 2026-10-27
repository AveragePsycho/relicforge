package com.jams.relicforge.client;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.emblem.Seats;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;

/**
 * The client's copy of its own Spatial Core, filled by server packets. Uses only common
 * classes so packet handlers can reference it without breaking dedicated servers.
 *
 * <p>As on the server (SpatialCore, Emblems): {@link #slotStack} is what sits in a slot (a relic or an emblem); everything
 * else (stack, genome, profile, cooldown, mutes, toggles, the selection) is per seat ({@link Seats}).
 */
public final class ClientCoreState {
    private ClientCoreState() {}

    private static final ItemStack[] SLOT_STACKS = new ItemStack[SpatialCore.SLOTS];
    private static final com.jams.relicforge.item.EmblemNbt.Contents[] EMBLEMS = new com.jams.relicforge.item.EmblemNbt.Contents[SpatialCore.SLOTS];
    /** Per slot: the emblem member picked last here (the server keeps its own; this only guides what the menu shows). */
    private static final int[] LAST_MEMBER = new int[SpatialCore.SLOTS];
    private static final ItemStack[] STACKS = new ItemStack[SpatialCore.SEATS];
    private static final RelicGenome[] GENOMES = new RelicGenome[SpatialCore.SEATS];
    private static final CastProfile[] PROFILES = new CastProfile[SpatialCore.SEATS];
    private static final int[] COOLDOWNS = new int[SpatialCore.SEATS];
    /** The emblems' resonance (as SpatialCore's emblem book), so the numbers shown match. */
    private static com.jams.relicforge.core.compose.RuleBook emblemBook = com.jams.relicforge.core.compose.RuleBook.EMPTY;

    private static RoleLoadout loadout = RoleLoadout.EMPTY;
    /** The local player's stats as a rule book (core.stats.StatBook), so the radial menu shows scaled numbers. */
    private static com.jams.relicforge.core.compose.RuleBook statBook = com.jams.relicforge.core.compose.RuleBook.EMPTY;

    public static float mana;
    public static float stamina;
    public static int selected;
    public static long toggledMask;
    public static int channeling = -1;
    public static long mutedMask;
    /** rf494: seats set silent (CoreStatePacket). */
    public static long silentMask;
    /** Step 8: the seat a Wither's skull has charred (fight.Charring), or -1. */
    public static int charred = -1;

    static {
        Arrays.fill(STACKS, ItemStack.EMPTY);
        Arrays.fill(SLOT_STACKS, ItemStack.EMPTY);
    }

    // --- data resources (rf238) -----------------------------------------------------------------

    /** What the player holds of each data resource in use, by pool key: {amount, ticks locked}. */
    private static final java.util.Map<String, float[]> RESOURCES = new java.util.LinkedHashMap<>();

    public static void applyResources(List<com.jams.relicforge.network.ResourcesPacket.Entry> entries) {
        RESOURCES.clear();
        for (var e : entries) RESOURCES.put(e.key(), new float[] {e.value(), e.locked()});
    }

    /** Every data resource in use, by pool key (core.resource.ResourceRules#key). */
    public static java.util.Map<String, float[]> resources() {
        return java.util.Collections.unmodifiableMap(RESOURCES);
    }

    public static void applyContents(List<ItemStack> stacks) {
        for (int i = 0; i < SpatialCore.SLOTS; i++) {
            boolean same = ItemStack.matches(SLOT_STACKS[i], stacks.get(i));
            long[] before = seeds(i);
            SLOT_STACKS[i] = stacks.get(i);
            EMBLEMS[i] = com.jams.relicforge.item.EmblemNbt.fromStack(SLOT_STACKS[i]).orElse(null);
            List<ItemStack> members = EMBLEMS[i] != null ? EMBLEMS[i].members() : List.of(SLOT_STACKS[i]);
            for (int m = 0; m < Seats.MEMBERS; m++) {
                int seat = Seats.seat(i, m);
                STACKS[seat] = m < members.size() ? members.get(m) : ItemStack.EMPTY;
                GENOMES[seat] = RelicNbt.fromStack(STACKS[seat]).orElse(null);
                if (GENOMES[seat] == null) STACKS[seat] = ItemStack.EMPTY;
            }
            // A member's own state changing (an Arcana deck drawing, rf456) is the same emblem: keep its picked member.
            if (!same && !Arrays.equals(before, seeds(i))) LAST_MEMBER[i] = 0;
        }
        for (int i = 0; i < SpatialCore.TRINKETS; i++) TRINKETS[i] = SpatialCore.SLOTS + i < stacks.size() ? stacks.get(SpatialCore.SLOTS + i) : ItemStack.EMPTY;
        int k0 = SpatialCore.SLOTS + SpatialCore.TRINKETS;
        for (int i = 0; i < SpatialCore.KIT; i++) KIT[i] = k0 + i < stacks.size() ? stacks.get(k0 + i) : ItemStack.EMPTY;
        refreshLoadout();
    }

    /** The seeds of the relics seated in slot {@code slot} (0 for an empty seat). */
    private static long[] seeds(int slot) {
        long[] out = new long[Seats.MEMBERS];
        for (int m = 0; m < Seats.MEMBERS; m++) {
            RelicGenome g = GENOMES[Seats.seat(slot, m)];
            out[m] = g == null ? 0 : g.seed();
        }
        return out;
    }

    // --- artifacts (depth pass, step 3) --------------------------------------------------------

    private static final ItemStack[] TRINKETS = new ItemStack[SpatialCore.TRINKETS];
    /** The Kit's sundries (S4 A), for the Kit key's fan. */
    private static final ItemStack[] KIT = new ItemStack[SpatialCore.KIT];
    private static com.jams.relicforge.artifact.ArtifactLoadout artifacts = com.jams.relicforge.artifact.ArtifactLoadout.EMPTY;

    static {
        Arrays.fill(TRINKETS, ItemStack.EMPTY);
        Arrays.fill(KIT, ItemStack.EMPTY);
    }

    public static ItemStack kit(int i) {
        return i >= 0 && i < KIT.length ? KIT[i] : ItemStack.EMPTY;
    }

    public static List<ItemStack> trinkets() {
        return List.of(TRINKETS);
    }

    /** What the local player's artifacts add up to (set counts for tooltips); worked out by ClientInput. */
    public static com.jams.relicforge.artifact.ArtifactLoadout artifacts() {
        return artifacts;
    }

    public static void setArtifacts(com.jams.relicforge.artifact.ArtifactLoadout a) {
        artifacts = a;
    }

    /** New stats on the client (read off the synced attributes once a second): profiles are worked out again. */
    public static void setStatBook(com.jams.relicforge.core.compose.RuleBook book) {
        if (book.equals(statBook)) return;
        statBook = book;
        refreshLoadout();
    }

    public static void applyState(float mana, float stamina, int selected, int[] cooldowns, long toggledMask, int channeling,
                                  long mutedMask) {
        if (mutedMask != ClientCoreState.mutedMask) {
            ClientCoreState.mutedMask = mutedMask;
            refreshLoadout();
        }
        ClientCoreState.mana = mana;
        ClientCoreState.stamina = stamina;
        select(selected);
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            if (cooldowns[i] != COOLDOWNS[i]) com.jams.relicforge.client.juice.JuiceClient.cooldown(i, COOLDOWNS[i], cooldowns[i]); // rf442: ready pings
        }
        System.arraycopy(cooldowns, 0, COOLDOWNS, 0, SpatialCore.SEATS);
        ClientCoreState.toggledMask = toggledMask;
        ClientCoreState.channeling = channeling;
    }

    /** Picks {@code seat} on the client (the server confirms in its next state packet). */
    public static void select(int seat) {
        if (!Seats.valid(seat)) return;
        selected = seat;
        if (EMBLEMS[Seats.slot(seat)] != null) LAST_MEMBER[Seats.slot(seat)] = Seats.member(seat);
    }

    /** The relic in {@code seat}. */
    public static ItemStack stack(int seat) { return STACKS[seat]; }

    /** What sits in slot {@code slot}: a relic, an emblem or nothing. */
    public static ItemStack slotStack(int slot) { return SLOT_STACKS[slot]; }

    public static boolean isEmblem(int slot) { return EMBLEMS[slot] != null; }

    @Nullable
    public static com.jams.relicforge.item.EmblemNbt.Contents emblem(int slot) { return EMBLEMS[slot]; }

    /** How many relics slot {@code slot} holds (an emblem's members, or 0 or 1). */
    public static int members(int slot) {
        return EMBLEMS[slot] != null ? EMBLEMS[slot].members().size() : SLOT_STACKS[slot].isEmpty() ? 0 : 1;
    }

    /** The seat picking slot {@code slot} would pick: its relic, or its emblem's last-picked member. */
    public static int seatOf(int slot) {
        if (EMBLEMS[slot] == null) return Seats.first(slot);
        return Seats.seat(slot, Math.min(LAST_MEMBER[slot], Math.max(0, members(slot) - 1)));
    }

    /** The slot the selected relic sits in. */
    public static int selectedSlot() { return Seats.slot(selected); }

    @Nullable
    public static RelicGenome genome(int i) { return GENOMES[i]; }

    @Nullable
    public static CastProfile profile(int i) { return PROFILES[i]; }

    /** Boons and reactive slots of the local player's core (movement boons and senses run on the client). */
    public static RoleLoadout loadout() { return loadout; }

    /** Works the boons out again (the axis pool changed). */
    public static void refreshLoadout() {
        com.jams.relicforge.core.compose.RuleBook eb = com.jams.relicforge.core.compose.RuleBook.EMPTY;
        for (var e : EMBLEMS) {
            if (e != null) eb = eb.plus(com.jams.relicforge.core.emblem.EmblemRules.book(e.purpose(), e.perMember(), e.seeds(), RelicContent.purposes()));
        }
        emblemBook = eb;
        com.jams.relicforge.core.compose.RuleBook book = statBook.plus(emblemBook);
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            PROFILES[i] = GENOMES[i] == null ? null : CastProfile.of(GENOMES[i], RelicContent.pool(), book);
        }
        loadout = RoleLoadout.of(GENOMES, RelicContent.pool(), mutedMask, book);
    }

    /** Spends Stamina locally until the server's next update, so a quick second press can't spend it twice. */
    public static void spendStamina(double amount) {
        stamina = (float) Math.max(0, stamina - amount);
    }

    public static int cooldown(int i) { return COOLDOWNS[i]; }

    public static boolean isMuted(int seat) { return (mutedMask & Seats.bit(seat)) != 0; }

    public static boolean isSilent(int seat) { return (silentMask & Seats.bit(seat)) != 0; }

    public static boolean isToggled(int seat) { return (toggledMask & Seats.bit(seat)) != 0; }

    /** Whether any relic in slot {@code slot} is switched on or being channelled. */
    public static boolean slotActive(int slot) {
        return (toggledMask & Seats.slotMask(slot)) != 0 || (channeling >= 0 && Seats.slot(channeling) == slot);
    }

    public static boolean anyEquipped() {
        for (ItemStack s : SLOT_STACKS) if (!s.isEmpty()) return true;
        return false;
    }
}
