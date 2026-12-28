package com.mybikeservicebook.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.mybikeservicebook.app.data.local.SessionManager
import com.mybikeservicebook.app.data.remote.NeonFileMapper
import com.mybikeservicebook.app.data.remote.NeonImageFetcher
import com.mybikeservicebook.app.notifications.ReminderNotificationHelper

class MyBikeServiceBookApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        SessionManager.init(this)
        ReminderNotificationHelper.createChannel(this)
        ReminderNotificationHelper.schedulePeriodic(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(NeonFileMapper())
                add(NeonImageFetcher.Factory(this@MyBikeServiceBookApp))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
