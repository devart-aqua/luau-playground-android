# Luau Playground for Android

An offline Android app for experimenting with Luau. The app embeds the official
Luau runtime (pinned as a Git submodule), offers a simple script editor and
output panel, and renders a lightweight OpenGL ES 2.0 preview.

## Compatibility

- Minimum Android version: **Android 5.0 (API 21)**.
- The native Luau runtime is configured for `armeabi-v7a`, `arm64-v8a`, `x86`,
  and `x86_64`.
- The preview uses OpenGL ES 2.0.
- No network permission or online service is used at runtime.

Building requires JDK 17, Gradle 8.7, Android SDK platform 35, Android NDK
26.1.10909125, and CMake 3.22.1. Android Gradle Plugin 8.6.1 is configured
in the project.

## Build

Clone with the pinned Luau submodule:

```sh
git clone --recurse-submodules https://github.com/devart-aqua/luau-playground-android.git
cd luau-playground-android
gradle :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

To build without installing the Android toolchain locally, open the repository's
**Actions** tab, run **Build Android APK**, then download the
`luau-playground-android-debug` artifact from that workflow run.

## Current simulator scope

The first version runs Luau locally with a restricted environment. It exposes
`print`, a lightweight `Vector3.new(x, y, z)` value, `Instance.new(className)`,
and an empty `workspace` table. `Part` and `MeshPart` instances are represented
by ordinary Luau tables and counted in the preview; this is not Roblox's engine
or a full Roblox API implementation.
The editor contents are stored locally on the device.

Each run is limited to 256 KiB of source, 32 MiB of VM allocations, 32 KiB of
output, and approximately two seconds of execution. File access, `os`,
`debug`, `require`, and Roblox client injection are not provided.

Luau is included from [luau-lang/luau](https://github.com/luau-lang/luau) at
release `0.751`; its MIT license is in `third_party/luau/LICENSE.txt`.
