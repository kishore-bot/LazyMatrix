import com.vanniktech.maven.publish.AndroidSingleVariantLibrary
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.SourcesJar
import org.gradle.process.ExecOperations
import org.gradle.api.file.FileSystemOperations
import javax.inject.Inject

plugins {
    id("com.android.library") version "9.5.2"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    id("com.vanniktech.maven.publish") version "0.37.0"
}

// Android ABI to Rust target. The library is for ARM64 phones and tablets only.
val gridTargets = mapOf("arm64-v8a" to "aarch64-linux-android")

android {
    namespace = "bot.lazymatrix"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    ndkVersion = "30.0.16248370"
    defaultConfig {
        minSdk = 24
        ndk.abiFilters += gridTargets.keys
        consumerProguardFiles("consumer-rules.pro")
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(platform("androidx.compose:compose-bom:2026.11.01"))
    api("androidx.compose.runtime:runtime")
    api("androidx.compose.ui:ui")
    api("androidx.compose.foundation:foundation")
    api("androidx.compose.animation:animation-core")
    implementation("androidx.compose.runtime:runtime-saveable")
    implementation("net.java.dev.jna:jna:5.19.1") {
        artifact { type = "aar"; extension = "aar" }
    }
}

mavenPublishing {
    configure(AndroidSingleVariantLibrary(JavadocJar.Empty(), SourcesJar.Sources(), "release"))
    // Uploads only. The release is confirmed by hand on central.sonatype.com.
    publishToMavenCentral()
    // Maven Central needs signatures; a local build without a key still works.
    if (providers.gradleProperty("signingInMemoryKey").isPresent) signAllPublications()
    coordinates("io.github.kishore-bot", "lazymatrix", "0.1.4")
    pom {
        name = "LazyMatrix"
        description = "Huge two-axis grids for Jetpack Compose, with a Rust layout engine"
        url = "https://github.com/kishore-bot/LazyMatrix"
        licenses {
            license {
                name = "Apache-2.0"
                url = "https://www.apache.org/licenses/LICENSE-2.0"
            }
        }
        developers {
            developer {
                id = "kishore-bot"
                name = "kishore-bot"
                url = "https://github.com/kishore-bot"
            }
        }
        scm {
            url = "https://github.com/kishore-bot/LazyMatrix"
            connection = "scm:git:https://github.com/kishore-bot/LazyMatrix.git"
            developerConnection = "scm:git:ssh://git@github.com/kishore-bot/LazyMatrix.git"
        }
    }
}

publishing {
    repositories {
        maven {
            name = "Build"
            url = layout.buildDirectory.dir("maven").get().asFile.toURI()
        }
    }
}

abstract class BuildRustGrid @Inject constructor(
    private val exec: ExecOperations,
    private val files: FileSystemOperations
) : DefaultTask() {
    @get:Internal
    abstract val rustSource: DirectoryProperty

    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val rustInputs: ConfigurableFileCollection

    @get:Internal
    abstract val ndk: DirectoryProperty

    @get:Input
    abstract val ndkRevision: Property<String>

    @get:Input
    abstract val architectures: MapProperty<String, String>

    @get:Input
    abstract val minimumApi: Property<Int>

    @get:OutputDirectory
    abstract val libraries: DirectoryProperty

    @get:OutputDirectory
    abstract val bindings: DirectoryProperty

    @get:LocalState
    abstract val cargoTarget: DirectoryProperty

    @TaskAction
    fun build() {
        val os = System.getProperty("os.name").lowercase()
        val host = when {
            os.startsWith("windows") -> "windows-x86_64"
            os.startsWith("mac") -> "darwin-x86_64"
            else -> "linux-x86_64"
        }
        val windows = os.startsWith("windows")
        val clang = ndk.get().file("toolchains/llvm/prebuilt/$host/bin/clang" + if (windows) ".exe" else "").asFile
        check(clang.isFile) { "NDK clang was not found at $clang" }

        val target = cargoTarget.get().asFile

        val targets = architectures.get()
        val sourceRoot = rustSource.get().asFile.absolutePath
        val cargoHome = System.getenv("CARGO_HOME")
            ?: File(System.getProperty("user.home"), ".cargo").absolutePath
        fun cargo(vararg args: String, environmentOverrides: Map<String, String> = emptyMap()) {
            exec.exec {
                workingDir(rustSource.get().asFile)
                executable = "cargo"
                args(args.toList())
                environment("CARGO_TARGET_DIR", target)
                environment(environmentOverrides)
            }
        }

        for (triple in targets.values) {
            val prefix = "CARGO_TARGET_" + triple.uppercase().replace('-', '_')
            cargo(
                "build", "--locked", "--profile", "android", "--lib", "--target", triple,
                environmentOverrides = mapOf(
                    "${prefix}_LINKER" to clang.path,
                    "CARGO_ENCODED_RUSTFLAGS" to listOf(
                        "-Clink-arg=--target=${triple}${minimumApi.get()}",
                        "--remap-path-prefix=$sourceRoot=/lazymatrix/rust",
                        "--remap-path-prefix=$cargoHome=/cargo"
                    ).joinToString("\u001f")
                )
            )
        }
        files.sync {
            into(libraries.get().asFile)
            for ((abi, triple) in targets) {
                from(target.resolve("$triple/android/libgrid_engine.so")) { into(abi) }
            }
        }
        cargo(
            "run", "--locked", "--release", "--features", "bindgen", "--bin", "uniffi-bindgen", "--",
            "generate", libraries.get().file("${targets.keys.first()}/libgrid_engine.so").asFile.path,
            "--language", "kotlin", "--out-dir", bindings.get().asFile.path, "--no-format"
        )
        // UniFFI emits public Kotlin declarations by default. Keep its generated API out
        // of consumer Kotlin source while leaving the JVM visibility required by JNA.
        val generated = bindings.get().file("uniffi/grid_engine/grid_engine.kt").asFile
        val declarations = Regex(
            "(?m)^(?:public )?((?:(?:open|data|sealed|abstract|inline|suspend|enum|annotation|value|fun) )*" +
                "(?:class|interface|object|fun|typealias|val|var) )"
        )
        generated.writeText(declarations.replace(generated.readText()) { match ->
            "internal ${match.groupValues[1]}"
        })
    }
}

val buildRustGrid = tasks.register<BuildRustGrid>("buildRustGrid") {
    rustSource.set(rootProject.layout.projectDirectory.dir("rust"))
    rustInputs.from(
        rootProject.fileTree("rust") { include("Cargo.toml", "Cargo.lock", "src/**") },
        rootProject.layout.projectDirectory.file("rust-toolchain.toml")
    )
    ndk.set(androidComponents.sdkComponents.ndkDirectory)
    ndkRevision.set(android.ndkVersion)
    architectures.set(gridTargets)
    minimumApi.set(android.defaultConfig.minSdk)
    libraries.set(layout.buildDirectory.dir("generated/rust/nativeLibs"))
    bindings.set(layout.buildDirectory.dir("generated/rust/kotlin"))
    cargoTarget.set(layout.buildDirectory.dir("rust-target"))
}

androidComponents.onVariants { variant ->
    variant.sources.kotlin?.addGeneratedSourceDirectory(buildRustGrid, BuildRustGrid::bindings)
    variant.sources.jniLibs?.addGeneratedSourceDirectory(buildRustGrid, BuildRustGrid::libraries)
}
