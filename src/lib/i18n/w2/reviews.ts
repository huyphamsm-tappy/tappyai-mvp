// i18n dictionary module for the /reviews screen (TikTok-style feed + profile).
// Flat key→string maps, VN original + EN translation. Every key referenced via
// t('reviews.*') in src/app/reviews/page.tsx appears in BOTH vi and en.
// User-generated content (review bodies, place names, usernames, hashtags) is
// never keyed here — only chrome/labels/states.

export const vi: Record<string, string> = {
  // Shared fallbacks
  'reviews.anonymous': 'Ẩn danh',
  'reviews.me': 'Tôi',

  // Feed tabs
  'reviews.tabFollowing': 'Đang follow',
  'reviews.tabForYou': 'Đề xuất',
  'reviews.tabLatest': 'Mới nhất',

  // Action rail
  'reviews.railSave': 'Lưu',
  'reviews.railShare': 'Chia sẻ',
  'reviews.railRepost': 'Đăng lại',
  'reviews.railReposted': 'Đã thêm',
  'reviews.askAboutPlace': 'Hỏi Tappy về chỗ này',
  // Offline. Says what is missing and what to do — never a status code, and never
  // a promise that it will retry by itself.
  'reviews.askOfflineReason': 'Cần có mạng để hỏi Tappy',

  // Like list — the count is its own control, separate from the heart
  'reviews.likeAction': 'Thích',
  'reviews.unlikeAction': 'Bỏ thích',
  'reviews.likesOpen': 'Xem những người đã thích',
  'reviews.likesTitle': 'Lượt thích',
  'reviews.likesEmpty': 'Chưa có ai thích bài viết này',
  'reviews.likesError': 'Không tải được danh sách lượt thích',
  'reviews.likesMore': 'Xem thêm',
  'reviews.likesClose': 'Đóng',

  // Post overflow menu
  'reviews.deletePost': 'Xoá bài',
  'reviews.hidePost': 'Ẩn bài',
  // F-031 — report a review/clip (content_reports intake).
  'reviews.report': 'Báo cáo',
  'reviews.reportThanks': 'Đã gửi báo cáo. Cảm ơn bạn đã giúp giữ cộng đồng an toàn.',
  'reviews.reportFailed': 'Không gửi được báo cáo. Vui lòng thử lại.',
  'reviews.reportReason.spam': 'Spam hoặc lừa đảo',
  'reviews.reportReason.harassment': 'Quấy rối hoặc thù ghét',
  'reviews.reportReason.inappropriate': 'Nội dung không phù hợp',
  'reviews.reportReason.copyright': 'Vi phạm bản quyền',
  'reviews.reportReason.misinformation': 'Thông tin sai lệch',
  'reviews.reportReason.violence': 'Bạo lực hoặc nguy hiểm',
  'reviews.reportReason.other': 'Khác',
  'reviews.deleteConfirmShort': 'Xoá?',

  // Comment sheet
  'reviews.commentsTitle': '{n} bình luận',
  'reviews.commentsLoadError': 'Không thể tải bình luận. Vui lòng thử lại.',
  'reviews.commentsEmpty': 'Chưa có bình luận nào',
  'reviews.commentSendError': 'Không thể đăng bình luận. Vui lòng thử lại.',
  'reviews.commentPlaceholder': 'Thêm bình luận...',
  'reviews.commentEmoji': 'Chọn biểu tượng cảm xúc',
  'reviews.commentSend': 'Đăng',
  'reviews.commentDelete': 'Xóa bình luận',
  'reviews.commentHide': 'Ẩn bình luận',
  'reviews.commentUnhide': 'Hiện lại bình luận',
  'reviews.commentHiddenOwner': 'Bạn đã ẩn bình luận này (chỉ bạn và người viết nhìn thấy)',
  'reviews.commentHiddenReview': 'Bình luận đang được xem xét vì bị báo cáo',
  'reviews.commentHiddenForYou': 'Chủ bài viết đã ẩn bình luận này khỏi người khác',
  'reviews.commentReply': 'Trả lời',
  'reviews.commentReplyingTo': 'Đang trả lời {name}',
  'reviews.commentCancelReply': 'Huỷ',
  'reviews.commentReact': 'Cảm xúc',
  'reviews.commentViewReplies': 'Xem {n} trả lời',
  'reviews.commentHideReplies': 'Ẩn trả lời',
  'reviews.prevPost': 'Bài trước',
  'reviews.nextPost': 'Bài sau',

  // Share sheet
  'reviews.shareTitle': 'Chia sẻ với bạn bè',
  'reviews.shareCopy': 'Sao chép',
  'reviews.shareCopied': 'Đã chép',
  'reviews.shareAction': 'Chia sẻ',

  // Profile stats + header
  'reviews.statFollowing': 'Đang follow',
  'reviews.statFollowers': 'Follower',
  'reviews.statPosts': 'Bài viết',
  'reviews.editProfile': 'Chỉnh sửa hồ sơ',
  'reviews.yourPreferences': '✨ Sở thích của bạn',

  // Profile tabs
  'reviews.profileTabPosts': 'Bài viết',
  'reviews.profileTabSaved': 'Đã lưu',
  'reviews.profileTabLiked': 'Đã thích',

  // Profile states
  'reviews.profileLoadError': 'Không thể tải hồ sơ. Vui lòng thử lại.',
  'reviews.emptyPosts': 'Chưa có bài nào',
  'reviews.emptyPostsCta': 'Đăng bài đầu tiên',
  'reviews.emptySaved': 'Chưa lưu bài nào',
  'reviews.emptyLiked': 'Chưa thích bài nào',

  // Profile action sheet
  'reviews.deleteConfirm': 'Xoá bài?',
  'reviews.sheetViewPost': 'Xem bài viết',
  'reviews.sheetShowPost': 'Hiện bài này',
  'reviews.sheetHidePost': 'Ẩn bài này',
  'reviews.sheetDeletePost': 'Xoá bài này',

  // Bottom nav + sidebar
  'reviews.navHome': 'Trang chủ',
  'reviews.navDiscover': 'Khám phá',
  'reviews.navSearch': 'Tìm Kiếm',
  'reviews.navInbox': 'Hộp thư',
  'reviews.navProfile': 'Hồ sơ',
  'reviews.navProfileAndPosts': 'Hồ sơ & Bài của tôi',
  'reviews.sidebarPost': 'Đăng bài',

  // Notifications
  'reviews.notificationsTitle': 'Thông báo',
  'reviews.notifTwoActors': '{a} và {b}',
  'reviews.notifManyActors': '{a}, {b} và {n} người khác',
  'reviews.notifLiked': 'đã thích bài viết của bạn',
  'reviews.notifFollowed': 'đã theo dõi bạn',
  'reviews.notifCommented': 'đã bình luận',
  'reviews.notifShared': 'đã chia sẻ bài của bạn',
  'reviews.notifProfileViews': 'người đã xem hồ sơ của bạn trong 24h',
  'reviews.notifSeeWho': 'Xem ai',
  'reviews.followed': 'Đã theo',
  'reviews.followBack': 'Theo dõi lại',
  'reviews.notifsLoadError': 'Không thể tải thông báo. Vui lòng thử lại.',
  'reviews.notifsEmpty': 'Chưa có thông báo nào',
  'reviews.notifsNoNew': 'Không có thông báo mới',

  // Notification sections
  'reviews.sectionJustNow': 'VỪA XONG',
  'reviews.sectionToday': 'HÔM NAY',
  'reviews.sectionThisWeek': 'TUẦN NÀY',

  // Inbox banner + hot places
  'reviews.bannerTitle': 'Tappy gợi ý hôm nay',
  'reviews.bannerPersonalized': 'Gợi ý dựa trên sở thích {styles} của bạn',
  'reviews.bannerDefault': '3 quán bạn bè hay đến đang mở gần bạn',
  'reviews.hotNearYou': 'ĐANG HOT GẦN BẠN 🔥',
  'reviews.hotCount': '{n} lượt',

  // Relative time
  'reviews.agoJustNow': 'vừa xong',
  'reviews.agoMinutes': '{n}p',
  'reviews.agoHours': '{n}g',
  'reviews.agoDays': '{n}n',

  // Feed empty / error states
  'reviews.feedLoadError': 'Không thể tải bài viết. Vui lòng thử lại.',
  'reviews.feedEmptyFollowing': 'Chưa theo dõi ai hoặc họ chưa đăng bài',
  'reviews.feedEmpty': 'Chưa có bài nào',
  'reviews.seeForYou': 'Xem Đề xuất',
  'reviews.postNow': 'Đăng ngay',

  // Explore / search
  'reviews.searchPlaceholderReview': 'Tìm review, địa điểm...',
  'reviews.searchPlaceholderUser': 'Tìm theo tên, email, SĐT...',
  'reviews.searchModePlaces': '📍 Địa điểm & Review',
  'reviews.searchModeUsers': '👤 Người dùng',
  'reviews.searchError': 'Không thể tìm kiếm. Vui lòng thử lại.',
  'reviews.searchNoResults': 'Không tìm thấy kết quả cho "{q}"',
  'reviews.searchResultCount': '{n} kết quả',
  'reviews.searchHintReview': 'Tìm kiếm quán ăn, địa điểm hoặc nội dung bạn muốn xem',
  'reviews.userSearchNoResults': 'Không tìm thấy người dùng nào',
  'reviews.userFollowStats': '{followers} follower · {following} đang follow',
  'reviews.following': 'Đang theo',
  'reviews.follow': 'Theo dõi',
  'reviews.searchHintUser': 'Tìm bạn bè theo tên, email hoặc số điện thoại',

  // Auth prompt
  'reviews.loginToViewProfile': 'Đăng nhập để xem hồ sơ',
}

export const en: Record<string, string> = {
  // Shared fallbacks
  'reviews.anonymous': 'Anonymous',
  'reviews.me': 'Me',

  // Feed tabs
  'reviews.tabFollowing': 'Following',
  'reviews.tabForYou': 'For You',
  'reviews.tabLatest': 'Latest',

  // Action rail
  'reviews.railSave': 'Save',
  'reviews.railShare': 'Share',
  'reviews.railRepost': 'Repost',
  'reviews.railReposted': 'Added',
  'reviews.askAboutPlace': 'Ask Tappy about this place',
  'reviews.askOfflineReason': 'You need a connection to ask Tappy',

  // Like list — the count is its own control, separate from the heart
  'reviews.likeAction': 'Like',
  'reviews.unlikeAction': 'Unlike',
  'reviews.likesOpen': 'See who liked this',
  'reviews.likesTitle': 'Likes',
  'reviews.likesEmpty': 'No likes on this post yet',
  'reviews.likesError': "Couldn't load the like list",
  'reviews.likesMore': 'Show more',
  'reviews.likesClose': 'Close',

  // Post overflow menu
  'reviews.deletePost': 'Delete post',
  'reviews.hidePost': 'Hide post',
  // F-031 — report a review/clip (content_reports intake).
  'reviews.report': 'Report',
  'reviews.reportThanks': 'Report sent. Thanks for helping keep the community safe.',
  'reviews.reportFailed': "Couldn't send the report. Please try again.",
  'reviews.reportReason.spam': 'Spam or scam',
  'reviews.reportReason.harassment': 'Harassment or hate',
  'reviews.reportReason.inappropriate': 'Inappropriate content',
  'reviews.reportReason.copyright': 'Copyright infringement',
  'reviews.reportReason.misinformation': 'Misinformation',
  'reviews.reportReason.violence': 'Violence or danger',
  'reviews.reportReason.other': 'Other',
  'reviews.deleteConfirmShort': 'Delete?',

  // Comment sheet
  'reviews.commentsTitle': '{n} comments',
  'reviews.commentsLoadError': "Couldn't load comments. Please try again.",
  'reviews.commentsEmpty': 'No comments yet',
  'reviews.commentSendError': "Couldn't post your comment. Please try again.",
  'reviews.commentPlaceholder': 'Add a comment...',
  'reviews.commentEmoji': 'Choose an emoji',
  'reviews.commentSend': 'Post',
  'reviews.commentDelete': 'Delete comment',
  'reviews.commentHide': 'Hide comment',
  'reviews.commentUnhide': 'Show comment again',
  'reviews.commentHiddenOwner': 'You hid this comment (only you and its author can see it)',
  'reviews.commentHiddenReview': 'This comment is under review after reports',
  'reviews.commentHiddenForYou': 'The post owner hid this comment from others',
  'reviews.commentReply': 'Reply',
  'reviews.commentReplyingTo': 'Replying to {name}',
  'reviews.commentCancelReply': 'Cancel',
  'reviews.commentReact': 'React',
  'reviews.commentViewReplies': 'View {n} replies',
  'reviews.commentHideReplies': 'Hide replies',
  'reviews.prevPost': 'Previous',
  'reviews.nextPost': 'Next',

  // Share sheet
  'reviews.shareTitle': 'Share with friends',
  'reviews.shareCopy': 'Copy',
  'reviews.shareCopied': 'Copied',
  'reviews.shareAction': 'Share',

  // Profile stats + header
  'reviews.statFollowing': 'Following',
  'reviews.statFollowers': 'Followers',
  'reviews.statPosts': 'Posts',
  'reviews.editProfile': 'Edit profile',
  'reviews.yourPreferences': '✨ Your preferences',

  // Profile tabs
  'reviews.profileTabPosts': 'Posts',
  'reviews.profileTabSaved': 'Saved',
  'reviews.profileTabLiked': 'Liked',

  // Profile states
  'reviews.profileLoadError': "Couldn't load profile. Please try again.",
  'reviews.emptyPosts': 'No posts yet',
  'reviews.emptyPostsCta': 'Create your first post',
  'reviews.emptySaved': 'No saved posts yet',
  'reviews.emptyLiked': 'No liked posts yet',

  // Profile action sheet
  'reviews.deleteConfirm': 'Delete this post?',
  'reviews.sheetViewPost': 'View post',
  'reviews.sheetShowPost': 'Show this post',
  'reviews.sheetHidePost': 'Hide this post',
  'reviews.sheetDeletePost': 'Delete this post',

  // Bottom nav + sidebar
  'reviews.navHome': 'Home',
  'reviews.navDiscover': 'Discover',
  'reviews.navSearch': 'Search',
  'reviews.navInbox': 'Inbox',
  'reviews.navProfile': 'Profile',
  'reviews.navProfileAndPosts': 'Profile & My posts',
  'reviews.sidebarPost': 'Post',

  // Notifications
  'reviews.notificationsTitle': 'Notifications',
  'reviews.notifTwoActors': '{a} and {b}',
  'reviews.notifManyActors': '{a}, {b} and {n} others',
  'reviews.notifLiked': 'liked your post',
  'reviews.notifFollowed': 'followed you',
  'reviews.notifCommented': 'commented',
  'reviews.notifShared': 'shared your post',
  'reviews.notifProfileViews': 'people viewed your profile in the last 24h',
  'reviews.notifSeeWho': 'See who',
  'reviews.followed': 'Following',
  'reviews.followBack': 'Follow back',
  'reviews.notifsLoadError': "Couldn't load notifications. Please try again.",
  'reviews.notifsEmpty': 'No notifications yet',
  'reviews.notifsNoNew': 'No new notifications',

  // Notification sections
  'reviews.sectionJustNow': 'JUST NOW',
  'reviews.sectionToday': 'TODAY',
  'reviews.sectionThisWeek': 'THIS WEEK',

  // Inbox banner + hot places
  'reviews.bannerTitle': "Tappy's picks for today",
  'reviews.bannerPersonalized': 'Suggestions based on your {styles} tastes',
  'reviews.bannerDefault': '3 spots your friends love are open near you',
  'reviews.hotNearYou': 'HOT NEAR YOU 🔥',
  'reviews.hotCount': '{n} likes',

  // Relative time
  'reviews.agoJustNow': 'just now',
  'reviews.agoMinutes': '{n}m',
  'reviews.agoHours': '{n}h',
  'reviews.agoDays': '{n}d',

  // Feed empty / error states
  'reviews.feedLoadError': "Couldn't load posts. Please try again.",
  'reviews.feedEmptyFollowing': "You're not following anyone, or they haven't posted yet",
  'reviews.feedEmpty': 'No posts yet',
  'reviews.seeForYou': 'See For You',
  'reviews.postNow': 'Post now',

  // Explore / search
  'reviews.searchPlaceholderReview': 'Search reviews, places...',
  'reviews.searchPlaceholderUser': 'Search by name, email, phone...',
  'reviews.searchModePlaces': '📍 Places & Reviews',
  'reviews.searchModeUsers': '👤 Users',
  'reviews.searchError': "Couldn't search. Please try again.",
  'reviews.searchNoResults': 'No results for "{q}"',
  'reviews.searchResultCount': '{n} results',
  'reviews.searchHintReview': 'Search for restaurants, places, or content you want to see',
  'reviews.userSearchNoResults': 'No users found',
  'reviews.userFollowStats': '{followers} followers · {following} following',
  'reviews.following': 'Following',
  'reviews.follow': 'Follow',
  'reviews.searchHintUser': 'Find friends by name, email, or phone number',

  // Auth prompt
  'reviews.loginToViewProfile': 'Sign in to view profile',
}
