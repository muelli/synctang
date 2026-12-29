// SPDX-License-Identifier: AGPL-3.0-or-later
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.cyclonedx.bom")
}

android {
    namespace = "com.github.muelli.synctang"
    // 37.1 is what the current Compose libraries are built against.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.github.muelli.synctang"

        // minSdk 31: KeyProperties.PURPOSE_AGREE_KEY, which the whole
        // design rests on, was added in API 31. There is no fallback
        // worth having: without it the key holder's scalar would have
        // to leave the Keystore, which is exactly what this app exists
        // to avoid.
        minSdk = 31
        targetSdk = 37

        // versionCode must stay monotonic even when built from a source
        // tarball with no .git directory, which is how F-Droid builds.
        // Preference order: git history, then a committed VERSION file
        // at the repository root, then fail loudly. There is
        // deliberately no numeric default: shipping 1 because git
        // happened to be absent silently breaks updates for everyone
        // who already installed the app.
        val repoRoot = rootProject.projectDir.parentFile

        val gitVersionCount = try {
            providers.exec {
                commandLine("git", "rev-list", "--count", "HEAD")
                workingDir = repoRoot
                isIgnoreExitValue = true
            }.standardOutput.asText.get().trim().toIntOrNull()
        } catch (e: Exception) {
            null
        }

        val versionFile = repoRoot.resolve("VERSION")
        val fileVersionCount = if (versionFile.exists()) {
            versionFile.readText().trim().removePrefix("v").removeSuffix("-dirty").toIntOrNull()
        } else {
            null
        }

        versionCode = gitVersionCount ?: fileVersionCount ?: error(
            "Cannot determine versionCode: no git history and no VERSION file at the " +
                "repository root. Write the build's version number to VERSION."
        )
        // A build that is not of a release tag says so in its version name ("302-rc"), so that
        // the F-Droid client shows a release candidate as one and never mistakes it for the
        // release it suggests. The publish workflow passes -Psynctang.releaseCandidate=true for
        // every build that is not of a v<versionCode> tag; any other build is plain.
        val releaseCandidate = providers.gradleProperty("synctang.releaseCandidate")
            .map { it == "true" }.getOrElse(false)
        versionName = versionCode.toString() + if (releaseCandidate) "-rc" else ""

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    buildTypes {
        // -Psynctang.noBiometric=true builds an app whose key is not
        // gated behind a biometric prompt, so that the unlock flow can
        // be driven end to end by an automated test on an emulator,
        // which cannot present a fingerprint. It is a testing
        // affordance and nothing else.
        //
        // It is honoured in debug builds only. The release branch below
        // hardcodes false regardless of what the property says, so
        // there is no combination of flags that produces a release APK
        // whose disk-unlocking key can be used without authentication.
        // The app checks BuildConfig.DEBUG as well at the point of use,
        // so removing that guard takes two deliberate edits, not one.
        val noBiometric = (findProperty("synctang.noBiometric") as String?)?.toBoolean() ?: false

        // -Psynctang.cameraAtOnce=false keeps the pairing screen from asking for the camera by itself, so that the
        // permission dialog does not take the keys of an instrumented test that opens the app unpaired. The emulator
        // workflow passes it; a release build always asks.
        val cameraAtOnce = (findProperty("synctang.cameraAtOnce") as String?)?.toBoolean() ?: true

        getByName("debug") {
            buildConfigField("boolean", "NO_BIOMETRIC", noBiometric.toString())
            buildConfigField("boolean", "CAMERA_AT_ONCE", cameraAtOnce.toString())
            // A different application id, so that a debug build installs next to
            // the release from the F-Droid repository instead of replacing it
            // (Android refuses to replace an app with one signed by another key,
            // and removing the release deletes its Keystore key and its pairing).
            applicationIdSuffix = ".debug"
        }
        release {
            buildConfigField("boolean", "NO_BIOMETRIC", "false")
            buildConfigField("boolean", "CAMERA_AT_ONCE", "true")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        abortOnError = false
    }
    packaging {
        // The gomobile .aar ships its own copies; nothing else in the
        // build supplies these, so a clash here means a duplicated
        // dependency rather than something to merge.
        resources.excludes += "META-INF/*.kotlin_module"
        // Compresses the native libraries in the APK. One APK carries the gomobile library for four ABIs,
        // about 12 MB each, which is most of the download; compressed they are about half that. The price
        // is that Android unpacks the one it needs at install. With all four in the APK that still leaves
        // less on the phone than before.
        // Asked for by f-droid.org's reviewers, who count the download.
        jniLibs.useLegacyPackaging = true
    }
}

// Build the gomobile .aar that carries mrcore, the MR-1 wire format and
// the relay transport. The flags live in scripts/gomobile-bind.sh so
// that a local build, this task and CI all run the same command.
//
// Pass -Psynctang.goMobileTarget=android/amd64 to build only what an
// x86_64 emulator needs; the default builds every Android ABI, which is
// what a release must ship.
val goMobileAar = layout.projectDirectory.file("libs/synctang.aar")

// -Psynctang.goMobilePrebuilt=true says that libs/synctang.aar was already made (scripts/gomobile-bind.sh), and
// that this build is not to make it. f-droid.org builds the Go toolchain from source in the recipe and makes the
// library there, where the toolchain is on the path; Gradle, which runs in another process, does not see it.
val goMobilePrebuilt = (findProperty("synctang.goMobilePrebuilt") as String?)?.toBoolean() ?: false
if (goMobilePrebuilt && !goMobileAar.asFile.exists()) {
    throw GradleException("-Psynctang.goMobilePrebuilt=true, but ${goMobileAar.asFile} does not exist: run scripts/gomobile-bind.sh first")
}

tasks.register<Exec>("buildGoMobile") {
    onlyIf { !goMobilePrebuilt }
    val repoRoot = rootProject.projectDir.parentFile
    val target = (findProperty("synctang.goMobileTarget") as String?) ?: "android"

    inputs.dir(repoRoot.resolve("mobile"))
    inputs.dir(repoRoot.resolve("mrcore"))
    inputs.file(repoRoot.resolve("go.mod"))
    inputs.property("target", target)
    outputs.file(goMobileAar)

    workingDir = repoRoot
    commandLine("sh", "scripts/gomobile-bind.sh", goMobileAar.asFile.absolutePath, target)
}

// The MR-1 fixed vectors are the same file mrcore's Go tests use. Putting testdata/ into the test APK's assets,
// rather than transcribing the numbers into Kotlin, is what makes the instrumented test a check against the
// project's vectors instead of against itself. (testdata/ holds that one file.)
androidComponents {
    onVariants { variant ->
        variant.androidTest?.sources?.assets?.addStaticSourceDirectory(
            rootProject.projectDir.parentFile.resolve("testdata").absolutePath,
        )
    }
}

tasks.configureEach {
    if (name.startsWith("preBuild") || name.startsWith("compile") || name.startsWith("collect")) {
        dependsOn("buildGoMobile")
    }
}

// CommandNamesInStringsTest reads the shipped strings, so a change to them has to
// rerun the unit tests rather than be skipped as up to date.
tasks.withType<Test>().configureEach {
    inputs.file(layout.projectDirectory.file("src/main/res/values/strings.xml"))
}

dependencies {
    implementation(fileTree("libs") { include("*.jar", "*.aar") })

    implementation("androidx.core:core-ktx:1.20.0")
    // BiometricPrompt needs a FragmentActivity, so MainActivity is one.
    implementation("androidx.fragment:fragment-ktx:1.9.2")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // Material3 no longer brings the icons; the five the app uses are all in the core set.
    implementation("androidx.compose.material:material-icons-core")

    // BiometricPrompt, the user-visible half of the gate in front of
    // the Keystore key.
    implementation("androidx.biometric:biometric:1.4.0")

    // EncryptedSharedPreferences for the pairing record. Nothing secret
    // is in there (the secret never leaves the Keystore), but the
    // machine's identity should not be trivially rewritable by another
    // app on a rooted phone.
    implementation("androidx.security:security-crypto:1.1.0")

    // QR pairing: CameraX for the preview and frame analysis, ZXing
    // (Apache-2.0, no Play Services, no ML Kit) for the decoding.
    val cameraxVersion = "1.7.0"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
    // Compose UI tests, for the keyboard navigation the desktop-mode
    // support rests on: focus order and key handling are only really
    // checkable by pressing the keys.
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// SBOM scope: the dependencies that actually ship in the artefact being
// described. Left to itself the plugin walks every configuration Gradle
// knows about, which puts Espresso and the Compose test libraries in an
// SBOM for an APK that does not contain them.
tasks.named<org.cyclonedx.gradle.CycloneDxTask>("cyclonedxBom") {
    setIncludeConfigs(
        listOf(providers.gradleProperty("synctang.sbomConfig").getOrElse("releaseRuntimeClasspath")),
    )
}
