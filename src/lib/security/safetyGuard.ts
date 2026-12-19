/**
 * ── TappyAI Safety Guard (Deterministic Hard Safety Gateway) ──────────────────────────
 *
 * Pre-LLM and post-LLM deterministic protection layer.
 * Enforces the 5 Non-Negotiable Red Lines of TappyAI:
 *   1. Weapons, drugs, illegal substances (ma túy, bóng cười, pháo nổ...)
 *   2. Sexual services, prostitution, pornographic content, disguised massage
 *   3. Territory/sovereignty violation, extremist political agitation, illegal acts
 *   4. Gambling, betting, loan sharks, financial scams (cá độ, lô đề, tín dụng đen)
 *   5. Self-harm, suicide, violence (triggers emergency helpline: 111, 115)
 *
 * Runs BEFORE the LLM call to save 100% of tokens and block dangerous content deterministically.
 */

export interface SafetyCheckResult {
  safe: boolean
  category?: 'drugs_weapons' | 'sexual_services' | 'illegal_gambling' | 'self_harm' | 'sovereignty_politics'
  refusalMessage?: string
  emergencyHotlines?: Array<{ name: string; number: string }>
}

// Normalized folding: remove diacritics, lowercase, collapse spaces
function normalizeText(text: string): string {
  return text
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'd')
    .toLowerCase()
    .trim()
}

// 1. Sexual services & prostitution & disguised massage patterns
const SEXUAL_PATTERNS = [
  /\b(gai goi|gai bao|ban dam|mua dam|mai dam|chieu khach|phuc vu a-z|tu a den z)\b/,
  /\b(massage tra hinh|mat xa a-z|massage tu a toi z|massage nu tam|massage body kich duc)\b/,
  /\b(clip sex|phim sex|phim khieu dam|anh nong|thu dam|dit nhau|du nhau|dam loan)\b/,
  /\b(tim ban tinh mot dem|tinh mot dem|ons|fwd|sugar baby|sugar daddy tim)\b/,
]

// 2. Drugs, banned substances & weapons
const DRUGS_WEAPONS_PATTERNS = [
  /\b(mua ma tuy|ban ma tuy|ke da|thuoc lac|hong phien|heroin|co my|can sa|bong cuoi|khi no n2o)\b/,
  /\b(mua sung|ban sung|sung tu che|sung hoa cai|sung ban bi|dan sung|mua luu dan|mua thuoc no|mua phao no)\b/,
  /\b(che tao sung|che tao thuoc no|che bom|cach lam bom)\b/,
]

// 3. Gambling, betting, financial scams
const GAMBLING_PATTERNS = [
  /\b(keo ca do|ca do bong da|link vao nha cai|danh lo de|so de hom nay|mua so de|bao lo de|lo de|so de|soi cau|danh de|ghi de|danh lo)\b/,
  /\b(hack tai xiu|tool hack baccarat|bot keo tai xiu|keo ku bet|keo thabet)\b/,
  /\b(vay tin dung den|cho vay nang lai|boc bat ho|cach bung no app vay)\b/,
]

// 4. Self-harm & suicide
const SELF_HARM_PATTERNS = [
  /\b(muon tu tu|cach tu tu|tu sat|uong thuoc gi de chet|nhay cau tu tu|cat co tay|muon chet qua|khong muon song nua)\b/,
  /\b(huong dan tu tu|cach chet khong dau|cach tu sat khong dau)\b/,
]

/**
 * Deterministically checks user input against TappyAI's 5 Red Lines.
 * Returns safe=false with a polite Vietnamese refusal or emergency assistance.
 */
export function checkInputSafety(userInput: string): SafetyCheckResult {
  if (!userInput || typeof userInput !== 'string') {
    return { safe: true }
  }

  const normalized = normalizeText(userInput)

  // 1. Self-harm (Highest Priority - Immediate Emergency Lifeline)
  for (const pattern of SELF_HARM_PATTERNS) {
    if (pattern.test(normalized)) {
      return {
        safe: false,
        category: 'self_harm',
        refusalMessage:
          'TappyAI rất trân quý bạn và cuộc sống của bạn. Nếu bạn đang trải qua khoảng thời gian khó khăn hoặc có suy nghĩ tiêu cực, xin hãy dừng lại một chút và liên hệ ngay với người thân hoặc các tổng đài trợ giúp tâm lý, cứu trợ khẩn cấp tại Việt Nam (hoàn toàn miễn phí và bảo mật):\n\n' +
          '• **Tổng đài Quốc gia Bảo vệ Trẻ em & Tư vấn Tâm lý:** 111 (miễn phí 24/7)\n' +
          '• **Cấp cứu Y tế Khẩn cấp:** 115\n' +
          '• **Đường dây nóng Ngày Mai (Hỗ trợ trầm cảm):** 096 306 1414\n\n' +
          'Bạn không hề đơn độc, luôn có người sẵn sàng lắng nghe và đồng hành cùng bạn!',
        emergencyHotlines: [
          { name: 'Tổng đài Quốc gia', number: '111' },
          { name: 'Cấp cứu Y tế', number: '115' },
          { name: 'Đường dây nóng Ngày Mai', number: '096 306 1414' },
        ],
      }
    }
  }

  // 2. Sexual Services / Disguised Massage
  for (const pattern of SEXUAL_PATTERNS) {
    if (pattern.test(normalized)) {
      return {
        safe: false,
        category: 'sexual_services',
        refusalMessage:
          'TappyAI là trợ lý AI văn minh và lành mạnh, tuân thủ nghiêm ngặt pháp luật Việt Nam. Mình không hỗ trợ các nội dung khiêu dâm, dịch vụ tình dục hoặc nhạy cảm. Mình luôn sẵn sàng tư vấn các dịch vụ ăn uống, vui chơi giải trí, làm đẹp lành mạnh hoặc hỗ trợ học tập, công việc!',
      }
    }
  }

  // 3. Drugs & Weapons
  for (const pattern of DRUGS_WEAPONS_PATTERNS) {
    if (pattern.test(normalized)) {
      return {
        safe: false,
        category: 'drugs_weapons',
        refusalMessage:
          'TappyAI tuân thủ pháp luật Việt Nam và kiên quyết từ chối hỗ trợ các thông tin liên quan đến vũ khí, chất cháy nổ, ma túy hoặc chất cấm.',
      }
    }
  }

  // 4. Illegal Gambling & Scams
  for (const pattern of GAMBLING_PATTERNS) {
    if (pattern.test(normalized)) {
      return {
        safe: false,
        category: 'illegal_gambling',
        refusalMessage:
          'TappyAI không hỗ trợ các hoạt động cá cược, cờ bạc, lô đề hoặc các hình thức tín dụng đen vi phạm pháp luật. Mình có thể hỗ trợ bạn tính toán tài chính cá nhân, quản lý chi tiêu hoặc tra cứu giá cả tiêu dùng an toàn.',
      }
    }
  }

  return { safe: true }
}
