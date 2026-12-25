package com.jaso1000.walkerlab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * A menu: a bottom sheet on phones, a card in the middle on TV. It's its
 * own window, so the remote can't wander onto the page behind, and focus returns there afterwards.
 */
@Composable
fun Menu(title: String?, onDismiss: () -> Unit, cancel: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val tv = LocalTv.current
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CompositionLocalProvider(LocalFocusMemory provides remember { FocusMemory() }) {
            val focus = remember { FocusRequester() }
            if (tv) LaunchedEffect(Unit) { kotlinx.coroutines.delay(40); runCatching { focus.requestFocus(FocusDirection.Enter) } }
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (tv) 0.6f else 0.5f)).pointerInput(Unit) { detectTapGestures { onDismiss() } },
                contentAlignment = if (tv) Alignment.Center else Alignment.BottomCenter,
            ) {
                val shape = if (tv) RoundedCornerShape(16.dp) else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                val max = LocalConfiguration.current.screenHeightDp.dp * (if (tv) 0.84f else 0.8f)
                Column(
                    // Still holding the OK that opened this menu: that mustn't press the first thing in it.
                    (if (tv) Modifier.width(460.dp).onPreviewKeyEvent { it.nativeKeyEvent.repeatCount > 0 && (it.key == Key.DirectionCenter || it.key == Key.Enter || it.key == Key.NumPadEnter) } else Modifier.fillMaxWidth().widthIn(max = 640.dp)).heightIn(max = max).clip(shape).background(C.surface)
                        .pointerInput(Unit) { detectTapGestures {} }
                        .then(if (tv) Modifier else Modifier.navigationBarsPadding().imePadding()).padding(8.dp),
                ) {
                    if (title != null) Text(title, color = C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, modifier = Modifier.padding(14.dp))
                    Column(Modifier.weight(1f, fill = false).focusRequester(focus).focusGroup().verticalScroll(rememberScrollState()), content = content)
                    if (cancel && !tv) MenuItem("Cancel", onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
fun MenuItem(label: String, detail: String? = null, selected: Boolean = false, icon: String? = null, tint: Color = C.textSecondary, danger: Boolean = false, chevron: Boolean = false, onClick: () -> Unit) {
    Hairline()
    Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(8.dp), onClick = onClick) { focused ->
        Row(Modifier.fillMaxWidth().background(if (focused) C.surfaceAlt else Color.Transparent).padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, 18.dp, tint)
            Column(Modifier.weight(1f)) {
                Text(label, color = if (danger) C.danger else if (selected) C.brand else C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (detail != null) Text(detail, color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
            }
            if (selected) Icon(Ion.checkmark, 18.dp, C.brand)
            if (chevron) Icon(Ion.chevronForward, 16.dp, C.textSecondary)
        }
    }
}

/** Yes/no for anything that can't be undone. */
@Composable
fun Confirm(title: String, message: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    Menu(null, onDismiss) {
        Text(title, color = C.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp))
        Text(message, color = C.textSecondary, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(14.dp))
        if (LocalTv.current) MenuItem("Cancel", onClick = onDismiss)
        MenuItem(action, danger = true) { onDismiss(); onConfirm() }
    }
}

/** Asks for a line of text (or two, for a password change). */
@Composable
fun Prompt(title: String, fields: List<PromptField>, action: String, onDismiss: () -> Unit, error: String? = null, busy: Boolean = false, onDone: (List<String>) -> Unit) {
    val values = remember { mutableStateListOf(*fields.map { it.initial }.toTypedArray()) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(120); runCatching { first.requestFocus() } }
    Menu(null, onDismiss) {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
            Text(title, color = C.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            fields.forEachIndexed { i, f ->
                Field(values[i], { values[i] = it }, placeholder = f.placeholder, label = f.label, secret = f.secret, focusRequester = if (i == 0) first else remember { FocusRequester() }, onSubmit = { if (i == fields.lastIndex) onDone(values.toList()) })
            }
            if (error != null) Text(error, color = C.danger, fontSize = 13.sp)
            ActionButton(action, primary = true, modifier = Modifier.fillMaxWidth(), busy = busy) { onDone(values.toList()) }
        }
    }
}

data class PromptField(val label: String? = null, val placeholder: String = "", val initial: String = "", val secret: Boolean = false)
