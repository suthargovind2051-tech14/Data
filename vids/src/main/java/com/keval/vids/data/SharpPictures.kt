package com.keval.vids.data

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.size.Dimension
import com.keval.music.core.vids.Covers
import java.util.concurrent.ConcurrentHashMap

/**
 * Videos' pictures as sharp as the screen: YouTube's lists name one of 720 or 480 points, and a
 * phone is over 1000 wide. Where it's shown large, the full one is loaded, which in its newer
 * format is no bigger to load. Old videos may not have one: then it's the one the list named.
 */
class SharpPictures : Interceptor {
    private val none = ConcurrentHashMap.newKeySet<String>()

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        val wide = (chain.size.width as? Dimension.Pixels)?.px ?: Int.MAX_VALUE
        val sharp = if (wide > LEAST) Covers.sharp(url) else null
        if (sharp == null || sharp in none) return chain.proceed()
        val r = chain.withRequest(chain.request.newBuilder().data(sharp).build()).proceed()
        if (r !is ErrorResult) return r
        // Without a signal it's asked for again another time.
        if ((r.throwable as? coil3.network.HttpException)?.response?.code == 404) none += sharp
        return chain.proceed()
    }

    private companion object { const val LEAST = 480 }
}
