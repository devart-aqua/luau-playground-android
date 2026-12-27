# Luau Playground for Android

An offline Android app for experimenting with Luau. The app embeds the official
Luau runtime (pinned as a Git submodule), provides local script projects and a
mobile-friendly editor, and renders a lightweight OpenGL ES 2.0 preview.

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

The app runs Luau locally with a restricted environment. It exposes
`print`, `Vector3` construction and basic arithmetic, `Color3.new` /
`Color3.fromRGB`, position-only `CFrame.new`, and a small `Instance` hierarchy
with `Parent`, `GetChildren`, `GetDescendants`, `IsA`, and `Destroy`. Parts
parented below `workspace` are rendered with their `Position`, `Size`, and
`Color`; drag the preview to orbit and pinch to zoom. The API is a local
simulation, not Roblox's engine or a full Roblox API implementation. `CFrame`
rotation and physics are not simulated.

Scripts are saved locally as multiple named projects. Use the project menu to
create, rename, import, and export `.luau` scripts. The editor includes basic
syntax colors, line numbers, runnable examples, and output copy/clear controls.

Run the native simulator regression tests on a host with CMake and a C++17
compiler:

```sh
cmake -S tests -B build/engine-tests
cmake --build build/engine-tests --parallel
ctest --test-dir build/engine-tests --output-on-failure
```

Each run is limited to 256 KiB of source, 32 MiB of VM allocations, 32 KiB of
output, and approximately two seconds of execution. File access, `os`,
`debug`, `require`, and Roblox client injection are not provided.

Luau is included from [luau-lang/luau](https://github.com/luau-lang/luau) at
release `0.751`; its MIT license is in `third_party/luau/LICENSE.txt`.
