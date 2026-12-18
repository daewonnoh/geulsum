package com.myreader.app.update

/**
 * Semantic Versioning 문자열 비교기.
 * 예: "v0.9.0", "0.9.0", "0.1.0-mvp", "1.0.0-beta.2" 등을 일관되게 비교합니다.
 */
object VersionComparator {

    fun normalize(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .trim()
    }

    fun isRemoteNewer(currentVersion: String, remoteVersion: String): Boolean {
        return compare(remoteVersion, currentVersion) > 0
    }

    /**
     * a > b 이면 양수, a < b 이면 음수, 같으면 0을 반환합니다.
     */
    fun compare(a: String, b: String): Int {
        val parsedA = parse(a)
        val parsedB = parse(b)

        val maxCoreLen = maxOf(parsedA.coreNumbers.size, parsedB.coreNumbers.size)
        for (i in 0 until maxCoreLen) {
            val numA = parsedA.coreNumbers.getOrElse(i) { 0 }
            val numB = parsedB.coreNumbers.getOrElse(i) { 0 }
            if (numA != numB) return numA.compareTo(numB)
        }

        val preA = parsedA.preRelease
        val preB = parsedB.preRelease
        if (preA == null && preB == null) return 0
        if (preA == null) return 1 // 정식 버전 > 프리릴리스 (예: 0.9.0 > 0.9.0-beta.1)
        if (preB == null) return -1

        val tokensA = preA.split('.', '-', '_')
        val tokensB = preB.split('.', '-', '_')
        val maxPreLen = maxOf(tokensA.size, tokensB.size)
        for (i in 0 until maxPreLen) {
            val tA = tokensA.getOrNull(i)
            val tB = tokensB.getOrNull(i)
            if (tA == null && tB == null) return 0
            if (tA == null) return -1
            if (tB == null) return 1

            val intA = tA.toIntOrNull()
            val intB = tB.toIntOrNull()
            val cmp = when {
                intA != null && intB != null -> intA.compareTo(intB)
                intA != null -> -1
                intB != null -> 1
                else -> tA.compareTo(tB, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    private data class ParsedVersion(
        val coreNumbers: List<Int>,
        val preRelease: String?
    )

    private fun parse(raw: String): ParsedVersion {
        val cleaned = normalize(raw).substringBefore('+')
        val dashIndex = cleaned.indexOf('-')
        val corePart = if (dashIndex >= 0) cleaned.substring(0, dashIndex) else cleaned
        val prePart = if (dashIndex >= 0) cleaned.substring(dashIndex + 1).ifBlank { null } else null

        val numbers = corePart
            .split('.')
            .map { part ->
                val digits = part.takeWhile { it.isDigit() }
                digits.toIntOrNull() ?: 0
            }
            .ifEmpty { listOf(0) }

        return ParsedVersion(coreNumbers = numbers, preRelease = prePart)
    }
}
