package com.example.khitomiviewer.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.khitomiviewer.AutoPlaySettings
import com.example.khitomiviewer.viewmodel.ViewMangaViewModel
import kotlinx.coroutines.delay

@Composable
fun AutoPlayDialog(isAutoPlayDialogOpen: MutableState<Boolean>) {
    if (!isAutoPlayDialogOpen.value) return
    val model: ViewMangaViewModel = viewModel(LocalActivity.current as ComponentActivity)
    val saved = model.autoPlaySettings.collectAsState(null).value ?: return
    AutoPlayOptions(
        saved = saved,
        onDismiss = { isAutoPlayDialogOpen.value = false },
        onStart = {
            model.startAutoPlay(it)
            isAutoPlayDialogOpen.value = false
        }
    )
}

private val presets = listOf(3, 5, 7, 10, 15, 30).chunked(3)

@Composable
internal fun AutoPlayOptions(
    saved: AutoPlaySettings,
    onDismiss: () -> Unit,
    onStart: (AutoPlaySettings) -> Unit
) {
    var text by rememberSaveable { mutableStateOf(saved.secondsText) }
    var loop by rememberSaveable { mutableStateOf(saved.loop) }
    val tenths = AutoPlaySettings.parseTenths(text)
    val range = AutoPlaySettings.range

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("자동 넘기기") },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
        confirmButton = {
            TextButton(
                enabled = tenths != null,
                onClick = { tenths?.let { onStart(AutoPlaySettings(it, loop)) } }
            ) { Text("시작") }
        },
        text = {
            val focus = LocalFocusManager.current
            fun changePeriod(value: Int) {
                focus.clearFocus()
                text = AutoPlaySettings(value.coerceIn(range)).secondsText
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StepButton(increase = false, enabled = tenths != null && tenths > range.first) {
                        tenths?.let { changePeriod(it - 1) }
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("주기") },
                        suffix = { Text("초") },
                        singleLine = true,
                        isError = tenths == null,
                        textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        modifier = Modifier.weight(1f)
                    )
                    StepButton(increase = true, enabled = tenths != null && tenths < range.last) {
                        tenths?.let { changePeriod(it + 1) }
                    }
                }
                Text(
                    if (tenths == null) "1~30초 사이로 소수점 한 자리까지 입력하세요."
                    else "1~30초 · 0.1초 단위로 조절",
                    color = if (tenths == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                for (row in presets) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (seconds in row) {
                            val active = tenths == seconds * 10
                            OutlinedButton(
                                onClick = { changePeriod(seconds * 10) },
                                modifier = Modifier.weight(1f).semantics { selected = active },
                                contentPadding = PaddingValues(4.dp),
                                colors = if (active) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(),
                                border = if (active) null else ButtonDefaults.outlinedButtonBorder(enabled = true)
                            ) { Text("${seconds}초") }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().toggleable(loop, role = Role.Switch) { loop = it },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("반복")
                    Switch(checked = loop, onCheckedChange = null)
                }
            }
        }
    )
}

@Composable
private fun StepButton(increase: Boolean, enabled: Boolean, onStep: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val step by rememberUpdatedState(onStep)
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(pressed, enabled) {
        repeated = false
        if (!pressed || !enabled) return@LaunchedEffect
        delay(400)
        while (true) {
            repeated = true
            step()
            delay(80)
        }
    }
    FilledTonalIconButton(
        enabled = enabled,
        interactionSource = source,
        onClick = {
            if (!repeated) step()
            repeated = false
        }
    ) {
        if (increase) Icon(Icons.Default.Add, "0.1초 증가")
        else Icon(Icons.Default.Remove, "0.1초 감소")
    }
}
