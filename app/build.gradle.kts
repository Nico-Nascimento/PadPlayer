plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.nico.padplayer"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.nico.padplayer"
        minSdk = 26
        targetSdk = 34
        // Sempre 1: assim dá para voltar a uma versão anterior instalando por cima
        versionCode = 1
        // Número do build no GitHub, comparado pelo Updater; 0 quando compilado no PC
        versionName = "1.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
    }

    // Chave fixa no repositório: assim cada APK novo instala por cima do anterior
    // sem precisar desinstalar (e sem perder as listas).
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        jniLibs {
            // O yt-dlp executa o Python embutido: ele precisa estar extraído no celular
            useLegacyPackaging = true
            // Python só para 64 bits (~14 MB por arquitetura). Nos outros celulares o app
            // instala e toca normalmente, sem o download.
            listOf("armeabi-v7a", "x86", "x86_64").forEach {
                excludes += listOf("lib/$it/libpython*.so", "lib/$it/libqjs.so")
            }
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.media3:media3-exoplayer:1.4.1")

    // yt-dlp com Python, para baixar áudio do YouTube
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")

    // Só para os testes no PC, não entram no APK
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
