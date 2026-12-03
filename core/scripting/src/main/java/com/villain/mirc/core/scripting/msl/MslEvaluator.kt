package com.villain.mirc.core.scripting.msl

import com.villain.mirc.core.irc.state.IrcStateTracker
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow
import kotlin.random.Random

/**
 * Pure-Kotlin mSL expression, `%variable`, `$+` concatenation, built-in `$identifier`,
 * custom `$alias(...)`, `$calc(...)`, and `if`/`while`/`$iif` condition evaluator.
 */
internal class MslEvaluator(
    private val stateTracker: IrcStateTracker,
    private val getGlobalVar: (String) -> String?,
    private val resolveScriptDir: () -> File,
    private val onWarn: (String) -> Unit,
    private val invokeCustomIdentifier: suspend (scriptId: String, name: String, args: List<String>) -> String?,
) {
    /**
     * Mutable per-invocation state for local `var %x`, `$v1`, `$v2`, and `$ifmatch`.
     */
    class EvalState(
        val ctx: MslExecutionContext,
        val serverInfo: MslServerInfo,
        val localVars: MutableMap<String, String> = linkedMapOf(),
        var v1: String = "",
        var v2: String = "",
    )

    suspend fun evaluateText(input: String, state: EvalState): String {
        if (input.isEmpty()) return ""
        // Handle `$+` infix concatenation: `a $+ b` -> `ab`
        // First evaluate tokens containing identifiers and variables, then collapse ` $+ `
        val substituted = substituteIdentifiersAndVars(input, state)
        return collapseConcat(substituted)
    }

    private suspend fun substituteIdentifiersAndVars(input: String, state: EvalState): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                // `$+` infix operator — preserve marker for collapse pass unless it's `$+(...)`
                ch == '$' && i + 1 < input.length && input[i + 1] == '+' -> {
                    if (i + 2 < input.length && input[i + 2] == '(') {
                        val (rawArgs, endIdx) = readBalancedParens(input, i + 2)
                        val args = splitArgs(rawArgs).map { evaluateText(it.trim(), state) }
                        sb.append(args.joinToString(""))
                        i = endIdx
                    } else {
                        sb.append("\u0000CONCAT\u0000")
                        i += 2
                    }
                }
                // Positional args: `$0`, `$1`, `$1-`, `$2-4`, etc.
                ch == '$' && i + 1 < input.length && input[i + 1].isDigit() -> {
                    var j = i + 1
                    while (j < input.length && (input[j].isDigit() || input[j] == '-')) j++
                    val spec = input.substring(i + 1, j)
                    sb.append(resolvePositionalArg(spec, state.ctx))
                    i = j
                }
                // `$identifier` or `$identifier(args)`
                ch == '$' && i + 1 < input.length && (input[i + 1].isLetter() || input[i + 1] == '_') -> {
                    var j = i + 1
                    while (j < input.length && (input[j].isLetterOrDigit() || input[j] == '_')) j++
                    val name = input.substring(i + 1, j)
                    if (j < input.length && input[j] == '(') {
                        val (rawArgs, endIdx) = readBalancedParens(input, j)
                        val resolved = resolveFunctionIdentifier(name, rawArgs, state)
                        sb.append(resolved)
                        i = endIdx
                    } else {
                        sb.append(resolveSimpleIdentifier(name, state))
                        i = j
                    }
                }
                // `%variable`
                ch == '%' && i + 1 < input.length && isVarNameChar(input[i + 1]) -> {
                    var j = i + 1
                    while (j < input.length && isVarNameChar(input[j])) j++
                    val varKey = input.substring(i, j).lowercase()
                    val value = state.localVars[varKey] ?: getGlobalVar(varKey).orEmpty()
                    sb.append(value)
                    i = j
                }
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun collapseConcat(s: String): String {
        if (!s.contains("\u0000CONCAT\u0000")) return s
        return s.replace(Regex("""[ \t]*\u0000CONCAT\u0000[ \t]*"""), "")
    }

    private fun isVarNameChar(c: Char): Boolean =
        c.isLetterOrDigit() || c == '_' || c == '.' || c == '-'

    private fun resolvePositionalArg(spec: String, ctx: MslExecutionContext): String {
        if (spec == "0") return ctx.argTokens.size.toString()
        val dashIdx = spec.indexOf('-')
        if (dashIdx < 0) {
            val n = spec.toIntOrNull() ?: return ""
            return ctx.argTokens.getOrNull(n - 1).orEmpty()
        }
        val start = spec.substring(0, dashIdx).toIntOrNull()?.coerceAtLeast(1) ?: 1
        val endStr = spec.substring(dashIdx + 1)
        if (endStr.isEmpty()) {
            if (start == 1 && ctx.rawArgs.isNotEmpty()) return ctx.rawArgs
            return if (start - 1 < ctx.argTokens.size) {
                ctx.argTokens.drop(start - 1).joinToString(" ")
            } else {
                ""
            }
        }
        val end = endStr.toIntOrNull() ?: return ""
        if (start - 1 >= ctx.argTokens.size || end < start) return ""
        return ctx.argTokens.subList(start - 1, end.coerceAtMost(ctx.argTokens.size)).joinToString(" ")
    }

    private suspend fun resolveSimpleIdentifier(rawName: String, state: EvalState): String {
        val ctx = state.ctx
        val srv = state.serverInfo
        return when (rawName.lowercase()) {
            "nick" -> ctx.nick
            "pnick" -> ctx.pnick.ifBlank { ctx.nick }
            "address" -> ctx.address
            "fulladdress" -> ctx.fullAddress
            "site" -> ctx.site.ifBlank { ctx.address.substringAfter('@', "") }
            "chan", "target" -> ctx.chan
            "active" -> ctx.active.ifBlank { ctx.chan }
            "me" -> srv.nick
            "anick" -> srv.altNick
            "server" -> srv.host
            "network" -> srv.network
            "port" -> srv.port.toString()
            "knick" -> ctx.targetNick
            "bnick" -> ctx.targetNick
            "banmask" -> ctx.banMask
            "newnick" -> ctx.newNick
            "numeric" -> ctx.rawNumeric
            "v1", "ifmatch" -> state.v1
            "v2" -> state.v2
            "script" -> File(resolveScriptDir(), ctx.scriptFileName).absolutePath
            "scriptdir" -> resolveScriptDir().absolutePath.let { if (it.endsWith(File.separator)) it else "$it${File.separator}" }
            "time" -> SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            "date" -> SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date())
            "ctime" -> (System.currentTimeMillis() / 1000L).toString()
            "true" -> "\$true"
            "false" -> "\$false"
            "null" -> ""
            "crlf" -> "\r\n"
            else -> {
                // Check custom identifier without arguments (e.g. `$myver`)
                invokeCustomIdentifier(ctx.scriptId, rawName.lowercase(), emptyList()) ?: ""
            }
        }
    }

    private suspend fun resolveFunctionIdentifier(rawName: String, rawArgs: String, state: EvalState): String {
        val name = rawName.lowercase()

        // Short-circuit `$iif(cond, trueVal, falseVal)` so only chosen branch is evaluated
        if (name == "iif") {
            val parts = splitArgs(rawArgs)
            val condExpr = parts.getOrNull(0).orEmpty()
            val matched = evaluateCondition(condExpr, state)
            return if (matched) {
                evaluateText(parts.getOrNull(1)?.trim().orEmpty(), state)
            } else {
                evaluateText(parts.getOrNull(2)?.trim().orEmpty(), state)
            }
        }

        // Windows-only `$dll` / `$com` / `$did` / `$dialog`
        if (name in setOf("dll", "dllcall", "com", "comval", "did", "dialog")) {
            onWarn("Skipped Windows-only identifier `\$$rawName(...)`.")
            return ""
        }

        val args = splitArgs(rawArgs).map { evaluateText(it.trim(), state) }

        return when (name) {
            "left" -> {
                val text = args.getOrNull(0).orEmpty()
                val n = args.getOrNull(1)?.toIntOrNull() ?: 0
                when {
                    n >= 0 -> text.take(n)
                    else -> text.dropLast((-n).coerceAtMost(text.length))
                }
            }
            "right" -> {
                val text = args.getOrNull(0).orEmpty()
                val n = args.getOrNull(1)?.toIntOrNull() ?: 0
                when {
                    n >= 0 -> text.takeLast(n)
                    else -> text.drop((-n).coerceAtMost(text.length))
                }
            }
            "mid" -> {
                val text = args.getOrNull(0).orEmpty()
                val sRaw = args.getOrNull(1)?.toIntOrNull() ?: 1
                val startIdx = if (sRaw > 0) (sRaw - 1) else (text.length + sRaw).coerceAtLeast(0)
                if (startIdx >= text.length) return ""
                val len = args.getOrNull(2)?.toIntOrNull()
                if (len == null) text.substring(startIdx) else text.substring(startIdx, (startIdx + len.coerceAtLeast(0)).coerceAtMost(text.length))
            }
            "len" -> args.getOrNull(0).orEmpty().length.toString()
            "upper" -> args.getOrNull(0).orEmpty().uppercase()
            "lower" -> args.getOrNull(0).orEmpty().lowercase()
            "strip" -> stripMircCodes(args.getOrNull(0).orEmpty())
            "replace" -> {
                var text = args.getOrNull(0).orEmpty()
                var k = 1
                while (k + 1 < args.size) {
                    val target = args[k]
                    val rep = args[k + 1]
                    if (target.isNotEmpty()) text = text.replace(target, rep, ignoreCase = true)
                    k += 2
                }
                text
            }
            "remove" -> {
                var text = args.getOrNull(0).orEmpty()
                for (k in 1 until args.size) {
                    val sub = args[k]
                    if (sub.isNotEmpty()) text = text.replace(sub, "", ignoreCase = true)
                }
                text
            }
            "gettok" -> {
                val text = args.getOrNull(0).orEmpty()
                val spec = args.getOrNull(1).orEmpty()
                val delim = (args.getOrNull(2)?.toIntOrNull() ?: 32).toChar()
                val tokens = text.split(delim).filter { it.isNotEmpty() }
                if (tokens.isEmpty()) return ""
                val dash = spec.indexOf('-')
                if (dash > 0) {
                    val s = spec.substring(0, dash).toIntOrNull()?.coerceAtLeast(1) ?: return ""
                    val eStr = spec.substring(dash + 1)
                    val e = if (eStr.isEmpty()) tokens.size else (eStr.toIntOrNull() ?: tokens.size)
                    if (s - 1 >= tokens.size || e < s) "" else tokens.subList(s - 1, e.coerceAtMost(tokens.size)).joinToString(delim.toString())
                } else {
                    val n = spec.toIntOrNull() ?: return ""
                    when {
                        n > 0 -> tokens.getOrNull(n - 1).orEmpty()
                        n < 0 -> tokens.getOrNull(tokens.size + n).orEmpty()
                        else -> tokens.size.toString()
                    }
                }
            }
            "numtok" -> {
                val text = args.getOrNull(0).orEmpty()
                val delim = (args.getOrNull(1)?.toIntOrNull() ?: 32).toChar()
                text.split(delim).count { it.isNotEmpty() }.toString()
            }
            "addtok" -> {
                val text = args.getOrNull(0).orEmpty()
                val tok = args.getOrNull(1).orEmpty()
                val delim = (args.getOrNull(2)?.toIntOrNull() ?: 32).toChar()
                val tokens = text.split(delim).filter { it.isNotEmpty() }.toMutableList()
                if (tok.isNotEmpty() && tokens.none { it.equals(tok, ignoreCase = true) }) {
                    tokens.add(tok)
                }
                tokens.joinToString(delim.toString())
            }
            "istok" -> {
                val text = args.getOrNull(0).orEmpty()
                val tok = args.getOrNull(1).orEmpty()
                val delim = (args.getOrNull(2)?.toIntOrNull() ?: 32).toChar()
                val found = text.split(delim).filter { it.isNotEmpty() }.any { it.equals(tok, ignoreCase = true) }
                if (found) "\$true" else "\$false"
            }
            "remtok" -> {
                val text = args.getOrNull(0).orEmpty()
                val tok = args.getOrNull(1).orEmpty()
                val delim = (args.getOrNull(2)?.toIntOrNull() ?: 32).toChar()
                text.split(delim).filter { it.isNotEmpty() && !it.equals(tok, ignoreCase = true) }.joinToString(delim.toString())
            }
            "deltok" -> {
                val text = args.getOrNull(0).orEmpty()
                val n = args.getOrNull(1)?.toIntOrNull() ?: return text
                val delim = (args.getOrNull(2)?.toIntOrNull() ?: 32).toChar()
                val tokens = text.split(delim).filter { it.isNotEmpty() }.toMutableList()
                val idx = if (n > 0) n - 1 else tokens.size + n
                if (idx in tokens.indices) tokens.removeAt(idx)
                tokens.joinToString(delim.toString())
            }
            "calc" -> evaluateCalc(args.getOrNull(0).orEmpty())
            "rand" -> {
                val v1 = args.getOrNull(0).orEmpty()
                val v2 = args.getOrNull(1).orEmpty()
                val i1 = v1.toLongOrNull()
                val i2 = v2.toLongOrNull()
                if (i1 != null && i2 != null) {
                    val lo = minOf(i1, i2)
                    val hi = maxOf(i1, i2)
                    when {
                        lo == hi -> lo.toString()
                        hi < Long.MAX_VALUE -> Random.nextLong(lo, hi + 1L).toString()
                        lo > Long.MIN_VALUE -> (Random.nextLong(lo - 1L, hi) + 1L).toString()
                        else -> Random.nextLong().toString()
                    }
                } else if (v1.length == 1 && v2.length == 1) {
                    val lo = minOf(v1[0].code, v2[0].code)
                    val hi = maxOf(v1[0].code, v2[0].code)
                    Random.nextInt(lo, hi + 1).toChar().toString()
                } else {
                    "0"
                }
            }
            "chr" -> (args.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 65535) ?: 0).toChar().toString()
            "asc" -> args.getOrNull(0)?.firstOrNull()?.code?.toString() ?: "0"
            "str" -> {
                val text = args.getOrNull(0).orEmpty()
                val n = (args.getOrNull(1)?.toIntOrNull() ?: 0).coerceAtLeast(0)
                if (text.isEmpty() || n == 0) {
                    ""
                } else {
                    val maxReps = MAX_STR_OUTPUT_LENGTH / text.length
                    val targetLen = if (n > maxReps) {
                        MAX_STR_OUTPUT_LENGTH
                    } else {
                        minOf(text.length * n, MAX_STR_OUTPUT_LENGTH)
                    }
                    buildString(targetLen) {
                        var remaining = targetLen
                        while (remaining >= text.length) {
                            append(text)
                            remaining -= text.length
                        }
                        if (remaining > 0) {
                            append(text, 0, remaining)
                        }
                    }
                }
            }
            "time" -> {
                val fmt = args.getOrNull(0).orEmpty()
                formatMircDateTime(fmt.ifBlank { "HH:nn:ss" }, Date())
            }
            "date" -> {
                val fmt = args.getOrNull(0).orEmpty()
                formatMircDateTime(fmt.ifBlank { "dd/mm/yyyy" }, Date())
            }
            "ctime" -> (System.currentTimeMillis() / 1000L).toString()
            "duration" -> formatDuration(args.getOrNull(0)?.toLongOrNull() ?: 0L)
            "isfile", "exists" -> {
                val f = resolveSandboxedFile(args.getOrNull(0).orEmpty())
                if (f != null && f.exists()) "\$true" else "\$false"
            }
            "read" -> readSandboxedLine(args)
            "readini" -> readSandboxedIni(args)
            else -> {
                invokeCustomIdentifier(state.ctx.scriptId, name, args) ?: ""
            }
        }
    }

    /**
     * Evaluates a full mSL conditional expression (`&&`, `||`, `!`, `( ... )`, binary operators, truthy values).
     */
    suspend fun evaluateCondition(rawExpr: String, state: EvalState): Boolean {
        val expr = rawExpr.trim()
        if (expr.isEmpty()) return false

        // 1. Top-level `||`
        val orParts = splitLogicalOperator(expr, "||")
        if (orParts.size > 1) {
            return orParts.any { evaluateCondition(it, state) }
        }

        // 2. Top-level `&&`
        val andParts = splitLogicalOperator(expr, "&&")
        if (andParts.size > 1) {
            return andParts.all { evaluateCondition(it, state) }
        }

        // 3. Outer parentheses `( ... )`
        if (expr.startsWith("(") && expr.endsWith(")") && isSingleBalancedGroup(expr)) {
            return evaluateCondition(expr.substring(1, expr.length - 1), state)
        }

        // 4. Unary negation `!expr` (not `!=`)
        if (expr.startsWith("!") && !expr.startsWith("!=")) {
            return !evaluateCondition(expr.substring(1).trim(), state)
        }

        // 5. Binary comparison operators
        val binary = findBinaryOperator(expr)
        if (binary != null) {
            val (lhsRaw, op, rhsRaw) = binary
            val lhs = evaluateText(lhsRaw.trim(), state)
            val rhs = evaluateText(rhsRaw.trim(), state)
            state.v1 = lhs
            state.v2 = rhs
            val negated = op.startsWith("!") && op != "!="
            val baseOp = if (negated) op.substring(1) else op
            val result = evaluateBinaryOp(lhs, baseOp, rhs, state)
            return if (negated) !result else result
        }

        // 6. Single truthy expression
        val evaluated = evaluateText(expr, state).trim()
        state.v1 = evaluated
        state.v2 = ""
        return isTruthy(evaluated)
    }

    private fun evaluateBinaryOp(lhs: String, op: String, rhs: String, state: EvalState): Boolean {
        return when (op.lowercase()) {
            "==" -> lhs.equals(rhs, ignoreCase = true)
            "===" -> lhs == rhs
            "!=" -> !lhs.equals(rhs, ignoreCase = true)
            "<" -> compareNumericOrLex(lhs, rhs) < 0
            ">" -> compareNumericOrLex(lhs, rhs) > 0
            "<=" -> compareNumericOrLex(lhs, rhs) <= 0
            ">=" -> compareNumericOrLex(lhs, rhs) >= 0
            "iswm" -> wildcardMatch(lhs, rhs, ignoreCase = true)
            "iswmcs" -> wildcardMatch(lhs, rhs, ignoreCase = false)
            "isin" -> rhs.contains(lhs, ignoreCase = true)
            "isincs" -> rhs.contains(lhs, ignoreCase = false)
            "istok" -> rhs.split(' ').any { it.equals(lhs, ignoreCase = true) }
            "isnum" -> {
                val n = lhs.toDoubleOrNull() ?: return false
                if (rhs.isBlank()) true else {
                    val dash = rhs.indexOf('-')
                    if (dash > 0) {
                        val lo = rhs.substring(0, dash).toDoubleOrNull() ?: return false
                        val hi = rhs.substring(dash + 1).toDoubleOrNull() ?: return false
                        n in lo..hi
                    } else {
                        true
                    }
                }
            }
            "isalpha", "isletter" -> lhs.isNotEmpty() && lhs.all { it.isLetter() }
            "isalnum" -> lhs.isNotEmpty() && lhs.all { it.isLetterOrDigit() }
            "isupper" -> lhs.isNotEmpty() && lhs.all { !it.isLetter() || it.isUpperCase() }
            "islower" -> lhs.isNotEmpty() && lhs.all { !it.isLetter() || it.isLowerCase() }
            "isop" -> checkChannelUserMode(state.ctx.serverId, rhs, lhs, setOf('o', 'a', 'q'))
            "ishalfop" -> checkChannelUserMode(state.ctx.serverId, rhs, lhs, setOf('h'))
            "isvoice" -> checkChannelUserMode(state.ctx.serverId, rhs, lhs, setOf('v'))
            "ison" -> {
                val srv = stateTracker.servers.value[state.ctx.serverId] ?: return false
                srv.channels[rhs.lowercase()]?.users?.containsKey(lhs.lowercase()) == true
            }
            "isreg" -> {
                val srv = stateTracker.servers.value[state.ctx.serverId] ?: return false
                val u = srv.channels[rhs.lowercase()]?.users?.get(lhs.lowercase()) ?: return false
                u.modes.isEmpty()
            }
            "ischan" -> lhs.startsWith("#") || lhs.startsWith("&")
            else -> false
        }
    }

    private fun checkChannelUserMode(serverId: Long, channel: String, nick: String, modes: Set<Char>): Boolean {
        val srv = stateTracker.servers.value[serverId] ?: return false
        val user = srv.channels[channel.lowercase()]?.users?.get(nick.lowercase()) ?: return false
        return user.modes.any { it in modes }
    }

    private fun isTruthy(value: String): Boolean {
        if (value.isEmpty()) return false
        if (value == "0") return false
        if (value.equals("\$false", ignoreCase = true)) return false
        if (value.equals("\$null", ignoreCase = true)) return false
        return true
    }

    private fun compareNumericOrLex(a: String, b: String): Int {
        val na = a.toDoubleOrNull()
        val nb = b.toDoubleOrNull()
        return if (na != null && nb != null) na.compareTo(nb) else a.compareTo(b, ignoreCase = true)
    }

    private fun findBinaryOperator(expr: String): Triple<String, String, String>? {
        val ops = listOf(
            "===", "==", "!=", "<=", ">=", "<", ">",
            "!iswmcs", "!iswm", "!isincs", "!isin", "!istok", "!isnum", "!isop", "!ishalfop", "!isvoice", "!ison", "!isreg",
            "iswmcs", "iswm", "isincs", "isin", "istok", "isnum", "isalpha", "isalnum", "isletter", "isupper", "islower",
            "isop", "ishalfop", "isvoice", "ison", "isreg", "ischan",
        )
        var depth = 0
        var i = 0
        while (i < expr.length) {
            when (expr[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
            }
            if (depth == 0) {
                for (op in ops) {
                    val isWordOp = op.last().isLetter()
                    if (expr.regionMatches(i, op, 0, op.length, ignoreCase = true)) {
                        val prevOk = i == 0 || expr[i - 1].isWhitespace() || (!isWordOp && expr[i - 1] != '=' && expr[i - 1] != '!')
                        val nextIdx = i + op.length
                        val nextOk = nextIdx == expr.length || expr[nextIdx].isWhitespace() || (!isWordOp && expr[nextIdx] != '=')
                        if (prevOk && nextOk && (i > 0 || !isWordOp)) {
                            val lhs = expr.substring(0, i)
                            val rhs = expr.substring(nextIdx)
                            return Triple(lhs, op, rhs)
                        }
                    }
                }
            }
            i++
        }
        return null
    }

    private fun splitLogicalOperator(expr: String, op: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var start = 0
        var i = 0
        while (i < expr.length) {
            when (expr[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
            }
            if (depth == 0 && i + op.length <= expr.length && expr.startsWith(op, i)) {
                parts.add(expr.substring(start, i).trim())
                i += op.length
                start = i
                continue
            }
            i++
        }
        parts.add(expr.substring(start).trim())
        return parts
    }

    private fun isSingleBalancedGroup(expr: String): Boolean {
        var depth = 0
        for (i in expr.indices) {
            when (expr[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0 && i < expr.lastIndex) return false
                }
            }
        }
        return depth == 0
    }

    private fun readBalancedParens(input: String, openIdx: Int): Pair<String, Int> {
        var depth = 0
        for (i in openIdx until input.length) {
            when (input[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) {
                        return input.substring(openIdx + 1, i) to (i + 1)
                    }
                }
            }
        }
        return input.substring(openIdx + 1) to input.length
    }

    private fun splitArgs(raw: String): List<String> {
        if (raw.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        var depth = 0
        var start = 0
        for (i in raw.indices) {
            when (raw[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
                ',' -> if (depth == 0) {
                    result.add(raw.substring(start, i))
                    start = i + 1
                }
            }
        }
        result.add(raw.substring(start))
        return result
    }

    private fun resolveSandboxedFile(rawPath: String): File? =
        resolveSandboxedFile(
            baseDir = resolveScriptDir(),
            rawPath = rawPath,
            allowBaseDir = true,
        )

    private fun readSandboxedLine(args: List<String>): String {
        val file = resolveSandboxedFile(args.getOrNull(0).orEmpty()) ?: return ""
        if (!file.exists() || !file.isFile) return ""
        val lines = runCatching { file.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
        if (lines.isEmpty()) return ""
        val arg1 = args.getOrNull(1).orEmpty()
        val arg2 = args.getOrNull(2).orEmpty()
        val lineNum = arg2.toIntOrNull() ?: arg1.toIntOrNull()
        return when {
            lineNum != null && lineNum in 1..lines.size -> lines[lineNum - 1]
            arg1.contains('s', ignoreCase = true) || arg1.contains('w', ignoreCase = true) -> {
                val pattern = arg2.ifBlank { "" }
                lines.firstOrNull { wildcardMatch(pattern, it, ignoreCase = true) }.orEmpty()
            }
            else -> lines.random()
        }
    }

    private fun readSandboxedIni(args: List<String>): String {
        val file = resolveSandboxedFile(args.getOrNull(0).orEmpty()) ?: return ""
        val section = args.getOrNull(1).orEmpty().trim()
        val item = args.getOrNull(2).orEmpty().trim()
        if (!file.exists() || !file.isFile || section.isEmpty() || item.isEmpty()) return ""
        var currentSection = ""
        for (line in runCatching { file.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())) {
            val t = line.trim()
            if (t.startsWith("[") && t.endsWith("]")) {
                currentSection = t.substring(1, t.length - 1).trim()
            } else if (currentSection.equals(section, ignoreCase = true)) {
                val eq = t.indexOf('=')
                if (eq > 0 && t.substring(0, eq).trim().equals(item, ignoreCase = true)) {
                    return t.substring(eq + 1)
                }
            }
        }
        return ""
    }

    companion object {
        internal fun resolveSandboxedFile(
            baseDir: File,
            rawPath: String,
            allowBaseDir: Boolean = false,
        ): File? {
            val cleaned = rawPath.trim().trim('"')
            if (cleaned.isEmpty() || cleaned.contains('\u0000')) return null
            return runCatching {
                val dir = baseDir.canonicalFile
                val dirPath = dir.toPath().normalize()
                val rawFile = File(cleaned)
                val candidate = if (rawFile.isAbsolute) {
                    rawFile.canonicalFile
                } else {
                    File(dir, cleaned).canonicalFile
                }
                val candidatePath = candidate.toPath().normalize()
                val dirPrefix = if (dir.path.endsWith(File.separator)) {
                    dir.path
                } else {
                    "${dir.path}${File.separator}"
                }
                val isBaseDir = candidatePath == dirPath
                val withinSandbox = candidatePath.startsWith(dirPath) &&
                    ((allowBaseDir && isBaseDir) || candidate.path.startsWith(dirPrefix))
                if (withinSandbox) candidate else null
            }.getOrNull()
        }

        fun wildcardMatch(pattern: String, text: String, ignoreCase: Boolean = true): Boolean {
            if (pattern == "*") return true
            var p = 0
            var t = 0
            var starIdx = -1
            var matchIdx = 0

            while (t < text.length) {
                if (p < pattern.length &&
                    (pattern[p] == '?' || pattern[p].equals(text[t], ignoreCase = ignoreCase))
                ) {
                    p++
                    t++
                } else if (p < pattern.length && pattern[p] == '*') {
                    starIdx = p
                    matchIdx = t
                    p++
                } else if (starIdx != -1) {
                    p = starIdx + 1
                    matchIdx++
                    t = matchIdx
                } else {
                    return false
                }
            }

            while (p < pattern.length && pattern[p] == '*') {
                p++
            }

            return p == pattern.length
        }

        fun regexMatch(pattern: String, text: String): Boolean {
            var body = pattern
            var ignoreCase = true
            if (body.startsWith("/")) {
                val lastSlash = body.lastIndexOf('/')
                if (lastSlash > 0) {
                    val flags = body.substring(lastSlash + 1)
                    body = body.substring(1, lastSlash)
                    ignoreCase = 'i' in flags || flags.isEmpty()
                }
            }
            val opts = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            return runCatching { Regex(body, opts).containsMatchIn(text) }.getOrDefault(false)
        }

        fun stripMircCodes(text: String): String {
            return text
                .replace(Regex("\u0003(\\d{1,2}(,\\d{1,2})?)?"), "")
                .replace(Regex("[\u0002\u000F\u0016\u001D\u001E\u001F]"), "")
        }

        fun formatDuration(totalSeconds: Long): String {
            var rem = totalSeconds.coerceAtLeast(0L)
            if (rem == 0L) return "0secs"
            val weeks = rem / 604_800L; rem %= 604_800L
            val days = rem / 86_400L; rem %= 86_400L
            val hours = rem / 3_600L; rem %= 3_600L
            val mins = rem / 60L; val secs = rem % 60L
            return buildList {
                if (weeks > 0) add("${weeks}wk" + if (weeks == 1L) "" else "s")
                if (days > 0) add("${days}day" + if (days == 1L) "" else "s")
                if (hours > 0) add("${hours}hr" + if (hours == 1L) "" else "s")
                if (mins > 0) add("${mins}min" + if (mins == 1L) "" else "s")
                if (secs > 0) add("${secs}sec" + if (secs == 1L) "" else "s")
            }.joinToString(" ")
        }

        private fun formatMircDateTime(mircPattern: String, date: Date): String {
            // Translate mIRC `nn` (minutes) -> Java `mm`, `mm` (month) -> `MM`
            val javaPattern = mircPattern
                .replace("mm", "MM")
                .replace("nn", "mm")
                .replace("tt", "a")
            return runCatching {
                SimpleDateFormat(javaPattern, Locale.US).format(date)
            }.getOrElse {
                SimpleDateFormat("HH:mm:ss", Locale.US).format(date)
            }
        }

        const val MAX_STR_OUTPUT_LENGTH: Int = 65_536

        /**
         * Safe pure-Kotlin recursive-descent arithmetic evaluator for `$calc(expr)`.
         */
        fun evaluateCalc(expr: String): String {
            val cleaned = expr.replace(Regex("\\s+"), "")
            if (cleaned.isEmpty()) return "0"
            return runCatching {
                val parser = CalcParser(cleaned)
                val value = parser.parseExpression()
                if (value.isNaN() || value.isInfinite()) {
                    "0"
                } else if (value == value.toLong().toDouble()) {
                    value.toLong().toString()
                } else {
                    value.toString()
                }
            }.getOrDefault("0")
        }
    }

    private class CalcParser(private val s: String) {
        private var pos = 0

        fun parseExpression(): Double {
            var left = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; left += parseTerm() }
                    '-' -> { pos++; left -= parseTerm() }
                    else -> break
                }
            }
            return left
        }

        private fun parseTerm(): Double {
            var left = parsePower()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> { pos++; left *= parsePower() }
                    '/' -> { pos++; val r = parsePower(); left = if (r == 0.0) 0.0 else left / r }
                    '%' -> { pos++; val r = parsePower(); left = if (r == 0.0) 0.0 else left % r }
                    else -> break
                }
            }
            return left
        }

        private fun parsePower(): Double {
            val base = parseUnary()
            return if (pos < s.length && s[pos] == '^') {
                pos++
                base.pow(parsePower())
            } else {
                base
            }
        }

        private fun parseUnary(): Double {
            if (pos < s.length && s[pos] == '+') { pos++; return parseUnary() }
            if (pos < s.length && s[pos] == '-') { pos++; return -parseUnary() }
            return parsePrimary()
        }

        private fun parsePrimary(): Double {
            if (pos < s.length && s[pos] == '(') {
                pos++
                val v = parseExpression()
                if (pos < s.length && s[pos] == ')') pos++
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            return if (pos > start) s.substring(start, pos).toDoubleOrNull() ?: 0.0 else 0.0
        }
    }
}
