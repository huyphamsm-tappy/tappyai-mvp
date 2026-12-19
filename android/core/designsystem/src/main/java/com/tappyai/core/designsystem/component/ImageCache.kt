package com.tappyai.core.designsystem.component

import android.content.Context
import coil.imageLoader

/**
 * Empties the image loader's memory and disk caches (the pictures [TappyImage] has shown). Coil stays
 * an internal detail of this module, like [TappyImage] itself. Best effort: it never throws, and
 * pictures simply load again from the network the next time they are shown.
 */
fun clearTappyImageCache(context: Context) {
    runCatching {
        val loader = context.applicationContext.imageLoader
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }
}
