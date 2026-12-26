package com.example.khitomiviewer.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.khitomiviewer.DEFAULT_ONLINE_PAGE_SIZE
import com.example.khitomiviewer.onlinePageSizes
import com.example.khitomiviewer.viewmodel.AppViewModel

@Composable
fun SettingScreen(
  verticalScrollState: ScrollState
) {
  // 전역 viewModel들
  val activity = LocalActivity.current as ComponentActivity
  val appViewModel: AppViewModel = viewModel(activity)

  val isVolumePaging by appViewModel.isVolumeKeyPagingEnabled.collectAsState()
  val pageSize by appViewModel.pageSize.collectAsState(20)
  val isAvifFormat by appViewModel.isAvifFormat.collectAsState(false)
  val galleryHideMode by appViewModel.galleryHideMode.collectAsState("hardHide")
  val tagKorean by appViewModel.tagKorean.collectAsState(true)

  // 볼륨 키 가로채기 비활성화
  LaunchedEffect(Unit) {
    appViewModel.isPaginationActive.value = false
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 16.dp)
      .verticalScroll(verticalScrollState),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(56.dp)
        .clickable { appViewModel.toggleVolumeKeyPaging(!isVolumePaging) },
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Text("볼륨키로 페이지 이동", Modifier.weight(1f))
      Switch(
        checked = isVolumePaging,
        onCheckedChange = { appViewModel.toggleVolumeKeyPaging(it) }
      )
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(56.dp)
        .clickable { appViewModel.setAvifFormat(!isAvifFormat) },
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Text("이미지 avif포맷으로 요청")
      Switch(
        checked = isAvifFormat,
        onCheckedChange = { appViewModel.setAvifFormat(it) }
      )
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(56.dp)
        .clickable { appViewModel.setTagKorean(!tagKorean) },
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Text("태그 한글화")
      Switch(
        checked = tagKorean,
        onCheckedChange = { appViewModel.setTagKorean(it) }
      )
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(56.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Text("갤러리 가리기")
      Button(
        onClick = { appViewModel.setGalleryhideMode("softHide") },
        enabled = galleryHideMode != "softHide",
        contentPadding = PaddingValues(10.dp)
      ) { Text("썸네일 가리기") }
      Button(
        onClick = { appViewModel.setGalleryhideMode("hardHide") },
        enabled = galleryHideMode != "hardHide",
        contentPadding = PaddingValues(10.dp)
      ) { Text("모든 정보 가리기") }
    }

    val paged by appViewModel.onlineCursorEnabled.collectAsState(false)
    val onlineSize by appViewModel.onlinePageSize.collectAsState(DEFAULT_ONLINE_PAGE_SIZE)
    OnlineListOption(
      label = "홈·구독 탐색 방식",
      value = if (paged) "커서 페이지네이션" else "무한 스크롤",
      choices = listOf("무한 스크롤", "커서 페이지네이션")
    ) { appViewModel.setOnlineCursorEnabled(it == 1) }
    if (paged) {
      OnlineListOption("홈·구독 페이지당 갤러리 수", "${onlineSize}개", onlinePageSizes.map { "${it}개" }) {
        appViewModel.setOnlinePageSize(onlinePageSizes[it])
      }
    }

    var pageSizeDDExpanded by remember { mutableStateOf(false) }

    Box(
      modifier = Modifier.fillMaxWidth()
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(56.dp)
          .clickable { pageSizeDDExpanded = !pageSizeDDExpanded },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text("보관함·기록의 페이지당 갤러리 수")
        Text("$pageSize 개", color = Color.Gray)
      }
      DropdownMenu(
        expanded = pageSizeDDExpanded,
        onDismissRequest = { pageSizeDDExpanded = false }
      ) {
        DropdownMenuItem(
          text = { Text("12") },
          onClick = { appViewModel.setPageSize(12); pageSizeDDExpanded = false })
        DropdownMenuItem(
          text = { Text("14") },
          onClick = { appViewModel.setPageSize(14); pageSizeDDExpanded = false })
        DropdownMenuItem(
          text = { Text("16") },
          onClick = { appViewModel.setPageSize(16); pageSizeDDExpanded = false })
        DropdownMenuItem(
          text = { Text("18") },
          onClick = { appViewModel.setPageSize(18); pageSizeDDExpanded = false })
        DropdownMenuItem(
          text = { Text("20") },
          onClick = { appViewModel.setPageSize(20); pageSizeDDExpanded = false })
        DropdownMenuItem(
          text = { Text("24") },
          onClick = { appViewModel.setPageSize(24); pageSizeDDExpanded = false })
        DropdownMenuItem(
          text = { Text("30") },
          onClick = { appViewModel.setPageSize(30); pageSizeDDExpanded = false })
        DropdownMenuItem(
          text = { Text("40") },
          onClick = { appViewModel.setPageSize(40); pageSizeDDExpanded = false })
        DropdownMenuItem(
          text = { Text("50") },
          onClick = { appViewModel.setPageSize(50); pageSizeDDExpanded = false })
      }
    }
  }
}

@Composable
private fun OnlineListOption(
  label: String,
  value: String,
  choices: List<String>,
  select: (Int) -> Unit
) {
  var expanded by remember { mutableStateOf(false) }
  Row(
    Modifier
      .fillMaxWidth()
      .clickable { expanded = true }
      .padding(vertical = 16.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(label, Modifier.weight(1f))
    Box {
      Text(value, color = MaterialTheme.colorScheme.primary)
      DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        choices.forEachIndexed { index, choice ->
          DropdownMenuItem(text = { Text(choice) }, onClick = {
            expanded = false
            select(index)
          })
        }
      }
    }
  }
}
