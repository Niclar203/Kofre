import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * Own signing key: if firma/firma.properties exists, holding the file name, alias and password (archivo, alias, contrasena) of a
 * .jks key stored in that same folder, the release build is signed with it. Otherwise it is signed with this computer's debug key,
 * which is enough to install it directly. firma/ must never be committed: it is in .gitignore.
 */
val firma = rootProject.file(providers.gradleProperty("firma").orNull ?: "firma/firma.properties")

android {
    namespace = "io.github.niclar203.kofre"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "io.github.niclar203.kofre"
        minSdk = 26
        targetSdk = 37
        versionCode = 29
        versionName = "1.0"
    }

    signingConfigs {
        if (firma.exists()) create("propia") {
            val datos = Properties().apply { firma.inputStream().use { load(it) } }
            storeFile = firma.resolveSibling(datos.getProperty("archivo", "kofre.jks"))
            storePassword = datos.getProperty("contrasena")
            keyAlias = datos.getProperty("alias", "kofre")
            keyPassword = datos.getProperty("contrasena")
        }
    }

    buildTypes {
        release {
            // Removes what is not used (mostly icons). Not obfuscated, so crash reports stay readable.
            isMinifyEnabled = true
            isShrinkResources = true
            // The same code gives the same APK, whatever commit it is built from.
            vcsInfo.include = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("propia") ?: signingConfigs.getByName("debug").also {
                logger.warn("Kofre: no signing key of your own (firma/firma.properties); the release APK is signed with the debug key.")
            }
        }
    }

    // libVLC and FFmpeg are heavy native libraries: one APK per processor type.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    // The language can be changed inside the app: the store must deliver all of them, not just the phone's.
    bundle {
        language {
            enableSplit = false
        }
    }

    buildFeatures {
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        jniLibs {
            pickFirsts += "**/libc++_shared.so"
            // Compresses the .so files inside the APK: much smaller download.
            useLegacyPackaging = true
        }
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.maxHeapSize = "1536m" }
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.media3.session)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.svg)
    implementation(libs.exifinterface)
    implementation(libs.libvlc)
    implementation(libs.ffmpeg.kit)
    implementation(libs.libarchive)
    implementation(libs.commons.compress)
    implementation(libs.xz)
    constraints {
        implementation(libs.fragment) {
            because("a library brings an old version, incompatible with registerForActivityResult")
        }
    }

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.sevenzip.pc)
    testRuntimeOnly(libs.sevenzip.pc.linux)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
