# Only the Material icons are trimmed down to the ones the app uses; everything else is kept as is
# (no renaming, no optimisation), so reflection in NewPipe, Ktor, serialization etc. keeps working.
# BouncyCastle (Android only, for update signatures) is trimmed to the Ed25519 code too.
-keep class !androidx.compose.material.icons.**,!org.bouncycastle.**,** { *; }
-keepattributes *
-dontobfuscate
-dontoptimize
-dontwarn **
-ignorewarnings
