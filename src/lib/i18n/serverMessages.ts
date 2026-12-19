import type { RequestLocale } from './requestLocale'

/**
 * User-facing text that the SERVER produces, in both languages.
 *
 * ============================================================================
 * WHY A CATALOGUE AND NOT A TERNARY AT EACH CALL SITE — B04
 * ============================================================================
 * The strings here are the ones a user reads at their least patient moment: they hit a limit, an
 * upload failed, a provider was down. Written inline as `locale === 'en' ? … : …` they drift, and
 * three of the four routes that needed them simply never got the ternary at all — which is how an
 * English user came to read a Vietnamese sentence about their daily message limit.
 *
 * 🚨 Everything here is deliberately GENERIC. Server error text is the easiest place in a codebase
 * to leak an implementation detail to an attacker, so nothing in this file names a provider, a
 * model, a policy id, an internal state or a stack. The machine-readable `error` code in the JSON
 * body is what a client branches on; this is only what a human reads.
 */
type Message = { vi: string; en: string }

/** `{n}` is substituted by `serverMessage`; nothing else is interpolated. */
const MESSAGES = {
  // Rate limiting / quotas
  'rate.retryShortly': {
    vi: 'Vui lòng thử lại sau giây lát.',
    en: 'Please try again in a moment.',
  },
  'rate.retryTomorrow': {
    vi: 'Vui lòng thử lại vào ngày mai.',
    en: 'Please try again tomorrow.',
  },
  // ONE shared AI question pool (2026-09-15): the anonymous allowance is a one-time trial, not a
  // daily one — so its copy must not promise "tomorrow". The registered copy keeps "today".
  // Owner 01/11/2026: a visitor asks 10 questions, then creates a free account to go on - an account has no question limit.
  'chat.anonLimit': {
    vi: 'Bạn đã dùng hết {n} câu hỏi AI dùng thử. Tạo tài khoản miễn phí để hỏi Tappy tiếp - không giới hạn số câu hỏi!',
    en: "You've used all {n} free trial AI questions. Create a free account to keep asking Tappy - with no limit on questions!",
  },
  // Owner 01/11/2026: accounts have no question limit; this is only the hidden anti-abuse ceiling (FREE_DAILY_LIMIT), never advertised.
  'chat.freeLimit': {
    vi: 'Hôm nay bạn đã hỏi Tappy tới {n} câu - mức trần để giữ dịch vụ ổn định cho mọi người. Hẹn gặp lại bạn vào ngày mai nhé!',
    en: "You've asked Tappy {n} questions today - a ceiling that keeps the service steady for everyone. See you again tomorrow!",
  },
  // A2 (2026-09-20): a Pro account's daily ceiling — far above real use; a graceful sentence, never a wall.
  'chat.proDailyLimit': {
    vi: 'Hôm nay bạn đã dùng tới {n} lượt hỏi Tappy — mức trần để giữ dịch vụ ổn định cho mọi người. Hẹn gặp lại bạn vào ngày mai nhé!',
    en: "You've reached today's ceiling of {n} Tappy turns — a limit that keeps the service steady for everyone. See you again tomorrow!",
  },
  // R13 cost gate (10/11/2026): the account's day of AI work reached the safety ceiling. A graceful sentence with no figure; resets at 00:00 Vietnam time.
  'chat.dailyCostLimit': {
    vi: 'Hôm nay tài khoản của bạn đã dùng nhiều lượt hỏi AI hơn mức an toàn của một ngày. Hẹn gặp lại bạn vào ngày mai nhé!',
    en: "Your account has reached today's safety ceiling for AI use. See you again tomorrow!",
  },
  'chat.costGateUnavailable': {
    vi: 'Hệ thống đang kiểm tra hạn mức nên chưa trả lời được lúc này. Bạn thử lại sau ít phút nhé.',
    en: 'The usage check is not responding, so Tappy cannot answer right now. Please try again in a few minutes.',
  },
  // P7 closeout (02/10): a PAID plan that used its daily allowance — no upgrade nag, it resets at 00:00 Vietnam time.
  // Owner 01/11/2026: paid plans have no question limit; this is only the hidden anti-abuse ceiling (PAID_DAILY_CEILING).
  'chat.planLimit': {
    vi: 'Hôm nay bạn đã hỏi Tappy tới {n} câu với gói {plan} - mức trần để giữ dịch vụ ổn định cho mọi người. Lượt hỏi được làm mới lúc 00:00 (giờ Việt Nam).',
    en: "You've asked Tappy {n} questions today on the {plan} plan - a ceiling that keeps the service steady for everyone. It refreshes at 00:00 (Vietnam time).",
  },
  // Owner 20/11/2026: ONE monthly allowance of Deep Research reports (Coco 15, Tappy 30). With none left the chat runs the question as Thinking instead of refusing it, so this refusal is only the race
  // fallback (two reports started at once on the last unit); the person can still use "Suy nghĩ".
  'chat.deepResearchLimit': {
    vi: 'Bạn đã dùng hết {n} lượt Nghiên cứu sâu của tháng này. Bạn vẫn có thể dùng chế độ "Suy nghĩ" để có câu trả lời kỹ; lượt Nghiên cứu sâu được làm mới vào đầu tháng sau.',
    en: 'You have used all {n} Deep Research runs for this month. You can still use "Thinking" for a thorough answer; Deep Research runs refresh at the start of next month.',
  },
  'chat.tooLong': {
    vi: 'Tin nhắn quá dài. Vui lòng rút gọn.',
    en: 'That message is too long. Please shorten it.',
  },
  'translate.dailyLimit': {
    vi: 'Bạn đã dịch quá {n} lần hôm nay. Vui lòng quay lại vào ngày mai.',
    en: "You've used all {n} translations for today. Please come back tomorrow.",
  },
  'translate.tooLong': {
    vi: 'Văn bản quá dài (tối đa 2000 ký tự).',
    en: 'That text is too long (2000 characters maximum).',
  },
  'translate.failed': {
    vi: 'Lỗi dịch thuật. Vui lòng thử lại.',
    en: "Translation didn't work. Please try again.",
  },

  // ── B08 ────────────────────────────────────────────────────────────────────
  //
  // B04 localized the `message:` field on three routes. The UAT then found 96 user-facing
  // Vietnamese SENTENCES sitting in the `error:` field across 29 more — and `error` is also where
  // machine codes like `rate_limit` live, so one field was carrying two contracts at once. Web
  // clients read it straight into `setError(data.error)`, so those sentences were the UI.
  //
  // These keys are the human half. The machine half becomes a stable code in `error`, and the two
  // stop competing for the same field. Everything here stays generic — no provider, model, table
  // or policy name — for the same reason as the block above.

  // Auth / permission
  'auth.required': { vi: 'Cần đăng nhập', en: 'Please sign in' },
  'auth.forbidden': { vi: 'Bạn không có quyền thực hiện thao tác này', en: "You don't have permission to do that" },
  // B17. Says what to DO, not what the caller is — "you are anonymous" is a fact about them, not
  // an action they can take. The visitor is one tap from being allowed.
  // Owner 28/11/2026: everything except the chat with Tappy needs an account; a visitor may look, not use.
  'auth.useRequiresAccount': {
    vi: 'Hãy đăng nhập để sử dụng tính năng này. Bạn vẫn có thể xem, và chat với Tappy không cần tài khoản.',
    en: 'Sign in to use this feature. You can still browse, and chatting with Tappy needs no account.',
  },
  'auth.accountRequired': {
    vi: 'Hãy đăng nhập để đăng bài, bình luận và theo dõi.',
    en: 'Sign in to post, comment and follow.',
  },
  // Chat's own sign-in prompt (owner D1, 2026-09-17: chat requires an account). The social
  // sentence above talks about posting and following, which is not what a guest asked Tappy;
  // Android shows this sentence verbatim in the error bubble, so it must read as the prompt.
  'auth.chatAccountRequired': {
    vi: 'Hãy đăng nhập để trò chuyện với Tappy.',
    en: 'Sign in to chat with Tappy.',
  },

  // ── 18+ eligibility ────────────────────────────────────────────────────────
  // Two states, two sentences. "We need your date of birth" and "you may not use
  // this" are different situations, and a single shared string would tell a user
  // who has simply never been asked that they have been refused.
  'age.verificationRequired': {
    vi: 'Hãy cho chúng tôi biết ngày sinh của bạn để tiếp tục.',
    en: 'Please tell us your date of birth to continue.',
  },
  'age.ineligible': {
    vi: 'TappyAI chỉ dành cho người từ 18 tuổi trở lên.',
    en: 'TappyAI is only available to people aged 18 and over.',
  },
  // A GUEST on the chat trial has not declared their age yet (owner D1 revised,
  // 2026-09-17). Android shows this sentence verbatim in the error bubble, so it
  // must read as the instruction, not as a refusal.
  'age.declarationRequired': {
    vi: 'Vui lòng xác nhận bạn đủ 18 tuổi để dùng thử Tappy.',
    en: 'Please confirm you are 18 or older to try Tappy.',
  },
  // The single self-correction has been used. Says what to do next rather than
  // restating the refusal.
  'age.correctionExhausted': {
    vi: 'Bạn đã thay đổi ngày sinh một lần. Hãy liên hệ hỗ trợ nếu thông tin vẫn chưa đúng.',
    en: "You've already changed your date of birth once. Please contact support if it's still wrong.",
  },
  'age.invalidDate': {
    vi: 'Ngày sinh không hợp lệ.',
    en: 'That date of birth is not valid.',
  },
  // The one-button age confirmation could not be stored (database error, or the migration is not applied yet).
  // Nobody is admitted on this answer; the screen stays and asks again.
  'age.confirmUnavailable': {
    vi: 'Chưa thể lưu xác nhận lúc này. Vui lòng thử lại sau ít phút.',
    en: "We couldn't save your confirmation right now. Please try again in a few minutes.",
  },

  // Validation
  'validation.invalid': { vi: 'Dữ liệu không hợp lệ', en: 'That data is not valid' },
  'validation.missingFields': { vi: 'Thiếu thông tin bắt buộc', en: 'Some required information is missing' },
  'validation.badBody': { vi: 'Request body không hợp lệ.', en: 'The request body is not valid.' },
  'validation.invalidReason': { vi: 'Lý do không hợp lệ', en: 'That reason is not valid' },

  // Generic server / load failures
  'server.error': { vi: 'Lỗi server', en: 'Something went wrong on our side' },
  'server.loadFailed': { vi: 'Lỗi tải danh sách', en: "Couldn't load the list" },
  'server.saveFailed': { vi: 'Không thể lưu', en: "Couldn't save" },
  'server.deleteFailed': { vi: 'Không thể xóa', en: "Couldn't delete" },
  'server.notFound': { vi: 'Không tìm thấy', en: 'Not found' },
  'server.providerConfig': { vi: 'Thiếu cấu hình provider', en: 'This feature is not configured' },

  // Reviews
  'review.loadFailed': { vi: 'Lỗi tải đánh giá', en: "Couldn't load reviews" },
  'review.loadMineFailed': { vi: 'Lỗi tải review của bạn', en: "Couldn't load your reviews" },
  'review.saveFailed': { vi: 'Không thể lưu bài viết, vui lòng thử lại', en: "Couldn't save the post — please try again" },
  'review.likeFailed': { vi: 'Không thể like', en: "Couldn't like this" },
  'review.contentRequired': { vi: 'Cần có nội dung hoặc ảnh để đăng bài.', en: 'A post needs text or a photo.' },
  'review.invalidMedia': { vi: 'Ảnh hoặc video của bài đăng không hợp lệ. Hãy tải lên lại rồi đăng.', en: "This post's photo or video isn't valid. Please upload it again and post." },

  // Social
  'social.followFailed': { vi: 'Không thể follow', en: "Couldn't follow" },
  'social.followSelf': { vi: 'Không thể tự follow', en: "You can't follow yourself" },
  'social.userNotFound': { vi: 'Không tìm thấy người dùng', en: 'User not found' },

  // Groups
  'group.notFound': { vi: 'Không tìm thấy nhóm', en: 'Group not found' },
  'group.invalidName': { vi: 'Tên nhóm không hợp lệ', en: 'That group name is not valid' },
  'group.createFailed': { vi: 'Không thể tạo nhóm', en: "Couldn't create the group" },
  'group.joinFailed': { vi: 'Không thể tham gia nhóm', en: "Couldn't join the group" },
  'group.full': { vi: 'Nhóm đã đầy (tối đa 10 người)', en: 'This group is full (10 people maximum)' },
  'group.suggestFailed': { vi: 'Lỗi tạo gợi ý, vui lòng thử lại', en: "Couldn't create suggestions — please try again" },

  // Bookings / preferences
  // Tappy Business — merchant catalogue. Deliberately generic, like everything
  // else here: none of these names a table, a column or an internal id.
  'business.merchantRequired': {
    vi: 'Bạn cần tạo gian hàng trước khi thực hiện thao tác này',
    en: 'Set up your shop before doing that',
  },
  'business.merchantExists': {
    vi: 'Tài khoản này đã có gian hàng',
    en: 'This account already has a shop',
  },
  'business.merchantSuspended': {
    vi: 'Gian hàng đang tạm ngưng. Vui lòng liên hệ hỗ trợ.',
    en: 'This shop is suspended. Please contact support.',
  },
  'business.termsOutdated': {
    vi: 'Điều khoản đã được cập nhật. Vui lòng tải lại trang và đồng ý lại.',
    en: 'The terms have been updated. Please reload and accept them again.',
  },
  'business.productNotFound': { vi: 'Không tìm thấy sản phẩm', en: 'Product not found' },
  // One answer for a malformed token, an unknown token and a deleted order.
  // Telling them apart would confirm that a well-formed token is a real order.
  'business.orderNotFound': {
    vi: 'Không tìm thấy đơn hàng. Vui lòng kiểm tra lại đường dẫn.',
    en: "We couldn't find that order. Please check the link.",
  },
  'business.productUnavailable': {
    vi: 'Sản phẩm hiện không thể đặt. Vui lòng liên hệ shop.',
    en: "This product can't be ordered right now. Please contact the shop.",
  },
  'business.invalidOptions': {
    vi: 'Lựa chọn sản phẩm không hợp lệ. Vui lòng chọn lại.',
    en: 'That product selection is not valid. Please choose again.',
  },
  'business.orderNotPending': {
    vi: 'Đơn hàng đã được xử lý trước đó.',
    en: 'This order has already been handled.',
  },
  'business.imageNotYours': {
    vi: 'Ảnh không hợp lệ. Vui lòng tải ảnh lên lại.',
    en: "That image isn't valid. Please upload it again.",
  },
  'booking.createFailed': { vi: 'Không thể tạo booking', en: "Couldn't create the booking" },
  'preferences.saveFailed': { vi: 'Không thể lưu sở thích', en: "Couldn't save your preferences" },

  // Media / upload
  'media.imageType': { vi: 'Chỉ chấp nhận ảnh JPG, PNG, WebP hoặc GIF', en: 'Only JPG, PNG, WebP or GIF images are accepted' },
  'media.imageBlocked': { vi: 'Ảnh này không phù hợp nên không thể gửi.', en: "This image isn't allowed, so it can't be sent." },
  'media.scanUnavailable': { vi: 'Hiện chưa gửi được ảnh. Vui lòng thử lại sau.', en: "Pictures can't be sent right now. Please try again later." },
  'media.imageTooLarge3': { vi: 'Ảnh tối đa 3MB', en: 'Images can be at most 3MB' },
  'media.imageTooLarge6': { vi: 'Ảnh quá lớn. Vui lòng chọn ảnh nhỏ hơn 6MB.', en: 'That image is too large. Please choose one under 6MB.' },
  'media.uploadFailed': { vi: 'Không thể tải ảnh lên. Vui lòng thử lại.', en: "Couldn't upload the image. Please try again." },
  // P2a (2026-09-28): the storage identity (WIF/OIDC) or Cloud Storage itself is unreachable —
  // retrying right away will not help, so the copy says the SERVICE is down, not "try again".
  'media.uploadUnavailable': { vi: 'Dịch vụ tải ảnh đang tạm gián đoạn. Ảnh của bạn chưa được lưu — vui lòng thử lại sau.', en: "Photo uploads are temporarily unavailable. Your photo wasn't saved — please try again later." },
  'media.fileNotFound': { vi: 'Không tìm thấy file', en: 'File not found' },
  'media.videoTooLong': { vi: 'Video quá dài. Vui lòng chọn video tối đa {n} giây.', en: 'That video is too long. Please choose one up to {n} seconds.' },

  // Music
  'music.trackNotFound': { vi: 'Không tìm thấy bài hát', en: 'Track not found' },
  'music.titleLength': { vi: 'Tên bài hát 1–120 ký tự', en: 'The track title must be 1–120 characters' },
  'music.badDuration': { vi: 'Thời lượng không hợp lệ (tối đa 10 phút)', en: 'That duration is not valid (10 minutes maximum)' },
  'music.publishFailed': { vi: 'Không thể đăng nhạc. Vui lòng thử lại.', en: "Couldn't publish the track. Please try again." },
  'music.reportFailed': { vi: 'Không thể gửi báo cáo', en: "Couldn't send the report" },

  // Scan / content generation
  'scan.readFailed': { vi: 'Lỗi khi đọc tài liệu. Vui lòng thử lại.', en: "Couldn't read the document. Please try again." },
  'content.topicRequired': { vi: 'Vui lòng nhập chủ đề hoặc mô tả.', en: 'Please enter a topic or description.' },
  'content.generateFailed': { vi: 'Không tạo được nội dung, vui lòng thử lại.', en: "Couldn't generate content — please try again." },
  'content.badFormat': { vi: 'Kết quả không đúng định dạng, vui lòng thử lại.', en: 'The result came back malformed — please try again.' },

  // Per-feature rate limits. `{n}` is the daily allowance.
  'share.ownPost': { vi: 'Đây là bài của bạn, không cần đăng lại.', en: "This is your own post, so there's nothing to repost." },
  'share.notShareable': { vi: 'Kết quả này chưa thể chia sẻ công khai.', en: 'This result cannot be shared publicly.' },
  'share.publicUnavailable': { vi: 'Chia sẻ công khai đang tạm tắt.', en: 'Public sharing is turned off for now.' },
  'chat.shareFollowUpLimit': { vi: 'Bạn đã hỏi đủ số câu cho kết quả này hôm nay. Đăng nhập để hỏi Tappy thoải mái hơn nhé.', en: "You've asked all the follow-ups this result allows today. Sign in to keep asking Tappy." },
  'rate.tooFast': { vi: 'Bạn thao tác quá nhanh, vui lòng thử lại sau giây lát.', en: "You're going a bit fast — please try again in a moment." },
  'messaging.requestLimit': { vi: 'Bạn đã gửi đủ 3 tin. Hãy chờ người này trả lời nhé.', en: "You've sent your 3 messages. Please wait for them to reply." },
  'messaging.requestTextOnly': { vi: 'Khi người này chưa trả lời, bạn chỉ gửi được tin nhắn chữ.', en: 'Until they reply, you can only send text messages.' },
  'messaging.requestDailyLimit': { vi: 'Hôm nay bạn đã gửi đủ 10 lời nhắn tới người chưa theo dõi nhau. Thử lại vào ngày mai nhé.', en: "You've reached today's limit of 10 new message requests. Please try again tomorrow." },
  'rate.postLimit': { vi: 'Bạn đã đăng quá {n} bài hôm nay. Thử lại vào ngày mai nhé.', en: "You've posted {n} times today. Please try again tomorrow." },
  'rate.uploadLimit': { vi: 'Bạn đã tải lên {n} ảnh hôm nay. Thử lại vào ngày mai nhé.', en: "You've uploaded {n} images today. Please try again tomorrow." },
  'rate.scanLimit': { vi: 'Bạn đã quét quá {n} tài liệu hôm nay. Thử lại vào ngày mai nhé.', en: "You've scanned {n} documents today. Please try again tomorrow." },

  // UAT3 P0 · in-app account deletion (/api/account/delete). The first four are the p7 wording unchanged; the Apple ones say that the
  // account was NOT deleted, because for an Apple account that is the true state whenever revocation did not complete.
  'account.deleteUnavailable': { vi: 'Chức năng tự xóa tài khoản chưa được bật. Hãy gửi yêu cầu xóa qua trang hướng dẫn.', en: 'Self-service deletion is not available here. Please send a deletion request instead.' },
  'account.deleteConfirmRequired': { vi: 'Hãy gõ từ xác nhận để xóa tài khoản.', en: 'Type the confirmation word to delete your account.' },
  'account.deleteStaff': { vi: 'Tài khoản có quyền quản trị không thể tự xóa. Vui lòng liên hệ bộ phận hỗ trợ.', en: 'An account with admin access cannot be deleted from here. Please contact support.' },
  'account.deleteFailed': { vi: 'Chưa xóa được tài khoản. Tài khoản của bạn vẫn còn nguyên — vui lòng thử lại.', en: 'Your account was not deleted and is unchanged. Please try again.' },
  'account.appleAuthorizationRequired': { vi: 'Hãy xác nhận lại bằng Đăng nhập với Apple để xóa tài khoản. Tài khoản của bạn chưa bị xóa.', en: 'Confirm again with Sign in with Apple to delete your account. Your account has not been deleted.' },
  'account.appleAuthorizationInvalid': { vi: 'Xác nhận Apple đã hết hạn hoặc không hợp lệ. Hãy thử lại — tài khoản của bạn chưa bị xóa.', en: 'The Apple confirmation expired or is not valid. Please try again — your account has not been deleted.' },
  'account.appleIdentityMismatch': { vi: 'Tài khoản Apple vừa xác nhận không khớp với tài khoản này. Hãy dùng đúng Apple ID đã đăng nhập; tài khoản của bạn chưa bị xóa.', en: 'The Apple account you confirmed does not match this account. Use the Apple ID you signed in with; your account has not been deleted.' },
  'account.appleRevokeUnavailable': { vi: 'Hiện chưa thể gỡ liên kết Apple nên chưa xóa tài khoản. Tài khoản của bạn vẫn còn nguyên — vui lòng thử lại sau.', en: 'Apple sign-in cannot be unlinked right now, so your account was not deleted. It is unchanged — please try again later.' },
  'account.appleRevokeFailed': { vi: 'Chưa gỡ được liên kết Apple nên chưa xóa tài khoản. Tài khoản của bạn vẫn còn nguyên — hãy thử lại.', en: 'We could not unlink Apple sign-in, so your account was not deleted. It is unchanged — please try again.' },

  // Reviews / media, remaining cases
  'review.signInToReview': { vi: 'Cần đăng nhập để đánh giá', en: 'Please sign in to write a review' },
  'review.alreadyReviewed': { vi: 'Bạn đã đánh giá địa điểm này rồi.', en: "You've already reviewed this place." },
  'media.signInToUpload': { vi: 'Cần đăng nhập để tải ảnh', en: 'Please sign in to upload images' },
  // {n} is MAX_PHOTO_SIZE_MB. The number was baked into the key name AND the copy, so raising
  // the constant would have kept telling the user 5MB while the server enforced something else.
  'media.imageTooLarge': { vi: 'File ảnh phải nhỏ hơn {n}MB', en: 'Images must be smaller than {n}MB' },
  'media.videoTooLongSec': { vi: 'Video quá dài. Vui lòng chọn video tối đa {n} giây.', en: 'That video is too long. Please choose one up to {n} seconds.' },
  'media.noFile': { vi: 'Không có file', en: 'No file was provided' },
  // Explore video (publishing + delivery): the video of a post that is not ready, not yours, or cannot be played right now.
  'video.notAvailable': { vi: 'Video này hiện không xem được.', en: 'This video is not available right now.' },
  'video.notReady': { vi: 'Video chưa sẵn sàng để đăng. Bạn đợi một chút rồi thử lại nhé.', en: "Your video isn't ready to post yet. Please try again in a moment." },
  'video.deliveryUnavailable': { vi: 'Hiện chưa đăng được video. Vui lòng thử lại sau.', en: "Videos can't be posted right now. Please try again later." },
  // Explore video (text overlay + download).
  'video.invalidOverlay': { vi: 'Nội dung chữ trên video chưa hợp lệ. Bạn kiểm tra lại rồi lưu nhé.', en: "The text on your video isn't valid. Please check it and save again." },
  'video.overlayTooLarge': { vi: 'Chữ trên video quá dài hoặc quá nhiều lớp.', en: 'The text on your video is too long or has too many layers.' },
  'video.assetDeleted': { vi: 'Video này đã bị xoá.', en: 'This video has been deleted.' },
  'video.versionConflict': { vi: 'Chữ trên video vừa được cập nhật ở nơi khác. Bạn tải lại rồi sửa tiếp nhé.', en: 'The text on this video was just updated somewhere else. Reload and continue editing.' },
  'video.consentRequired': { vi: 'Bạn cần đồng ý điều kiện đăng clip trước khi đăng. Nếu không đồng ý, bạn vẫn xem được video nhưng không đăng được clip.', en: 'You need to accept the clip conditions before posting. If you decline you can still watch videos, but you cannot post a clip.' },
  'video.downloadNotReady': { vi: 'Bản tải về chưa sẵn sàng. Bạn đợi một chút rồi thử lại nhé.', en: "The download isn't ready yet. Please try again in a moment." },
  'media.uploadProtocol': { vi: 'Giao thức tải lên không còn được hỗ trợ', en: 'That upload method is no longer supported' },

  // Music, remaining cases
  'music.invalidFile': { vi: 'File nhạc không hợp lệ', en: 'That audio file is not valid' },
  'music.rightsRequired': { vi: 'Bạn cần xác nhận quyền sử dụng nhạc trước khi đăng', en: 'Please confirm you hold the rights to this track before publishing' },
  'music.signInToReport': { vi: 'Cần đăng nhập để báo cáo', en: 'Please sign in to report' },
  'music.trackGone': { vi: 'Bài nhạc không còn tồn tại, vui lòng chọn lại.', en: 'That track no longer exists — please pick another.' },
  'music.followFailed': { vi: 'Không theo dõi được', en: "Couldn't follow" },
  'music.saveFailed': { vi: 'Không lưu được', en: "Couldn't save" },

  // Groups, remaining cases
  'group.ownerOnly': { vi: 'Chỉ trưởng nhóm mới có thể gợi ý', en: 'Only the group owner can generate suggestions' },
  'group.noMembers': { vi: 'Chưa có thành viên nào tham gia', en: 'Nobody has joined yet' },

  // Subscription
  'subscription.noneToManage': { vi: 'Chưa có thông tin đăng ký để quản lý.', en: 'There is no subscription to manage yet.' },

  // Content generation, remaining
  'content.topicTooLong': { vi: 'Chủ đề quá dài (tối đa 500 ký tự).', en: 'That topic is too long (500 characters maximum).' },

  /**
   * 🚨 Deliberately GENERIC, replacing two messages that named internals.
   *
   * `viet-content` used to answer "AI provider chưa được cấu hình trên server." and "API key
   * không hợp lệ hoặc chưa được kích hoạt." Both tell an anonymous caller which subsystem is
   * missing and whether a credential is present or merely inactive — free reconnaissance, and of
   * no use whatsoever to the person reading it. The operator still learns the difference from the
   * machine `error` code and the server log; the user is told what they can act on.
   */
  'service.unavailable': { vi: 'Tính năng này tạm thời chưa dùng được. Vui lòng thử lại sau.', en: "This feature isn't available right now. Please try again later." },

  // Comments / reactions. 🚨 These were written WITHOUT diacritics ("Khong the gui binh luan"),
  // which is why the first B08 sweep missed them entirely — the Vietnamese regex keys off
  // diacritics, and ASCII-folded Vietnamese is invisible to it while being just as Vietnamese to
  // the person reading it.
  'comment.loadFailed': { vi: 'Lỗi tải bình luận', en: "Couldn't load comments" },
  'comment.postFailed': { vi: 'Không thể gửi bình luận', en: "Couldn't post your comment" },
  'comment.length': { vi: 'Bình luận phải từ 1–300 ký tự', en: 'A comment must be 1–300 characters' },
  'comment.tooFast': { vi: 'Bạn bình luận quá nhanh, thử lại sau giây lát.', en: "You're commenting too fast — please try again in a moment." },
  // Automatic moderation (src/lib/safety/autoModeration). The refusal never names the rule or the word that matched: that would teach how to get around it.
  'moderation.blocked': { vi: 'Nội dung này có thể vi phạm quy định pháp luật Việt Nam và Nguyên tắc cộng đồng của Tappy nên chưa được đăng. Bạn hãy chỉnh sửa rồi thử lại.', en: "This content may break Vietnamese law and Tappy's Community Guidelines, so it can't be posted. Please edit it and try again." },
  'moderation.unavailable': { vi: 'Hệ thống kiểm duyệt đang bận nên chưa đăng được nội dung này. Bạn thử lại sau ít phút nhé.', en: "The safety check is busy, so this can't be posted right now. Please try again in a few minutes." },
  'moderation.locked': { vi: 'Bạn đã bị từ chối nhiều lần trong hôm nay nên tạm thời chưa đăng được nội dung mới. Hãy thử lại vào ngày mai.', en: "Several of your posts were declined today, so you can't post new content for now. Please try again tomorrow." },
  'reaction.invalid': { vi: 'Reaction không hợp lệ', en: 'That reaction is not valid' },
  'reaction.failed': { vi: 'Không thể react', en: "Couldn't react" },
  'reaction.removeFailed': { vi: 'Không thể xóa reaction', en: "Couldn't remove the reaction" },

  // Feed / saved
  'feed.loadFailed': { vi: 'Lỗi tải feed', en: "Couldn't load the feed" },
  'saved.removeFailed': { vi: 'Không thể bỏ lưu', en: "Couldn't remove from saved" },
  'server.updateFailed': { vi: 'Không thể cập nhật', en: "Couldn't update" },

  // Conversations
  'conversation.tooMany': { vi: 'Quá nhiều tin nhắn', en: 'Too many messages' },
  'conversation.tooLarge': { vi: 'Nội dung quá lớn', en: 'That content is too large' },
  'chatProject.tooMany': { vi: 'Bạn đã có tối đa 50 dự án. Hãy xóa bớt dự án cũ rồi tạo mới.', en: 'You already have 50 projects. Delete an old one to create a new one.' },
  'chatProject.notFound': { vi: 'Không tìm thấy dự án này.', en: 'That project was not found.' },
  'chatProject.notYours': { vi: 'Dự án này không thuộc tài khoản của bạn.', en: 'That project does not belong to your account.' },

  // Subscription management
  'subscription.portalFailed': { vi: 'Không mở được trang quản lý đăng ký lúc này.', en: "Couldn't open subscription management right now." },

  // Purchases and push registration. These ARE user-facing — a person taps Subscribe or toggles
  // notifications and waits for the answer — even though the route talks to Apple/Stripe behind
  // the scenes. The wording says what the person can do, not which vendor call failed.
  'subscription.checkoutFailed': { vi: 'Không bắt đầu được thanh toán. Vui lòng thử lại.', en: "Couldn't start checkout. Please try again." },
  'subscription.verifyUnavailable': { vi: 'Chưa xác minh được giao dịch. Vui lòng thử lại sau giây lát.', en: "Couldn't verify the purchase yet. Please try again in a moment." },
  'subscription.invalidTransaction': { vi: 'Giao dịch không hợp lệ.', en: 'That purchase is not valid.' },
  'subscription.syncFailed': { vi: 'Không đồng bộ được gói đăng ký. Vui lòng thử lại.', en: "Couldn't sync your subscription. Please try again." },
  'notif.invalidSubscription': { vi: 'Thông tin đăng ký thông báo không hợp lệ.', en: 'That notification registration is not valid.' },
  'notif.saveFailed': { vi: 'Không bật được thông báo. Vui lòng thử lại.', en: "Couldn't turn on notifications. Please try again." },
  'notif.disableFailed': { vi: 'Không tắt được thông báo. Vui lòng thử lại.', en: "Couldn't turn off notifications. Please try again." },
  // V2.2-2 marketing consent. Its own key rather than reusing
  // `notif.invalidSubscription`: that message says a *device registration* is
  // invalid, which would be a confusing thing to read after changing a
  // marketing preference.
  'notif.invalidConsent': { vi: 'Lựa chọn nhận tin không hợp lệ.', en: 'That notification preference is not valid.' },

  // Scam Shield. 🚨 These were hardcoded ENGLISH — the mirror image of B08, and just as wrong:
  // a Vietnamese user asking the safety feature about a suspicious link got an English error.
  'scam.invalidUrl': { vi: 'Đường liên kết không hợp lệ.', en: 'That link is not valid.' },
  'scam.invalidBody': { vi: 'Yêu cầu không hợp lệ.', en: 'That request is not valid.' },
  'scam.privateUrl': { vi: 'Không kiểm tra được địa chỉ nội bộ.', en: "Internal network addresses can't be checked." },
  'scam.checkFailed': { vi: 'Chưa kiểm tra được liên kết này. Vui lòng thử lại.', en: "Couldn't check this link. Please try again." },
  'scam.tooManyChecks': { vi: 'Bạn kiểm tra quá nhiều lần. Vui lòng thử lại sau.', en: 'Too many checks. Please try again later.' },
  'scam.dailyLimit': { vi: 'Bạn đã dùng hết lượt kiểm tra hôm nay.', en: "You've used all of today's checks." },
  // Scam Shield · Analyze Message.
  'scam.analyzeEmpty': { vi: 'Hãy dán tin nhắn, thêm liên kết hoặc tải ảnh chụp màn hình.', en: 'Paste a message, add a link, or upload a screenshot.' },
  'scam.analyzeInvalidImage': { vi: 'Ảnh không hợp lệ hoặc quá lớn (tối đa 5 MB, JPEG/PNG/WebP).', en: 'The image is not valid or too large (max 5 MB, JPEG/PNG/WebP).' },
  'scam.screenshotUnavailable': { vi: 'Hiện chưa đọc được ảnh chụp màn hình. Hãy dán nội dung tin nhắn vào ô chữ.', en: 'Screenshots cannot be read right now. Please paste the message text instead.' },
  'scam.analyzeFailed': { vi: 'Chưa phân tích được tin nhắn này. Vui lòng thử lại.', en: "Couldn't analyze this message. Please try again." },


  // ── W2 · voice ──────────────────────────────────────────────────────────────
  'voice.emptyText': { vi: 'Chưa có nội dung để đọc.', en: 'There is nothing to read out.' },
  'voice.tooLong': { vi: 'Nội dung quá dài để đọc.', en: 'That is too long to read out.' },
  'voice.languageUnsupported': { vi: 'Ngôn ngữ này chưa được hỗ trợ.', en: 'That language is not supported yet.' },
  'voice.unavailable': { vi: 'Giọng đọc chưa sẵn sàng. Vui lòng thử lại sau.', en: 'Voice is unavailable right now. Please try again later.' },
  'voice.synthesisFailed': { vi: 'Không tạo được giọng đọc. Vui lòng thử lại.', en: "Couldn't generate the audio. Please try again." },

  // ── W2 · link resolution (the chat composer) ────────────────────────────────
  'links.urlRequired': { vi: 'Vui lòng nhập đường liên kết.', en: 'Please enter a link.' },
  'links.notEmbeddable': { vi: 'Chủ video này đã tắt tính năng phát ngoài YouTube nên không xem được trong Tappy. Hãy chọn video khác.', en: "This video's owner turned off playback outside YouTube, so it can't be watched in Tappy. Please pick another video." },
  'links.unsupportedSource': { vi: 'Nguồn liên kết này chưa được hỗ trợ.', en: 'That kind of link is not supported yet.' },

  'notif.markReadFailed': { vi: 'Không thể đánh dấu đã đọc.', en: "Couldn't mark these as read." },

  // ── PAYMENTS (docs/phase8/PAYMENTS.md) ───────────────────────────────────────
  'payments.invalidPlan': { vi: 'Gói bạn chọn không còn nữa. Vui lòng chọn lại.', en: 'That plan is no longer available. Please choose again.' },
  'payments.tooManyPending': {
    vi: 'Bạn đang có vài đơn chờ thanh toán. Hãy hoàn tất một đơn, hoặc đợi 15 phút rồi thử lại.',
    en: 'You already have a few orders waiting for payment. Finish one, or try again in 15 minutes.',
  },
  'payments.slowDown': { vi: 'Bạn thao tác hơi nhanh. Đợi một chút rồi thử lại nhé.', en: 'That was a bit fast. Please wait a moment and try again.' },
  'payments.unavailable': {
    vi: 'Thanh toán đang tạm dừng. Vui lòng thử lại sau.',
    en: 'Payments are paused right now. Please try again later.',
  },
  'payments.failed': { vi: 'Chưa tạo được đơn. Vui lòng thử lại.', en: "Couldn't create your order. Please try again." },
  // SUBSCRIPTIONS (docs/payments/PLAN.md)
  'payments.alreadyActive': {
    vi: 'Bạn đang có gói còn hạn. Khi gói hết hạn, bạn có thể mua lại.',
    en: 'You already have an active plan. You can buy again once it ends.',
  },
  'payments.stackSameKind': {
    vi: 'Bạn đang có gói còn hạn. Bạn có thể mua thêm gói cùng loại để cộng dồn ngày, hoặc nâng cấp lên gói cao hơn; gói thấp hơn và gói dùng thử chỉ mua được khi gói hiện tại hết hạn.',
    en: 'You already have an active plan. You can buy the same kind of plan to add days, or upgrade to a higher plan; a lower plan and the trial can be bought once this one ends.',
  },
  'payments.pipUsed': {
    vi: 'Bạn đã sử dụng gói Pip. Gói dùng thử này chỉ có thể mua một lần cho mỗi tài khoản.',
    en: 'You have already used the Pip plan. This trial plan can only be bought once per account.',
  },
  'payments.manageInStore': {
    vi: 'Gói này được quản lý trong cửa hàng ứng dụng nơi bạn đã mua.',
    en: 'This plan is managed in the app store where you bought it.',
  },
} as const satisfies Record<string, Message>

export type ServerMessageKey = keyof typeof MESSAGES

/**
 * The message for a key in the request's language.
 *
 * `vars` fills `{name}` placeholders. Absent keys are left in place rather than blanked, so a
 * typo shows up as a visible `{n}` in testing instead of a sentence with a hole in it.
 */
export function serverMessage(
  key: ServerMessageKey,
  locale: RequestLocale,
  vars?: Record<string, string | number>,
): string {
  let text: string = MESSAGES[key][locale]
  if (vars) {
    for (const [k, v] of Object.entries(vars)) text = text.split(`{${k}}`).join(String(v))
  }
  return text
}

/** Exposed for the parity guard, which asserts every key carries both languages and differs. */
export const SERVER_MESSAGES: Record<string, Message> = MESSAGES
