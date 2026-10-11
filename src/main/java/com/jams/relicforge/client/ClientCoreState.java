package com.jams.relicforge.client;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.cast.CastProfile;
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
 */
public final class ClientCoreState {
    private ClientCoreState() {}

    private static final ItemStack[] STACKS = new ItemStack[SpatialCore.SLOTS];
    private static final RelicGenome[] GENOMES = new RelicGenome[SpatialCore.SLOTS];
    private static final CastProfile[] PROFILES = new CastProfile[SpatialCore.SLOTS];
    private static final int[] COOLDOWNS = new int[SpatialCore.SLOTS];

    private static RoleLoadout loadout = RoleLoadout.EMPTY;
    /** The local player's stats as a rule book (core.stats.StatBook), so the radial menu shows scaled numbers. */
    private static com.jams.relicforge.core.compose.RuleBook statBook = com.jams.relicforge.core.compose.RuleBook.EMPTY;

    public static float mana;
    public static float stamina;
    public static int selected;
    public static int toggledMask;
    public static int channeling = -1;
    public static int mutedMask;

    static {
        Arrays.fill(STACKS, ItemStack.EMPTY);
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
            STACKS[i] = stacks.get(i);
            GENOMES[i] = RelicNbt.fromStack(STACKS[i]).orElse(null);
            PROFILES[i] = GENOMES[i] == null ? null : CastProfile.of(GENOMES[i], RelicContent.pool(), statBook);
        }
        for (int i = 0; i < SpatialCore.TRINKETS; i++) TRINKETS[i] = SpatialCore.SLOTS + i < stacks.size() ? stacks.get(SpatialCore.SLOTS + i) : ItemStack.EMPTY;
        loadout = RoleLoadout.of(GENOMES, RelicContent.pool(), mutedMask, statBook);
    }

    // --- artifacts (depth pass, step 3) --------------------------------------------------------

    private static final ItemStack[] TRINKETS = new ItemStack[SpatialCore.TRINKETS];
    private static com.jams.relicforge.artifact.ArtifactLoadout artifacts = com.jams.relicforge.artifact.ArtifactLoadout.EMPTY;

    static {
        Arrays.fill(TRINKETS, ItemStack.EMPTY);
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

    public static void applyState(float mana, float stamina, int selected, int[] cooldowns, int toggledMask, int channeling,
                                  int mutedMask) {
        if (mutedMask != ClientCoreState.mutedMask) {
            ClientCoreState.mutedMask = mutedMask;
            refreshLoadout();
        }
        ClientCoreState.mana = mana;
        ClientCoreState.stamina = stamina;
        ClientCoreState.selected = selected;
        System.arraycopy(cooldowns, 0, COOLDOWNS, 0, SpatialCore.SLOTS);
        ClientCoreState.toggledMask = toggledMask;
        ClientCoreState.channeling = channeling;
    }

    public static ItemStack stack(int i) { return STACKS[i]; }

    @Nullable
    public static RelicGenome genome(int i) { return GENOMES[i]; }

    @Nullable
    public static CastProfile profile(int i) { return PROFILES[i]; }

    /** Boons and reactive slots of the local player's core (movement boons and senses run on the client). */
    public static RoleLoadout loadout() { return loadout; }

    /** Works the boons out again (the axis pool changed). */
    public static void refreshLoadout() {
        for (int i = 0; i < SpatialCore.SLOTS; i++) {
            PROFILES[i] = GENOMES[i] == null ? null : CastProfile.of(GENOMES[i], RelicContent.pool(), statBook);
        }
        loadout = RoleLoadout.of(GENOMES, RelicContent.pool(), mutedMask, statBook);
    }

    /** Spends Stamina locally until the server's next update, so a quick second press can't spend it twice. */
    public static void spendStamina(double amount) {
        stamina = (float) Math.max(0, stamina - amount);
    }

    public static int cooldown(int i) { return COOLDOWNS[i]; }

    public static boolean isMuted(int i) { return (mutedMask & (1 << i)) != 0; }

    public static boolean isToggled(int i) { return (toggledMask & (1 << i)) != 0; }

    public static boolean anyEquipped() {
        for (ItemStack s : STACKS) if (!s.isEmpty()) return true;
        return false;
    }
}
