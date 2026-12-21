plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "app.pequenos.passos.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.pequenos.passos"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // URL base da API (com barra final). Pode ser trocada com -PapiBaseUrl=...
    val apiBaseUrl = providers.gradleProperty("apiBaseUrl")
    // Página dos Termos de Uso e da Política de Privacidade na web. Pode ser trocada com -PtermsUrl=...
    // Sem a propriedade: no debug, a web local (ng serve) vista do emulador; no release, a mesma origem da API,
    // como no ambiente de testes, em que o Caddy serve a web e a API no mesmo endereço.
    val termsUrl = providers.gradleProperty("termsUrl")
    fun originOf(url: String) = url.substringBefore("/api/").trimEnd('/')

    buildTypes {
        debug {
            buildConfigField("String", "API_BASE_URL", "\"${apiBaseUrl.getOrElse("http://10.0.2.2:8080/api/v1/")}\"")
            buildConfigField("String", "TERMS_URL", "\"${termsUrl.getOrElse("http://10.0.2.2:4200/termos")}\"")
        }
        release {
            val releaseApiBaseUrl = apiBaseUrl.getOrElse("https://api.pequenospassos.app/api/v1/")
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiBaseUrl\"")
            buildConfigField("String", "TERMS_URL", "\"${termsUrl.getOrElse(originOf(releaseApiBaseUrl) + "/termos")}\"")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime.ktx)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.work.testing)
}
