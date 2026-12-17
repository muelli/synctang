// SPDX-License-Identifier: AGPL-3.0-or-later
plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 has Kotlin built in, so there is no kotlin-android plugin; the Compose compiler is a plugin of its own,
    // and its version is the Kotlin version.
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.cyclonedx.bom") version "2.3.1" apply false
}
