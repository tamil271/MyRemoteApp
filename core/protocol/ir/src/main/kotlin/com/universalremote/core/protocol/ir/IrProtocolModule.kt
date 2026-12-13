package com.universalremote.core.protocol.ir

import com.universalremote.core.command.CommunicationAdapter
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class IrProtocolModule {

    @Binds
    @Singleton
    abstract fun bindExternalIrBridge(impl: DefaultExternalIrBridge): ExternalIrBridge

    @Binds
    @IntoSet
    abstract fun bindIrCommunicationAdapter(impl: IrCommunicationAdapter): CommunicationAdapter
}
