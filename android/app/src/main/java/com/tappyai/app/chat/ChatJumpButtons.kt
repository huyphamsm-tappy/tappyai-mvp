package com.tappyai.app.chat

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tappyai.app.R

/**
 * iOS `ChatScrollMarks` + `jumpButtons`: the up arrow of the chat (jump to the first row) is shown only while that row is off screen, the down
 * arrow (jump to the last row) only while the last row is. 30 dp circle (82 % opaque; touch target 44 dp) on the surface colour with a 1 dp border, bottom-right, 16 dp from the edges.
 */
@Composable
internal fun ChatJumpButtons(
    canScrollUp: Boolean,
    canScrollDown: Boolean,
    onTop: () -> Unit,
    onBottom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (canScrollUp) JumpButton(Icons.Filled.KeyboardArrowUp, stringResource(R.string.chat_jump_top), "chat-jump-top", onTop)
        if (canScrollDown) JumpButton(Icons.Filled.KeyboardArrowDown, stringResource(R.string.chat_jump_bottom), "chat-jump-bottom", onBottom)
    }
}

@Composable
private fun JumpButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    // iOS 9e8114c: the circle is 30 dp and 82 % opaque so it does not cover the last words of a line; the touch target stays 44 dp.
    Box(
        modifier = Modifier
            .size(44.dp)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .alpha(0.82f)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
    }
}
