package com.clementagil.somedayshelf.core.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.http.HttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import javax.inject.Singleton

/** Readium toolkit singletons shared by metadata extraction and the readers. */
@Module
@InstallIn(SingletonComponent::class)
object ReadiumModule {
    @Provides
    @Singleton
    fun httpClient(): HttpClient = DefaultHttpClient()

    @Provides
    @Singleton
    fun assetRetriever(@ApplicationContext context: Context, httpClient: HttpClient): AssetRetriever =
        AssetRetriever(context.contentResolver, httpClient)

    @Provides
    @Singleton
    fun publicationOpener(
        @ApplicationContext context: Context,
        httpClient: HttpClient,
        assetRetriever: AssetRetriever,
    ): PublicationOpener = PublicationOpener(
        // PDF is rendered with the platform PdfRenderer, not through Readium (no PDF factory).
        publicationParser = DefaultPublicationParser(context, httpClient, assetRetriever, pdfFactory = null),
    )
}
