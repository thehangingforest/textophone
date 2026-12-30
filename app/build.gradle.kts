import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.thehangingforest.textophone"
    compileSdk = 33

    defaultConfig {
        applicationId = "io.github.thehangingforest.textophone"
        minSdk = 26
        targetSdk = 33
        versionCode = 4
        versionName = "0.1.3"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_ABI=arm64-v8a"
                cppFlags += ""
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // La lib Rust statique est livree dans jniLibs/ par build-rust.sh ; on
    // empeche AGP de l'empaqueter comme .so (c'est un .a lie par CMake).
    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("src/main/jniLibs")
            assets.srcDirs("src/main/assets")
        }
    }
    packaging {
        jniLibs {
            excludes += setOf("**/*.a", "**/include/**")
        }
    }

    signingConfigs {
        create("release") {
            val ks = rootProject.file("keystore.properties")
            if (ks.exists()) {
                val p = Properties().also { it.load(FileInputStream(ks)) }
                storeFile = rootProject.file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            isShrinkResources = false
            // No keystore in the repo: F-Droid signs the unsigned apk.
            // A local keystore.properties opts into our own signature.
            val ks = rootProject.file("keystore.properties")
            if (ks.exists()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies { /* aucune dependance externe : Kotlin stdlib + android.* uniquement */ }

// F-Droid runs ./gradlew assembleRelease. The static lib is not in git.
tasks.register<Exec>("buildTinyasr") {
    group = "build"
    description = "Compile vendored tinyasr into libtinyasr.a"
    workingDir = rootProject.layout.projectDirectory.asFile
    val ndk = System.getenv("ANDROID_NDK_HOME")
        ?: android.ndkDirectory.absolutePath
    environment("ANDROID_NDK_HOME", ndk)
    commandLine("bash", "build-rust.sh")
    inputs.dir(rootProject.file("third_party/tinyasr/src"))
    inputs.file(rootProject.file("third_party/tinyasr/Cargo.toml"))
    inputs.file(rootProject.file("third_party/tinyasr/include/tinyasr.h"))
    inputs.file(rootProject.file("build-rust.sh"))
    outputs.file(layout.projectDirectory.file("src/main/jniLibs/arm64-v8a/libtinyasr.a"))
}
tasks.named("preBuild").configure { dependsOn("buildTinyasr") }

