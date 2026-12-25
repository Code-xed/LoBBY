package app.localbridge.shared.updater

import app.localbridge.shared.design.tokens.KmpJsonElement
import app.localbridge.shared.design.tokens.KmpJsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class GitHubReleaseDto(
    val tagName: String? = null,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val htmlUrl: String? = null,
    val assets: List<GitHubAssetDto> = emptyList()
)

internal data class GitHubAssetDto(
    val name: String,
    val browserDownloadUrl: String,
    val size: Long? = null,
    val contentType: String? = null
)

internal data class AppUpdateAssetCandidate(
    val name: String,
    val downloadUrl: String,
    val size: Long? = null,
    val contentType: String? = null
)

internal class NoChannelReleaseException : IllegalStateException()

internal fun selectBestUpdateAsset(
    assets: List<AppUpdateAssetCandidate>,
    selector: AppUpdateAssetSelector
): AppUpdateAssetCandidate? {
    val compatible = assets.filter { asset ->
        selector.fileExtensions.any { asset.name.endsWith(it, ignoreCase = true) } ||
            selector.contentTypes.any { it.equals(asset.contentType, ignoreCase = true) }
    }
    if (compatible.isEmpty()) return null
    if (compatible.size == 1) return compatible.first()

    selector.preferredNameFragments.forEach { fragment ->
        compatible.firstOrNull { it.name.contains(fragment, ignoreCase = true) }?.let { return it }
    }
    return compatible.firstOrNull { asset ->
        selector.fallbackNameFragments.any { asset.name.contains(it, ignoreCase = true) }
    } ?: compatible.first()
}

internal object ReleaseSelector {
    private val prereleaseHint = Regex(
        "(?:^|[\\s._-])(alpha|beta|rc|preview)(?:[\\s._-]|$)",
        RegexOption.IGNORE_CASE
    )

    fun eligibleReleases(
        releases: List<GitHubReleaseDto>,
        channel: UpdateChannel
    ): List<GitHubReleaseDto> {
        if (channel == UpdateChannel.ALL_RELEASES) {
            return releases.filterNot { it.draft }
        }
        return releases
            .asSequence()
            .filterNot { it.draft }
            .mapNotNull { release ->
                val version = VersionUtils.parse(release.tagName) ?: VersionUtils.parse(release.name)
                    ?: return@mapNotNull null
                val prerelease = release.prerelease ||
                    version.prerelease.isNotEmpty() ||
                    prereleaseHint.containsMatchIn(release.name.orEmpty())
                Triple(release, version, prerelease)
            }
            .filter { (_, _, prerelease) -> channel == UpdateChannel.BETA || !prerelease }
            .sortedByDescending { (_, version, _) -> version }
            .map { (release, _, _) -> release }
            .toList()
    }
}

internal object AppUpdaterRepository {
    private const val apiBase = "https://api.github.com"

    suspend fun getLatestChannelUpdate(
        channel: UpdateChannel,
        platform: AppUpdaterPlatformGateway = SystemAppUpdaterPlatform
    ): Result<AppUpdate> = try {
        Result.success(fetchLatestChannelUpdate(channel, platform))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    private suspend fun fetchLatestChannelUpdate(
        channel: UpdateChannel,
        platform: AppUpdaterPlatformGateway
    ): AppUpdate {
        val source = platform.releaseSource
        val response = platform.httpGet(
            url = "$apiBase/repos/${source.owner}/${source.repo}/${releasePath(channel)}",
            headers = mapOf(
                "Accept" to "application/vnd.github+json",
                "User-Agent" to source.userAgent
            )
        )
        currentCoroutineContext().ensureActive()
        if (response.status == 404) throw NoChannelReleaseException()
        if (response.status !in 200..299) {
            error("GitHub releases API error: ${response.status}")
        }
        return selectUpdate(
            responseBody = response.body,
            channel = channel,
            supportedAbis = platform.getSupportedAbis(),
            selector = platform.assetSelector
        ) ?: throw NoChannelReleaseException()
    }

    fun releasePath(channel: UpdateChannel): String = when (channel) {
        UpdateChannel.STABLE -> "releases/latest"
        UpdateChannel.BETA -> "releases?per_page=100"
        UpdateChannel.ALL_RELEASES -> "releases?per_page=20"
    }

    fun selectUpdate(
        responseBody: String,
        channel: UpdateChannel,
        supportedAbis: List<String>,
        selector: AppUpdateAssetSelector = AppUpdateAssetSelector(
            fileExtensions = listOf(".apk"),
            contentTypes = listOf("application/vnd.android.package-archive"),
            preferredNameFragments = supportedAbis,
            fallbackNameFragments = listOf("universal", "all")
        )
    ): AppUpdate? {
        val root = KmpJsonParser.parse(responseBody)
        val releases = when (channel) {
            UpdateChannel.STABLE -> listOf(parseRelease(root as? KmpJsonElement.JsonObject
                ?: error("Expected a release object from GitHub")))
            UpdateChannel.BETA, UpdateChannel.ALL_RELEASES -> {
                val array = root as? KmpJsonElement.JsonArray
                    ?: error("Expected a release list from GitHub")
                array.items.map { item ->
                    parseRelease(item as? KmpJsonElement.JsonObject
                        ?: error("Expected a release object in the GitHub response"))
                }
            }
        }
        val eligible = ReleaseSelector.eligibleReleases(releases, channel)
        val checks = if (channel == UpdateChannel.ALL_RELEASES) eligible.take(1) else eligible

        for (release in checks) {
            val asset = selectBestUpdateAsset(
                assets = release.assets.map {
                    AppUpdateAssetCandidate(
                        name = it.name,
                        downloadUrl = it.browserDownloadUrl,
                        size = it.size,
                        contentType = it.contentType
                    )
                },
                selector = selector
            ) ?: continue

            val tag = if (channel == UpdateChannel.ALL_RELEASES) {
                release.tagName?.takeIf { it.isNotBlank() }
                    ?: release.name?.takeIf { it.isNotBlank() }
                    ?: continue
            } else {
                release.tagName?.takeIf { VersionUtils.parse(it) != null } ?: release.name.orEmpty()
            }
            return AppUpdate(
                tag = tag,
                title = release.name?.takeIf { it.isNotBlank() } ?: tag,
                notes = release.body.orEmpty(),
                releaseUrl = release.htmlUrl,
                assetName = asset.name,
                assetUrl = asset.downloadUrl,
                assetSizeBytes = asset.size
            )
        }
        return null
    }

    private fun parseRelease(json: KmpJsonElement.JsonObject): GitHubReleaseDto {
        val assetsArray = json["assets"] as? KmpJsonElement.JsonArray
        val assets = assetsArray?.items.orEmpty().mapNotNull { element ->
            val obj = element as? KmpJsonElement.JsonObject ?: return@mapNotNull null
            val name = obj.asString("name") ?: return@mapNotNull null
            val url = obj.asString("browser_download_url") ?: return@mapNotNull null
            GitHubAssetDto(
                name = name,
                browserDownloadUrl = url,
                size = obj.asDouble("size")?.toLong(),
                contentType = obj.asString("content_type")
            )
        }
        return GitHubReleaseDto(
            tagName = json.asString("tag_name"),
            name = json.asString("name"),
            body = json.asString("body"),
            draft = json.asBool("draft") ?: false,
            prerelease = json.asBool("prerelease") ?: false,
            htmlUrl = json.asString("html_url"),
            assets = assets
        )
    }
}
