Compile-only stand-ins for the few Distant Horizons API types Relicforge's DH compat uses (`compat/DistantHorizonsCompat`).
They are on the compile classpath only and never packed into the jar: at runtime DH's real classes are used, and the
compat is only touched when DH is installed. Signatures match DH's API (LGPL-3.0,
https://gitlab.com/distant-horizons-team/distant-horizons-core, `api/`); keep them in step if DH changes them.
Keep stub fields non-final and without initializers: a `final int x = 0` is a compile-time constant that javac bakes into callers, so the real field is never read.
Also stands in for the API types DistantHorizonsCompat.fixRough and mixin/compat/DhRoughSurfaceMixin use.
Also stands in for the render events DistantHorizonsCompat.Sight cancels in the Annex's close fog.
Also stands in for the level wrapper DistantHorizonsCompat.generationOff reads the dimension from (DhLevelWorldGenMixin).
Also stands in for the generic box rendering (custom render objects) compat/DistantHorizonsStrands draws the Interstice's far web with.
