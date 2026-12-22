plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val dotEnvValues: Map<String, String> = run {
    val envFile = rootProject.file(".env")
    if (!envFile.exists()) {
        emptyMap()
    } else {
        envFile.readLines()
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("=") }
            .map { line ->
                val idx = line.indexOf('=')
                val key = line.substring(0, idx).trim()
                val rawValue = line.substring(idx + 1).trim()
                val value = rawValue.removeSurrounding("\"").removeSurrounding("'")
                key to value
            }
            .toMap()
    }
}

fun resolveConfigValue(key: String, default: String = ""): String {
    return dotEnvValues[key]
        ?: (findProperty(key) as String?)
        ?: System.getenv(key)
        ?: default
}

val geminiApiKey: String = resolveConfigValue("JARVIS_GEMINI_API_KEY")
val openAIApiKey: String = resolveConfigValue("JARVIS_OPENAI_API_KEY")
val anthropicApiKey: String = resolveConfigValue("JARVIS_ANTHROPIC_API_KEY")

val llmBackend: String = resolveConfigValue("JARVIS_LLM_BACKEND", "hybrid")

val liteRtModelDir: String = resolveConfigValue("JARVIS_LITERT_MODEL_DIR")

val huggingFaceToken: String = resolveConfigValue("JARVIS_HF_TOKEN")
val remoteAgentBaseUrl: String = resolveConfigValue("JARVIS_REMOTE_AGENT_BASE_URL")

fun esc(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "com.jarvis.app"
    compileSdk = 35

    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("KEYSTORE_FILE") ?: "release.jks")
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
            keyAlias = System.getenv("KEY_ALIAS") ?: ""
            keyPassword = System.getenv("KEY_PASSWORD") ?: ""
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    defaultConfig {
        applicationId = "com.jarvis.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "JARVIS_GEMINI_API_KEY", "\"${esc(geminiApiKey)}\"")
        buildConfigField("String", "JARVIS_OPENAI_API_KEY", "\"${esc(openAIApiKey)}\"")
        buildConfigField("String", "JARVIS_ANTHROPIC_API_KEY", "\"${esc(anthropicApiKey)}\"")
        buildConfigField("String", "JARVIS_LLM_BACKEND", "\"${esc(llmBackend)}\"")
        buildConfigField("String", "JARVIS_LITERT_MODEL_DIR", "\"${esc(liteRtModelDir)}\"")
        buildConfigField("String", "JARVIS_HF_TOKEN", "\"${esc(huggingFaceToken)}\"")
        buildConfigField("String", "JARVIS_REMOTE_AGENT_BASE_URL", "\"${esc(remoteAgentBaseUrl)}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        lintConfig = file("lint.xml")
        disable += setOf("GradleDependency", "OldTargetApi")
    }

    packaging {
        jniLibs {
            keepDebugSymbols += "**/libllm_inference_engine_jni.so"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget("17"))
        freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("io.ktor:ktor-client-core:2.3.12")
    implementation("io.ktor:ktor-client-okhttp:2.3.12")
    implementation("androidx.security:security-crypto:1.0.0")
    // Updated to latest version which supports .litertlm format used by Gemma 3/4
    implementation("com.google.mediapipe:tasks-genai:0.10.33")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")

    testImplementation(kotlin("test"))
    testImplementation("org.json:json:20240303") // real org.json for JVM tests (Android's is a stub)

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
}
