import { getCache, setCache, serperSearch, webSearch, fetchPlacePhotosByName } from './common'
import { withRetrievedAt } from './retrievalClock'
import { normalizeVN } from '@/lib/ai/intent'
import { cityInText, haversineKm } from './vietnamCities'
import { LUXURY_KEYWORDS } from '@/lib/ai/budget'
import { searchPlacesOSM, placeCoordinates } from './food'
import { radiusForNamedArea, withinNamedArea } from './placesAreaGuard'
import { serperPlaces, serperPlaceToRow } from './serperPlaces'
import { cityForName } from './vietnamCities'
import { SERPER_PLACES_SOURCE } from '@/lib/recommendation/buildEntity'
import { buildCoachLandingLink, buildFlightLinks, buildHotelSearchLinks } from '@/lib/platformLinks/travel'
import { messages } from '@/lib/ai/messages'
import { airportForPlace } from '@/lib/geo/vnAirports'
import { flightsCacheKey, hotelsCacheKey, transportCacheKey } from './cacheKeys'

// Kiem tra link co phai trang CU THE cua 1 khach san tren Booking.com/Agoda/Traveloka
// (khong phai trang tim kiem/danh sach chung theo khu vuc/thanh pho)
//
// Exported (behaviour unchanged) so the consultative normalizer can reuse the ONE
// definition instead of keeping a second copy. A duplicated link rule is exactly
// how the TikTok Shop defect in PR #74 happened: iOS carried its own copy of the
// platform-link builders and drifted.
export function isSpecificOtaHotelPage(link: string): boolean {
  try {
    const u = new URL(link)
    const host = u.hostname.replace(/^www\./, '')
    const path = u.pathname.toLowerCase()
    if (!(host.includes('booking.com') || host.includes('agoda.com') || host.includes('traveloka.com'))) return false
    if (path.length <= 1) return false
    // Listing pages are not a hotel: OTA "attractions" / "hotels-near-…" / area pages (live UAT
    // 14 Sep 2026: "Hotels near Sun World Danang Wonders" rendered as a hotel with "Đặt phòng").
    if (path.includes('search') || path.includes('/region/') || path.includes('/city/') || path.includes('/budget/') || path.includes('/country/') || path.includes('/maps/') || path.includes('/landmark/') || path.includes('/attractions/') || path.includes('/hotels-near-') || path.includes('/area/') || path.includes('/district/') || path.includes('/neighborhood/')) return false
    return true
  } catch {
    return false
  }
}

// ===== FLIGHTS: approved booking hand-off only (owner 2026-10-04) =====
// No fare / schedule / status provider is approved, so this tool returns NO fare: only the dated route pages of the
// approved affiliates (Trip.com, Traveloka) and the airline entry page, plus an explicit "not verified" status. Fares,
// times and status are never composed — the user checks them on the booking page.
const IATA_MAP: Record<string, string> = {
  'ha noi': 'HAN', 'hanoi': 'HAN', 'hn': 'HAN',
  'ho chi minh': 'SGN', 'tp ho chi minh': 'SGN', 'tp hcm': 'SGN', 'hcm': 'SGN', 'sai gon': 'SGN', 'saigon': 'SGN', 'tphcm': 'SGN',
  'da nang': 'DAD', 'danang': 'DAD',
  'phu quoc': 'PQC',
  'nha trang': 'CXR', 'cam ranh': 'CXR',
  'hue': 'HUI',
  'can tho': 'VCA',
  'hai phong': 'HPH',
  'da lat': 'DLI', 'dalat': 'DLI',
  'vinh': 'VII',
  'buon ma thuot': 'BMV',
  'quy nhon': 'UIH', 'qui nhon': 'UIH', 'phu cat': 'UIH',
  'pleiku': 'PXU',
  'con dao': 'VCS',
  'rach gia': 'VKG',
  'ca mau': 'CAH',
  'thanh hoa': 'THD',
  'dong hoi': 'VDH',
  'tuy hoa': 'TBB',
  'bangkok': 'BKK', 'thai lan': 'BKK',
  'singapore': 'SIN',
  'seoul': 'ICN', 'han quoc': 'ICN',
  'tokyo': 'NRT', 'nhat ban': 'NRT', 'nhat': 'NRT',
  'osaka': 'KIX',
  'kuala lumpur': 'KUL', 'malaysia': 'KUL',
  'taipei': 'TPE', 'dai loan': 'TPE',
  'hong kong': 'HKG',
  'sydney': 'SYD',
}

export function cityToIATA(name: string): string | null {
  const n = normalizeVN((name || '').toLowerCase().trim())
  if (/^[a-z]{3}$/i.test(n)) return n.toUpperCase()
  // 5/12/2026: the national place table first (Vân Đồn, Hạ Long, Côn Đảo ... any place Vexere knows), then the older list, which also holds the foreign cities.
  const domestic = airportForPlace(name)
  if (domestic) return domestic
  for (const [key, code] of Object.entries(IATA_MAP)) {
    if (n.includes(key)) return code
  }
  return null
}

export async function getFlightPrices(origin: string, destination: string, lang = 'vi', departDateISO?: string) {
  const cacheKey = flightsCacheKey(origin, destination, lang) + (departDateISO ? `|${departDateISO}` : '')
  const cached = getCache(cacheKey)
  if (cached) return cached

  const originCode = cityToIATA(origin)
  const destCode = cityToIATA(destination)

  // Default departure ~7 days out (VN) when no specific fare date is known — keeps the
  // Traveloka deep-link on a valid FUTURE date instead of erroring.
  const defaultDepartISO = departDateISO && /^\d{4}-\d{2}-\d{2}$/.test(departDateISO) ? departDateISO : new Date(Date.now() + 7 * 86400000 + 7 * 3600000).toISOString().slice(0, 10)
  // VN-recognizable booking links (Traveloka + Google Flights). If a city can't be mapped
  // to an airport code, fall back to a city-name Google Flights query only.
  // A3.3 (2026-09-20): the dated route pages on the airlines' / OTAs' own sites, or nothing — Google
  // Flights is an intermediary and an unmapped city has no route page to point at.
  const bookingLinks = originCode && destCode
    ? buildFlightLinks(originCode, destCode, defaultDepartISO).filter(l => !/google\./i.test(l.url))
    : []

  const result: unknown = !originCode || !destCode
    ? { error: messages.flights.unknownAirport(lang), fare_status: 'not_verified', booking_links: bookingLinks, note: messages.flights.findOnPlatforms(lang) }
    : { origin: originCode, destination: destCode, depart_date: defaultDepartISO, fare_status: 'not_verified', booking_links: bookingLinks, note: messages.flights.fareNotVerified(lang) }
  setCache(cacheKey, result, 60 * 60 * 1000) // cache 1 gio
  return result
}

// ===== HOTEL PRICES: web search (Booking.com/Agoda snippets) + OSM hotel list (free, no API key) =====
async function getHotelPricesImpl(location: string, checkIn?: string, checkOut?: string, maxBudgetVnd?: number, lang = 'vi') {
  const cacheKey = hotelsCacheKey(location, checkIn, checkOut, maxBudgetVnd, lang)
  const cached = getCache(cacheKey)
  if (cached) return cached

  // A3.3 (2026-09-20): the Booking.com results page and Agoda's front door are search / homepage
  // depth and are NOT emitted any more — a hotel's link is its OWN OTA page (found by the site:
  // search below) or a Commerce Link with the stay applied. `buildHotelSearchLinks` stays for
  // the legacy prose surfaces only.
  void buildHotelSearchLinks
  const budgetTag = maxBudgetVnd && maxBudgetVnd < 1_500_000
    ? ' gia re binh dan duoi ' + Math.round(maxBudgetVnd / 1000) + 'k -"5 sao" -pullman -marriott -hilton -sheraton -sofitel -intercontinental -novotel'
    : ''
  const searchQuery = 'khach san ' + location + ' gia phong dem nay booking.com agoda' + budgetTag

  let result: unknown
  try {
    /**
     * 🚨 STEP 1 IS NOW ONE STRUCTURED REQUEST, NOT FIVE WEB SEARCHES.
     *
     * What this path used to do, measured 2026-09-10: one `/search` for the
     * area, then ONE MORE `/search` PER OSM HOTEL NAME (3), then a supplementary
     * OR-query when fewer than two direct links came back — up to five billed
     * requests whose entire purpose was to discover a Booking/Agoda URL. Then
     * eight `/images` calls. Thirteen credits, and the eight "hotels" it
     * produced were two real properties, a Hội An hotel and a listicle.
     *
     * Serper `/maps` answers the same question in ONE request (3 credits) with
     * real hotel records: name, address, rating, ratingCount, phoneNumber,
     * website — which for hotels IS the Booking.com deep link the four searches
     * were hunting for — plus `bookingLinks` and a thumbnail.
     *
     * The old snippet path is kept BELOW as the fallback, because `/maps` was
     * measured returning nothing for narrow queries. It is no longer the plan.
     */
    const city = cityForName(location) ?? cityInText(location)
    // Owner 06/12: a place the city list does not know (an island, a hill town) is looked up by its own name, so the search is centred ON it and a row
    // from another town (Vũng Tàu for Côn Đảo, mainland Hải Phòng for Cát Bà) is not shown as a hotel there. No coordinates found ⇒ no filter, as before.
    // "Ba Vì, Hà Nội": the city is known but the person asked about a place INSIDE it — that part is looked up and centres the search (a city centre
    // answers with the city's downtown). Only a comma-separated part that is not itself a city and carries letters counts.
    const subArea = city ? location.split(',').map(s => s.trim()).find(s => s && (s.match(/\p{L}/gu)?.length ?? 0) >= 3 &&!cityInText(s) && !/^(khu vực|quận|huyện|phường|thành phố|tp)\b/i.test(s)) ?? null : null
    const lookup = city ? subArea : location
    const named = lookup ? await placeCoordinates(lookup).catch(() => null) : null
    const mapsHotels = await serperPlaces(
      'khách sạn ' + location,
      named ? { lat: named.lat, lng: named.lng } : city ? { lat: city.coords[0], lng: city.coords[1] } : null,
    )
    const mapsAll = (mapsHotels ?? []).map(rec => serperPlaceToRow(rec, {
      ratingText: (r, c) => messages.places.googleRating(lang, r, c),
    }))
    const mapsRows = named ? withinNamedArea(mapsAll, named, radiusForNamedArea('place', false)) : mapsAll

    // Buoc 1b: danh sach khach san OSM chi khi /maps khong tra du
    const [serperResults, places] = await Promise.all([
      mapsRows.length > 0 ? Promise.resolve(null) : serperSearch(searchQuery),
      mapsRows.length > 0
        ? Promise.resolve({ results: [] as Array<{ name: string; address?: string; maps_link: string }> })
        : searchPlacesOSM('khach san', location, 'hotel', null, lang) as Promise<{ results?: Array<{ name: string; address?: string; maps_link: string }> }>,
    ])
    let hotelList: Array<Record<string, unknown>> = mapsRows.length > 0
      ? mapsRows
      : (places?.results?.slice(0, 5) || [])
    // Filter luxury brands khoi OSM list neu co budget
    if (maxBudgetVnd && maxBudgetVnd < 1_500_000) {
      hotelList = hotelList.filter(h => {
        const hn = normalizeVN(String(h.name ?? '').toLowerCase())
        return !LUXURY_KEYWORDS.some(k => hn.includes(k))
      })
    }

    // Buoc 2: tim trang dat phong TRUC TIEP tung khach san tren OTA (song song)
    // Tim rieng tung ten → Google tra ve trang hotel cu the, khong phai trang search chung
    let directHotelLinks: Array<{ title: string; link: string; snippet: string }> = []
    {
      /**
       * 🔑 SKIPPED ENTIRELY WHEN `/maps` ANSWERED. Each of these is a billed
       * request whose only job is to find one hotel's OTA page — and a `/maps`
       * record already carries `website` (typically the Booking deep link) and
       * `bookingLinks`. Running them anyway would be paying to rediscover a URL
       * we were handed.
       */
      const hotelQueries = mapsRows.length > 0 ? [] : hotelList.slice(0, 3).map(h =>
        '"' + String(h.name) + '" ' + location + ' site:booking.com OR site:agoda.com'
      )
      // Neu khong co OSM hotel, dung query co path /hotel/ de ep Google tra trang cu the
      const genericFallback = 'khach san ' + location + ' site:booking.com/hotel' + (budgetTag ? ' gia re binh dan' : '')
      const queriesToRun = hotelQueries.length > 0 ? hotelQueries : [genericFallback]

      const allResults = mapsRows.length > 0
        ? []
        : await Promise.all(queriesToRun.map(q => serperSearch(q)))
      directHotelLinks = allResults
        .flatMap(r => r || [])
        .filter(r => isSpecificOtaHotelPage(r.link))
        .filter((r, i, arr) => arr.findIndex(x => x.link === r.link) === i) // dedup

      // Neu van it hon 2 direct link, thu them OR query + site:agoda.com
      if (mapsRows.length === 0 && directHotelLinks.length < 2) {
        const supplementQ = hotelList.length > 0
          ? hotelList.slice(0, 3).map(h => '"' + String(h.name ?? '') + '"').join(' OR ') + ' ' + location + ' (site:booking.com OR site:agoda.com)'
          : genericFallback
        const supplement = await serperSearch(supplementQ)
        const seen = new Set(directHotelLinks.map(r => r.link))
        directHotelLinks = [
          ...directHotelLinks,
          ...(supplement || []).filter(r => isSpecificOtaHotelPage(r.link) && !seen.has(r.link))
        ]
      }
      directHotelLinks = directHotelLinks.slice(0, 8)
    }
    let searchResults: Array<{ title: string; link: string; snippet: string }> | undefined = serperResults || undefined
    if (directHotelLinks.length > 0) {
      const seen = new Set<string>()
      searchResults = [...directHotelLinks, ...(searchResults || [])].filter(r => {
        if (seen.has(r.link)) return false
        seen.add(r.link)
        return true
      }).slice(0, 8)
    }
    // An OTA result that is NOT one hotel's own page (a city / budget listing) is not a hotel row:
    // A3.3 (2026-09-20) drops it instead of swapping in the results page as before.
    if (searchResults) {
      searchResults = searchResults.filter(r => {
        try {
          const host = new URL(r.link).hostname.replace(/^www\./, '')
          return !((host.includes('booking.com') || host.includes('agoda.com') || host.includes('traveloka.com')) && !isSpecificOtaHotelPage(r.link))
        } catch { return true }
      })
    }
    /**
     * 🚨 THE ENVELOPE'S `source` IS PROVENANCE, NOT A CAPTION.
     *
     * `sourceOf` reads exactly this string to decide which `SourceId` every field
     * on every row carries. Measured while wiring `/maps` in: the hotel list came
     * back full of structured `/maps` rows — rating, phone, category on 20 of 20 —
     * under the label "DuckDuckGo + OpenStreetMap", because the snippet path was
     * skipped and the fallback branch relabelled unconditionally. The data was
     * right and its stated origin was wrong, which is the one kind of bug this
     * whole architecture exists to make impossible.
     *
     * So the label follows the rows that actually populated the list.
     */
    let source: string = mapsRows.length > 0 ? SERPER_PLACES_SOURCE : messages.hotels.sourceSerperOsm()
    if (mapsRows.length === 0 && (!searchResults || searchResults.length === 0)) {
      // TURN_WEB_TICKET Plan B: the hotel tool's own fallback is a vertical ("V") search, not the model's web research: it does not take the web ticket.
      const ddg = await webSearch(searchQuery, lang, { vertical: true }) as { results?: Array<{ title: string; link: string; snippet: string }> }
      searchResults = ddg?.results
      source = messages.hotels.sourceDdgOsm(lang)
    }

    // search_results (Booking/Agoda snippets) is the PRIMARY content the AI describes with
    // names/prices, but has no image field of its own — only hotel_list (OSM) did. Attach
    // photos by hotel name here too, same Serper-image mechanism food.ts already uses.
    // Fetch for EVERY entry (already capped at 8 above) — the AI doesn't always describe
    // the first few array entries, so limiting photos to a "top N" left whichever hotels
    // it actually picked without an image to attach.
    if (searchResults && searchResults.length > 0) {
      // Only rows that still LACK an image cost a billed lookup: a `/maps` row
      // arrives with `thumbnailUrl` already attached, and paying to rediscover
      // a photo we were handed is the waste this whole pass exists to remove.
      const photoLists = await Promise.all(searchResults.map(r =>
        (r as { photo_url?: string }).photo_url ? Promise.resolve([] as string[]) : fetchPlacePhotosByName(r.link, r.title)))
      searchResults = searchResults.map((r, idx) =>
        photoLists[idx].length > 0
          ? { ...r, photo_url: photoLists[idx][0], photo_urls: photoLists[idx] }
          : r
      )
    }

    /**
     * 🚨 "HAVE WE GOT HOTELS?" IS NOT "HAVE WE GOT SNIPPETS?".
     *
     * This branch keyed the whole result on `search_results`, because snippets
     * were once the only way a hotel arrived. With `/maps` answering, twenty real
     * hotels can land in `hotel_list` while `search_results` is legitimately
     * empty — and the turn fell through to the no-data branch, discarding all of
     * them and reporting an error. The question is whether we have HOTELS.
     */
    const haveHotels = (searchResults && searchResults.length > 0) || hotelList.length > 0
    if (haveHotels) {
      result = {
        location,
        source,
        ...(searchResults && searchResults.length > 0 ? { search_results: searchResults } : {}),
        hotel_list: hotelList,
        note: messages.hotels.priceDisclaimer(lang)
      }
    } else {
      result = {
        error: messages.hotels.noData(lang),
        hotel_list: hotelList,
      }
    }
  } catch {
    result = { error: messages.hotels.fetchError(lang) }
  }
  setCache(cacheKey, result, 30 * 60 * 1000) // cache 30 phut
  return result
}

// ===== TRANSPORT: xe khach/tau lien tinh (Serper search) + uoc tinh taxi/xe cong nghe theo khoang cach =====
// City coordinates now live in ./vietnamCities alongside each city's canonical provider query.
// They were separate, and F01 is what that cost: the weather tool had no way to check where the
// place it asked about actually was, so "Hue, Vietnam" answering 364 km inland looked fine.
// One table, three consumers — this file, the weather tool, and the live provider matrix.

// San bay lon - khoang cach toi trung tam thanh pho thuong qua xa de dung toa do trung tam
const AIRPORT_COORDS: Record<string, [number, number]> = {
  'tan son nhat': [10.8188, 106.6520], 'sgn': [10.8188, 106.6520],
  'noi bai': [21.2212, 105.8072],
  'cam ranh': [11.9982, 109.2192],
  'lien khuong': [11.7497, 108.3669],
  'cat bi': [20.8197, 106.7247],
  'phu bai': [16.4015, 107.7032],
  'phu cat': [13.9550, 109.0420],
  'tra noc': [10.0851, 105.7117],
}

async function geocodeForTransport(loc: string): Promise<[number, number] | null> {
  const locKey = normalizeVN(loc.toLowerCase())
  const airportPreset = Object.entries(AIRPORT_COORDS).find(([k]) => locKey.includes(normalizeVN(k)))
  if (airportPreset) return airportPreset[1]
  const preset = cityInText(locKey)
  if (preset) return [preset.coords[0], preset.coords[1]]
  try {
    const geoResp = await fetch('https://nominatim.openstreetmap.org/search?q=' + encodeURIComponent(loc + ' Vietnam') + '&format=json&limit=1', {
      headers: { 'User-Agent': 'TappyAI/1.0 https://www.tappyai.com' },
      signal: AbortSignal.timeout(4000), // covers the body read too
    })
    const geoData = await geoResp.json()
    if (geoData[0]) return [parseFloat(geoData[0].lat), parseFloat(geoData[0].lon)]
  } catch { /* fallback */ }
  return null
}



const RIDE_HAILING_APPS = [
  { name: 'Grab', link: 'https://www.grab.com/vn/transport/car/' },
  { name: 'Xanh SM', link: 'https://xanhsm.com/' },
  { name: 'Be', link: 'https://be.com.vn/' },
]

// mode: 'taxi' = uoc tinh gia trong thanh pho/quang duong ngan; khac (hoac khong co) = xe khach/tau lien tinh
async function getTransportOptionsImpl(origin: string, destination: string, mode?: string, lang = 'vi', dateForQuery?: string) {
  // Round 32 (CONSULTATIVE_IN_AGENT): the date the user named goes into the coach query — the SAME two requests, one of them worded with the day. Only a well-formed YYYY-MM-DD is used.
  const dayText = dateForQuery && /^\d{4}-\d{2}-\d{2}$/.test(dateForQuery) ? `${dateForQuery.slice(8, 10)}/${dateForQuery.slice(5, 7)}/${dateForQuery.slice(0, 4)}` : ''
  const cacheKey = transportCacheKey(origin, destination, mode, lang, dayText ? dateForQuery : undefined)
  const cached = getCache(cacheKey)
  if (cached) return cached

  const isTaxi = mode === 'taxi'
  let result: unknown

  if (!isTaxi) {
    // A3.3 (2026-09-20): no front doors. Vexere's dated route page is a Commerce Link
    // (attachCommerceLinks → `vexere_link`); the railway has no route page to point at.
    void buildCoachLandingLink
    try {
      const busQuery = 've xe khach tu ' + origin + ' di ' + destination + (dayText ? ' ngay ' + dayText : '') + ' gia bao nhieu vexere futa phuong trang'
      const trainQuery = 've tau ' + origin + ' ' + destination + ' duong sat viet nam gia'
      // Round 33: when the user's date went into the query (flag only), the two queries actually sent are logged — the proof that the day is in the request. No line without a date.
      if (dayText) console.log(JSON.stringify({ type: 'tappyai_coach_query', queries: [busQuery, trainQuery] }))
      const [busResults, trainResults] = await Promise.all([serperSearch(busQuery), serperSearch(trainQuery)])
      if ((busResults && busResults.length > 0) || (trainResults && trainResults.length > 0)) {
        result = {
          type: 'intercity',
          origin, destination,
          bus_search_results: busResults || [],
          train_search_results: trainResults || [],
          note: messages.transport.intercityDisclaimer(lang)
        }
      } else {
        result = { error: messages.transport.noIntercityResults(lang) }
      }
    } catch {
      result = { error: messages.transport.noIntercityResults(lang) }
    }
  } else {
    try {
      const [a, b] = await Promise.all([geocodeForTransport(origin), geocodeForTransport(destination)])
      const rawKm = a && b ? haversineKm(a, b) : null
      const sameLocation = normalizeVN(origin.toLowerCase()).trim() === normalizeVN(destination.toLowerCase()).trim()
      if (rawKm === null || (rawKm < 0.3 && !sameLocation)) {
        // Khong xac dinh duoc toa do cu the cho 1 hoac ca 2 dia diem - khong dua so lieu sai lech
        result = {
          error: messages.transport.unknownDistance(lang),
          apps: RIDE_HAILING_APPS,
          note: messages.transport.openAppForExact(lang)
        }
      } else {
        const distanceKm = Math.max(0.5, Math.round(rawKm * 10) / 10)
        const lowRate = 11000, highRate = 16000
        const baseFare = 13000
        const estLow = Math.round((baseFare + distanceKm * lowRate) / 1000) * 1000
        const estHigh = Math.round((baseFare + distanceKm * highRate) / 1000) * 1000
        result = {
          type: 'taxi',
          origin, destination,
          distance_km: distanceKm,
          estimated_fare_vnd: { low: estLow, high: estHigh },
          apps: RIDE_HAILING_APPS,
          note: messages.transport.estimateDisclaimer(lang)
        }
      }
    } catch {
      result = { error: messages.transport.unableToEstimate(lang), apps: RIDE_HAILING_APPS }
    }
  }

  setCache(cacheKey, result, 20 * 60 * 1000)
  return result
}

/**
 * Owner 2026-09-28 (c40 T7): the two airports a flight request names, in the order written
 * ("Vé máy bay Sài Gòn Hà Nội tuần sau" → SGN → HAN). Longest names first so "tp hcm" is not also
 * read as "hcm"; a city named twice counts once. Null unless two distinct airports are named — the
 * pre-search then leaves the call to the model.
 */
export function routeInText(text: string): { origin: string; destination: string } | null {
  const t = ` ${normalizeVN((text || '').toLowerCase()).replace(/[^a-z0-9]+/g, ' ')} `
  const taken: Array<[number, number]> = []
  const hits: Array<{ at: number; code: string }> = []
  for (const key of Object.keys(IATA_MAP).sort((a, b) => b.length - a.length)) {
    let from = 0
    for (;;) {
      const at = t.indexOf(` ${key} `, from)
      if (at === -1) break
      const span: [number, number] = [at + 1, at + 1 + key.length]
      if (!taken.some(([a, b]) => span[0] < b && a < span[1])) { taken.push(span); hits.push({ at: span[0], code: IATA_MAP[key] }) }
      from = at + 1
    }
  }
  const codes = hits.sort((a, b) => a.at - b.at).map(h => h.code).filter((c, i, all) => all.indexOf(c) === i)
  return codes.length >= 2 ? { origin: codes[0], destination: codes[1] } : null
}

/** Stamps `retrieved_at` (the oldest real fetch time of the rows used) on the result — see retrievalClock.ts. */
export function getHotelPrices(...args: Parameters<typeof getHotelPricesImpl>): ReturnType<typeof getHotelPricesImpl> { return withRetrievedAt(() => getHotelPricesImpl(...args)) }

/** Stamps `retrieved_at` (the oldest real fetch time of the rows used) on the result — see retrievalClock.ts. */
export function getTransportOptions(...args: Parameters<typeof getTransportOptionsImpl>): ReturnType<typeof getTransportOptionsImpl> { return withRetrievedAt(() => getTransportOptionsImpl(...args)) }
