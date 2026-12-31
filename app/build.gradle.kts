import java.time.Duration

plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
    alias(libs.plugins.kover)
}

/** Builds the core: for the phone, for this computer for tests, or the Kotlin code for it. */
abstract class Rust @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal
    abstract val crate: DirectoryProperty

    @get:Input
    abstract val command: ListProperty<String>

    @get:Input
    abstract val environment: MapProperty<String, String>

    /** Folders under other names, "from=to": the library must not depend on where it was built, F-Droid compares its own with ours byte by byte. */
    @get:Input
    abstract val hidden: ListProperty<String>

    /** Looks the result over: "{out}" is where it lies. */
    @get:Input
    abstract val check: ListProperty<String>

    @get:OutputDirectory
    abstract val out: DirectoryProperty

    @TaskAction
    fun build() {
        val to = out.get().asFile
        to.deleteRecursively()
        to.mkdirs()
        exec.exec {
            workingDir(crate)
            environment(this@Rust.environment.get())
            if (hidden.get().isNotEmpty()) {
                // TARGET_CFLAGS is split at spaces: the build would stop later with a strange message.
                check(hidden.get().none { ' ' in it }) { "Put the sources and the cargo folders on a path without spaces" }
                environment("CARGO_ENCODED_RUSTFLAGS", hidden.get().joinToString("\u001f") { "--remap-path-prefix=$it" })
                environment("TARGET_CFLAGS", hidden.get().joinToString(" ") { "-ffile-prefix-map=$it" })
            }
            commandLine(command.get().map { it.replace("{out}", to.path) })
        }
        if (check.get().isNotEmpty()) exec.exec { commandLine(check.get().map { it.replace("{out}", to.path) }) }
    }
}

val ndk = "30.0.16248370"
val host = layout.buildDirectory.dir("rust/host")

/** The newest built-in Tor bridges in every package. F-Droid builds with `keepBridges`: its package must repeat ours. */
val bridges = tasks.register<Exec>("bridges") {
    val keep = providers.gradleProperty("keepBridges")
    workingDir = rootDir
    commandLine("python3", "core/tools/bridges.py")
    onlyIf("keepBridges is not set") { !keep.isPresent }
}

val target = providers.environmentVariable("CARGO_TARGET_DIR").orElse(rootDir.resolve("target").path)

fun rust(name: String, setup: Rust.() -> Unit) = tasks.register<Rust>(name) {
    crate = rootProject.layout.projectDirectory.dir("core/crates/bridge")
    sources.from(
        rootProject.files("core/rust-toolchain.toml", "tools/arm64.py", "core/Cargo.toml", "core/Cargo.lock"),
        rootProject.fileTree("core/crates"),
        rootProject.fileTree("core/vendor"),
    )
    environment.put("CARGO_TARGET_DIR", target)
    setup()
}

val phone = rust("rustPhone") {
    dependsOn(bridges)
    environment.put("ANDROID_NDK_HOME", androidComponents.sdkComponents.sdkDirectory.map { "$it/ndk/$ndk" })
    hidden.add(providers.environmentVariable("CARGO_HOME").orElse(System.getProperty("user.home") + "/.cargo").map { "$it=/cargo" })
    hidden.add("${rootDir.path}=/app")
    hidden.add(target.map { "$it=/target" })
    // The second instruction set is for old 32-bit phones, the third for the emulator on a computer.
    command = listOf("sh", "-c", "rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android && " +
        "cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 --platform 29 -o \"\$0\" build --release --locked", "{out}")
    // Tests run on x86_64 and do not see a mistake that the compiler makes for the phone.
    check = androidComponents.sdkComponents.sdkDirectory.map {
        val dump = "$it/ndk/$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-objdump"
        listOf("python3", rootDir.resolve("tools/arm64.py").path, dump, "{out}/arm64-v8a/libmsgr.so")
    }
}

/** The core with networking for tests: only for tests on this computer. */
val here = rust("rustHere") {
    environment.put("CARGO_PROFILE_DEV_DEBUG", "0")
    command = listOf("sh", "-c", "cargo build --locked --features testnet && cp \"\$CARGO_TARGET_DIR/debug/libmsgr.so\" \"\$0\"", "{out}")
}

val bridge = rust("rustBridge") {
    dependsOn(here)
    val built = here.flatMap { it.out.file("libmsgr.so") }.map { it.asFile.path }
    command = built.map {
        listOf("cargo", "run", "--locked", "-q", "--features", "uniffi/cli", "--bin", "uniffi-bindgen", "--", "generate",
            "--library", it, "--language", "kotlin", "--no-format", "--out-dir", "{out}")
    }
}

kotlin { compilerOptions { allWarningsAsErrors = true } }

android {
    namespace = "com.pwnall.pwnger"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildToolsVersion = "37.0.0"
    ndkVersion = ndk
    defaultConfig {
        applicationId = "com.pwnall.pwnger"
        minSdk = 29
        targetSdk = 37
        versionCode = 3
        versionName = "0.1.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The core is built only for these. Without this list another phone would get an app without the core.
        ndk.abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            vcsInfo.include = false // the build must come out the same from any copy of the sources
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "rules.pro")
        }
    }
    buildFeatures { buildConfig = false }
    // Encrypted for Google, so nobody else could check what is inside; F-Droid refuses such packages.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    // Android can run the bridge program only from an unpacked package.
    packaging { jniLibs.useLegacyPackaging = true }
    // The emoji of the program: one file, and it is read where it lies.
    sourceSets["main"].assets.directories += rootProject.file("core/crates/emoji/font").path
    androidResources {
        noCompress += "ttf"
        generateLocaleConfig = true
        // A new language is a new folder: core/docs/translation.md.
        localeFilters += "en"
        localeFilters += file("src/main/res").list()!!.filter { it.startsWith("values-") && it != "values-night" }.map { it.removePrefix("values-") }
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.inputs.files(here) // a new core means the tests run again
                it.systemProperty("jna.library.path", host.get().asFile.path)
                it.environment("MSGR_LAB", layout.buildDirectory.dir("lab").get().asFile.path)
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                // Screenshots: ./gradlew testDebugUnitTest -Pshots
                it.systemProperty("roborazzi.test.record", providers.gradleProperty("shots").isPresent)
                it.maxHeapSize = "3g"
                it.maxParallelForks = 3
                // A hung exchange must fail, not wait forever.
                it.timeout = Duration.ofMinutes(8)
                it.testLogging {
                    events("passed", "failed")
                    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                }
            }
        }
    }
    lint {
        warningsAsErrors = true
        // What is not translated yet stays in English; core/tools/words.py says how much of it there is.
        disable += "MissingTranslation"
    }
}

here.configure {
    out = host
    // It writes the list into the sources that this one reads.
    mustRunAfter(bridges)
}

// Each of them may be the first to install the toolchain, and two at once get in each other's way.
phone.configure { mustRunAfter(here, bridge) }

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(phone, Rust::out)
        variant.sources.kotlin?.addGeneratedSourceDirectory(bridge, Rust::out)
    }
}

kover {
    reports {
        filters { excludes { packages("uniffi.msgr") } }
        verify { rule { minBound(90) } }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.activity)
    implementation(libs.camera.camera2)
    implementation(libs.camera.compose)
    implementation(libs.camera.lifecycle)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.core)
    implementation(libs.coroutines)
    implementation(libs.emoji)
    implementation(libs.jna) { artifact { type = "aar" } }
    implementation(libs.lifecycle)
    implementation(libs.media.effect)
    implementation(libs.media.exoplayer)
    implementation(libs.media.muxer)
    implementation(libs.media.transformer)
    implementation(libs.navigation3)
    implementation(libs.shapes)
    implementation(libs.zxing)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.test.manifest)
    testImplementation(libs.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test)
    // The same library with its desktop part: the phone package does not have it.
    testImplementation(libs.jna) { artifact { type = "jar" } }
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
}
