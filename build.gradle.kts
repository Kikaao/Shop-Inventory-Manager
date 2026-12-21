import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.2.20"
    id("org.jetbrains.compose") version "1.9.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
}

group = "gr.motobruda"
version = "1.0.0"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.exposed:exposed-core:0.61.0")
    implementation("org.jetbrains.exposed:exposed-jdbc:0.61.0")
    implementation("org.jetbrains.exposed:exposed-java-time:0.61.0")
    implementation("org.xerial:sqlite-jdbc:3.49.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
}

kotlin {
    jvmToolchain(21)
}

compose.desktop {
    application {
        mainClass = "gr.motobruda.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "MotoBruda"
            packageVersion = "1.0.0"
            description = "Stock, invoices and sales for a small shop"
            vendor = "MotoBruda"
            // The installer brings its own small Java, without these the databse doesn't open.
            modules("java.instrument", "java.sql", "jdk.unsupported")

            windows {
                menuGroup = "MotoBruda"
                perUserInstall = true
                shortcut = true
                upgradeUuid = "b3f6f1a2-8c4d-4e5f-9a7b-2d1c3e4f5a6b"
            }
        }
    }
}
