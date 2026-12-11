package com.example.pianoapp.score.parser

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** File `.mxl` là file zip chứa MusicXML. File chính được ghi trong `META-INF/container.xml`. */
object MxlUnzipper {

    private val ROOTFILE = Regex("""<rootfile[^>]*full-path\s*=\s*"([^"]+)"""")

    fun extractMainXml(bytes: ByteArray): ByteArray {
        val entries = mutableMapOf<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
                    entry = zip.nextEntry
                }
            }
        } catch (e: Exception) {
            throw ScoreParseException("File .mxl bị hỏng (không giải nén được)", e)
        }
        if (entries.isEmpty()) throw ScoreParseException("File .mxl rỗng")

        val container = entries["META-INF/container.xml"]?.toString(Charsets.UTF_8)
        val mainPath = container?.let { ROOTFILE.find(it)?.groupValues?.get(1) }
        mainPath?.let { path -> entries[path]?.let { return it } }

        return entries.entries
            .firstOrNull { (name, _) ->
                !name.startsWith("META-INF/") && (name.endsWith(".xml", true) || name.endsWith(".musicxml", true))
            }?.value
            ?: throw ScoreParseException("Không tìm thấy file MusicXML bên trong .mxl")
    }
}
