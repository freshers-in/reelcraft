// Top-level build file. Plugins are declared here and applied in the modules that need them.
plugins {
    alias(libs.plugins.android.application) apply false
    // AGP 9 provides built-in Kotlin. Declaring KGP here (without applying it) pins the
    // Kotlin compiler version used by the app module to the one in the version catalog.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
