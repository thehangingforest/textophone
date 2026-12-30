package io.github.thehangingforest.textophone

/**
 * Parseur minimal du JSON de tinyasr (pas de dependance externe).
 * Evenements : {"type":"commit","words":[{"text":"..."}]},
 *              {"type":"replace","words":[...]},
 *              {"type":"partial","open":[...],"tail":[...]},
 *              {"type":"eou","at":..,"p":..}
 * On ne garde que "type" et les champs "text" des tableaux de mots.
 */
object Events {
    data class Result(val committed: String = "", val partial: String = "", val replace: Boolean = false)

    fun parse(json: String?): Result {
        if (json == null) return Result()
        var committed = StringBuilder()
        var partial = StringBuilder()
        var replace = false
        var i = 0
        while (i < json.length) {
            val o = json.indexOf('{', i)
            if (o < 0) break
            // profondeur 1 = l'objet evenement ; on ne descend pas dans les mots
            var depth = 1
            var j = o + 1
            var inStr = false
            var esc = false
            while (j < json.length && depth > 0) {
                val c = json[j]
                if (esc) { esc = false; j++; continue }
                if (c == '\\') { esc = true; j++; continue }
                if (c == '"') { inStr = !inStr; j++; continue }
                if (!inStr) {
                    if (c == '{') depth++
                    else if (c == '}') depth--
                }
                j++
            }
            val obj = json.substring(o, j)
            i = j
            val type = field(obj, "type")
            when (type) {
                "commit" -> appendWords(obj, "words", committed)
                "replace" -> { replace = true; committed.setLength(0); appendWords(obj, "words", committed) }
                "partial" -> {
                    partial.setLength(0)
                    appendWords(obj, "open", partial)
                    appendWords(obj, "tail", partial)
                }
            }
        }
        return Result(committed.toString(), partial.toString(), replace)
    }

    /** Valeur string d'un champ de premier niveau (assez pour "type"). */
    private fun field(obj: String, key: String): String? {
        val k = obj.indexOf("\"" + key + "\"")
        if (k < 0) return null
        val c = obj.indexOf(':', k)
        if (c < 0) return null
        val q1 = obj.indexOf('"', c + 1)
        if (q1 < 0) return null
        val sb = StringBuilder()
        var p = q1 + 1
        while (p < obj.length) {
            val ch = obj[p]
            if (ch == '\\') {
                if (p + 1 < obj.length && obj[p + 1] == 'n') { sb.append('\n'); p += 2; continue }
                if (p + 1 < obj.length) { sb.append(obj[p + 1]); p += 2; continue }
            }
            if (ch == '"') break
            sb.append(ch)
            p++
        }
        return sb.toString()
    }

    /** Extrait les "text" d'un tableau de mots nomme [key] dans l'objet. */
    private fun appendWords(obj: String, key: String, out: StringBuilder) {
        val k = obj.indexOf("\"" + key + "\"")
        if (k < 0) return
        val colon = obj.indexOf(':', k)
        if (colon < 0) return
        val lb = obj.indexOf('[', colon)
        if (lb < 0) return
        var rb = lb + 1
        var depth = 1
        var inStr = false
        var esc = false
        while (rb < obj.length && depth > 0) {
            val c = obj[rb]
            if (esc) { esc = false; rb++; continue }
            if (c == '\\') { esc = true; rb++; continue }
            if (c == '"') { inStr = !inStr; rb++; continue }
            if (!inStr) { if (c == '[') depth++ else if (c == ']') depth-- }
            rb++
        }
        val arr = obj.substring(lb, rb)
        var p = 0
        while (true) {
            val t = arr.indexOf("\"text\"", p)
            if (t < 0) break
            val q1 = arr.indexOf('"', t + 6)
            if (q1 < 0) break
            val sb = StringBuilder()
            var x = q1 + 1
            while (x < arr.length) {
                val ch = arr[x]
                if (ch == '\\') {
                    if (x + 1 < arr.length) {
                        when (arr[x + 1]) {
                            'n' -> { sb.append('\n'); x += 2; continue }
                            't' -> { sb.append('\t'); x += 2; continue }
                            'u' -> { // \uXXXX -> caractere (BMP)
                                if (x + 5 < arr.length) {
                                    try { sb.append(arr.substring(x + 2, x + 6).toInt(16).toChar()) } catch (_: Exception) {}
                                    x += 6; continue
                                }
                            }
                            else -> { sb.append(arr[x + 1]); x += 2; continue }
                        }
                    }
                }
                if (ch == '"') break
                sb.append(ch)
                x++
            }
            if (out.isNotEmpty() && !out.endsWith(" ") && !out.endsWith("\n")) out.append(' ')
            out.append(sb)
            p = x + 1
        }
    }
}
