package com.creuzerm.ezsignprintdriver.data

import android.content.Context
import com.creuzerm.ezsignprintdriver.protocol.CompressionMode
import org.json.JSONArray
import org.json.JSONObject

data class BadgeCalibration(
    val uidHex: String,
    val label: String,
    val flipHOverride: Boolean? = null,
    val flipVOverride: Boolean? = null,
    val extraRotate90: Int = 0,
    val compressionMode: CompressionMode = CompressionMode.LITERAL_ONLY,
    val lastModelName: String = "",
    val lastWidth: Int = 0,
    val lastHeight: Int = 0,
    val lastBpp: Int = 2
)

class CalibrationStore(context: Context) {
    private val prefs = context.getSharedPreferences("ezsign_calibrations", Context.MODE_PRIVATE)

    fun loadAll(): List<BadgeCalibration> {
        val raw = prefs.getString("badges_json", null) ?: return emptyList()
        return fromJson(raw)
    }

    fun get(uidHex: String): BadgeCalibration? {
        if (uidHex.isBlank()) return null
        return loadAll().firstOrNull { it.uidHex.equals(uidHex, ignoreCase = true) }
    }

    fun upsert(calibration: BadgeCalibration): List<BadgeCalibration> {
        val list = loadAll().filterNot { it.uidHex.equals(calibration.uidHex, ignoreCase = true) }
        val updated = listOf(calibration) + list
        prefs.edit().putString("badges_json", toJson(updated)).apply()
        return updated
    }

    /** The compression used for displays without their own setting; kept between launches (G-9). */
    fun loadDefaultCompression(): CompressionMode = parseCompression(prefs.getString("default_compression", null))

    fun saveDefaultCompression(mode: CompressionMode) {
        prefs.edit().putString("default_compression", mode.name).apply()
    }

    /** Saves an edit where the display already sits in the list, so typing a label never reorders it (G-13). */
    fun updateInPlace(calibration: BadgeCalibration): List<BadgeCalibration> {
        val updated = replaceInPlace(loadAll(), calibration)
        prefs.edit().putString("badges_json", toJson(updated)).apply()
        return updated
    }

    fun delete(uidHex: String): List<BadgeCalibration> {
        val updated = loadAll().filterNot { it.uidHex.equals(uidHex, ignoreCase = true) }
        prefs.edit().putString("badges_json", toJson(updated)).apply()
        return updated
    }

    companion object {
        /** [calibration] replaces the entry with its UID where it stands; a new UID goes first. */
        fun replaceInPlace(list: List<BadgeCalibration>, calibration: BadgeCalibration): List<BadgeCalibration> {
            val index = list.indexOfFirst { it.uidHex.equals(calibration.uidHex, ignoreCase = true) }
            return if (index < 0) listOf(calibration) + list
            else list.toMutableList().also { it[index] = calibration }
        }

        /**
         * The rotation after tapping "Rotate 180°" for a display mounted upside down (G-10): 180 turns off to 0, anything
         * else becomes 180. Quarter turns are left out because they would crop non-square displays.
         */
        fun toggledRotation(current: Int): Int = if (((current % 360) + 360) % 360 == 180) 0 else 180

        /** A stored compression name, or the safe default when it is missing or unknown. */
        fun parseCompression(raw: String?): CompressionMode =
            raw?.let { name -> CompressionMode.entries.firstOrNull { it.name == name } } ?: CompressionMode.LITERAL_ONLY

        fun toJson(list: List<BadgeCalibration>): String {
            val arr = JSONArray()
            for (b in list) {
                arr.put(
                    JSONObject().apply {
                        put("uidHex", b.uidHex)
                        put("label", b.label)
                        if (b.flipHOverride != null) put("flipHOverride", b.flipHOverride) else put("flipHOverride", JSONObject.NULL)
                        if (b.flipVOverride != null) put("flipVOverride", b.flipVOverride) else put("flipVOverride", JSONObject.NULL)
                        put("extraRotate90", b.extraRotate90)
                        put("compressionMode", b.compressionMode.name)
                        put("lastModelName", b.lastModelName)
                        put("lastWidth", b.lastWidth)
                        put("lastHeight", b.lastHeight)
                        put("lastBpp", b.lastBpp)
                    }
                )
            }
            return arr.toString()
        }

        fun fromJson(raw: String): List<BadgeCalibration> {
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val flipH = if (o.isNull("flipHOverride")) null else o.getBoolean("flipHOverride")
                        val flipV = if (o.isNull("flipVOverride")) null else o.getBoolean("flipVOverride")
                        val comp = runCatching {
                            CompressionMode.valueOf(o.optString("compressionMode", CompressionMode.LITERAL_ONLY.name))
                        }.getOrDefault(CompressionMode.LITERAL_ONLY)
                        add(
                            BadgeCalibration(
                                uidHex = o.getString("uidHex"),
                                label = o.optString("label", "EZ-Sign Badge"),
                                flipHOverride = flipH,
                                flipVOverride = flipV,
                                extraRotate90 = o.optInt("extraRotate90", 0),
                                compressionMode = comp,
                                lastModelName = o.optString("lastModelName", ""),
                                lastWidth = o.optInt("lastWidth", 0),
                                lastHeight = o.optInt("lastHeight", 0),
                                lastBpp = o.optInt("lastBpp", 2)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
