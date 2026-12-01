// :core-build — Build system, toolchain, dependency resolution
// Contains: common, data, di, domain, service, templates, toolchain, javax-stubs

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.codebloom.androidstudio.core"
    compileSdk = 36

    defaultConfig {
        minSdk = 28
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = false
        buildConfig = false
    }

    lint {
        checkReleaseBuilds = false
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes.add("/META-INF/{AL2.0,LGPL2.1}")
            excludes.add("META-INF/kotlinx_coroutines_core.version")
            excludes.add("META-INF/DEPENDENCIES")
            excludes.add("META-INF/LICENSE*")
            excludes.add("META-INF/NOTICE*")
        }
    }
}

// ═══ Resolution strategy ═══
// Some transitive dependencies (e.g. androidx.collection:collection:1.0.0)
// are not present in the on-device local Maven mirror. We force them to
// versions that ARE available (matching the versions used in :app).
configurations.all {
    resolutionStrategy {
        force("org.jetbrains.kotlin:kotlin-stdlib:2.3.21")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk7:2.3.21")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.3.21")
        force("androidx.collection:collection:1.5.0")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget("17"))
    }
}

dependencies {
    // ─── Core Kotlin/Coroutines ───
    api(libs.kotlin.stdlib)
    api(libs.kotlinx.coroutines.android)
    api(libs.androidx.core.ktx)

    // ─── Toolchain (R8, D8, ECJ, BC) ───
    api(libs.r8)
    api(libs.apksig)
    api(libs.ecj)
    api(libs.bcprov.jdk18on)
    api(libs.bcpkix.jdk18on)

    // ─── ZIP/file utils ───
    implementation(libs.zip4j)
    implementation(libs.commons.compress)

    // ─── APK analysis ───
    implementation(libs.apk.parser)

    // ─── Core library desugaring ───
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    // ─── Testing ───
    testImplementation(libs.junit)
}
