package app.localbridge.shared.screens

import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.TransferFileInfo

/** Platform-neutral UI state for a pending local pairing request. */
data class PairingRequestUi(
    val nonce: String,
    val name: String,
    val code: String,
    val peerId: String = "",
    val avatarId: String = ProfileAvatarPreset.SIGIL.id,
    val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id
)

/** Platform-neutral UI state for an active or pending incoming transfer. */
data class IncomingTransferUi(
    val id: String,
    val senderName: String,
    val files: List<TransferFileInfo>,
    val totalBytes: Long,
    val receivedBytes: Long,
    val speedBytesPerSecond: Double = 0.0,
    val etaSeconds: Long? = null,
    val status: String,
    val fileReceivedBytes: List<Long> = emptyList()
) {
    val progress: Float
        get() = if (totalBytes <= 0L) 0f else (receivedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

/** Platform-neutral UI item representing a queued outgoing file. */
data class QueuedSendFileUi(
    val name: String,
    val size: Long,
    val mimeType: String,
    val id: String = ""
)

/** Platform-neutral summary for a saved or latest benchmark measurement. */
data class BenchmarkSummaryUi(
    val headline: String
)

/** Filter tabs for the unified file and folder selector. */
enum class FileSelectorFilter {
    ALL,
    FILES,
    FOLDERS
}

/** Display density/layout mode for the unified file and folder selector. */
enum class FileViewStyle(val label: String) {
    LIST("List"),
    DETAIL("Detail"),
    GRID("Grid")
}

/** Sort criteria for the unified file and folder selector. */
enum class FileSortBy(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    DATE("Date"),
    TYPE("Type")
}

/** Platform-neutral entry shown in the unified file and folder selector. */
data class FileSelectorNode(
    val id: String,
    val name: String,
    val isFolder: Boolean,
    val sizeBytes: Long,
    val itemCount: Int = 0,
    val typeLabel: String = "",
    val mimeType: String = "application/octet-stream",
    val lastModified: Long = 0L
)

/** Breadcrumb segment representing an ancestor folder in the selector. */
data class FileSelectorBreadcrumb(
    val id: String,
    val label: String
)
