package com.universalremote.core.protocol.bluetooth

import com.universalremote.core.command.CommunicationAdapter
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class BluetoothProtocolModule {

    @Binds
    @IntoSet
    abstract fun bindBluetoothRemoteAdapter(impl: BluetoothRemoteAdapter): CommunicationAdapter
}
