import java.util.Properties
import org.gradle.process.ExecOperations

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.aboutlibraries)
}

// one version for the whole app, in version.properties
val appVersion: String = Properties().apply { rootProject.file("version.properties").reader().use(::load) }
    .getProperty("version")

// release signing; keystore.properties is not in git (see docs/development.md)
val keystore: Properties? = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.reader().use(::load) } }

// scripts/screenshots.sh installs its own copy of the app next to the user's
val isForScreenshots = providers.gradleProperty("yominyan.screenshots").isPresent

/** 1.2.3 becomes 1_002_003, so every release has a larger code than the one before. */
fun versionCodeOf(version: String): Int {
    val (major, minor, patch) = version.split(".").map(String::toInt)
    require(minor < 1000 && patch < 1000) { "minor and patch must stay below 1000: $version" }
    return major * 1_000_000 + minor * 1_000 + patch
}

android {
    namespace = "io.github.kraxen72.yominyan"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    // pinned to the installed build tools so the build downloads nothing licence-gated
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "io.github.kraxen72.yominyan"
        minSdk = 26
        targetSdk = 37
        versionCode = versionCodeOf(appVersion)
        versionName = appVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (isForScreenshots) applicationIdSuffix = ".screenshots"
        }
        release {
            // without keystore.properties the release APK comes out unsigned
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

    // fixture dictionaries are shared by the JVM and the instrumented tests
    sourceSets {
        getByName("test").kotlin.directories.add("src/sharedTest/java")
        getByName("androidTest").kotlin.directories.add("src/sharedTest/java")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test -> test.systemProperty("robolectric.graphicsMode", "NATIVE") }
        }
    }

    // the APK carries no list of dependencies that only Google can read, as F-Droid asks
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

kotlin {
    jvmToolchain(17)
}

// lists the libraries in the APK for About; their license texts come from the licenses/ folder
aboutLibraries {
    // license texts come from licenses/, so the build needs no network
    offlineMode = true
    // code Gradle does not know about: Yomitan, the libraries in web/package.json, and the icons
    collect { configPath = file("aboutlibraries") }
    export {
        excludeFields.addAll("developers", "funding", "description", "scm", "organization")
    }
    license {
        // a new license fails the build until its text is added to licenses/ and to AboutScreen.kt
        strictMode = com.mikepenz.aboutlibraries.plugin.StrictMode.FAIL
        allowedLicenses.addAll("Apache-2.0", "GPL-3.0-or-later")
        allowedLicensesMap = mapOf(
            "BSD-3-Clause" to listOf("androidx.datastore:datastore-preferences-external-protobuf"),
            "ISC" to listOf("lucide:lucide"),
            "MIT" to listOf("npm:hangul-js", "npm:kanji-processor"),
        )
    }
    library {
        duplicationMode = com.mikepenz.aboutlibraries.plugin.DuplicateMode.MERGE
        duplicationRule = com.mikepenz.aboutlibraries.plugin.DuplicateRule.SIMPLE
    }
}

// JVM tests need the SQLite build for computers
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    resolutionStrategy.dependencySubstitution {
        val jvmSqlite = "androidx.sqlite:sqlite-bundled-jvm:${libs.versions.sqlite.get()}"
        substitute(module("androidx.sqlite:sqlite-bundled-android")).using(module(jvmSqlite))
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.sqlite)
    implementation(libs.androidx.sqlite.bundled)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.reorderable)
    implementation(libs.upside.compose)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

/** Builds the results page from web/ and the Yomitan submodule into the app's assets. */
abstract class BuildWebBundle @Inject constructor(private val exec: ExecOperations) : DefaultTask() {

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val lockFile: RegularFileProperty

    @get:Internal
    abstract val webDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun build() {
        // npm writes this copy of the lock file after an install
        val installed = webDirectory.file("node_modules/.package-lock.json").get().asFile
        if (!installed.exists() || installed.lastModified() < lockFile.get().asFile.lastModified()) npm("ci")
        npm("run", "build")
    }

    private fun npm(vararg arguments: String) {
        exec.exec {
            workingDir = webDirectory.get().asFile
            commandLine("npm", *arguments)
        }
    }
}

val yomitanSources = rootProject.fileTree("third_party/yomitan/ext") {
    include("js/**", "css/**", "images/**", "templates-display.html")
}

val buildWebBundle = tasks.register<BuildWebBundle>("buildWebBundle") {
    group = "build"
    description = "Bundles web/ and Yomitan's lookup and rendering code into the app's assets."
    webDirectory.set(rootProject.layout.projectDirectory.dir("web"))
    sources.from(rootProject.fileTree("web") { include("src/**", "index.html", "build.js", "package.json") }, yomitanSources)
    lockFile.set(rootProject.file("web/package-lock.json"))
    output.set(layout.projectDirectory.dir("src/main/assets/web"))
}

tasks.named("preBuild") { dependsOn(buildWebBundle) }

/** Copies Yominyan's license and the third-party licenses into the APK's `licenses/` assets. */
abstract class CollectLicenses : DefaultTask() {

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val licenses: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun collect() {
        val target = output.get().asFile.resolve("licenses")
        target.deleteRecursively()
        target.mkdirs()
        licenses.forEach { it.copyTo(target.resolve(it.name)) }
    }
}

val collectLicenses = tasks.register<CollectLicenses>("collectLicenses") {
    licenses.from(rootProject.file("LICENSE"), rootProject.fileTree("licenses"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(collectLicenses, CollectLicenses::output)
    }
}
