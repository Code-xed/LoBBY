/** Settings for the circuit flash visual effect.
  * Contains color presets and configuration for the CircuitFlash renderer.
  */
@Immutable
data class CircuitFlashSettings(
    val signalHex: String = "#96E4CB",
    val accentHex: String = "#88E7EA",
    val backgroundHex: String = ""
) {
    /** Parse a hex color string to a Compose Color, or return null if invalid. */
    internal fun parseHexColorOrNull(hex: String): Color? {
        return if (hex.startsWith("#") && hex.length() == 7) {
            try {
                val int = java.lang.Integer.parseInt(hex.substring(1), 16)
                Color(int)
            } catch (_: NumberFormatException) {
                null
            }
        } else null
    }

    /** Deserialize from a preference string. */
    internal fun deserialize(serialized: String?): CircuitFlashSettings {
        return when (serialized) {
            null -> CircuitFlashSettings()
            else -> {
                // Simple deserialization: split by |
                val parts = serialized.split("|")
                CircuitFlashSettings(
                    signalHex = parts.getOrElse(0) { "#96E4CB" },
                    accentHex = parts.getOrElse(1) { "#88E7EA" },
                    backgroundHex = parts.getOrElse(2) { "" }
                )
            }
        }
    }

    /** Serialize to a preference string. */
    internal fun serialize(): String {
        "$signalHex|$accentHex|$backgroundHex"
    }
}