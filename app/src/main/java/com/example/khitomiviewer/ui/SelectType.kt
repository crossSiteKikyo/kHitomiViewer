package com.example.khitomiviewer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.khitomiviewer.viewmodel.activityGalleryViewModel

@Composable
fun SelectType() {
    val galleryViewModel = activityGalleryViewModel()

    val typeOnOff = galleryViewModel::typeOnOff
    // 타입 선택 관련 변수들
    val disabledContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val enabled by galleryViewModel.showTypeIdList.collectAsState()
    val flagDoujinshi = 1L in enabled
    val flagManga = 2L in enabled
    val flagArtistcg = 3L in enabled
    val flagGamecg = 4L in enabled
    val flagImageset = 5L in enabled

    // 보일 타입 선택
    FlowRow(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Button(
            onClick = {
                typeOnOff(1, !flagDoujinshi)
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (flagDoujinshi) Color(0xFFCC9999 + 0x333333) else disabledContainerColor,
                contentColor = if (flagDoujinshi) Color(0xFFCC9999 - 0x666666) else disabledContentColor
            ),
            modifier = Modifier.fillMaxWidth(0.33f)
        ) { Text("doujinshi") }
        Button(
            onClick = {
                typeOnOff(2, !flagManga)
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (flagManga) Color(0xFFCC99CC + 0x333333) else disabledContainerColor,
                contentColor = if (flagManga) Color(0xFFCC99CC - 0x666666) else disabledContentColor
            ),
            modifier = Modifier.fillMaxWidth(0.33f)
        ) { Text("manga") }
        Button(
            onClick = {
                typeOnOff(3, !flagArtistcg)
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (flagArtistcg) Color(0xFF99CCCC + 0x333333) else disabledContainerColor,
                contentColor = if (flagArtistcg) Color(0xFF99CCCC - 0x666666) else disabledContentColor
            ),
            modifier = Modifier.fillMaxWidth(0.33f)
        ) { Text("artistcg") }
        Button(
            onClick = {
                typeOnOff(4, !flagGamecg)
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (flagGamecg) Color(0xFF9999CC + 0x333333) else disabledContainerColor,
                contentColor = if (flagGamecg) Color(0xFF9999CC - 0x666666) else disabledContentColor
            ),
            modifier = Modifier.fillMaxWidth(0.5f)
        ) { Text("gamecg") }
        Button(
            onClick = {
                typeOnOff(5, !flagImageset)
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (flagImageset) Color(0xFF999999 + 0x333333) else disabledContainerColor,
                contentColor = if (flagImageset) Color(0xFF999999 - 0x666666) else disabledContentColor
            ),
            modifier = Modifier.fillMaxWidth(0.5f)
        ) { Text("imageset") }
    }
}
