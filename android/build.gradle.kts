plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
}

// Upload-key signing of the release variant. The credentials come only from the
// environment (never from the repository or a versioned gradle.properties):
//   - none set  -> release stays UNSIGNED. This is what CI does: it compiles the release
//                  variant to catch broken code and has no signing secrets.
//   - all set   -> release is signed with the upload key.
//   - some set  -> configuration fails naming the missing variables (never their values),
//                  so a typo cannot silently produce an unsigned artifact meant for Play.
// providers.environmentVariable keeps the variables tracked as configuration inputs.
val uploadSigningVariables = listOf(
    "MENTA_UPLOAD_STORE_FILE",
    "MENTA_UPLOAD_STORE_PASSWORD",
    "MENTA_UPLOAD_KEY_ALIAS",
    "MENTA_UPLOAD_KEY_PASSWORD",
)
val uploadSigning: Map<String, String> = uploadSigningVariables
    .mapNotNull { name ->
        providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }?.let { name to it }
    }
    .toMap()
val uploadSigningMissing = uploadSigningVariables - uploadSigning.keys
val uploadSigningEnabled = uploadSigningMissing.isEmpty()
if (uploadSigning.isNotEmpty() && !uploadSigningEnabled) {
    throw GradleException(
        "Incomplete release signing environment. Missing or blank: " +
            uploadSigningMissing.joinToString() +
            ". Set all of ${uploadSigningVariables.joinToString()} to sign the release build, " +
            "or none of them to build it unsigned (see android/README.md).",
    )
}
if (uploadSigningEnabled && !file(uploadSigning.getValue("MENTA_UPLOAD_STORE_FILE")).isFile) {
    throw GradleException(
        "MENTA_UPLOAD_STORE_FILE does not point to an existing file (see android/README.md).",
    )
}

android {
    namespace = "com.menta.android"
    // Compose 1.13 libraries require compiling against Android API 37.1 or later,
    // so the minor API level is declared explicitly.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.menta.android"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (uploadSigningEnabled) {
            create("release") {
                storeFile = file(uploadSigning.getValue("MENTA_UPLOAD_STORE_FILE"))
                storePassword = uploadSigning.getValue("MENTA_UPLOAD_STORE_PASSWORD")
                keyAlias = uploadSigning.getValue("MENTA_UPLOAD_KEY_ALIAS")
                keyPassword = uploadSigning.getValue("MENTA_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // Android es cliente directo del API (ADR-0035): no pasa por el BFF.
        // Las rutas /api/v1/auth/* las expone el API en 8081; 8080 es el BFF y
        // sólo sirve el formulario web.
        debug {
            // 10.0.2.2 es la dirección con la que el emulador alcanza el host.
            // El cleartext que esto implica queda habilitado únicamente para
            // debug, vía src/debug/res/xml/network_security_config.xml.
            buildConfigField("String", "API_BASE_URL", "\"http://10.0.2.2:8081\"")
            // The local BFF (8080) serves the public privacy policy page; 10.0.2.2 as above.
            buildConfigField("String", "PRIVACY_POLICY_URL", "\"http://10.0.2.2:8080/politica-privacidad\"")
        }

        release {
            // HTTPS obligatorio: release no habilita cleartext en ninguna forma.
            buildConfigField("String", "API_BASE_URL", "\"https://api.mentadance.com\"")
            buildConfigField("String", "PRIVACY_POLICY_URL", "\"https://mentadance.com/politica-privacidad\"")
            // R8: shrinks code and, with isShrinkResources, resources. The rules the app
            // adds on top of the library-bundled ones live in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            if (uploadSigningEnabled) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    // Fija el target de Kotlin en 21, igual que compileOptions arriba, sin
    // depender del JDK que lance el daemon de Gradle. Sin esto, Android
    // Studio (que por defecto usa su propio runtime como Gradle JVM, JDK 25
    // en Quail 3) hace que Kotlin caiga a targetear bytecode 24 mientras Java
    // sigue targeteando 21 segun compileOptions, y el propio Kotlin Gradle
    // Plugin bloquea la build por esa inconsistencia.
    jvmToolchain(21)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.hilt.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.zxing.core)

    ksp(libs.hilt.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver3)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    // Provee androidx.test.runner.AndroidJUnitRunner, declarado arriba como
    // testInstrumentationRunner. Sin esta dependencia la instrumentación no
    // arranca: ClassNotFoundException antes de ejecutar un solo test.
    androidTestImplementation(libs.androidx.test.runner)
}
