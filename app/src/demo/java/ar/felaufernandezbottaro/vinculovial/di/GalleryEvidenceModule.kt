package ar.felaufernandezbottaro.vinculovial.di

import ar.felaufernandezbottaro.vinculovial.presentation.evidence.GalleryEvidenceSource
import ar.felaufernandezbottaro.vinculovial.presentation.evidence.PhotoPickerGalleryEvidenceSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Singleton

/** Variante `demo`: la galería (Photo Picker) está disponible. Ver el módulo homónimo de `src/release`. */
@Module
@InstallIn(SingletonComponent::class)
object GalleryEvidenceModule {

    @Provides
    @Singleton
    fun provideGalleryEvidenceSource(@IoDispatcher ioDispatcher: CoroutineDispatcher): GalleryEvidenceSource =
        PhotoPickerGalleryEvidenceSource(ioDispatcher)
}
