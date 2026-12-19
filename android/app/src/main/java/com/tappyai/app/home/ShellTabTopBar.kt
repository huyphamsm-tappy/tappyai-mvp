package com.tappyai.app.home

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tappyai.app.R
import com.tappyai.app.notifications.UnreadBadge

/**
 * Pure: does the shared top bar draw the bell? iOS `PlaceholderShellView`: `tab != .explore && session.state.isAuthenticated`.
 * A visitor has no inbox, and Explore has no shared bar at all (it draws its own three tabs and the "+").
 */
internal fun shellTopBarShowsBell(tab: HomeTab, signedIn: Boolean): Boolean = tab != HomeTab.Explore && signedIn

/** Pure: which tabs wear the shared bar - iOS: every tab except Explore. */
internal fun shellTopBarApplies(tab: HomeTab): Boolean = tab != HomeTab.Explore

/**
 * The ONE top bar of Home, Chat, Deals and Tôi (owner direction 30/11, iOS `PlaceholderShellView` toolbar): the account
 * person icon at the start, the tab's name centred, and - signed in only - the notification bell at the end, with the
 * unread count; the bell opens the Inbox directly. No logo, no theme switch (it is in Settings > Giao diện) and no
 * search (it is the "Tìm người dùng" row in Tôi) any more.
 *
 * A visitor sees the outlined person (iOS `person.crop.circle`) and a tap asks to sign in; a signed-in person sees the
 * filled one and a tap opens Tôi (iOS shows a sign-out sheet there; Android keeps sign-out in Settings).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShellTabTopBar(
    title: String,
    tab: HomeTab,
    signedIn: Boolean,
    unreadCount: Int,
    onAccount: () -> Unit,
    onNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    /** iOS Chat toolbar (trailing, before the bell): «Cuộc trò chuyện mới» (square.and.pencil) and «Lịch sử trò chuyện» (clock.arrow.circlepath). Null = not drawn. */
    onNewChat: (() -> Unit)? = null,
    onHistory: (() -> Unit)? = null,
) {
    CenterAlignedTopAppBar(
        modifier = modifier,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        navigationIcon = {
            IconButton(onClick = onAccount) {
                Icon(
                    imageVector = if (signedIn) Icons.Filled.AccountCircle else Icons.Outlined.AccountCircle,
                    contentDescription = stringResource(R.string.profile_menu_account),
                )
            }
        },
        actions = {
            if (tab == HomeTab.Chat && onNewChat != null) {
                IconButton(onClick = onNewChat) {
                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.chat_new_conversation))
                }
            }
            if (tab == HomeTab.Chat && onHistory != null) {
                IconButton(onClick = onHistory) {
                    Icon(Icons.Filled.History, contentDescription = stringResource(R.string.history_title))
                }
            }
            if (shellTopBarShowsBell(tab, signedIn)) {
                IconButton(onClick = onNotifications) {
                    Box {
                        Icon(
                            imageVector = Icons.Filled.Notifications,
                            contentDescription = stringResource(R.string.home_v3_notifications),
                        )
                        UnreadBadge(count = unreadCount)
                    }
                }
            }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}
