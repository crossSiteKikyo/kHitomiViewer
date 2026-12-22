package com.example.khitomiviewer.ui.screens

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.unit.dp
import androidx.core.util.Consumer
import androidx.navigation.NavHostController
import com.example.khitomiviewer.ui.GalleryExtendedCard
import com.example.khitomiviewer.ui.traceCard
import com.example.khitomiviewer.viewmodel.OnlineListViewModel

private const val EXTRA = "scrollExperiment"
private const val SIZE = 25
private enum class Variant { DEFAULT, RETAIN, COLUMN }

/**
 * Debug 앱을 --ez scrollExperiment true로 새로 시작하면 확장형 카드 25개를 고정한다.
 * 같은 Activity에 --activity-single-top --es variant DEFAULT, RETAIN 또는 COLUMN을
 * 전달할 때마다 목록만 새로 구성한다. 첫 draw까지의 시간은 ScrollTrial로 기록한다.
 */
@Composable
internal fun renderScrollExperiment(
    model: OnlineListViewModel,
    nav: NavHostController,
    tagDialog: MutableState<Boolean>,
    galleryDialog: MutableState<Boolean>
): Boolean {
    val activity = LocalActivity.current as ComponentActivity
    if (!remember(activity) { activity.intent.getBooleanExtra(EXTRA, false) }) return false
    val feed = model.active
    val rows = feed.rows
    LaunchedEffect(feed, rows.size, feed.loading) {
        if (rows.size < SIZE && !feed.loading && !feed.end && feed.error == null) model.more()
    }
    if (rows.size < SIZE) return false

    val sample = remember(feed) { rows.take(SIZE) }
    var variant by remember { mutableStateOf(Variant.COLUMN) }
    var round by remember { mutableIntStateOf(0) }
    DisposableEffect(activity) {
        val listener = Consumer<Intent> { intent ->
            val next = Variant.entries.find { it.name == intent.getStringExtra("variant") }
            if (next != null) {
                variant = next
                round++
            }
        }
        activity.addOnNewIntentListener(listener)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }
    key(round) {
        val start = remember { SystemClock.elapsedRealtimeNanos() }
        val mode = variant
        val number = round
        val bounds = remember {
            var first = true
            Modifier.fillMaxSize().drawWithContent {
                drawContent()
                if (first) {
                    first = false
                    val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1e6
                    Log.i("ScrollTrial", "round=$number mode=$mode drawMs=$ms")
                }
            }
        }
        val spacing = Arrangement.spacedBy(4.dp)
        if (mode == Variant.COLUMN) {
            Column(bounds.verticalScroll(rememberScrollState()), verticalArrangement = spacing) {
                Spacer(Modifier.height(0.dp))
                sample.forEach { row ->
                    traceCard("Card.extended") {
                        GalleryExtendedCard(row, nav, tagDialog, galleryDialog)
                    }
                }
            }
        } else {
            val state = rememberLazyListState()
            LazyColumn(bounds, state, verticalArrangement = spacing) {
                item(key = "controls") { Spacer(Modifier.height(0.dp)) }
                itemsIndexed(sample, key = { _, row -> row.gId }) { index, row ->
                    if (mode == Variant.RETAIN) {
                        // 첫 항목은 controls. 이미 구성된 카드만 보존하며 추가 로딩하지 않는다.
                        val keep by remember(state, index) {
                            derivedStateOf { kotlin.math.abs(index + 1 - state.firstVisibleItemIndex) <= 4 }
                        }
                        if (keep) {
                            val container = LocalPinnableContainer.current
                            DisposableEffect(container) {
                                val handle = container?.pin()
                                onDispose { handle?.release() }
                            }
                        }
                    }
                    traceCard("Card.extended") {
                        GalleryExtendedCard(row, nav, tagDialog, galleryDialog)
                    }
                }
            }
        }
    }
    return true
}
