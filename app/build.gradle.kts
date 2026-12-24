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
        // A propriedade "versaoCodigoTeste" só existe no teste de atualização do emulador (monta N e N+1).
        versionCode = (findProperty("versaoCodigoTeste") as String?)?.toInt() ?: 31
        versionName = "0.14.0"
    }

    // Assinatura fixa do release (docs/assinatura.md). A chave nunca está no repositório: o GitHub a entrega
    // por variáveis de ambiente só na hora de montar (chave de teste nas checagens, chave real ao publicar).
    val arquivoAssinatura = System.getenv("ASSINATURA_ARQUIVO")
    signingConfigs {
        if (arquivoAssinatura != null) {
            create("fixa") {
                storeFile = file(arquivoAssinatura)
                storeType = "PKCS12"
                storePassword = System.getenv("ASSINATURA_SENHA")
                keyAlias = System.getenv("ASSINATURA_NOME")
                // No PKCS12 a senha da chave é a mesma do arquivo.
                keyPassword = System.getenv("ASSINATURA_SENHA")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (arquivoAssinatura != null) signingConfig = signingConfigs.getByName("fixa")
        }
        // Só para os testes no emulador do GitHub Actions (src/emulador): confia num certificado de teste e
        // aceita endereço e chave por adb. O APK que o Isaac instala é o release da Release do GitHub.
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
        // A análise rápida do release (lintVitalRelease) roda junto da montagem do release.
        checkReleaseBuilds = true
    }
}

dependencies {
    implementation(project(":core"))
    // Envio em segundo plano: só com internet, tenta de novo com intervalos crescentes e sobrevive ao reinício.
    implementation("androidx.work:work-runtime:2.12.0")
    // Leitura do extrato em PDF, só no celular (Apache 2.0). O BouncyCastle (11 MB) só serve para PDF protegido por certificado: fica de fora.
    implementation("com.tom-roush:pdfbox-android:2.0.27.0") {
        exclude(group = "org.bouncycastle")
    }

    // Testes do ícone fixo, do vigia e do religamento, sem celular (rodam no GitHub Actions).
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.work:work-testing:2.12.0")
}

// Quando um teste do app falha, o log do GitHub mostra o esperado e o obtido (antes só aparecia o nome do erro).
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
