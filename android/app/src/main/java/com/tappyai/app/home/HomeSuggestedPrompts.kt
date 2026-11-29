package com.tappyai.app.home

import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

/**
 * One "Hỏi Tappy thử" card's content — the web's `SuggestedPrompt` (`src/lib/suggestedPrompts.ts`), as iOS
 * `HomeSuggestedPrompt` carries it. [category] is one of food / shopping / entertainment / travel / spa /
 * general; only `general` (any-topic) prompts carry a [topic] (work, study, money, health, family, news,
 * tech, writing). [tone] is the badge tint key: the category, or `cafe` for the amber café prompts.
 */
internal data class HomeSuggestedPrompt(
    val text: String,
    val textEn: String,
    val category: String,
    val topic: String?,
    val emoji: String,
    val tone: String,
)

/**
 * Port of the web's `getDynamicPrompts(hour, day, memory, gender, count)` for the signed-out / no-memory /
 * no-gender case — what Home has (the same cut iOS `HomeSuggestedPrompts` makes). Selection is random exactly
 * like the web (`shuffle`); a test injects the [Random].
 */
internal object HomeSuggestedPrompts {

    /** Web `page.tsx:83`: hour and weekday (0 = Sunday) in Vietnam time. */
    private val vietnam: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

    fun vietnamHourAndDay(nowMillis: Long): Pair<Int, Int> {
        val t = Instant.ofEpochMilli(nowMillis).atZone(vietnam)
        return t.hour to (t.dayOfWeek.value % 7)
    }

    fun get(hour: Int, dayOfWeek: Int, count: Int = 5, random: Random = Random.Default): List<HomeSuggestedPrompt> {
        // 1. Time-based base pool (web ts:282-287)
        val basePool = when {
            hour in 5..8 -> morning
            hour in 11..13 -> lunch
            hour in 14..16 -> afternoon
            hour in 17..19 -> evening
            hour >= 20 -> night
            else -> morning
        }
        // 2. Day-of-week pool (ts:291-293)
        val dayPool = when (dayOfWeek) {
            in 1..3 -> weekday
            4, 5 -> thuFri
            else -> weekend
        }
        // 3-4. The witty pool stands in for the gender pool; merge and shuffle (ts:296-309)
        val genderPool = witty.shuffled(random)
        val pool = (genderPool.take(4) + basePool + dayPool + witty.take(3) + discovery).shuffled(random)

        // Dedupe by text (ts:350-355)
        val seen = HashSet<String>()
        val candidates = pool.filter { seen.add(it.text) }

        // 6. At least half the strip is any-topic; the rest keeps vertical diversity; they alternate, any-topic first (ts:357-371).
        val generalCount = minOf((count + 1) / 2, general.size)
        val picked = general.shuffled(random).take(generalCount)
        val verticals = candidates.filter { it.category != "general" }
        val rest = diversifyByCategory(verticals, count - picked.size, random)
        val selected = ArrayList<Item>()
        var i = 0
        while (selected.size < picked.size + rest.size) {
            if (i < picked.size) selected += picked[i]
            if (i < rest.size) selected += rest[i]
            i++
        }
        return selected.map { it.prompt }
    }

    /** Web `diversifyByCategory` (ts:251-271): round-robin across categories (order shuffled, order inside a category kept); the category used last never opens the next lap. */
    internal fun diversifyByCategory(items: List<Item>, count: Int, random: Random): List<Item> {
        val order = ArrayList<String>()
        val buckets = HashMap<String, ArrayList<Item>>()
        for (p in items) {
            if (buckets[p.category] == null) order += p.category
            buckets.getOrPut(p.category) { ArrayList() } += p
        }
        val queues = order.shuffled(random).map { ArrayDeque(buckets[it].orEmpty()) }
        val out = ArrayList<Item>()
        while (out.size < count && queues.any { it.isNotEmpty() }) {
            val lastCat = out.lastOrNull()?.category
            val lap = queues.indices.filter { queues[it].isNotEmpty() }.toMutableList()
            if (lap.size > 1 && lastCat != null && queues[lap[0]].first().category == lastCat) lap.add(lap.removeAt(0))
            for (q in lap) {
                if (out.size >= count) break
                out += queues[q].removeFirst()
            }
        }
        return out
    }

    internal class Item(
        val text: String,
        val textEn: String,
        val category: String,
        val topic: String? = null,
        val emoji: String? = null,
        val cafe: Boolean = false,
    ) {
        val prompt: HomeSuggestedPrompt
            get() = HomeSuggestedPrompt(text, textEn, category, topic, emoji ?: DEFAULT_EMOJI[category] ?: "✨", if (cafe) "cafe" else category)
    }

    /** Web `DEFAULT_EMOJI` (ts:40-47). */
    private val DEFAULT_EMOJI = mapOf("food" to "🍜", "shopping" to "🛍️", "entertainment" to "🎮", "travel" to "✈️", "spa" to "💆", "general" to "💡")

    // ── Pools (web ts:62-242, verbatim wording) ──

    internal val witty = listOf(
        Item("\"Ăn gì?\" — câu hỏi khó nhất ngày. Tappy quyết hộ luôn 🤔", "\"What to eat?\" — the hardest question of the day. Let Tappy decide 🤔", "food"),
        Item("Hôm nay tự thưởng một cái gì đó đi, xứng đáng mà 🎁", "Treat yourself to something today, you deserve it 🎁", "entertainment"),
        Item("Tìm quán ngon không cần hỏi cả group chat nữa", "Find a great spot without asking the whole group chat", "food"),
        Item("Deadline xong rồi — tối nay ăn gì cho xứng? 🎉", "Deadline done — what dinner does that deserve? 🎉", "food"),
        Item("Đặt đồ ăn thôi, hôm nay không muốn quyết định thêm gì 😌", "Just order food — no more decisions today 😌", "food"),
        Item("Tìm chỗ ngồi đủ ngon để gọi là \"đang làm việc\" 💼", "Find a spot nice enough to count as \"working\" 💼", "food", emoji = "☕", cafe = true),
        Item("Bữa ăn ngon nhất là bữa ăn không cần nấu 😏", "The best meal is the one you don't have to cook 😏", "food"),
        Item("Giá như có người quyết chỗ ăn hộ... à có rồi, là Tappy 😄", "If only someone picked where to eat for you... oh wait, that's Tappy 😄", "food"),
        Item("Deal hôm nay có gì để biện hộ cho ví tiền không? 💸", "Any deals today to justify to my wallet? 💸", "shopping"),
        Item("Chỗ đẹp, ngon, không đắt — unicorn hay có thật?", "Pretty, tasty, not pricey — a unicorn or the real deal?", "food"),
        Item("Cần kế hoạch cho buổi tối không cần nghĩ quá nhiều", "Need an evening plan that requires zero overthinking", "entertainment"),
        Item("Đi đâu cuối tuần mà về không muốn đi làm sớm hơn?", "Where to go this weekend that won't make Monday feel worse?", "travel"),
    )

    internal val morning = listOf(
        Item("Sáng nay ăn gì? Gợi ý quán ăn sáng ngon gần đây", "What's for breakfast? Suggest good breakfast spots nearby", "food"),
        Item("Cà phê yên tĩnh để làm việc buổi sáng?", "A quiet café for morning work?", "food", emoji = "☕", cafe = true),
        Item("Bún bò, phở hay bánh mì ngon sáng nay?", "Bún bò, phở or bánh mì — what sounds good this morning?", "food"),
        Item("Cà phê sáng không đông, ngồi được lâu?", "A morning café that's not crowded and good for a long sit?", "food", emoji = "☕", cafe = true),
        Item("Ăn sáng nhẹ, healthy gần chỗ làm?", "A light, healthy breakfast near work?", "food"),
        Item("Cà phê take away ngon và nhanh buổi sáng?", "Good, quick takeaway coffee this morning?", "food", emoji = "☕", cafe = true),
        Item("Quán bánh mì ngon, không xếp hàng lâu?", "A good bánh mì spot without a long queue?", "food"),
        Item("Sáng nay ngủ dậy muộn, ăn gì nhanh nhỉ? ⏰", "Overslept this morning — what's quick to eat? ⏰", "food"),
        Item("Cà phê sáng mà đến không muộn — liệu có khả thi? 🤔", "Morning coffee without being late — is that even possible? 🤔", "food", emoji = "☕", cafe = true),
    )

    internal val lunch = listOf(
        Item("Hôm nay ăn trưa ở đâu ngon gần đây?", "Where's a good lunch nearby today?", "food"),
        Item("Quán cơm ngon, không phải chờ lâu?", "A good rice place without a long wait?", "food"),
        Item("Cơm văn phòng bình dân gần khu vực này?", "An affordable office lunch near this area?", "food"),
        Item("Bún/phở/mì trưa nay ăn gì ngon?", "Bún, phở or noodles — what's good for lunch today?", "food"),
        Item("Đặt đồ ăn trưa qua ShopeeFood có gì ngon?", "What's good for lunch delivery on ShopeeFood?", "food"),
        Item("Cơm gà hay cơm sườn, quán nào ngon nhất gần đây?", "Cơm gà or cơm sườn — which spot is best nearby?", "food"),
        Item("11h rồi, họp xong là chạy đi ăn ngay — chỗ nào nhanh? 🏃", "It's 11 already, sprinting to lunch right after the meeting — where's fast? 🏃", "food"),
        Item("Ăn trưa một mình mà không thấy buồn — quán nào hay? 😄", "Lunch alone without feeling lonely — any good spots? 😄", "food"),
    )

    internal val afternoon = listOf(
        Item("Cà phê buổi chiều, chỗ nào có view đẹp?", "Afternoon coffee — where has a nice view?", "food", emoji = "☕", cafe = true),
        Item("Deal spa chiều nay, thư giãn sau giờ làm?", "Spa deals this afternoon to unwind after work?", "spa"),
        Item("Bánh ngọt + cà phê chiều ở đâu ngon?", "Where's good for afternoon coffee + pastries?", "food", emoji = "☕", cafe = true),
        Item("Chỗ ngồi làm việc yên tĩnh, wifi tốt buổi chiều?", "A quiet work spot with good wifi this afternoon?", "food", emoji = "☕", cafe = true),
        Item("Trà sữa hay đồ uống mát lạnh chiều nay ngon?", "Bubble tea or a cold drink — what's good this afternoon?", "food", emoji = "🧋", cafe = true),
        Item("Nail + spa nhanh, xong trước 18h gần đây?", "Quick nails + spa nearby, done before 6pm?", "spa"),
        Item("Chiều nay cần relax, spa massage ở đâu ngon?", "Need to relax this afternoon — where's a good spa massage?", "spa"),
        Item("3h chiều — buồn ngủ hay cà phê? Tappy gợi ý đi ☕", "3pm — nap or coffee? Tappy, suggest something ☕", "food", emoji = "☕", cafe = true),
        Item("Chiều nay trốn office một tí — cà phê chỗ nào ổn? 😏", "Sneaking out of the office this afternoon — which café works? 😏", "food", emoji = "☕", cafe = true),
    )

    internal val evening = listOf(
        Item("Tối nay ăn gì với gia đình hay bạn bè?", "What to eat tonight with family or friends?", "food"),
        Item("Bar hoặc café nghe nhạc tối nay ở đâu?", "A bar or café with music tonight — where to?", "entertainment"),
        Item("Nhà hàng tối nay, không cần đặt trước?", "A restaurant tonight, no reservation needed?", "food"),
        Item("Quán lẩu hoặc nướng tối nay gần đây?", "Hotpot or BBQ nearby tonight?", "food"),
        Item("Xem phim tối nay, rạp nào còn chỗ?", "Movie tonight — which cinema still has seats?", "entertainment"),
        Item("Happy hour tối nay ở bar nào ngon?", "Which bar has a good happy hour tonight?", "entertainment"),
        Item("Quán hải sản tươi sống tối nay gần đây?", "Fresh seafood nearby tonight?", "food"),
        Item("Tối nay muốn đi đâu đó — không cần nghĩ nhiều, Tappy đề xuất đi", "Want to go somewhere tonight — no overthinking, Tappy, you pick", "entertainment"),
        Item("Ăn gì tối nay mà cả nhóm không cãi nhau? 😂", "What dinner won't start a group argument tonight? 😂", "food"),
    )

    internal val night = listOf(
        Item("Đêm nay có gì vui không?", "Anything fun going on tonight?", "entertainment"),
        Item("Quán nhậu ngon, không quá ồn tối nay?", "A good drinking spot tonight that's not too loud?", "food"),
        Item("Bia hơi hay cocktail bar tối nay ở đâu?", "Bia hơi or a cocktail bar — where to tonight?", "entertainment"),
        Item("Đồ ăn khuya ngon ship nhanh gần đây?", "Good late-night food with fast delivery nearby?", "food"),
        Item("Quán cà phê mở khuya, ngồi chill được?", "A café open late, good for chilling?", "food", emoji = "☕", cafe = true),
        Item("Đặt pizza/burger khuya giao nhanh?", "Late-night pizza/burger with fast delivery?", "food"),
        Item("Karaoke tối nay, chỗ nào giá ok?", "Karaoke tonight — where has decent prices?", "entertainment"),
        Item("Khuya rồi mà vẫn chưa ngủ được — đặt gì ăn vặt thôi 🌙", "It's late and sleep isn't happening — let's order a snack 🌙", "food"),
        Item("Mì tôm hay order đồ ăn khuya? Tappy chọn hộ đi 😴", "Instant noodles or late-night delivery? Tappy, you choose 😴", "food"),
    )

    internal val weekday = listOf(
        Item("Cà phê làm việc đầu tuần, chỗ nào yên tĩnh?", "A quiet café to start the work week?", "food", emoji = "☕", cafe = true),
        Item("Ăn uống healthy đầu tuần, quán nào ngon?", "Healthy eats to kick off the week — which spot is good?", "food"),
        Item("Cơm bình dân gần văn phòng đầu tuần?", "An affordable lunch near the office to start the week?", "food"),
        Item("Thứ 2 lại rồi... ăn gì để đỡ buồn hơn nhỉ? 😅", "Monday again... what to eat to make it hurt less? 😅", "food"),
    )

    internal val thuFri = listOf(
        Item("Spa thư giãn cuối tuần sắp tới, đặt trước ở đâu?", "A relaxing spa for the coming weekend — where to book ahead?", "spa"),
        Item("Kế hoạch tối thứ 6 đi đâu chơi?", "Friday night plans — where to go?", "entertainment"),
        Item("Happy hour thứ 6 ở bar nào ngon?", "Which bar has a good Friday happy hour?", "entertainment"),
        Item("Dinner cuối tuần, nhà hàng nào cần đặt trước?", "Weekend dinner — which restaurants need a reservation?", "food"),
        Item("Thứ 6 rồi! Tối nay ăn gì xứng tầm với cả tuần làm việc? 🎊", "It's Friday! What dinner is worthy of the whole work week? 🎊", "food"),
    )

    internal val weekend = listOf(
        Item("Cuối tuần đi đâu chơi gần thành phố?", "Where to go this weekend near the city?", "travel"),
        Item("Khách sạn staycation cuối tuần giá tốt?", "A good-value staycation hotel this weekend?", "travel"),
        Item("Hoạt động vui cuối tuần cho cả gia đình?", "Fun weekend activities for the whole family?", "entertainment"),
        Item("Resort nghỉ dưỡng 1-2 ngày gần thành phố?", "A 1-2 day resort getaway near the city?", "travel"),
        Item("Buffet cuối tuần ngon, không phải đặt trước?", "A good weekend buffet, no booking needed?", "food"),
        Item("Điểm check-in đẹp cuối tuần gần đây?", "Pretty photo spots nearby this weekend?", "travel"),
        Item("Cuối tuần mà ở nhà thì... thôi đi đâu đó đi 😄", "Staying home on a weekend? Nah... let's go somewhere 😄", "entertainment"),
        Item("Kế hoạch cuối tuần: không plan gì cả, Tappy gợi ý hộ đi", "Weekend plan: no plan at all — Tappy, suggest something", "entertainment"),
    )

    /** Cross-vertical discovery, merged into every draw (ts:213-222). */
    internal val discovery = listOf(
        Item("Đang có deal hay khuyến mãi nào đáng mua gần đây không?", "Any worthwhile deals or promotions nearby right now?", "shopping"),
        Item("Trung tâm thương mại nào đang sale, đi dạo mua sắm một vòng?", "Which mall has a sale on — a little shopping stroll?", "shopping"),
        Item("Gợi ý lịch trình du lịch 2 ngày 1 đêm gần đây?", "A 2-day, 1-night trip itinerary nearby?", "travel"),
        Item("Nên đi du lịch đâu dịp nghỉ lễ sắp tới?", "Where should I travel for the next holiday?", "travel"),
        Item("Tối nay có phim hay hoặc sự kiện gì đáng đi không?", "Any good movie or event worth going to tonight?", "entertainment"),
        Item("Chỗ vui chơi giải trí cho nhóm bạn cuối tuần này?", "Somewhere fun for a group of friends this weekend?", "entertainment"),
        Item("Spa hoặc massage thư giãn sau một tuần mệt?", "A spa or massage to unwind after a tiring week?", "spa"),
        Item("Phòng gym, yoga hoặc chỗ chăm sóc sức khoẻ gần đây?", "A gym, yoga studio or wellness spot nearby?", "spa"),
    )

    /** Any-topic prompts, each authored with the topic its card picture follows (ts:225-242). */
    internal val general = listOf(
        Item("Mình đang phân vân giữa hai lời mời làm việc — giúp mình cân nhắc nhé?", "I'm torn between two job offers — can you help me weigh them?", "general", topic = "work"),
        Item("Nên học cao học hay đi làm ngay sau khi ra trường?", "Grad school or start working right after graduating?", "general", topic = "study", emoji = "🎓"),
        Item("Có một khoản tiền nhàn rỗi: nên trả nợ hay để tiết kiệm?", "I have spare money: pay off debt or save it?", "general", topic = "money", emoji = "💰"),
        Item("Giải thích giúp mình lãi kép là gì, cho ví dụ dễ hiểu", "Explain compound interest with an easy example", "general", topic = "money", emoji = "📈"),
        Item("Viết lại giúp mình email xin nghỉ phép cho lịch sự hơn", "Help me rewrite a leave-request email so it sounds more polite", "general", topic = "writing", emoji = "✉️"),
        Item("Mình hay ngủ muộn rồi mệt cả ngày — đổi thói quen thế nào cho dễ?", "I stay up late and feel tired all day — how can I change the habit?", "general", topic = "health", emoji = "😴"),
        Item("Làm sao nói chuyện với người thân khi hai bên đang hơi căng về chuyện tiền?", "How do I talk to a family member when money is causing tension?", "general", topic = "family", emoji = "💬"),
        Item("Laptop hay MacBook cho người mới học lập trình?", "Laptop or MacBook for someone learning to code?", "general", topic = "tech", emoji = "💻"),
        Item("Chuẩn bị gì cho buổi phỏng vấn trong 2 ngày tới?", "How should I prepare for an interview in two days?", "general", topic = "work", emoji = "🗂️"),
        Item("Giải thích giúp mình lạm phát ảnh hưởng thế nào đến tiền tiết kiệm", "Explain how inflation affects my savings", "general", topic = "money", emoji = "📉"),
        Item("Tin tức nổi bật hôm nay có gì đáng chú ý?", "What's the most notable news today?", "general", topic = "news", emoji = "📰"),
        Item("Mình muốn bắt đầu tập thói quen đọc sách — bắt đầu từ đâu?", "I want to build a reading habit — where do I start?", "general", topic = "study", emoji = "📚"),
        Item("Tỷ giá USD/VND hôm nay là bao nhiêu và vì sao hay dao động?", "What's today's USD/VND rate and why does it fluctuate?", "general", topic = "money", emoji = "💱"),
        Item("Mình bị áp lực công việc, làm gì để bớt stress mà không bỏ việc?", "Work pressure is getting to me — how to ease stress without quitting?", "general", topic = "health", emoji = "🧘"),
        Item("Học tiếng Anh giao tiếp trong 3 tháng — lộ trình thực tế?", "Learning conversational English in 3 months — a realistic plan?", "general", topic = "study", emoji = "🗣️"),
        Item("Nên đàm phán lương thế nào khi nhận offer mới?", "How should I negotiate salary on a new offer?", "general", topic = "work", emoji = "🤝"),
    )
}
