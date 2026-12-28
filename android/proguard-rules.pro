# R8 rules for the release build (isMinifyEnabled = true), on top of
# proguard-android-optimize.txt and the consumer rules each library bundles.
#
# Why this file is short: every reflective surface of the app is already covered
# by rules that ship inside the dependencies, and the app itself uses almost no
# reflection. Verified on the release build (see android/README.md):
#
# - kotlinx-serialization: the DTOs (data/remote/*WireModels.kt, ProblemBody) and the
#   Navigation routes (presentation/navigation/Routes.kt) are @Serializable. The library
#   keeps their Companion.serializer() and $$serializer classes
#   (kotlinx-serialization-common.pro / -r8.pro). The app also calls Foo.serializer()
#   explicitly instead of looking serializers up by reflection.
# - Hilt/Dagger: the generated components and @HiltViewModel classes are kept by the rules
#   of hilt-android, dagger and the Hilt Gradle plugin (generated keeps for ViewModels).
# - OkHttp 5: optional TLS providers (Conscrypt, BouncyCastle, OpenJSSE) are covered by
#   its own -dontwarn rules; R8 reported no missing classes.
# - Navigation Compose, Compose, lifecycle, coroutines: bundled rules.
# - Android Keystore / AES-GCM (EncryptedRefreshTokenStore) and ZXing core QR encoding
#   (QrEncoder) refer to platform providers by algorithm name string, not by app class,
#   so there is nothing to keep.
#
# Only add a rule here when a minified build fails or misbehaves, with a comment that
# says which class is reached by reflection and from where.

# Readable crash reports. R8 drops the line number table and source file name by default,
# so Play Console / Crashlytics stack traces would show only "Unknown Source". Keeping the
# attributes lets the mapping.txt that AGP uploads inside the AAB restore file:line, and
# renaming the source file hides the original file names in the shipped dex.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
