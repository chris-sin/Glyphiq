// Desktop previewer and exporter. Renders the same glyph-core scenes the phone runs.
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":glyph-core"))
    implementation(testFixtures(project(":glyph-core"))) // desktop fonts
}

application {
    mainClass.set("com.glyphiq.preview.MainKt")
}

tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}

// ./gradlew exportGlyphPreviews -> build/glyph-previews/<device>/<scene>.{png,gif}
tasks.register<JavaExec>("exportGlyphPreviews") {
    group = "glyph"
    description = "Render every scene on every device profile to PNG + GIF"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set(application.mainClass)
    args("export", rootProject.layout.buildDirectory.dir("glyph-previews").get().asFile.absolutePath)
    systemProperty("java.awt.headless", "true")
}

// ./gradlew exportToyIcons -> app/src/main/res/drawable/toy_preview_<scene>.xml (Nothing's 512px spec)
tasks.register<JavaExec>("exportToyIcons") {
    group = "glyph"
    description = "Generate Glyph Toy preview drawables from the scenes"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set(application.mainClass)
    args("toy-icons", rootProject.layout.projectDirectory.dir("app/src/main/res/drawable").asFile.absolutePath)
    systemProperty("java.awt.headless", "true")
}

// ./gradlew exportLightGallery [-Pgallery=<file>] -> tmp/light-gallery.html (scripts/light-gallery.sh)
tasks.register<JavaExec>("exportLightGallery") {
    group = "glyph"
    description = "Write one HTML page playing every light on every phone"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set(application.mainClass)
    args("gallery", rootProject.layout.projectDirectory.file(providers.gradleProperty("gallery").orElse("tmp/light-gallery.html")).get().asFile.absolutePath)
    systemProperty("java.awt.headless", "true")
}
