package com.example.hokkeynapominanie

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

/** Full match details: score by period, goals, stats, video and KHL link. */
class MatchDetailActivity : Activity() {

    companion object {
        const val EXTRA_EVENT_ID = "event_id"
        const val EXTRA_TEAM_ID = "team_id"

        fun start(context: Context, eventId: Long, teamId: Int) {
            context.startActivity(
                Intent(context, MatchDetailActivity::class.java)
                    .putExtra(EXTRA_EVENT_ID, eventId)
                    .putExtra(EXTRA_TEAM_ID, teamId)
            )
        }
    }

    private lateinit var content: LinearLayout
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var eventId = 0L
    private var trackedTeamId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        eventId = intent.getLongExtra(EXTRA_EVENT_ID, 0L)
        trackedTeamId = intent.getIntExtra(EXTRA_TEAM_ID, 0)

        content = Ui.vertical(this).apply {
            val p = Ui.dp(this@MatchDetailActivity, 16)
            setPadding(p, p, p, p)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Palette.BACKGROUND)
            addView(content)
        }
        setContentView(scroll)
        Ui.applyLightStatusBar(this)

        renderHeader(null)
        content.addView(
            Ui.label(this, getString(R.string.detail_loading), 14, color = Palette.TEXT_SECONDARY)
                .apply { marginTop(32, this@MatchDetailActivity); gravity = Gravity.CENTER }
        )
        load()
    }

    private fun load() {
        if (eventId == 0L) {
            renderError()
            return
        }
        executor.execute {
            val result = runCatching { KhlApi.fetchMatchDetail(eventId) }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                result.onSuccess { render(it) }.onFailure { renderError() }
            }
        }
    }

    private fun renderHeader(detail: MatchDetail?) {
        content.removeAllViews()
        val row = Ui.horizontal(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val size = Ui.dp(this, 44)
        val pad = Ui.dp(this, 10)
        row.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_back)
                background = Ui.rounded(this@MatchDetailActivity, Palette.SURFACE, 22, Palette.BORDER)
                elevation = Ui.dp(this@MatchDetailActivity, 1).toFloat()
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(size, size)
                contentDescription = getString(R.string.back_desc)
                isClickable = true
                setOnClickListener { finish() }
            }
        )
        val titles = Ui.vertical(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            (layoutParams as LinearLayout.LayoutParams).leftMargin = Ui.dp(this@MatchDetailActivity, 12)
        }
        titles.addView(Ui.label(this, getString(R.string.detail_title), 26, bold = true))
        val subtitle = listOfNotNull(
            detail?.match?.stageName?.takeIf { it.isNotBlank() },
            detail?.arenaName?.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
        if (subtitle.isNotBlank()) {
            titles.addView(
                Ui.label(this, subtitle, 13, color = Palette.TEXT_SECONDARY)
                    .apply { marginTop(3, this@MatchDetailActivity) }
            )
        }
        row.addView(titles)
        content.addView(row)
    }

    private fun renderError() {
        renderHeader(null)
        val p = Ui.dp(this, 16)
        val card = Ui.vertical(this).apply {
            background = Ui.cardBackground(this@MatchDetailActivity)
            setPadding(p, p, p, p)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        card.addView(
            Ui.label(this, getString(R.string.error_detail), 14, color = Palette.TEXT_SECONDARY)
                .apply { gravity = Gravity.CENTER }
        )
        card.addView(
            Ui.roundedLabel(
                this,
                getString(R.string.retry),
                Palette.YELLOW,
                size = 14,
                hPad = 18,
                vPad = 10,
                radius = 12
            ).apply {
                marginTop(12, this@MatchDetailActivity)
                isClickable = true
                setOnClickListener {
                    renderHeader(null)
                    content.addView(
                        Ui.label(
                            this@MatchDetailActivity,
                            getString(R.string.detail_loading),
                            14,
                            color = Palette.TEXT_SECONDARY
                        ).apply {
                            marginTop(32, this@MatchDetailActivity)
                            gravity = Gravity.CENTER
                        }
                    )
                    load()
                }
            }
        )
        content.addView(card.apply { marginTop(18, this@MatchDetailActivity) })
    }

    private fun render(detail: MatchDetail) {
        renderHeader(detail)
        val match = detail.match

        // Score card
        val p = Ui.dp(this, 16)
        val scoreCard = Ui.vertical(this).apply {
            background = Ui.cardBackground(this@MatchDetailActivity)
            elevation = Ui.dp(this@MatchDetailActivity, 1).toFloat()
            setPadding(p, p, p, p)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val start = Instant.ofEpochMilli(match.startAt).atZone(ZoneId.systemDefault())
        val dateText = MatchFormat.dateLong(start.toLocalDate()) + ", " +
            start.format(DateTimeFormatter.ofPattern("HH:mm"))
        scoreCard.addView(
            Ui.roundedLabel(
                this,
                dateText.replaceFirstChar { it.uppercase() },
                Palette.CHIP,
                size = 12,
                hPad = 10,
                vPad = 6,
                radius = 10
            )
        )

        val teamsRow = Ui.horizontal(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            marginTop(16, this@MatchDetailActivity)
        }
        fun teamColumn(t: Team): LinearLayout = Ui.vertical(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val colA = teamColumn(match.teamA)
        colA.addView(teamBadge(match.teamA, 56))
        colA.addView(
            Ui.label(this, match.teamA.name, 15, bold = true).apply {
                marginTop(8, this@MatchDetailActivity)
                gravity = Gravity.CENTER
                maxLines = 2
            }
        )
        val colB = teamColumn(match.teamB)
        colB.addView(teamBadge(match.teamB, 56))
        colB.addView(
            Ui.label(this, match.teamB.name, 15, bold = true).apply {
                marginTop(8, this@MatchDetailActivity)
                gravity = Gravity.CENTER
                maxLines = 2
            }
        )
        teamsRow.addView(colA)
        teamsRow.addView(
            Ui.label(this, MatchFormat.scoreText(match), 34, bold = true).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@MatchDetailActivity, 96),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
        )
        teamsRow.addView(colB)
        scoreCard.addView(teamsRow)

        val result = MatchFormat.resultText(match, trackedTeamId)
        if (result != null) {
            val win = result == "Победа"
            scoreCard.addView(
                Ui.roundedLabel(
                    this,
                    result,
                    if (win) Palette.HOME_BG else Palette.LIVE_BG,
                    if (win) Palette.HOME_TEXT else Palette.LIVE_TEXT,
                    size = 13,
                    hPad = 14,
                    vPad = 7,
                    radius = 12
                ).apply {
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.topMargin = Ui.dp(this@MatchDetailActivity, 14)
                    lp.gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = lp
                }
            )
        }
        val venue = listOf(detail.arenaName, detail.arenaCity.ifBlank { match.location })
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(", ")
        if (venue.isNotBlank()) {
            scoreCard.addView(
                Ui.label(this, venue, 13, color = Palette.TEXT_SECONDARY).apply {
                    marginTop(12, this@MatchDetailActivity)
                    gravity = Gravity.CENTER
                }
            )
        }
        content.addView(scoreCard.apply { marginTop(16, this@MatchDetailActivity) })

        // Period scores
        if (detail.periodScores.isNotEmpty()) {
            content.addView(sectionTitle(getString(R.string.detail_periods)))
            val card = card()
            detail.periodScores.forEachIndexed { index, (label, score) ->
                val row = Ui.horizontal(this).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    val top = Ui.dp(this@MatchDetailActivity, if (index == 0) 4 else 8)
                    setPadding(0, top, 0, 0)
                }
                row.addView(
                    Ui.label(this, label, 14, color = Palette.TEXT_SECONDARY).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                )
                row.addView(
                    Ui.roundedLabel(
                        this,
                        score,
                        Palette.CHIP,
                        size = 14,
                        hPad = 12,
                        vPad = 5,
                        radius = 10
                    )
                )
                card.addView(row)
            }
            content.addView(card.apply { marginTop(10, this@MatchDetailActivity) })
        }

        // Goals
        content.addView(sectionTitle(getString(R.string.detail_goals)))
        val goalsCard = card()
        if (detail.goals.isEmpty()) {
            goalsCard.addView(
                Ui.label(this, getString(R.string.detail_no_goals), 14, color = Palette.TEXT_SECONDARY)
            )
        } else {
            detail.goals.forEachIndexed { index, goal ->
                if (index > 0) {
                    goalsCard.addView(
                        View(this).apply {
                            setBackgroundColor(Palette.DIVIDER)
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                Ui.dp(this@MatchDetailActivity, 1)
                            ).apply { topMargin = Ui.dp(this@MatchDetailActivity, 10) }
                        }
                    )
                }
                goalsCard.addView(goalRow(goal, match).apply {
                    if (index > 0) marginTop(10, this@MatchDetailActivity)
                })
            }
        }
        content.addView(goalsCard.apply { marginTop(10, this@MatchDetailActivity) })

        // Stats
        if (detail.stats.isNotEmpty()) {
            content.addView(sectionTitle(getString(R.string.detail_stats)))
            val statsCard = card()
            val head = Ui.horizontal(this).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(
                Ui.label(this, match.teamA.name, 13, bold = true).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    maxLines = 1
                }
            )
            head.addView(
                Ui.label(this, match.teamB.name, 13, bold = true).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    gravity = Gravity.END
                    maxLines = 1
                }
            )
            statsCard.addView(head)
            detail.stats.forEachIndexed { index, s ->
                statsCard.addView(
                    View(this).apply {
                        setBackgroundColor(Palette.DIVIDER)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            Ui.dp(this@MatchDetailActivity, 1)
                        ).apply { topMargin = Ui.dp(this@MatchDetailActivity, 10) }
                    }
                )
                val row = Ui.horizontal(this).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    marginTop(10, this@MatchDetailActivity)
                }
                row.addView(
                    Ui.label(this, s.a, 15, bold = true).apply {
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(
                            Ui.dp(this@MatchDetailActivity, 52),
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                    }
                )
                row.addView(
                    Ui.label(this, s.label, 12, color = Palette.TEXT_SECONDARY).apply {
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                )
                row.addView(
                    Ui.label(this, s.b, 15, bold = true).apply {
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(
                            Ui.dp(this@MatchDetailActivity, 52),
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                    }
                )
                statsCard.addView(row)
            }
            content.addView(statsCard.apply { marginTop(10, this@MatchDetailActivity) })
        }

        // Video
        val hasVideo = detail.fullVideo != null || detail.highlight != null || detail.condensed != null
        if (hasVideo) {
            content.addView(sectionTitle(getString(R.string.detail_video)))
            val videoCard = card()
            var first = true
            fun addVideoButton(label: String, link: VideoLink?, title: String) {
                if (link == null) return
                val button = Ui.actionButton(
                    this,
                    label,
                    R.drawable.ic_play,
                    Palette.YELLOW,
                    Palette.TEXT
                ) {
                    VideoActivity.start(this@MatchDetailActivity, title, link.m3u8, link.iframe)
                }
                if (!first) button.marginTop(10, this@MatchDetailActivity)
                first = false
                videoCard.addView(button)
            }
            val matchTitle = match.teamA.name + " — " + match.teamB.name
            val fullLabel = if (match.state == "in_progress") {
                getString(R.string.detail_live)
            } else {
                getString(R.string.detail_full)
            }
            addVideoButton(fullLabel, detail.fullVideo, "$matchTitle · $fullLabel")
            addVideoButton(getString(R.string.detail_highlight), detail.highlight, "$matchTitle · Обзор")
            addVideoButton(getString(R.string.detail_condensed), detail.condensed, "$matchTitle · Сокращённый обзор")
            content.addView(videoCard.apply { marginTop(10, this@MatchDetailActivity) })
        }

        // Link to khl.ru
        if (detail.outerUrl.isNotBlank()) {
            val open = Ui.actionButton(
                this,
                getString(R.string.detail_open_khl),
                null,
                Palette.SURFACE,
                Palette.TEXT
            ) {
                runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(detail.outerUrl)))
                }
            }
            open.background = Ui.rounded(this, Palette.SURFACE, 12, Palette.BORDER)
            content.addView(open.apply { marginTop(14, this@MatchDetailActivity) })
        }
    }

    private fun sectionTitle(text: String): LinearLayout {
        val row = Ui.horizontal(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            marginTop(22, this@MatchDetailActivity)
        }
        row.addView(
            View(this).apply {
                background = Ui.rounded(this@MatchDetailActivity, Palette.YELLOW, 3)
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@MatchDetailActivity, 4),
                    Ui.dp(this@MatchDetailActivity, 20)
                )
            }
        )
        row.addView(
            Ui.label(this, text, 19, bold = true).apply {
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.leftMargin = Ui.dp(this@MatchDetailActivity, 10)
                layoutParams = lp
            }
        )
        return row
    }

    private fun card(): LinearLayout {
        val p = Ui.dp(this, 14)
        return Ui.vertical(this).apply {
            background = Ui.cardBackground(this@MatchDetailActivity)
            elevation = Ui.dp(this@MatchDetailActivity, 1).toFloat()
            setPadding(p, p, p, p)
        }
    }

    private fun goalRow(goal: Goal, match: Match): LinearLayout {
        val row = Ui.horizontal(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val local = if (goal.period in 1..4) {
            maxOf(0, goal.time - (goal.period - 1) * 1200)
        } else {
            goal.time
        }
        val clock = String.format(Locale.US, "%d:%02d", local / 60, local % 60)
        val timeCol = Ui.vertical(this).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(this@MatchDetailActivity, Palette.CHIP, 10)
            val h = Ui.dp(this@MatchDetailActivity, 8)
            val v = Ui.dp(this@MatchDetailActivity, 5)
            setPadding(h, v, h, v)
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@MatchDetailActivity, 62),
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        timeCol.addView(Ui.label(this, clock, 14, bold = true).apply { gravity = Gravity.CENTER })
        timeCol.addView(
            Ui.label(this, goalPeriodShort(goal.period), 10, color = Palette.TEXT_SECONDARY)
                .apply { gravity = Gravity.CENTER }
        )
        row.addView(timeCol)

        val teamName = when (goal.teamId) {
            match.teamA.id -> match.teamA.name
            match.teamB.id -> match.teamB.name
            else -> ""
        }
        val teamColor = if (goal.teamId == trackedTeamId) Palette.TEXT else Palette.TEXT_SECONDARY
        val info = Ui.vertical(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            (layoutParams as LinearLayout.LayoutParams).leftMargin = Ui.dp(this@MatchDetailActivity, 10)
            (layoutParams as LinearLayout.LayoutParams).rightMargin = Ui.dp(this@MatchDetailActivity, 8)
        }
        val author = listOfNotNull(
            if (goal.authorNumber > 0) "#${goal.authorNumber}" else null,
            goal.author.takeIf { it.isNotBlank() }
        ).joinToString(" ")
        info.addView(
            Ui.label(this, author, 15, bold = true).apply {
                maxLines = 2
            }
        )
        if (goal.assistants.isNotEmpty()) {
            info.addView(
                Ui.label(this, "Передачи: " + goal.assistants.joinToString(", "), 12, color = Palette.TEXT_SECONDARY)
                    .apply { marginTop(2, this@MatchDetailActivity) }
            )
        }
        val meta = listOf(teamName, goal.status)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        if (meta.isNotBlank()) {
            info.addView(
                Ui.label(this, meta, 11, bold = true, color = teamColor)
                    .apply { marginTop(3, this@MatchDetailActivity) }
            )
        }
        row.addView(info)

        row.addView(
            Ui.roundedLabel(
                this,
                goal.score.ifBlank { "—" },
                Palette.YELLOW_SOFT,
                size = 14,
                hPad = 10,
                vPad = 5,
                radius = 10
            )
        )
        return row
    }

    private fun goalPeriodShort(period: Int): String = when (period) {
        1 -> "1-й пер."
        2 -> "2-й пер."
        3 -> "3-й пер."
        4 -> "ОТ"
        5 -> "Б"
        else -> ""
    }

    private fun teamBadge(t: Team, sizeDp: Int): FrameLayout {
        val size = Ui.dp(this, sizeDp)
        val badge = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = Ui.circle(if (t.id == trackedTeamId) Palette.YELLOW else Palette.CHIP)
            clipToOutline = true
        }
        val letter = TextView(this).apply {
            text = t.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            textSize = sizeDp * 0.42f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Palette.TEXT)
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val pad = Ui.dp(this, if (sizeDp >= 40) 4 else 2)
        val logo = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
        }
        badge.addView(letter)
        badge.addView(logo)
        TeamLogos.load(this, t, logo) {
            logo.visibility = View.VISIBLE
            letter.visibility = View.GONE
        }
        return badge
    }
}
