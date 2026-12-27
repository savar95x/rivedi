package dev.savar.rivedi

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The tab bar's own icons (1.0.8): a book, a bookmark and rewind, drawn as one 1.5-unit line with round ends on a
 * 24-unit grid, about three quarters the weight of Material's (the owner found those too heavy). Each has a filled
 * twin with the same outline for the open tab, so choosing one lights it up without its shape changing.
 */
internal object TabIcons {
    private const val LINE = 1.5f

    // An open book: two pages meeting at a spine, the outer edges a little higher than the middle.
    private const val PAGE_LEFT = "M12 7.1C10.3 5.8 7.9 5.1 4.6 5.05C4.1 5.05 3.75 5.4 3.75 5.9V17.3C3.75 17.8 4.1 18.15 4.6 18.15C7.9 18.2 10.3 18.8 12 20"
    private const val PAGE_RIGHT = "M12 7.1C13.7 5.8 16.1 5.1 19.4 5.05C19.9 5.05 20.25 5.4 20.25 5.9V17.3C20.25 17.8 19.9 18.15 19.4 18.15C16.1 18.2 13.7 18.8 12 20"
    private const val SPINE = "M12 7.1V20"
    private const val BOOKMARK = "M8.3 4H15.7C16.95 4 17.75 4.8 17.75 6.05V19.3C17.75 19.95 17.05 20.3 16.55 19.9L12 16.45L7.45 19.9C6.95 20.3 6.25 19.95 6.25 19.3V6.05C6.25 4.8 7.05 4 8.3 4Z"
    private const val BACK_ONE = "M11.4 7.6V16.4C11.4 17.05 10.7 17.4 10.2 17L3.95 12.6C3.5 12.3 3.5 11.7 3.95 11.4L10.2 7C10.7 6.6 11.4 6.95 11.4 7.6Z"
    private const val BACK_TWO = "M20.4 7.6V16.4C20.4 17.05 19.7 17.4 19.2 17L12.95 12.6C12.5 12.3 12.5 11.7 12.95 11.4L19.2 7C19.7 6.6 20.4 6.95 20.4 7.6Z"

    val Diary = icon("Diary", lines = listOf(PAGE_LEFT, PAGE_RIGHT, SPINE))
    // Filled page by page, the spine left clear between them so it still reads as a book.
    val DiaryOpen = icon(
        "DiaryOpen",
        fills = listOf(
            "M10.75 7.25C9.2 6.35 7.2 5.85 4.6 5.8C4.55 5.8 4.5 5.85 4.5 5.9V17.3C4.5 17.35 4.55 17.4 4.6 17.4C7.2 17.45 9.2 17.9 10.75 18.65Z",
            "M13.25 7.25C14.8 6.35 16.8 5.85 19.4 5.8C19.45 5.8 19.5 5.85 19.5 5.9V17.3C19.5 17.35 19.45 17.4 19.4 17.4C16.8 17.45 14.8 17.9 13.25 18.65Z",
        ),
    )
    val Watchlist = icon("Watchlist", lines = listOf(BOOKMARK))
    val WatchlistOpen = icon("WatchlistOpen", fills = listOf(BOOKMARK))
    val Rewind = icon("Rewind", lines = listOf(BACK_ONE, BACK_TWO))
    val RewindOpen = icon("RewindOpen", fills = listOf(BACK_ONE, BACK_TWO))

    /** Rewind's two arrows, left then right, each with its filled twin: the bar moves them one after the other. */
    val RewindArrows = listOf(BACK_ONE, BACK_TWO).map { icon("RewindArrow", lines = listOf(it)) to icon("RewindArrowOpen", fills = listOf(it)) }

    /** Drawn in black: the bar tints them. A filled shape keeps the line around it, so both twins are the same size. */
    private fun icon(name: String, lines: List<String> = emptyList(), fills: List<String> = emptyList()): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            val ink = SolidColor(Color.Black)
            (lines + fills).forEach { d ->
                addPath(
                    PathParser().parsePathString(d).toNodes(),
                    fill = if (d in fills) ink else null,
                    stroke = ink,
                    strokeLineWidth = LINE,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
}
