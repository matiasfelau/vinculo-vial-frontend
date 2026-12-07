import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kover)
}

/**
 * `google-services.json` es un secreto de despliegue (identifica el proyecto de Firebase):
 * nunca se versiona real, sólo `google-services.json.example` documenta su forma. El plugin
 * se aplica sólo si el archivo real está presente -- sin esto, cualquier build sin ese
 * archivo (CI, un clon nuevo del repo) fallaría en la fase de configuración, antes de
 * compilar una sola línea de Kotlin.
 */
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

/**
 * Configuración sensible: se lee de `local.properties` (gitignored) y, si no está ahí,
 * de variables de entorno (útil en CI). Nunca se commitea un valor real.
 */
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

/**
 * Una clave presente pero vacía cuenta como ausente. Sin esto, copiar el `.example`
 * con un valor sin completar generaría un `BuildConfig` inválido (`= L;`) y el error
 * aparecería lejos de su causa.
 */
fun config(key: String, default: String): String =
    (
        localProperties.getProperty(key)?.takeIf { it.isNotBlank() }
            ?: System.getenv(key)?.takeIf { it.isNotBlank() }
            ?: default
        ).trim()

/**
 * Un valor de `local.properties` como literal de String de `BuildConfig`: sin escapar, una comilla
 * o una barra en el domicilio rompería la compilación lejos de su causa.
 */
fun buildConfigString(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "ar.felaufernandezbottaro.vinculovial"
    compileSdk = 36

    defaultConfig {
        applicationId = "ar.felaufernandezbottaro.vinculovial"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "0.10.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "API_BASE_URL", "\"${config("API_BASE_URL", "http://10.0.2.2:8080/")}\"")
        buildConfigField(
            "String",
            "IDENTITY_HPKE_PUBLIC_KEY",
            "\"${config("IDENTITY_HPKE_PUBLIC_KEY", "")}\"",
        )
        // Par nuevo de US-04 (Vinculación de Vehículo): cifra la patente contra
        // `vinculo-vial-vehicle`, nunca contra Identity -- ver el cifrado diferenciado en
        // HpkeEncryptor.
        buildConfigField(
            "String",
            "VEHICLE_HPKE_PUBLIC_KEY",
            "\"${config("VEHICLE_HPKE_PUBLIC_KEY", "")}\"",
        )
        // US-08: cifra las fotos de evidencia (y nada más) contra `vinculo-vial-ia`. Es la
        // pública del par IA_HPKE_PRIVATE_KEY del repo de IA, la misma que usa Vehicle para
        // `pat_enc_ia`.
        buildConfigField(
            "String",
            "IA_HPKE_PUBLIC_KEY",
            "\"${config("IA_HPKE_PUBLIC_KEY", "")}\"",
        )
        buildConfigField("String", "APP_ATTESTATION_PSK", "\"${config("APP_ATTESTATION_PSK", "")}\"")

        // US-19: datos del responsable de la base (Ley 25.326) y versión de los Términos. Los
        // marcadores {{RESPONSABLE}}, {{DOMICILIO}}, {{EMAIL_CONTACTO}} y {{VERSION}} de
        // res/raw/terminos.md se completan con estos valores. TERMS_VERSION viaja en el signup y
        // tiene que coincidir con TERMS_CURRENT_VERSION de Identity.
        buildConfigField(
            "String",
            "LEGAL_RESPONSIBLE_NAME",
            buildConfigString(config("LEGAL_RESPONSIBLE_NAME", "[responsable a completar: LEGAL_RESPONSIBLE_NAME]")),
        )
        buildConfigField(
            "String",
            "LEGAL_CONTACT_EMAIL",
            buildConfigString(config("LEGAL_CONTACT_EMAIL", "[email a completar: LEGAL_CONTACT_EMAIL]")),
        )
        buildConfigField(
            "String",
            "LEGAL_ADDRESS",
            buildConfigString(config("LEGAL_ADDRESS", "[domicilio a completar: LEGAL_ADDRESS]")),
        )
        buildConfigField("String", "TERMS_VERSION", buildConfigString(config("TERMS_VERSION", "1.0")))
        buildConfigField("long", "ATTESTATION_TOKEN_TTL_SECONDS", config("ATTESTATION_TOKEN_TTL_SECONDS", "60") + "L")
        buildConfigField("long", "NETWORK_TIMEOUT_MS", config("NETWORK_TIMEOUT_MS", "15000") + "L")
        // Presupuesto propio para el Task de Play Integrity (prepare + request, en conjunto,
        // no uno cada uno -- ver PlayIntegrityAttestationProvider). Separado de
        // NETWORK_TIMEOUT_MS a propósito: son fases distintas de la misma llamada (attestation
        // corre antes de abrir el socket) y compartir una sola constante entre las dos rompía
        // la invariante callTimeout > ATTESTATION_TIMEOUT_MS + connect + read -- ver NetworkModule.
        buildConfigField("long", "ATTESTATION_TIMEOUT_MS", config("ATTESTATION_TIMEOUT_MS", "8000") + "L")

        // Circuit breaker por servicio upstream (según el prefijo de ruta), ver
        // CircuitBreakerInterceptor. Umbral/ventana/apertura configurables por entorno, igual
        // que los timeouts de arriba.
        buildConfigField(
            "int",
            "CIRCUIT_BREAKER_FAILURE_THRESHOLD",
            config("CIRCUIT_BREAKER_FAILURE_THRESHOLD", "3"),
        )
        buildConfigField("long", "CIRCUIT_BREAKER_WINDOW_MS", config("CIRCUIT_BREAKER_WINDOW_MS", "60000") + "L")
        buildConfigField("long", "CIRCUIT_BREAKER_OPEN_MS", config("CIRCUIT_BREAKER_OPEN_MS", "30000") + "L")

        // US-12: tiempo en segundo plano a partir del cual la sesión se bloquea al volver a
        // primer plano (ver SessionLockCoordinator). Configurable por local.properties.
        buildConfigField(
            "long",
            "SESSION_LOCK_AFTER_BACKGROUND_SECONDS",
            config("SESSION_LOCK_AFTER_BACKGROUND_SECONDS", "300") + "L",
        )

        // US-13: cuenta regresiva del botón "Reenviar" del código por email. Tiene que coincidir con
        // EMAIL_CODE_RESEND_SECONDS de Identity, que es quien aplica el throttle de verdad.
        buildConfigField("int", "EMAIL_CODE_RESEND_SECONDS", config("EMAIL_CODE_RESEND_SECONDS", "60"))

        // Pivote RENAPER-Ready: ya no hay umbral de similitud coseno ni modelo .tflite que
        // configurar acá — la verificación de identidad (comparar la selfie contra el
        // documento) se movió al backend, contra el padrón del Estado. FACE_MATCH_THRESHOLD
        // y FACE_EMBEDDER_MODEL_ASSET existieron mientras esa comparación corría on-device
        // con TensorFlow Lite; los dos se retiraron junto con esa lógica.

        // `play_integrity` = veredicto real de Google (default); `mock` = JWT firmado con
        // la PSK compartida, para emuladores y CI. El Gateway tiene que estar preparado
        // para el modo elegido.
        buildConfigField("String", "ATTESTATION_MODE", "\"${config("ATTESTATION_MODE", "play_integrity")}\"")
        buildConfigField(
            "long",
            "PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER",
            config("PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER", "0") + "L",
        )
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Sin esto el Release Build queda sin firmar (Gradle lo arma igual, pero Android
            // se niega a instalarlo). Todavía no hay un keystore de producción, así que se
            // firma con el de debug -- lo autogenera AGP, no requiere secretos -- para que
            // el APK que sube CI a los GitHub Releases sea instalable. No es apto para Play
            // Store: cuando exista un keystore real, reemplazar esta línea por un
            // signingConfigs.create("release") con las credenciales en GitHub Secrets.
            signingConfig = signingConfigs.getByName("debug")
        }
        // Variante para la defensa de la tesis: release (minificado y firmado igual) más la galería
        // como fuente de evidencia. No va a producción. Ver "Variante demo" en el README.
        create("demo") {
            initWith(getByName("release"))
            // Las dependencias que no declaran un buildType `demo` se resuelven con su `release`.
            matchingFallbacks += listOf("release")
        }
    }

    // El Photo Picker de la galería, compartido por `debug` y `demo`. `release` no lo compila.
    sourceSets {
        listOf("debug", "demo").forEach { getByName(it).java.srcDir("src/gallery/java") }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric necesita los recursos y el manifiesto para las pruebas de pantalla (createComposeRule).
        unitTests.isIncludeAndroidResources = true
        // Con las pantallas Compose corriendo en Robolectric y la instrumentación de Kover, el JVM de
        // pruebas por defecto (512 MB) se queda sin heap hacia el final de la suite.
        unitTests.all { it.maxHeapSize = "2g" }
    }

    packaging {
        resources.excludes += setOf(
            "META-INF/{AL2.0,LGPL2.1}",
            "META-INF/DEPENDENCIES",
            "META-INF/LICENSE*",
            "META-INF/NOTICE*",
        )
    }
}

/**
 * Clases de `src/test` que usan `createComposeRule`: se excluyen de `testReleaseUnitTest` (ver abajo).
 * Se calculan leyendo las fuentes, así una prueba de pantalla nueva queda excluida sin tocar este archivo.
 */
val composeScreenTests: List<String> = fileTree("src/test/java") { include("**/*.kt") }.files
    .filter { file -> file.readText().let { "createComposeRule" in it || "createAndroidComposeRule" in it } }
    .map { file ->
        file.relativeTo(File(projectDir, "src/test/java")).path
            .removeSuffix(".kt").replace(File.separatorChar, '.')
    }

/**
 * US-08: el manifiesto mergeado de `release` y de `demo` no puede traer permisos de lectura de medios
 * (el Photo Picker de `demo` no los necesita). `ReleaseNoGalleryTest` y `DemoGalleryTest` lo verifican
 * leyendo el manifiesto que AGP genera para cada variante; la ruta se les pasa como propiedad del sistema.
 */
androidComponents {
    listOf("release", "demo").forEach { buildType ->
        onVariants(selector().withBuildType(buildType)) { variant ->
            val mergedManifest = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
            val testTask = "test${variant.name.replaceFirstChar { it.uppercase() }}UnitTest"
            tasks.withType<Test>().matching { it.name == testTask }.configureEach {
                inputs.file(mergedManifest)
                doFirst { systemProperty("mergedManifestPath", mergedManifest.get().asFile.absolutePath) }
                // Las pantallas se prueban con Robolectric y createComposeRule dentro de testDebugUnitTest:
                // la ComponentActivity de prueba (ui-test-manifest) solo está en el manifiesto de debug.
                // En release y demo se corre el resto, más la guardia propia (src/testRelease o src/testDemo).
                filter { composeScreenTests.forEach { excludeTestsMatching("$it*") } }
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.moshi)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.moshi)
    ksp(libs.moshi.kotlin.codegen)

    implementation(libs.tink.android)
    implementation(libs.jjwt.api)
    runtimeOnly(libs.jjwt.impl)
    runtimeOnly(libs.jjwt.orgjson)

    implementation(libs.play.integrity)
    implementation(libs.kotlinx.coroutines.play.services)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.mlkit.face.detection)
    implementation(libs.mlkit.text.recognition)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testRuntimeOnly(libs.jjwt.impl)
    testRuntimeOnly(libs.jjwt.orgjson)
    testRuntimeOnly(libs.json)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

/**
 * Cobertura (Kover): se mide con todas las pruebas de `testDebugUnitTest` y se exporta como XML con
 * `koverXmlReportDebug` (formato JaCoCo, que es el que lee diff-cover). Se excluye únicamente lo que no se
 * puede ejecutar en la JVM -- cámara, Keystore, ML Kit, Play Integrity, FCM, `Application`, `MainActivity` y
 * módulos de Hilt --, marcado con `@ExcludeFromCoverage(reason = ...)`, más las funciones `@Preview` y el
 * código generado (Hilt, Dagger, `BuildConfig`, `R`, `ComposableSingletons`). El README lista cada clase
 * excluida con su motivo.
 */
kover {
    reports {
        filters {
            excludes {
                annotatedBy(
                    "ar.felaufernandezbottaro.vinculovial.ExcludeFromCoverage",
                    "androidx.compose.ui.tooling.preview.Preview",
                )
                classes(
                    // Hilt y Dagger.
                    "*_*Factory",
                    "*_*Factory\$*",
                    "*_MembersInjector",
                    "*_HiltModules*",
                    "*_LazyMapKey*",
                    "Hilt_*",
                    "*.Hilt_*",
                    "Dagger*",
                    "*.Dagger*",
                    "hilt_aggregated_deps.*",
                    "dagger.hilt.internal.aggregatedroot.codegen.*",
                    "*_GeneratedInjector",
                    // Recursos y configuración de build, y lo que genera el compilador de Compose.
                    "ar.felaufernandezbottaro.vinculovial.BuildConfig",
                    "ar.felaufernandezbottaro.vinculovial.R",
                    "ar.felaufernandezbottaro.vinculovial.R\$*",
                    "*.ComposableSingletons\$*",
                )
            }
        }
        // Gate sobre el total: ninguna rama puede bajar de 85 % de líneas cubiertas (CONTRATO-cobertura).
        verify {
            rule("Cobertura total de líneas") {
                minBound(85)
            }
        }
    }
}

/**
 * Bloqueo de dependencias: `app/gradle.lockfile` fija la versión resuelta de cada dependencia. Es lo que
 * lee Trivy para escanear vulnerabilidades (sin lockfile no puede resolver el árbol de Gradle) y hace
 * reproducible el build. Después de cualquier cambio de dependencias hay que regenerarlo:
 *
 *     ./gradlew :app:resolveAndLockAll --write-locks
 *
 * Dependabot no regenera el lockfile: en sus PRs hay que correr ese comando.
 */
dependencyLocking {
    lockAllConfigurations()
}

tasks.register("resolveAndLockAll") {
    notCompatibleWithConfigurationCache("Resuelve todas las configuraciones en tiempo de ejecución")
    doFirst {
        require(gradle.startParameter.isWriteDependencyLocks) {
            "resolveAndLockAll solo corre con --write-locks: ./gradlew :app:resolveAndLockAll --write-locks"
        }
    }
    doLast {
        // Solo el grafo de dependencias, que es lo que se bloquea: resolver los archivos falla en
        // configuraciones de Android que no se pueden materializar (por ejemplo, las de androidTest).
        configurations.filter { it.isCanBeResolved }.forEach { it.incoming.resolutionResult.root }
    }
}
