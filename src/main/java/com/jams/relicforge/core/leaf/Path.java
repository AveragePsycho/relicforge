package com.jams.relicforge.core.leaf;

import java.util.Locale;

/**
 * New Leaf (2026-10-26): the rule change a player's run is played under, chosen when they turn a fresh page of their
 * Ledger. Each trades power for style, never for strength over their friends; it lasts until the next page. Paths a
 * player has walked stay marked on their pages; every Path can be chosen.
 */
public enum Path {
    /** Plain new game+: nothing changed. */
    UNBOUND(0xFFB9A27A),
    /** No Mana pool: every relic casts from health; healing received doubled. */
    BLOODCASTER(0xFFB0303A),
    /** No armour: Resolve and Vitality become a ward that regrows out of combat. */
    BARE_SOUL(0xFFE6DCC2),
    /** Three core slots; each relic reads its caster level higher. */
    FEW_RELICS(0xFF7A5FD0),
    /** Mana folds into Stamina; martial arts take relic modifiers; ranged relics cost double. */
    IRON_HANDS(0xFF8A8F96),
    /** No weapons or tools; Metamorph forms always open. */
    FERAL(0xFF6E8A3A),
    /** Direct damage halved; tamed and conjured allies scale with you and carry your relics' effects. */
    WARDEN_OF_BEASTS(0xFF4E9A6A),
    /** Mobs drop shards, never relics; forging generous, Blueprints cheaper. */
    SMITH_BORN(0xFFD08A3A),
    /** Doses refill pools and buff casts; pools regenerate at half speed. */
    ALCHEMIST(0xFF3FB0A0),
    /** A Facsimile wearing your build stalks you; it learns the move you used most. */
    HUNTED(0xFF9A2A2A),
    /** You respawn in the Backrooms Lobby; Backrooms deeds pay double research; Staff Keys never break. */
    LOST(0xFFE0D070),
    /** Awake to the Blight at once; its creatures leave you alone until struck; villagers fear you. */
    BLIGHTBORN(0xFF7A3A8A),
    /** Every relic cast leaves an afterimage that casts it again from where you stood. */
    AFTERIMAGE(0xFF8AD0FF),
    /** Free in water, slow on land. */
    TIDEBOUND(0xFF2A6AB0),
    /** Strong against whatever you hit last, weak when crowded. */
    DUELIST(0xFFC8C8D8),
    /** No titles worn; every title's quirk shows at once. */
    HOLLOW(0xFF4A4A4A),
    /** Strong near home (your respawn point), weaker away from it. */
    HEARTHBOUND(0xFFC8743A),
    /** No made weapons; conjured weapons never fade and grow with kills. */
    PHANTOM_ARMS(0xFF9A8AD8),
    /** A third of your health; panes of glass each soak a whole blow and regrow; everything you deal lands harder. */
    GLASSWORK(0xFFA8D8E8),
    /** No fall hurts; you glide; strong in the air, weak on the ground. */
    SKYBORN(0xFF9CC8F0),
    /** Death leaves you rising where you fell, now and then; healing halved. */
    REVENANT(0xFF6A8A7A),
    /** Facsimiles and the Backrooms' creatures take you for staff until you strike one; the Blight hits you harder. */
    STAFF(0xFFB89A5A),
    /** A vow sworn each day at a Ledger board; kept vows stack power, a broken one costs a day. */
    OATHBOUND(0xFFD8C890),
    /** Ledger contracts pay double; with none taken, relics land weaker. */
    CONTRACTOR(0xFF8A9A6A),
    /** Bound to one crewmate: stronger together, weaker apart. */
    BONDED(0xFFD87A8A),
    /** Worn arrays fire as relics do, drawing Mana when their charge runs dry; two slots sit dark. */
    SCRIVENER(0xFF5A6AA8);

    /** The ink colour of this Path's tracery and its page's heading (0xAARRGGBB). */
    public final int ink;

    Path(int ink) {
        this.ink = ink;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The Path with this id, or null. */
    public static Path byId(String id) {
        if (id == null) return null;
        for (Path p : values()) if (p.id().equals(id)) return p;
        return null;
    }
}
