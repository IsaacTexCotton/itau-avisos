// O mesmo app de teste de avisos falsos, mas com outro pacote (com.itau.teste): serve ao caso 12 do emulador (o app
// vê um app "itau" que não é o esperado). Usa o código e o manifesto de ../avisos-falsos. Nunca vai para o celular.
plugins {
    id("com.android.application")
}

android {
    namespace = "app.itauavisos.falso"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.itau.teste"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "teste"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets["main"].apply {
        java.srcDir("../avisos-falsos/src/main/java")
        manifest.srcFile("../avisos-falsos/src/main/AndroidManifest.xml")
    }
}
