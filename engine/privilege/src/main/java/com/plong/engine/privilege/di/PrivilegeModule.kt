package com.plong.engine.privilege.di

import com.plong.engine.privilege.DelegatingPrivilegeEngine
import com.plong.engine.privilege.PrivilegeEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PrivilegeModule {

    @Binds
    @Singleton
    abstract fun bindPrivilegeEngine(
        delegatingEngine: DelegatingPrivilegeEngine,
    ): PrivilegeEngine
}
