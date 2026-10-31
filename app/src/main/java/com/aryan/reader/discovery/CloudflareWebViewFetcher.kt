/*
 * Episteme Reader - A native Android document reader.
 * Copyright (C) 2026 Episteme
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * mail: epistemereader@gmail.com
 */
package com.aryan.reader.discovery

import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Fetches HTML from Cloudflare-protected sites by executing JavaScript challenges in a WebView.
 */
internal class CloudflareWebViewFetcher(private val context: Context) {

    suspend fun fetch(url: String, timeoutMs: Long = 30000): String = withTimeout(timeoutMs) {
        suspendCancellableCoroutine { continuation ->
            val webView = WebView(context.applicationContext).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
            }

            var completed = false
            var pageLoadCount = 0

            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                    super.onPageFinished(view, finishedUrl)
                    pageLoadCount++

                    // Cloudflare typically redirects after challenge completion
                    // Wait for at least 2 page loads (challenge + actual page) or detect actual content
                    view?.evaluateJavascript(
                        """
                        (function() {
                            var html = document.documentElement.outerHTML;
                            var hasChallenge = html.indexOf('cf-chl-') !== -1 ||
                                             html.indexOf('Just a moment') !== -1 ||
                                             html.indexOf('challenge-platform') !== -1;
                            return JSON.stringify({
                                html: html,
                                hasChallenge: hasChallenge,
                                hasContent: document.querySelector('.search-list, .search-results, .results, #IdAlbum, ul.infos-albums') !== null
                            });
                        })();
                        """.trimIndent()
                    ) { result ->
                        if (completed) return@evaluateJavascript

                        try {
                            val data = result?.let {
                                // Remove quotes and unescape JSON
                                android.text.Html.fromHtml(
                                    it.substring(1, it.length - 1),
                                    android.text.Html.FROM_HTML_MODE_LEGACY
                                ).toString()
                            }

                            if (data != null) {
                                val jsonStart = data.indexOf("{\"html\":")
                                if (jsonStart >= 0) {
                                    val jsonData = data.substring(jsonStart)
                                    val json = org.json.JSONObject(jsonData)
                                    val hasChallenge = json.getBoolean("hasChallenge")
                                    val hasContent = json.getBoolean("hasContent")
                                    val html = json.getString("html")

                                    // Accept if: no challenge present OR has actual content OR multiple loads completed
                                    if (!hasChallenge || hasContent || pageLoadCount >= 3) {
                                        completed = true
                                        webView.destroy()
                                        continuation.resume(html)
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            if (!completed) {
                                completed = true
                                webView.destroy()
                                continuation.resumeWithException(e)
                            }
                        }
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    errorCode: Int,
                    description: String?,
                    failingUrl: String?
                ) {
                    super.onReceivedError(view, errorCode, description, failingUrl)
                    if (!completed) {
                        completed = true
                        webView.destroy()
                        continuation.resumeWithException(
                            java.io.IOException("WebView error $errorCode: $description")
                        )
                    }
                }
            }

            continuation.invokeOnCancellation {
                if (!completed) {
                    completed = true
                    webView.destroy()
                }
            }

            webView.loadUrl(url)
        }
    }
}
