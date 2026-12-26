package com.example.services

import com.example.data.model.GitHubCommitSummary
import com.example.data.model.GitHubRepoContext
import com.example.data.model.GitHubRepoCoordinates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class GitHubService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /**
     * Parses any GitHub URL (including /settings, /tree/main, /blob/..., .git, query params)
     * into owner and repo coordinates.
     */
    fun parseRepoUrl(rawUrl: String): GitHubRepoCoordinates? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null

        val regex = Regex("""github\.com/([^/\s?#]+)/([^/\s?#]+)""", RegexOption.IGNORE_CASE)
        val match = regex.find(trimmed) ?: return null
        val owner = match.groupValues[1].trim()
        var repo = match.groupValues[2].trim()
        if (repo.endsWith(".git", ignoreCase = true)) {
            repo = repo.dropLast(4)
        }
        if (owner.isEmpty() || repo.isEmpty()) return null
        return GitHubRepoCoordinates(owner = owner, repo = repo)
    }

    suspend fun fetchRepoContext(rawUrl: String, token: String): GitHubRepoContext =
        withContext(Dispatchers.IO) {
            val coords = parseRepoUrl(rawUrl)
                ?: throw IllegalArgumentException(
                    "رابط GitHub غير صالح. مثال: https://github.com/owner/repo"
                )

            val metaRequest = buildRequest(
                url = "https://api.github.com/repos/${coords.owner}/${coords.repo}",
                token = token,
                accept = "application/vnd.github+json"
            )

            val metaJson = client.newCall(metaRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException(friendlyGitHubError(response.code, coords))
                }
                JSONObject(body)
            }

            val readmeRequest = buildRequest(
                url = "https://api.github.com/repos/${coords.owner}/${coords.repo}/readme",
                token = token,
                accept = "application/vnd.github.raw"
            )

            val readmeText = try {
                client.newCall(readmeRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        response.body?.string().orEmpty().take(8000)
                    } else {
                        ""
                    }
                }
            } catch (_: Exception) {
                ""
            }

            val topicsArray = metaJson.optJSONArray("topics") ?: JSONArray()
            val topics = (0 until topicsArray.length()).mapNotNull { idx ->
                topicsArray.optString(idx).takeIf { it.isNotBlank() }
            }

            GitHubRepoContext(
                fullName = metaJson.optString("full_name", "${coords.owner}/${coords.repo}"),
                description = metaJson.optString("description", ""),
                language = metaJson.optString("language", ""),
                topics = topics,
                homepage = metaJson.optString("homepage", ""),
                stars = metaJson.optInt("stargazers_count", 0),
                readmeContent = readmeText
            )
        }

    suspend fun fetchLatestCommits(
        rawUrl: String,
        token: String,
        limit: Int = 10
    ): List<GitHubCommitSummary> = withContext(Dispatchers.IO) {
        val coords = parseRepoUrl(rawUrl)
            ?: throw IllegalArgumentException("رابط مستودع GitHub غير صالح للمشروع المحدد")

        val request = buildRequest(
            url = "https://api.github.com/repos/${coords.owner}/${coords.repo}/commits?per_page=$limit",
            token = token,
            accept = "application/vnd.github+json"
        )

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(friendlyGitHubError(response.code, coords))
            }
            val array = JSONArray(body)
            (0 until array.length()).mapNotNull { idx ->
                val obj = array.optJSONObject(idx) ?: return@mapNotNull null
                val commitObj = obj.optJSONObject("commit") ?: return@mapNotNull null
                val authorObj = commitObj.optJSONObject("author")
                GitHubCommitSummary(
                    sha = obj.optString("sha").take(7),
                    message = commitObj.optString("message").lineSequence().firstOrNull().orEmpty(),
                    author = authorObj?.optString("name").orEmpty(),
                    date = authorObj?.optString("date").orEmpty().take(10)
                )
            }
        }
    }

    private fun buildRequest(url: String, token: String, accept: String): Request {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", accept)
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "MyPublishAgain-Android")

        val cleanToken = token.trim()
        if (cleanToken.isNotEmpty()) {
            builder.header("Authorization", "Bearer $cleanToken")
        }
        return builder.build()
    }

    private fun friendlyGitHubError(code: Int, coords: GitHubRepoCoordinates): String = when (code) {
        401 -> "GitHub Token غير صالح أو منتهي الصلاحية. تحقق منه في الإعدادات."
        403 -> "تم رفض الوصول أو تجاوز حد الطلبات. أضف GitHub Token في الإعدادات."
        404 -> "المستودع ${coords.owner}/${coords.repo} غير موجود أو خاص (أضف GitHub Token في الإعدادات)."
        else -> "تعذر الاتصال بـ GitHub (رمز الخطأ: $code)"
    }
}
