package app.localbridge.shared.updater

/** Release streams LoBBY can follow when checking GitHub releases. */
enum class UpdateChannel(val storedValue: String) {
    STABLE("stable"),
    BETA("beta"),
    ALL_RELEASES("all");

    companion object {
        fun fromStoredValue(value: String?): UpdateChannel? =
            entries.firstOrNull { it.storedValue.equals(value, ignoreCase = true) }

        fun defaultForVersion(versionName: String): UpdateChannel =
            if (VersionUtils.isPrerelease(versionName)) BETA else STABLE
    }
}
