package com.example.ui.theme

import org.json.JSONArray
import org.json.JSONObject

@androidx.compose.runtime.Immutable
data class CustomAppearancePreset(
    val slot: Int,
    val name: String,
    val styleKey: String,
    val colorModeKey: String,
    val paletteKey: String,
    val customAccentHex: String?,
    val glassOpacity: Float,
    val cornerRadiusOverrideDp: Int?,
    val borderWidthOverrideDp: Float?,
    val cardShadowEnabled: Boolean?,
    val kasirGridColumns: Int,
    val showMenuSubtitle: Boolean,
    val showStockBadge: Boolean,
    val fontScale: Float,
    val densityPresetKey: String
) {
    fun applyTo(base: AppearanceSettings): AppearanceSettings = base.copy(
        style = AppStyle.fromKey(styleKey),
        colorMode = ColorMode.fromKey(colorModeKey),
        palette = PalettePreset.fromKey(paletteKey),
        customAccentHex = customAccentHex,
        glassOpacity = glassOpacity.coerceIn(AppearanceSettings.MIN_GLASS_OPACITY, AppearanceSettings.MAX_GLASS_OPACITY),
        cornerRadiusOverrideDp = cornerRadiusOverrideDp?.coerceIn(0, 24),
        borderWidthOverrideDp = borderWidthOverrideDp?.coerceIn(0f, 2f),
        cardShadowEnabled = cardShadowEnabled,
        kasirGridColumns = kasirGridColumns.coerceIn(1, 3),
        showMenuSubtitle = showMenuSubtitle,
        showStockBadge = showStockBadge,
        fontScale = fontScale.coerceIn(AppearanceSettings.MIN_FONT_SCALE, AppearanceSettings.MAX_FONT_SCALE),
        densityPreset = DensityPreset.fromKey(densityPresetKey)
    )

    companion object {
        fun fromAppearance(slot: Int, name: String, a: AppearanceSettings): CustomAppearancePreset =
            CustomAppearancePreset(
                slot = slot.coerceIn(1, MAX_SLOTS),
                name = name.trim().ifEmpty { "Preset $slot" },
                styleKey = a.style.key,
                colorModeKey = a.colorMode.key,
                paletteKey = a.palette.key,
                customAccentHex = a.customAccentHex,
                glassOpacity = a.clampedGlassOpacity(),
                cornerRadiusOverrideDp = a.cornerRadiusOverrideDp,
                borderWidthOverrideDp = a.borderWidthOverrideDp,
                cardShadowEnabled = a.cardShadowEnabled,
                kasirGridColumns = a.kasirGridColumns.coerceIn(1, 3),
                showMenuSubtitle = a.showMenuSubtitle,
                showStockBadge = a.showStockBadge,
                fontScale = a.clampedFontScale(),
                densityPresetKey = a.densityPreset.key
            )
    }
}

const val MAX_SLOTS = 3

object AppearancePresetStore {
    const val SLOT_COUNT = MAX_SLOTS

    fun decode(json: String?): Map<Int, CustomAppearancePreset> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(json)
            val result = linkedMapOf<Int, CustomAppearancePreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val slot = obj.optInt("slot", -1)
                if (slot !in 1..SLOT_COUNT) continue
                val radius = if (obj.has("cornerRadius") && !obj.isNull("cornerRadius")) obj.getInt("cornerRadius") else null
                val border = if (obj.has("borderWidth") && !obj.isNull("borderWidth")) obj.getDouble("borderWidth").toFloat() else null
                val shadow = if (obj.has("cardShadow") && !obj.isNull("cardShadow")) obj.getBoolean("cardShadow") else null
                val hex = if (obj.has("accentHex") && !obj.isNull("accentHex")) obj.getString("accentHex").takeIf { it.isNotBlank() } else null
                result[slot] = CustomAppearancePreset(
                    slot = slot,
                    name = obj.optString("name", "Preset $slot"),
                    styleKey = obj.optString("style", AppStyle.MINIMALIS.key),
                    colorModeKey = obj.optString("colorMode", ColorMode.SISTEM.key),
                    paletteKey = obj.optString("palette", PalettePreset.TERAKOTA.key),
                    customAccentHex = hex,
                    glassOpacity = obj.optDouble("glassOpacity", AppearanceSettings.DEFAULT_GLASS_OPACITY.toDouble()).toFloat(),
                    cornerRadiusOverrideDp = radius,
                    borderWidthOverrideDp = border,
                    cardShadowEnabled = shadow,
                    kasirGridColumns = obj.optInt("kasirCols", 2),
                    showMenuSubtitle = obj.optBoolean("showSubtitle", true),
                    showStockBadge = obj.optBoolean("showStock", true),
                    fontScale = obj.optDouble("fontScale", 1.0).toFloat(),
                    densityPresetKey = obj.optString("density", DensityPreset.NORMAL.key)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun encode(presets: Map<Int, CustomAppearancePreset>): String {
        val arr = JSONArray()
        presets.values.sortedBy { it.slot }.forEach { p ->
            val obj = JSONObject()
            obj.put("slot", p.slot)
            obj.put("name", p.name)
            obj.put("style", p.styleKey)
            obj.put("colorMode", p.colorModeKey)
            obj.put("palette", p.paletteKey)
            if (p.customAccentHex != null) obj.put("accentHex", p.customAccentHex)
            obj.put("glassOpacity", p.glassOpacity.toDouble())
            if (p.cornerRadiusOverrideDp != null) obj.put("cornerRadius", p.cornerRadiusOverrideDp)
            if (p.borderWidthOverrideDp != null) obj.put("borderWidth", p.borderWidthOverrideDp.toDouble())
            if (p.cardShadowEnabled != null) obj.put("cardShadow", p.cardShadowEnabled)
            obj.put("kasirCols", p.kasirGridColumns)
            obj.put("showSubtitle", p.showMenuSubtitle)
            obj.put("showStock", p.showStockBadge)
            obj.put("fontScale", p.fontScale.toDouble())
            obj.put("density", p.densityPresetKey)
            arr.put(obj)
        }
        return arr.toString()
    }
}
