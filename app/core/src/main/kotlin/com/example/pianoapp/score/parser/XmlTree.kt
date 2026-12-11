package com.example.pianoapp.score.parser

import org.xmlpull.v1.XmlPullParser
import java.io.Reader

/** Cây XML tối giản. File MusicXML của một bài piano chỉ vài trăm KB nên đọc hết vào bộ nhớ là ổn. */
class XmlElement(val name: String, val attrs: Map<String, String>) {
    val children = mutableListOf<XmlElement>()
    private val textBuilder = StringBuilder()
    val text: String get() = textBuilder.toString().trim()

    internal fun appendText(s: String) { textBuilder.append(s) }

    fun child(name: String): XmlElement? = children.firstOrNull { it.name == name }
    fun children(name: String): List<XmlElement> = children.filter { it.name == name }
    fun has(name: String): Boolean = children.any { it.name == name }
    fun childText(name: String): String? = child(name)?.text?.takeIf { it.isNotEmpty() }
    fun path(vararg names: String): XmlElement? {
        var cur: XmlElement? = this
        for (n in names) cur = cur?.child(n)
        return cur
    }
}

object XmlTree {
    fun parse(reader: Reader, parser: XmlPullParser): XmlElement {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(reader)
        val stack = ArrayDeque<XmlElement>()
        var root: XmlElement? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val attrs = buildMap {
                        for (i in 0 until parser.attributeCount) put(parser.getAttributeName(i), parser.getAttributeValue(i))
                    }
                    val el = XmlElement(parser.name, attrs)
                    stack.lastOrNull()?.children?.add(el) ?: run { root = el }
                    stack.addLast(el)
                }
                XmlPullParser.TEXT -> stack.lastOrNull()?.appendText(parser.text)
                XmlPullParser.END_TAG -> stack.removeLastOrNull()
            }
            event = parser.next()
        }
        return root ?: throw ScoreParseException("File XML rỗng")
    }
}
