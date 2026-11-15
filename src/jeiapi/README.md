Stand-ins for the few JEI API types `compat/jei` uses (JEI, Just Enough Items, MIT: https://github.com/mezz/JustEnoughItems,
branch `1.20.1`), for offline compile checks only (`tools/compile_check.sh`, where JEI's maven, maven.blamejared.com, can't
be reached from the cloud sandbox). Gradle never compiles them: it compiles against the real JEI API jars
(`jei-1.20.1-common-api` and `jei-1.20.1-forge-api`, version `jei_version` in gradle.properties, the one the pack ships),
so a Gradle build (CI) fails if these drift from JEI's API. Only the members Relicforge calls are declared, with JEI's
names, parameter types and return types. Keep them in step if JEI changes.

EMI, which the pack also runs, shows JEI plugins' categories, so this one plugin serves both viewers. JEI finds the plugin
by its `@JeiPlugin` annotation and loads it only when JEI is installed; no other class in the mod names a `mezz.jei` type.
