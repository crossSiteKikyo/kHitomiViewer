package com.example.khitomiviewer.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.navigation.NavHostController
import com.example.khitomiviewer.viewmodel.OnlineListViewModel

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun renderScrollExperiment(
    model: OnlineListViewModel,
    nav: NavHostController,
    tagDialog: MutableState<Boolean>,
    galleryDialog: MutableState<Boolean>
): Boolean = false
