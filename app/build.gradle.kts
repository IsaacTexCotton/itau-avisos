plugins {
    // O Kotlin vem embutido no plugin do Android desde o AGP 9; as versões ficam no build.gradle.kts da raiz.
    id("com.android.application")
}

android {
    namespace = "app.itauavisos"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.itauavisos"
        minSdk = 26
        targetSdk = 36
        versionCode = 13
        versionName = "0.3.10"
    }

    buildTypes {
        release { isMinifyEnabled = false }
        // Só para os testes no emulador do GitHub Actions (src/emulador): confia num certificado de teste e
        // aceita endereço e chave por adb. O APK que o Isaac instala continua sendo o debug.
        create("emulador") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        // Os testes do app rodam no Robolectric, que precisa dos recursos do app.
        unitTests { isIncludeAndroidResources = true }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(project(":core"))
    // Envio em segundo plano: só com internet, tenta de novo com intervalos crescentes e sobrevive ao reinício.
    implementation("androidx.work:work-runtime:2.12.0")

    // Testes do ícone fixo, do vigia e do religamento, sem celular (rodam no GitHub Actions).
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.work:work-testing:2.12.0")
}
