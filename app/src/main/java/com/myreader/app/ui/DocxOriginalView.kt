package com.myreader.app.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.myreader.app.model.AnnotationItem
import com.myreader.app.model.ParsedDocument
import com.myreader.app.model.SpeechSegment
import com.myreader.app.ui.theme.LocalReaderPalette
import org.json.JSONArray
import org.json.JSONObject

/**
 * DOCX 리치 HTML을 오프라인 WebView로 렌더링하고,
 * 현재 낭독 문장 하이라이트 및 더블탭/롱프레스 인터랙션을 동기화합니다.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DocxOriginalView(
    document: ParsedDocument,
    segments: List<SpeechSegment>,
    currentSegmentIndex: Int,
    annotations: List<AnnotationItem>,
    fontSizeSp: Float,
    isPlaying: Boolean = false,
    onDoubleTapSegment: (Int) -> Unit,
    onLongPressSegment: (SpeechSegment) -> Unit,
    onFootnoteClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    val html = document.richHtml

    if (html.isNullOrBlank()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "원본 서식 HTML을 생성할 수 없습니다.",
                color = palette.mutedInk
            )
        }
        return
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isPageLoaded by remember { mutableStateOf(false) }

    val currentSegment = segments.getOrNull(currentSegmentIndex)

    fun colorToCssRgba(color: Color, alpha: Float? = null): String {
        val argb = color.toArgb()
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val a = alpha ?: (((argb ushr 24) and 0xFF) / 255f)
        return "rgba($r, $g, $b, $a)"
    }

    LaunchedEffect(isPageLoaded, palette, fontSizeSp) {
        if (!isPageLoaded) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        val js = "applyAppearance('${colorToCssRgba(palette.background, 1f)}', " +
            "'${colorToCssRgba(palette.ink, 1f)}', " +
            "'${colorToCssRgba(palette.mutedInk, 1f)}', " +
            "'${colorToCssRgba(palette.accent, 1f)}', " +
            "'${colorToCssRgba(palette.activeHighlight, 0.62f)}', " +
            "'${colorToCssRgba(palette.divider, 1f)}', " +
            "$fontSizeSp);"
        wv.evaluateJavascript(js, null)
    }

    LaunchedEffect(isPageLoaded, currentSegmentIndex, segments, isPlaying) {
        if (!isPageLoaded) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        val seg = currentSegment ?: return@LaunchedEffect
        wv.evaluateJavascript("setActiveSegment(${seg.paragraphIndex}, ${seg.sentenceIndexInParagraph}, $isPlaying);", null)
    }

    LaunchedEffect(isPageLoaded, annotations) {
        if (!isPageLoaded) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        val arr = JSONArray()
        for (ann in annotations) {
            val obj = JSONObject().apply {
                put("p", ann.paragraphIndex)
                put("s", ann.sentenceIndex)
                put("color", colorToCssRgba(Color(ann.color.hex), 0.30f))
            }
            arr.put(obj)
        }
        wv.evaluateJavascript("setAnnotations($arr);", null)
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                isVerticalScrollBarEnabled = true
                isHorizontalScrollBarEnabled = false
                isNestedScrollingEnabled = true
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    false
                }
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onDoubleTapSegment(p: Int, s: Int) {
                            post {
                                val idx = segments.indexOfFirst {
                                    !it.isFootnote && it.paragraphIndex == p && it.sentenceIndexInParagraph == s
                                }
                                if (idx >= 0) onDoubleTapSegment(idx)
                            }
                        }

                        @JavascriptInterface
                        fun onLongPressSegment(p: Int, s: Int) {
                            post {
                                val seg = segments.firstOrNull {
                                    !it.isFootnote && it.paragraphIndex == p && it.sentenceIndexInParagraph == s
                                }
                                if (seg != null) onLongPressSegment(seg)
                            }
                        }

                        @JavascriptInterface
                        fun onFootnoteClick(fnNum: String) {
                            post { onFootnoteClick(fnNum) }
                        }
                    },
                    "DocxBridge"
                )
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        isPageLoaded = true
                    }
                }
                loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                webViewRef = this
            }
        }
    )
}
