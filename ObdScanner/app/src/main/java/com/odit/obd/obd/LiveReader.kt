package com.odit.obd.obd

/**
 * Reads live values as fast as this car and adapter allow.
 *
 * One value per request is slow with an ELM327: after the car's answer the adapter keeps listening for
 * other control units until its time runs out (real Clio IV log: 240 ms per value, about 40 of them the
 * car's). So, trying the faster way first and falling back for the rest of the session when it is not
 * understood:
 *  - on CAN up to six values are asked in one request (SAE J1979 obliges the car to accept that);
 *  - otherwise the request says how many answers to expect ("010C1"), which ends the wait at once.
 */
class LiveReader(private val s: ObdSession) {

    private var batch = s.protocol.isCan
    private var counted = true

    /** Control units that answer OBD requests; 0 until known. */
    private var units = 0

    /** Values the car left out of a joint answer: asked on their own. */
    private val alone = mutableSetOf<Int>()

    /** Reads every value of [pids] once; [onValue] gets the data bytes, or null when the car gave none. */
    suspend fun read(pids: List<Int>, onValue: (pid: Int, data: IntArray?) -> Unit) {
        val single = pids.toMutableList()
        if (batch) {
            val together = pids.filter { it !in alone && Pids.all.containsKey(it) }
            if (together.size > 1) {
                for (group in together.chunked(MAX_TOGETHER)) {
                    if (group.size < 2 || !batch) continue
                    val got = readTogether(group)
                    if (got.isEmpty()) {
                        batch = false
                        s.note("данни на живо: колата не приема общи заявки — чета стойностите една по една")
                        break
                    }
                    for (pid in group) {
                        val data = got[pid]
                        if (data == null) alone += pid else { single -= pid; onValue(pid, data) }
                    }
                }
            }
        }
        for (pid in single) onValue(pid, readOne(pid))
    }

    private suspend fun readTogether(pids: List<Int>): Map<Int, IntArray> {
        val cmd = "01" + pids.joinToString("") { "%02X".format(it) }
        val parts = s.liveRequest(cmd).positive(0x01).filter { it.complete }
            .sortedByDescending { ObdSession.isEngine(it.header) }
            .mapNotNull { split(it.data, pids) }
        val out = LinkedHashMap<Int, IntArray>()
        for (p in parts) for ((pid, data) in p) out.putIfAbsent(pid, data)
        return out
    }

    private suspend fun readOne(pid: Int): IntArray? {
        if (units == 0) units = s.liveRequest("0100").positive(0x01).map { it.header }.distinct().size.coerceAtLeast(1)
        val cmd = "01%02X".format(pid)
        if (counted) {
            pick(s.liveRequest(cmd + units.coerceAtMost(9)), pid)?.let { return it }
            // Not understood, or simply no such value: the plain request tells which.
            val plain = pick(s.liveRequest(cmd), pid) ?: return null
            counted = false
            return plain
        }
        return pick(s.liveRequest(cmd), pid)
    }

    private fun pick(reply: ObdReply, pid: Int): IntArray? {
        val msgs = reply.positive(0x01).filter { it.data.size >= 2 && it.data[1] == pid }
        val m = msgs.firstOrNull { ObdSession.isEngine(it.header) } ?: msgs.firstOrNull() ?: return null
        return m.data.copyOfRange(2, m.data.size)
    }

    companion object {
        /** SAE J1979: at most six values in one request. */
        const val MAX_TOGETHER = 6

        /**
         * Takes a joint answer ("41 0C 0F A0 0D 00 05 7B") apart. Null when it does not fit the lengths of
         * the values asked for: then nothing in it can be trusted.
         */
        fun split(data: IntArray, asked: List<Int>): Map<Int, IntArray>? {
            val out = LinkedHashMap<Int, IntArray>()
            var i = 1
            while (i < data.size) {
                val pid = data[i]
                val def = Pids.all[pid] ?: return null
                val end = i + 1 + def.bytes
                if (pid !in asked || pid in out || end > data.size) return null
                out[pid] = data.copyOfRange(i + 1, end)
                i = end
            }
            return out
        }
    }
}
