# Eclipse releases and previews: optimize the screens and the libraries that only draw them. Everything that is
# found by name while the app runs stays exactly as it was compiled.

# Readable crash reports, and names that plugins and saved data can rely on.
-dontobfuscate

# Saved data, synced data and requests go through Gson, Moshi and Kotlin serialization, which
# create these classes and fill their fields by name.
-keep class com.nuvio.tv.data.** { *; }
-keep class com.nuvio.tv.domain.** { *; }
-keep class com.nuvio.tv.core.** { *; }

# Plugins are separate code files that use the app's libraries by name. Keep every library except
# the ones that only draw the interface.
-keep class !androidx.compose.**,!androidx.tv.**,!androidx.navigation.**,!dev.chrisbanes.haze.**,!coil3.**,!com.mikepenz.**,!com.nuvio.tv.**,!hilt_aggregated_deps.**,** { *; }
