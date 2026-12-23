package com.odit.obd.elm

/**
 * One complete answer from one control unit.
 * [header] is the CAN id ("7E8", "18DAF110") or, for older protocols, the source address ("10").
 * [data] starts with the service byte (e.g. 0x43 for a mode 03 answer).
 */
class EcuMessage(val header: String, val data: IntArray, val complete: Boolean = true) {
    val service: Int get() = if (data.isNotEmpty()) data[0] else -1

    override fun toString(): String =
        header + ": " + data.joinToString(" ") { "%02X".format(it) } + if (complete) "" else " (непълно)"
}

object ElmErrors {
    private val KNOWN = listOf(
        "NO DATA", "UNABLE TO CONNECT", "BUS INIT", "CAN ERROR", "BUS ERROR", "BUS BUSY",
        "BUFFER FULL", "DATA ERROR", "<DATA ERROR", "<RX ERROR", "FB ERROR", "LV RESET",
        "STOPPED", "ERROR", "ACT ALERT", "?",
    )

    /** Returns the first adapter error found in the lines, if any. */
    fun find(lines: List<String>): String? {
        for (l in lines) {
            val u = l.trim().uppercase()
            if (u == "?") return "?"
            for (k in KNOWN) if (k != "?" && u.contains(k)) return if (k == "BUS INIT") "BUS INIT ERROR" else k
        }
        return null
    }
}

object ResponseParser {

    private fun isHex(s: String) = s.isNotEmpty() && s.all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }

    private fun bytes(hex: String): IntArray = IntArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16) }

    /**
     * True when the adapter answered [command] without the sender's address, although AT H1 was accepted
     * earlier. Real Golf IV log (2.5.2): "41 01 00 07 E5 E5" instead of "48 6B 10 41 01 00 07 E5 E5 D6" for
     * a whole session. Read as if the address were there, such an answer is silently wrong or lost.
     */
    fun headersMissing(command: String, lines: List<String>): Boolean {
        val cmd = command.replace(" ", "")
        if (cmd.length < 2 || !isHex(cmd) || cmd.uppercase().startsWith("AT")) return false
        val sid = cmd.substring(0, 2).toInt(16)
        // The byte after the service in a positive answer is the one asked for (not for 03, 04, 07...).
        val pid = if (sid in WITH_PID && cmd.length >= 4) cmd.substring(2, 4).toInt(16) else null
        return lines.any { raw ->
            // Long CAN answers without addresses are numbered: "014", "0: 49 02 01 ...".
            if (Regex("""^[0-9A-Fa-f]:.*""").matches(raw.trim())) return@any true
            val line = raw.replace(" ", "")
            if (!isHex(line) || line.length % 2 != 0) return@any false
            val b = bytes(line)
            val answers = (b[0] == sid + 0x40 && (pid == null || b.getOrNull(1) == pid)) ||
                (b.size == 3 && b[0] == 0x7F && b[1] == sid)
            // With addresses the service byte is the fourth: "41 6B 10 41 00 ..." (J1850) is a normal answer.
            val addressed = b.size >= 5 && (b[3] == sid + 0x40 || b[3] == 0x7F)
            answers && !addressed
        }
    }

    /** Services whose positive answer repeats the first request byte. */
    private val WITH_PID = setOf(0x01, 0x02, 0x09, 0x21, 0x22, 0x1A, 0x19)

    /**
     * Parses lines printed by the ELM327 with headers ON (ATH1) into messages.
     * CAN answers are re-assembled from ISO-TP frames per sender.
     */
    fun parse(lines: List<String>, protocol: ObdProtocol): List<EcuMessage> =
        if (protocol.isCan) parseCan(lines, protocol.is29bit) else parseLegacy(lines)

    private fun parseCan(lines: List<String>, is29: Boolean): List<EcuMessage> {
        val headerLen = if (is29) 8 else 3
        val frames = mutableListOf<Pair<String, IntArray>>()
        for (raw in lines) {
            val line = raw.replace(" ", "")
            if (!isHex(line) || line.length <= headerLen) continue
            if ((line.length - headerLen) % 2 != 0) continue
            frames += line.substring(0, headerLen).uppercase() to bytes(line.substring(headerLen))
        }

        val result = mutableListOf<EcuMessage>()
        class Partial(val header: String, val total: Int, val buf: MutableList<Int>, var nextSeq: Int)
        val partials = LinkedHashMap<String, Partial>()

        for ((header, f) in frames) {
            if (f.isEmpty()) continue
            when (f[0] shr 4) {
                0 -> { // single frame
                    var len = f[0] and 0x0F
                    var start = 1
                    if (len == 0 && f.size > 1) { len = f[1]; start = 2 } // CAN FD style escape
                    val end = minOf(f.size, start + len)
                    if (end > start) result += EcuMessage(header, f.copyOfRange(start, end))
                }
                1 -> { // first frame
                    if (f.size < 2) continue
                    partials[header]?.let { result += EcuMessage(header, it.buf.toIntArray(), complete = false) }
                    val total = ((f[0] and 0x0F) shl 8) or f[1]
                    val buf = f.drop(2).take(total).toMutableList()
                    partials[header] = Partial(header, total, buf, 1)
                }
                2 -> { // consecutive frame
                    val p = partials[header] ?: continue
                    val remaining = p.total - p.buf.size
                    p.buf.addAll(f.drop(1).take(remaining))
                    p.nextSeq = (p.nextSeq + 1) and 0x0F
                    if (p.buf.size >= p.total) {
                        result += EcuMessage(header, p.buf.toIntArray())
                        partials.remove(header)
                    }
                }
                else -> Unit // flow control frames are not answers
            }
        }
        for (p in partials.values) result += EcuMessage(p.header, p.buf.toIntArray(), complete = false)
        return result
    }

    /** J1850 / ISO 9141 / KWP: "48 6B 10 41 00 BE 3F A8 13 C4" = 3 header bytes, data, checksum. */
    private fun parseLegacy(lines: List<String>): List<EcuMessage> {
        val result = mutableListOf<EcuMessage>()
        for (raw in lines) {
            val line = raw.replace(" ", "")
            if (!isHex(line) || line.length % 2 != 0) continue
            val b = bytes(line)
            if (b.size < 5) continue
            val source = "%02X".format(b[2])
            // KWP2000 with a separate length byte (format byte 0x80 / 0xC0 has no length in it).
            val start = if (b[0] and 0x3F == 0 && b[0] and 0x80 != 0 && b.size >= 6) 4 else 3
            result += EcuMessage(source, b.copyOfRange(start, b.size - 1))
        }
        return result
    }
}
