package com.example.pianoapp.score.parser

import com.example.pianoapp.score.model.Score
import org.xmlpull.v1.XmlPullParser

enum class ScoreFormat(val label: String) {
    MUSICXML("MusicXML"), MXL("MXL"), MIDI("MIDI");

    companion object {
        val SUPPORTED_EXTENSIONS = listOf("mxl", "musicxml", "xml", "mid", "midi")

        fun fromFileName(name: String): ScoreFormat? = when (name.substringAfterLast('.', "").lowercase()) {
            "mxl" -> MXL
            "musicxml", "xml" -> MUSICXML
            "mid", "midi" -> MIDI
            else -> null
        }

        /** Nhận dạng theo nội dung (dùng khi tên file không có phần mở rộng). */
        fun sniff(bytes: ByteArray): ScoreFormat? {
            if (bytes.size >= 4) {
                if (bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) return MXL
                if (String(bytes, 0, 4, Charsets.US_ASCII) == "MThd") return MIDI
            }
            val head = decodeText(bytes.copyOf(minOf(bytes.size, 512))).trimStart()
            return if (head.startsWith("<")) MUSICXML else null
        }

        /** Giải mã text XML theo BOM (UTF-8 / UTF-16), mặc định UTF-8. */
        fun decodeText(bytes: ByteArray): String = when {
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, Charsets.UTF_16)
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, Charsets.UTF_16)
            else -> String(bytes, Charsets.UTF_8)
        }
    }
}

/**
 * @param score dữ liệu để luyện
 * @param musicXml MusicXML để OpenSheetMusicDisplay vẽ (với file MIDI là bản sinh ra)
 */
class LoadedScore(val score: Score, val musicXml: String, val format: ScoreFormat)

/** Đọc mọi định dạng hỗ trợ về [LoadedScore]. */
class ScoreLoader(newParser: () -> XmlPullParser) {

    private val xmlParser = MusicXmlParser(newParser)

    fun load(bytes: ByteArray, fileName: String): LoadedScore {
        if (bytes.isEmpty()) throw ScoreParseException("File rỗng")
        val format = ScoreFormat.fromFileName(fileName) ?: ScoreFormat.sniff(bytes)
            ?: throw ScoreParseException("Định dạng không hỗ trợ. Chỉ nhận .mxl, .musicxml, .xml, .mid, .midi")

        if (format != ScoreFormat.MIDI && format != ScoreFormat.MXL && looksLikeHtml(bytes)) {
            throw ScoreParseException(
                "Đây là trang web (HTML), không phải file MusicXML. Trên GitHub hãy mở file rồi bấm nút " +
                    "\"Download raw file\" (biểu tượng tải xuống) hoặc \"Raw\", đừng bấm giữ vào tên file để tải.",
            )
        }

        val xml = when (format) {
            ScoreFormat.MUSICXML -> ScoreFormat.decodeText(bytes)
            ScoreFormat.MXL -> ScoreFormat.decodeText(MxlUnzipper.extractMainXml(bytes))
            ScoreFormat.MIDI -> MidiToMusicXml.convert(
                MidiFileParser.parse(bytes),
                fallbackTitle = fileName.substringBeforeLast('.').ifBlank { "Không tên" },
            )
        }
        return LoadedScore(xmlParser.parse(stripDoctype(xml)), xml, format)
    }

    /** File tải nhầm trang web: bắt đầu bằng <!DOCTYPE html> hoặc <html. */
    private fun looksLikeHtml(bytes: ByteArray): Boolean {
        val head = ScoreFormat.decodeText(bytes.copyOf(minOf(bytes.size, 1024))).trimStart().lowercase()
        return head.startsWith("<!doctype html") || head.startsWith("<html")
    }

    /** Bỏ <!DOCTYPE ...> để XmlPullParser không cố đọc DTD bên ngoài. */
    private fun stripDoctype(xml: String): String = DOCTYPE.replace(xml, "")

    private companion object {
        val DOCTYPE = Regex("<!DOCTYPE[^>\\[]*(\\[[^]]*])?\\s*>", RegexOption.IGNORE_CASE)
    }
}
