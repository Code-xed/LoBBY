package app.localbridge.shared.core

/** Shared collision-avoidance naming for received files on every platform. */
object LobbyFileNames {
    fun uniqueName(
        original: String,
        maxAttempts: Int = 10_000,
        onExhausted: () -> String = { throw IllegalStateException("Too many files with the same name") },
        exists: (String) -> Boolean
    ): String {
        if (!exists(original)) return original
        val dot = original.lastIndexOf('.')
        val base = if (dot > 0) original.substring(0, dot) else original
        val extension = if (dot > 0) original.substring(dot) else ""
        var index = 1
        while (index < maxAttempts) {
            val candidate = "$base ($index)$extension"
            if (!exists(candidate)) return candidate
            index++
        }
        return onExhausted()
    }
}
