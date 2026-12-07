package ar.felaufernandezbottaro.vinculovial.presentation.evidence

import ar.felaufernandezbottaro.vinculovial.BuildConfig
import ar.felaufernandezbottaro.vinculovial.di.GalleryEvidenceModule
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Variante `demo`: se comporta como `release` (no es depurable) pero ofrece adjuntar evidencia desde
 * la galería con el Photo Picker, que no pide permisos de lectura de medios.
 */
class DemoGalleryTest {

    @Test
    fun `en demo la fuente de galeria es el photo picker y esta disponible`() {
        val source = GalleryEvidenceModule.provideGalleryEvidenceSource(Dispatchers.Unconfined)

        assertTrue(source is PhotoPickerGalleryEvidenceSource)
        assertTrue(source.isAvailable)
    }

    @Test
    fun `demo no es un build de depuracion`() {
        assertEquals("demo", BuildConfig.BUILD_TYPE)
        assertFalse(BuildConfig.DEBUG)
    }

    @Test
    fun `el manifiesto mergeado de demo no pide permisos de lectura de medios`() {
        val path = checkNotNull(System.getProperty("mergedManifestPath")) {
            "Falta mergedManifestPath: lo define app/build.gradle.kts para testDemoUnitTest"
        }
        val manifest = File(path).readText()

        listOf(
            "READ_MEDIA_IMAGES",
            "READ_MEDIA_VIDEO",
            "READ_MEDIA_VISUAL_USER_SELECTED",
            "READ_EXTERNAL_STORAGE",
            "WRITE_EXTERNAL_STORAGE",
        ).forEach { permission ->
            assertFalse("El manifiesto de demo declara $permission", manifest.contains(permission))
        }
    }
}
