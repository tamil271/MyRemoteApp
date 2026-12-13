package com.universalremote.core.protocol.wifi

import com.universalremote.core.command.CommunicationAdapter
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class WifiProtocolModule {

    @Binds
    @IntoSet
    abstract fun bindSamsungAdapter(impl: SamsungTvAdapter): CommunicationAdapter

    @Binds
    @IntoSet
    abstract fun bindLgAdapter(impl: LgWebOsAdapter): CommunicationAdapter

    @Binds
    @IntoSet
    abstract fun bindSonyAdapter(impl: SonyBraviaAdapter): CommunicationAdapter

    @Binds
    @IntoSet
    abstract fun bindAndroidTvAdapter(impl: AndroidTvAndFireTvAdapter): CommunicationAdapter

    @Binds
    @IntoSet
    abstract fun bindFireTvAdapter(impl: FireTvAdapter): CommunicationAdapter

    companion object {
        @Provides
        @Singleton
        fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .build()
    }
}
