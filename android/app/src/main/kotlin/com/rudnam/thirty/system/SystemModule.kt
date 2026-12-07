package com.rudnam.thirty.system

import com.rudnam.thirty.core.data.DayEffects
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface SystemModule {
    @Binds
    fun dayEffects(effects: SystemEffects): DayEffects
}
