package cz.ddt.fuelingmanagementtool.di

import cz.ddt.fuelingmanagementtool.feature.camera.FuelStandImageProcessor
import cz.ddt.fuelingmanagementtool.feature.camera.ImageCropper
import cz.ddt.fuelingmanagementtool.feature.camera.OcrImagePreprocessor
import cz.ddt.fuelingmanagementtool.feature.camera.OcrLayoutReconstructor
import cz.ddt.fuelingmanagementtool.feature.camera.OcrTextRecognizer
import cz.ddt.fuelingmanagementtool.feature.camera.PumpOcrParser
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object OcrModule {

    @Provides
    @Singleton
    fun provideImageCropper(): ImageCropper = ImageCropper()

    @Provides
    @Singleton
    fun providePumpOcrParser(): PumpOcrParser = PumpOcrParser()

    @Provides
    @Singleton
    fun provideOcrLayoutReconstructor(): OcrLayoutReconstructor = OcrLayoutReconstructor()

    @Provides
    @Singleton
    fun provideOcrImagePreprocessor(): OcrImagePreprocessor = OcrImagePreprocessor()

    @Provides
    fun provideOcrTextRecognizer(
        layoutReconstructor: OcrLayoutReconstructor
    ): OcrTextRecognizer = OcrTextRecognizer(layoutReconstructor)

    @Provides
    fun provideFuelStandImageProcessor(
        imageCropper: ImageCropper,
        textRecognizer: OcrTextRecognizer,
        pumpOcrParser: PumpOcrParser,
        imagePreprocessor: OcrImagePreprocessor
    ): FuelStandImageProcessor = FuelStandImageProcessor(
        imageCropper = imageCropper,
        textRecognizer = textRecognizer,
        pumpOcrParser = pumpOcrParser,
        imagePreprocessor = imagePreprocessor
    )
}
