// Pure Kotlin/JVM: no Android dependency, so the same rendering code runs on the phone,
// in Android Studio previews, in the desktop previewer and in unit tests.
plugins {
    alias(libs.plugins.kotlin.jvm)
    // src/testFixtures: desktop fonts, shared by the core tests and glyph-preview (never in the app).
    `java-test-fixtures`
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // JSON tree API only (no compiler plugin): the open design format.
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

tasks.test {
    // ./gradlew :glyph-core:test -Pforks=3 runs the test classes in three processes at once.
    maxParallelForks = (findProperty("forks") as String?)?.toInt() ?: 1
    // ./gradlew :glyph-core:test -Psnapshot.record rewrites the golden snapshots.
    systemProperty("snapshot.record", project.hasProperty("snapshot.record"))
    systemProperty("snapshot.dir", layout.projectDirectory.dir("src/test/snapshots").asFile.absolutePath)
    // Optional folder of real ringtones pulled from a phone (not in git): GLYPH_SAMPLE_DIR=... ./gradlew :glyph-core:test
    providers.environmentVariable("GLYPH_SAMPLE_DIR").orNull?.let { environment("GLYPH_SAMPLE_DIR", it) }
}
