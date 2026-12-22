package com.example.khitomiviewer.ui

import android.os.Trace

// Use static labels only. Never include gallery IDs, titles or tag values.
internal inline fun <T> traceCard(section: String, block: () -> T): T {
  Trace.beginSection(section)
  return try {
    block()
  } finally {
    Trace.endSection()
  }
}
