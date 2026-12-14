// App de teste com o pacote do Itaú (com.itau), só para o emulador publicar avisos inventados.
// Nunca vai para o celular do Isaac e não faz parte do :app.
plugins {
    id("com.android.application")
}

android {
    namespace = "app.itauavisos.falso"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.itau"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "teste"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
