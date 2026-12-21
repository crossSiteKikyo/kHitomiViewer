package com.example.khitomiviewer.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.khitomiviewer.viewmodel.AppViewModel
import com.example.khitomiviewer.viewmodel.HitomiViewModel

@Composable
fun HelpScreen(verticalScrollState: ScrollState) {
  // 전역 viewModel들
  val activity = LocalActivity.current as ComponentActivity
  val appViewModel: AppViewModel = viewModel(activity)

  // 볼륨 키 가로채기 비활성화
  LaunchedEffect(Unit) {
    appViewModel.isPaginationActive.value = false
  }

  Column(
    modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(verticalScrollState)
        .padding(5.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    HelpCard("온라인 목록과 검색", "돋보기를 누르고 한글이나 원어를 입력하세요. 추천 태그를 선택하면 검색 조건에 추가됩니다. 선택하지 않고 검색하면 제목·태그 등에서 키워드를 찾습니다. 선택한 태그와 띄어 쓴 키워드가 모두 일치하는 작품을 표시합니다. 갤러리 번호로도 검색할 수 있습니다.")
    HelpCard("캐시와 사용자 데이터", "갤러리 정보는 온라인에서 가져옵니다. 캐시를 지워도 좋아요·싫어요와 열람 기록은 남습니다. 앱을 삭제하거나 저장 공간을 초기화하기 전에는 메뉴의 내보내기/불러오기에서 백업하세요.")
    HelpCard(
      "webp포맷과 avif포맷",
      "hitomi는 모든 이미지를 webp포맷과 avif포맷으로 지원합니다. avif포맷은 webp포맷보다 압축률이 높아 30%정도 데이터를 절약 할 수 있습니다. " +
              "구형 기기이거나 안드로이드 버전이 낮아 avif이미지가 깨질경우 설정에서 'avif포맷으로 요청'을 꺼주시고, 캐시(임시파일)을 삭제하세요."
    )
  }
}

@Composable
fun HelpCard(title: String, content: String) {
  Column(
    modifier = Modifier
        .fillMaxWidth()
        .border(2.dp, Color.Gray, RoundedCornerShape(5.dp))
        .padding(5.dp)
  ) {
    Text(
      title,
      modifier = Modifier
          .fillMaxWidth()
          .padding(bottom = 10.dp),
      fontSize = 25.sp,
      fontWeight = FontWeight.Bold,
      textAlign = TextAlign.Center
    )
    Text(
      content,
      color = Color.DarkGray,
      modifier = Modifier.fillMaxWidth()
    )
  }
}
