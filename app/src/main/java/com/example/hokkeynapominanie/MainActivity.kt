package com.example.hokkeynapominanie

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private enum class Tab(val labelRes: Int, val iconRes: Int) {
        HOME(R.string.tab_home, R.drawable.ic_home),
        TABLE(R.string.tab_table, R.drawable.ic_table),
        HISTORY(R.string.tab_history, R.drawable.ic_history),
        NEWS(R.string.tab_news, R.drawable.ic_news)
    }

    private enum class MatchFilter(val labelRes: Int) {
        ALL(R.string.filter_all),
        HOME(R.string.filter_home),
        AWAY(R.string.filter_away)
    }

    private data class TabViews(
        val pill: FrameLayout,
        val icon: ImageView,
        val label: TextView
    )

    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var bottomNav: LinearLayout
    private val tabViews = mutableMapOf<Tab, TabViews>()
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val tickerHandler = Handler(Looper.getMainLooper())
    private val tickerRunnable = object : Runnable {
        override fun run() {
            updateCountdowns()
            tickerHandler.postDelayed(this, 30_000L)
        }
    }
    private val countdownRefs = mutableListOf<Pair<TextView, Long>>()

    private var tab = Tab.HOME
    private var matchFilter = MatchFilter.ALL
    private var team: Team? = null
    private var matches: List<Match> = emptyList()
    private var teams: List<Team> = emptyList()
    private var pickerMode = false
    private var loading = false
    private var errorMessage: String? = null
    private var teamsLoaded = false

    private var stage: StageInfo? = null
    private var standings: List<StandingRow> = emptyList()
    private var standingsLoading = false
    private var standingsError: String? = null
    private var standingsLoaded = false

    private var history: List<Match> = emptyList()
    private var historyLoading = false
    private var historyError: String? = null
    private var historyLoaded = false

    private var news: List<NewsItem> = emptyList()
    private var newsLoading = false
    private var newsError: String? = null
    private var newsLoaded = false
    private var newsForTeamId = 0

    private var lastRefreshAt = 0L
    private var updateInfo: UpdateChecker.UpdateInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        team = MatchStore.loadTeam(this)
        matches = MatchStore.loadMatches(this)
        stage = MatchStore.loadStage(this)
        standings = MatchStore.loadStandings(this)
        standingsLoaded = standings.isNotEmpty()
        if (team != null) {
            news = MatchStore.loadNews(this)
            newsForTeamId = team?.id ?: 0
            newsLoaded = news.isNotEmpty()
        }
        pickerMode = team == null
        ReminderScheduler.ensureChannel(this)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dp(this@MainActivity, 16)
            setPadding(p, p, p, p)
        }
        scroll = ScrollView(this).apply {
            setBackgroundColor(Palette.BACKGROUND)
            addView(content)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        bottomNav = buildBottomNav()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.BACKGROUND)
            addView(scroll)
            addView(bottomNav)
        }
        setContentView(root)
        Ui.applyLightStatusBar(this)

        if (MatchStore.remindersEnabled(this)) requestNotificationPermissionIfNeeded()

        updateInfo = UpdateChecker.cachedUpdate(this)
        render()
        updateTabStyles()
        if (pickerMode) loadTeams() else loadHome()
        checkForUpdates()
    }

    override fun onResume() {
        super.onResume()
        tickerHandler.removeCallbacks(tickerRunnable)
        tickerHandler.postDelayed(tickerRunnable, 30_000L)
        val currentTabLoading = when (tab) {
            Tab.HOME -> loading
            Tab.TABLE -> standingsLoading
            Tab.HISTORY -> historyLoading
            Tab.NEWS -> newsLoading
        }
        if (!pickerMode && team != null && !currentTabLoading &&
            System.currentTimeMillis() - lastRefreshAt > 30_000L
        ) {
            refreshCurrentTab()
        }
    }

    override fun onPause() {
        super.onPause()
        tickerHandler.removeCallbacks(tickerRunnable)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (pickerMode && team != null) {
            pickerMode = false
            errorMessage = null
            render()
        } else if (!pickerMode && tab != Tab.HOME) {
            selectTab(Tab.HOME)
        } else {
            super.onBackPressed()
        }
    }

    // ---------- Navigation ----------

    private fun buildBottomNav(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Palette.SURFACE)
            elevation = Ui.dp(this@MainActivity, 8).toFloat()
            val h = Ui.dp(this@MainActivity, 6)
            val v = Ui.dp(this@MainActivity, 5)
            setPadding(h, v, h, v)
        }
        Tab.values().forEach { t ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                val p = Ui.dp(this@MainActivity, 3)
                setPadding(0, p, 0, p)
                isClickable = true
                setOnClickListener { selectTab(t) }
            }
            val pill = FrameLayout(this).apply {
                background = Ui.rounded(this@MainActivity, Palette.SURFACE, 14)
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@MainActivity, 52), Ui.dp(this@MainActivity, 28)
                )
            }
            val icon = ImageView(this).apply {
                setImageResource(t.iconRes)
                layoutParams = FrameLayout.LayoutParams(
                    Ui.dp(this@MainActivity, 22), Ui.dp(this@MainActivity, 22), Gravity.CENTER
                )
                contentDescription = getString(t.labelRes)
            }
            pill.addView(icon)
            val label = Ui.label(this, getString(t.labelRes), 11).apply {
                marginTop(2, this@MainActivity)
                gravity = Gravity.CENTER
            }
            item.addView(pill)
            item.addView(label)
            bar.addView(item)
            tabViews[t] = TabViews(pill, icon, label)
        }
        return bar
    }

    private fun updateTabStyles() {
        bottomNav.visibility = if (pickerMode) View.GONE else View.VISIBLE
        tabViews.forEach { (t, v) ->
            val active = t == tab && !pickerMode
            v.pill.background = Ui.rounded(
                this, if (active) Palette.YELLOW else Palette.SURFACE, 14
            )
            v.icon.alpha = if (active) 1f else 0.45f
            v.label.setTextColor(if (active) Palette.TEXT else Palette.TEXT_SECONDARY)
            v.label.setTypeface(v.label.typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun selectTab(newTab: Tab) {
        if (pickerMode) return
        if (tab == newTab) {
            scroll.smoothScrollTo(0, 0)
            return
        }
        tab = newTab
        scroll.scrollTo(0, 0)
        render()
        when (tab) {
            Tab.HOME -> if (team != null) loadHome()
            Tab.TABLE -> loadStandings()
            Tab.HISTORY -> if (team != null) loadHistory()
            Tab.NEWS -> if (team != null) loadNews()
        }
    }

    // ---------- Rendering ----------

    private fun render() {
        val prevScroll = if (::scroll.isInitialized) scroll.scrollY else 0
        content.removeAllViews()
        countdownRefs.clear()
        if (pickerMode) renderTeamPicker() else {
            updateBanner()
            when (tab) {
                Tab.HOME -> renderMatches()
                Tab.TABLE -> renderStandings()
                Tab.HISTORY -> renderHistory()
                Tab.NEWS -> renderNews()
            }
        }
        updateTabStyles()
        if (prevScroll > 0) scroll.post { scroll.scrollTo(0, prevScroll) }
    }

    private fun renderIfTab(t: Tab) {
        if (tab == t && !pickerMode) render()
    }

    private fun isRefreshing(): Boolean = when (tab) {
        Tab.HOME -> loading
        Tab.TABLE -> standingsLoading
        Tab.HISTORY -> historyLoading
        Tab.NEWS -> newsLoading
    }

    private fun header(
        title: String,
        subtitle: String?,
        showBack: Boolean,
        showRefresh: Boolean
    ): LinearLayout {
        val row = Ui.horizontal(this).apply { gravity = Gravity.CENTER_VERTICAL }

        if (showBack) {
            val size = Ui.dp(this, 44)
            val pad = Ui.dp(this, 10)
            row.addView(
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_back)
                    background = Ui.rounded(this@MainActivity, Palette.SURFACE, 22, Palette.BORDER)
                    elevation = Ui.dp(this@MainActivity, 1).toFloat()
                    setPadding(pad, pad, pad, pad)
                    layoutParams = LinearLayout.LayoutParams(size, size)
                    contentDescription = getString(R.string.back_desc)
                    isClickable = true
                    setOnClickListener {
                        pickerMode = false
                        errorMessage = null
                        render()
                    }
                }
            )
        }

        val titles = Ui.vertical(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (showBack) {
                (layoutParams as LinearLayout.LayoutParams).leftMargin = Ui.dp(this@MainActivity, 12)
            }
        }
        titles.addView(Ui.label(this, title, 26, bold = true))
        if (!subtitle.isNullOrBlank()) {
            titles.addView(
                Ui.label(this, subtitle, 13, color = Palette.TEXT_SECONDARY)
                    .apply { marginTop(3, this@MainActivity) }
            )
        }
        row.addView(titles)

        if (showRefresh) {
            val size = Ui.dp(this, 44)
            val pad = Ui.dp(this, 10)
            row.addView(
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_refresh)
                    background = Ui.rounded(this@MainActivity, Palette.SURFACE, 22, Palette.BORDER)
                    elevation = Ui.dp(this@MainActivity, 1).toFloat()
                    setPadding(pad, pad, pad, pad)
                    layoutParams = LinearLayout.LayoutParams(size, size)
                    contentDescription = getString(R.string.refresh_desc)
                    alpha = if (isRefreshing()) 0.4f else 1f
                    isClickable = true
                    setOnClickListener { refreshCurrentTab() }
                }
            )
        }
        return row
    }

    private fun teamBadge(t: Team, sizeDp: Int, highlight: Boolean = true): FrameLayout {
        val size = Ui.dp(this, sizeDp)
        val badge = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = Ui.circle(if (highlight && t.id == team?.id) Palette.YELLOW else Palette.CHIP)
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
        val pad = Ui.dp(this, if (sizeDp >= 40) 4 else if (sizeDp >= 28) 3 else 2)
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

    private fun loadingLine(text: String): TextView =
        Ui.label(this, text, 14, color = Palette.TEXT_SECONDARY).apply {
            marginTop(24, this@MainActivity)
            gravity = Gravity.CENTER
        }

    private fun renderTeamPicker() {
        content.addView(
            header(
                getString(R.string.pick_team_title),
                getString(R.string.pick_team_subtitle),
                showBack = team != null,
                showRefresh = false
            )
        )

        if (loading && teams.isEmpty()) {
            content.addView(loadingLine(getString(R.string.loading_teams)))
            return
        }
        if (teams.isEmpty() && errorMessage != null) {
            content.addView(errorCard(errorMessage!!) { loadTeams() }.apply { marginTop(18, this@MainActivity) })
            return
        }
        teams.forEach { t ->
            content.addView(teamCard(t).apply { marginTop(10, this@MainActivity) })
        }
    }

    private fun teamCard(t: Team): LinearLayout {
        val p = Ui.dp(this, 14)
        val row = Ui.horizontal(this).apply {
            background = Ui.cardBackground(this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 1).toFloat()
            setPadding(p, p, p, p)
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            setOnClickListener { selectTeam(t) }
        }
        row.addView(teamBadge(t, 44, highlight = false))
        val texts = Ui.vertical(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            (layoutParams as LinearLayout.LayoutParams).leftMargin = Ui.dp(this@MainActivity, 12)
        }
        texts.addView(Ui.label(this, t.name, 17, bold = true))
        if (t.location.isNotBlank()) {
            texts.addView(
                Ui.label(this, t.location, 13, color = Palette.TEXT_SECONDARY)
                    .apply { marginTop(1, this@MainActivity) }
            )
        }
        row.addView(texts)
        val chevronSize = Ui.dp(this, 24)
        row.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron_right)
                layoutParams = LinearLayout.LayoutParams(chevronSize, chevronSize)
                contentDescription = null
            }
        )
        return row
    }

    private fun renderMatches() {
        val currentTeam = team ?: return
        content.addView(
            header(
                getString(R.string.header_title),
                getString(R.string.header_subtitle),
                showBack = false,
                showRefresh = true
            )
        )

        // Current tournament / stage badge.
        val stageText = stage?.label
            ?: matches.firstOrNull { it.stageName.isNotBlank() }?.stageName
        if (!stageText.isNullOrBlank()) {
            val stageRow = Ui.horizontal(this).apply { gravity = Gravity.CENTER_VERTICAL }
            stageRow.addView(
                Ui.roundedLabel(
                    this,
                    stageText,
                    Palette.YELLOW_SOFT,
                    Palette.TEXT,
                    size = 12,
                    hPad = 10,
                    vPad = 6,
                    radius = 10
                )
            )
            content.addView(stageRow.apply { marginTop(12, this@MainActivity) })
        }

        // Selected team card with a yellow Yandex-style accent strip.
        val tp = Ui.dp(this, 14)
        val teamCardOuter = Ui.vertical(this).apply {
            background = Ui.cardBackground(this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 1).toFloat()
            clipToOutline = true
        }
        teamCardOuter.addView(
            View(this).apply {
                setBackgroundColor(Palette.YELLOW)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    Ui.dp(this@MainActivity, 5)
                )
            }
        )
        val teamCard = Ui.horizontal(this).apply {
            setPadding(tp, tp, tp, tp)
            gravity = Gravity.CENTER_VERTICAL
        }
        teamCard.addView(teamBadge(currentTeam, 50))
        val teamTexts = Ui.vertical(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            (layoutParams as LinearLayout.LayoutParams).leftMargin = Ui.dp(this@MainActivity, 12)
        }
        teamTexts.addView(
            Ui.label(this, getString(R.string.your_team), 10, bold = true, color = Palette.TEXT_SECONDARY)
                .apply { letterSpacing = 0.08f }
        )
        teamTexts.addView(
            Ui.label(this, currentTeam.name, 19, bold = true)
                .apply { marginTop(2, this@MainActivity) }
        )
        if (currentTeam.location.isNotBlank()) {
            teamTexts.addView(
                Ui.label(this, currentTeam.location, 13, color = Palette.TEXT_SECONDARY)
                    .apply { marginTop(1, this@MainActivity) }
            )
        }
        teamCard.addView(teamTexts)
        teamCard.addView(
            Ui.roundedLabel(
                this,
                getString(R.string.change_team),
                Palette.YELLOW,
                size = 13,
                hPad = 14,
                vPad = 9,
                radius = 14
            ).apply {
                isClickable = true
                setOnClickListener { openPicker() }
            }
        )
        teamCardOuter.addView(teamCard)
        content.addView(teamCardOuter.apply { marginTop(12, this@MainActivity) })

        // Reminders toggle card
        val rp = Ui.dp(this, 14)
        val remindersCard = Ui.horizontal(this).apply {
            background = Ui.cardBackground(this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 1).toFloat()
            setPadding(rp, rp, rp, rp)
            gravity = Gravity.CENTER_VERTICAL
        }
        remindersCard.addView(
            Ui.iconBubble(
                this,
                R.drawable.ic_bell,
                Palette.YELLOW_SOFT,
                Palette.TEXT,
                sizeDp = 40,
                iconDp = 20
            )
        )
        val reminderTexts = Ui.vertical(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            (layoutParams as LinearLayout.LayoutParams).leftMargin = Ui.dp(this@MainActivity, 12)
            (layoutParams as LinearLayout.LayoutParams).rightMargin = Ui.dp(this@MainActivity, 8)
        }
        reminderTexts.addView(Ui.label(this, getString(R.string.reminders_title), 16, bold = true))
        reminderTexts.addView(
            Ui.label(this, getString(R.string.reminders_subtitle), 13, color = Palette.TEXT_SECONDARY)
                .apply { marginTop(2, this@MainActivity) }
        )
        remindersCard.addView(reminderTexts)
        remindersCard.addView(
            Switch(this).apply {
                isChecked = MatchStore.remindersEnabled(this@MainActivity)
                setOnCheckedChangeListener { _, isChecked ->
                    MatchStore.setRemindersEnabled(this@MainActivity, isChecked)
                    if (isChecked) requestNotificationPermissionIfNeeded()
                    ReminderScheduler.reschedule(this@MainActivity, matches)
                }
            }
        )
        content.addView(remindersCard.apply { marginTop(10, this@MainActivity) })

        // Upcoming matches section
        val sectionRow = Ui.horizontal(this).apply { gravity = Gravity.CENTER_VERTICAL }
        sectionRow.addView(
            View(this).apply {
                background = Ui.rounded(this@MainActivity, Palette.YELLOW, 3)
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@MainActivity, 4),
                    Ui.dp(this@MainActivity, 20)
                )
            }
        )
        sectionRow.addView(
            Ui.label(this, getString(R.string.section_matches), 20, bold = true).apply {
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.leftMargin = Ui.dp(this@MainActivity, 10)
                layoutParams = lp
            }
        )
        content.addView(sectionRow.apply { marginTop(24, this@MainActivity) })

        // Home / away filter chips
        val filterRow = Ui.horizontal(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            marginTop(10, this@MainActivity)
        }
        MatchFilter.values().forEachIndexed { index, f ->
            val active = f == matchFilter
            val chip = Ui.label(
                this,
                getString(f.labelRes),
                12,
                bold = true,
                color = if (active) Palette.TEXT else Palette.TEXT_SECONDARY
            ).apply {
                background = if (active) Ui.rounded(this@MainActivity, Palette.YELLOW, 12)
                else Ui.rounded(this@MainActivity, Palette.SURFACE, 12, Palette.BORDER)
                val h = Ui.dp(this@MainActivity, 13)
                val v = Ui.dp(this@MainActivity, 7)
                setPadding(h, v, h, v)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                if (index > 0) lp.leftMargin = Ui.dp(this@MainActivity, 8)
                layoutParams = lp
                isClickable = true
                setOnClickListener {
                    if (matchFilter != f) {
                        matchFilter = f
                        render()
                    }
                }
            }
            filterRow.addView(chip)
        }
        content.addView(filterRow)

        val visibleMatches = matches.filter { m ->
            when (matchFilter) {
                MatchFilter.ALL -> true
                MatchFilter.HOME -> m.teamA.id == currentTeam.id
                MatchFilter.AWAY -> m.teamB.id == currentTeam.id
            }
        }
        when {
            matches.isEmpty() && loading -> {
                content.addView(
                    Ui.label(this, getString(R.string.loading_matches), 14, color = Palette.TEXT_SECONDARY)
                        .apply { marginTop(14, this@MainActivity); gravity = Gravity.CENTER }
                )
            }
            matches.isEmpty() && errorMessage != null -> {
                content.addView(
                    errorCard(errorMessage!!) { refreshMatches() }.apply { marginTop(12, this@MainActivity) }
                )
            }
            matches.isEmpty() -> {
                content.addView(
                    Ui.label(this, getString(R.string.no_matches), 14, color = Palette.TEXT_SECONDARY)
                        .apply { marginTop(14, this@MainActivity); gravity = Gravity.CENTER }
                )
            }
            visibleMatches.isEmpty() -> {
                content.addView(
                    Ui.label(this, getString(R.string.no_filtered_matches), 14, color = Palette.TEXT_SECONDARY)
                        .apply { marginTop(14, this@MainActivity); gravity = Gravity.CENTER }
                )
            }
            else -> {
                visibleMatches.forEach { m ->
                    content.addView(matchCard(m).apply { marginTop(10, this@MainActivity) })
                }
            }
        }

        content.addView(
            Ui.label(this, getString(R.string.footer_source), 12, color = Palette.TEXT_SECONDARY)
                .apply {
                    marginTop(20, this@MainActivity)
                    gravity = Gravity.CENTER
                }
        )
    }

    private fun matchCard(match: Match): LinearLayout {
        val zone = ZoneId.systemDefault()
        val currentTeam = team
        val start = Instant.ofEpochMilli(match.startAt).atZone(zone)
        val today = LocalDate.now(zone)
        val date = start.toLocalDate()
        val timeText = start.format(DateTimeFormatter.ofPattern("HH:mm"))
        val live = match.state == "in_progress"
        val showScore = live || ((match.scoreA ?: 0) + (match.scoreB ?: 0) > 0)
        val isHome = currentTeam != null && match.teamA.id == currentTeam.id
        val leadA = showScore && (match.scoreA ?: 0) > (match.scoreB ?: 0)
        val leadB = showScore && (match.scoreB ?: 0) > (match.scoreA ?: 0)

        val p = Ui.dp(this, 14)
        val card = Ui.vertical(this).apply {
            background = Ui.cardBackground(
                this@MainActivity,
                fillColor = if (live) Palette.LIVE_CARD else Palette.SURFACE,
                strokeColor = if (live) Palette.LIVE_BORDER else Palette.BORDER
            )
            elevation = Ui.dp(this@MainActivity, 1).toFloat()
            setPadding(p, p, p, p)
        }

        val top = Ui.horizontal(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val chipText: String
        val chipBg: Int
        val chipFg: Int
        when {
            live -> {
                chipText = getString(R.string.chip_live)
                chipBg = Palette.LIVE_BG
                chipFg = Palette.LIVE_TEXT
            }
            date == today -> {
                chipText = getString(R.string.chip_today)
                chipBg = Palette.YELLOW
                chipFg = Palette.TEXT
            }
            date == today.plusDays(1) -> {
                chipText = getString(R.string.chip_tomorrow)
                chipBg = Palette.CHIP
                chipFg = Palette.TEXT
            }
            else -> {
                chipText = formatDate(date)
                chipBg = Palette.CHIP
                chipFg = Palette.TEXT
            }
        }
        top.addView(Ui.roundedLabel(this, chipText, chipBg, chipFg))
        if (currentTeam != null) {
            top.addView(
                Ui.label(
                    this,
                    MatchFormat.venueText(match, currentTeam),
                    12,
                    bold = true,
                    color = if (isHome) Palette.HOME_TEXT else Palette.AWAY_TEXT
                ).apply {
                    background = Ui.rounded(
                        this@MainActivity,
                        if (isHome) Palette.HOME_BG else Palette.AWAY_BG,
                        10
                    )
                    val h = Ui.dp(this@MainActivity, 9)
                    val v = Ui.dp(this@MainActivity, 5)
                    setPadding(h, v, h, v)
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.leftMargin = Ui.dp(this@MainActivity, 6)
                    layoutParams = lp
                }
            )
        }
        top.addView(
            Ui.label(this, timeText, 15, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                gravity = Gravity.END
            }
        )
        card.addView(top)

        if (!live) {
            val countdown = MatchFormat.countdown(match.startAt)
            if (countdown != null) {
                val cdView = Ui.label(this, countdown, 12, bold = true, color = Palette.TEXT).apply {
                    background = Ui.rounded(this@MainActivity, Palette.CHIP, 10)
                    val h = Ui.dp(this@MainActivity, 9)
                    val v = Ui.dp(this@MainActivity, 5)
                    setPadding(h, v, h, v)
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.topMargin = Ui.dp(this@MainActivity, 9)
                    layoutParams = lp
                }
                card.addView(cdView)
                countdownRefs.add(cdView to match.startAt)
            }
        }

        card.addView(
            teamRow(
                match.teamA,
                score = match.scoreA,
                showScore = showScore,
                leading = leadA
            ).apply { marginTop(12, this@MainActivity) }
        )
        card.addView(
            teamRow(
                match.teamB,
                score = match.scoreB,
                showScore = showScore,
                leading = leadB
            ).apply { marginTop(8, this@MainActivity) }
        )

        if (live) {
            card.addView(
                View(this).apply {
                    setBackgroundColor(Palette.LIVE_BORDER)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        Ui.dp(this@MainActivity, 1)
                    ).apply { topMargin = Ui.dp(this@MainActivity, 10) }
                }
            )
            card.addView(
                Ui.label(
                    this,
                    getString(R.string.live_now_format, MatchFormat.liveInfo(match)),
                    12,
                    bold = true,
                    color = Palette.LIVE_TEXT
                ).apply { marginTop(8, this@MainActivity) }
            )
            if (match.m3u8Url.isNotBlank() || match.iframeUrl.isNotBlank()) {
                val title = getString(R.string.live_watch) + " · " +
                    match.teamA.name + " — " + match.teamB.name
                card.addView(
                    Ui.actionButton(
                        this,
                        getString(R.string.live_watch),
                        R.drawable.ic_play,
                        Palette.YELLOW,
                        Palette.TEXT
                    ) {
                        VideoActivity.start(this, title, match.m3u8Url, match.iframeUrl)
                    }.apply { marginTop(10, this@MainActivity) }
                )
            }
        }
        return card
    }

    private fun teamRow(
        t: Team,
        score: Int? = null,
        showScore: Boolean = false,
        leading: Boolean = false
    ): LinearLayout {
        val row = Ui.horizontal(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(teamBadge(t, 30))
        row.addView(
            Ui.label(this, t.name, 17, bold = leading || !showScore).apply {
                val lp = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
                lp.leftMargin = Ui.dp(this@MainActivity, 10)
                layoutParams = lp
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        if (showScore) {
            row.addView(
                Ui.roundedLabel(
                    this,
                    (score ?: 0).toString(),
                    bg = if (leading) Palette.YELLOW else Palette.CHIP,
                    fg = Palette.TEXT,
                    size = 16,
                    hPad = 11,
                    vPad = 4,
                    radius = 10
                )
            )
        }
        return row
    }

    private fun renderStandings() {
        content.addView(
            header(
                getString(R.string.table_title),
                stage?.label ?: "",
                showBack = false,
                showRefresh = true
            )
        )
        when {
            standingsLoading && standings.isEmpty() -> {
                content.addView(loadingLine(getString(R.string.loading_table)))
            }
            standings.isEmpty() && standingsError != null -> {
                content.addView(
                    errorCard(standingsError!!) { loadStandings() }.apply { marginTop(14, this@MainActivity) }
                )
            }
            standings.isEmpty() -> {
                content.addView(
                    Ui.label(this, getString(R.string.table_empty), 14, color = Palette.TEXT_SECONDARY)
                        .apply { marginTop(20, this@MainActivity); gravity = Gravity.CENTER }
                )
            }
            else -> {
                content.addView(standingsTable().apply { marginTop(14, this@MainActivity) })
                content.addView(
                    Ui.label(this, getString(R.string.table_legend), 11, color = Palette.TEXT_SECONDARY)
                        .apply { marginTop(10, this@MainActivity); gravity = Gravity.CENTER }
                )
            }
        }
    }

    private fun standingsTable(): LinearLayout {
        val card = Ui.vertical(this).apply {
            background = Ui.cardBackground(this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 1).toFloat()
            val p = Ui.dp(this@MainActivity, 8)
            setPadding(p, p, p, p)
        }
        card.addView(standingsRowView(null, highlighted = false))
        standings.forEach { row ->
            card.addView(standingsRowView(row, highlighted = row.id == team?.id))
        }
        return card
    }

    private fun standingsRowView(row: StandingRow?, highlighted: Boolean): LinearLayout {
        val isHeader = row == null
        val rowView = Ui.horizontal(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            val h = Ui.dp(this@MainActivity, 6)
            val v = Ui.dp(this@MainActivity, if (isHeader) 6 else 7)
            setPadding(h, v, h, v)
            if (highlighted) {
                background = Ui.rounded(this@MainActivity, Palette.YELLOW_SOFT, 12)
            }
        }
        val numColor = if (isHeader) Palette.TEXT_SECONDARY else Palette.TEXT
        val numSize = if (isHeader) 11 else 12

        fun num(
            text: String,
            widthDp: Int,
            bold: Boolean = false,
            color: Int = numColor,
            size: Int = numSize
        ): TextView = Ui.label(this, text, size, bold = bold || isHeader, color = color).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@MainActivity, widthDp),
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        rowView.addView(num(if (isHeader) "№" else row!!.rank.toString(), 26))
        if (isHeader) {
            rowView.addView(
                Ui.label(this, "Команда", 11, bold = true, color = Palette.TEXT_SECONDARY).apply {
                    val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    lp.leftMargin = Ui.dp(this@MainActivity, 4)
                    layoutParams = lp
                }
            )
        } else {
            val r = row!!
            val teamRow = Ui.horizontal(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    leftMargin = Ui.dp(this@MainActivity, 2)
                }
            }
            teamRow.addView(
                teamBadge(Team(r.id, r.name, r.location, r.image), 24, highlight = highlighted)
            )
            teamRow.addView(
                Ui.label(this, r.name, 13, bold = highlighted).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { leftMargin = Ui.dp(this@MainActivity, 6) }
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
            )
            rowView.addView(teamRow)
        }

        if (isHeader) {
            rowView.addView(num(getString(R.string.table_col_games), 26))
            rowView.addView(num(getString(R.string.table_col_wins), 26))
            rowView.addView(num(getString(R.string.table_col_losses), 26))
            rowView.addView(num(getString(R.string.table_col_goals), 52))
            rowView.addView(num(getString(R.string.table_col_points), 32))
        } else {
            val r = row!!
            rowView.addView(num(r.gp.toString(), 26))
            rowView.addView(num((r.w + r.otw + r.sow).toString(), 26))
            rowView.addView(num((r.l + r.otl + r.sol).toString(), 26))
            rowView.addView(num("${r.gf}-${r.ga}", 52, size = 11))
            rowView.addView(num(r.pts.toString(), 32, bold = true, color = Palette.TEXT, size = 13))
        }
        return rowView
    }

    private fun renderHistory() {
        content.addView(
            header(
                getString(R.string.history_title),
                getString(R.string.history_subtitle),
                showBack = false,
                showRefresh = true
            )
        )
        when {
            historyLoading && history.isEmpty() -> {
                content.addView(loadingLine(getString(R.string.loading_history)))
            }
            history.isEmpty() && historyError != null -> {
                content.addView(
                    errorCard(historyError!!) { loadHistory() }.apply { marginTop(14, this@MainActivity) }
                )
            }
            history.isEmpty() -> {
                content.addView(
                    Ui.label(this, getString(R.string.history_empty), 14, color = Palette.TEXT_SECONDARY)
                        .apply { marginTop(20, this@MainActivity); gravity = Gravity.CENTER }
                )
            }
            else -> {
                history.forEach { m ->
                    content.addView(historyCard(m).apply { marginTop(10, this@MainActivity) })
                }
            }
        }
    }

    private fun historyCard(m: Match): LinearLayout {
        val currentTeam = team ?: return Ui.vertical(this)
        val start = Instant.ofEpochMilli(m.startAt).atZone(ZoneId.systemDefault())
        val result = MatchFormat.resultText(m, currentTeam.id)
        val card = Ui.vertical(this).apply {
            background = Ui.cardBackground(this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 1).toFloat()
            val p = Ui.dp(this@MainActivity, 14)
            setPadding(p, p, p, p)
            isClickable = true
            setOnClickListener {
                startActivity(
                    Intent(this@MainActivity, MatchDetailActivity::class.java)
                        .putExtra(MatchDetailActivity.EXTRA_EVENT_ID, m.id)
                        .putExtra(MatchDetailActivity.EXTRA_TEAM_ID, currentTeam.id)
                )
            }
        }
        val top = Ui.horizontal(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(
            Ui.label(
                this,
                MatchFormat.dateWithYear(start.toLocalDate()) + ", " + MatchFormat.time(m),
                13,
                bold = true
            ).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        if (result != null) {
            val win = result == "Победа"
            top.addView(
                Ui.roundedLabel(
                    this,
                    result,
                    if (win) Palette.HOME_BG else Palette.LIVE_BG,
                    if (win) Palette.HOME_TEXT else Palette.LIVE_TEXT,
                    size = 11,
                    hPad = 9,
                    vPad = 5,
                    radius = 9
                )
            )
        }
        card.addView(top)

        card.addView(
            Ui.label(
                this,
                MatchFormat.venueText(m, currentTeam),
                11,
                bold = true,
                color = Palette.TEXT_SECONDARY
            ).apply {
                background = Ui.rounded(this@MainActivity, Palette.CHIP, 9)
                val h = Ui.dp(this@MainActivity, 8)
                val v = Ui.dp(this@MainActivity, 4)
                setPadding(h, v, h, v)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = Ui.dp(this@MainActivity, 8)
                layoutParams = lp
            }
        )

        val leadA = (m.scoreA ?: 0) > (m.scoreB ?: 0)
        val leadB = (m.scoreB ?: 0) > (m.scoreA ?: 0)
        card.addView(
            teamRow(m.teamA, score = m.scoreA, showScore = true, leading = leadA)
                .apply { marginTop(12, this@MainActivity) }
        )
        card.addView(
            teamRow(m.teamB, score = m.scoreB, showScore = true, leading = leadB)
                .apply { marginTop(8, this@MainActivity) }
        )
        return card
    }

    private fun renderNews() {
        val currentTeam = team
        content.addView(
            header(
                getString(R.string.news_title),
                currentTeam?.name ?: "",
                showBack = false,
                showRefresh = true
            )
        )
        when {
            newsLoading && news.isEmpty() -> {
                content.addView(loadingLine(getString(R.string.loading_news)))
            }
            news.isEmpty() && newsError != null -> {
                content.addView(
                    errorCard(newsError!!) { loadNews() }.apply { marginTop(14, this@MainActivity) }
                )
            }
            news.isEmpty() -> {
                content.addView(
                    Ui.label(this, getString(R.string.news_empty), 14, color = Palette.TEXT_SECONDARY)
                        .apply { marginTop(20, this@MainActivity); gravity = Gravity.CENTER }
                )
            }
            else -> {
                news.forEach { item ->
                    content.addView(newsCard(item).apply { marginTop(12, this@MainActivity) })
                }
            }
        }
    }

    private fun newsCard(item: NewsItem): LinearLayout {
        val card = Ui.vertical(this).apply {
            background = Ui.cardBackground(this@MainActivity, radius = 18)
            elevation = Ui.dp(this@MainActivity, 1).toFloat()
            clipToOutline = true
            isClickable = true
            setOnClickListener { NewsActivity.start(this@MainActivity, item) }
        }
        if (item.image.isNotBlank()) {
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    Ui.dp(this@MainActivity, 170)
                )
                setBackgroundColor(Palette.CHIP)
                contentDescription = null
            }
            RemoteImages.load(item.image, image) { image.visibility = View.GONE }
            card.addView(image)
        }
        val texts = Ui.vertical(this).apply {
            val p = Ui.dp(this@MainActivity, 14)
            setPadding(p, p, p, p)
        }
        texts.addView(
            Ui.label(this, item.title, 16, bold = true).apply {
                maxLines = 5
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        texts.addView(
            Ui.label(this, MatchFormat.newsDate(item.date), 12, color = Palette.TEXT_SECONDARY)
                .apply { marginTop(8, this@MainActivity) }
        )
        card.addView(texts)
        return card
    }

    private fun updateBanner() {
        val info = updateInfo ?: return
        val p = Ui.dp(this, 12)
        val card = Ui.horizontal(this).apply {
            background = Ui.rounded(this@MainActivity, Palette.YELLOW_SOFT, 16)
            setPadding(p, p, p, p)
            gravity = Gravity.CENTER_VERTICAL
        }
        val texts = Ui.vertical(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(
            Ui.label(this, getString(R.string.update_available, info.version), 14, bold = true)
        )
        texts.addView(
            Ui.label(this, getString(R.string.update_hint), 12, color = Palette.TEXT_SECONDARY)
                .apply { marginTop(2, this@MainActivity) }
        )
        card.addView(texts)
        val gap = Ui.dp(this, 8)
        card.addView(
            Ui.roundedLabel(
                this,
                getString(R.string.update_download),
                Palette.YELLOW,
                size = 13,
                hPad = 12,
                vPad = 8,
                radius = 12
            ).apply {
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.leftMargin = gap
                layoutParams = lp
                isClickable = true
                setOnClickListener {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.url))) }
                }
            }
        )
        card.addView(
            Ui.label(this, "✕", 14, bold = true, color = Palette.TEXT_SECONDARY).apply {
                contentDescription = getString(R.string.update_dismiss)
                val h = Ui.dp(this@MainActivity, 10)
                setPadding(h, h, h, h)
                isClickable = true
                setOnClickListener {
                    UpdateChecker.dismiss(this@MainActivity, info.version)
                    updateInfo = null
                    render()
                }
            }
        )
        content.addView(card)
        (card.layoutParams as LinearLayout.LayoutParams).bottomMargin = Ui.dp(this, 12)
    }

    private fun checkForUpdates() {
        if (!UpdateChecker.isCheckDue(this)) return
        executor.execute {
            UpdateChecker.fetchLatest(this)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                val fresh = UpdateChecker.cachedUpdate(this)
                if (fresh != null && fresh != updateInfo) {
                    updateInfo = fresh
                    if (!pickerMode) render()
                }
            }
        }
    }

    private fun formatDate(date: LocalDate): String {
        val fmt = DateTimeFormatter.ofPattern("d MMM", Locale("ru", "RU"))
        return date.format(fmt).replace(".", "")
    }

    private fun updateCountdowns() {
        if (countdownRefs.isEmpty()) return
        val now = System.currentTimeMillis()
        countdownRefs.forEach { (view, startAt) ->
            view.text = MatchFormat.countdown(startAt, now) ?: getString(R.string.countdown_soon)
        }
    }

    private fun errorCard(message: String, onRetry: () -> Unit): LinearLayout {
        val p = Ui.dp(this, 16)
        val card = Ui.vertical(this).apply {
            background = Ui.cardBackground(this@MainActivity)
            setPadding(p, p, p, p)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        card.addView(Ui.label(this, message, 14, color = Palette.TEXT_SECONDARY).apply {
            gravity = Gravity.CENTER
        })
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
                marginTop(12, this@MainActivity)
                isClickable = true
                setOnClickListener { onRetry() }
            }
        )
        return card
    }

    // ---------- Actions ----------

    private fun openPicker() {
        pickerMode = true
        errorMessage = null
        render()
        if (!teamsLoaded || teams.isEmpty()) loadTeams()
    }

    private fun selectTeam(t: Team) {
        MatchStore.saveTeam(this, t)
        MatchStore.setWidgetIndex(this, 0)
        MatchStore.setWidgetMatchId(this, 0L)
        MatchStore.saveHistory(this, emptyList())
        MatchStore.saveNews(this, emptyList())
        team = t
        matches = emptyList()
        history = emptyList()
        historyLoaded = false
        historyError = null
        news = emptyList()
        newsLoaded = false
        newsError = null
        newsForTeamId = 0
        pickerMode = false
        tab = Tab.HOME
        matchFilter = MatchFilter.ALL
        errorMessage = null
        ReminderScheduler.reschedule(this, emptyList())
        scroll.scrollTo(0, 0)
        render()
        loadHome()
    }

    private fun refreshCurrentTab() {
        if (pickerMode) {
            loadTeams()
            return
        }
        when (tab) {
            Tab.HOME -> if (team != null) loadHome()
            Tab.TABLE -> loadStandings()
            Tab.HISTORY -> if (team != null) loadHistory()
            Tab.NEWS -> if (team != null) loadNews()
        }
    }

    private fun loadTeams() {
        if (loading) return
        loading = true
        errorMessage = null
        render()
        executor.execute {
            val result = runCatching { KhlApi.fetchTeams() }
            mainHandler.post {
                loading = false
                result.onSuccess {
                    teams = it
                    teamsLoaded = true
                    errorMessage = null
                }.onFailure {
                    if (teams.isEmpty()) errorMessage = getString(R.string.error_teams)
                }
                render()
            }
        }
    }

    private fun loadHome() {
        val currentTeam = team ?: return
        if (loading) return
        loading = true
        errorMessage = null
        if (matches.isEmpty()) renderIfTab(Tab.HOME) else renderIfTab(Tab.HOME)
        val teamId = currentTeam.id
        executor.execute {
            runCatching { KhlApi.fetchCurrentStage() }.onSuccess { fresh ->
                stage = fresh
                MatchStore.saveStage(this, fresh)
            }
            val result = runCatching { KhlApi.fetchMatches(teamId) }
            mainHandler.post {
                if (team?.id != teamId) {
                    loading = false
                    return@post
                }
                loading = false
                result.onSuccess { list ->
                    matches = list
                    MatchStore.saveMatches(this, list)
                    errorMessage = null
                    ReminderScheduler.reschedule(this, list)
                }.onFailure {
                    if (matches.isEmpty()) errorMessage = getString(R.string.error_matches)
                }
                lastRefreshAt = System.currentTimeMillis()
                renderIfTab(Tab.HOME)
            }
        }
    }

    private fun refreshMatches() {
        loadHome()
    }

    private fun loadStandings() {
        if (standingsLoading) return
        standingsLoading = true
        standingsError = null
        if (standings.isEmpty()) renderIfTab(Tab.TABLE)
        val cachedStage = stage
        executor.execute {
            val result = runCatching {
                val freshStage = runCatching { KhlApi.fetchCurrentStage() }.getOrNull() ?: cachedStage
                ?: throw IllegalStateException("No stage")
                val rows = KhlApi.fetchStandings(freshStage)
                freshStage to rows
            }
            mainHandler.post {
                standingsLoading = false
                result.onSuccess { (freshStage, rows) ->
                    stage = freshStage
                    MatchStore.saveStage(this, freshStage)
                    standings = rows
                    MatchStore.saveStandings(this, rows)
                    standingsLoaded = true
                    standingsError = null
                }.onFailure {
                    if (standings.isEmpty()) standingsError = getString(R.string.error_table)
                }
                lastRefreshAt = System.currentTimeMillis()
                renderIfTab(Tab.TABLE)
            }
        }
    }

    private fun loadHistory() {
        val currentTeam = team ?: return
        if (historyLoading) return
        historyLoading = true
        historyError = null
        if (history.isEmpty()) renderIfTab(Tab.HISTORY)
        val teamId = currentTeam.id
        executor.execute {
            val result = runCatching { KhlApi.fetchHistory(teamId) }
            mainHandler.post {
                if (team?.id != teamId) {
                    historyLoading = false
                    return@post
                }
                historyLoading = false
                result.onSuccess { list ->
                    history = list
                    MatchStore.saveHistory(this, list)
                    historyLoaded = true
                    historyError = null
                }.onFailure {
                    if (history.isEmpty()) historyError = getString(R.string.error_history)
                }
                lastRefreshAt = System.currentTimeMillis()
                renderIfTab(Tab.HISTORY)
            }
        }
    }

    private fun loadNews() {
        val currentTeam = team ?: return
        if (newsLoading) return
        newsLoading = true
        newsError = null
        if (news.isEmpty()) renderIfTab(Tab.NEWS)
        val teamId = currentTeam.id
        executor.execute {
            val result = runCatching { KhlApi.fetchNews(teamId) }
            mainHandler.post {
                if (team?.id != teamId) {
                    newsLoading = false
                    return@post
                }
                newsLoading = false
                result.onSuccess { list ->
                    news = list
                    newsForTeamId = teamId
                    newsLoaded = true
                    newsError = null
                    MatchStore.saveNews(this, list)
                }.onFailure {
                    if (news.isEmpty()) newsError = getString(R.string.error_news)
                }
                lastRefreshAt = System.currentTimeMillis()
                renderIfTab(Tab.NEWS)
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 42)
        }
    }
}
