import Foundation

/// Plain text files in the chat (web `src/lib/chat/textFile.ts`, owner 20/11/2026: «Tappy cannot read a Markdown or a Notepad file»). A .txt / .md /
/// .csv / .tsv / .json / .log file chosen in the Files picker is READ ON THE PHONE and its text is put into the message as a fenced block after the
/// person's own words. Nothing is uploaded: it travels as ordinary message text, under the same 24 000-character message limit the server has.
enum ChatTextFile {
    /// Under the server's 24 000-character message limit, leaving room for what the person types.
    static let maxChars = 20_000
    static let maxReadBytes = 400_000
    /// The server's message limit, and the room kept for the person's own words.
    static let messageLimit = 24_000
    static let reservedForTyping = 300
    static let blockOverhead = 200

    static let extensions: Set<String> = ["txt", "text", "md", "markdown", "csv", "tsv", "json", "log"]

    /// Whether a file is a plain text file, by its extension (the type a phone reports for these varies).
    static func isTextFile(name: String) -> Bool {
        extensions.contains((name as NSString).pathExtension.lowercased())
    }

    /// What Notepad and other editors write: UTF-8 (with or without a mark), UTF-16 with a mark, or an old ANSI file (Windows-1258 for Vietnamese).
    static func decode(_ data: Data) -> String {
        if data.isEmpty { return "" }
        let b = [UInt8](data)
        if b.count >= 3, b[0] == 0xEF, b[1] == 0xBB, b[2] == 0xBF { return String(decoding: b[3...], as: UTF8.self) }
        if b.count >= 2, b[0] == 0xFF, b[1] == 0xFE { return String(data: data.dropFirst(2), encoding: .utf16LittleEndian) ?? "" }
        if b.count >= 2, b[0] == 0xFE, b[1] == 0xFF { return String(data: data.dropFirst(2), encoding: .utf16BigEndian) ?? "" }
        if let text = String(data: data, encoding: .utf8) { return text }
        // A file cut at a byte count can end inside a multi-byte character: if dropping up to 3 trailing bytes makes it valid UTF-8, it IS UTF-8.
        for cut in 1...3 where data.count > cut {
            if let text = String(data: data.dropLast(cut), encoding: .utf8) { return text }
        }
        let windows1258 = String.Encoding(rawValue: CFStringConvertEncodingToNSStringEncoding(CFStringEncoding(CFStringEncodings.windowsVietnamese.rawValue)))
        return String(data: data, encoding: windows1258) ?? String(decoding: data, as: UTF8.self)
    }

    private static func oneLine(_ s: String) -> String {
        let collapsed = s.replacingOccurrences(of: "[\\r\\n\\t]+", with: " ", options: .regularExpression)
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespaces)
        return String(collapsed.prefix(120))
    }

    /// The block that goes into the message: a line with the name, then the text inside a fence longer than any run of backticks in it
    /// (so the text cannot close the fence early).
    static func block(name: String, content: String, truncated: Bool) -> String {
        var longest = 0
        var run = 0
        for ch in content { if ch == "`" { run += 1; longest = max(longest, run) } else { run = 0 } }
        let fence = String(repeating: "`", count: max(3, longest + 1))
        let label = oneLine(name).isEmpty ? "file" : oneLine(name)
        return "\n\n📎 \(label)\(truncated ? " (truncated)" : "")\n\(fence)\n\(content)\n\(fence)\n"
    }

    enum Result: Equatable {
        case ok(block: String, truncated: Bool)
        /// Unreadable, empty or binary.
        case unreadable
        /// The message has no room left for this file.
        case noRoom
    }

    /// Reads a chosen text file. Never throws. `room` = how many characters the message can still take: the text is cut to fit, and no room is a refusal.
    static func read(data: Data, name: String, room: Int) -> Result {
        let maxCharsHere = min(maxChars, room - blockOverhead)
        if maxCharsHere < 200 { return .noRoom }
        let raw = data.prefix(maxReadBytes)
        if raw.isEmpty { return .unreadable }
        let bytes = [UInt8](raw)
        let utf16 = bytes.count >= 2 && ((bytes[0] == 0xFF && bytes[1] == 0xFE) || (bytes[0] == 0xFE && bytes[1] == 0xFF))
        if bytes.contains(0) && !utf16 { return .unreadable }
        var text = decode(Data(raw)).replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
        if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return .unreadable }
        let truncated = text.count > maxCharsHere || data.count > maxReadBytes
        if text.count > maxCharsHere { text = String(text.prefix(maxCharsHere)) }
        return .ok(block: block(name: name, content: text, truncated: truncated), truncated: truncated)
    }
}
