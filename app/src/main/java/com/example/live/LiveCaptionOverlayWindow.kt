package com.example.live

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.MainActivity
import kotlin.math.abs

/**
 * Custom ScrollView capped to a dynamic max height so the floating overlay stays
 * compact when idle/short and smoothly scrollable once captions accumulate.
 */
private class MaxHeightScrollView(
    context: Context,
    var maxHeightPx: Int
) : ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cappedHeightSpec = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, cappedHeightSpec)
    }
}

/**
 * System-wide floating Live Caption style window rendered via [WindowManager]
 * on top of video apps such as YouTube and Weverse.
 *
 * - Header area handles smooth dragging and tap-to-expand controls.
 * - Caption body is a scrollable [ScrollView] showing past & live captions
 *   with smart auto-scroll and a quick "最新へ" jump pill when scrolled up.
 */
class LiveCaptionOverlayWindow(
    private val context: Context,
    private val onStopRequested: () -> Unit,
    private val onHideRequested: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var statusDot: View? = null
    private var badgeText: TextView? = null
    private var scrollView: MaxHeightScrollView? = null
    private var transcriptContainer: LinearLayout? = null
    private var jumpLatestPill: TextView? = null
    private var controlsRow: LinearLayout? = null
    private var heightToggleChip: TextView? = null

    private var isExpanded = false
    private var isTallHeight = false
    private var currentFontSizeSp = 15f
    private var userScrolledUp = false

    // Dirty-tracking to avoid rebuilding caption views or resetting scroll on RMS ticks
    private var lastRenderedKey: String = ""

    val isShowing: Boolean
        get() = rootView != null

    fun show(initialState: LiveCaptionState, fontSizeSp: Float) {
        currentFontSizeSp = fontSizeSp.coerceIn(12f, 24f)
        mainHandler.post {
            if (!Settings.canDrawOverlays(context)) {
                Log.w(TAG, "Cannot show overlay: SYSTEM_ALERT_WINDOW not granted")
                return@post
            }
            if (rootView != null) {
                updateInternal(initialState, forceRebuild = false)
                return@post
            }
            try {
                lastRenderedKey = ""
                userScrolledUp = false
                val (view, params) = buildOverlayView()
                rootView = view
                layoutParams = params
                windowManager.addView(view, params)
                updateInternal(initialState, forceRebuild = true)
                LiveCaptionSessionManager.updateOverlayVisible(true)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to add overlay window", e)
                rootView = null
                layoutParams = null
                LiveCaptionSessionManager.updateOverlayVisible(false)
            }
        }
    }

    fun update(state: LiveCaptionState) {
        mainHandler.post {
            if (rootView != null) {
                updateInternal(state, forceRebuild = false)
            }
        }
    }

    fun setFontSize(fontSizeSp: Float) {
        currentFontSizeSp = fontSizeSp.coerceIn(12f, 24f)
        mainHandler.post {
            lastRenderedKey = ""
            updateInternal(LiveCaptionSessionManager.state.value, forceRebuild = true)
        }
    }

    fun hide() {
        mainHandler.post {
            val view = rootView ?: return@post
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
                try {
                    windowManager.removeView(view)
                } catch (_: Exception) {
                }
            }
            rootView = null
            layoutParams = null
            statusDot = null
            badgeText = null
            scrollView = null
            transcriptContainer = null
            jumpLatestPill = null
            controlsRow = null
            heightToggleChip = null
            lastRenderedKey = ""
            userScrolledUp = false
            LiveCaptionSessionManager.updateOverlayVisible(false)
        }
    }

    private fun updateInternal(state: LiveCaptionState, forceRebuild: Boolean) {
        val dotDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                when {
                    state.errorMessage != null -> Color.parseColor("#FF6B7A")
                    state.isRunning -> Color.parseColor("#2DE2C6")
                    else -> Color.parseColor("#6B768E")
                }
            )
        }
        statusDot?.background = dotDrawable
        val modeSuffix = if (state.transcriptionOnly) " • 原文のみ" else ""
        badgeText?.text = "${state.aiEngine.badge} • ${state.captureMode.label}$modeSuffix"

        val visibleEntries = state.entries.takeLast(MAX_OVERLAY_ENTRIES)
        val lastEntryId = visibleEntries.lastOrNull()?.id ?: 0L
        val partial = state.partialOriginal.trim()
        val waitingMsg = state.statusMessage.ifBlank { "音声を待機中…動画を再生してください" }
        val renderKey = "${visibleEntries.size}|$lastEntryId|$partial|${state.transcriptionOnly}|$currentFontSizeSp|${state.latestOriginal}|${state.latestTranslated}|$waitingMsg"

        if (!forceRebuild && renderKey == lastRenderedKey) {
            return
        }
        lastRenderedKey = renderKey

        val container = transcriptContainer ?: return
        val sv = scrollView ?: return

        container.removeAllViews()

        if (visibleEntries.isEmpty() && partial.isBlank()) {
            val placeholder = state.latestOriginal.ifBlank { waitingMsg }
            val tv = TextView(context).apply {
                text = placeholder
                setTextSize(TypedValue.COMPLEX_UNIT_SP, (currentFontSizeSp * 0.92f).coerceAtLeast(12f))
                setTextColor(Color.parseColor("#C2CEE2"))
                setLineSpacing(dp(2).toFloat(), 1.08f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            container.addView(tv)
            jumpLatestPill?.visibility = View.GONE
            return
        }

        visibleEntries.forEachIndexed { index, entry ->
            val isLatest = index == visibleEntries.lastIndex && partial.isBlank()
            val entryLayout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index > 0) topMargin = dp(8)
                }
            }

            if (entry.originalText.isNotBlank()) {
                val origTv = TextView(context).apply {
                    text = entry.originalText.trim()
                    val sizeSp = if (isLatest) {
                        if (state.transcriptionOnly) currentFontSizeSp else (currentFontSizeSp * 0.90f).coerceAtLeast(11f)
                    } else {
                        (currentFontSizeSp * 0.84f).coerceAtLeast(11f)
                    }
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
                    setTextColor(
                        if (isLatest) Color.WHITE else Color.parseColor("#B8C4D8")
                    )
                    if (state.transcriptionOnly && isLatest) {
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    setLineSpacing(dp(2).toFloat(), 1.06f)
                }
                entryLayout.addView(origTv)
            }

            if (!state.transcriptionOnly &&
                entry.translatedText.isNotBlank() &&
                entry.translatedText.trim() != entry.originalText.trim()
            ) {
                val transTv = TextView(context).apply {
                    text = entry.translatedText.trim()
                    val sizeSp = if (isLatest) currentFontSizeSp else (currentFontSizeSp * 0.88f).coerceAtLeast(11f)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
                    setTextColor(
                        if (isLatest) Color.parseColor("#FFBE55") else Color.parseColor("#CCA45A")
                    )
                    typeface = Typeface.create(
                        Typeface.DEFAULT,
                        if (isLatest) Typeface.BOLD else Typeface.NORMAL
                    )
                    setLineSpacing(dp(2).toFloat(), 1.06f)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(2)
                    }
                }
                entryLayout.addView(transTv)
            }

            if (index < visibleEntries.lastIndex || partial.isNotBlank()) {
                val divider = View(context).apply {
                    setBackgroundColor(Color.parseColor("#1FFFFFFF"))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(1)
                    ).apply {
                        topMargin = dp(7)
                    }
                }
                entryLayout.addView(divider)
            }

            container.addView(entryLayout)
        }

        if (partial.isNotBlank()) {
            val partialTv = TextView(context).apply {
                text = partial
                setTextSize(TypedValue.COMPLEX_UNIT_SP, currentFontSizeSp)
                setTextColor(Color.parseColor("#9CF6E6"))
                setTypeface(null, Typeface.ITALIC)
                setLineSpacing(dp(2).toFloat(), 1.06f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (visibleEntries.isNotEmpty()) topMargin = dp(6)
                }
            }
            container.addView(partialTv)
        }

        sv.post {
            if (!userScrolledUp) {
                sv.fullScroll(View.FOCUS_DOWN)
                jumpLatestPill?.visibility = View.GONE
            } else {
                jumpLatestPill?.visibility = View.VISIBLE
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildOverlayView(): Pair<View, WindowManager.LayoutParams> {
        val metrics = context.resources.displayMetrics
        val targetWidth = (metrics.widthPixels * 0.92f).toInt().coerceAtMost(dp(560))

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            targetWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = (metrics.heightPixels * 0.62f).toInt()
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(12))
            val baseGlass = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#CC142033"),
                    Color.parseColor("#DC0A111D")
                )
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#66FFFFFF"))
            }
            val topSheen = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#2AFFFFFF"),
                    Color.parseColor("#00FFFFFF")
                )
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(23).toFloat()
            }
            background = LayerDrawable(arrayOf(baseGlass, topSheen)).apply {
                setLayerInset(1, dp(1), dp(1), dp(1), dp(18))
            }
            elevation = dp(14).toFloat()
        }

        // Dedicated drag/expand header so the caption area below can scroll freely!
        val headerArea = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val handlePill = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(6)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(99).toFloat()
                setColor(Color.parseColor("#77FFFFFF"))
            }
        }
        headerArea.addView(handlePill)

        val statusRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val dot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(7), dp(7)).apply {
                marginEnd = dp(6)
            }
        }
        val badge = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTextColor(Color.parseColor("#A8B6CE"))
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val hintLabel = TextView(context).apply {
            text = "移動・操作"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTextColor(Color.parseColor("#7D8CA8"))
        }
        statusRow.addView(dot)
        statusRow.addView(badge)
        statusRow.addView(hintLabel)
        headerArea.addView(statusRow)
        container.addView(headerArea)

        // Scrollable caption history container + floating "↓ 最新へ" pill
        val scrollWrapper = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val sv = MaxHeightScrollView(context, if (isTallHeight) dp(300) else dp(170)).apply {
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val entriesLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), dp(6), dp(8))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        sv.addView(entriesLayout)
        scrollWrapper.addView(sv)

        val jumpPill = TextView(context).apply {
            text = "↓ 最新へ"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.parseColor("#041E1A"))
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(11), dp(5), dp(11), dp(5))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(99).toFloat()
                setColor(Color.parseColor("#E62DE2C6"))
                setStroke(dp(1), Color.parseColor("#66FFFFFF"))
            }
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply {
                bottomMargin = dp(4)
                marginEnd = dp(4)
            }
            setOnClickListener {
                userScrolledUp = false
                sv.fullScroll(View.FOCUS_DOWN)
                visibility = View.GONE
            }
        }
        scrollWrapper.addView(jumpPill)
        container.addView(scrollWrapper)

        sv.viewTreeObserver.addOnScrollChangedListener {
            val child = entriesLayout
            val bottomDiff = child.bottom - (sv.height + sv.scrollY)
            val nearBottom = bottomDiff <= dp(24)
            userScrolledUp = !nearBottom && child.height > sv.height
            jumpPill.visibility = if (userScrolledUp) View.VISIBLE else View.GONE
        }

        // Expandable controls row
        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = if (isExpanded) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }

        controls.addView(createChipButton("A-", Color.parseColor("#2EFFFFFF"), Color.WHITE) {
            setFontSize(currentFontSizeSp - 2f)
        })
        controls.addView(createSpacer(dp(5)))
        controls.addView(createChipButton("A+", Color.parseColor("#2EFFFFFF"), Color.WHITE) {
            setFontSize(currentFontSizeSp + 2f)
        })
        controls.addView(createSpacer(dp(5)))
        val heightBtn = createChipButton(
            if (isTallHeight) "標準" else "拡大",
            Color.parseColor("#2EFFFFFF"),
            Color.WHITE
        ) {
            isTallHeight = !isTallHeight
            sv.maxHeightPx = if (isTallHeight) dp(300) else dp(170)
            sv.requestLayout()
            heightToggleChip?.text = if (isTallHeight) "標準" else "拡大"
        }
        heightToggleChip = heightBtn
        controls.addView(heightBtn)
        controls.addView(createSpacer(dp(5)))
        controls.addView(createChipButton("アプリ", Color.parseColor("#382DE2C6"), Color.parseColor("#73F5DE")) {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            context.startActivity(openIntent)
        })
        controls.addView(createSpacer(dp(5)))
        controls.addView(createChipButton("隠す", Color.parseColor("#2EFFFFFF"), Color.parseColor("#E6ECF8")) {
            onHideRequested()
        })
        controls.addView(createSpacer(dp(5)))
        controls.addView(createChipButton("停止", Color.parseColor("#44FF6B7A"), Color.parseColor("#FF99A4")) {
            onStopRequested()
        })

        container.addView(controls)

        // Header drag + tap-to-expand handler (leaves ScrollView touch events completely unhindered)
        var initialX = 0
        var initialY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var isDragging = false

        headerArea.setOnTouchListener { _, event ->
            val p = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = p.x
                    initialY = p.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).toInt()
                    val dy = (event.rawY - touchStartY).toInt()
                    if (!isDragging && (abs(dx) > dp(8) || abs(dy) > dp(8))) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val maxY = (metrics.heightPixels - dp(120)).coerceAtLeast(dp(60))
                        p.x = (initialX + dx).coerceIn(-metrics.widthPixels / 3, metrics.widthPixels / 3)
                        p.y = (initialY + dy).coerceIn(dp(24), maxY)
                        try {
                            windowManager.updateViewLayout(container, p)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        isExpanded = !isExpanded
                        controls.visibility = if (isExpanded) View.VISIBLE else View.GONE
                        hintLabel.text = if (isExpanded) "閉じる" else "移動・操作"
                    }
                    true
                }
                else -> false
            }
        }

        statusDot = dot
        badgeText = badge
        scrollView = sv
        transcriptContainer = entriesLayout
        jumpLatestPill = jumpPill
        controlsRow = controls

        return container to params
    }

    private fun createChipButton(
        label: String,
        bgColor: Int,
        textColor: Int,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(textColor)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minHeight = dp(38)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(99).toFloat()
                setColor(bgColor)
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
        }
    }

    private fun createSpacer(widthPx: Int): View {
        return View(context).apply {
            layoutParams = LinearLayout.LayoutParams(widthPx, 1)
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }

    companion object {
        private const val TAG = "LiveOverlayWindow"
        private const val MAX_OVERLAY_ENTRIES = 80
    }
}
