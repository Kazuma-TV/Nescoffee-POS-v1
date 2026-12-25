package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.motion.AppSheet
import com.example.ui.motion.AppSideDrawer
import com.example.ui.motion.BouncyDialog
import com.example.ui.motion.MotionTokens
import com.example.ui.motion.SheetDetent
import com.example.ui.motion.presentedBehind
import com.example.ui.theme.AppStyle
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

data class AppBannerData(
    val id: Long = System.nanoTime(),
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val isWarning: Boolean = false,
    val isError: Boolean = false,
    val durationMs: Long = 3_200L
)

@Stable
class AppOverlayState {
    private var nextSheetId = 0L
    var activeSheet by mutableStateOf<(@Composable (dismiss: () -> Unit) -> Unit)?>(null)
        private set
    var activeSheetId by mutableStateOf(0L)
        private set
    var activeSheetTwoDetents by mutableStateOf(true)
        private set
    var activeSheetInitialDetent by mutableStateOf(SheetDetent.MEDIUM)
        private set
    var activeSheetForceLargeOnly by mutableStateOf(false)
        private set
    var activeSheetAllowMediumDetent by mutableStateOf(true)
        private set
    var activeSheetAutoExpandOnIme by mutableStateOf(true)
        private set
    var activeSheetLargeDetentFraction by mutableFloatStateOf(MotionTokens.SheetLargeDetentFraction)
        private set
    var activeSheetOwnerKey by mutableStateOf<String?>(null)
        private set
    private var activeSheetOnDismissed: (() -> Unit)? = null

    var activeDrawer by mutableStateOf<(@Composable (dismiss: () -> Unit) -> Unit)?>(null)
        private set
    var activeDrawerVisible by mutableStateOf(false)
        private set
    var activeDrawerFromEnd by mutableStateOf(true)
        private set
    var activeDrawerOwnerKey by mutableStateOf<String?>(null)
        private set

    var activeDialog by mutableStateOf<(@Composable (dismiss: () -> Unit) -> Unit)?>(null)
        private set
    var activeDialogVisible by mutableStateOf(false)
        private set
    var activeDialogOwnerKey by mutableStateOf<String?>(null)
        private set

    var activeMenu by mutableStateOf<(@Composable (dismiss: () -> Unit) -> Unit)?>(null)
        private set
    var activeMenuOrigin by mutableStateOf(TransformOrigin.Center)
        private set
    var activeMenuOwnerKey by mutableStateOf<String?>(null)
        private set

    var currentBanner by mutableStateOf<AppBannerData?>(null)
        private set
    var currentOwnerKey by mutableStateOf<String?>(null)
    var externalSheetLargeProgress by mutableFloatStateOf(0f)
        private set

    fun updateSheetLargeProgress(progress: Float) {
        externalSheetLargeProgress = progress.coerceIn(0f, 1f)
    }

    val hasModalOverlay: Boolean
        get() = activeSheet != null || activeDrawerVisible || activeDialogVisible

    fun showSheet(
        twoDetents: Boolean = true,
        initialDetent: SheetDetent = SheetDetent.MEDIUM,
        forceLargeOnly: Boolean = false,
        allowMediumDetent: Boolean = true,
        autoExpandOnIme: Boolean = true,
        largeDetentFraction: Float = MotionTokens.SheetLargeDetentFraction,
        onDismissed: (() -> Unit)? = null,
        ownerKey: String? = currentOwnerKey,
        content: @Composable (dismiss: () -> Unit) -> Unit
    ) {
        val effectiveForceLarge = forceLargeOnly || !allowMediumDetent
        activeSheetId = ++nextSheetId
        activeSheetTwoDetents = twoDetents && !effectiveForceLarge
        activeSheetInitialDetent = if (effectiveForceLarge) SheetDetent.LARGE else initialDetent
        activeSheetForceLargeOnly = effectiveForceLarge
        activeSheetAllowMediumDetent = allowMediumDetent
        activeSheetAutoExpandOnIme = autoExpandOnIme
        activeSheetLargeDetentFraction = largeDetentFraction
        activeSheetOnDismissed = onDismissed
        activeSheetOwnerKey = ownerKey
        activeSheet = content
    }

    fun dismissSheet() {
        val cb = activeSheetOnDismissed
        activeSheetOnDismissed = null
        activeSheet = null
        activeSheetOwnerKey = null
        activeSheetForceLargeOnly = false
        activeSheetAllowMediumDetent = true
        activeSheetAutoExpandOnIme = true
        activeSheetInitialDetent = SheetDetent.MEDIUM
        activeSheetLargeDetentFraction = MotionTokens.SheetLargeDetentFraction
        cb?.invoke()
    }

    fun showDrawer(
        fromEnd: Boolean = true,
        ownerKey: String? = currentOwnerKey,
        content: @Composable (dismiss: () -> Unit) -> Unit
    ) {
        activeDrawerFromEnd = fromEnd
        activeDrawerOwnerKey = ownerKey
        activeDrawer = content
        activeDrawerVisible = true
    }

    fun dismissDrawer() {
        activeDrawerVisible = false
    }

    internal fun clearDrawerAfterExit() {
        if (!activeDrawerVisible) {
            activeDrawer = null
            activeDrawerOwnerKey = null
        }
    }

    fun showDialog(
        ownerKey: String? = currentOwnerKey,
        content: @Composable (dismiss: () -> Unit) -> Unit
    ) {
        activeDialogOwnerKey = ownerKey
        activeDialog = content
        activeDialogVisible = true
    }

    fun dismissDialog() {
        activeDialogVisible = false
    }

    internal fun clearDialogAfterExit() {
        if (!activeDialogVisible) {
            activeDialog = null
            activeDialogOwnerKey = null
        }
    }

    fun showMenu(
        origin: TransformOrigin = TransformOrigin(1f, 0f),
        ownerKey: String? = currentOwnerKey,
        content: @Composable (dismiss: () -> Unit) -> Unit
    ) {
        activeMenuOrigin = origin
        activeMenuOwnerKey = ownerKey
        activeMenu = content
    }

    fun dismissMenu() {
        activeMenu = null
        activeMenuOwnerKey = null
    }

    fun showBanner(banner: AppBannerData) {
        currentBanner = banner
    }

    fun dismissBanner() {
        currentBanner = null
    }

    /** Dismisses any sheet, drawer, dialog, or menu owned by a screen that is no longer active. */
    fun onOwnerScreenChanged(newOwnerKey: String) {
        val previousOwner = currentOwnerKey
        currentOwnerKey = newOwnerKey
        if (previousOwner != null && previousOwner != newOwnerKey) {
            externalSheetLargeProgress = 0f
            if (activeSheet != null && activeSheetOwnerKey != newOwnerKey) {
                dismissSheet()
            }
            if (activeDrawer != null && activeDrawerOwnerKey != newOwnerKey) {
                activeDrawerVisible = false
                clearDrawerAfterExit()
            }
            if (activeDialog != null && activeDialogOwnerKey != newOwnerKey) {
                activeDialogVisible = false
                clearDialogAfterExit()
            }
            if (activeMenu != null && activeMenuOwnerKey != newOwnerKey) {
                dismissMenu()
            }
        }
    }

    fun dismissAllOverlays() {
        externalSheetLargeProgress = 0f
        dismissSheet()
        activeDrawerVisible = false
        clearDrawerAfterExit()
        activeDialogVisible = false
        clearDialogAfterExit()
        dismissMenu()
    }
}

val LocalAppOverlayState = staticCompositionLocalOf<AppOverlayState> {
    error("AppOverlayHost must wrap the root content")
}

/**
 * Single root overlay host for iOS-style sheets (AppSheet), side drawers (AppSideDrawer),
 * bouncy dialogs (BouncyDialog), anchor menus, and banners.
 * - Large-detent sheet drags drive the presenter effect (scale 0.94, corner 24 dp, dim 12%).
 * - Dialogs and drawers await their exit animation before removal from composition.
 */
@Composable
fun AppOverlayHost(
    state: AppOverlayState = remember { AppOverlayState() },
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val isSheetOpen = state.activeSheet != null
    val isMenuOpen = state.activeMenu != null
    val sheetLargeProgressState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isSheetOpen) {
        if (!isSheetOpen) sheetLargeProgressState.floatValue = 0f
    }

    val largeProgressProvider = remember(isSheetOpen, state) {
        {
            maxOf(
                if (isSheetOpen) sheetLargeProgressState.floatValue else 0f,
                state.externalSheetLargeProgress
            )
        }
    }

    BackHandler(enabled = isMenuOpen) {
        state.dismissMenu()
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalAppOverlayState provides state) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .then(
                    if (motion.level == ResolvedMotionLevel.PENUH) {
                        Modifier.drawBehind {
                            if (largeProgressProvider() > 0.001f) {
                                drawRect(Color.Black)
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (motion.level == ResolvedMotionLevel.PENUH) {
                            Modifier.presentedBehind(
                                progressProvider = largeProgressProvider,
                                motionLevel = motion.level
                            )
                        } else {
                            Modifier
                        }
                    )
            ) {
                content()
            }

            // Sheet overlay (28 dp top radius, PrimarySpring, keyed per sheet instance so switching sheets resets height/detent)
            state.activeSheet?.let { sheetContent ->
                androidx.compose.runtime.key(state.activeSheetId) {
                    AppSheet(
                        visible = true,
                        twoDetents = state.activeSheetTwoDetents,
                        initialDetent = state.activeSheetInitialDetent,
                        forceLargeOnly = state.activeSheetForceLargeOnly,
                        allowMediumDetent = state.activeSheetAllowMediumDetent,
                        autoExpandOnIme = state.activeSheetAutoExpandOnIme,
                        largeDetentFraction = state.activeSheetLargeDetentFraction,
                        onLargeDetentProgress = { p ->
                            if (motion.level == ResolvedMotionLevel.PENUH) {
                                sheetLargeProgressState.floatValue = p
                            }
                        },
                        onDismiss = {
                            sheetLargeProgressState.floatValue = 0f
                            state.dismissSheet()
                        }
                    ) { dismiss ->
                        sheetContent(dismiss)
                    }
                }
            }

            // Side drawer overlay (filter / export panels)
            state.activeDrawer?.let { drawerContent ->
                AppSideDrawer(
                    visible = state.activeDrawerVisible,
                    fromEnd = state.activeDrawerFromEnd,
                    onDismiss = { state.dismissDrawer() },
                    onDismissFinished = { state.clearDrawerAfterExit() }
                ) {
                    drawerContent { state.dismissDrawer() }
                }
            }

            // Dialog overlay (PopSpring, awaits exit animation before clearing)
            state.activeDialog?.let { dialogContent ->
                BouncyDialog(
                    visible = state.activeDialogVisible,
                    onDismissRequest = { state.dismissDialog() },
                    onDismissFinished = { state.clearDialogAfterExit() }
                ) {
                    dialogContent { state.dismissDialog() }
                }
            }

            // Menu overlay
            state.activeMenu?.let { menuContent ->
                AppMenuOverlay(
                    origin = state.activeMenuOrigin,
                    onDismiss = { state.dismissMenu() },
                    content = { menuContent { state.dismissMenu() } }
                )
            }

            // Banner / Toast overlay
            state.currentBanner?.let { banner ->
                AppBannerOverlay(
                    banner = banner,
                    onDismiss = { state.dismissBanner() }
                )
            }
        }
    }
}

@Composable
private fun AppMenuOverlay(
    origin: TransformOrigin,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    val motion = AppTheme.motion
    val scale = remember { Animatable(if (motion.level != ResolvedMotionLevel.PENUH) 1f else 0.6f) }
    val alpha = remember { Animatable(if (motion.isOff) 1f else 0f) }

    LaunchedEffect(Unit) {
        when (motion.level) {
            ResolvedMotionLevel.MATI -> Unit
            ResolvedMotionLevel.HEMAT -> {
                alpha.animateTo(1f, tween(MotionTokens.HematFadeMs, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            }
            ResolvedMotionLevel.PENUH -> {
                launch { scale.animateTo(1f, MotionTokens.PopSpring) }
                launch { alpha.animateTo(1f, tween(MotionTokens.FadeThroughInMs)) }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha.value * 0.35f }
                .background(colors.scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )
        AppGlassBox(
            shape = shapes.card,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 56.dp, end = 16.dp)
                .graphicsLayer {
                    transformOrigin = origin
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                }
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun AppBannerOverlay(
    banner: AppBannerData,
    onDismiss: () -> Unit
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    val motion = AppTheme.motion
    val isM3 = colors.style == AppStyle.MATERIAL3
    var dragOffsetY by remember(banner.id) { mutableFloatStateOf(0f) }

    LaunchedEffect(banner.id) {
        delay(banner.durationMs)
        onDismiss()
    }

    val containerTint = when {
        banner.isError -> colors.dangerContainer
        banner.isWarning -> colors.warningContainer
        isM3 -> colors.onSurface
        else -> colors.surface
    }
    val textColor = when {
        banner.isError -> colors.danger
        banner.isWarning -> colors.warning
        isM3 -> colors.surface
        else -> colors.onSurface
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isM3) Modifier.padding(bottom = 84.dp) else Modifier.statusBarsPadding().padding(top = 8.dp)),
        contentAlignment = if (isM3) Alignment.BottomCenter else Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = true,
            enter = if (motion.isOff) fadeIn(tween(0))
            else fadeIn(tween(motion.shortMs)) + slideInVertically { if (isM3) it else -it },
            exit = if (motion.isOff) fadeOut(tween(0))
            else fadeOut(tween(motion.shortMs)) + slideOutVertically { if (isM3) it else -it }
        ) {
            AppGlassBox(
                shape = shapes.card,
                tintColor = containerTint,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .graphicsLayer { translationY = dragOffsetY }
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            if ((!isM3 && delta < 0f) || (isM3 && delta > 0f)) {
                                dragOffsetY += delta
                            }
                        },
                        onDragStopped = {
                            if (abs(dragOffsetY) > 64f) onDismiss() else dragOffsetY = 0f
                        }
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = banner.message,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor,
                        modifier = Modifier.weight(1f)
                    )
                    if (banner.actionLabel != null && banner.onAction != null) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = {
                            banner.onAction.invoke()
                            onDismiss()
                        }) {
                            Text(
                                text = banner.actionLabel,
                                color = if (isM3) colors.primaryContainer else colors.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
