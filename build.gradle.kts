// Configuração de cada módulo fica em core/ e app/.
// O plugin do Kotlin entra aqui, uma vez para o projeto todo: o core usa direto e o app usa pelo
// Kotlin embutido do plugin do Android (AGP 9), que assim compila com a mesma versão do Kotlin.
buildscript {
    repositories { mavenCentral() }
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0") }
}
