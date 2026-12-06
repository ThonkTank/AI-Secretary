package de.thonktank.autosecretary.presentation.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import de.thonktank.autosecretary.DayPalette

internal val LocalEditorFocusedInputTag = staticCompositionLocalOf<MutableState<String?>> {
    error("Task editor focus registry is missing")
}

@Composable
internal fun EditorInput(
    value: String,
    onValueChange: (String) -> Unit,
    palette: DayPalette,
    modifier: Modifier = Modifier,
    hint: String = "",
    multiline: Boolean = false,
    error: Boolean = false,
    number: Boolean = false,
    textSize: Int = if (number) 23 else 17,
    serif: Boolean = number,
    focusRequester: FocusRequester? = null,
    tag: String? = null,
) {
    val localFocusRequester = remember { FocusRequester() }
    val activeFocusRequester = focusRequester ?: localFocusRequester
    val focusedInputTag = LocalEditorFocusedInputTag.current
    val lifecycle = (LocalContext.current as? LifecycleOwner)?.lifecycle
    var restorationPending by remember(tag) {
        mutableStateOf(tag != null && focusedInputTag.value == tag)
    }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(restorationPending, windowFocused) {
        if (restorationPending && windowFocused) {
            activeFocusRequester.requestFocus()
            keyboard?.show()
        }
    }
    val underline = if (error) Color.argb(palette.bad) else Color.argb(palette.accent)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .focusRequester(activeFocusRequester)
            .onFocusChanged {
                if (it.isFocused) {
                    focusedInputTag.value = tag
                    restorationPending = false
                } else if (!restorationPending && focusedInputTag.value == tag &&
                    lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
                ) {
                    focusedInputTag.value = null
                }
            }
            .then(if (tag == null) Modifier else Modifier.testTag(tag))
            .defaultMinSize(minHeight = if (multiline) 56.dp else 48.dp)
            .drawBehind {
                drawLine(
                    color = underline,
                    start = androidx.compose.ui.geometry.Offset(0f, size.height - 1.dp.toPx()),
                    end = androidx.compose.ui.geometry.Offset(size.width, size.height - 1.dp.toPx()),
                    strokeWidth = if (error) 2.dp.toPx() else 1.dp.toPx(),
                )
            }
            .padding(top = 2.dp, bottom = 6.dp),
        textStyle = TextStyle(
            color = Color.argb(palette.ink),
            fontSize = textSize.sp,
            fontFamily = if (serif) EditorSerif else EditorSans,
        ),
        singleLine = !multiline,
        keyboardOptions = if (number) KeyboardOptions.Default.copy(
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
        ) else KeyboardOptions.Default,
        cursorBrush = SolidColor(Color.argb(palette.accent)),
        decorationBox = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && hint.isNotEmpty()) {
                    EditorText(hint, Color.argb(palette.hint), textSize, serif = serif)
                }
                field()
            }
        },
    )
}

@Composable
internal fun NumberInput(
    value: Int?,
    @StringRes unit: Int,
    palette: DayPalette,
    onValueChange: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
    focusRequester: FocusRequester? = null,
) {
    androidx.compose.foundation.layout.Column(modifier = modifier) {
        EditorInput(
            value = value?.toString().orEmpty(),
            onValueChange = { onValueChange(it.filter(Char::isDigit).toIntOrNull()) },
            palette = palette,
            modifier = Modifier.fillMaxWidth().heightIn(min = 45.dp),
            number = true,
            tag = tag,
            focusRequester = focusRequester,
        )
        EditorText(
            stringResource(unit),
            Color.argb(palette.hint),
            14,
            serif = false,
        )
    }
}
