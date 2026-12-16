package com.example.data

import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.decodeBase64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

private const val GITHUB_API_BASE = "https://api.github.com"
private const val GITHUB_API_VERSION = "2022-11-28"
private const val PLACEHOLDER_GITHUB_TOKEN = "MY_GITHUB_TOKEN"
private const val MAX_GITHUB_FILE_BYTES = 512 * 1024 // 512 KB cap for text source files
private const val MAX_GITHUB_CONTEXT_CHARS = 90_000

private val GITHUB_OWNER_REGEX = Regex("^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,38})$")
private val GITHUB_REPO_REGEX = Regex("^[a-zA-Z0-9._-]{1,100}$")

data class GitHubRepoRef(
    val owner: String,
    val repo: String,
) {
    val fullName: String get() = "$owner/$repo"
}

data class GitHubViewer(
    val login: String,
    val name: String,
    val publicRepos: Int,
)

data class GitHubRepoSummary(
    val owner: String,
    val name: String,
    val fullName: String,
    val description: String,
    val stars: Int,
    val forks: Int,
    val openIssuesCount: Int,
    val language: String,
    val defaultBranch: String,
    val isPrivate: Boolean,
    val htmlUrl: String,
)

data class GitHubContentEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val htmlUrl: String,
)

data class GitHubIssueSummary(
    val number: Int,
    val title: String,
    val state: String,
    val isPullRequest: Boolean,
    val authorLogin: String,
    val commentsCount: Int,
    val body: String,
    val labels: List<String>,
    val htmlUrl: String,
)

data class GitHubCommitSummary(
    val shortSha: String,
    val headline: String,
    val authorName: String,
    val dateIso: String,
    val htmlUrl: String,
)

/**
 * Parses `owner/repo` or a `https://github.com/owner/repo/...` URL into a validated [GitHubRepoRef].
 * Returns null if the input is a free-text search query or contains invalid/unsafe characters.
 */
fun parseGitHubRepoRef(rawInput: String): GitHubRepoRef? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty() || trimmed.contains(' ')) return null

    val segments: List<String> = when {
        trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) -> {
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
            if (host != "github.com") return null
            uri.path.orEmpty().trim('/').split('/').filter { it.isNotEmpty() }
        }

        trimmed.startsWith("github.com/", ignoreCase = true) -> {
            trimmed.substringAfter('/').trim('/').split('/').filter { it.isNotEmpty() }
        }

        else -> {
            trimmed.trim('/').split('/').filter { it.isNotEmpty() }
        }
    }

    if (segments.size < 2) return null
    val owner = segments[0]
    val repo = segments[1].removeSuffix(".git")
    if (!GITHUB_OWNER_REGEX.matches(owner) || !GITHUB_REPO_REGEX.matches(repo)) return null
    if (repo == "." || repo == "..") return null
    return GitHubRepoRef(owner = owner, repo = repo)
}

/**
 * Validates a relative GitHub repository path and returns safe path segments.
 * Rejects path traversal (`..`), backslashes, query/fragment injection, and control characters.
 */
fun sanitizeGitHubPathSegments(rawPath: String): List<String>? {
    val trimmed = rawPath.trim().trim('/')
    if (trimmed.isEmpty()) return emptyList()
    if (trimmed.length > 500) return null
    val rawSegments = trimmed.split('/')
    val clean = mutableListOf<String>()
    for (segment in rawSegments) {
        if (segment.isEmpty() || segment == "." || segment == "..") return null
        if (segment.any { ch -> ch == '\\' || ch == '?' || ch == '#' || ch.code < 32 }) return null
        clean.add(segment)
    }
    return clean
}

/**
 * Real GitHub REST API v3 client using OkHttp.
 * Works immediately on public repositories without a token, and automatically upgrades to
 * authenticated access (private repos + 5,000 req/hr) when `GITHUB_TOKEN` is configured
 * in the AI Studio Secrets panel. Never logs tokens or Authorization headers.
 */
class GitHubClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build(),
) {

    fun hasConfiguredToken(): Boolean = resolveToken().isNotEmpty()

    private fun resolveToken(): String {
        val raw = BuildConfig.GITHUB_TOKEN.trim()
        return if (raw.isEmpty() || raw == PLACEHOLDER_GITHUB_TOKEN) "" else raw
    }

    suspend fun fetchViewer(): Result<GitHubViewer> = withContext(Dispatchers.IO) {
        if (!hasConfiguredToken()) {
            return@withContext Result.failure(IllegalStateException("No GITHUB_TOKEN configured."))
        }
        val url = "$GITHUB_API_BASE/user".toHttpUrl()
        executeGetJson(url).mapCatching { body ->
            val json = JSONObject(body)
            GitHubViewer(
                login = json.optNonNullString("login").orEmpty(),
                name = json.optNonNullString("name").orEmpty(),
                publicRepos = json.optInt("public_repos", 0),
            )
        }
    }

    suspend fun fetchAuthenticatedRepos(): Result<List<GitHubRepoSummary>> = withContext(Dispatchers.IO) {
        if (!hasConfiguredToken()) {
            return@withContext Result.success(emptyList())
        }
        val url = "$GITHUB_API_BASE/user/repos".toHttpUrl().newBuilder()
            .addQueryParameter("sort", "updated")
            .addQueryParameter("per_page", "20")
            .addQueryParameter("affiliation", "owner,collaborator")
            .build()
        executeGetJson(url).mapCatching { body ->
            parseRepoArray(JSONArray(body))
        }
    }

    suspend fun searchRepositories(query: String): Result<List<GitHubRepoSummary>> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return@withContext Result.success(emptyList())
        }
        val url = "$GITHUB_API_BASE/search/repositories".toHttpUrl().newBuilder()
            .addQueryParameter("q", cleanQuery)
            .addQueryParameter("sort", "stars")
            .addQueryParameter("order", "desc")
            .addQueryParameter("per_page", "12")
            .build()
        executeGetJson(url).mapCatching { body ->
            val items = JSONObject(body).optJSONArray("items") ?: JSONArray()
            parseRepoArray(items)
        }
    }

    suspend fun fetchRepository(ref: GitHubRepoRef): Result<GitHubRepoSummary> = withContext(Dispatchers.IO) {
        val url = repoBaseUrl(ref).build()
        executeGetJson(url).mapCatching { body ->
            parseRepoObject(JSONObject(body))
        }
    }

    suspend fun fetchDirectoryContents(
        ref: GitHubRepoRef,
        path: String = "",
    ): Result<List<GitHubContentEntry>> = withContext(Dispatchers.IO) {
        val segments = sanitizeGitHubPathSegments(path)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid repository path."))
        val urlBuilder = repoBaseUrl(ref).addPathSegment("contents")
        segments.forEach { urlBuilder.addPathSegment(it) }

        executeGetJson(urlBuilder.build()).mapCatching { body ->
            val trimmed = body.trim()
            val array = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                JSONArray().put(JSONObject(trimmed))
            }
            val entries = mutableListOf<GitHubContentEntry>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val type = obj.optNonNullString("type").orEmpty()
                if (type != "dir" && type != "file") continue
                entries.add(
                    GitHubContentEntry(
                        name = obj.optNonNullString("name").orEmpty(),
                        path = obj.optNonNullString("path").orEmpty(),
                        isDirectory = type == "dir",
                        sizeBytes = obj.optLong("size", 0L),
                        htmlUrl = obj.optNonNullString("html_url").orEmpty(),
                    ),
                )
            }
            entries.sortedWith(
                compareByDescending<GitHubContentEntry> { it.isDirectory }
                    .thenBy { it.name.lowercase() },
            )
        }
    }

    suspend fun fetchFileAttachment(
        repo: GitHubRepoSummary,
        entryPath: String,
    ): Result<ChatAttachment.GitHubContext> = withContext(Dispatchers.IO) {
        val ref = GitHubRepoRef(repo.owner, repo.name)
        val segments = sanitizeGitHubPathSegments(entryPath)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid file path."))
        if (segments.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Select a file to attach."))
        }
        val urlBuilder = repoBaseUrl(ref).addPathSegment("contents")
        segments.forEach { urlBuilder.addPathSegment(it) }

        executeGetJson(urlBuilder.build()).mapCatching { body ->
            val json = JSONObject(body)
            val size = json.optLong("size", 0L)
            if (size > MAX_GITHUB_FILE_BYTES) {
                throw IOException(
                    "File \"$entryPath\" is ${size / 1024} KB (limit is ${MAX_GITHUB_FILE_BYTES / 1024} KB for chat context).",
                )
            }
            val encoding = json.optNonNullString("encoding").orEmpty()
            val rawContent = json.optNonNullString("content").orEmpty()
            if (encoding != "base64" || rawContent.isBlank()) {
                throw IOException("File \"$entryPath\" is binary or empty and cannot be decoded as text.")
            }
            val decodedBytes = decodeGitHubBase64(rawContent)
                ?: throw IOException("Could not decode file \"$entryPath\".")
            if (looksBinary(decodedBytes)) {
                throw IOException("File \"$entryPath\" appears to be binary and cannot be attached as text.")
            }
            val text = String(decodedBytes, StandardCharsets.UTF_8)
            val truncated = text.length > MAX_GITHUB_CONTEXT_CHARS
            val bounded = if (truncated) text.take(MAX_GITHUB_CONTEXT_CHARS) else text
            val htmlUrl = json.optNonNullString("html_url").orEmpty().ifBlank { repo.htmlUrl }
            val payload = buildString {
                appendLine("Repository: ${repo.fullName} (branch: ${repo.defaultBranch})")
                appendLine("File: $entryPath")
                appendLine("URL: $htmlUrl")
                appendLine()
                append(bounded)
            }
            ChatAttachment.GitHubContext(
                uri = Uri.parse(htmlUrl),
                displayName = "${repo.name}/$entryPath",
                repoFullName = repo.fullName,
                contextType = "File",
                contentPayload = payload,
                truncated = truncated,
            )
        }
    }

    /**
     * Fetches a `SKILL.md` file from a GitHub repository (`owner/repo`, `owner/repo/path/SKILL.md`,
     * or full GitHub URL) so users can import real open-source Agent Skills directly into GrokBot.
     */
    suspend fun fetchSkillMarkdown(rawInput: String): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val target = com.example.model.parseGitHubSkillTarget(rawInput)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Enter a GitHub repo or SKILL.md URL (e.g., divyekant/deep-research)."),
            )
        val ref = GitHubRepoRef(target.owner, target.repo)
        val candidatePaths = buildList {
            if (!target.explicitPath.isNullOrBlank()) {
                val p = target.explicitPath.trim('/')
                if (p.endsWith(".md", ignoreCase = true)) {
                    add(p)
                } else {
                    add("$p/SKILL.md")
                    add(p)
                }
            } else {
                add("SKILL.md")
                add("skill.md")
                add("README.md")
            }
        }

        var lastError: Throwable? = null
        for (candidate in candidatePaths) {
            val segments = sanitizeGitHubPathSegments(candidate) ?: continue
            if (segments.isEmpty()) continue
            val urlBuilder = repoBaseUrl(ref).addPathSegment("contents")
            segments.forEach { urlBuilder.addPathSegment(it) }

            val response = executeGetJson(urlBuilder.build())
            if (response.isSuccess) {
                val decoded = runCatching {
                    val json = JSONObject(response.getOrThrow())
                    val encoding = json.optNonNullString("encoding").orEmpty()
                    val rawContent = json.optNonNullString("content").orEmpty()
                    if (encoding != "base64" || rawContent.isBlank()) {
                        throw IOException("File \"$candidate\" is not readable text.")
                    }
                    val bytes = decodeGitHubBase64(rawContent)
                        ?: throw IOException("Could not decode \"$candidate\".")
                    if (looksBinary(bytes)) {
                        throw IOException("File \"$candidate\" appears binary.")
                    }
                    String(bytes, StandardCharsets.UTF_8)
                }
                if (decoded.isSuccess) {
                    val sourceLabel = if (candidate.equals("SKILL.md", ignoreCase = true)) {
                        target.fullRepoName
                    } else {
                        "${target.fullRepoName}/$candidate"
                    }
                    return@withContext Result.success(sourceLabel to decoded.getOrThrow())
                }
                lastError = decoded.exceptionOrNull()
            } else {
                lastError = response.exceptionOrNull()
            }
        }

        Result.failure(
            lastError ?: IOException("Could not find a SKILL.md file in ${target.fullRepoName}."),
        )
    }

    suspend fun fetchRepoOverviewAttachment(
        repo: GitHubRepoSummary,
        rootEntries: List<GitHubContentEntry>,
    ): Result<ChatAttachment.GitHubContext> = withContext(Dispatchers.IO) {
        val ref = GitHubRepoRef(repo.owner, repo.name)
        val readmeText = executeGetJson(repoBaseUrl(ref).addPathSegment("readme").build())
            .mapCatching { body ->
                val json = JSONObject(body)
                val encoded = json.optNonNullString("content").orEmpty()
                val bytes = decodeGitHubBase64(encoded) ?: return@mapCatching ""
                String(bytes, StandardCharsets.UTF_8)
            }
            .getOrDefault("")

        val fullPayload = buildString {
            appendLine("Repository: ${repo.fullName}")
            appendLine("URL: ${repo.htmlUrl}")
            appendLine("Default Branch: ${repo.defaultBranch}")
            if (repo.language.isNotBlank()) appendLine("Primary Language: ${repo.language}")
            appendLine("Stars: ${repo.stars} | Forks: ${repo.forks} | Open Issues: ${repo.openIssuesCount}")
            if (repo.description.isNotBlank()) {
                appendLine("Description: ${repo.description}")
            }
            if (rootEntries.isNotEmpty()) {
                appendLine()
                appendLine("Top-level files & folders:")
                rootEntries.take(60).forEach { entry ->
                    val prefix = if (entry.isDirectory) "[dir] " else "[file]"
                    appendLine("  $prefix ${entry.name}")
                }
            }
            if (readmeText.isNotBlank()) {
                appendLine()
                appendLine("--- README ---")
                append(readmeText)
            }
        }

        val truncated = fullPayload.length > MAX_GITHUB_CONTEXT_CHARS
        val bounded = if (truncated) fullPayload.take(MAX_GITHUB_CONTEXT_CHARS) else fullPayload
        Result.success(
            ChatAttachment.GitHubContext(
                uri = Uri.parse(repo.htmlUrl),
                displayName = "${repo.fullName} (Overview)",
                repoFullName = repo.fullName,
                contextType = "Repository Overview",
                contentPayload = bounded,
                truncated = truncated,
            ),
        )
    }

    suspend fun fetchOpenIssues(ref: GitHubRepoRef): Result<List<GitHubIssueSummary>> = withContext(Dispatchers.IO) {
        val url = repoBaseUrl(ref)
            .addPathSegment("issues")
            .addQueryParameter("state", "open")
            .addQueryParameter("per_page", "15")
            .build()
        executeGetJson(url).mapCatching { body ->
            val array = JSONArray(body)
            val result = mutableListOf<GitHubIssueSummary>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val labelsJson = obj.optJSONArray("labels")
                val labels = buildList {
                    if (labelsJson != null) {
                        for (j in 0 until labelsJson.length()) {
                            val name = labelsJson.optJSONObject(j)?.optNonNullString("name").orEmpty()
                            if (name.isNotBlank()) add(name)
                        }
                    }
                }
                result.add(
                    GitHubIssueSummary(
                        number = obj.optInt("number", 0),
                        title = obj.optNonNullString("title").orEmpty(),
                        state = obj.optNonNullString("state").orEmpty(),
                        isPullRequest = obj.has("pull_request") && !obj.isNull("pull_request"),
                        authorLogin = obj.optJSONObject("user")?.optNonNullString("login").orEmpty(),
                        commentsCount = obj.optInt("comments", 0),
                        body = obj.optNonNullString("body").orEmpty(),
                        labels = labels,
                        htmlUrl = obj.optNonNullString("html_url").orEmpty(),
                    ),
                )
            }
            result
        }
    }

    suspend fun fetchIssueAttachment(
        repo: GitHubRepoSummary,
        issue: GitHubIssueSummary,
    ): Result<ChatAttachment.GitHubContext> = withContext(Dispatchers.IO) {
        val ref = GitHubRepoRef(repo.owner, repo.name)
        val commentsText = if (issue.commentsCount > 0) {
            val commentsUrl = repoBaseUrl(ref)
                .addPathSegment("issues")
                .addPathSegment(issue.number.toString())
                .addPathSegment("comments")
                .addQueryParameter("per_page", "10")
                .build()
            executeGetJson(commentsUrl).mapCatching { body ->
                val array = JSONArray(body)
                buildString {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val author = obj.optJSONObject("user")?.optNonNullString("login").orEmpty()
                        val commentBody = obj.optNonNullString("body").orEmpty().trim()
                        if (commentBody.isNotBlank()) {
                            appendLine("@$author:")
                            appendLine(commentBody)
                            appendLine()
                        }
                    }
                }
            }.getOrDefault("")
        } else {
            ""
        }

        val kindLabel = if (issue.isPullRequest) "Pull Request" else "Issue"
        val fullPayload = buildString {
            appendLine("Repository: ${repo.fullName}")
            appendLine("$kindLabel #${issue.number}: ${issue.title}")
            appendLine("State: ${issue.state} | Author: @${issue.authorLogin}")
            if (issue.labels.isNotEmpty()) {
                appendLine("Labels: ${issue.labels.joinToString(", ")}")
            }
            appendLine("URL: ${issue.htmlUrl}")
            appendLine()
            appendLine("--- Description ---")
            appendLine(issue.body.ifBlank { "(No description provided)" })
            if (commentsText.isNotBlank()) {
                appendLine()
                appendLine("--- Recent Comments ---")
                append(commentsText)
            }
        }

        val truncated = fullPayload.length > MAX_GITHUB_CONTEXT_CHARS
        val bounded = if (truncated) fullPayload.take(MAX_GITHUB_CONTEXT_CHARS) else fullPayload
        Result.success(
            ChatAttachment.GitHubContext(
                uri = Uri.parse(issue.htmlUrl.ifBlank { repo.htmlUrl }),
                displayName = "${repo.name} #${issue.number}: ${issue.title.take(36)}",
                repoFullName = repo.fullName,
                contextType = kindLabel,
                contentPayload = bounded,
                truncated = truncated,
            ),
        )
    }

    suspend fun fetchRecentCommits(ref: GitHubRepoRef): Result<List<GitHubCommitSummary>> = withContext(Dispatchers.IO) {
        val url = repoBaseUrl(ref)
            .addPathSegment("commits")
            .addQueryParameter("per_page", "12")
            .build()
        executeGetJson(url).mapCatching { body ->
            val array = JSONArray(body)
            val result = mutableListOf<GitHubCommitSummary>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val sha = obj.optNonNullString("sha").orEmpty()
                val commitObj = obj.optJSONObject("commit")
                val message = commitObj?.optNonNullString("message").orEmpty()
                val headline = message.lineSequence().firstOrNull()?.trim().orEmpty()
                val authorObj = commitObj?.optJSONObject("author")
                val author = authorObj?.optNonNullString("name")
                    ?: obj.optJSONObject("author")?.optNonNullString("login")
                    ?: "Unknown"
                val dateIso = authorObj?.optNonNullString("date").orEmpty()
                result.add(
                    GitHubCommitSummary(
                        shortSha = sha.take(7),
                        headline = headline,
                        authorName = author,
                        dateIso = dateIso.take(10),
                        htmlUrl = obj.optNonNullString("html_url").orEmpty(),
                    ),
                )
            }
            result
        }
    }

    fun buildCommitsAttachment(
        repo: GitHubRepoSummary,
        commits: List<GitHubCommitSummary>,
    ): ChatAttachment.GitHubContext {
        val payload = buildString {
            appendLine("Repository: ${repo.fullName} (branch: ${repo.defaultBranch})")
            appendLine("Recent commits (${commits.size}):")
            appendLine()
            commits.forEach { commit ->
                appendLine("- [${commit.shortSha}] (${commit.dateIso}) ${commit.headline} — ${commit.authorName}")
            }
        }
        return ChatAttachment.GitHubContext(
            uri = Uri.parse(repo.htmlUrl),
            displayName = "${repo.name} (${commits.size} recent commits)",
            repoFullName = repo.fullName,
            contextType = "Recent Commits",
            contentPayload = payload,
            truncated = false,
        )
    }

    private fun repoBaseUrl(ref: GitHubRepoRef): HttpUrl.Builder =
        GITHUB_API_BASE.toHttpUrl().newBuilder()
            .addPathSegment("repos")
            .addPathSegment(ref.owner)
            .addPathSegment(ref.repo)

    private fun executeGetJson(url: HttpUrl): Result<String> {
        val token = resolveToken()
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
            .header("User-Agent", "GrokBot-Android")
            .get()
        if (token.isNotEmpty()) {
            requestBuilder.header("Authorization", "Bearer $token")
        }

        val call = httpClient.newCall(requestBuilder.build())
        return try {
            call.execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val apiMessage = extractGitHubMessage(body)
                    val remaining = response.header("X-RateLimit-Remaining")
                    val friendly = when {
                        response.code == 401 ->
                            "GitHub token was rejected (HTTP 401). Update GITHUB_TOKEN in AI Studio Secrets."
                        response.code == 403 && remaining == "0" ->
                            "GitHub API rate limit reached. Add GITHUB_TOKEN in AI Studio Secrets for 5,000 requests/hour."
                        response.code == 404 ->
                            apiMessage ?: "Repository or path not found (HTTP 404). Private repos require GITHUB_TOKEN."
                        else ->
                            apiMessage ?: "GitHub request failed (HTTP ${response.code})."
                    }
                    return Result.failure(IOException(friendly))
                }
                Result.success(body)
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: Exception) {
            Result.failure(IOException(e.localizedMessage ?: "Network error contacting GitHub.", e))
        }
    }

    private fun parseRepoArray(array: JSONArray): List<GitHubRepoSummary> {
        val repos = mutableListOf<GitHubRepoSummary>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            repos.add(parseRepoObject(obj))
        }
        return repos
    }

    private fun parseRepoObject(obj: JSONObject): GitHubRepoSummary {
        val ownerObj = obj.optJSONObject("owner")
        val ownerLogin = ownerObj?.optNonNullString("login").orEmpty()
        val name = obj.optNonNullString("name").orEmpty()
        val fullName = obj.optNonNullString("full_name").orEmpty().ifBlank { "$ownerLogin/$name" }
        return GitHubRepoSummary(
            owner = ownerLogin,
            name = name,
            fullName = fullName,
            description = obj.optNonNullString("description").orEmpty(),
            stars = obj.optInt("stargazers_count", 0),
            forks = obj.optInt("forks_count", 0),
            openIssuesCount = obj.optInt("open_issues_count", 0),
            language = obj.optNonNullString("language").orEmpty(),
            defaultBranch = obj.optNonNullString("default_branch").orEmpty().ifBlank { "main" },
            isPrivate = obj.optBoolean("private", false),
            htmlUrl = obj.optNonNullString("html_url").orEmpty().ifBlank { "https://github.com/$fullName" },
        )
    }

    private fun extractGitHubMessage(rawBody: String): String? {
        if (rawBody.isBlank()) return null
        return runCatching {
            JSONObject(rawBody).optNonNullString("message")?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    companion object {
        internal fun decodeGitHubBase64(rawBase64: String): ByteArray? {
            val cleaned = rawBase64.replace("\n", "").replace("\r", "").trim()
            if (cleaned.isEmpty()) return null
            return cleaned.decodeBase64()?.toByteArray()
        }

        internal fun looksBinary(bytes: ByteArray): Boolean {
            val sampleLen = minOf(bytes.size, 2048)
            var controlCount = 0
            for (i in 0 until sampleLen) {
                val b = bytes[i].toInt() and 0xFF
                if (b == 0) return true
                if (b < 9 || (b in 14..31)) controlCount++
            }
            return sampleLen > 0 && (controlCount.toFloat() / sampleLen) > 0.15f
        }
    }
}

private fun JSONObject.optNonNullString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key, "")
}
