package dev.toyai.yozakura

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import dev.toyai.yozakura.data.DeviceImageShrinker
import okhttp3.OkHttpClient

/**
 * The app's one Application hook: it hands Coil an image loader whose HTTP
 * client shrinks vendor catalog photos before they are decoded or cached, so
 * the disk cache keeps a few KB per device instead of full-size PNGs. Coil
 * finds this factory automatically on the first image request. See
 * [DeviceImageShrinker].
 */
class YozakuraApp : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient {
            OkHttpClient.Builder()
                .addInterceptor(DeviceImageShrinker)
                .build()
        }
        .build()
}