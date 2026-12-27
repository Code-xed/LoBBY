package app.localbridge.shared.core

/**
 * Strict structural checks for JSON that is parsed by platform libraries whose
 * duplicate-key handling may differ (notably Android's ordered `org.json` and
 * the JVM `org.json`, which uses a hash map). Signatures cover exact wire text,
 * so duplicate keys must be rejected before a second parser can reinterpret the
 * signed payload.
 */
object LobbyJsonIntegrity {
    /** Throws [IllegalArgumentException] when [json] is malformed or repeats an object key. */
    fun validateUniqueObjectKeys(json: String) {
        DuplicateKeyScanner(json).parseDocument()
    }

    private class DuplicateKeyScanner(private val text: String) {
        private var index = 0

        fun parseDocument() {
            if (text.startsWith('\uFEFF')) index = 1
            skipWhitespace()
            parseValue()
            skipWhitespace()
            if (index != text.length) fail("Unexpected trailing content")
        }

        private fun parseValue() {
            skipWhitespace()
            if (index >= text.length) fail("Missing JSON value")
            when (text[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> expectLiteral("true")
                'f' -> expectLiteral("false")
                'n' -> expectLiteral("null")
                '-', in '0'..'9' -> parseNumber()
                else -> fail("Unexpected JSON token")
            }
        }

        private fun parseObject() {
            index++ // '{'
            skipWhitespace()
            if (peek() == '}') {
                index++
                return
            }
            val seenKeys = HashSet<String>()
            while (true) {
                skipWhitespace()
                if (peek() != '"') fail("Expected object key")
                val key = parseString()
                if (!seenKeys.add(key)) fail("Duplicate JSON object key")
                skipWhitespace()
                expect(':')
                parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> {
                        index++
                        skipWhitespace()
                        if (peek() == '}') fail("Trailing comma in object")
                    }
                    '}' -> {
                        index++
                        return
                    }
                    else -> fail("Expected ',' or '}'")
                }
            }
        }

        private fun parseArray() {
            index++ // '['
            skipWhitespace()
            if (peek() == ']') {
                index++
                return
            }
            while (true) {
                parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> {
                        index++
                        skipWhitespace()
                        if (peek() == ']') fail("Trailing comma in array")
                    }
                    ']' -> {
                        index++
                        return
                    }
                    else -> fail("Expected ',' or ']'")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val out = StringBuilder()
            while (index < text.length) {
                val c = text[index++]
                when {
                    c == '"' -> return out.toString()
                    c == '\\' -> {
                        if (index >= text.length) fail("Unterminated escape")
                        when (val escaped = text[index++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (index + 4 > text.length) fail("Incomplete unicode escape")
                                var value = 0
                                for (offset in 0 until 4) {
                                    val digit = text[index + offset].digitToIntOrNull(16)
                                        ?: fail("Invalid unicode escape")
                                    value = (value shl 4) or digit
                                }
                                index += 4
                                out.append(value.toChar())
                            }
                            else -> fail("Invalid escape \\$escaped")
                        }
                    }
                    c.code < 0x20 -> fail("Control character in JSON string")
                    else -> out.append(c)
                }
            }
            fail("Unterminated JSON string")
        }

        private fun parseNumber() {
            if (peek() == '-') index++
            if (index >= text.length) fail("Incomplete number")
            if (text[index] == '0') {
                index++
            } else if (text[index] in '1'..'9') {
                while (index < text.length && text[index] in '0'..'9') index++
            } else {
                fail("Invalid number")
            }
            if (peek() == '.') {
                index++
                if (index >= text.length || text[index] !in '0'..'9') fail("Invalid fraction")
                while (index < text.length && text[index] in '0'..'9') index++
            }
            if (peek() == 'e' || peek() == 'E') {
                index++
                if (peek() == '+' || peek() == '-') index++
                if (index >= text.length || text[index] !in '0'..'9') fail("Invalid exponent")
                while (index < text.length && text[index] in '0'..'9') index++
            }
            if (index < text.length && text[index] !in " \t\r\n,}]") {
                fail("Invalid number delimiter")
            }
        }

        private fun expectLiteral(literal: String) {
            if (!text.startsWith(literal, index)) {
                fail("Invalid JSON literal")
            }
            index += literal.length
            if (index < text.length && text[index] !in " \t\r\n,}]") {
                fail("Invalid literal delimiter")
            }
        }

        private fun expect(expected: Char) {
            if (index >= text.length || text[index] != expected) fail("Expected '$expected'")
            index++
        }

        private fun peek(): Char? = if (index < text.length) text[index] else null

        private fun skipWhitespace() {
            while (index < text.length && text[index] in " \t\r\n") index++
        }

        private fun fail(message: String): Nothing =
            throw IllegalArgumentException("$message at offset $index")
    }
}
