package com.sxsbsxs.bilivdl.ui

import android.content.Context
import android.view.WindowManager
import android.content.res.ColorStateList
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import androidx.appcompat.view.ContextThemeWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Shared BiliTools-style dialog surface, outline and dim amount. */
internal object BiliVdlDialogDefaults {
    val containerColor: Color
        @Composable get() = MaterialTheme.colorScheme.surface

    val outlineColor: Color
        @Composable get() = MaterialTheme.colorScheme.outlineVariant

    const val scrimAlpha = 0.32f
}

/** All Compose confirmation and editor dialogs use one consistent container. */
@Composable
internal fun BiliVdlAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    val shape = AlertDialogDefaults.shape
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect {
        window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window?.setDimAmount(BiliVdlDialogDefaults.scrimAlpha)
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.border(BorderStroke(1.dp, BiliVdlDialogDefaults.outlineColor), shape),
        dismissButton = dismissButton,
        icon = icon,
        title = title?.let { titleContent ->
            {
                ProvideTextStyle(LocalTextStyle.current.copy(fontWeight = FontWeight.Bold)) {
                    titleContent()
                }
            }
        },
        text = text,
        shape = shape,
        containerColor = BiliVdlDialogDefaults.containerColor,
        tonalElevation = 0.dp,
        properties = properties,
    )
}

/** Date picker shares the same neutral modal surface and border. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BiliVdlDatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = DatePickerDefaults.shape
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect {
        window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window?.setDimAmount(BiliVdlDialogDefaults.scrimAlpha)
    }
    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.border(BorderStroke(1.dp, BiliVdlDialogDefaults.outlineColor), shape),
        dismissButton = dismissButton,
        shape = shape,
        colors = DatePickerDefaults.colors(containerColor = BiliVdlDialogDefaults.containerColor),
        properties = properties,
        content = content,
    )
}

/** Native Material dialogs receive the same app-specific theme overlay. */
fun Context.biliVdlAlertDialogBuilder(): MaterialAlertDialogBuilder {
    val themedContext = ContextThemeWrapper(this, R.style.ThemeOverlay_BiliVdl_AlertDialog)
    val density = resources.displayMetrics.density
    val context = this
    val background = MaterialShapeDrawable(
        ShapeAppearanceModel.builder()
            .setAllCornerSizes(20f * density)
            .build()
    ).apply {
        fillColor = ColorStateList.valueOf(
            androidx.core.content.ContextCompat.getColor(context, R.color.surface)
        )
        strokeColor = ColorStateList.valueOf(
            androidx.core.content.ContextCompat.getColor(context, R.color.outline_subtle)
        )
        strokeWidth = density
    }
    return MaterialAlertDialogBuilder(themedContext).also {
        // Explicitly set the dialog surface instead of relying on the device's
        // Material overlay defaults, which can tint choice dialogs pink.
        it.setBackground(background)
    }
}
