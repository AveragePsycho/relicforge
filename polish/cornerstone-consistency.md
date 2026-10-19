# Cornerstone rites: consistency pass (2026-10-19, after rf443-rf461)

The eighteen cornerstones were built in parallel (rf443-rf460) and drifted. This is the side-by-side, what was fixed in
this pass, and what is left for Jams. Grove, Arcana and Puppetry internals were not reviewed deeply (other reviewers);
they are in the table from a lighter read. Nothing here is playtested.

## The matrix

Legend: **ok** follows the shared pattern; **fixed** was off and is fixed in this pass; **note** differs, left as is
(see "Left for Jams"); **n/a** has nothing of that kind.

### 1. Presses

| Rite | Multi-action presses | Handler reads | Free (before silence/cooldown) | Pure reachability test |
|---|---|---|---|---|
| Mimicry | `MimicryRite.actions` (copy / next) | `PressBindings.taken` | none | **fixed** (new `CornerstoneBindingsTest`) |
| Puppetry | `PuppetryRite.actions` | `taken` | none | **fixed** (new test) |
| Nullspace | `NullspaceRite.actions` (point on sneak) | CastingService routes `POINT_ACTION` | point: free of cooldown, pays own Mana; **fixed**: now stopped by silence / null zones (was checked inside `point`, without the thunk) | **fixed** (new test) |
| Manifest | `StandRules.castAction/sneakAction` | `taken` | steering (send, call back, guard, withdraw): ok, steering only | ok (`ManifestTest`) |
| Covenant | `CovenantRite.actions` | `taken`; **fixed**: fell back to `isShiftKeyDown`, now `PressBindings.input` | none | **fixed** (new test pins the two deliberate shadows) |
| Patron | `PatronRite.actions` | `taken` | none | ok (`PatronTest`) + new test |
| Exosuit | own `CastBindings.assign` in `Exosuits.press` (runs before everything in `CastingService.press`) | n/a | stow and fire both bypass everything; **fixed**: the volley is now stopped by silence / null zones (stowing stays free) | note: none (bindings are 2 fixed actions) |
| Grove | `GroveRite.actions` | `taken` | none | new test |
| Contagion | `ContagionRite.actions` | `taken` | none | ok (`ContagionTest`) + new test |
| Umbral | `UmbralRite.actions(Where)` | `taken` | none | **fixed** (new test) |
| Fortune | `FortuneRite.actions` | `taken` | none | **fixed** (new test) |
| Hemomancy | built inline in `Hemomancy.HANDLER.actions` | `taken` | none | note: none (inline, 2 actions) |
| Release | `ReleaseRite.actions(Press)` | `taken` | none | ok (`ReleaseTest`) |
| Arcana | `ArcanaRules.actions` | `taken` | none | ok (`ArcanaTest`) + new test |
| Swarm | `SwarmRules.actions` | `taken` | recall, redirect, unshape, use shape; **fixed**: using a shape (spear, bash, wings, surge) is now stopped by silence / null zones; steering stays free | ok (`SwarmTest`) |
| Looking-Glass | `LookingGlassRite.actions(Where)` | `taken` | none | ok (`LookingGlassTest`) + new test |
| Transmutation | inline in handler (clap / next) | `taken` | next circle: bookkeeping only, ok. Precheck `TransmuteService.refusal` before paying (the only cornerstone that does) | note: none (inline) |
| Sonance | `SonanceRite.actions` | `taken` | none | **fixed** (new test, found a shadow: see below) |

No cornerstone handler calls `isShiftKeyDown` any more.

### 2. Feedback

| Rite | Refusals say why + thunk (`Juice.refused`) | Damage over time in `Juice.quietly` | Big moment banner (`Juice.banner`) |
|---|---|---|---|
| Mimicry | **fixed** (empty / none readied / lost copy) | n/a | **fixed**: boss-move trophy (Mythic) |
| Puppetry | note: `troupe.empty` is a bare bar (not edited) | n/a | note: none |
| Nullspace | **fixed** (point without Mana flashes the bar; silence via CastingService) | **fixed**: the erasure heart's 2/s ticks | note: none (Mythic erasure is visual only) |
| Manifest | n/a (no refusing presses) | n/a (rush blows should confirm) | **fixed**: evolving (was a chat line only) |
| Covenant | **fixed** (no target, empty, too weak, every `refused.*`) | n/a | ok: a spirit joins |
| Patron | **fixed** (wrathful, unmoved, already, sated) | n/a | note: none (Mythic call, gifts are bar text) |
| Exosuit | ok (offline, volley cooldown) | n/a | ok: deployed |
| Grove | note: `no_ground`, `no_road` are bare bars (not edited) | note: not reviewed | note: none (World Tree raised is bar text) |
| Contagion | **fixed** (nothing aimed, can't catch it, flare resting, no hosts) | **fixed**: symptom damage | note: none (strain evolving is a panel click) |
| Umbral | **fixed** (too bright, unconnected, no room, hold full, raise dark/failed) | n/a | note: none (eclipse is bar text) |
| Fortune | **fixed** (nothing to pass, nothing to reroll) | n/a | ok: wishbone, charm found, reroll |
| Hemomancy | ok (dry: CastingService refuses HEALTH) | n/a | note: none (Blood Moon is bar text) |
| Release | **fixed** (resting, technique resting, spirit refused) | n/a | ok: release stages, trials |
| Arcana | note: refusals thunk through `Juice.sound("refuse")`, no reason shake | n/a | ok |
| Swarm | **fixed** (empty, too few to scatter) | **fixed**: every sting after the first per sortie (the relic's own hit still confirms) | **fixed**: a new queen |
| Looking-Glass | **fixed** (its `refuse` helper now goes through Juice) | n/a | note: none (trap, trophy are bar text) |
| Transmutation | ok (CastingService precheck) | n/a | **fixed**: a ground mastered |
| Sonance | n/a (a press always pings) | n/a (strikes are blows) | note: none (world's note ready is bar text) |

New shared helper: `Juice.refused(ServerPlayer, Component)` (bar text + the refused thunk/shake, for handlers that
don't know the seat). World sounds (`level.playSound(null, ...)`) were left: they are heard by everyone, not
per-player feedback.

### 3. Lifecycle

| Rite | In-memory per-player state cleared on logout / death / dimension / server stop | Summons folded back | Collection on the stack; emblem copy |
|---|---|---|---|
| Mimicry | logout ok; **fixed**: server stop now clears sightings, marks, last moves | n/a | library on the stack (copy: progress lost on rebuild, note) |
| Puppetry | all four (rf444) | ok | troupe on the stack (copy: note, not edited) |
| Nullspace | logout, stop, death/dimension in the tick | n/a | Hush on the stack (copy: note) |
| Manifest | logout, dimension, stop; death in the tick | ok, never saved | stand state (copy: note) |
| Covenant | death, logout, stop; out-list on the stack | recall / `onRejoin` | **fixed**: can't challenge with an emblem-bound relic (a spirit bound into the copy was destroyed) |
| Patron | death; nothing per-player else (`CALLED` keyed by owner+relic) | Mythic call is a timed thrall | pact on the stack (copy: note) |
| Exosuit | all four | n/a | frame on the stack (copy: note) |
| Grove | saved data (`relicforge_groves`) | plants are saved entities | not reviewed |
| Contagion | stop; owner logout ends the outbreak in the tick | n/a | strains in SavedData, ok |
| Umbral | death, logout, stop | servants sent back | **fixed**: can't swallow into an emblem-bound relic (the creature was discarded into the copy) |
| Fortune | logout; **fixed**: server stop now clears jinxes, streaks | n/a | ok: `stackFor` already refused emblem copies; now the shared `ThrallService.keptStack` |
| Hemomancy | stop; per-second refresh drops gone players | n/a | reservoir (copy: note) |
| Release | logout, stopping; death and dimension in the tick | Union ally fades | bond (copy: note) |
| Arcana | not reviewed | n/a | deck (copy: note) |
| Swarm | all four + respawn | squads are not entities | colony (copy: note) |
| Looking-Glass | all four | decoys | anchors/trophies (copy: note) |
| Transmutation | stopping puts every shape back | shapes are blocks | circle book (copy: note) |
| Sonance | **fixed**: server stop now clears waves, echoes (they held a level and caster) and hearings | n/a | tunings (copy: note) |

New shared helper: `ThrallService.keptStack(player, seed)`: `relicStack`, but empty for an emblem member's
time-locked copy. Used where writing to the copy would destroy something (Umbral swallow, Covenant binding) and by
Fortune (replacing its private copy of the same loop). The ossuary and the rest still write progress to the copy,
as before.

### 4. Safety

| Rite | Blocks via `Casters.mayEdit` | Players only where PvP allows | Own summons excluded | `RiteRuntime.PLAYER_ONLY` |
|---|---|---|---|---|
| Mimicry | n/a | via payloads | `isValidTarget` | yes |
| Puppetry | n/a | not reviewed | thralls | yes |
| Nullspace | n/a | `Allies.pvp`/`friend` | yes | yes |
| Manifest | n/a | `Allies.pvp/foe` | spirit in `isValidTarget` | yes |
| Covenant | n/a | trials | thralls | **fixed**: added (handler does nothing for a creature) |
| Patron | n/a | via payloads | thralls | yes |
| Exosuit | n/a | via payloads | `alongRay` | **fixed**: added |
| Grove | yes | `Allies` | n/a | yes |
| Contagion | n/a | game rule + PvP | owner, allies, pets, thralls | yes |
| Umbral | n/a | `Allies.foe` | servants | yes |
| Fortune | n/a | via payloads | n/a | **fixed**: added |
| Hemomancy | n/a | **fixed**: the grip (root + stun without a blow) skipped `Allies.pvp` | `alongRay` | no: a bearer casts a plain lance (deliberate) |
| Release | n/a | duels | **fixed**: `isValidTarget` excluded the spirit you challenged (it is bound to you; `Doppelganger.foe`) so your relic hits passed through it | yes |
| Arcana | n/a | not reviewed | | yes |
| Swarm | yes (grazing) | `Allies.pvp` + game rule | `isValidTarget` + `Allies.of` | no: bearers send a sortie (deliberate) |
| Looking-Glass | n/a | mobs only | **fixed**: a pull/trap could take your own pet, thrall, puppet or covenant spirit (only summons were spared); now `Allies.of` | yes |
| Transmutation | yes (`Earthworks`, `mayEdit`) | **fixed**: shape bites, throws and petrify skipped `Allies.pvp`; one test `mayStrike` now used by the precheck, the clap and every strike | `isValidTarget` (the precheck used `Casters.spares`, always false for a player: fixed with it) | no: bearers raise spikes (deliberate) |
| Sonance | yes, per block | `Allies.foe` | yes | yes |

### 5. Presentation

- Lang: every literal key under each cornerstone's packages exists (script over `Component.translatable` and panel
  key strings; dynamic prefixes have entries). Two new keys: `message.relicforge.covenant.refused.emblem`,
  `message.relicforge.umbral.emblem`.
- `PowerExplainer` covers every new primitive (`read`, `string_up`, `in_sync`, `trial_mark`, `offering_mark`,
  `invoke_patron`, `plant_seed`, `tend_grove`, `infect`, `shadow_bind`, `nightfall`, `jinx`, `exsanguinate`,
  `blood_burst`, `spirit_cut`, `resonate`, `draw_card`, `infest`, `reflect`, `deconstruct`).
- `DemoRelics`: every cornerstone has at least one. Only one each (no tier ladder) for Mimicry, Covenant (Mythic),
  Patron (Fabled), Contagion (Fabled), Fortune (Mythic), Arcana (Rare).
- Panels: all eighteen are `Page`s drawn by `PanelScreen`, so their text goes through `PanelScreen.fit` (rf461). No
  cornerstone draws panel text itself.
- Smith's Guide: none of the eighteen has a page (noted, not built).

### 6. Numbers shape (flagged only, nothing rebalanced)

All eighteen are Rare+ and use `ctx.standsAlone()`. Outliers:
- Manifest's alone bonus is only +points (`StandRules.LONE_POINTS`); every other gives two to five things.
- Covenant's alone power is +0.05 (others +0.1 to +0.15).
- Grove and Swarm scale power multiplicatively alone (x1.2); the rest add.
- Tier indexing differs: some index by rarity ordinal (Rare = 2), some by step from Rare (0..2). Harmless, but
  makes side-by-side reading of the arrays error-prone.

## Left for Jams

1. **Refusals after paying.** Handler refusals (Patron wrathful/unmoved, Covenant no target, Umbral too bright, Contagion
   nothing aimed, Swarm empty, Looking-Glass resting...) happen inside the rite's cast, after Mana is paid and the
   cooldown started. Only Transmutation prechecks (`TransmuteService.refusal`) and Mimicry gives the cooldown back.
   A general `RiteHandler.refusal(...)` hook asked before paying would make them all consistent.
2. **Sonance shadow.** At full resonance with a chord set, cast pings and sneak-cast sounds the world's note, so the
   chord can't strike until the note is spent (`CornerstoneBindingsTest.sonanceShadowIsTheKnownOne`).
3. **Covenant shadows.** Looking at a creature, sneak-cast is a challenge (mantle and recall wait); at Mythic with room
   to call another spirit, mantle takes sneak-cast and recall waits until every allowed spirit is out
   (`covenantShadowsAreTheKnownOnes`).
4. **Emblem copies.** Everything except Fortune (and now Umbral's swallow and Covenant's binding) writes progress to an
   emblem member's copy, lost on the next core rebuild, as the ossuary does. Puppetry's build spends frames into it and
   folds puppets back into it: worth the same `keptStack` guard (Puppetry files left to its reviewer).
5. **Exosuit / siege presses run before everything** in `CastingService.press` (stunned, bargain-sealed, empty-slot
   checks too). The volley now respects silence; stunned still doesn't stop it.
6. **Banners** are still bar text for: Patron Mythic call, Umbral eclipse, Hemomancy Blood Moon, Looking-Glass trap,
   Sonance world's note ready, Grove World Tree, Puppetry. Pick which moments deserve one.
7. Grove, Puppetry and Arcana refusals are bare bar text or `Juice.sound("refuse")`; `Juice.refused(player, why)` is
   the one-line change once their reviewers are done.
8. Smith's Guide pages for all eighteen.
