package com.tappyai.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tappyai.core.designsystem.theme.TappyAITheme
import com.tappyai.core.designsystem.theme.TappyContainers
import com.tappyai.core.designsystem.theme.TappySpacing
import com.tappyai.core.designsystem.theme.TappyWindowWidthClass
import com.tappyai.core.designsystem.theme.currentWindowWidthClass

enum class TappyChatRole { User, Assistant }

/** Web `--interactive` (src/app/globals.css): #0062CC, primary-600. */
private val WebInteractive = Color(0xFF0062CC)

/** iOS `ChatTheme.userBubbleRadius/userBubbleSquareCorner` (web `rounded-br-[4px]`): 18dp corners, the bottom-right one 4dp. */
private val WebUserBubbleShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 4.dp, bottomStart = 18.dp)

/**
 * Chat message bubble (docs/UI_GUIDELINES.md §14) — **layout and styling only**. User messages
 * are right-aligned, filled, width-capped (85% compact / 75% expanded window); assistant
 * messages are left-aligned and may use the full column width for readable long-form content.
 *
 * The message body is a [content] slot rather than a `String`, so the bubble stays ignorant of
 * *how* text is rendered: callers put plain [Text] for user input and [TappyMarkdown] for
 * assistant output. The bubble owns the content color and base text style for each role (via
 * `LocalContentColor`/`ProvideTextStyle`), so the slot content inherits them without the caller
 * repeating them — and Markdown rendering never leaks into this component.
 */
@Composable
fun TappyChatBubble(
    role: TappyChatRole,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        when (role) {
            TappyChatRole.User -> Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .widthIn(max = TappyContainers.content)
                    // iOS `UserBubble`: `Spacer(minLength: Spacing.lg)` = 24 dp kept free on the left; the bubble hugs its text and is never wider
                    // than the rest of the column (a short question is a short bubble).
                    .padding(start = 24.dp)
                    // iOS `UserBubble`: 16 dp / 12 dp padding on #0062CC (web `--interactive`, white text 5.80:1, the same in light and dark;
                    // the Material `primary` of the dark scheme is a pale periwinkle).
                    .background(WebInteractive, WebUserBubbleShape)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                StyledMessageContent(color = Color.White, content = content)
            }

            TappyChatRole.Assistant -> Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .widthIn(max = TappyContainers.content)
                    .fillMaxWidth(),
                    // iOS AssistantBubble: no vertical padding of its own (the list's 24 dp row gap is the only space between answers)
            ) {
                StyledMessageContent(color = MaterialTheme.colorScheme.onSurface, content = content)
            }
        }
    }
}

@Composable
private fun StyledMessageContent(color: androidx.compose.ui.graphics.Color, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides color) {
        ProvideTextStyle(MaterialTheme.typography.bodyLarge) { content() }
    }
}

@TappyComponentPreviews
@Composable
private fun TappyChatBubblePreview() {
    TappyAITheme(dynamicColor = false) {
        Column(modifier = Modifier.padding(TappySpacing.xl)) {
            TappyChatBubble(role = TappyChatRole.User) {
                Text("Quán phở nào ngon gần đây?")
            }
            TappyChatBubble(role = TappyChatRole.Assistant) {
                TappyMarkdown("Gợi ý cho bạn vài **quán phở** được đánh giá cao gần đây…")
            }
        }
    }
}
