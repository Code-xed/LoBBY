package app.localbridge.shared.design.tokens

/** Minimal multiplatform JSON AST with zero external dependencies. */
sealed interface KmpJsonElement {
    data object JsonNull : KmpJsonElement
    data class JsonBool(val value: Boolean) : KmpJsonElement
    data class JsonNumber(val value: Double) : KmpJsonElement
    data class JsonString(val value: String) : KmpJsonElement
    data class JsonArray(val items: List<KmpJsonElement>) : KmpJsonElement
    data class JsonObject(val fields: Map<String, KmpJsonElement>) : KmpJsonElement {
        operator fun get(key: String): KmpJsonElement? = fields[key]
        fun asString(key: String): String? = (fields[key] as? JsonString)?.value
        fun asDouble(key: String): Double? = (fields[key] as? JsonNumber)?.value
        fun asBool(key: String): Boolean? = (fields[key] as? JsonBool)?.value
        fun asObject(key: String): JsonObject? = fields[key] as? JsonObject
        fun asArray(key: String): JsonArray? = fields[key] as? JsonArray
    }
}

object KmpJsonParser {
    fun parse(input: String): KmpJsonElement {
        val reader = Reader(input)
        val el = reader.readValue()
        reader.skipWs()
        if (!reader.eof()) error("Unexpected trailing JSON content at index ${reader.pos}")
        return el
    }

    fun parseOrNull(input: String): KmpJsonElement? = runCatching { parse(input) }.getOrNull()

    fun escapeString(value: String): String = buildString(value.length + 4) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
        append('"')
    }

    private class Reader(private val s: String) {
        var pos = 0

        fun eof(): Boolean = pos >= s.length

        fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        private fun peek(): Char {
            if (pos >= s.length) error("Unexpected end of JSON")
            return s[pos]
        }

        private fun expect(ch: Char) {
            skipWs()
            if (peek() != ch) error("Expected '$ch' at $pos, got '${peek()}'")
            pos++
        }

        fun readValue(): KmpJsonElement {
            skipWs()
            return when (val c = peek()) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> KmpJsonElement.JsonString(readString())
                't', 'f' -> readBool()
                'n' -> readNull()
                '-', in '0'..'9' -> readNumber()
                else -> error("Unexpected token '$c' at $pos")
            }
        }

        private fun readObject(): KmpJsonElement.JsonObject {
            pos++ // '{'
            skipWs()
            val map = linkedMapOf<String, KmpJsonElement>()
            if (pos < s.length && s[pos] == '}') {
                pos++
                return KmpJsonElement.JsonObject(map)
            }
            while (true) {
                skipWs()
                if (peek() != '"') error("Expected string key at $pos")
                val key = readString()
                expect(':')
                val v = readValue()
                map[key] = v
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return KmpJsonElement.JsonObject(map)
                    }
                    else -> error("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun readArray(): KmpJsonElement.JsonArray {
            pos++ // '['
            skipWs()
            val list = mutableListOf<KmpJsonElement>()
            if (pos < s.length && s[pos] == ']') {
                pos++
                return KmpJsonElement.JsonArray(list)
            }
            while (true) {
                list.add(readValue())
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return KmpJsonElement.JsonArray(list)
                    }
                    else -> error("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun readString(): String {
            pos++ // '"'
            return buildString {
                while (pos < s.length) {
                    val ch = s[pos++]
                    when (ch) {
                        '"' -> return toString()
                        '\\' -> {
                            if (pos >= s.length) error("Unterminated escape at $pos")
                            when (val esc = s[pos++]) {
                                '"', '\\', '/' -> append(esc)
                                'b' -> append('\b')
                                'f' -> append('\u000C')
                                'n' -> append('\n')
                                'r' -> append('\r')
                                't' -> append('\t')
                                'u' -> {
                                    if (pos + 4 > s.length) error("Invalid unicode escape at $pos")
                                    val code = s.substring(pos, pos + 4).toInt(16)
                                    pos += 4
                                    append(code.toChar())
                                }
                                else -> append(esc)
                            }
                        }
                        else -> append(ch)
                    }
                }
                error("Unterminated string")
            }
        }

        private fun readBool(): KmpJsonElement.JsonBool {
            return if (s.startsWith("true", pos)) {
                pos += 4
                KmpJsonElement.JsonBool(true)
            } else if (s.startsWith("false", pos)) {
                pos += 5
                KmpJsonElement.JsonBool(false)
            } else {
                error("Invalid boolean at $pos")
            }
        }

        private fun readNull(): KmpJsonElement.JsonNull {
            if (!s.startsWith("null", pos)) error("Invalid null at $pos")
            pos += 4
            return KmpJsonElement.JsonNull
        }

        private fun readNumber(): KmpJsonElement.JsonNumber {
            val start = pos
            if (s[pos] == '-') pos++
            while (pos < s.length && s[pos].isDigit()) pos++
            if (pos < s.length && s[pos] == '.') {
                pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            val num = s.substring(start, pos).toDoubleOrNull()
                ?: error("Invalid number at $start")
            return KmpJsonElement.JsonNumber(num)
        }
    }
}
