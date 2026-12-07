package com.jams.relicforge.core.rune.works;

/**
 * Every kind of module (Runeworks): a grand array that does one thing to whatever reaches it. A module is a
 * shape of frame blocks ({@link Shapes}) with its rune carved on one face, the keystone. Its id is the rune
 * type (core.rune.RuneTypes) that makes it.
 */
public enum ModuleKind {
    /** A disc of frame blocks, 3, 5 or 7 across, the keystone at its hub: coarse crushing (ore to grit). */
    CRUSH("crush", true, false),
    /** A trough of water walled and floored with frame blocks, the keystone on its outer wall: washing. */
    WASH("wash", true, false),
    /** A frame block with a mesh of trapdoors beside it over a drop: sifting by kind. */
    SIFT("sift", true, false),
    /** A chimney of frame blocks 3 to 6 tall round a flue, the keystone at its foot: heat, smelting, burning fuel into Mana. */
    KILN("kiln", true, false),
    /** A hollow of frame blocks: stores Mana, or one fluid. */
    CISTERN("cistern", false, true),
    /** A hollow Resonant box at least 3 by 3 by 3 inside, ringed with carved conduits: keeps its chunks loaded. */
    ANCHOR("anchor", false, false),
    /** A flat disc 3 or 5 across on a spindle, the keystone on top at its hub: fine grinding (washed grit to dust). */
    MILL("mill", true, false),
    /** A ram of frame blocks over a gap and a bed: compacting (nine nuggets to an ingot, nine ingots to a block). */
    PRESS("press", true, false),
    /** A frame block open above, an item frame on it showing the shape: casts molten metal and brews. */
    MOULD("mould", true, true),
    /** A ring of frame blocks round water or ice: freezing fluids solid (lava to obsidian, molten metal to ingots). */
    CHILL("chill", true, true),
    /** A column of frame blocks coiled with conduits, over heat: distilling brews to their heart. */
    STILL("still", false, true),
    /** A bowl of frame blocks over heat: purifying grit, melting metal, steeping reagents into brews. */
    CAULDRON("cauldron", true, true),
    /** An Inscription Table with frame blocks on three or four sides: rune work on gear (temper, recast, scour). */
    ETCHER("etcher", true, false),
    /** Four frame pillars round a block: condensing shards into relics, feeding relics to the relic framed on the block. */
    RELIQUARY("reliquary", true, false),
    /** A flat frame ring round a hole, carved on top: mines the column under the hole, layer by layer. */
    BORE("bore", true, false),
    /** A frame ring round a flat field, carved outside: harvests and replants crops, cane, melons and trees on it. */
    REAPER("reaper", true, false),
    /** A plinth ringed by 3 to 6 frame pillars, a relic framed on each: binds them into an Emblem (the Attunement minigame). */
    CONCORD("concord", false, false),
    /**
     * A Plenum Tap (Nether/End expansion step 1): a flat frame ring round a hatch in a Main's roof, carved on top. It
     * draws Mana from the Main's pressure, which every Tap on that Main shares.
     */
    TAP("tap", false, false),
    /**
     * A Tender (design automation/writ-language, "The Tender"): a column of two to four Tempered frame blocks open above,
     * carved low on a side. It takes no work in, only relic shards for its upkeep: its writ's quill picks up faults on the
     * writs in range (cracked or hot glyphs, weathering copper) and mends, cools or waxes them, for Mana and a shard's worth.
     */
    TENDER("tender", true, false),
    /**
     * A Ticker (Jams 2026-10-27): a lone frame block carved on any open face. It works nothing; its writ runs for the quill
     * alone, so a small machine can read a lever (Redstone), count, remember and ring redstone or the network's bells.
     */
    TICKER("ticker", false, false),
    /**
     * A Conservator (Vault dungeons step 2): a square plinth of frame blocks 3 or 5 across with an upright on each corner,
     * the keystone carved on it. It puts a Preservation Order over a box round it (core.rune.works.ConservatorRules):
     * the orders switched on its page keep blocks from being broken for good, placed, flooded, shoved or taken, keep
     * pearls out and creatures untrapped. Its carver and their side are never bound.
     */
    CONSERVATOR("conservator", false, false),
    /**
     * A Mana Governor (Create integration, layer 2): a flat disc of frame blocks 3 or 5 across with the keystone at its hub
     * and a frame axle behind it. A Create shaft set against the keystone becomes its Governor Shaft, and the Governor turns
     * Mana into rotation there (core.rune.works.GovernorRules). Nothing turns rotation back into Mana. Without Create it
     * forms but turns nothing.
     */
    GOVERNOR("governor", false, false),

    // --- Grand works (rf401, design automation/grand-runeworks-design.md): endgame works carved at Fabled awl rank and
    // up, woken by a big charge of Mana, with a core relic or item set in the keystone (core.rune.works.GrandRules).

    /** An upright frame round an opening, paired with another anywhere: a standing portal between them. */
    GATEHOUSE("gatehouse", true, true, 3),
    /**
     * A Resonant Gatehouse frame under a Lodestar (three rings of frame blocks round a core block): opens a tear onto any
     * place fixed with a Bearing, no frame needed there (rf403).
     */
    LODESTAR("lodestar", true, true, 4),
    /**
     * A floor ring of frame blocks round a carved plinth under a glass dome: sit on the plinth and your sight leaves
     * your body to fly over the land, fix bearings and sense what's underneath (rf404).
     */
    ORRERY("orrery", false, false, 3),
    /**
     * A well shaft dug down through a ley line, its keystone at the top, ringed far out by a closed loop of conduits and
     * tuned by relics framed on pillars round it: Mana for nothing, swelling at dusk and dawn (rf405).
     */
    WELLSPRING("wellspring", false, false, 3),
    /**
     * A cube shell round a Hegemon Kernel on a pedestal, a keystone in the middle of one face and conduits on the other
     * five: burns the Kernel's Blight for a lot of Mana while ice keeps its pressure down; let it reach the top and the
     * shell breaches and the Blight takes root round it (rf406).
     */
    REACTOR("reactor", true, false, 4),
    /**
     * A column of frame blocks 24 tall or more under a lightning rod, conduits climbing it and staked out to the ground
     * round it: catches lightning in a thunderstorm for Mana, and calls storms, clears the sky or turns the day (rf407).
     */
    SPIRE("spire", false, false, 3),
    /**
     * A spire of frame blocks with a ring of pylons out round it, joined by conduits: raises a dome over a base, with
     * the effects its page turns on (no hostile spawns, no Blight, no blast damage, no hiding mimics, no lightning) (rf408).
     */
    WARD("aegis", false, false, 3),
    /**
     * A clock tower round a pendulum shaft, gears carved on its walls: quickens time round it (crops and random ticks,
     * furnaces, brewing stands, Runeworks modules) by the rate and radius set on its page (rf409).
     */
    QUICKENING("quickening", false, false, 3),
    /**
     * A sealed cube vault of frame round stone, a seed (raw ore or gem) framed on its keystone: ore of that kind blooms
     * through the stone inside for Mana, faster fed an earth brew (rf410).
     */
    GARDEN("garden", false, true, 3),
    /**
     * A Deed Hall: a Resonant doorway frame, a Lattice Ingot framed on its keystone, opening onto its carver's estate in
     * the demesne dimension, grown a chunk at a time by Mana (rf412).
     */
    DEMESNE("demesne", false, false, 3),
    /**
     * A Reliquary Choir: a long frame floor with pillars (stalls) along its sides, a relic framed on each: their
     * passive boons and auras reach every ally round it as if worn, for an upkeep by rarity (rf413).
     */
    CHOIR("choir", false, false, 3),
    /**
     * A Breach Engine: a frame ring over an open shaft to the bottom of the world, a Department Head's badge (or a
     * Hegemon's model) framed on its keystone: it draws that place's materials up to its Outflows, and now and then
     * what lives there comes up with them (rf415).
     */
    BREACH("breach", true, false, 4),
    /**
     * An Apotheosis Engine: a tall Resonant crucible open to the sky, a Department Head's badge framed on its keystone
     * and a relic or artifact framed above it. Relics poured in through its Intakes are rendered into Essence by the
     * Kilns round its foot; with enough Essence and a colossal draw of Mana the framed piece rises one rank, for sure.
     * A Mythic rising needs a Halo of pylons round it (design fabled-mythic/apotheosis-engine).
     */
    APOTHEOSIS("apotheosis", true, false, 3),
    /**
     * A Witness Spire (Transcendent, core.rank.EmpyreanArray): a tall 3 by 3 column of frame blocks far out from an
     * Apotheosis Engine, standing for one of the four great houses by the trophy framed on its keystone. It banks Mana from
     * its keystone for the Engine's rite and takes that house's Tithe through its Intakes.
     */
    WITNESS("witness", true, false, 4);

    public final String id;
    /** Takes items in and gives items out (its intakes and outflows work). */
    public final boolean handlesItems;
    /** Takes fluids in or gives them out (along troughs). */
    public final boolean handlesFluids;
    /** The awl rank its keystone needs (3 Fabled, 4 Mythic); -1 for an ordinary module. */
    public final int grandRank;

    ModuleKind(String id, boolean handlesItems, boolean handlesFluids) {
        this(id, handlesItems, handlesFluids, -1);
    }

    ModuleKind(String id, boolean handlesItems, boolean handlesFluids, int grandRank) {
        this.id = id;
        this.handlesItems = handlesItems;
        this.handlesFluids = handlesFluids;
        this.grandRank = grandRank;
    }

    /** A grand work (rf401), not an ordinary module. */
    public boolean grand() {
        return grandRank >= 0;
    }

    /**
     * The ordinary modules: the ones whose building opens the Grand Works pages of the Smith's Guide (half of them).
     * The Plenum Tap isn't one: it can only be built on a Main, so it doesn't move the Grand Works bar or the writs. Nor
     * is the Tender, which only tends other modules' writs, nor the Ticker, which works nothing, nor the Conservator, which
     * keeps ground rather than working anything, nor the Governor, which only turns Create's shafts (and may not be there).
     */
    public static java.util.List<ModuleKind> ordinary() {
        java.util.List<ModuleKind> out = new java.util.ArrayList<>();
        for (ModuleKind k : values()) if (!k.grand() && k != TAP && k != TENDER && k != TICKER && k != CONSERVATOR && k != GOVERNOR) out.add(k);
        return out;
    }

    /**
     * P14b (Q24): the kinds that count toward opening the Grand Works pages: {@link #ordinary()} without the Concord,
     * which binds Emblems and works no items, so a player chasing the unlock isn't sent to build one for nothing.
     */
    public static java.util.List<ModuleKind> unlocking() {
        java.util.List<ModuleKind> out = ordinary();
        out.remove(CONCORD);
        return out;
    }

    public static ModuleKind byId(String id) {
        for (ModuleKind k : values()) if (k.id.equals(id)) return k;
        return null;
    }
}
