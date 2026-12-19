// Startup landing page (/startup) dictionary — corporate introduction content for
// Google for Startups review, investors, and business partners. Layered over the
// base dictionary by useTranslation, same contract as ./w2 and ./w3. All page
// content lives here (business content separated from presentation); the section
// components under src/components/landing only render these keys.

export const en: Record<string, string> = {
  // Header
  'landing.nav.openApp': 'Open the app',
  'landing.nav.langLabel': 'Language',
  'landing.nav.label': 'Page sections',
  'landing.nav.product': 'Product',
  'landing.nav.pricing': 'Pricing',
  'landing.nav.download': 'Download',

  // 1. Hero
  'landing.hero.eyebrow': 'TappyAI — Vietnam-first Personal AI Agent',
  // Headline is split so the closing clause carries the brand's orange accent
  // (approved Hero reference, 2026-07-31). Both halves render as one sentence.
  'landing.hero.headlineLead': 'Turn everyday intentions into',
  'landing.hero.headlineAccent': 'informed decisions and real-world actions',
  'landing.hero.headline': 'Turn everyday intentions into informed decisions and real-world actions',
  'landing.hero.subtitle':
    'TappyAI is an AI-powered ecosystem that connects intelligence, discovery, social experiences, practical tools, and real-world services — built around how people in Vietnam eat, travel, shop, and live.',
  'landing.hero.learnMore': 'Explore the product',
  'landing.hero.download': 'Get the app',
  'landing.hero.screenshotAlt': 'TappyAI home screen — AI greeting card, category explorer, and daily tools',

  // 2. What is TappyAI
  'landing.what.title': 'What is TappyAI?',
  'landing.what.p1':
    'TappyAI is a Personal AI Agent built Vietnam-first. It is organized around what a person actually intends to do — eat, travel, plan, shop — rather than around separate app categories, so one experience carries context from understanding a situation, to comparing real options, to taking the next step. It is one product, not a collection of unrelated mini-apps.',
  'landing.what.p2':
    'TappyAI is available today on the web, on Google Play for Android, and on the Apple App Store for iOS. The interface is fully bilingual in Vietnamese and English.',

  // 3. Vision
  'landing.vision.title': 'Our vision',
  'landing.vision.p1':
    'Everyday decisions — where to eat, where to go, what a fair price is, whether a message is a scam — should take seconds, not searches across many apps. TappyAI aims to be a single trusted companion for daily life in Vietnam, combining AI reasoning with real-world information and honest community experiences.',
  'landing.vision.p2':
    'We build for Vietnam first: local services, local language, and local habits — implemented to an international engineering standard. TappyAI is product-ready and at an early stage; we do not publish usage or revenue figures.',

  // 4. Product pillars
  'landing.product.title': 'One product, five pillars',
  'landing.product.intro':
    'Every capability serves the same journey, so TappyAI feels like one experience rather than five separate apps.',
  'landing.journey.label': 'The TappyAI journey',
  'landing.journey.discover': 'Discover',
  'landing.journey.understand': 'Understand',
  'landing.journey.compare': 'Compare',
  'landing.journey.decide': 'Decide',
  'landing.journey.act': 'Act',
  'landing.pillar.intelligence.title': 'AI Intelligence Layer',
  'landing.pillar.intelligence.desc':
    'A conversational AI agent with real-time information retrieval, intelligent search, Deep Research and report generation, consultative recommendations, and planning support — on a multi-model architecture. It helps you understand a situation, compare alternatives, and decide.',
  'landing.pillar.discovery.title': 'Discovery & Commerce',
  'landing.pillar.discovery.desc':
    'Local, food, travel and accommodation discovery, shopping and deals, plus an Explore feed of short videos and community posts. Service integrations let you move from a recommendation to the provider.',
  'landing.pillar.tools.title': 'Smart Life Tools',
  'landing.pillar.tools.desc':
    'Practical tools for everyday problems: Scam Shield to help you spot online scams and digital fraud, Together for group plans, Split Bill, AI Planner, and more.',
  'landing.pillar.social.title': 'Social & Communication',
  'landing.pillar.social.desc':
    'An Explore community, Inbox messenger, interactions, and sharing — complementary ways to exchange real experiences with other people.',
  'landing.pillar.experience.title': 'Personal AI Experience',
  'landing.pillar.experience.desc':
    'One AI experience that connects the other four pillars, so what you discover can be understood, compared, and acted on without switching between apps.',

  // 4b. Availability
  'landing.avail.title': 'Available on web, Android and iOS',
  'landing.avail.intro': 'The same TappyAI experience on every platform. Choose how you want to start.',
  'landing.avail.web.title': 'Web',
  'landing.avail.web.desc': 'Open TappyAI in your browser — nothing to install.',
  'landing.avail.web.cta': 'Open the web app',
  'landing.avail.android.title': 'Android',
  'landing.avail.android.desc': 'Published on Google Play.',
  'landing.avail.android.cta': 'Get it on Google Play',
  'landing.avail.ios.title': 'iOS',
  'landing.avail.ios.desc': 'Published on the Apple App Store.',
  'landing.avail.ios.cta': 'Download on the App Store',
  'landing.avail.pricing': 'View subscription plans',

  // 4c. Recognition & platform relationships
  'landing.recog.title': 'Backed by trusted technology and platforms',
  'landing.recog.intro': 'Support, technology and service relationships that TappyAI can confirm today.',
  'landing.recog.google.title': 'Google for Startups',
  'landing.recog.google.desc': 'TappyAI receives official support through the Google for Startups Cloud Program.',
  'landing.recog.anthropic.title': 'Anthropic',
  'landing.recog.anthropic.desc': 'TappyAI uses Anthropic technology within its multi-model AI ecosystem.',
  'landing.recog.platforms.title': 'Platform relationships',
  'landing.recog.platforms.desc':
    'TappyAI has confirmed relationships with Agoda (accommodation), Vexere (intercity transport) and Lazada (shopping), so recommendations can lead to real services.',

  // 5. Key features
  'landing.features.title': 'Key features',
  'landing.features.chat.title': 'AI chat & planning',
  'landing.features.chat.desc':
    'Ask in your own words and get back a structured, brochure-style plan — real places with photos, ratings, merchant details, and community short-video reviews. Booking and shopping links are built in, so you can act on the answer instead of researching it yourself. Each recommendation is assembled from real businesses and community short-video reviews, grounded in current information.',
  'landing.features.reviews.title': 'Short-video reviews',
  'landing.features.reviews.desc':
    'A vertical video feed of authentic user-generated reviews, with likes, comments, saves, and shares.',
  'landing.features.sounds.title': 'Sounds & music',
  'landing.features.sounds.desc':
    'Reviews can include reusable audio tracks powered by a built-in licensed music library.',
  'landing.features.deals.title': 'Daily deals',
  'landing.features.deals.desc':
    'A hand-curated selection of offers from popular Vietnamese services, refreshed every day.',
  'landing.features.tools.title': 'Practical utilities',
  'landing.features.tools.desc':
    'Scam Shield, Together, Split Bill, AI Planner, translate, currency, document scan, and more — small tools for everyday situations.',
  'landing.features.bilingual.title': 'Bilingual by design',
  'landing.features.bilingual.desc':
    'The application interface can be switched between Vietnamese and English at any time.',

  // 6. Product screenshots
  'landing.shots.title': 'Product screenshots',
  'landing.shots.caption': 'Actual production interface, captured from the live product.',
  'landing.shots.home.label': 'Home',
  'landing.shots.home.alt': 'TappyAI home screen with AI greeting, categories, and daily tools',
  'landing.shots.chat.label': 'AI chat',
  'landing.shots.chat.alt': 'TappyAI chat screen with the Tappy assistant and suggested prompts',
  'landing.shots.reviews.label': 'Reviews feed',
  'landing.shots.reviews.alt': 'TappyAI short-video review feed with like, comment, and share actions',
  'landing.shots.travel.label': 'Trip planning',
  'landing.shots.travel.alt': 'TappyAI travel itinerary with a day-by-day plan, real hotels and restaurants, prices, maps and booking links',
  'landing.shots.deals.label': 'Daily deals',
  'landing.shots.deals.alt': 'TappyAI daily deals screen listing curated offers from popular services',

  // 7. Technology
  'landing.tech.title': 'Technology',
  'landing.tech.intro': 'TappyAI is built on a modern, proven stack.',
  'landing.tech.web.title': 'Web application',
  'landing.tech.web.desc': 'Next.js, React, and TypeScript with Tailwind CSS, deployed on Vercel.',
  'landing.tech.mobile.title': 'Mobile',
  'landing.tech.mobile.desc':
    'Native mobile applications built for Android (Kotlin + Jetpack Compose) and iOS (Swift + SwiftUI).',
  'landing.tech.ai.title': 'Multi-LLM AI Platform',
  'landing.tech.ai.desc':
    'Built on a provider-agnostic Multi-LLM architecture that orchestrates multiple AI models through a unified layer, including Anthropic technology.',
  'landing.tech.data.title': 'Backend & data',
  'landing.tech.data.desc': 'Supabase — PostgreSQL, authentication, and row-level security — with media storage on Vercel Blob.',
  'landing.tech.ops.title': 'Analytics & payments',
  'landing.tech.ops.desc': 'PostHog product analytics and Stripe subscription billing.',

  // 8. About
  'landing.about.title': 'About TappyAI',
  'landing.about.p1':
    'TappyAI is built in Vietnam by Huy Phạm, who previously founded consumer internet ventures and kept meeting the same unsolved friction: deciding where to eat, judging whether a price is fair, or planning a trip still means searching across multiple disconnected apps and information sources, with reviews nobody can verify. Web, mobile, AI, and infrastructure are designed and engineered entirely in-house.',
  'landing.about.p2':
    'The mission is to help people turn intention into action with the least possible effort and the greatest possible confidence. The longer-term vision is a trusted everyday assistant that people in Vietnam rely on to discover, decide, plan, and act — a role earned by being genuinely useful and honest, not by competing for attention.',

  // 9. Contact
  'landing.contact.title': 'Contact & support',
  'landing.contact.support.label': 'Support',
  'landing.contact.founder.label': 'Founder & CEO',
  'landing.contact.founder.name': 'HUY PHẠM',
  'landing.contact.founder.bio1':
    'Entrepreneur and technology business leader with more than 15 years of experience building digital businesses, marketplaces, e-commerce ecosystems, and strategic partnerships in Vietnam.',
  'landing.contact.founder.bio2':
    'Throughout his career, Huy has worked across startups and technology companies, leading business development, enterprise partnerships, and go-to-market initiatives while collaborating closely with product and engineering teams.',
  'landing.contact.founder.bio3':
    'He previously founded consumer internet ventures, including Foodnow.vn and Mía Store, gaining first-hand experience in product development, operations, customer acquisition, and startup execution.',
  'landing.contact.founder.bio4':
    'Today, he is the Founder & CEO of TappyAI, an AI-powered consumer platform designed to simplify everyday life through conversational AI, local discovery, and intelligent recommendations. His long-term vision is to make AI practical, accessible, and useful for millions of people across Vietnam and Southeast Asia.',
  'landing.contact.website.label': 'Official website',

  // 10. Footer
  'landing.footer.legalNavLabel': 'Legal',
  'landing.footer.pricing': 'Pricing',
  'landing.footer.about': 'About',
  'landing.footer.terms': 'Terms of Service',
  'landing.footer.privacy': 'Privacy Policy',
  'landing.footer.copyrightPolicy': 'Copyright Policy',
  'landing.footer.support': 'Support',
  'landing.footer.rights': '© 2026 TappyAI. All rights reserved.',
}

export const vi: Record<string, string> = {
  // Header
  'landing.nav.openApp': 'Mở ứng dụng',
  'landing.nav.langLabel': 'Ngôn ngữ',
  'landing.nav.label': 'Các phần của trang',
  'landing.nav.product': 'Sản phẩm',
  'landing.nav.pricing': 'Bảng giá',
  'landing.nav.download': 'Tải ứng dụng',

  // 1. Hero
  'landing.hero.eyebrow': 'TappyAI — Trợ lý AI cá nhân, ưu tiên Việt Nam',
  'landing.hero.headlineLead': 'Biến nhu cầu hằng ngày thành',
  'landing.hero.headlineAccent': 'quyết định sáng suốt và hành động thực tế',
  'landing.hero.headline': 'Biến nhu cầu hằng ngày thành quyết định sáng suốt và hành động thực tế',
  'landing.hero.subtitle':
    'TappyAI là hệ sinh thái AI kết nối trí tuệ nhân tạo, khám phá, trải nghiệm xã hội, công cụ thiết thực và dịch vụ đời thực — xây dựng quanh cách người Việt ăn uống, đi lại, mua sắm và sinh hoạt.',
  'landing.hero.learnMore': 'Khám phá sản phẩm',
  'landing.hero.download': 'Tải ứng dụng',
  'landing.hero.screenshotAlt': 'Màn hình chính TappyAI — thẻ chào AI, khám phá theo danh mục và tiện ích hằng ngày',

  // 2. What is TappyAI
  'landing.what.title': 'TappyAI là gì?',
  'landing.what.p1':
    'TappyAI là trợ lý AI cá nhân ưu tiên Việt Nam. Sản phẩm được tổ chức quanh điều người dùng thật sự muốn làm — ăn gì, đi đâu, lên kế hoạch ra sao, mua ở đâu — thay vì chia nhỏ theo từng loại ứng dụng, nên một trải nghiệm duy nhất mang theo ngữ cảnh từ việc hiểu vấn đề, so sánh các lựa chọn thực tế, đến bước hành động tiếp theo. Đây là một sản phẩm thống nhất, không phải tập hợp các ứng dụng nhỏ rời rạc.',
  'landing.what.p2':
    'TappyAI hiện có mặt trên web, trên Google Play cho Android và trên Apple App Store cho iOS. Giao diện hỗ trợ song ngữ Việt – Anh.',

  // 3. Vision
  'landing.vision.title': 'Tầm nhìn',
  'landing.vision.p1':
    'Những quyết định hằng ngày — ăn ở đâu, đi đâu, giá bao nhiêu là hợp lý, tin nhắn này có phải lừa đảo không — nên mất vài giây, thay vì phải tìm kiếm qua nhiều ứng dụng. TappyAI hướng tới trở thành người bạn đồng hành tin cậy cho đời sống hằng ngày tại Việt Nam, kết hợp suy luận của AI với thông tin đời thực và trải nghiệm chân thực của cộng đồng.',
  'landing.vision.p2':
    'Chúng tôi xây dựng cho Việt Nam trước tiên: dịch vụ địa phương, ngôn ngữ địa phương, thói quen địa phương — với chuẩn mực kỹ thuật quốc tế. TappyAI đã sẵn sàng ra mắt sản phẩm và đang ở giai đoạn đầu; chúng tôi không công bố số liệu người dùng hay doanh thu.',

  // 4. Product pillars
  'landing.product.title': 'Một sản phẩm, năm trụ cột',
  'landing.product.intro':
    'Mọi tính năng phục vụ cùng một hành trình, để TappyAI là một trải nghiệm thống nhất thay vì năm ứng dụng riêng lẻ.',
  'landing.journey.label': 'Hành trình cùng TappyAI',
  'landing.journey.discover': 'Khám phá',
  'landing.journey.understand': 'Thấu hiểu',
  'landing.journey.compare': 'So sánh',
  'landing.journey.decide': 'Quyết định',
  'landing.journey.act': 'Hành động',
  'landing.pillar.intelligence.title': 'Tầng trí tuệ AI',
  'landing.pillar.intelligence.desc':
    'Trợ lý AI hội thoại với tra cứu thông tin theo thời gian thực, tìm kiếm thông minh, Deep Research và tạo báo cáo, tư vấn gợi ý và hỗ trợ lập kế hoạch — trên kiến trúc đa mô hình. Giúp bạn hiểu tình huống, so sánh các lựa chọn và quyết định.',
  'landing.pillar.discovery.title': 'Khám phá & Thương mại',
  'landing.pillar.discovery.desc':
    'Khám phá địa điểm, ẩm thực, du lịch và lưu trú, mua sắm và ưu đãi, cùng bảng tin Explore gồm video ngắn và bài đăng cộng đồng. Tích hợp dịch vụ giúp bạn đi từ gợi ý đến nhà cung cấp.',
  'landing.pillar.tools.title': 'Tiện ích đời sống thông minh',
  'landing.pillar.tools.desc':
    'Công cụ thiết thực cho vấn đề hằng ngày: Scam Shield giúp nhận biết lừa đảo trực tuyến, Together cho kế hoạch nhóm, Chia hóa đơn, AI Planner và nhiều hơn nữa.',
  'landing.pillar.social.title': 'Xã hội & Giao tiếp',
  'landing.pillar.social.desc':
    'Cộng đồng Explore, hộp thư Inbox, tương tác và chia sẻ — những cách bổ trợ để trao đổi trải nghiệm thật với người khác.',
  'landing.pillar.experience.title': 'Trải nghiệm AI cá nhân',
  'landing.pillar.experience.desc':
    'Một trải nghiệm AI kết nối bốn trụ cột còn lại, để điều bạn khám phá có thể được thấu hiểu, so sánh và hành động mà không phải chuyển qua lại giữa nhiều ứng dụng.',

  // 4b. Availability
  'landing.avail.title': 'Có mặt trên web, Android và iOS',
  'landing.avail.intro': 'Cùng một trải nghiệm TappyAI trên mọi nền tảng. Chọn cách bạn muốn bắt đầu.',
  'landing.avail.web.title': 'Web',
  'landing.avail.web.desc': 'Mở TappyAI ngay trên trình duyệt — không cần cài đặt.',
  'landing.avail.web.cta': 'Mở ứng dụng web',
  'landing.avail.android.title': 'Android',
  'landing.avail.android.desc': 'Đã phát hành trên Google Play.',
  'landing.avail.android.cta': 'Tải trên Google Play',
  'landing.avail.ios.title': 'iOS',
  'landing.avail.ios.desc': 'Đã phát hành trên Apple App Store.',
  'landing.avail.ios.cta': 'Tải trên App Store',
  'landing.avail.pricing': 'Xem các gói đăng ký',

  // 4c. Recognition & platform relationships
  'landing.recog.title': 'Đồng hành cùng công nghệ và nền tảng uy tín',
  'landing.recog.intro': 'Những hỗ trợ, công nghệ và quan hệ dịch vụ mà TappyAI có thể xác nhận hiện nay.',
  'landing.recog.google.title': 'Google for Startups',
  'landing.recog.google.desc': 'TappyAI được hỗ trợ chính thức thông qua chương trình Google for Startups Cloud Program.',
  'landing.recog.anthropic.title': 'Anthropic',
  'landing.recog.anthropic.desc': 'TappyAI sử dụng công nghệ của Anthropic trong hệ sinh thái AI đa mô hình.',
  'landing.recog.platforms.title': 'Quan hệ với các nền tảng',
  'landing.recog.platforms.desc':
    'TappyAI có quan hệ đã xác nhận với Agoda (lưu trú), Vexere (vận tải liên tỉnh) và Lazada (mua sắm), để gợi ý có thể dẫn tới dịch vụ thực tế.',

  // 5. Key features
  'landing.features.title': 'Tính năng chính',
  'landing.features.chat.title': 'Chat AI & lập kế hoạch',
  'landing.features.chat.desc':
    'Hỏi bằng ngôn ngữ thường ngày và nhận lại lịch trình có cấu trúc như một cẩm nang — địa điểm có thật kèm hình ảnh, đánh giá, thông tin quán và review video ngắn từ cộng đồng. Link đặt chỗ, mua sắm gắn sẵn để bạn hành động ngay, thay vì phải tự đi tìm lại từ đầu. Mỗi gợi ý được dựng từ cơ sở kinh doanh có thật và review video ngắn từ cộng đồng, dựa trên thông tin hiện hành.',
  'landing.features.reviews.title': 'Review video ngắn',
  'landing.features.reviews.desc':
    'Bảng tin video dọc với các review chân thực từ người dùng thật, kèm lượt thích, bình luận, lưu và chia sẻ.',
  'landing.features.sounds.title': 'Âm thanh & âm nhạc',
  'landing.features.sounds.desc':
    'Mỗi review có thể gắn một âm thanh dùng lại được, cùng thư viện nhạc bản quyền và âm thanh gốc từ người dùng.',
  'landing.features.deals.title': 'Deal mỗi ngày',
  'landing.features.deals.desc':
    'Danh sách ưu đãi chọn lọc từ các dịch vụ phổ biến tại Việt Nam, làm mới mỗi ngày.',
  'landing.features.tools.title': 'Tiện ích thiết thực',
  'landing.features.tools.desc':
    'Scam Shield, Together, Chia hóa đơn, AI Planner, dịch thuật, tiền tệ, quét tài liệu và nhiều hơn nữa — những công cụ nhỏ cho tình huống hằng ngày.',
  'landing.features.bilingual.title': 'Song ngữ từ thiết kế',
  'landing.features.bilingual.desc':
    'Giao diện ứng dụng có thể chuyển đổi giữa tiếng Việt và tiếng Anh bất kỳ lúc nào.',

  // 6. Product screenshots
  'landing.shots.title': 'Hình ảnh sản phẩm',
  'landing.shots.caption': 'Giao diện thực tế, chụp trực tiếp từ sản phẩm đang vận hành.',
  'landing.shots.home.label': 'Trang chủ',
  'landing.shots.home.alt': 'Màn hình chính TappyAI với lời chào AI, danh mục và tiện ích hằng ngày',
  'landing.shots.chat.label': 'Chat AI',
  'landing.shots.chat.alt': 'Màn hình chat TappyAI với trợ lý Tappy và các gợi ý câu hỏi',
  'landing.shots.reviews.label': 'Bảng tin review',
  'landing.shots.reviews.alt': 'Bảng tin video review ngắn của TappyAI với thao tác thích, bình luận, chia sẻ',
  'landing.shots.travel.label': 'Lên lịch trình',
  'landing.shots.travel.alt': 'Lịch trình du lịch của TappyAI với kế hoạch theo từng ngày, khách sạn và nhà hàng có thật, giá tiền, bản đồ và link đặt chỗ',
  'landing.shots.deals.label': 'Deal mỗi ngày',
  'landing.shots.deals.alt': 'Màn hình deal mỗi ngày của TappyAI với các ưu đãi chọn lọc',

  // 7. Technology
  'landing.tech.title': 'Công nghệ',
  'landing.tech.intro': 'TappyAI được xây dựng trên nền tảng công nghệ hiện đại, đã được kiểm chứng.',
  'landing.tech.web.title': 'Ứng dụng web',
  'landing.tech.web.desc': 'Next.js, React và TypeScript với Tailwind CSS, triển khai trên Vercel.',
  'landing.tech.mobile.title': 'Di động',
  'landing.tech.mobile.desc':
    'Ứng dụng di động native dành cho Android (Kotlin + Jetpack Compose) và iOS (Swift + SwiftUI).',
  'landing.tech.ai.title': 'Nền tảng AI Multi-LLM',
  'landing.tech.ai.desc':
    'Được xây dựng trên kiến trúc Multi-LLM độc lập với nhà cung cấp, điều phối nhiều mô hình AI qua một lớp thống nhất, trong đó có công nghệ của Anthropic.',
  'landing.tech.data.title': 'Backend & dữ liệu',
  'landing.tech.data.desc': 'Supabase — PostgreSQL, xác thực và bảo mật cấp dòng (RLS) — cùng lưu trữ media trên Vercel Blob.',
  'landing.tech.ops.title': 'Phân tích & thanh toán',
  'landing.tech.ops.desc': 'Phân tích sản phẩm PostHog và thanh toán thuê bao Stripe.',

  // 8. About
  'landing.about.title': 'Về TappyAI',
  'landing.about.p1':
    'TappyAI được xây dựng tại Việt Nam bởi Huy Phạm, người từng sáng lập các dự án internet cho người dùng và liên tục gặp lại một vướng mắc chưa được giải quyết: chọn chỗ ăn, biết giá thế nào là hợp lý hay sắp xếp một chuyến đi vẫn phải tìm kiếm qua nhiều ứng dụng và nguồn thông tin rời rạc, cùng những bài review khó kiểm chứng. Web, di động, AI và hạ tầng đều do đội ngũ tự thiết kế và phát triển toàn bộ.',
  'landing.about.p2':
    'Sứ mệnh của TappyAI là giúp người dùng biến ý định thành hành động với ít công sức nhất và sự chắc chắn cao nhất. Tầm nhìn dài hạn là trở thành trợ lý thường ngày đáng tin cậy để người Việt khám phá, quyết định, lên kế hoạch và hành động — vị trí chỉ có được bằng sự hữu ích và trung thực, không phải bằng cách giành giật sự chú ý.',

  // 9. Contact
  'landing.contact.title': 'Liên hệ & hỗ trợ',
  'landing.contact.support.label': 'Hỗ trợ',
  'landing.contact.founder.label': 'Nhà sáng lập & CEO',
  'landing.contact.founder.name': 'HUY PHẠM',
  'landing.contact.founder.bio1':
    'Doanh nhân và nhà lãnh đạo kinh doanh công nghệ với hơn 15 năm kinh nghiệm xây dựng các doanh nghiệp số, sàn giao dịch, hệ sinh thái thương mại điện tử và quan hệ đối tác chiến lược tại Việt Nam.',
  'landing.contact.founder.bio2':
    'Trong suốt sự nghiệp, Huy đã làm việc tại nhiều startup và công ty công nghệ, dẫn dắt phát triển kinh doanh, quan hệ đối tác doanh nghiệp và các sáng kiến go-to-market, đồng thời phối hợp chặt chẽ với đội ngũ sản phẩm và kỹ thuật.',
  'landing.contact.founder.bio3':
    'Trước đây, anh từng sáng lập các dự án internet tiêu dùng, bao gồm Foodnow.vn và Mía Store, tích lũy kinh nghiệm thực tiễn về phát triển sản phẩm, vận hành, thu hút khách hàng và triển khai startup.',
  'landing.contact.founder.bio4':
    'Hiện tại, anh là Nhà sáng lập & CEO của TappyAI — nền tảng tiêu dùng ứng dụng AI được thiết kế để đơn giản hóa cuộc sống hằng ngày thông qua AI hội thoại, khám phá địa phương và gợi ý thông minh. Tầm nhìn dài hạn của anh là đưa AI trở nên thiết thực, dễ tiếp cận và hữu ích cho hàng triệu người tại Việt Nam và Đông Nam Á.',
  'landing.contact.website.label': 'Website chính thức',

  // 10. Footer
  'landing.footer.legalNavLabel': 'Pháp lý',
  'landing.footer.pricing': 'Bảng giá',
  'landing.footer.about': 'Giới thiệu',
  'landing.footer.terms': 'Điều khoản sử dụng',
  'landing.footer.privacy': 'Chính sách bảo mật',
  'landing.footer.copyrightPolicy': 'Chính sách bản quyền',
  'landing.footer.support': 'Hỗ trợ',
  'landing.footer.rights': '© 2026 TappyAI. Bảo lưu mọi quyền.',
}
