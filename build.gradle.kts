// Configuração de cada módulo fica em core/ e app/.
// O plugin do Kotlin e o do Android entram aqui, uma vez para o projeto todo: o core usa o Kotlin direto
// e o app usa o Kotlin embutido no plugin do Android (AGP 9), com a mesma versão. Os dois precisam
// ficar no mesmo lugar, senão o Kotlin não enxerga as classes do plugin do Android.
buildscript {
    // O app (e o plugin do Android) só entra onde há SDK do Android; o mesmo teste do settings.gradle.kts.
    val temSdkAndroid = System.getenv("ANDROID_HOME") != null ||
        System.getenv("ANDROID_SDK_ROOT") != null ||
        rootProject.file("local.properties").exists()
    repositories {
        if (temSdkAndroid) google()
        mavenCentral()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
        if (temSdkAndroid) classpath("com.android.tools.build:gradle:9.5.3")
    }
}
