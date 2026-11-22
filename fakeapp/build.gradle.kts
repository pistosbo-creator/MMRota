plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

/**
 * App de teste que imita o cartão de oferta do Uber Driver.
 *
 * Existe só para exercitar o MMRota no emulador: usa o prefixo de pacote
 * `com.ubercab.driver`, mostra o mesmo cartão (valor, embarque, viagem, nota,
 * botão Aceitar e um X) e publica a notificação com ações Aceitar/Recusar.
 */
android {
    namespace = "com.ubercab.driver.fake"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ubercab.driver.fake"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}
