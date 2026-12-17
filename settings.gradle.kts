pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "itau-avisos"

// Regras puras, testadas em qualquer máquina com Java.
include(":core")

// O app Android só entra onde há SDK do Android (no GitHub Actions, por exemplo).
val temSdkAndroid = System.getenv("ANDROID_HOME") != null ||
    System.getenv("ANDROID_SDK_ROOT") != null ||
    file("local.properties").exists()
if (temSdkAndroid) {
    include(":app")
    // App de teste com o pacote do Itaú, só para o emulador (nunca vai para o celular do Isaac).
    include(":avisos-falsos")
    project(":avisos-falsos").projectDir = file("emulador/avisos-falsos")
    include(":avisos-falsos-outro")
    project(":avisos-falsos-outro").projectDir = file("emulador/avisos-falsos-outro")
}
