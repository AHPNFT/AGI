plugins {
    kotlin("jvm") version "2.2.0"
    id("org.jetbrains.compose") version "1.8.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.0"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.0"
}

group = "ai.frankenai"
version = "1.8.7"

repositories {
    mavenCentral()
    maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    google()
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.exposed:exposed-core:0.58.0")
    implementation("org.jetbrains.exposed:exposed-jdbc:0.58.0")
    implementation("org.xerial:sqlite-jdbc:3.47.2.0")
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.18.3")
}

compose.desktop {
    application {
        mainClass = "ai.frankenai.desktop.MainKt"

        nativeDistributions {
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.AppImage
            )

            packageName = "frankenAI"
            packageVersion = version.toString()

            windows {
                menuGroup = "frankenAI"
                upgradeUuid = "a1b2c3d4-e5f6-7890-abcd-ef1234567890"
                dirChooser = true
                perUserInstall = true
                iconFile.set(file("src/main/resources/logo.png"))
            }

            linux {}
            macOS {}

            jvmArgs += listOf(
                "-Xmx2G",
                "-Dfile.encoding=UTF-8"
            )
        }
    }
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

val createDistribution by tasks.registering {
    dependsOn("jar")
    group = "distribution"
    description = "Create a distributable directory with all dependencies"

    doLast {
        val distDir = file("dist/frankenAI")
        val libDir = File(distDir, "lib")
        libDir.mkdirs()

        val runtimeClasspath = project.configurations.getByName("runtimeClasspath")
        runtimeClasspath.resolve().forEach { jar ->
            jar.copyTo(File(libDir, jar.name), overwrite = true)
        }

        val appJar = tasks.jar.get().archiveFile.get().asFile
        appJar.copyTo(File(libDir, appJar.name), overwrite = true)

        File(distDir, "frankenAI.bat").writeText("""@echo off
setlocal

set "APP_HOME=%~dp0"

where java >nul 2>&1
if %ERRORLEVEL% EQU 0 (
    set "JAVA_CMD=java"
) else (
    set "JAVA_HOME=%APP_HOME%runtime"
    set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
)

"%JAVA_CMD%" -Xmx2G -Dfile.encoding=UTF-8 -cp "%APP_HOME%lib\*" ai.frankenai.desktop.MainKt

endlocal
""")

        File(distDir, "frankenAI.sh").writeText("""#!/bin/bash
APP_HOME="${'$'}(cd "${'$'}(dirname "${'$'}0")" && pwd)"

if command -v java &> /dev/null; then
    JAVA_CMD="java"
else
    JAVA_HOME="${'$'}APP_HOME/runtime"
    JAVA_CMD="${'$'}JAVA_HOME/bin/java"
fi

"${'$'}JAVA_CMD" -Xmx2G -Dfile.encoding=UTF-8 -cp "${'$'}APP_HOME/lib/*" ai.frankenai.desktop.MainKt
""")

        println("Distribution created at: ${distDir.absolutePath}")
    }
}
