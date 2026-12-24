// Android Gradle Plugin 9 compiles Kotlin itself, so there is no org.jetbrains.kotlin.android
// plugin. This picks the Kotlin version; keep it equal to the Compose plugin version below.
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
