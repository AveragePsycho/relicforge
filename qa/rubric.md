# Visual quality rubric (the judge's brief)

What a reviewer, human or model, checks a Relicforge texture, model or screen against. Sources: plan 09 rev 2 (the
texture rules, after Jams rejected rf808's indexed repaint), the shared art guide (polish/create-tier-2026-11-15/00),
and Jams's owner rules. Past calls live in `qa/verdicts.jsonl`; a new call that disagrees with a past one on the same
kind of asset must say why.

**The one test: placed beside its vanilla reference, does it look like the same artist made both?** Vanilla 1.20.1 is
the benchmark. When unsure, keep: a false "fix" costs a repaint and can make things worse (rf808 did).

Every verdict is one of `keep`, `fix` or `look` (a person should look), with one short reason naming the fault and,
for `fix`, the vanilla reference to paint toward.

## Textures (16 px)

1. **Soft, not posterised.** Many close tones; small steps between neighbours. Colour count is not a measure (vanilla
   uses 7 to 40). No area bigger than about 3 x 3 in one flat colour; no hard outline unless it is structure (seam,
   mortar, rivet, frame).
2. **Tonal range near the reference's**, within about a third (iron ~57, planks ~32, stone ~60). Under 18 reads
   featureless.
3. **Hue-shifted ramps**: darks lean blue/purple, lights lean yellow. Never pure black, white or grey.
4. **Clumped variation**: clusters of 2 to 6 pixels with stray pixels of the tones either side. Not one random shade
   per pixel (static), not big blobs (camouflage), not smooth gradient bands (airbrushed).
5. **Metal sheen is a soft diagonal**, two or three tones deep. No hard specular band.
6. **Light from the top left.**
7. **Says its material** with the name covered (material table in plan 09).
8. **Tiling faces stay quiet and wrap.** No eye-catching single feature on a wall, floor or ceiling, no seam or drift
   at the wrap (tools/tiling_check.py), no identical flaw repeating across a wall. Marks go on variants or on
   non-tiling faces.
9. **Change only what is wrong.** A fix keeps the layout, colours and character; unrecognisable beside its old self is
   too far.

## Models

1. **Blocky and stylised**: cuboids only; life comes from motion, never organic or smooth shapes.
2. **Silhouette first**: recognisable as a black shape from 8 blocks; then 2 or 3 material zones; one small brass
   detail where a hand goes. Stone or wood for mass, iron for structure, brass only where a hand goes.
3. **3D over 2D**: no flat sprite where a model would do.
4. No flicker (coplanar faces), no off-texture edges, no black insets.
5. **Every thing feels distinct**: two different things never share one look.

## Family coherence (judged on a family sheet, not one asset)

1. One light direction, one palette per material, one level of detail across the family.
2. Nothing in the family reads as from another mod or another art style.
3. Siblings that mean different things look different; variants of one thing differ only in wear.

## Screens

1. Instrument family (brass/walnut Forge Kit) or Document family (paper, cork); no stray hex colours.
2. Text fits at every GUI scale, clears other text, follows STYLE.md.
3. No spoon-feeding: nothing explains what the player can learn by looking.
