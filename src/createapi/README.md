Stand-ins for the few Create API types `compat/create` uses (Create, MIT: https://github.com/Creators-of-Create/Create,
branch `mc1.20.1/dev`, version `create_version` in gradle.properties), for offline compile checks only
(`tools/compile_check.sh`, where maven.createmod.net can't be reached from the cloud sandbox). Gradle never compiles
them: it compiles against the real Create jar, so a Gradle build (CI) fails if these drift from Create's API. Only the
members Relicforge calls are declared, with Create's names, parameter types and return types.

Only `compat/create/*` names a `com.simibubi.create` type, and `CreateCompat` loads those classes only when Create is
installed.
