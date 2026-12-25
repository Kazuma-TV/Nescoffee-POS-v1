package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

object QrisVoiceSource {
    const val SYSTEM = "SYSTEM"
    const val PACK = "PACK"
    val ALL = setOf(SYSTEM, PACK)
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "nescaffee_settings")

data class AppSettings(
    val boothName: String = "Nescaffee",
    val cutoffHour: Int = 4,
    val qrisImagePath: String? = null,
    val qrisMode: String = QrisMode.STATIS,
    val qrisPayload: String? = null,
    val googleAccountEmail: String? = null,
    val googleAccountName: String? = null,
    val lastBackupAtMillis: Long? = null,
    val lastBackupStatus: String? = null,
    val lastBackupUid: String? = null,
    val autoBackupEnabled: Boolean = true,
    val stockEnabled: Boolean = false,
    val hppEnabled: Boolean = false,
    val lowStockCupThreshold: Int = 5,
    val stockForecastWindowDays: Int = 14,
    val stockShoppingDays: Int = 3,
    val stockShoppingBufferPct: Int = 10,
    val priceUpdateMode: String = com.example.data.local.entity.PriceUpdateMode.TANYA,
    val priceUpdateThresholdPct: Int = 5,
    val costBasis: String = com.example.data.local.entity.CostBasis.TERAKHIR,
    val kasEnabled: Boolean = false,
    val kasStartAtMillis: Long? = null,
    val payrollEnabled: Boolean = false,
    val payrollRounding: String = com.example.data.local.entity.PayrollRounding.TIDAK,
    val qrisSoundEnabled: Boolean = false,
    val qrisSoundPrefix: String = QrisSoundDefaults.DEFAULT_PREFIX,
    val qrisSoundRepeatCount: Int = 1,
    val qrisSoundPackages: Set<String> = emptySet(),
    val qrisPaymentKeywords: List<String> = QrisSoundDefaults.PAYMENT_KEYWORDS,
    val qrisIgnoreKeywords: List<String> = QrisSoundDefaults.IGNORE_KEYWORDS,
    val qrisBalanceMarkers: List<String> = QrisSoundDefaults.BALANCE_MARKERS,
    val qrisAutoConfirmEnabled: Boolean = false,
    val qrisActiveHoursEnabled: Boolean = false,
    val qrisActiveStartMinute: Int = 6 * 60,
    val qrisActiveEndMinute: Int = 22 * 60,
    val qrisReliableModeEnabled: Boolean = false,
    val qrisVoiceSource: String = QrisVoiceSource.SYSTEM,
    val qrisActiveVoicePackId: String? = null, // Local-only: packs never sync to cloud
    val qrisSystemVoiceName: String? = null,
    val qrisVoicePitch: Float = 1.0f,
    val qrisVoiceSpeed: Float = 1.0f,
    val qrisChimeEnabled: Boolean = true,
    val qrisChimeVariant: String = com.example.data.qris.QrisChimeSynthesizer.DEFAULT_VARIANT_ID,
    val qrisChimeVolume: Float = 0.85f,
    val qrisPrefixEnabled: Boolean = true,
    val qrisGapMs: Int = 60,
    val qrisVoiceGain: Float = 1.25f,
    val qrisMinVolumeEnabled: Boolean = false,
    val promoEnabled: Boolean = false,
    val reminders: com.example.data.reminder.ReminderSettings = com.example.data.reminder.ReminderSettings(),
    // Local-only snapshot metadata (never synced to cloud or JSON backup)
    val snapshotFolderUri: String? = null,
    val lastSnapshotAtMillis: Long? = null,
    val lastSnapshotStatus: String? = null,
    val lastDailySnapshotAtMillis: Long? = null,
    val appearance: com.example.ui.theme.AppearanceSettings = com.example.ui.theme.AppearanceSettings(),
    val whatNewIntroSeen: Boolean = false,
    val keepScreenOnWhenOpen: Boolean = true
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val BOOTH_NAME = stringPreferencesKey("booth_name")
        val CUTOFF_HOUR = intPreferencesKey("cutoff_hour")
        val QRIS_IMAGE_PATH = stringPreferencesKey("qris_image_path")
        val QRIS_MODE = stringPreferencesKey("qris_mode")
        val QRIS_PAYLOAD = stringPreferencesKey("qris_payload")
        val GOOGLE_EMAIL = stringPreferencesKey("google_email")
        val GOOGLE_NAME = stringPreferencesKey("google_name")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val LAST_BACKUP_STATUS = stringPreferencesKey("last_backup_status")
        val LAST_BACKUP_UID = stringPreferencesKey("last_backup_uid")
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val STOCK_ENABLED = booleanPreferencesKey("stock_enabled")
        val HPP_ENABLED = booleanPreferencesKey("hpp_enabled")
        val LOW_STOCK_CUP_THRESHOLD = intPreferencesKey("low_stock_cup_threshold")
        val STOCK_FORECAST_WINDOW_DAYS = intPreferencesKey("stock_forecast_window_days")
        val STOCK_SHOPPING_DAYS = intPreferencesKey("stock_shopping_days")
        val STOCK_SHOPPING_BUFFER_PCT = intPreferencesKey("stock_shopping_buffer_pct")
        val PRICE_UPDATE_MODE = stringPreferencesKey("price_update_mode")
        val PRICE_UPDATE_THRESHOLD_PCT = intPreferencesKey("price_update_threshold_pct")
        val COST_BASIS = stringPreferencesKey("cost_basis")
        val KAS_ENABLED = booleanPreferencesKey("kas_enabled")
        val KAS_START_AT = longPreferencesKey("kas_start_at")
        val PAYROLL_ENABLED = booleanPreferencesKey("payroll_enabled")
        val PAYROLL_ROUNDING = stringPreferencesKey("payroll_rounding")
        val QRIS_SOUND_ENABLED = booleanPreferencesKey("qris_sound_enabled")
        val QRIS_SOUND_PREFIX = stringPreferencesKey("qris_sound_prefix")
        val QRIS_SOUND_REPEAT = intPreferencesKey("qris_sound_repeat")
        val QRIS_SOUND_PACKAGES = stringPreferencesKey("qris_sound_packages")
        val QRIS_PAYMENT_KEYWORDS = stringPreferencesKey("qris_payment_keywords")
        val QRIS_IGNORE_KEYWORDS = stringPreferencesKey("qris_ignore_keywords")
        val QRIS_BALANCE_MARKERS = stringPreferencesKey("qris_balance_markers")
        val QRIS_AUTO_CONFIRM = booleanPreferencesKey("qris_auto_confirm")
        val QRIS_ACTIVE_HOURS_ENABLED = booleanPreferencesKey("qris_active_hours_enabled")
        val QRIS_ACTIVE_START_MINUTE = intPreferencesKey("qris_active_start_minute")
        val QRIS_ACTIVE_END_MINUTE = intPreferencesKey("qris_active_end_minute")
        val QRIS_RELIABLE_MODE_ENABLED = booleanPreferencesKey("qris_reliable_mode_enabled")
        val QRIS_VOICE_SOURCE = stringPreferencesKey("qris_voice_source")
        val QRIS_ACTIVE_VOICE_PACK_ID = stringPreferencesKey("qris_active_voice_pack_id")
        val QRIS_SYSTEM_VOICE_NAME = stringPreferencesKey("qris_system_voice_name")
        val QRIS_VOICE_PITCH = floatPreferencesKey("qris_voice_pitch")
        val QRIS_VOICE_SPEED = floatPreferencesKey("qris_voice_speed")
        val QRIS_CHIME_ENABLED = booleanPreferencesKey("qris_chime_enabled")
        val QRIS_CHIME_VARIANT = stringPreferencesKey("qris_chime_variant")
        val QRIS_CHIME_VOLUME = floatPreferencesKey("qris_chime_volume")
        val QRIS_PREFIX_ENABLED = booleanPreferencesKey("qris_prefix_enabled")
        val QRIS_GAP_MS = intPreferencesKey("qris_gap_ms")
        val QRIS_VOICE_GAIN = floatPreferencesKey("qris_voice_gain")
        val QRIS_MIN_VOLUME_ENABLED = booleanPreferencesKey("qris_min_volume_enabled")
        val PROMO_ENABLED = booleanPreferencesKey("promo_enabled")
        val REMINDERS_ENCODED = stringPreferencesKey("reminders_encoded")
        val SNAPSHOT_FOLDER_URI = stringPreferencesKey("snapshot_folder_uri")
        val LAST_SNAPSHOT_AT = longPreferencesKey("last_snapshot_at")
        val LAST_SNAPSHOT_STATUS = stringPreferencesKey("last_snapshot_status")
        val LAST_DAILY_SNAPSHOT_AT = longPreferencesKey("last_daily_snapshot_at")
        val APPEARANCE_STYLE = stringPreferencesKey("appearance_style")
        val APPEARANCE_COLOR_MODE = stringPreferencesKey("appearance_color_mode")
        val APPEARANCE_SCHEDULE_START = intPreferencesKey("appearance_schedule_start")
        val APPEARANCE_SCHEDULE_END = intPreferencesKey("appearance_schedule_end")
        val APPEARANCE_PALETTE = stringPreferencesKey("appearance_palette")
        val APPEARANCE_CUSTOM_HUE = floatPreferencesKey("appearance_custom_hue")
        val APPEARANCE_CUSTOM_SAT = floatPreferencesKey("appearance_custom_sat")
        val APPEARANCE_DYNAMIC_COLOR = booleanPreferencesKey("appearance_dynamic_color")
        val APPEARANCE_GLASS_OPACITY = floatPreferencesKey("appearance_glass_opacity")
        val APPEARANCE_EFFECTS = stringPreferencesKey("appearance_effects")
        val APPEARANCE_CONTRAST = stringPreferencesKey("appearance_contrast")
        val APPEARANCE_MOTION = stringPreferencesKey("appearance_motion")
        val APPEARANCE_HAPTICS = booleanPreferencesKey("appearance_haptics")
        val APPEARANCE_JANK_HINT_DISMISSED = booleanPreferencesKey("appearance_jank_hint_dismissed")
        val APPEARANCE_SHOW_SETTINGS_TAIL = booleanPreferencesKey("appearance_show_settings_tail")
        val APPEARANCE_SWIPE_BETWEEN_TABS = booleanPreferencesKey("appearance_swipe_between_tabs")
        val APPEARANCE_CUSTOM_ACCENT_HEX = stringPreferencesKey("appearance_custom_accent_hex")
        val APPEARANCE_CORNER_RADIUS = intPreferencesKey("appearance_corner_radius")
        val APPEARANCE_BORDER_WIDTH = floatPreferencesKey("appearance_border_width")
        val APPEARANCE_CARD_SHADOW = booleanPreferencesKey("appearance_card_shadow")
        val APPEARANCE_KASIR_COLUMNS = intPreferencesKey("appearance_kasir_columns")
        val APPEARANCE_SHOW_MENU_SUBTITLE = booleanPreferencesKey("appearance_show_menu_subtitle")
        val APPEARANCE_SHOW_STOCK_BADGE = booleanPreferencesKey("appearance_show_stock_badge")
        val APPEARANCE_FONT_SCALE = floatPreferencesKey("appearance_font_scale")
        val APPEARANCE_DENSITY_PRESET = stringPreferencesKey("appearance_density_preset")
        val APPEARANCE_CUSTOM_PRESETS_JSON = stringPreferencesKey("appearance_custom_presets_json")
        val WHAT_NEW_INTRO_SEEN = booleanPreferencesKey("what_new_intro_seen")
        val KEEP_SCREEN_ON_WHEN_OPEN = booleanPreferencesKey("keep_screen_on_when_open")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            boothName = prefs[Keys.BOOTH_NAME]?.takeIf { it.isNotBlank() } ?: "Nescaffee",
            cutoffHour = (prefs[Keys.CUTOFF_HOUR] ?: 4).coerceIn(0, 23),
            qrisImagePath = prefs[Keys.QRIS_IMAGE_PATH]?.takeIf { it.isNotBlank() },
            qrisMode = prefs[Keys.QRIS_MODE]?.takeIf { it in QrisMode.ALL } ?: QrisMode.STATIS,
            qrisPayload = prefs[Keys.QRIS_PAYLOAD]?.takeIf { it.isNotBlank() },
            googleAccountEmail = prefs[Keys.GOOGLE_EMAIL]?.takeIf { it.isNotBlank() },
            googleAccountName = prefs[Keys.GOOGLE_NAME]?.takeIf { it.isNotBlank() },
            lastBackupAtMillis = prefs[Keys.LAST_BACKUP_AT],
            lastBackupStatus = prefs[Keys.LAST_BACKUP_STATUS],
            lastBackupUid = prefs[Keys.LAST_BACKUP_UID]?.takeIf { it.isNotBlank() },
            autoBackupEnabled = prefs[Keys.AUTO_BACKUP_ENABLED] ?: true,
            stockEnabled = prefs[Keys.STOCK_ENABLED] ?: false,
            hppEnabled = prefs[Keys.HPP_ENABLED] ?: false,
            lowStockCupThreshold = (prefs[Keys.LOW_STOCK_CUP_THRESHOLD] ?: 5).coerceIn(1, 50),
            stockForecastWindowDays = (prefs[Keys.STOCK_FORECAST_WINDOW_DAYS] ?: 14)
                .let { if (it == 7 || it == 14 || it == 30) it else 14 },
            stockShoppingDays = (prefs[Keys.STOCK_SHOPPING_DAYS] ?: 3).coerceIn(1, 30),
            stockShoppingBufferPct = (prefs[Keys.STOCK_SHOPPING_BUFFER_PCT] ?: 10).coerceIn(0, 100),
            priceUpdateMode = prefs[Keys.PRICE_UPDATE_MODE]?.takeIf {
                it in com.example.data.local.entity.PriceUpdateMode.ALL
            } ?: com.example.data.local.entity.PriceUpdateMode.TANYA,
            priceUpdateThresholdPct = (prefs[Keys.PRICE_UPDATE_THRESHOLD_PCT] ?: 5).coerceIn(0, 100),
            costBasis = prefs[Keys.COST_BASIS]?.takeIf {
                it in com.example.data.local.entity.CostBasis.ALL
            } ?: com.example.data.local.entity.CostBasis.TERAKHIR,
            kasEnabled = prefs[Keys.KAS_ENABLED] ?: false,
            kasStartAtMillis = prefs[Keys.KAS_START_AT],
            payrollEnabled = prefs[Keys.PAYROLL_ENABLED] ?: false,
            payrollRounding = prefs[Keys.PAYROLL_ROUNDING]?.takeIf {
                it in com.example.data.local.entity.PayrollRounding.ALL
            } ?: com.example.data.local.entity.PayrollRounding.TIDAK,
            qrisSoundEnabled = prefs[Keys.QRIS_SOUND_ENABLED] ?: false,
            qrisSoundPrefix = prefs[Keys.QRIS_SOUND_PREFIX]?.takeIf { it.isNotBlank() }
                ?: QrisSoundDefaults.DEFAULT_PREFIX,
            qrisSoundRepeatCount = (prefs[Keys.QRIS_SOUND_REPEAT] ?: 1).coerceIn(1, 3),
            qrisSoundPackages = prefs[Keys.QRIS_SOUND_PACKAGES]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                ?: emptySet(),
            qrisPaymentKeywords = prefs[Keys.QRIS_PAYMENT_KEYWORDS]
                ?.let { QrisNotificationParser.parseCsvKeywords(it) }
                ?.takeIf { it.isNotEmpty() }
                ?: QrisSoundDefaults.PAYMENT_KEYWORDS,
            qrisIgnoreKeywords = prefs[Keys.QRIS_IGNORE_KEYWORDS]
                ?.let { QrisNotificationParser.parseCsvKeywords(it) }
                ?: QrisSoundDefaults.IGNORE_KEYWORDS,
            qrisBalanceMarkers = prefs[Keys.QRIS_BALANCE_MARKERS]
                ?.let { QrisNotificationParser.parseCsvKeywords(it) }
                ?: QrisSoundDefaults.BALANCE_MARKERS,
            qrisAutoConfirmEnabled = prefs[Keys.QRIS_AUTO_CONFIRM] ?: false,
            qrisActiveHoursEnabled = prefs[Keys.QRIS_ACTIVE_HOURS_ENABLED] ?: false,
            qrisActiveStartMinute = (prefs[Keys.QRIS_ACTIVE_START_MINUTE] ?: (6 * 60)).coerceIn(0, 1439),
            qrisActiveEndMinute = (prefs[Keys.QRIS_ACTIVE_END_MINUTE] ?: (22 * 60)).coerceIn(0, 1439),
            qrisReliableModeEnabled = prefs[Keys.QRIS_RELIABLE_MODE_ENABLED] ?: false,
            qrisVoiceSource = prefs[Keys.QRIS_VOICE_SOURCE]?.takeIf { it in QrisVoiceSource.ALL }
                ?: QrisVoiceSource.SYSTEM,
            qrisActiveVoicePackId = prefs[Keys.QRIS_ACTIVE_VOICE_PACK_ID]?.takeIf { it.isNotBlank() },
            qrisSystemVoiceName = prefs[Keys.QRIS_SYSTEM_VOICE_NAME]?.takeIf { it.isNotBlank() },
            qrisVoicePitch = (prefs[Keys.QRIS_VOICE_PITCH] ?: 1.0f).coerceIn(0.7f, 1.4f),
            qrisVoiceSpeed = (prefs[Keys.QRIS_VOICE_SPEED] ?: 1.0f).coerceIn(0.7f, 1.3f),
            qrisChimeEnabled = prefs[Keys.QRIS_CHIME_ENABLED] ?: true,
            qrisChimeVariant = com.example.data.qris.QrisChimeSynthesizer.normalizeVariantId(prefs[Keys.QRIS_CHIME_VARIANT]),
            qrisChimeVolume = com.example.data.qris.QrisChimeSynthesizer.clampVolume(prefs[Keys.QRIS_CHIME_VOLUME] ?: 0.85f),
            qrisPrefixEnabled = prefs[Keys.QRIS_PREFIX_ENABLED] ?: true,
            qrisGapMs = (prefs[Keys.QRIS_GAP_MS] ?: 60).coerceIn(0, 200),
            qrisVoiceGain = (prefs[Keys.QRIS_VOICE_GAIN] ?: 1.25f).coerceIn(1.0f, 2.0f),
            qrisMinVolumeEnabled = prefs[Keys.QRIS_MIN_VOLUME_ENABLED] ?: false,
            promoEnabled = prefs[Keys.PROMO_ENABLED] ?: false,
            reminders = com.example.data.reminder.ReminderSettings.decode(prefs[Keys.REMINDERS_ENCODED]),
            snapshotFolderUri = prefs[Keys.SNAPSHOT_FOLDER_URI]?.takeIf { it.isNotBlank() },
            lastSnapshotAtMillis = prefs[Keys.LAST_SNAPSHOT_AT],
            lastSnapshotStatus = prefs[Keys.LAST_SNAPSHOT_STATUS],
            lastDailySnapshotAtMillis = prefs[Keys.LAST_DAILY_SNAPSHOT_AT],
            appearance = com.example.ui.theme.AppearanceSettings(
                style = com.example.ui.theme.AppStyle.fromKey(prefs[Keys.APPEARANCE_STYLE]),
                colorMode = com.example.ui.theme.ColorMode.fromKey(prefs[Keys.APPEARANCE_COLOR_MODE]),
                scheduleStartMinute = (prefs[Keys.APPEARANCE_SCHEDULE_START]
                    ?: com.example.ui.theme.AppearanceSettings.DEFAULT_SCHEDULE_START_MINUTE).coerceIn(0, 1439),
                scheduleEndMinute = (prefs[Keys.APPEARANCE_SCHEDULE_END]
                    ?: com.example.ui.theme.AppearanceSettings.DEFAULT_SCHEDULE_END_MINUTE).coerceIn(0, 1439),
                palette = com.example.ui.theme.PalettePreset.fromKey(prefs[Keys.APPEARANCE_PALETTE]),
                customHue = (prefs[Keys.APPEARANCE_CUSTOM_HUE] ?: 19f).coerceIn(0f, 360f),
                customSaturation = (prefs[Keys.APPEARANCE_CUSTOM_SAT] ?: 0.76f)
                    .coerceIn(
                        com.example.ui.theme.AppearanceSettings.MIN_CUSTOM_SATURATION,
                        com.example.ui.theme.AppearanceSettings.MAX_CUSTOM_SATURATION
                    ),
                dynamicColor = prefs[Keys.APPEARANCE_DYNAMIC_COLOR] ?: false,
                glassOpacity = (prefs[Keys.APPEARANCE_GLASS_OPACITY]
                    ?: com.example.ui.theme.AppearanceSettings.DEFAULT_GLASS_OPACITY)
                    .coerceIn(
                        com.example.ui.theme.AppearanceSettings.MIN_GLASS_OPACITY,
                        com.example.ui.theme.AppearanceSettings.MAX_GLASS_OPACITY
                    ),
                effects = com.example.ui.theme.EffectLevel.fromKey(prefs[Keys.APPEARANCE_EFFECTS]),
                contrast = com.example.ui.theme.ContrastMode.fromKey(prefs[Keys.APPEARANCE_CONTRAST]),
                motion = com.example.ui.theme.MotionMode.fromKey(prefs[Keys.APPEARANCE_MOTION]),
                hapticsEnabled = prefs[Keys.APPEARANCE_HAPTICS] ?: true,
                jankHintDismissed = prefs[Keys.APPEARANCE_JANK_HINT_DISMISSED] ?: false,
                showSettingsTail = prefs[Keys.APPEARANCE_SHOW_SETTINGS_TAIL] ?: true,
                swipeBetweenTabs = prefs[Keys.APPEARANCE_SWIPE_BETWEEN_TABS] ?: false,
                customAccentHex = prefs[Keys.APPEARANCE_CUSTOM_ACCENT_HEX]?.takeIf { it.isNotBlank() },
                cornerRadiusOverrideDp = prefs[Keys.APPEARANCE_CORNER_RADIUS]?.coerceIn(0, 24),
                borderWidthOverrideDp = prefs[Keys.APPEARANCE_BORDER_WIDTH]?.coerceIn(0f, 2f),
                cardShadowEnabled = prefs[Keys.APPEARANCE_CARD_SHADOW],
                kasirGridColumns = (prefs[Keys.APPEARANCE_KASIR_COLUMNS] ?: 2).coerceIn(1, 3),
                showMenuSubtitle = prefs[Keys.APPEARANCE_SHOW_MENU_SUBTITLE] ?: true,
                showStockBadge = prefs[Keys.APPEARANCE_SHOW_STOCK_BADGE] ?: true,
                fontScale = (prefs[Keys.APPEARANCE_FONT_SCALE] ?: 1.0f).coerceIn(
                    com.example.ui.theme.AppearanceSettings.MIN_FONT_SCALE,
                    com.example.ui.theme.AppearanceSettings.MAX_FONT_SCALE
                ),
                densityPreset = com.example.ui.theme.DensityPreset.fromKey(prefs[Keys.APPEARANCE_DENSITY_PRESET]),
                customPresetsJson = prefs[Keys.APPEARANCE_CUSTOM_PRESETS_JSON].orEmpty()
            ),
            whatNewIntroSeen = prefs[Keys.WHAT_NEW_INTRO_SEEN] ?: false,
            keepScreenOnWhenOpen = prefs[Keys.KEEP_SCREEN_ON_WHEN_OPEN] ?: true
        )
    }

    suspend fun getSnapshot(): AppSettings = settingsFlow.first()

    suspend fun setBoothName(name: String) {
        val cleaned = name.trim().ifEmpty { "Nescaffee" }
        context.dataStore.edit { it[Keys.BOOTH_NAME] = cleaned }
    }

    suspend fun setCutoffHour(hour: Int) {
        context.dataStore.edit { it[Keys.CUTOFF_HOUR] = hour.coerceIn(0, 23) }
    }

    suspend fun setQrisImagePath(path: String?) {
        context.dataStore.edit {
            if (path.isNullOrBlank()) {
                it.remove(Keys.QRIS_IMAGE_PATH)
            } else {
                it[Keys.QRIS_IMAGE_PATH] = path
            }
        }
    }

    suspend fun setQrisMode(mode: String) {
        val safe = if (mode in QrisMode.ALL) mode else QrisMode.STATIS
        context.dataStore.edit { it[Keys.QRIS_MODE] = safe }
    }

    suspend fun setQrisPayload(payload: String?) {
        context.dataStore.edit {
            val cleaned = payload?.trim()
            if (cleaned.isNullOrEmpty()) {
                it.remove(Keys.QRIS_PAYLOAD)
            } else {
                it[Keys.QRIS_PAYLOAD] = cleaned
            }
        }
    }

    suspend fun setGoogleAccount(email: String?, name: String?) {
        context.dataStore.edit {
            if (email.isNullOrBlank()) {
                it.remove(Keys.GOOGLE_EMAIL)
                it.remove(Keys.GOOGLE_NAME)
            } else {
                it[Keys.GOOGLE_EMAIL] = email
                if (!name.isNullOrBlank()) it[Keys.GOOGLE_NAME] = name else it.remove(Keys.GOOGLE_NAME)
            }
        }
    }

    suspend fun setLastBackup(timestampMillis: Long, status: String) {
        context.dataStore.edit {
            it[Keys.LAST_BACKUP_AT] = timestampMillis
            it[Keys.LAST_BACKUP_STATUS] = status
        }
    }

    suspend fun setLastBackupStatus(status: String) {
        context.dataStore.edit {
            it[Keys.LAST_BACKUP_STATUS] = status
        }
    }

    suspend fun setLastBackupUid(uid: String?) {
        context.dataStore.edit {
            if (uid.isNullOrBlank()) {
                it.remove(Keys.LAST_BACKUP_UID)
            } else {
                it[Keys.LAST_BACKUP_UID] = uid
            }
        }
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.AUTO_BACKUP_ENABLED] = enabled
        }
    }

    suspend fun setStockEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.STOCK_ENABLED] = enabled
        }
    }

    suspend fun setHppEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.HPP_ENABLED] = enabled
        }
    }

    suspend fun setLowStockCupThreshold(threshold: Int) {
        context.dataStore.edit {
            it[Keys.LOW_STOCK_CUP_THRESHOLD] = threshold.coerceIn(1, 50)
        }
    }

    suspend fun setStockForecastWindowDays(days: Int) {
        val safe = if (days == 7 || days == 14 || days == 30) days else 14
        context.dataStore.edit {
            it[Keys.STOCK_FORECAST_WINDOW_DAYS] = safe
        }
    }

    suspend fun setStockShoppingDays(days: Int) {
        context.dataStore.edit {
            it[Keys.STOCK_SHOPPING_DAYS] = days.coerceIn(1, 30)
        }
    }

    suspend fun setStockShoppingBufferPct(pct: Int) {
        context.dataStore.edit {
            it[Keys.STOCK_SHOPPING_BUFFER_PCT] = pct.coerceIn(0, 100)
        }
    }

    suspend fun setPriceUpdateMode(mode: String) {
        val safe = if (mode in com.example.data.local.entity.PriceUpdateMode.ALL) {
            mode
        } else {
            com.example.data.local.entity.PriceUpdateMode.TANYA
        }
        context.dataStore.edit {
            it[Keys.PRICE_UPDATE_MODE] = safe
        }
    }

    suspend fun setPriceUpdateThresholdPct(pct: Int) {
        context.dataStore.edit {
            it[Keys.PRICE_UPDATE_THRESHOLD_PCT] = pct.coerceIn(0, 100)
        }
    }

    suspend fun setCostBasis(basis: String) {
        val safe = if (basis in com.example.data.local.entity.CostBasis.ALL) {
            basis
        } else {
            com.example.data.local.entity.CostBasis.TERAKHIR
        }
        context.dataStore.edit {
            it[Keys.COST_BASIS] = safe
        }
    }

    suspend fun setKasEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.KAS_ENABLED] = enabled
        }
    }

    suspend fun setKasStartAtMillis(millis: Long?) {
        context.dataStore.edit {
            if (millis == null) {
                it.remove(Keys.KAS_START_AT)
            } else {
                it[Keys.KAS_START_AT] = millis
            }
        }
    }

    suspend fun setPayrollEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.PAYROLL_ENABLED] = enabled
        }
    }

    suspend fun setPayrollRounding(rounding: String) {
        val safe = if (rounding in com.example.data.local.entity.PayrollRounding.ALL) {
            rounding
        } else {
            com.example.data.local.entity.PayrollRounding.TIDAK
        }
        context.dataStore.edit {
            it[Keys.PAYROLL_ROUNDING] = safe
        }
    }

    suspend fun setQrisSoundEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.QRIS_SOUND_ENABLED] = enabled }
    }

    suspend fun setQrisSoundPrefix(prefix: String) {
        val cleaned = prefix.trim().ifEmpty { QrisSoundDefaults.DEFAULT_PREFIX }
        context.dataStore.edit { it[Keys.QRIS_SOUND_PREFIX] = cleaned }
    }

    suspend fun setQrisSoundRepeatCount(count: Int) {
        context.dataStore.edit { it[Keys.QRIS_SOUND_REPEAT] = count.coerceIn(1, 3) }
    }

    suspend fun setQrisSoundPackages(packages: Set<String>) {
        val cleaned = packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")
        context.dataStore.edit {
            if (cleaned.isEmpty()) it.remove(Keys.QRIS_SOUND_PACKAGES)
            else it[Keys.QRIS_SOUND_PACKAGES] = cleaned
        }
    }

    suspend fun setQrisPaymentKeywords(keywords: List<String>) {
        val cleaned = keywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        context.dataStore.edit {
            it[Keys.QRIS_PAYMENT_KEYWORDS] = cleaned.joinToString(",")
        }
    }

    suspend fun setQrisIgnoreKeywords(keywords: List<String>) {
        val cleaned = keywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        context.dataStore.edit {
            it[Keys.QRIS_IGNORE_KEYWORDS] = cleaned.joinToString(",")
        }
    }

    suspend fun setQrisBalanceMarkers(markers: List<String>) {
        val cleaned = markers.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        context.dataStore.edit {
            it[Keys.QRIS_BALANCE_MARKERS] = cleaned.joinToString(",")
        }
    }

    suspend fun setQrisAutoConfirmEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.QRIS_AUTO_CONFIRM] = enabled }
    }

    suspend fun setQrisActiveHours(enabled: Boolean, startMinute: Int, endMinute: Int) {
        context.dataStore.edit {
            it[Keys.QRIS_ACTIVE_HOURS_ENABLED] = enabled
            it[Keys.QRIS_ACTIVE_START_MINUTE] = startMinute.coerceIn(0, 1439)
            it[Keys.QRIS_ACTIVE_END_MINUTE] = endMinute.coerceIn(0, 1439)
        }
    }

    suspend fun setQrisReliableModeEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.QRIS_RELIABLE_MODE_ENABLED] = enabled }
    }

    suspend fun setQrisVoiceSource(source: String) {
        val safe = if (source in QrisVoiceSource.ALL) source else QrisVoiceSource.SYSTEM
        context.dataStore.edit { it[Keys.QRIS_VOICE_SOURCE] = safe }
    }

    suspend fun setQrisActiveVoicePackId(packId: String?) {
        context.dataStore.edit {
            val clean = packId?.trim()
            if (clean.isNullOrEmpty()) it.remove(Keys.QRIS_ACTIVE_VOICE_PACK_ID)
            else it[Keys.QRIS_ACTIVE_VOICE_PACK_ID] = clean
        }
    }

    suspend fun setQrisSystemVoiceName(voiceName: String?) {
        context.dataStore.edit {
            val clean = voiceName?.trim()
            if (clean.isNullOrEmpty()) it.remove(Keys.QRIS_SYSTEM_VOICE_NAME)
            else it[Keys.QRIS_SYSTEM_VOICE_NAME] = clean
        }
    }

    suspend fun setQrisVoicePitch(pitch: Float) {
        context.dataStore.edit { it[Keys.QRIS_VOICE_PITCH] = pitch.coerceIn(0.7f, 1.4f) }
    }

    suspend fun setQrisVoiceSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.QRIS_VOICE_SPEED] = speed.coerceIn(0.7f, 1.3f) }
    }

    suspend fun setQrisChimeEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.QRIS_CHIME_ENABLED] = enabled }
    }

    suspend fun setQrisChimeVariant(variantId: String) {
        val safe = com.example.data.qris.QrisChimeSynthesizer.normalizeVariantId(variantId)
        context.dataStore.edit { it[Keys.QRIS_CHIME_VARIANT] = safe }
    }

    suspend fun setQrisChimeVolume(volume: Float) {
        val safe = com.example.data.qris.QrisChimeSynthesizer.clampVolume(volume)
        context.dataStore.edit { it[Keys.QRIS_CHIME_VOLUME] = safe }
    }

    suspend fun setQrisPrefixEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.QRIS_PREFIX_ENABLED] = enabled }
    }

    suspend fun setQrisGapMs(gapMs: Int) {
        context.dataStore.edit { it[Keys.QRIS_GAP_MS] = gapMs.coerceIn(0, 200) }
    }

    suspend fun setQrisVoiceGain(gain: Float) {
        context.dataStore.edit { it[Keys.QRIS_VOICE_GAIN] = gain.coerceIn(1.0f, 2.0f) }
    }

    suspend fun setQrisMinVolumeEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.QRIS_MIN_VOLUME_ENABLED] = enabled }
    }

    suspend fun setPromoEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PROMO_ENABLED] = enabled }
    }

    suspend fun setReminderSettings(reminders: com.example.data.reminder.ReminderSettings) {
        context.dataStore.edit { it[Keys.REMINDERS_ENCODED] = reminders.encode() }
    }

    suspend fun setReminderConfig(
        type: com.example.data.reminder.ReminderType,
        config: com.example.data.reminder.ReminderConfig
    ) {
        context.dataStore.edit { prefs ->
            val current = com.example.data.reminder.ReminderSettings.decode(prefs[Keys.REMINDERS_ENCODED])
            prefs[Keys.REMINDERS_ENCODED] = current.withConfig(type, config).encode()
        }
    }

    suspend fun setSnapshotFolderUri(uri: String?) {
        context.dataStore.edit {
            if (uri.isNullOrBlank()) it.remove(Keys.SNAPSHOT_FOLDER_URI)
            else it[Keys.SNAPSHOT_FOLDER_URI] = uri
        }
    }

    suspend fun setLastSnapshot(timestampMillis: Long, status: String, isDaily: Boolean = false) {
        context.dataStore.edit {
            it[Keys.LAST_SNAPSHOT_AT] = timestampMillis
            it[Keys.LAST_SNAPSHOT_STATUS] = status
            if (isDaily) {
                it[Keys.LAST_DAILY_SNAPSHOT_AT] = timestampMillis
            }
        }
    }

    suspend fun setLastSnapshotStatus(status: String) {
        context.dataStore.edit {
            it[Keys.LAST_SNAPSHOT_STATUS] = status
        }
    }

    suspend fun setAppearance(appearance: com.example.ui.theme.AppearanceSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_STYLE] = appearance.style.key
            prefs[Keys.APPEARANCE_COLOR_MODE] = appearance.colorMode.key
            prefs[Keys.APPEARANCE_SCHEDULE_START] = appearance.scheduleStartMinute.coerceIn(0, 1439)
            prefs[Keys.APPEARANCE_SCHEDULE_END] = appearance.scheduleEndMinute.coerceIn(0, 1439)
            prefs[Keys.APPEARANCE_PALETTE] = appearance.palette.key
            prefs[Keys.APPEARANCE_CUSTOM_HUE] = appearance.customHue.coerceIn(0f, 360f)
            prefs[Keys.APPEARANCE_CUSTOM_SAT] = appearance.customSaturation.coerceIn(
                com.example.ui.theme.AppearanceSettings.MIN_CUSTOM_SATURATION,
                com.example.ui.theme.AppearanceSettings.MAX_CUSTOM_SATURATION
            )
            prefs[Keys.APPEARANCE_DYNAMIC_COLOR] = appearance.dynamicColor
            prefs[Keys.APPEARANCE_GLASS_OPACITY] = appearance.clampedGlassOpacity()
            val eff = appearance.effects
            if (eff == null) prefs.remove(Keys.APPEARANCE_EFFECTS) else prefs[Keys.APPEARANCE_EFFECTS] = eff.key
            prefs[Keys.APPEARANCE_CONTRAST] = appearance.contrast.key
            prefs[Keys.APPEARANCE_MOTION] = appearance.motion.key
            prefs[Keys.APPEARANCE_HAPTICS] = appearance.hapticsEnabled
            prefs[Keys.APPEARANCE_JANK_HINT_DISMISSED] = appearance.jankHintDismissed
            prefs[Keys.APPEARANCE_SHOW_SETTINGS_TAIL] = appearance.showSettingsTail
            prefs[Keys.APPEARANCE_SWIPE_BETWEEN_TABS] = appearance.swipeBetweenTabs
            val hex = appearance.customAccentHex
            if (hex.isNullOrBlank()) prefs.remove(Keys.APPEARANCE_CUSTOM_ACCENT_HEX) else prefs[Keys.APPEARANCE_CUSTOM_ACCENT_HEX] = hex
            val rad = appearance.cornerRadiusOverrideDp
            if (rad == null) prefs.remove(Keys.APPEARANCE_CORNER_RADIUS) else prefs[Keys.APPEARANCE_CORNER_RADIUS] = rad.coerceIn(0, 24)
            val bw = appearance.borderWidthOverrideDp
            if (bw == null) prefs.remove(Keys.APPEARANCE_BORDER_WIDTH) else prefs[Keys.APPEARANCE_BORDER_WIDTH] = bw.coerceIn(0f, 2f)
            val sh = appearance.cardShadowEnabled
            if (sh == null) prefs.remove(Keys.APPEARANCE_CARD_SHADOW) else prefs[Keys.APPEARANCE_CARD_SHADOW] = sh
            prefs[Keys.APPEARANCE_KASIR_COLUMNS] = appearance.clampedKasirColumns()
            prefs[Keys.APPEARANCE_SHOW_MENU_SUBTITLE] = appearance.showMenuSubtitle
            prefs[Keys.APPEARANCE_SHOW_STOCK_BADGE] = appearance.showStockBadge
            prefs[Keys.APPEARANCE_FONT_SCALE] = appearance.clampedFontScale()
            prefs[Keys.APPEARANCE_DENSITY_PRESET] = appearance.densityPreset.key
            prefs[Keys.APPEARANCE_CUSTOM_PRESETS_JSON] = appearance.customPresetsJson
        }
    }

    suspend fun setJankHintDismissed(dismissed: Boolean) {
        context.dataStore.edit { it[Keys.APPEARANCE_JANK_HINT_DISMISSED] = dismissed }
    }

    suspend fun setWhatNewIntroSeen(seen: Boolean) {
        context.dataStore.edit { it[Keys.WHAT_NEW_INTRO_SEEN] = seen }
    }

    suspend fun setKeepScreenOnWhenOpen(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON_WHEN_OPEN] = enabled }
    }

    suspend fun resetAppearanceToDefault() {
        setAppearance(com.example.ui.theme.AppearanceSettings())
    }

    suspend fun resetAppearanceToClassic() {
        setAppearance(com.example.ui.theme.AppearanceSettings(style = com.example.ui.theme.AppStyle.KLASIK))
    }

    /**
     * Exports all DataStore preferences to a typed JSON bundle for local snapshots.
     * Excludes local-only snapshot keys (folder URI / last snapshot timestamps).
     */
    suspend fun exportPreferencesToJson(): String {
        val prefs = context.dataStore.data.first()
        val entries = mutableListOf<com.example.data.snapshot.SnapshotSettingsEntry>()
        prefs.asMap().forEach { (key, value) ->
            if (key.name in com.example.data.snapshot.SnapshotHelpers.LOCAL_ONLY_PREF_KEYS) return@forEach
            val typed = when (value) {
                is String -> com.example.data.snapshot.SnapshotSettingsEntry(
                    key.name, com.example.data.snapshot.SnapshotHelpers.PREF_TYPE_STRING, value
                )
                is Int -> com.example.data.snapshot.SnapshotSettingsEntry(
                    key.name, com.example.data.snapshot.SnapshotHelpers.PREF_TYPE_INT, value.toString()
                )
                is Long -> com.example.data.snapshot.SnapshotSettingsEntry(
                    key.name, com.example.data.snapshot.SnapshotHelpers.PREF_TYPE_LONG, value.toString()
                )
                is Float -> com.example.data.snapshot.SnapshotSettingsEntry(
                    key.name, com.example.data.snapshot.SnapshotHelpers.PREF_TYPE_FLOAT, value.toString()
                )
                is Boolean -> com.example.data.snapshot.SnapshotSettingsEntry(
                    key.name, com.example.data.snapshot.SnapshotHelpers.PREF_TYPE_BOOLEAN, value.toString()
                )
                else -> null
            }
            if (typed != null) entries.add(typed)
        }
        return com.example.data.snapshot.SnapshotHelpers.settingsBundleToJson(
            com.example.data.snapshot.SnapshotSettingsBundle(entries.sortedBy { it.key })
        )
    }

    /**
     * Restores DataStore preferences from a snapshot JSON bundle.
     * Preserves local-only snapshot metadata (such as the chosen SAF folder URI).
     */
    suspend fun restorePreferencesFromJson(json: String) {
        val bundle = com.example.data.snapshot.SnapshotHelpers.settingsBundleFromJson(json) ?: return
        context.dataStore.edit { prefs ->
            val keysToRemove = prefs.asMap().keys.filter {
                it.name !in com.example.data.snapshot.SnapshotHelpers.LOCAL_ONLY_PREF_KEYS
            }
            keysToRemove.forEach { prefs.remove(it) }
            bundle.entries.forEach { entry ->
                if (entry.key in com.example.data.snapshot.SnapshotHelpers.LOCAL_ONLY_PREF_KEYS) return@forEach
                when (entry.type) {
                    com.example.data.snapshot.SnapshotHelpers.PREF_TYPE_STRING ->
                        prefs[stringPreferencesKey(entry.key)] = entry.value
                    com.example.data.snapshot.SnapshotHelpers.PREF_TYPE_INT ->
                        entry.value.toIntOrNull()?.let { prefs[intPreferencesKey(entry.key)] = it }
                    com.example.data.snapshot.SnapshotHelpers.PREF_TYPE_LONG ->
                        entry.value.toLongOrNull()?.let { prefs[longPreferencesKey(entry.key)] = it }
                    com.example.data.snapshot.SnapshotHelpers.PREF_TYPE_FLOAT ->
                        entry.value.toFloatOrNull()?.let { prefs[floatPreferencesKey(entry.key)] = it }
                    com.example.data.snapshot.SnapshotHelpers.PREF_TYPE_BOOLEAN ->
                        entry.value.toBooleanStrictOrNull()?.let { prefs[booleanPreferencesKey(entry.key)] = it }
                }
            }
        }
    }
}
