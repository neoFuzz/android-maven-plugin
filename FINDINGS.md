# Android Maven Plugin — Code Analysis Findings

> Plugin: `com.github.cardforge.maven.plugins:android-maven-plugin:4.6.3`  
> Based on upstream `com.simpligility.maven.plugins:android-maven-plugin:4.6.0` (last released May 2019)

---

## Table of Contents

1. [Incomplete / Broken Functionality](#1-incomplete--broken-functionality)
2. [Comparison with Android Gradle Plugin (AGP)](#2-comparison-with-android-gradle-plugin-agp)
3. [Fixability Assessment](#3-fixability-assessment)

---

## 1. Incomplete / Broken Functionality

### 1.1 `LintMojo` — Silent no-ops and duplicate `@Parameter` keys

**File:** `src/main/java/.../standalonemojos/LintMojo.java`

#### 1.1.1 Four feature flags are accepted but do nothing

The `runLint()` method parses `--url`, `--sources`, `--classpath`, and `--libraries` parameters, enters the `if` blocks, but the actual flag-passing code is commented out:

```java
if ( isNotNullAndNotEquals( parsedUrl, "none" ) )
{
//  TODO what is this?
//  parameters.add( "--url" );
//  parameters.add( parsedUrl );
}
if ( isNotNullAndTrue( parsedEnableSources ) )
{
//  TODO what is this?
//  parameters.add( "--sources" );
//  parameters.add( parsedSources );
}
if ( isNotNullAndTrue( parsedEnableClasspath ) )
{
//  TODO what is this?
//  parameters.add( "--classpath" );
//  parameters.add( parsedClasspath );
}
if ( isNotNullAndTrue( parsedEnableLibraries ) )
{
//  TODO libraries
//  parameters.add( "--libraries" );
//  parameters.add( parsedLibraries );
}
```

Users who configure these parameters get no error and no effect.

#### 1.1.2 Duplicate `@Parameter` property keys

`lintEnableClasspath` and `lintEnableLibraries` both bind to `android.lint.enableSources` instead of their own properties:

```java
@Parameter( property = "android.lint.enableSources" )   // BUG: should be android.lint.enableClasspath
private Boolean lintEnableClasspath;

@Parameter( property = "android.lint.enableSources" )   // BUG: should be android.lint.enableLibraries
private Boolean lintEnableLibraries;
```

Setting `android.lint.enableClasspath` or `android.lint.enableLibraries` on the command line has no effect. Both flags mirror `enableSources`.

---

### 1.2 `AarMojo` + `ApklibMojo` — NDK native libraries never packaged

**Files:**  
- `src/main/java/.../phase09package/AarMojo.java`  
- `src/main/java/.../phase09package/ApklibMojo.java`

Both files end their `execute()` method with an identical unimplemented TODO block:

```java
// TODO: Next is to check for any:
// TODO: - compiled in (as part of this build) libs
// TODO:    - That is of course easy if the artifact is indeed attached
// TODO:    - If not attached, it gets a little trickier - check the target dir for any compiled .so files
// TODO:        - But where is that directory configured?
```

Additionally, `addLibraries()` has a commented-out native library inclusion block with a `FIXME`:

```java
// FIXME: Remove as causes duplicate libraries when building final APK if this set includes
//        libraries from dependencies of the APKLIB
```

NDK-compiled `.so` files built as part of the same project are never included in the `.aar` or `.apklib` archive.

---

### 1.3 `ManifestMergerMojo` — Library manifest merging broken

**File:** `src/main/java/.../standalonemojos/ManifestMergerMojo.java`

When building the list of library manifests to merge, `null` is passed for `MavenCoordinates`:

```java
// TODO this might not be working just yet....
manifestDependencies.add( AndroidDependency.createExplodedAarLibrary(
        manifestFile,
        null,           // MavenCoordinates is null
        dependency.getArtifactId(),
        unpackedLibFolder.getPath(),
        unpackedLibFolder ) );
```

Library manifest merging likely produces incorrect or incomplete output.

---

### 1.4 `AndroidSigner` — `AUTO` signing mode is a stub

**File:** `src/main/java/.../AndroidSigner.java`

The `AUTO` mode (the default) is supposed to skip debug-signing when a real keystore is configured. It unconditionally returns `true`:

```java
if ( debug == Debug.AUTO )
{
    //TODO: This is where to add logic for skipping debug sign if there are other keystores configured.
    return true;
}
```

Configuring a release keystore alongside `auto` mode has no effect. The APK is always signed with the debug key.

---

### 1.5 `AndroidSdk` — `getSdkMajorVersion()` always returns 0

**File:** `src/main/java/.../AndroidSdk.java`

`loadSDKToolsMajorVersion()` is fully implemented and reads `tools/source.properties`, but its constructor call is commented out:

```java
// TODO: Android SDK Command-Line Tools
//loadSDKToolsMajorVersion();
```

`getSdkMajorVersion()` therefore always returns `0`. Any code branching on SDK tools version silently gets the wrong result.

The comment explains the reason: the new `cmdline-tools` SDK layout replaced `tools/`, and the code was never updated to find the version file in the new location.

---

### 1.6 `JackCompiler` — Hardcoded SDK and build-tools paths

**File:** `src/main/java/.../compiler/JackCompiler.java`

Both the build-tools path and the target platform version are hardcoded regardless of plugin configuration:

```java
String jackJarPath = androidHome + "/build-tools/24.0.2/jack.jar";
String androidJarPath = androidHome + "/platforms/android-24/android.jar";
```

Source and generated-source paths are also hardcoded:

```java
+ " src/main/java/ target/generated-sources/r/"
```

This breaks on any SDK installation that does not have exactly build-tools 24.0.2 installed. Jack was also deprecated by Google and removed from the SDK; this compiler integration is effectively dead code. The changelog notes it was introduced as "experimental" and "probably going to be removed again at some stage since Jack was deprecated."

---

### 1.7 `MonkeyMojo` — Copy-paste bug: `percentMotion` calls wrong setter

**File:** `src/main/java/.../standalonemojos/MonkeyMojo.java`

```java
if ( parsedPercentTouch != null )
{
    monkeyTestRunner.setPercentTouch( parsedPercentTouch );   // correct
}
if ( parsedPercentMotion != null )
{
    monkeyTestRunner.setPercentTouch( parsedPercentMotion );  // BUG: should be setPercentMotion()
}
```

`setPercentTouch()` is called a second time instead of `setPercentMotion()`. The `--pct-touch` argument is set twice and `--pct-motion` is never sent to the monkey runner.

---

### 1.8 `MonkeyRunnerMojo` — Dead no-op string trim

**File:** `src/main/java/.../standalonemojos/MonkeyRunnerMojo.java`

```java
String testName = programFileName;
if ( testName.contains( "/" ) )
{
    testName.substring( testName.indexOf( '/' ) + 1 ); // result is discarded
}
mCurrentTestIndentifier = new TestIdentifier( "MonkeyTest ", testName );
```

The result of `substring()` is never assigned back to `testName`. Test names containing `/` are never trimmed, so test identifiers include the full path prefix instead of just the test name.

---

### 1.9 `ApkMojo` — `renameInstrumentationTargetPackage` called twice

**File:** `src/main/java/.../phase09package/ApkMojo.java`

`.renameInstrumentationTargetPackage(renameInstrumentationTargetPackage)` appears twice consecutively in the `AaptCommandBuilder` chain:

```java
.renameManifestPackage(renameManifestPackage)
.renameInstrumentationTargetPackage(renameInstrumentationTargetPackage)
.renameInstrumentationTargetPackage(renameInstrumentationTargetPackage)  // duplicate
.addExistingPackageToBaseIncludeSet(androidJar)
```

---

### 1.10 `GenerateSourcesMojo` — APKSOURCES extracted twice

**File:** `src/main/java/.../phase01generatesources/GenerateSourcesMojo.java`

```java
extractApksources( apksourcesFile );
extractApksources( apksourcesFile );  // called twice
```

`extractApksources()` is invoked twice in a row for the same file. APKSOURCES is also a deprecated format with an open TODO questioning whether it should continue to be supported at all.

---

### 1.11 `AbstractEmulatorMojo` — Emulator binary path broken + swallowed exceptions

**File:** `src/main/java/.../AbstractEmulatorMojo.java`

#### 1.11.1 Wrong emulator binary path (known broken since 4.5.0)

The emulator binary moved from `tools/emulator` to `emulator/emulator` in Android SDK 25+. The plugin resolves it via:

```java
emulatorPath = new File( getAndroidSdk().getToolsPath(), parsedExecutable ).getAbsolutePath();
```

`getToolsPath()` returns the `tools/` directory, which no longer contains the emulator binary. This is why the emulator start/stop mojos are documented as broken in the 4.5.0 changelog.

#### 1.11.2 Swallowed exceptions during boot polling

Three exception types in the boot-state polling loop are caught and silently ignored:

```java
catch ( TimeoutException e )
{
    // TODO Abort here? Not too problematic since timeouts are used
    // optimistically ignore this exception and continue...
}
catch ( AdbCommandRejectedException e )
{
    // TODO Abort here? ...
}
catch ( ShellCommandUnresponsiveException e )
{
    // TODO Abort here? ...
}
```

These are transient during boot and retrying is acceptable, but they should at minimum be logged at `DEBUG` level.

---

### Summary Table

| # | Location | Severity | Type |
|---|---|---|---|
| 1.1a | `LintMojo` — `--sources`, `--classpath`, `--libraries`, `--url` | High | Silent no-op |
| 1.1b | `LintMojo` — duplicate `@Parameter` property keys | Medium | Config bug |
| 1.2 | `AarMojo` / `ApklibMojo` — NDK `.so` files not packaged | High | Missing feature |
| 1.3 | `ManifestMergerMojo` — null coordinates in merge | Medium | Likely broken output |
| 1.4 | `AndroidSigner` — AUTO mode always debug-signs | Medium | Incomplete stub |
| 1.5 | `AndroidSdk` — `getSdkMajorVersion()` always 0 | Medium | Disabled code |
| 1.6 | `JackCompiler` — hardcoded build-tools 24.0.2 path | High | Broken / dead code |
| 1.7 | `MonkeyMojo` — wrong setter for `percentMotion` | Medium | Logic bug |
| 1.8 | `MonkeyRunnerMojo` — discarded `substring()` result | Low | Logic bug |
| 1.9 | `ApkMojo` — duplicate `renameInstrumentationTargetPackage` call | Low | Code defect |
| 1.10 | `GenerateSourcesMojo` — double `extractApksources()` call | Low | Code defect |
| 1.11a | `AbstractEmulatorMojo` — wrong emulator binary path | High | Known broken |
| 1.11b | `AbstractEmulatorMojo` — swallowed boot-poll exceptions | Low | Silent failure |

---

## 2. Comparison with Android Gradle Plugin (AGP)

> AGP current version: **9.2.0** (April 2026). This plugin last released upstream: **4.6.0** (May 2019).

### 2.1 Feature Coverage

| Feature | This Maven Plugin | AGP 9.x |
|---|---|---|
| Resource processing (`aapt`) | ✅ `generate-sources` | ✅ `aapt2` (two-phase compile/link) |
| Java compilation | ✅ via standard Maven compile | ✅ |
| Kotlin compilation | ❌ | ✅ Built-in since AGP 9.0, no separate plugin needed |
| DEX compilation | ✅ `dx` / `d8` | ✅ `d8` / `R8` with full shrinking |
| APK packaging | ✅ | ✅ |
| AAB (Android App Bundle) | ❌ | ✅ Required format for Play Store uploads |
| APK signing (debug) | ✅ | ✅ |
| APK signing (release keystore) | ⚠️ Stub — always uses debug key | ✅ Full keystore configuration |
| Zipalign | ✅ | ✅ |
| AAR packaging | ✅ (NDK `.so` inclusion incomplete) | ✅ |
| APKLIB packaging | ⚠️ Deprecated, NDK `.so` incomplete | ❌ Never supported (AAR superseded it) |
| Manifest merging | ⚠️ Broken for library manifests | ✅ |
| ProGuard / R8 | ✅ ProGuard via external invocation | ✅ R8 tightly integrated, AAR proguard rules auto-applied |
| Lint | ⚠️ `--sources`/`--classpath`/`--libraries` silently ignored | ✅ |
| Instrumentation testing | ✅ | ✅ With sharding, orchestration, unified reporting |
| Emulator start/stop | ❌ Known broken since 4.5.0 | ✅ (managed separately via AVD Manager / Gradle Managed Devices) |
| Play Store publish | ✅ via Google Publisher API v2 | ✅ via Play Publisher Gradle plugin |
| EMMA code coverage | ✅ | ❌ Replaced by JaCoCo / Android test coverage |
| Build variants / product flavors | ❌ | ✅ Core feature — type × flavor matrix |
| Compose support | ❌ | ✅ Requires Kotlin compiler plugin, wired automatically |
| KSP (annotation processing) | ❌ | ✅ KAPT deprecated, KSP is standard |
| Baseline Profiles | ❌ | ✅ |
| Incremental / parallel builds | ❌ Maven lifecycle is sequential | ✅ Gradle task graph + build cache |
| Configuration Cache | ❌ | ✅ AGP fully supports Gradle configuration cache |
| Privacy Sandbox / Feature Delivery | ❌ | ✅ |
| NDK builds | ❌ Removed in 4.5.0 (separate NDK plugin) | ✅ |
| Kotlin Multiplatform (KMP) | ❌ | ✅ via AGP library plugin for KMP |

### 2.2 Dependency / Toolchain Age

The plugin pins its Android toolchain to:

```xml
<android.builder.version>3.0.1</android.builder.version>   <!-- 2017 -->
<android.tools.version>26.0.1</android.tools.version>       <!-- 2017 -->
```

AGP 9.2 requires Build Tools 36+, NDK 28+, JDK 17, and Gradle 9.4.1. The Maven plugin's internal SDK API usage is approximately 8 major versions behind, which is why features like `loadSDKToolsMajorVersion()` had to be commented out — the tools directory layout changed and was never updated to match.

### 2.3 Practical Assessment

The Maven plugin was the correct tool from approximately 2012–2016, when Maven was the dominant Java build system and AGP was immature. Today the gaps are fundamental:

- **No Kotlin, no Compose, no AAB** — these are prerequisites for most real-world Android projects, not optional extras.
- **No build variants** — a core Android development concept with no equivalent in this plugin.
- **AGP is Google's actively maintained build system.** The Maven plugin tracks a fork of SDK tooling that has not been updated to match modern SDK layouts.

The primary remaining use case is a legacy Java-only Android project in an organization with deep Maven investment that cannot migrate. Even then, the broken emulator support, signing stub, and missing AAB output are real gaps that require workarounds.

---

## 3. Fixability Assessment

### 3.1 Broken Emulator Support

**Difficulty: Low (~10 lines)**

**Root cause:** The emulator binary moved from `tools/emulator` to `emulator/emulator` in Android SDK 25. The plugin always looks in `tools/`.

**Fix:**

Add `getEmulatorPath()` to `AndroidSdk.java`:

```java
public String getEmulatorPath()
{
    // SDK 25+: emulator binary moved to its own top-level directory
    File emulatorDir = new File( sdkPath, "emulator" );
    File emulator = new File( emulatorDir, "emulator" + ext( ".exe", "" ) );
    if ( emulator.exists() )
    {
        return emulator.getAbsolutePath();
    }
    // Legacy fallback: tools/emulator
    return getPathForTool( "emulator" + ext( ".exe", "" ) );
}
```

Update `assembleStartCommandLine()` in `AbstractEmulatorMojo.java`:

```java
// Before:
emulatorPath = new File( getAndroidSdk().getToolsPath(), parsedExecutable ).getAbsolutePath();

// After:
emulatorPath = getAndroidSdk().getEmulatorPath();
```

When a custom `emulatorExecutable` is configured, preserve the existing path-join behavior with the custom `parsedEmulatorLocation`.

The swallowed `TimeoutException` / `AdbCommandRejectedException` exceptions in the boot-polling loop are acceptable to leave as-is — they are transient during boot and retrying until timeout is the correct behavior. They should at minimum be upgraded to `getLog().debug(...)` calls.

---

### 3.2 Signing Stub (AUTO mode + release keystore)

**Difficulty: Medium (~100–150 lines)**

**Root cause:** `Sign.java` has only a `debug` field. `AndroidSigner` has no keystore information to inspect, so `AUTO` mode cannot determine whether a real keystore is configured.

**Fix — three files:**

**`Sign.java`** — add keystore fields:

```java
private String keystore;    // path to release keystore file
private String storepass;   // keystore password
private String keypass;     // key password
private String alias;       // signing key alias
```

**`AndroidSigner.java`** — complete AUTO logic:

```java
if ( debug == Debug.AUTO )
{
    return keystore == null || keystore.isEmpty(); // use debug only if no keystore configured
}
```

**`ApkMojo.java`** — add `jarsigner` invocation for release signing:

When `signWithDebugKeyStore` is false and a keystore is configured, call `jarsigner` on the sealed APK via the existing `CommandExecutor` infrastructure (same pattern as `ProguardMojo`). The internal `ApkBuilder` API only supports debug keystore signing; release signing has always been a post-build `jarsigner` invocation.

No architectural changes are needed. The `CommandExecutor` pattern is already established throughout the codebase.

---

### 3.3 AAB (Android App Bundle) Output

**Difficulty: High (new greenfield work — 2–3 new classes)**

**Root cause:** AAB is produced by `bundletool` and requires `aapt2` for resource compilation. The plugin currently uses `aapt` (v1) and has no `bundletool` integration.

**Fix — outline:**

1. **Add `aapt2` support** — new `Aapt2CommandBuilder` following the existing `AaptCommandBuilder` pattern, implementing the two-phase `aapt2 compile` → `aapt2 link` flow. `aapt2` is available in the SDK build-tools since version 24.

2. **Add `bundletool` dependency** — Google publishes it to Maven Central as `com.android.tools.build:bundletool`. It can be added as a plugin dependency without shipping it in the repo.

3. **New `AabMojo`** — new goal `android:aab` bound to the `package` phase, which:
   - Runs `aapt2 compile` on project resources
   - Runs `aapt2 link` to produce proto-format resources (required by bundletool)
   - Collects DEX output from the preceding `d8` goal
   - Invokes `bundletool build-bundle --modules=<base.zip>` to assemble the `.aab`
   - Attaches the `.aab` as the Maven project artifact

The `D8Mojo` implementation already demonstrates the pattern for invoking SDK JARs via `CommandExecutor.executeJava()`. An `AabMojo` would follow exactly the same approach.

The most significant work is the `aapt2` pipeline, since it differs from `aapt` in both invocation style and output format. The `bundletool` invocation itself is straightforward once the inputs are correctly prepared.

---

### 3.4 Fix Priority Summary

| Fix | Effort | Impact | Recommended |
|---|---|---|---|
| Emulator binary path | ~10 lines | Restores broken mojos for all modern SDK users | ✅ Yes — do immediately |
| `MonkeyMojo` `percentMotion` setter | 1 line | Fixes silent monkey test misconfiguration | ✅ Yes — trivial |
| `MonkeyRunnerMojo` discarded substring | 1 line | Fixes test identifier naming | ✅ Yes — trivial |
| `LintMojo` duplicate `@Parameter` keys | 2 lines | Fixes `enableClasspath` / `enableLibraries` config | ✅ Yes — trivial |
| `GenerateSourcesMojo` double extract | 1 line | Removes redundant/potentially failing call | ✅ Yes — trivial |
| `ApkMojo` duplicate builder call | 1 line | Removes redundant aapt invocation | ✅ Yes — trivial |
| Signing stub (AUTO + release) | ~100–150 lines | Enables proper release builds | ✅ Yes — medium effort, high value |
| AAB output | 2–3 new classes | Required for Play Store uploads | ⚠️ Large effort, but necessary for modern use |
| `LintMojo` `--sources`/`--classpath`/`--libraries` | ~20 lines | Restores documented lint features | ✅ Yes — low effort |
| NDK `.so` in AAR/APKLIB | Medium | Fixes native library packaging | ✅ Yes if NDK is in scope |
| `ManifestMergerMojo` null coordinates | ~10 lines | Fixes library manifest merging | ✅ Yes |
| `AndroidSdk` SDK major version | ~20 lines | Fixes version detection for new cmdline-tools layout | ✅ Yes |
