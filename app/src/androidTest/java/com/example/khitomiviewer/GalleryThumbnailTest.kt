package com.example.khitomiviewer

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.intercept.Interceptor
import coil3.request.ImageRequest
import coil3.request.ImageResult
import com.example.khitomiviewer.ui.GalleryThumbnail
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class GalleryThumbnailTest {
    @get:Rule val rule = createComposeRule()

    @Test fun boundsStayFixedWhileLoadingAndAfterDecode() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val release = CompletableDeferred<Unit>()
        val started = AtomicInteger()
        val loaded = AtomicInteger()
        val loader = ImageLoader.Builder(context).components {
            add(object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                    started.incrementAndGet()
                    release.await()
                    return chain.proceed()
                }
            })
        }.build()
        val request = ImageRequest.Builder(context).data(R.drawable.mainicon)
            .listener(onSuccess = { _, _ -> loaded.incrementAndGet() }).build()
        try {
            rule.setContent {
                Row(Modifier.width(200.dp)) {
                    GalleryThumbnail(request, loader, 0.5f, Modifier.weight(1f))
                    GalleryThumbnail(request, loader, 2f, Modifier.weight(1f))
                }
            }
            fun sizes() = rule.onAllNodesWithContentDescription("thumbnail")
                .fetchSemanticsNodes().map { it.size }
            rule.waitUntil(10000) { started.get() == 2 }
            val before = sizes()
            assertEquals(2, before.size)
            assertEquals(before[0].width * 2, before[0].height)
            assertEquals(before[1].width / 2f, before[1].height.toFloat(), 1f)
            release.complete(Unit)
            rule.waitUntil(10000) { loaded.get() == 2 }
            assertEquals(before, sizes())
        } finally {
            release.complete(Unit)
            loader.shutdown()
        }
    }
}
