plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.odit.obd"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.odit.obd"
        minSdk = 26
        targetSdk = 36
        versionCode = 23
        versionName = "3.0.1"
    }

    // A fixed key kept in the repo so every build (local or CI) can be
    // installed over the previous one. This is a personal sideloaded app,
    // not a Play Store app.
    signingConfigs {
        create("odit") {
            storeFile = file("odit-sign.jks")
            storePassword = "oditobd123"
            keyAlias = "odit"
            keyPassword = "oditobd123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("odit")
        }
        debug {
            signingConfig = signingConfigs.getByName("odit")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // The screen tests are the slow part: run test classes side by side.
            it.maxParallelForks = (Runtime.getRuntime().availableProcessors() * 3 / 4).coerceIn(1, 4)
            it.maxHeapSize = "1536m"
        }
    }
}

/** Copies the data packs into the assets, under "odit-data". */
abstract class CopyOditData : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val source: DirectoryProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun copy() {
        files.sync {
            from(source) { include("manifest.json", "packs/*.json") }
            into(output.dir("odit-data"))
        }
    }
}

// The data packs (WMI, VIN rules, trouble codes...) live in ../../odit-data so they can also be
// published for download; the same files are bundled into the APK as the offline baseline.
val copyOditData = tasks.register<CopyOditData>("copyOditData") {
    source.set(rootProject.layout.projectDirectory.dir("../odit-data"))
}
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyOditData, CopyOditData::output)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    testImplementation("junit:junit:4.13.2")
    // Real org.json for plain JVM tests (Android's copy is only a stub there).
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    // UI flow test: runs the real app in demo mode on Robolectric and saves screenshots.
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
