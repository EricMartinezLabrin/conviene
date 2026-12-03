package com.fadetechs.conviene

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp class ConvieneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if(BuildConfig.CLERK_PUBLISHABLE_KEY.isNotBlank()) com.clerk.api.Clerk.initialize(this,BuildConfig.CLERK_PUBLISHABLE_KEY)
    }
}
