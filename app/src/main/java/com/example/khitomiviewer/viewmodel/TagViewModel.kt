package com.example.khitomiviewer.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.example.khitomiviewer.repository.online.OnlineLibrary

class TagViewModel(val library: OnlineLibrary) : ViewModel() {
    var maxPage by mutableLongStateOf(1)
    val pageSize = 15
}
