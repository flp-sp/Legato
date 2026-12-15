import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.0.20"
    id("org.jetbrains.compose") version "1.7.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.20"
}

group = "dev.legato"
version = "0.1.0"

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

tasks.withType<JavaCompile> {
    sourceCompatibility = "17"
    targetCompatibility = "17"
}

val os: org.gradle.internal.os.OperatingSystem = org.gradle.internal.os.OperatingSystem.current()
val fxClassifier = when {
    os.isWindows -> "win"
    os.isLinux -> "linux"
    os.isMacOsX -> "mac"
    else -> "linux"
}
val fxVersion = "22.0.2"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    // Rede (manifest/health/download/upload) - mesmo cliente HTTP do Android
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")

    // Banco local (espelho do manifesto / estado local)
    implementation("org.xerial:sqlite-jdbc:3.46.1.3")

    // Reprodução de áudio local (JavaFX Media; empacotado pelo jpackage)
    implementation("org.openjfx:javafx-base:$fxVersion:$fxClassifier")
    implementation("org.openjfx:javafx-graphics:$fxVersion:$fxClassifier")
    implementation("org.openjfx:javafx-media:$fxVersion:$fxClassifier")
}

compose.desktop {
    application {
        mainClass = "dev.legato.desktop.MainKt"

        nativeDistributions {
            // Linux: deb + rpm (o zip final é montado pelo CI). Windows: app image zipado pelo CI.
            targetFormats(TargetFormat.Deb, TargetFormat.Rpm, TargetFormat.AppImage)
            packageName = "Legato"
            packageVersion = project.version.toString()
            description = "Cliente desktop do Legato (player de música pessoal offline-first)"
            vendor = "Legato"

            linux {
                // Ícone opcional: adicionado se existir em desktop/src/main/resources/icon.png
                packageName = "legato"
                debPackageVersion = project.version.toString()
                rpmPackageVersion = project.version.toString()
                appCategory = "AudioVideo"
                menuGroup = "AudioVideo"
                shortcut = true
            }
            windows {
                menuGroup = "Legato"
                shortcut = true
                // upgradeUuid fixo para permitir atualizações futuras do instalador Windows
                upgradeUuid = "9f6f5a7e-7d4e-4e6a-9b6b-6a8e8f4d2c10"
            }
        }
    }
}
