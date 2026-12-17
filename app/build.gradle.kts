import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release-Signing wird NICHT im Repo abgelegt. Die Werte kommen wahlweise aus
// Umgebungsvariablen oder aus einer lokalen, nicht versionierten keystore.properties-Datei
// neben diesem build.gradle.kts. Fehlen sie, bricht jeder Release-Build ab (siehe
// verifyReleaseSigning unten) – früher wurde still mit dem Debug-Key signiert, und ein so
// signiertes APK ließe sich später weder sauber updaten noch von einer echten Version unterscheiden.
// Debug-Builds laufen weiterhin ohne Secrets.
val keystorePropertiesFile = rootProject.file("app/keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

fun releaseSigningValue(key: String): String? =
    System.getenv(key)?.takeIf { it.isNotBlank() }
        ?: keystoreProperties.getProperty(key)?.takeIf { it.isNotBlank() }

val releaseStorePath = releaseSigningValue("GALERIE_KEYSTORE_PATH")
val releaseStorePassword = releaseSigningValue("GALERIE_KEYSTORE_PASSWORD")
val releaseKeyAlias = releaseSigningValue("GALERIE_KEY_ALIAS")
val releaseKeyPassword = releaseSigningValue("GALERIE_KEY_PASSWORD")
val hasReleaseSigningSecrets = listOf(
    releaseStorePath,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword
).all { !it.isNullOrBlank() }

android {
    namespace = "de.ble1st.galerie"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "de.ble1st.galerie"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    if (hasReleaseSigningSecrets) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
            if (hasReleaseSigningSecrets) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        // Für BuildConfig.DEBUG: FLAG_SECURE gilt nur in Release-Builds (siehe MainActivity).
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// Bricht Release-Builds ohne Signing-Secrets ab, statt still auf die Debug-Signatur zurückzufallen.
// Als Task statt als Fehler zur Konfigurationszeit, damit assembleDebug/Tests ohne Secrets laufen.
val verifyReleaseSigning = tasks.register("verifyReleaseSigning") {
    group = "verification"
    description = "Prüft, dass die Release-Signing-Secrets gesetzt sind."
    // Als lokale Kopie erfassen: der doLast-Block darf für den Configuration-Cache keine
    // Referenz auf das Build-Skript selbst halten.
    val signingAvailable = hasReleaseSigningSecrets
    doLast {
        if (!signingAvailable) {
            throw GradleException(
                "Release-Build ohne Signing-Secrets: GALERIE_KEYSTORE_PATH, GALERIE_KEYSTORE_PASSWORD, " +
                    "GALERIE_KEY_ALIAS und GALERIE_KEY_PASSWORD als Umgebungsvariablen oder in " +
                    "app/keystore.properties setzen."
            )
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyReleaseSigning) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.coil.compose)
    implementation(libs.coil.video)
    implementation(libs.androidx.exifinterface)

    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

// Lizenzen: LICENSE und THIRD-PARTY-NOTICES.md aus dem Repo-Wurzelverzeichnis als
// App-Assets bereitstellen (eine einzige Quelle im Repo); der Lizenzbildschirm
// unter Einstellungen zeigt sie an.
val lizenzVerzeichnis = layout.buildDirectory.dir("generated/lizenzen")
val kopiereLizenzen = tasks.register<Copy>("kopiereLizenzen") {
    from(rootProject.rootDir) {
        include("LICENSE", "THIRD-PARTY-NOTICES.md")
    }
    into(lizenzVerzeichnis)
}

android {
    sourceSets.getByName("main") {
        assets.srcDir(lizenzVerzeichnis.get())
    }
}

tasks.named("preBuild") {
    dependsOn(kopiereLizenzen)
}
