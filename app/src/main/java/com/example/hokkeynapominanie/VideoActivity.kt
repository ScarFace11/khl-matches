package com.example.hokkeynapominanie

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.VideoView

/** Plays an HLS stream via VideoView, falling back to the KHL iframe player in a WebView. */
class VideoActivity : Activity() {

    companion object {
        private const val EXTRA_TITLE = "video_title"
        private const val EXTRA_M3U8 = "video_m3u8"
        private const val EXTRA_IFRAME = "video_iframe"

        fun start(context: Context, title: String, m3u8: String, iframe: String) {
            context.startActivity(
                Intent(context, VideoActivity::class.java)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_M3U8, m3u8)
                    .putExtra(EXTRA_IFRAME, iframe)
            )
        }
    }

    private lateinit var playerHost: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val m3u8 = intent.getStringExtra(EXTRA_M3U8).orEmpty()
        val iframe = normalizeIframe(intent.getStringExtra(EXTRA_IFRAME).orEmpty())

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.TEXT)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Palette.SURFACE)
            val h = Ui.dp(this@VideoActivity, 10)
            val v = Ui.dp(this@VideoActivity, 6)
            setPadding(h, v, h, v)
        }
        header.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_back)
                background = Ui.rounded(this@VideoActivity, Palette.SURFACE, 22, Palette.BORDER)
                val pad = Ui.dp(this@VideoActivity, 10)
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@VideoActivity, 44), Ui.dp(this@VideoActivity, 44))
                contentDescription = getString(R.string.back_desc)
                isClickable = true
                setOnClickListener { finish() }
            }
        )
        header.addView(
            Ui.label(this, title.ifBlank { getString(R.string.video_title) }, 15, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                (layoutParams as LinearLayout.LayoutParams).leftMargin = Ui.dp(this@VideoActivity, 10)
                maxLines = 2
            }
        )
        root.addView(header)

        playerHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setBackgroundColor(android.graphics.Color.BLACK)
            if (m3u8.isBlank() && iframe.isBlank()) {
                addView(
                    Ui.label(
                        this@VideoActivity,
                        getString(R.string.video_error),
                        14,
                        color = Palette.SURFACE
                    ).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    }
                )
            }
        }
        root.addView(playerHost)
        setContentView(root)

        if (m3u8.isNotBlank()) {
            playHls(m3u8, iframe)
        } else if (iframe.isNotBlank()) {
            playIframe(iframe)
        }
    }

    private fun playHls(m3u8: String, fallbackIframe: String) {
        playerHost.removeAllViews()
        val video = VideoView(this)
        playerHost.addView(
            video,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        val controller = MediaController(this)
        controller.setAnchorView(video)
        video.setMediaController(controller)
        video.setVideoURI(Uri.parse(m3u8))
        video.setOnPreparedListener { media ->
            media.isLooping = false
            video.start()
        }
        video.setOnErrorListener { _, _, _ ->
            if (fallbackIframe.isNotBlank()) {
                playIframe(fallbackIframe)
            } else {
                showError()
            }
            true
        }
        video.requestFocus()
    }

    private fun playIframe(url: String) {
        playerHost.removeAllViews()
        val web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            webViewClient = WebViewClient()
            setBackgroundColor(android.graphics.Color.BLACK)
        }
        playerHost.addView(
            web,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        web.loadUrl(url)
    }

    private fun showError() {
        playerHost.removeAllViews()
        val text: TextView = Ui.label(
            this,
            getString(R.string.video_error),
            14,
            color = Palette.SURFACE
        ).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        playerHost.addView(text)
    }

    /** The API returns protocol-relative iframe URLs; force https. */
    private fun normalizeIframe(url: String): String {
        val trimmed = url.trim()
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://") -> "https://" + trimmed.removePrefix("http://")
            else -> trimmed
        }
    }
}
