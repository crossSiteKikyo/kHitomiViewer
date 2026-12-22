package com.example.khitomiviewer.ui

import androidx.compose.runtime.compositionLocalOf

// Collect once above the navigation host so scrolling never starts a flow per card or tag.
internal val LocalKoreanTags = compositionLocalOf { true }
internal val LocalAvifThumbnails = compositionLocalOf { false }
internal val LocalGalleryHideMode = compositionLocalOf { "hardHide" }
