import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    // Envio ao script por HTTPS. Também usado pelo app (vem junto pelo :core).
    api("com.squareup.okhttp3:okhttp:5.5.1")
    testImplementation(kotlin("test"))
    // Servidor falso para testar o envio, inclusive o redirecionamento do Google.
    testImplementation("com.squareup.okhttp3:mockwebserver3:5.5.1")
}

tasks.test {
    useJUnitPlatform()
    // Mais histórias nos sorteios: -Dhistorias=3000 -Dsemente=11.
    listOf("historias", "semente").forEach { nome -> System.getProperty(nome)?.let { systemProperty(nome, it) } }
    testLogging { events("passed", "failed") }
}
