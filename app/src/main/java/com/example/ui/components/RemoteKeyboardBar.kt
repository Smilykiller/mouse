package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.KeyboardCatalog
import com.example.ui.dialogs.CustomizeKeysDialog
import com.example.ui.theme.BorderDark
import com.example.ui.theme.BorderHighlight
import com.example.ui.theme.CardDark
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DotGreenMild
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.GrayMuted
import com.example.ui.theme.GraySecondary
import com.example.ui.theme.TrueBlack
import com.example.ui.theme.WhitePrimary

@Composable
fun RemoteKeyboardBar(
    isOpen: Boolean,
    customKeyCodes: List<String>,
    focusRequester: FocusRequester,
    onSendText: (String) -> Unit,
    onKeyPress: (String) -> Unit,
    onUpdateQuickKeys: (List<String>) -> Unit,
    onResetQuickKeys: () -> Unit,
    onClose: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    var showCustomizeDialog by remember { mutableStateOf(false) }

    // Interactive Typing State
    var liveFieldValue by remember { mutableStateOf(TextFieldValue(" ", TextRange(1))) }
    var isDraftMode by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }

    LaunchedEffect(isOpen) {
        if (isOpen) {
            focusRequester.requestFocus()
            keyboardController?.show()
        } else {
            keyboardController?.hide()
        }
    }

    AnimatedVisibility(
        visible = isOpen,
        enter = expandVertically(),
        exit = shrinkVertically(),
        modifier = modifier.fillMaxWidth()
    ) {
        Surface(
            color = if (compact) DarkSurface.copy(alpha = 0.94f) else DarkSurface,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 12.dp)
            ) {
                val activeItems = customKeyCodes.take(8).map { KeyboardCatalog.find(it) }

                if (compact) {
                    // Landscape overlay: single scrollable key strip + mode toggle + hide button so it never clips above IME.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            activeItems.forEach { keyItem ->
                                SpecialKeyButton(
                                    label = keyItem.label,
                                    compact = true,
                                    onClick = { onKeyPress(keyItem.code) }
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = CardDark,
                                border = BorderStroke(1.dp, BorderHighlight),
                                modifier = Modifier
                                    .height(28.dp)
                                    .width(30.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .clickable { showCustomizeDialog = true }
                                    .testTag("open_key_customizer_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "Customize Additional Keys (+)",
                                        tint = DotGreenMild,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        ModeToggleChip(
                            label = if (isDraftMode) "Draft" else "Live",
                            selected = true,
                            onClick = { isDraftMode = !isDraftMode }
                        )

                        IconButton(
                            onClick = {
                                keyboardController?.hide()
                                onClose()
                            },
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(CardDark)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Keyboard,
                                contentDescription = "Hide Keyboard",
                                tint = DotGreenMild,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                } else {
                    // Section: 2-Layer Grid of Custom Quick Keys (Top 4 + Bottom 4) + End Plus (+) Button
                    val topRowKeys = activeItems.take(4)
                    val bottomRowKeys = activeItems.drop(4).take(4)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                topRowKeys.forEach { keyItem ->
                                    SpecialKeyButton(
                                        label = keyItem.label,
                                        onClick = { onKeyPress(keyItem.code) }
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                bottomRowKeys.forEach { keyItem ->
                                    SpecialKeyButton(
                                        label = keyItem.label,
                                        onClick = { onKeyPress(keyItem.code) }
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CardDark,
                            border = BorderStroke(1.2.dp, BorderHighlight),
                            modifier = Modifier
                                .height(74.dp)
                                .width(46.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showCustomizeDialog = true }
                                .testTag("open_key_customizer_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Customize Additional Keys (+)",
                                    tint = DotGreenMild,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Mode Selector Bar: [Live Typing] / [Draft & Voice]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModeToggleChip(
                                label = "⚡ Live Typing",
                                selected = !isDraftMode,
                                onClick = { isDraftMode = false }
                            )
                            ModeToggleChip(
                                label = "📝 Draft & Voice",
                                selected = isDraftMode,
                                onClick = { isDraftMode = true }
                            )
                        }

                        IconButton(
                            onClick = {
                                keyboardController?.hide()
                                onClose()
                            },
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(CardDark)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Keyboard,
                                contentDescription = "Hide Keyboard",
                                tint = DotGreenMild,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                }

                // Section: Input Field based on selected mode
                val liveChangeHandler: (TextFieldValue) -> Unit = { incoming ->
                    liveFieldValue = processLiveFieldChange(
                        previous = liveFieldValue,
                        incoming = incoming,
                        onSendText = onSendText,
                        onKeyPress = onKeyPress
                    )
                }
                val liveKeyModifier = Modifier
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            (event.key == Key.Backspace || event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DEL)
                        ) {
                            onKeyPress("BACKSPACE")
                            liveFieldValue = TextFieldValue(" ", TextRange(1))
                            true
                        } else false
                    }
                    .testTag("remote_text_field")

                if (!isDraftMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (compact) {
                            CompactTypingField(
                                value = liveFieldValue,
                                onValueChange = liveChangeHandler,
                                placeholder = "Live typing • ⌫ backspace • ↵ enter",
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        onKeyPress("ENTER")
                                        liveFieldValue = TextFieldValue(" ", TextRange(1))
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .then(liveKeyModifier)
                            )
                        } else {
                            OutlinedTextField(
                                value = liveFieldValue,
                                onValueChange = liveChangeHandler,
                                placeholder = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(DotGreenMild)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Live typing • ⌫ backspace • ↵ enter",
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = GrayMuted
                                        )
                                    }
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = DotGreenMild,
                                    unfocusedBorderColor = BorderDark,
                                    focusedTextColor = WhitePrimary,
                                    unfocusedTextColor = WhitePrimary
                                ),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        onKeyPress("ENTER")
                                        liveFieldValue = TextFieldValue(" ", TextRange(1))
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .then(liveKeyModifier)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        SpecialKeyButton(
                            label = "↵ Enter",
                            compact = compact,
                            onClick = { onKeyPress("ENTER") }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (compact) {
                            BasicTextField(
                                value = draftText,
                                onValueChange = { draftText = it },
                                singleLine = true,
                                textStyle = TextStyle(color = WhitePrimary, fontSize = 12.5.sp),
                                cursorBrush = SolidColor(DotGreenMild),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    autoCorrectEnabled = true,
                                    keyboardType = KeyboardType.Text,
                                    imeAction = ImeAction.Send
                                ),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (draftText.isNotEmpty()) {
                                            onSendText(draftText)
                                            draftText = ""
                                        }
                                    }
                                ),
                                decorationBox = { inner ->
                                    Box(
                                        modifier = Modifier
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(CardDark)
                                            .border(1.dp, DotGreenMild, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (draftText.isEmpty()) {
                                            Text("Type text to send…", fontSize = 12.sp, color = GrayMuted)
                                        }
                                        inner()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focusRequester)
                                    .testTag("remote_draft_field")
                            )
                        } else {
                            OutlinedTextField(
                                value = draftText,
                                onValueChange = { draftText = it },
                                placeholder = {
                                    Text(
                                        text = "Type sentence or use voice input...",
                                        fontSize = 12.sp,
                                        color = GrayMuted
                                    )
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = DotGreenMild,
                                    unfocusedBorderColor = BorderDark,
                                    focusedTextColor = WhitePrimary,
                                    unfocusedTextColor = WhitePrimary
                                ),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    autoCorrectEnabled = true,
                                    keyboardType = KeyboardType.Text,
                                    imeAction = ImeAction.Send
                                ),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (draftText.isNotEmpty()) {
                                            onSendText(draftText)
                                            draftText = ""
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focusRequester)
                                    .testTag("remote_draft_field")
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        if (draftText.isNotEmpty()) {
                            IconButton(
                                onClick = { draftText = "" },
                                modifier = Modifier
                                    .size(if (compact) 32.dp else 36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CardDark)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear Draft",
                                    tint = GraySecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                        }

                        OutlinedButton(
                            onClick = {
                                if (draftText.isNotEmpty()) {
                                    onSendText(draftText)
                                    draftText = ""
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = if (compact) 10.dp else 16.dp, vertical = 0.dp),
                            border = BorderStroke(1.dp, DotGreenMild),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = DotGreenMild.copy(alpha = 0.15f),
                                contentColor = DotGreenMild
                            ),
                            modifier = Modifier.height(if (compact) 34.dp else 48.dp)
                        ) {
                            Text(text = "Send ↵", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showCustomizeDialog) {
        CustomizeKeysDialog(
            currentKeys = customKeyCodes,
            onSaveKeys = { newKeys -> onUpdateQuickKeys(newKeys) },
            onResetDefault = { onResetQuickKeys() },
            onDismiss = { showCustomizeDialog = false }
        )
    }
}

private fun processLiveFieldChange(
    previous: TextFieldValue,
    incoming: TextFieldValue,
    onSendText: (String) -> Unit,
    onKeyPress: (String) -> Unit
): TextFieldValue {
    val oldText = previous.text
    val newText = incoming.text
    if (newText.length > oldText.length) {
        val added = if (newText.startsWith(oldText)) {
            newText.substring(oldText.length)
        } else {
            newText.replace(" ", "")
        }
        if (added.isNotEmpty()) onSendText(added)
        return TextFieldValue(" ", TextRange(1))
    } else if (newText.length < oldText.length) {
        val deletedCount = (oldText.length - newText.length).coerceAtLeast(1)
        repeat(deletedCount) { onKeyPress("BACKSPACE") }
        return TextFieldValue(" ", TextRange(1))
    } else if (newText != " ") {
        val typed = newText.replace(" ", "")
        if (typed.isNotEmpty()) onSendText(typed)
        return TextFieldValue(" ", TextRange(1))
    }
    return incoming
}

@Composable
private fun CompactTypingField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    modifier: Modifier = Modifier
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = WhitePrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
        cursorBrush = SolidColor(DotGreenMild),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CardDark)
                    .border(1.dp, DotGreenMild, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(DotGreenMild)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = placeholder,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = GrayMuted
                    )
                }
                inner()
            }
        },
        modifier = modifier
    )
}

@Composable
private fun ModeToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) DotGreenMild.copy(alpha = 0.2f) else CardDark,
        border = BorderStroke(1.dp, if (selected) DotGreenMild else BorderDark),
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) DotGreenMild else GraySecondary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SpecialKeyButton(
    label: String,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = if (compact) 9.dp else 14.dp, vertical = 0.dp),
        border = BorderStroke(1.dp, BorderDark),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = CardDark,
            contentColor = WhitePrimary
        ),
        modifier = Modifier.height(if (compact) 28.dp else 34.dp)
    ) {
        Text(text = label, fontSize = if (compact) 10.5.sp else 11.sp, fontWeight = FontWeight.Bold)
    }
}
