package com.egelon.digitalpet.core.model

class Rng(seed: Long) {
    var seed: Long = seed
        private set

    fun nextLong(): Long {
        seed += -0x61c8864680b583ebL
        var z = seed
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    fun nextInt(bound: Int): Int {
        require(bound > 0)
        return ((nextLong() ushr 33) % bound).toInt()
    }

    companion object {
        fun seedFrom(text: String): Long =
            text.fold(-0x340d631b7bdddcdbL) { hash, char -> (hash xor char.code.toLong()) * 0x100000001b3L }
    }
}
