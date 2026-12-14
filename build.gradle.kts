import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.3"
}

// Η έκδοση βρίσκεται σε ένα μόνο σημείο: Version.kt
val appVersion: String = Regex("APP_VERSION\\s*=\\s*\"([0-9.]+)\"")
    .find(file("src/main/kotlin/gr/budget5030/desktop/Version.kt").readText())!!.groupValues[1]

group = "gr.budget5030"
version = appVersion

kotlin { jvmToolchain(17) }

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // Dispatchers.Main για το παράθυρο (Swing)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation(compose.desktop.uiTestJUnit4)
}

tasks.test {
    // Οι εικόνες του τεστ οθονών γράφονται εδώ
    systemProperty("screens.dir", layout.buildDirectory.dir("screens").get().asFile.absolutePath)
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL; showStandardStreams = true }
}

compose.desktop {
    application {
        mainClass = "gr.budget5030.desktop.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "Budget503020"
            packageVersion = appVersion
            description = "Budget 50-30-20"
            vendor = "Periklis Didaskalou"
            copyright = "© 2026 Periklis Didaskalou"
            includeAllModules = true
            windows {
                iconFile.set(project.file("icons/icon.ico"))
                menuGroup = "Budget 50-30-20"
                shortcut = true
                menu = true
                perUserInstall = true
                dirChooser = true
                // Σταθερό: έτσι κάθε νέα έκδοση αντικαθιστά την παλιά
                upgradeUuid = "6f1c2a4e-8d3b-4c7a-9e21-503020b0d6e1"
            }
            macOS {
                iconFile.set(project.file("icons/icon.icns"))
                bundleID = "gr.budget5030.desktop"
                dockName = "Budget503020"
            }
            linux {
                iconFile.set(project.file("icons/icon.png"))
                packageName = "budget503020"
                debMaintainer = "pdidaskalou@users.noreply.github.com"
                menuGroup = "Office"
                shortcut = true
                appCategory = "Office"
            }
        }
    }
}
