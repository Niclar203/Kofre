package io.github.niclar203.kofre

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import io.github.niclar203.kofre.convert.ConvertManager
import io.github.niclar203.kofre.core.CrashLog
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.PreviewFetcher
import io.github.niclar203.kofre.core.PreviewKeyer
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.Trash
import io.github.niclar203.kofre.core.VaultSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class App : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        registerActivityLifecycleCallbacks(visibility)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { CrashLog.collectSystemReports(this@App) }
            // Housekeeping waits until the app has finished opening.
            delay(4000)
            runCatching { PreviewFetcher.trimCache(this@App) }
            runCatching { File(cacheDir, "compartir").deleteRecursively() }
            if (runCatching { MediaLibrary.hasAllFilesAccess(this@App) }.getOrDefault(false)) {
                runCatching { Trash.purgeExpired(MediaLibrary.storageRoots(this@App), Settings.get(this@App).value.trashDays) }
                runCatching { ConvertManager.cleanLeftovers(this@App) }
            }
        }
    }

    /** Locks the private folder as soon as no screen of the app is visible. */
    private val visibility = object : ActivityLifecycleCallbacks {
        private var visible = 0
        override fun onActivityStarted(activity: Activity) { visible++; AppVisibility.visible = true }
        override fun onActivityStopped(activity: Activity) {
            visible--
            AppVisibility.visible = visible > 0
            if (visible <= 0 && !activity.isChangingConfigurations) VaultSession.onAppHidden()
        }
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(PreviewKeyer())
                add(PreviewFetcher.Factory(this@App))
                add(if (Build.VERSION.SDK_INT >= 28) AnimatedImageDecoder.Factory() else GifDecoder.Factory())
                add(SvgDecoder.Factory())
            }
            .crossfade(120)
            .build()
}
