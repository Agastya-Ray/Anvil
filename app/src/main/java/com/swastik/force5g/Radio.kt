package com.swastik.force5g

/**
 * Allowed-network-type bitmasks. Bit (n-1) = TelephonyManager.NETWORK_TYPE_n.
 * Applied with `cmd phone set-allowed-network-types-for-users -s SLOT <binary mask>`.
 */
object Radio {
    private fun bit(type: Int) = 1L shl (type - 1)

    /** 5G only (NR = 20). */
    val NR = bit(20)

    /** Normal auto: 5G + 4G (LTE 13, LTE_CA 19) + 3G/2G. */
    val AUTO = listOf(20, 13, 19, 16, 1, 2, 3, 8, 9, 10, 15, 17).fold(0L) { a, t -> a or bit(t) }

    fun name(mask: Long?) = when (mask) {
        null -> "?"
        NR -> "5G only"
        AUTO -> "5G/4G auto"
        else -> java.lang.Long.toBinaryString(mask)
    }

    /** Returns null on success, else an error string. */
    fun set(slot: Int, mask: Long): String? {
        val out = Shell.run("cmd phone set-allowed-network-types-for-users -s $slot ${java.lang.Long.toBinaryString(mask)}")
            ?: return "Shizuku not connected"
        val ok = out.startsWith("exit=0") &&
            !out.contains("error", true) && !out.contains("fail", true) && !out.contains("exception", true)
        if (!ok) return out.replace('\n', ' ').take(200)
        val now = get(slot)
        if (now != null && now != mask) return "set ${name(mask)} but phone reports ${name(now)}"
        return null
    }

    fun get(slot: Int): Long? {
        val out = Shell.run("cmd phone get-allowed-network-types-for-users -s $slot") ?: return null
        if (!out.startsWith("exit=0")) return null
        val body = out.substringAfter('\n')
        val token = Regex("\\d+").findAll(body).map { it.value }.maxByOrNull { it.length } ?: return null
        return try {
            if (token.length >= 10 && token.all { it == '0' || it == '1' }) token.toLong(2) else token.toLong()
        } catch (e: NumberFormatException) { null }
    }
}
