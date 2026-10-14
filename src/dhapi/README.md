Compile-only stand-ins for the few Distant Horizons API types Relicforge's DH compat uses (`compat/DistantHorizonsCompat`).
They are on the compile classpath only and never packed into the jar: at runtime DH's real classes are used, and the
compat is only touched when DH is installed. Signatures match DH's API (LGPL-3.0,
https://gitlab.com/distant-horizons-team/distant-horizons-core, `api/`); keep them in step if DH changes them.
