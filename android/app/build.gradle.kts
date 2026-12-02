import com.android.build.api.variant.impl.VariantOutputImpl
import groovy.json.JsonSlurper
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Properties

val appVersionFile = rootProject.file("../version.json")
val appVersionData = JsonSlurper().parse(appVersionFile) as Map<*, *>
val appVersionName = appVersionData["version"]?.toString()
    ?.takeIf { Regex("""^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$""").matches(it) }
    ?: error("version.json must contain a valid MAJOR.MINOR.PATCH version")
val appVersionCode = (appVersionData["build"] as? Number)?.toInt()
    ?.takeIf { it > 0 }
    ?: error("version.json must contain a positive integer build number")

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.kapt")
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.isFile) {
        keystorePropertiesFile.inputStream().use(::load)
    }
}
val hasReleaseKeystore = keystorePropertiesFile.isFile

android {
    namespace = "com.lanphotonas.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lanphotonas.app"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true

        ndk {
            // CameraX and the bundled ML Kit model are only shipped for
            // modern 64-bit physical phones.
            abiFilters.clear()
            abiFilters.add("arm64-v8a")
        }
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(requireNotNull(keystoreProperties["storeFile"]).toString())
                storePassword = requireNotNull(keystoreProperties["storePassword"]).toString()
                keyAlias = requireNotNull(keystoreProperties["keyAlias"]).toString()
                keyPassword = requireNotNull(keystoreProperties["keyPassword"]).toString()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main").assets.srcDir("../../shared/i18n")
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/*.kotlin_module",
            "/META-INF/LICENSE*",
            "/META-INF/NOTICE*",
            "/META-INF/DEPENDENCIES",
            "/META-INF/INDEX.LIST",
            "/META-INF/versions/9/previous-compilation-data.bin",
            "/META-INF/versions/9/OSGI-INF/MANIFEST.MF",
        )
    }
}

// Date is evaluated when Gradle configures each build, so archived APKs are
// naturally separated by build day. versionName is read from the concrete
// VariantOutput below instead of being duplicated in the filename rule.
val apkBuildDate = LocalDate.now(ZoneId.systemDefault())
    .format(DateTimeFormatter.BASIC_ISO_DATE)

androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val configuredVersion = output.versionName.orNull
                ?: android.defaultConfig.versionName
                ?: "unknown"
            val buildTypeSuffix = if (variant.buildType == "debug") {
                "_debug"
            } else {
                ""
            }
            val outputFileName =
                "LanPhotoNAS_v${configuredVersion}_${apkBuildDate}${buildTypeSuffix}.apk"
            (output as? VariantOutputImpl)?.outputFileName?.set(outputFileName)
        }
    }
}

kapt {
    correctErrorTypes = true
}

dependencies {
    val composeUiVersion = "1.7.3"
    val composeMaterial3Version = "1.3.0"
    val lifecycleVersion = "2.8.6"

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycleVersion")

    implementation("androidx.compose.ui:ui:$composeUiVersion")
    implementation("androidx.compose.foundation:foundation:$composeUiVersion")
    implementation("androidx.compose.material3:material3:$composeMaterial3Version")
    implementation("androidx.compose.material:material-icons-core:$composeUiVersion")
    implementation("androidx.compose.material:material-icons-extended:$composeUiVersion")
    implementation("androidx.compose.ui:ui-tooling-preview:$composeUiVersion")
    debugImplementation("androidx.compose.ui:ui-tooling:$composeUiVersion")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")

    implementation("androidx.work:work-runtime-ktx:2.9.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}

