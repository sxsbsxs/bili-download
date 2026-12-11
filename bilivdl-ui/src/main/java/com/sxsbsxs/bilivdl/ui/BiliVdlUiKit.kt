package com.sxsbsxs.bilivdl.ui

import android.content.Context
import android.content.res.ColorStateList
import android.util.TypedValue
import android.graphics.Typeface
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

/**
 * Shared building blocks for screens implemented outside the fragment layouts.
 * Keep page chrome and controls consistent without coupling business logic to XML.
 */
fun Modifier.biliTabSwipe(onSwipe: (Int) -> Unit): Modifier = pointerInput(Unit) {
    var horizontalDistance = 0f
    detectHorizontalDragGestures(
        onHorizontalDrag = { change, dragAmount ->
            horizontalDistance += dragAmount
            change.consume()
        },
        onDragEnd = {
            val threshold = 56.dp.toPx()
            if (abs(horizontalDistance) >= threshold) onSwipe(if (horizontalDistance < 0f) 1 else -1)
            horizontalDistance = 0f
        },
        onDragCancel = { horizontalDistance = 0f }
    )
}

/**
 * Compose-first primitives for newly migrated screens. The View factories below
 * remain compatibility bridges for existing Fragment/XML callers and should not
 * be used by new Composables.
 */
@Composable
internal fun BiliComposeToolbar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "返回")
            }
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            actions()
        }
    }
}

@Composable
internal fun BiliComposePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun BiliComposeOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun BiliComposeCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(content = content)
    }
}

/** Hosts a legacy View subtree in an M3 card while the screen is migrated incrementally. */
@Composable
internal fun BiliComposeViewSurface(
    view: View,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        AndroidView(
            factory = { view.apply { clipToOutline = true } },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Wraps a legacy RecyclerView in the same themed M3 surface as Compose cards. */
@Composable
internal fun BiliComposeRecyclerSurface(
    recyclerView: RecyclerView,
    modifier: Modifier = Modifier
) {
    val containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        tonalElevation = 1.dp
    ) {
        AndroidView(
            factory = { recyclerView.apply { setBackgroundColor(containerColor.toArgb()) } },
            update = { it.setBackgroundColor(containerColor.toArgb()) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BiliComposeCardPreview() {
    BiliVdlTheme {
        BiliComposeCard(modifier = Modifier.padding(Spacing.md)) {
            Text("BiliDl", modifier = Modifier.padding(Spacing.md), style = MaterialTheme.typography.titleMedium)
        }
    }
}

object BiliVdlUiKit {
    fun color(context: Context, id: Int): Int = ContextCompat.getColor(context, id)

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    /** Keep poster cards readable while using available width on tablets and foldables. */
    fun videoGridSpanCount(context: Context): Int {
        val configuredWidth = context.resources.configuration.screenWidthDp
        val widthDp = if (configuredWidth > 0) configuredWidth else {
            (context.resources.displayMetrics.widthPixels / context.resources.displayMetrics.density).toInt()
        }
        return when {
            widthDp < 600 -> 2
            widthDp < 840 -> 3
            else -> 4
        }
    }

    /** Keep poster art at a true 16:9 ratio for the current window and grid span. */
    fun updatePosterFrameHeight(itemView: View, frame: View) {
        val recycler = itemView.parent as? RecyclerView ?: return
        val availableWidth = recycler.width - recycler.paddingLeft - recycler.paddingRight
        if (availableWidth <= 0) {
            itemView.post { updatePosterFrameHeight(itemView, frame) }
            return
        }
        val spanCount = (recycler.layoutManager as? GridLayoutManager)?.spanCount ?: 1
        val margins = (itemView.layoutParams as? RecyclerView.LayoutParams)?.let {
            it.leftMargin + it.rightMargin
        } ?: 0
        val itemWidth = (availableWidth / spanCount - margins).coerceAtLeast(1)
        val targetHeight = (itemWidth * 9f / 16f + 0.5f).toInt()
        if (frame.layoutParams.height != targetHeight) {
            frame.layoutParams = frame.layoutParams.apply { height = targetHeight }
        }
    }

    fun pageRoot(context: Context): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(context, R.color.app_background))
        }

    fun toolbar(
        context: Context,
        title: String,
        onBack: () -> Unit,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        dark: Boolean = false
    ): MaterialToolbar = MaterialToolbar(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(context, 60)
        )
        setBackgroundColor(color(context, if (dark) R.color.black else R.color.surface))
        val foregroundColor = color(context, if (dark) R.color.white else R.color.content_primary)
        setTitleTextColor(foregroundColor)
        if (!dark) setTitleTextAppearance(context, R.style.BiliVdlToolbarTitle)
        setContentInsetsRelative(dp(context, 16), dp(context, 16))
        this.title = title
        navigationIcon = ContextCompat.getDrawable(context, R.drawable.ic_nav_back)
            ?.mutate()
            ?.apply { setTint(foregroundColor) }
        navigationContentDescription = "返回"
        setNavigationOnClickListener { onBack() }
        elevation = 0f
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            menu.add(actionLabel).apply {
                setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            }
            setOnMenuItemClickListener {
                onAction()
                true
            }
        }
    }

    fun sectionTitle(context: Context, value: String): TextView =
        TextView(context).apply {
            text = value
            setTextAppearance(context, R.style.BiliVdlSectionTitle)
        }

    fun bodyText(context: Context, value: String): TextView =
        TextView(context).apply {
            text = value
            setTextAppearance(context, R.style.BiliVdlBody)
        }

    fun secondaryText(context: Context, value: String): TextView =
        TextView(context).apply {
            text = value
            setTextAppearance(context, R.style.BiliVdlSecondary)
        }

    fun primaryButton(context: Context, value: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context).apply {
            text = value
            isAllCaps = false
            minHeight = dp(context, 48)
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(context, 14)
            rippleColor = ColorStateList.valueOf(color(context, R.color.ripple_neutral))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                color(context, R.color.action_primary_bg)
            )
            setTextColor(color(context, R.color.action_primary_text))
            setOnClickListener { onClick() }
        }

    fun outlinedButton(context: Context, value: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = value
            isAllCaps = false
            minHeight = dp(context, 48)
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(context, 12)
            rippleColor = ColorStateList.valueOf(color(context, R.color.ripple_neutral))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            strokeWidth = dp(context, 1)
            strokeColor = android.content.res.ColorStateList.valueOf(
                color(context, R.color.outline_control)
            )
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                color(context, R.color.surface)
            )
            setTextColor(color(context, R.color.action_secondary_text))
            setOnClickListener { onClick() }
        }

    fun surfaceCard(context: Context, radiusDp: Int = 18): MaterialCardView =
        MaterialCardView(context).apply {
            radius = dp(context, radiusDp.coerceIn(0, 24)).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(color(context, R.color.surface))
            strokeWidth = dp(context, 1)
            setStrokeColor(color(context, R.color.outline_subtle))
        }
}
