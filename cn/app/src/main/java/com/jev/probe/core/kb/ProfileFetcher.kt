package com.jev.probe.core.kb

import android.content.Context
import android.util.Log
import com.jev.probe.core.AdvisorProfile
import com.jev.probe.core.Prefs

/**
 * 军师档案在线拉取（JynTau 专属版）：WorkStack 文档库为档案源，网页编辑保存即生效。
 *
 * - URL 来自 Prefs（默认内置 WorkStack 端点，含拉取 token）
 * - TTL 5 分钟节流：服务启动/每次分析前调用 [refreshIfNeeded]，TTL 内跳过
 * - 拉取在后台线程，成功更新 [AdvisorProfile.remote]；失败保持旧值（含内嵌兜底）
 * - 非档案内容（403 forbidden / 404 not found / 空响应）不写入
 */
object ProfileFetcher {

    private const val TAG = "JEVASSIST"
    private const val TTL_MS = 5 * 60_000L

    @Volatile
    private var lastFetchAt = 0L

    fun refreshIfNeeded(context: Context) {
        val url = Prefs(context).advisorProfileUrl
        if (url.isBlank()) return
        val now = System.currentTimeMillis()
        if (now - lastFetchAt < TTL_MS) return
        synchronized(this) {
            if (System.currentTimeMillis() - lastFetchAt < TTL_MS) return
            lastFetchAt = now
            Thread {
                try {
                    val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 10_000
                    conn.readTimeout = 10_000
                    conn.requestMethod = "GET"
                    val code = conn.responseCode
                    val body = (
                        if (code in 200..299) conn.inputStream else conn.errorStream
                        )?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                    conn.disconnect()
                    if (code == 200 && body.isNotBlank() &&
                        !body.startsWith("forbidden") && !body.startsWith("not found")
                    ) {
                        AdvisorProfile.remote = body
                        Log.i(TAG, "advisor profile refreshed: ${body.length} chars")
                    } else {
                        Log.w(TAG, "advisor profile fetch skipped: HTTP $code")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "advisor profile fetch failed: ${e.message}")
                }
            }.start()
        }
    }
}
