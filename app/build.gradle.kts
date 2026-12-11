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
        versionCode = 5
        versionName = "0.3.2"
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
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
}
