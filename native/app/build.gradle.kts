// WalkerLab native: one Kotlin/Compose app, two builds - "tv" (Android TV, leanback launcher) and
// "phone" - with the same package ids as the Expo apps so they install over them. Signed with the
// upload key from ~/.gradle/gradle.properties when it's there.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.jaso1000.walkerlab"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.jaso1000.walkerlab"
        minSdk = 24
        targetSdk = 36
        versionCode = 22
        versionName = "2.15.1"
    }

    flavorDimensions += "device"
    productFlavors {
        create("tv") {
            dimension = "device"
            applicationIdSuffix = ".tv"
            buildConfigField("boolean", "TV", "true")
            resValue("string", "app_name", "WalkerLab TV")
        }
        create("phone") {
            dimension = "device"
            buildConfigField("boolean", "TV", "false")
            resValue("string", "app_name", "WalkerLab")
        }
    }

    signingConfigs {
        create("release") {
            val p = project.properties
            if (p["WALKERLAB_UPLOAD_STORE_FILE"] != null) {
                storeFile = file(p["WALKERLAB_UPLOAD_STORE_FILE"] as String)
                storePassword = p["WALKERLAB_UPLOAD_STORE_PASSWORD"] as String
                keyAlias = p["WALKERLAB_UPLOAD_KEY_ALIAS"] as String
                keyPassword = p["WALKERLAB_UPLOAD_KEY_PASSWORD"] as String
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (project.properties["WALKERLAB_UPLOAD_STORE_FILE"] != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        // java.time on Android 7 (API 24-25).
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // ScreensTest runs the real app against a made-up server, without a device.
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2g"
            it.maxParallelForks = 4
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("shots", layout.buildDirectory.dir("shots").get().asFile.path)
        }
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    val composeBom = platform("androidx.compose:compose-bom:2025.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.12.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.core:core-ktx:1.17.0")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")

    // Named so Gradle 9.3 can resolve the test classpath (it trips over the old constraint otherwise).
    testImplementation("org.jetbrains.kotlin:kotlin-stdlib-jdk7:2.3.21")
    testImplementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.3.21")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test:core:1.7.0")
}
