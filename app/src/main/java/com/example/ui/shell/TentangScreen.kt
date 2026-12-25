package com.example.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AppDatabase
import com.example.ui.components.AppBadge
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppListItem
import com.example.ui.components.AppTopBar
import com.example.ui.theme.AppTheme
import kotlinx.coroutines.launch

@Immutable
data class OpenSourceLicenseItem(
    val name: String,
    val author: String,
    val license: String,
    val purpose: String
)

/**
 * Offline open-source license catalog matching the libraries actually enabled in app/build.gradle.kts.
 */
object OpenSourceLicenses {
    val items: List<OpenSourceLicenseItem> = listOf(
        OpenSourceLicenseItem(
            name = "Jetpack Compose & Material 3",
            author = "Google / AndroidX",
            license = "Apache License 2.0",
            purpose = "Antarmuka pengguna, komponen Material 3, ikon & animasi"
        ),
        OpenSourceLicenseItem(
            name = "AndroidX Activity, Core KTX & Lifecycle",
            author = "Google / AndroidX",
            license = "Apache License 2.0",
            purpose = "Edge-to-edge, ViewModel, StateFlow & manajemen siklus hidup"
        ),
        OpenSourceLicenseItem(
            name = "AndroidX Navigation Compose",
            author = "Google / AndroidX",
            license = "Apache License 2.0",
            purpose = "Navigasi antar layar Jetpack Compose & manajemen back stack"
        ),
        OpenSourceLicenseItem(
            name = "AndroidX Room",
            author = "Google / AndroidX",
            license = "Apache License 2.0",
            purpose = "Basis data lokal SQLite terstruktur"
        ),
        OpenSourceLicenseItem(
            name = "AndroidX DataStore Preferences",
            author = "Google / AndroidX",
            license = "Apache License 2.0",
            purpose = "Penyimpanan pengaturan lokal aplikasi"
        ),
        OpenSourceLicenseItem(
            name = "AndroidX WorkManager",
            author = "Google / AndroidX",
            license = "Apache License 2.0",
            purpose = "Penjadwalan backup harian & pengingat"
        ),
        OpenSourceLicenseItem(
            name = "AndroidX Credentials & Google Identity",
            author = "Google",
            license = "Apache License 2.0",
            purpose = "Masuk dengan akun Google untuk backup cloud"
        ),
        OpenSourceLicenseItem(
            name = "Firebase Auth & Cloud Firestore",
            author = "Google Firebase",
            license = "Apache License 2.0",
            purpose = "Autentikasi dan sinkronisasi backup cloud opsional"
        ),
        OpenSourceLicenseItem(
            name = "Kotlinx Coroutines",
            author = "JetBrains",
            license = "Apache License 2.0",
            purpose = "Pemrosesan asinkron & aliran data reaktif"
        ),
        OpenSourceLicenseItem(
            name = "Moshi",
            author = "Square, Inc.",
            license = "Apache License 2.0",
            purpose = "Serialisasi & pembacaan berkas JSON backup"
        ),
        OpenSourceLicenseItem(
            name = "ZXing Core",
            author = "ZXing Authors",
            license = "Apache License 2.0",
            purpose = "Pembuatan kode QR untuk QRIS Statis & Dinamis"
        )
    )
}

@Composable
fun TentangScreen(
    snackbarHostState: SnackbarHostState,
    onOpenLisensi: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val appName = stringResource(R.string.app_name)
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val schemaVersion = AppDatabase.CURRENT_SCHEMA_VERSION

    fun buildVersionText(): String = buildString {
        appendLine(appName)
        appendLine("Versi: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Versi skema database: $schemaVersion")
        appendLine("Tanggal build: ${BuildConfig.BUILD_DATE}")
        appendLine("ID aplikasi: ${BuildConfig.APPLICATION_ID}")
    }

    Column(modifier = modifier.fillMaxSize()) {
        AppTopBar(
            title = "Tentang",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("tentang_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = colors.onSurface
                    )
                }
            },
            actions = {
                AppButton(
                    text = "Salin",
                    onClick = {
                        clipboard.setText(AnnotatedString(buildVersionText()))
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                "Info versi disalin",
                                duration = SnackbarDuration.Short
                            )
                        }
                    },
                    variant = AppButtonVariant.TEXT,
                    minHeight = 48.dp,
                    testTag = "tentang_copy"
                )
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = spacing.screenPadding,
                end = spacing.screenPadding,
                top = spacing.md,
                bottom = 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.lg)
        ) {
            item(key = "app_identity_card") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(AppTheme.shapes.card)
                                .background(colors.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Coffee,
                                contentDescription = null,
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                text = appName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                modifier = Modifier.semantics { heading() }
                            )
                            Text(
                                text = "Aplikasi kasir & pencatatan operasional lokal",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "build_info_card") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(
                        text = "DETAIL BUILD",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier
                            .padding(horizontal = spacing.sm)
                            .semantics { heading() }
                    )
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            InfoKeyValueRow("Versi aplikasi", BuildConfig.VERSION_NAME)
                            TentangDivider()
                            InfoKeyValueRow("Kode versi", BuildConfig.VERSION_CODE.toString())
                            TentangDivider()
                            InfoKeyValueRow("Versi skema data", schemaVersion.toString())
                            TentangDivider()
                            InfoKeyValueRow("Tanggal build", BuildConfig.BUILD_DATE)
                        }
                    }
                }
            }

            item(key = "licenses_card") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(
                        text = "HUKUM & LISENSI",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier
                            .padding(horizontal = spacing.sm)
                            .semantics { heading() }
                    )
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        AppListItem(
                            title = "Lisensi sumber terbuka",
                            subtitle = "${OpenSourceLicenses.items.size} pustaka yang digunakan (tersedia luring)",
                            leading = {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = colors.primary
                                )
                            },
                            trailing = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = "Buka Lisensi sumber terbuka",
                                    tint = colors.onSurfaceVariant
                                )
                            },
                            onClick = onOpenLisensi,
                            modifier = Modifier.testTag("tentang_lisensi_row")
                        )
                    }
                }
            }

            item(key = "bottom_space") { Spacer(Modifier.height(spacing.md)) }
        }
    }
}

@Composable
fun LisensiScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing

    Column(modifier = modifier.fillMaxSize()) {
        AppTopBar(
            title = "Lisensi sumber terbuka",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("lisensi_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = colors.onSurface
                    )
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = spacing.screenPadding,
                end = spacing.screenPadding,
                top = spacing.sm,
                bottom = 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            item(key = "lisensi_intro") {
                Text(
                    text = "Daftar pustaka sumber terbuka yang terpasang di aplikasi ini. Tersedia sepenuhnya tanpa koneksi internet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = spacing.xs, vertical = spacing.xs)
                )
            }

            items(
                items = OpenSourceLicenses.items,
                key = { it.name },
                contentType = { "license_card" }
            ) { item ->
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.md),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.size(spacing.sm))
                            AppBadge(
                                text = item.license,
                                containerColor = colors.surfaceAlt,
                                contentColor = colors.onSurfaceVariant
                            )
                        }
                        Text(
                            text = item.author,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = item.purpose,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "lisensi_footer") {
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "Teks lengkap Apache License 2.0 berlaku untuk masing-masing pustaka sesuai hak cipta pengembangnya.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = spacing.xs)
                )
            }
        }
    }
}

@Composable
private fun InfoKeyValueRow(
    label: String,
    value: String
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.md, vertical = spacing.md),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
    }
}

@Composable
private fun TentangDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppTheme.spacing.md)
            .height(AppTheme.borders.hairlineWidth)
            .background(AppTheme.colors.outlineVariant)
    )
}
