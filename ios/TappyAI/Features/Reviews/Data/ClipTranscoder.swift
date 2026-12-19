import AVFoundation
import CoreMedia

/// Makes a smaller copy of a picked clip before it is uploaded. The clip is sent as the camera wrote it (an iPhone writes 1080p or 4K at a
/// high rate: tens to hundreds of MB), and the upload over the phone's network took minutes (owner UAT 26/11: «up clip rất lâu»). The server turns
/// every clip into a 360p and a 720p ladder, so a 720p source loses nothing the viewer can see.
///
/// Best effort, never a blocker: a small clip is sent as it is, and when the export fails, or the copy is not smaller, the original is used.
///
/// One exception (08/12, a clip saved from Facebook): a clip whose picture is AV1 or VP9 is ALWAYS converted to H.264, whatever its size, because the server's
/// transcoder cannot decode those and the clip would sit in «processing» until it failed. For such a clip the copy may be larger than the original and is still the one
/// that is sent, and when the export fails the caller says so (`needsH264Copy`) instead of uploading a clip the server cannot use.
enum ClipTranscoder {
    /// A clip at or under this size is uploaded as it is, untouched (owner 26/11: 50 MB, so an ordinary clip keeps the quality it was shot with
    /// and only a very heavy file is exported).
    static let skipBelowBytes = 50 * 1024 * 1024

    /// The rule, pure: whether a file of this size is worth exporting.
    static func shouldTranscode(fileSize: Int) -> Bool { fileSize > skipBelowBytes }

    /// Picture codecs (the sample-entry fourcc) the server's transcoder cannot decode: AV1 ('av01') and VP9 ('vp09').
    static let codecsTheServerCannotDecode: Set<FourCharCode> = [0x6176_3031, 0x7670_3039]

    /// The rule, pure: whether a clip with these picture codecs must be converted to H.264 before it is uploaded, whatever its size.
    static func needsH264Copy(codecs: [FourCharCode]) -> Bool {
        codecs.contains { codecsTheServerCannotDecode.contains($0) }
    }

    /// The picture codecs of the clip's video tracks. Empty when they cannot be read (then the ordinary rules apply).
    static func videoCodecs(of asset: AVURLAsset) async -> [FourCharCode] {
        guard let tracks = try? await asset.loadTracks(withMediaType: .video) else { return [] }
        var codecs: [FourCharCode] = []
        for track in tracks {
            guard let descriptions = try? await track.load(.formatDescriptions) else { continue }
            for description in descriptions { codecs.append(CMFormatDescriptionGetMediaSubType(description)) }
        }
        return codecs
    }

    /// Whether this clip must be converted (AV1 / VP9 picture). The caller uses it to refuse, with a plain message, a clip that could not be converted.
    static func needsH264Copy(of source: URL) async -> Bool {
        needsH264Copy(codecs: await videoCodecs(of: AVURLAsset(url: source)))
    }

    /// A 720p H.264 MP4 copy of `source` in the temporary folder, or nil when the clip is small, the export fails, or the copy is not smaller
    /// (an AV1 / VP9 clip is converted whatever its size and the copy is kept even when it is larger).
    /// The copy carries no metadata (no location, device or creation time); the caller still neutralises it before the bytes leave the phone.
    static func smallerCopy(of source: URL) async -> URL? {
        guard let size = (try? FileManager.default.attributesOfItem(atPath: source.path)[.size] as? Int) ?? nil else { return nil }
        let asset = AVURLAsset(url: source)
        let mustConvert = needsH264Copy(codecs: await videoCodecs(of: asset))
        guard mustConvert || shouldTranscode(fileSize: size) else { return nil }
        guard let session = AVAssetExportSession(asset: asset, presetName: AVAssetExportPreset1280x720) else { return nil }
        let output = FileManager.default.temporaryDirectory.appendingPathComponent("clip-\(UUID().uuidString).mp4")
        session.outputURL = output
        session.outputFileType = .mp4
        session.shouldOptimizeForNetworkUse = true
        session.metadata = []

        let started = Date()
        let box = ExportBox(session)
        await withTaskCancellationHandler {
            await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
                box.session.exportAsynchronously { continuation.resume() }
            }
        } onCancel: {
            box.session.cancelExport()
        }

        let newSize = (try? FileManager.default.attributesOfItem(atPath: output.path)[.size] as? Int) ?? nil
        let seconds = Date().timeIntervalSince(started)
        guard session.status == .completed, let newSize, newSize > 0, mustConvert || newSize < size else {
            try? FileManager.default.removeItem(at: output)
            DiagnosticSnapshot.shared.record("clip compress skipped fromMB=\(size / 1_048_576) seconds=\(Int(seconds)) status=\(session.status.rawValue) mustConvert=\(mustConvert)")
            return nil
        }
        DiagnosticSnapshot.shared.record("clip compress fromMB=\(size / 1_048_576) toMB=\(newSize / 1_048_576) seconds=\(Int(seconds)) mustConvert=\(mustConvert)")
        return output
    }

    /// The export session is used from the task and from its cancel handler; AVFoundation allows that.
    private final class ExportBox: @unchecked Sendable {
        let session: AVAssetExportSession
        init(_ session: AVAssetExportSession) { self.session = session }
    }
}
