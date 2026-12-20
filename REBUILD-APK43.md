# MyKeyMap 3.0 reconstruction from APK 43

This branch preserves the APK 43 implementation by decoding its resources, manifest and DEX bytecode (smali), changing the Android application ID to `com.cuong007.mykeymap3`, and rebuilding/signing it.

This is a **reconstructed APK project**, not the original Kotlin/Android Studio source project. Decompiled smali is not equivalent to the original source code. The original APK 43 is verified by SHA-256 before the rebuild.

The CI workflow downloads the published APK 43, performs the package-ID change, rebuilds with Apktool, signs with a new debug key, and publishes both the APK and decoded reconstruction as workflow artifacts.

Because the signing key is newly generated, Android treats this as a separate signing identity. It can be installed alongside the original app because it has a different application ID. Future updates to this 3.0 build must use the same signing key; this workflow currently generates a fresh key per run, so a persistent private signing key will be needed for seamless in-place updates.
