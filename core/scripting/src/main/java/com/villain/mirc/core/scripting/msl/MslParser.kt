package com.villain.mirc.core.scripting.msl

/**
 * Pure-Kotlin parser for mIRC Scripting Language (`.mrc`, `.ini`, `.spo`) files.
 * Supports `;` line comments, `/* ... */` block comments, `#group on/off/end`,
 * `alias [-l]`, `on` / `ctcp` / `raw` remote events, `menu` popup definitions,
 * `{ ... }` brace blocks, `|` command separators, `if`/`elseif`/`else`, `while`, and `:label`/`goto`.
 */
object MslParser {

    private val WINDOWS_ONLY_CMD_REGEX = Regex(
        """^\.?/?(dll|comopen|comclose|comreg|dialog|did|dde|run)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val WINDOWS_ONLY_IDENT_REGEX = Regex(
        """\$(dll|dllcall|com|comval|did|dialog)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(
        id: String,
        fileName: String,
        sourceCode: String,
        enabled: Boolean = true,
    ): ParsedMslScript {
        val cleanedLines = preprocessLines(sourceCode)
        val aliases = mutableListOf<MslAliasDef>()
        val events = mutableListOf<MslEventDef>()
        val menus = mutableListOf<MslMenuItemDef>()
        val initialGroupStates = linkedMapOf<String, Boolean>()
        val warnings = mutableListOf<String>()

        var activeGroup: String? = null
        var inIniAliasSection = false
        var idx = 0

        while (idx < cleanedLines.size) {
            val (lineNum, raw) = cleanedLines[idx]
            val line = raw.trim()
            if (line.isEmpty()) {
                idx++
                continue
            }

            // INI section markers (e.g., [script], [aliases], [remote])
            if (line.startsWith("[") && line.endsWith("]")) {
                val sec = line.substring(1, line.length - 1).trim().lowercase()
                inIniAliasSection = sec == "aliases"
                idx++
                continue
            }

            // #group on / #group off / #group end
            if (line.startsWith("#")) {
                val groupTokens = line.split(Regex("\\s+"))
                val gName = groupTokens[0].lowercase()
                val gDirective = groupTokens.getOrNull(1)?.lowercase()
                when (gDirective) {
                    "on" -> {
                        activeGroup = gName
                        initialGroupStates[gName] = true
                        idx++
                        continue
                    }
                    "off" -> {
                        activeGroup = gName
                        initialGroupStates[gName] = false
                        idx++
                        continue
                    }
                    "end" -> {
                        activeGroup = null
                        idx++
                        continue
                    }
                }
            }

            // [aliases] shorthand: /myalias command... or myalias command...
            if (inIniAliasSection && !line.startsWith("alias ", ignoreCase = true) && !line.startsWith("on ", ignoreCase = true)) {
                val normalized = line.removePrefix("/")
                val space = normalized.indexOf(' ')
                if (space > 0) {
                    val name = normalized.substring(0, space).trim().lowercase()
                    val bodyText = normalized.substring(space + 1).trim()
                    val (blockLines, nextIdx) = collectBlockOrSingle(cleanedLines, idx, bodyText)
                    val stmts = parseStatements(blockLines, warnings)
                    aliases.add(MslAliasDef(name = name, isLocal = false, body = stmts, groupName = activeGroup))
                    idx = nextIdx
                    continue
                }
            }

            // alias [-l] <name> { ... } or alias [-l] <name> <command>
            if (line.startsWith("alias ", ignoreCase = true) || line.startsWith("alias\t", ignoreCase = true)) {
                val afterAlias = line.substring(5).trim()
                val isLocal = afterAlias.startsWith("-l ", ignoreCase = true) || afterAlias.startsWith("-l\t", ignoreCase = true)
                val rest = if (isLocal) afterAlias.substring(2).trim() else afterAlias
                val nameEnd = rest.indexOfFirst { it.isWhitespace() || it == '{' }
                if (nameEnd > 0) {
                    val aliasName = rest.substring(0, nameEnd).removePrefix("/").trim().lowercase()
                    val bodyStart = rest.substring(nameEnd).trim()
                    val (blockLines, nextIdx) = collectBlockOrSingle(cleanedLines, idx, bodyStart)
                    val stmts = parseStatements(blockLines, warnings)
                    aliases.add(
                        MslAliasDef(
                            name = aliasName,
                            isLocal = isLocal,
                            body = stmts,
                            groupName = activeGroup,
                        )
                    )
                    idx = nextIdx
                    continue
                }
            }

            // menu nicklist,channel,query { ... }
            if (line.startsWith("menu ", ignoreCase = true) || line.startsWith("menu\t", ignoreCase = true)) {
                val afterMenu = line.substring(4).trim()
                val braceIdx = afterMenu.indexOf('{')
                val scopeSpec = if (braceIdx >= 0) afterMenu.substring(0, braceIdx).trim() else afterMenu.trim()
                val bodyStart = if (braceIdx >= 0) afterMenu.substring(braceIdx).trim() else ""
                val (blockLines, nextIdx) = collectBlockOrSingle(cleanedLines, idx, bodyStart)
                val scopes = parseMenuScopes(scopeSpec)
                if (scopes.isNotEmpty()) {
                    parseMenuBlock(
                        scriptId = id,
                        scriptName = fileName,
                        scopes = scopes,
                        lines = blockLines,
                        groupName = activeGroup,
                        outMenus = menus,
                        warnings = warnings,
                    )
                }
                idx = nextIdx
                continue
            }

            // Remote event: on <level>:<EVENT>:... / ctcp <level>:<match>:<target>:... / raw <num>:<match>:...
            val lower = line.lowercase()
            if (lower.startsWith("on ") || lower.startsWith("on\t") ||
                lower.startsWith("ctcp ") || lower.startsWith("ctcp\t") ||
                lower.startsWith("raw ") || lower.startsWith("raw\t")
            ) {
                val parsed = parseEventDeclaration(cleanedLines, idx, activeGroup, warnings)
                if (parsed != null) {
                    events.add(parsed.first)
                    idx = parsed.second
                    continue
                }
            }

            // Check for stray Windows-only top-level declarations (e.g. `dialog mydlg { ... }`)
            if (lower.startsWith("dialog ") || lower.startsWith("dialog\t")) {
                warnings.add("Line $lineNum: Windows-only `dialog` definition skipped.")
                val braceIdx = line.indexOf('{')
                val bodyStart = if (braceIdx >= 0) line.substring(braceIdx) else ""
                val (_, nextIdx) = collectBlockOrSingle(cleanedLines, idx, bodyStart)
                idx = nextIdx
                continue
            }

            idx++
        }

        return ParsedMslScript(
            id = id,
            fileName = fileName,
            sourceCode = sourceCode,
            enabled = enabled,
            aliases = aliases,
            events = events,
            menus = menus,
            initialGroupStates = initialGroupStates,
            parseWarnings = warnings,
        )
    }

    /**
     * Parses a standalone snippet of mSL commands (used for `.timer` and dynamic evaluations).
     */
    fun parseInlineCommands(commandText: String, warnings: MutableList<String> = mutableListOf()): List<MslStatement> {
        val rawLines = commandText.lines().mapIndexed { i, l -> (i + 1) to l }
        return parseStatements(rawLines, warnings)
    }

    private fun preprocessLines(source: String): List<Pair<Int, String>> {
        // 1. Strip legacy INI `n0=` line prefixes first so block comments inside INI scripts strip cleanly
        val normalized = source.replace("\r\n", "\n").replace('\r', '\n')
        val initialLines = normalized.split('\n')
        val hasIniNumberedLines = initialLines.any {
            it.trim().equals("[script]", ignoreCase = true) || it.trim().equals("[aliases]", ignoreCase = true)
        }
        val unwrapped = if (hasIniNumberedLines) {
            initialLines.joinToString("\n") { line ->
                val match = Regex("""^n\d+=(.*)$""").matchEntire(line)
                if (match != null) match.groupValues[1] else line
            }
        } else {
            normalized
        }

        // 2. Strip /* ... */ block comments while preserving line numbers
        val noBlock = StringBuilder(unwrapped.length)
        var i = 0
        var inBlock = false
        while (i < unwrapped.length) {
            if (!inBlock && i + 1 < unwrapped.length && unwrapped[i] == '/' && unwrapped[i + 1] == '*') {
                inBlock = true
                i += 2
            } else if (inBlock && i + 1 < unwrapped.length && unwrapped[i] == '*' && unwrapped[i + 1] == '/') {
                inBlock = false
                i += 2
            } else if (inBlock) {
                if (unwrapped[i] == '\n') noBlock.append('\n')
                i++
            } else {
                noBlock.append(unwrapped[i])
                i++
            }
        }

        // 3. Drop `;` whole-line comments while preserving 1-based line numbers
        val lines = noBlock.toString().split('\n')
        val result = mutableListOf<Pair<Int, String>>()
        for ((index, line) in lines.withIndex()) {
            if (line.trim().startsWith(";")) continue
            result.add((index + 1) to line)
        }
        return result
    }

    private fun parseEventDeclaration(
        lines: List<Pair<Int, String>>,
        startIdx: Int,
        activeGroup: String?,
        warnings: MutableList<String>,
    ): Pair<MslEventDef, Int>? {
        val (lineNum, raw) = lines[startIdx]
        val line = raw.trim()
        val firstSpace = line.indexOfFirst { it.isWhitespace() }
        if (firstSpace < 0) return null
        val keyword = line.substring(0, firstSpace).lowercase()
        val rest = line.substring(firstSpace + 1).trim()

        return when (keyword) {
            "raw" -> {
                // raw <numeric>:<match>:<body>
                val parts = splitHeaderParts(rest, expectedHeaderSegments = 2) ?: return null
                val rawNum = parts[0].trim()
                val matchPat = parts[1].trim().ifEmpty { "*" }
                val bodyStart = parts[2].trim()
                val (blockLines, nextIdx) = collectBlockOrSingle(lines, startIdx, bodyStart)
                val stmts = parseStatements(blockLines, warnings)
                MslEventDef(
                    type = MslEventType.RAW,
                    rawNumeric = rawNum,
                    matchPattern = matchPat,
                    body = stmts,
                    groupName = activeGroup,
                ) to nextIdx
            }
            "ctcp" -> {
                // ctcp <level>:<match>:<target>:<body>
                val parts = splitHeaderParts(rest, expectedHeaderSegments = 3) ?: return null
                val (level, isRegex, isHaltable) = parseLevelPrefix(parts[0].trim())
                val matchPat = parts[1].trim().ifEmpty { "*" }
                val targetPat = parts[2].trim().ifEmpty { "*" }
                val bodyStart = parts[3].trim()
                val (blockLines, nextIdx) = collectBlockOrSingle(lines, startIdx, bodyStart)
                val stmts = parseStatements(blockLines, warnings)
                MslEventDef(
                    type = MslEventType.CTCP,
                    level = level,
                    matchPattern = matchPat,
                    isRegex = isRegex,
                    isHaltable = isHaltable,
                    targetPattern = targetPat,
                    body = stmts,
                    groupName = activeGroup,
                ) to nextIdx
            }
            "on" -> {
                val firstColon = rest.indexOf(':')
                if (firstColon < 0) return null
                val secondColon = rest.indexOf(':', firstColon + 1)
                if (secondColon < 0) return null
                val rawLevel = rest.substring(0, firstColon).trim()
                val rawEventName = rest.substring(firstColon + 1, secondColon).trim().uppercase()
                val eventType = runCatching { MslEventType.valueOf(rawEventName) }.getOrNull()
                if (eventType == null) {
                    warnings.add("Line $lineNum: Unsupported event type `on $rawLevel:$rawEventName` skipped.")
                    val braceIdx = rest.indexOf('{', secondColon)
                    val bodyStart = if (braceIdx >= 0) rest.substring(braceIdx) else ""
                    val (_, nextIdx) = collectBlockOrSingle(lines, startIdx, bodyStart)
                    return MslEventDef(type = MslEventType.TEXT, matchPattern = "\u0000__UNSUPPORTED__", body = emptyList()) to nextIdx
                }
                val (level, isRegexFromPrefix, isHaltable) = parseLevelPrefix(rawLevel)
                val afterEvent = rest.substring(secondColon + 1)

                val (matchPat, isRegex, targetPat, bodyStart) = when (eventType) {
                    MslEventType.LOAD,
                    MslEventType.UNLOAD,
                    MslEventType.START,
                    MslEventType.CONNECT,
                    MslEventType.DISCONNECT,
                    MslEventType.QUIT,
                    MslEventType.NICK -> {
                        EventHeaderArgs("*", isRegexFromPrefix, "*", afterEvent.trim())
                    }
                    MslEventType.JOIN,
                    MslEventType.PART,
                    MslEventType.KICK,
                    MslEventType.BAN,
                    MslEventType.UNBAN,
                    MslEventType.MODE,
                    MslEventType.INPUT -> {
                        val segs = splitHeaderParts(afterEvent, expectedHeaderSegments = 1) ?: return null
                        EventHeaderArgs("*", isRegexFromPrefix, segs[0].trim().ifEmpty { "*" }, segs[1].trim())
                    }
                    MslEventType.TEXT,
                    MslEventType.NOTICE,
                    MslEventType.ACTION,
                    MslEventType.CTCP -> {
                        val segs = splitHeaderParts(afterEvent, expectedHeaderSegments = 2) ?: return null
                        var m = segs[0].trim().ifEmpty { "*" }
                        var regexFlag = isRegexFromPrefix
                        // Support regex `/pattern/flags` or `S` prefix syntax
                        if (regexFlag && m.startsWith("/") && m.lastIndexOf('/') > 0) {
                            // Keep regex intact for evaluator
                        } else if (m.startsWith("S/") && m.lastIndexOf('/') > 1) {
                            regexFlag = true
                            m = m.substring(1)
                        }
                        EventHeaderArgs(m, regexFlag, segs[1].trim().ifEmpty { "*" }, segs[2].trim())
                    }
                    MslEventType.RAW -> {
                        EventHeaderArgs("*", false, "*", afterEvent.trim())
                    }
                }

                val (blockLines, nextIdx) = collectBlockOrSingle(lines, startIdx, bodyStart)
                val stmts = parseStatements(blockLines, warnings)
                MslEventDef(
                    type = eventType,
                    level = level,
                    matchPattern = matchPat,
                    isRegex = isRegex,
                    isHaltable = isHaltable,
                    targetPattern = targetPat,
                    body = stmts,
                    groupName = activeGroup,
                ) to nextIdx
            }
            else -> null
        }
    }

    private data class EventHeaderArgs(
        val matchPat: String,
        val isRegex: Boolean,
        val targetPat: String,
        val bodyStart: String,
    )

    private fun parseLevelPrefix(rawLevel: String): Triple<String, Boolean, Boolean> {
        var s = rawLevel.trim()
        var isRegex = false
        var isHaltable = false
        var changed = true
        while (changed && s.isNotEmpty()) {
            changed = false
            when {
                s.startsWith("$") -> {
                    isRegex = true
                    s = s.substring(1)
                    changed = true
                }
                s.startsWith("S") && s.length > 1 && (s[1] == '*' || s[1].isDigit() || s[1] == '^' || s[1] == '$') -> {
                    isRegex = true
                    s = s.substring(1)
                    changed = true
                }
                s.startsWith("^") -> {
                    isHaltable = true
                    s = s.substring(1)
                    changed = true
                }
                s.startsWith("+") || s.startsWith("!") || s.startsWith("@") -> {
                    s = s.substring(1)
                    changed = true
                }
            }
        }
        return Triple(s.ifBlank { "*" }, isRegex, isHaltable)
    }

    /**
     * Splits a colon-delimited mSL event header into `expectedHeaderSegments` segments plus trailing body.
     * Respects `/regex/` delimiters so colons inside regex patterns don't prematurely terminate segments.
     */
    private fun splitHeaderParts(input: String, expectedHeaderSegments: Int): List<String>? {
        val parts = mutableListOf<String>()
        var start = 0
        var i = 0
        var inRegexSlash = false
        while (i < input.length && parts.size < expectedHeaderSegments) {
            val c = input[i]
            if (c == '/' && (i == start || (i == start + 1 && input[start] == 'S'))) {
                inRegexSlash = true
            } else if (c == '/' && inRegexSlash && (i == 0 || input[i - 1] != '\\')) {
                inRegexSlash = false
            } else if (c == ':' && !inRegexSlash) {
                parts.add(input.substring(start, i))
                start = i + 1
            }
            i++
        }
        if (parts.size < expectedHeaderSegments) return null
        parts.add(input.substring(start))
        return parts
    }

    /**
     * Collects either a `{ ... }` brace block (single-line or multi-line, tracking nested braces)
     * or a single inline command line. Returns `(innerLines, nextLineIndex)`.
     */
    private fun collectBlockOrSingle(
        lines: List<Pair<Int, String>>,
        startIdx: Int,
        initialRemainder: String,
    ): Pair<List<Pair<Int, String>>, Int> {
        val rem = initialRemainder.trim()
        val lineNum = lines[startIdx].first

        // Case 1: Inline command without opening brace
        if (rem.isNotEmpty() && !rem.startsWith("{")) {
            return listOf(lineNum to rem) to (startIdx + 1)
        }

        // Case 2: Opening brace on next line
        var curIdx = startIdx
        var firstContent = rem
        if (firstContent.isEmpty()) {
            var next = startIdx + 1
            while (next < lines.size && lines[next].second.trim().isEmpty()) next++
            if (next >= lines.size || !lines[next].second.trim().startsWith("{")) {
                return emptyList<Pair<Int, String>>() to (startIdx + 1)
            }
            curIdx = next
            firstContent = lines[next].second.trim()
        }

        // Now `firstContent` starts with '{'
        var depth = 0
        val collected = mutableListOf<Pair<Int, String>>()
        var lineCursor = curIdx
        var currentText = firstContent
        var currentNum = lines[curIdx].first
        var firstLine = true

        while (true) {
            val sb = StringBuilder()
            var j = 0
            while (j < currentText.length) {
                val ch = currentText[j]
                if (ch == '{') {
                    depth++
                    if (depth > 1) sb.append(ch)
                } else if (ch == '}') {
                    depth--
                    if (depth == 0) {
                        val content = sb.toString().trim()
                        if (content.isNotEmpty()) collected.add(currentNum to content)
                        return collected to (lineCursor + 1)
                    } else if (depth > 0) {
                        sb.append(ch)
                    }
                } else {
                    if (depth >= 1 || !firstLine) sb.append(ch)
                }
                j++
            }
            val content = sb.toString().trim()
            if (content.isNotEmpty()) collected.add(currentNum to content)
            firstLine = false
            lineCursor++
            if (lineCursor >= lines.size) {
                return collected to lineCursor
            }
            currentNum = lines[lineCursor].first
            currentText = lines[lineCursor].second
        }
    }

    private fun parseMenuScopes(spec: String): Set<MslMenuScope> {
        val raw = spec.lowercase().trim()
        if (raw == "*") return MslMenuScope.entries.toSet()
        val result = linkedSetOf<MslMenuScope>()
        for (token in raw.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }) {
            when (token) {
                "nicklist" -> result.add(MslMenuScope.NICKLIST)
                "channel" -> result.add(MslMenuScope.CHANNEL)
                "query" -> result.add(MslMenuScope.QUERY)
                "status" -> result.add(MslMenuScope.STATUS)
            }
        }
        return result
    }

    private fun parseMenuBlock(
        scriptId: String,
        scriptName: String,
        scopes: Set<MslMenuScope>,
        lines: List<Pair<Int, String>>,
        groupName: String?,
        outMenus: MutableList<MslMenuItemDef>,
        warnings: MutableList<String>,
    ) {
        val prefixStack = mutableListOf<String>()
        var idx = 0
        while (idx < lines.size) {
            val (lineNum, raw) = lines[idx]
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed == "-") {
                idx++
                continue
            }
            var dotDepth = 0
            while (dotDepth < trimmed.length && trimmed[dotDepth] == '.') dotDepth++
            val clean = trimmed.substring(dotDepth).trim()
            if (clean == "-" || clean.isEmpty()) {
                idx++
                continue
            }

            while (prefixStack.size > dotDepth) {
                prefixStack.removeAt(prefixStack.lastIndex)
            }

            val colonIdx = clean.indexOf(':')
            if (colonIdx < 0) {
                // Submenu folder header
                prefixStack.add(clean)
                idx++
                continue
            }

            val labelPart = clean.substring(0, colonIdx).trim()
            val bodyStart = clean.substring(colonIdx + 1).trim()
            val fullLabel = (prefixStack + labelPart).joinToString(" › ")
            val (blockLines, nextIdx) = collectBlockOrSingle(lines, idx, bodyStart)
            val stmts = parseStatements(blockLines, warnings)
            if (stmts.isNotEmpty()) {
                outMenus.add(
                    MslMenuItemDef(
                        id = "${scriptId}_${outMenus.size}_$lineNum",
                        scriptId = scriptId,
                        scriptName = scriptName,
                        scopes = scopes,
                        label = fullLabel,
                        statements = stmts,
                        groupName = groupName,
                    )
                )
            }
            idx = nextIdx
        }
    }

    internal fun parseStatements(
        lines: List<Pair<Int, String>>,
        warnings: MutableList<String>,
    ): List<MslStatement> {
        val out = mutableListOf<MslStatement>()
        var idx = 0
        while (idx < lines.size) {
            val (lineNum, raw) = lines[idx]
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith(";")) {
                idx++
                continue
            }

            // Label `:myLabel`
            if (trimmed.startsWith(":") && !trimmed.contains(' ') && trimmed.length > 1) {
                out.add(MslStatement.Label(trimmed.substring(1).lowercase(), lineNum))
                idx++
                continue
            }

            // `if (...)`
            if (startsWithKeyword(trimmed, "if")) {
                val (ifChain, nextIdx) = parseIfChain(lines, idx, warnings)
                out.add(ifChain)
                idx = nextIdx
                continue
            }

            // `while (...)`
            if (startsWithKeyword(trimmed, "while")) {
                val (whileStmt, nextIdx) = parseWhileLoop(lines, idx, warnings)
                out.add(whileStmt)
                idx = nextIdx
                continue
            }

            // Split by top-level `|` command separators (outside `{}` and `()`)
            val segments = splitByPipe(trimmed)
            for (seg in segments) {
                val cmd = seg.trim()
                if (cmd.isEmpty()) continue
                if (cmd.startsWith(":") && !cmd.contains(' ') && cmd.length > 1) {
                    out.add(MslStatement.Label(cmd.substring(1).lowercase(), lineNum))
                } else if (startsWithKeyword(cmd, "goto")) {
                    val target = cmd.substring(4).trim().removePrefix(":").lowercase()
                    if (target.isNotEmpty()) out.add(MslStatement.Goto(target, lineNum))
                } else if (startsWithKeyword(cmd, "if")) {
                    val (chain, _) = parseIfChain(listOf(lineNum to cmd), 0, warnings)
                    out.add(chain)
                } else if (startsWithKeyword(cmd, "while")) {
                    val (loop, _) = parseWhileLoop(listOf(lineNum to cmd), 0, warnings)
                    out.add(loop)
                } else {
                    if (WINDOWS_ONLY_CMD_REGEX.containsMatchIn(cmd) || WINDOWS_ONLY_IDENT_REGEX.containsMatchIn(cmd)) {
                        warnings.add("Line $lineNum: Windows-only mIRC call detected (`$cmd`) — will be skipped safely at runtime.")
                    }
                    out.add(MslStatement.Command(cmd, lineNum))
                }
            }
            idx++
        }
        return out
    }

    private fun parseIfChain(
        lines: List<Pair<Int, String>>,
        startIdx: Int,
        warnings: MutableList<String>,
    ): Pair<MslStatement.IfChain, Int> {
        val branches = mutableListOf<MslStatement.IfBranch>()
        var elseBody: List<MslStatement> = emptyList()
        val startLineNum = lines[startIdx].first

        var curIdx = startIdx
        val currentLine = lines[curIdx].second.trim()

        // Parse initial `if (...)`
        val (cond, afterCond) = extractParenthesizedCondition(currentLine.substring(2).trim())
        val (bodyLines, afterIfIdx, trailingAfterBrace) = collectInlineOrBraceBody(lines, curIdx, afterCond)
        branches.add(MslStatement.IfBranch(cond, parseStatements(bodyLines, warnings)))
        curIdx = afterIfIdx
        var pendingRemainder = trailingAfterBrace

        // Parse chained `elseif (...)` and `else`
        while (true) {
            val nextText = if (pendingRemainder.isNotEmpty()) {
                val t = pendingRemainder
                pendingRemainder = ""
                t
            } else {
                var peek = curIdx
                while (peek < lines.size && lines[peek].second.trim().isEmpty()) peek++
                if (peek >= lines.size) break
                val candidate = lines[peek].second.trim()
                if (startsWithKeyword(candidate, "elseif") || startsWithKeyword(candidate, "else")) {
                    curIdx = peek
                    candidate
                } else {
                    break
                }
            }

            if (startsWithKeyword(nextText, "elseif")) {
                val (eCond, eAfter) = extractParenthesizedCondition(nextText.substring(6).trim())
                val (eBody, eNextIdx, eTrail) = collectInlineOrBraceBody(lines, curIdx, eAfter)
                branches.add(MslStatement.IfBranch(eCond, parseStatements(eBody, warnings)))
                curIdx = eNextIdx
                pendingRemainder = eTrail
            } else if (startsWithKeyword(nextText, "else")) {
                val eAfter = nextText.substring(4).trim()
                val (eBody, eNextIdx, _) = collectInlineOrBraceBody(lines, curIdx, eAfter)
                elseBody = parseStatements(eBody, warnings)
                curIdx = eNextIdx
                break
            } else {
                break
            }
        }

        return MslStatement.IfChain(branches, elseBody, startLineNum) to curIdx
    }

    private fun parseWhileLoop(
        lines: List<Pair<Int, String>>,
        startIdx: Int,
        warnings: MutableList<String>,
    ): Pair<MslStatement.WhileLoop, Int> {
        val lineNum = lines[startIdx].first
        val line = lines[startIdx].second.trim()
        val (cond, afterCond) = extractParenthesizedCondition(line.substring(5).trim())
        val (bodyLines, nextIdx, _) = collectInlineOrBraceBody(lines, startIdx, afterCond)
        return MslStatement.WhileLoop(cond, parseStatements(bodyLines, warnings), lineNum) to nextIdx
    }

    /**
     * Collects the body of an `if`/`elseif`/`else`/`while` clause.
     * Supports `{ ... } else { ... }` on the same line, multi-line `{ ... }`, or inline single statement.
     */
    private fun collectInlineOrBraceBody(
        lines: List<Pair<Int, String>>,
        curIdx: Int,
        afterHeader: String,
    ): Triple<List<Pair<Int, String>>, Int, String> {
        val trimmed = afterHeader.trim()
        val lineNum = lines[curIdx].first

        // Case 1: Inline `{ ... }` possibly followed by `else` on the same line
        if (trimmed.startsWith("{")) {
            var depth = 0
            val sb = StringBuilder()
            var j = 0
            while (j < trimmed.length) {
                val ch = trimmed[j]
                if (ch == '{') {
                    depth++
                    if (depth > 1) sb.append(ch)
                } else if (ch == '}') {
                    depth--
                    if (depth == 0) {
                        val inner = sb.toString().trim()
                        val trailing = trimmed.substring(j + 1).trim()
                        val innerList = if (inner.isNotEmpty()) listOf(lineNum to inner) else emptyList()
                        return Triple(innerList, curIdx + 1, trailing)
                    } else if (depth > 0) {
                        sb.append(ch)
                    }
                } else {
                    sb.append(ch)
                }
                j++
            }
            // Multi-line brace block starting on this line
            val collected = mutableListOf<Pair<Int, String>>()
            val firstInner = sb.toString().trim()
            if (firstInner.isNotEmpty()) collected.add(lineNum to firstInner)
            var cursor = curIdx + 1
            while (cursor < lines.size) {
                val (cNum, cText) = lines[cursor]
                val lineBuf = StringBuilder()
                var k = 0
                while (k < cText.length) {
                    val ch = cText[k]
                    if (ch == '{') {
                        depth++
                        lineBuf.append(ch)
                    } else if (ch == '}') {
                        depth--
                        if (depth == 0) {
                            val part = lineBuf.toString().trim()
                            if (part.isNotEmpty()) collected.add(cNum to part)
                            val trailing = cText.substring(k + 1).trim()
                            return Triple(collected, cursor + 1, trailing)
                        }
                        lineBuf.append(ch)
                    } else {
                        lineBuf.append(ch)
                    }
                    k++
                }
                val part = lineBuf.toString().trim()
                if (part.isNotEmpty()) collected.add(cNum to part)
                cursor++
            }
            return Triple(collected, cursor, "")
        }

        // Case 2: Single inline statement (no `{`), e.g. `if (%x == 1) echo -a hi | echo -a done`
        if (trimmed.isNotEmpty()) {
            return Triple(listOf(lineNum to trimmed), curIdx + 1, "")
        }

        // Case 3: Body starts on next line (either `{ ... }` or single line)
        var next = curIdx + 1
        while (next < lines.size && lines[next].second.trim().isEmpty()) next++
        if (next >= lines.size) return Triple(emptyList(), curIdx + 1, "")
        val nextTrim = lines[next].second.trim()
        return if (nextTrim.startsWith("{")) {
            collectInlineOrBraceBody(lines, next, nextTrim)
        } else {
            Triple(listOf(lines[next].first to nextTrim), next + 1, "")
        }
    }

    private fun extractParenthesizedCondition(input: String): Pair<String, String> {
        val trimmed = input.trim()
        if (!trimmed.startsWith("(")) {
            // Bare condition up to `{`
            val brace = trimmed.indexOf('{')
            return if (brace >= 0) {
                trimmed.substring(0, brace).trim() to trimmed.substring(brace).trim()
            } else {
                trimmed to ""
            }
        }
        var depth = 0
        for (i in trimmed.indices) {
            when (trimmed[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) {
                        val cond = trimmed.substring(1, i).trim()
                        val rest = trimmed.substring(i + 1).trim()
                        return cond to rest
                    }
                }
            }
        }
        return trimmed.removePrefix("(").trim() to ""
    }

    private fun startsWithKeyword(line: String, keyword: String): Boolean {
        if (!line.startsWith(keyword, ignoreCase = true)) return false
        if (line.length == keyword.length) return true
        val next = line[keyword.length]
        return next.isWhitespace() || next == '(' || next == '{'
    }

    internal fun splitByPipe(line: String): List<String> {
        val parts = mutableListOf<String>()
        var parenDepth = 0
        var braceDepth = 0
        var start = 0
        var i = 0
        while (i < line.length) {
            when (line[i]) {
                '(' -> parenDepth++
                ')' -> if (parenDepth > 0) parenDepth--
                '{' -> braceDepth++
                '}' -> if (braceDepth > 0) braceDepth--
                '|' -> {
                    // Do not split on logical OR `||` inside conditions
                    val isDoublePipe = (i + 1 < line.length && line[i + 1] == '|') || (i > 0 && line[i - 1] == '|')
                    if (parenDepth == 0 && braceDepth == 0 && !isDoublePipe) {
                        parts.add(line.substring(start, i))
                        start = i + 1
                    }
                }
            }
            i++
        }
        parts.add(line.substring(start))
        return parts
    }
}
