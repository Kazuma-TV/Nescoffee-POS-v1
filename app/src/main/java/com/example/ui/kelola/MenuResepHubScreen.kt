package com.example.ui.kelola

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.example.ui.components.AppSegmented
import com.example.ui.components.AppTopBar
import com.example.ui.motion.SharedAxis
import com.example.ui.motion.TransitionSpecs
import com.example.ui.navigation.AppRoute
import com.example.ui.pengaturan.PengaturanScreen
import com.example.ui.pengaturan.PengaturanViewModel
import com.example.ui.theme.AppTheme

private enum class MenuResepTab(val label: String, val sectionKey: String) {
    MENU("Menu", "menu"),
    VARIAN("Varian", "varian"),
    BAHAN_RESEP("Bahan & Resep", "bahan_resep")
}

@Composable
fun MenuResepHubScreen(
    pengaturanViewModel: PengaturanViewModel,
    snackbarHostState: SnackbarHostState,
    showBahanResep: Boolean,
    initialSectionKey: String,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val tabs = remember(showBahanResep) {
        if (showBahanResep) MenuResepTab.entries
        else listOf(MenuResepTab.MENU, MenuResepTab.VARIAN)
    }
    var activeTab by remember(initialSectionKey, showBahanResep) {
        mutableStateOf(
            when (initialSectionKey) {
                "varian" -> MenuResepTab.VARIAN
                "bahan_resep" -> if (showBahanResep) MenuResepTab.BAHAN_RESEP else MenuResepTab.MENU
                else -> MenuResepTab.MENU
            }
        )
    }

    LaunchedEffect(showBahanResep) {
        if (!showBahanResep && activeTab == MenuResepTab.BAHAN_RESEP) {
            activeTab = MenuResepTab.MENU
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = "Menu & Resep",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("menu_resep_back_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = colors.onSurface
                    )
                }
            }
        )

        AppSegmented(
            options = tabs,
            selected = activeTab,
            labelProvider = { it.label },
            onSelect = { activeTab = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenPadding, vertical = spacing.xs)
                .testTag("menu_resep_segmented")
        )

        val motionLevel = AppTheme.motion.level
        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                TransitionSpecs.sharedAxisContentTransform(
                    axis = SharedAxis.X,
                    forward = forward,
                    level = motionLevel
                )
            },
            modifier = Modifier.weight(1f),
            label = "menu_resep_tab_transition"
        ) { targetTab ->
            PengaturanScreen(
                viewModel = pengaturanViewModel,
                snackbarHostState = snackbarHostState,
                onOpenBackupScreen = { onNavigate(AppRoute.Backup) },
                onOpenKaryawanScreen = { onNavigate(AppRoute.Karyawan) },
                onOpenQrisScreen = { onNavigate(AppRoute.PembayaranQris) },
                onOpenSuaraQrisScreen = { onNavigate(AppRoute.SuaraQris) },
                onOpenSalinanLokalScreen = { onNavigate(AppRoute.SalinanLokal) },
                onOpenPromoScreen = { onNavigate(AppRoute.Promo) },
                onOpenPengingatScreen = { onNavigate(AppRoute.Pengingat) },
                onOpenTampilanScreen = { onNavigate(AppRoute.Tampilan) },
                initialSectionKey = targetTab.sectionKey,
                hideHeaderAndTabs = true,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
