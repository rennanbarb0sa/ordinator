plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.rennan.ordinator"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rennan.ordinator"
        minSdk = 29
        targetSdk = 35
        // O número da compilação do GitHub vira o versionCode: cada versão nova é sempre maior.
        versionCode = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1
        versionName = "0.6.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Assinatura fixa: sem ela o Android recusa instalar uma versão por cima da outra.
    // A chave fica cifrada em assinatura/ordinator.jks.enc e só é aberta no GitHub com o segredo ORDINATOR_SENHA.
    val chave = file("ordinator.jks")
    signingConfigs {
        create("ordinator") {
            if (chave.exists()) {
                storeFile = chave
                storePassword = System.getenv("ORDINATOR_SENHA")
                keyAlias = "ordinator"
                keyPassword = System.getenv("ORDINATOR_SENHA")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (chave.exists()) signingConfigs.getByName("ordinator") else signingConfigs.getByName("debug")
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
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    // Digital / rosto / PIN do celular para abrir o app
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // Leitor de código de barras com a câmera (tela pronta do Google, não pede permissão de câmera)
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    // Leitura de código em foto e PDF (roda no aparelho, sem internet)
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    // Lê o texto do comprovante (para achar o valor pago); usa o modelo do Google Play Services
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")

    // Testes num Android virtual (.github/workflows/testar.yml)
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
