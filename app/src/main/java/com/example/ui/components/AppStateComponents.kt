package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.motion.BouncyDialog
import com.example.ui.theme.AppTheme
import com.example.util.ActionDebouncer
import com.example.util.AmountInputFormatter

/**
 * Remembers a click handler guarded by a 400 ms debounce window to prevent double-taps
 * on payment confirmations and destructive actions.
 */
@Composable
fun rememberDebouncedAction(
    intervalMs: Long = ActionDebouncer.DEFAULT_INTERVAL_MS,
    onAction: () -> Unit
): () -> Unit {
    val debouncer = remember(intervalMs) { ActionDebouncer(intervalMs) }
    return {
        if (debouncer.tryAcquire()) {
            onAction()
        }
    }
}

/**
 * Consistent error state with a clear Indonesian message and optional "Coba lagi" retry button.
 */
@Composable
fun AppErrorState(
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.ErrorOutline,
    retryLabel: String = "Coba lagi",
    onRetry: (() -> Unit)? = null
) {
    val colors = AppTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.danger,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
            textAlign = TextAlign.Center
        )
        if (onRetry != null) {
            AppButton(
                text = retryLabel,
                onClick = onRetry,
                variant = AppButtonVariant.SECONDARY,
                testTag = "error_retry_button"
            )
        }
    }
}

/**
 * Consistent offline or permission-denied state with a single clear call to action.
 */
@Composable
fun AppPermissionState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.CloudOff,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = AppTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.warning,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            AppButton(
                text = actionLabel,
                onClick = onAction,
                variant = AppButtonVariant.PRIMARY,
                testTag = "permission_action_button"
            )
        }
    }
}

/**
 * Shared confirmation dialog for destructive actions (void, hapus, pulihkan, reset).
 * Enforces consistent wording, visual styling, loading disable state, and 400 ms debounce.
 */
@Composable
fun AppConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isDestructive: Boolean = true,
    dismissLabel: String = "Batal",
    isSubmitting: Boolean = false,
    confirmTestTag: String? = null
) {
    val colors = AppTheme.colors
    val debouncedConfirm = rememberDebouncedAction(onAction = onConfirm)
    var shown by remember { mutableStateOf(true) }
    var confirmAfterExit by remember { mutableStateOf(false) }

    BouncyDialog(
        visible = shown,
        onDismissRequest = { if (!isSubmitting) shown = false },
        onDismissFinished = {
            if (confirmAfterExit) {
                confirmAfterExit = false
                debouncedConfirm()
            } else {
                onDismiss()
            }
        }
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { if (!isSubmitting) shown = false },
                enabled = !isSubmitting
            ) {
                Text(
                    text = dismissLabel,
                    color = colors.onSurfaceVariant
                )
            }
            TextButton(
                onClick = {
                    if (!isSubmitting) {
                        confirmAfterExit = true
                        shown = false
                    }
                },
                enabled = !isSubmitting,
                modifier = if (confirmTestTag != null) Modifier.testTag(confirmTestTag) else Modifier
            ) {
                Text(
                    text = if (isSubmitting) "Memproses..." else confirmLabel,
                    color = if (isDestructive) colors.danger else colors.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Rupiah amount text field with:
 * - numeric keyboard and configurable IME action
 * - live Indonesian dot thousand separators with stable caret
 * - select-all on initial focus for rapid entry/overwrite
 * - tabular numerals
 */
@Composable
fun AppAmountTextField(
    digits: String,
    onDigitsChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "0",
    prefixText: String = "Rp ",
    isError: Boolean = false,
    supportingText: String? = null,
    maxDigits: Int = AmountInputFormatter.DEFAULT_MAX_DIGITS,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
    testTag: String? = null
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    val formattedFromParent = AmountInputFormatter.formatDigitsWithSeparators(digits)
    var fieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = formattedFromParent,
                selection = TextRange(formattedFromParent.length)
            )
        )
    }
    var hasFocusedOnce by remember { mutableStateOf(false) }

    // Keep internal value synced when parent updates digits externally (e.g. quick cash buttons / reset).
    if (AmountInputFormatter.sanitizeDigits(fieldValue.text, maxDigits) != AmountInputFormatter.sanitizeDigits(digits, maxDigits)) {
        fieldValue = TextFieldValue(
            text = formattedFromParent,
            selection = TextRange(formattedFromParent.length)
        )
    }

    OutlinedTextField(
        value = fieldValue,
        onValueChange = { incoming ->
            val updated = AmountInputFormatter.formatWithCaret(
                previousText = fieldValue.text,
                previousCaret = fieldValue.selection.end,
                newText = incoming.text,
                newCaret = incoming.selection.end,
                maxDigits = maxDigits
            )
            fieldValue = TextFieldValue(
                text = updated.formattedText,
                selection = TextRange(updated.caretOffset)
            )
            onDigitsChange(updated.digits)
        },
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .onFocusChanged { focusState ->
                if (focusState.isFocused && !hasFocusedOnce && fieldValue.text.isNotEmpty()) {
                    hasFocusedOnce = true
                    fieldValue = fieldValue.copy(selection = TextRange(0, fieldValue.text.length))
                } else if (!focusState.isFocused) {
                    hasFocusedOnce = false
                }
            },
        label = label?.let { { Text(it) } },
        placeholder = { Text(placeholder) },
        prefix = {
            Text(
                text = prefixText,
                style = AppTheme.moneyTextStyle.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize),
                color = colors.onSurfaceVariant
            )
        },
        textStyle = AppTheme.moneyTextStyle.copy(
            fontSize = MaterialTheme.typography.titleMedium.fontSize,
            color = colors.onSurface
        ),
        singleLine = true,
        isError = isError,
        supportingText = supportingText?.let {
            { Text(it, color = if (isError) colors.danger else colors.onSurfaceVariant) }
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onDone = { onImeAction?.invoke() },
            onNext = { onImeAction?.invoke() }
        ),
        shape = shapes.input,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.primary,
            unfocusedBorderColor = colors.outline,
            focusedContainerColor = colors.surface,
            unfocusedContainerColor = colors.surface,
            focusedTextColor = colors.onSurface,
            unfocusedTextColor = colors.onSurface,
            errorBorderColor = colors.danger
        )
    )
}
