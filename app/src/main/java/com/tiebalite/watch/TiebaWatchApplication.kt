package com.tiebalite.watch

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.memory.MemoryCache
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class TiebaWatchApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        // 为全局 Coil 配置专属 OkHttpClient，强制添加防盗链 Referer 与百度客户端特征 Header，规避图片 CDN 403 阻断
        val imageOkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val original = chain.request()
                val request = original.newBuilder()
                    .header("Referer", "https://tieba.baidu.com/")
                    .header("User-Agent", "bdtb for Android 12.64.1.1")
                    .header("Accept", "image/webp,image/avif,image/*,*/*;q=0.8")
                    .build()
                chain.proceed(request)
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(imageOkHttpClient)
            .components {
                // 全局单图最大采样/解码尺寸硬限制为 466px（对齐 OPPO Watch X2 466x466 AMOLED 屏幕），防止爆内存
                add(Interceptor { chain ->
                    val req = chain.request
                    val cappedReq = req.newBuilder()
                        .size(MAX_IMAGE_DECODE_PX, MAX_IMAGE_DECODE_PX)
                        .build()
                    chain.proceed(cappedReq)
                })
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(24 * 1024 * 1024)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(64 * 1024 * 1024)
                    .build()
            }
            .allowHardware(true)
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }

    companion object {
        const val MAX_IMAGE_DECODE_PX = 466
    }
}
