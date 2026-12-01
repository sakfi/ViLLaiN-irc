package com.villain.mirc.core.scripting.msl

import java.io.File

sealed interface MslStatement {
    data class Command(val rawLine: String, val lineNumber: Int = 0) : MslStatement

    data class IfBranch(val condition: String, val body: List<MslStatement>)

    data class IfChain(
        val branches: List<IfBranch>,
        val elseBody: List<MslStatement> = emptyList(),
        val lineNumber: Int = 0,
    ) : MslStatement

    data class WhileLoop(
        val condition: String,
        val body: List<MslStatement>,
        val lineNumber: Int = 0,
    ) : MslStatement

    data class Label(val name: String, val lineNumber: Int = 0) : MslStatement

    data class Goto(val targetLabel: String, val lineNumber: Int = 0) : MslStatement
}

enum class MslEventType {
    LOAD,
    UNLOAD,
    START,
    CONNECT,
    DISCONNECT,
    TEXT,
    INPUT,
    JOIN,
    PART,
    QUIT,
    KICK,
    BAN,
    UNBAN,
    MODE,
    NICK,
    NOTICE,
    ACTION,
    CTCP,
    RAW,
}

enum class MslMenuScope {
    NICKLIST,
    CHANNEL,
    QUERY,
    STATUS,
}

data class MslAliasDef(
    val name: String,
    val isLocal: Boolean,
    val body: List<MslStatement>,
    val groupName: String? = null,
)

data class MslEventDef(
    val type: MslEventType,
    val level: String = "*",
    val matchPattern: String = "*",
    val isRegex: Boolean = false,
    val isHaltable: Boolean = false,
    val targetPattern: String = "*",
    val rawNumeric: String = "*",
    val body: List<MslStatement>,
    val groupName: String? = null,
)

data class MslMenuItemDef(
    val id: String,
    val scriptId: String,
    val scriptName: String,
    val scopes: Set<MslMenuScope>,
    val label: String,
    val statements: List<MslStatement>,
    val groupName: String? = null,
)

data class ParsedMslScript(
    val id: String,
    val fileName: String,
    val sourceCode: String,
    val enabled: Boolean = true,
    val aliases: List<MslAliasDef> = emptyList(),
    val events: List<MslEventDef> = emptyList(),
    val menus: List<MslMenuItemDef> = emptyList(),
    val initialGroupStates: Map<String, Boolean> = emptyMap(),
    val parseWarnings: List<String> = emptyList(),
)

data class LoadedMslScriptSummary(
    val id: String,
    val fileName: String,
    val sourceCode: String,
    val enabled: Boolean,
    val aliasCount: Int,
    val eventCount: Int,
    val menuCount: Int,
    val warningCount: Int,
    val warnings: List<String>,
    val publicAliasNames: List<String>,
)

enum class MslLogLevel {
    INFO,
    ECHO,
    WARN,
    ERROR,
}

data class MslConsoleLogEntry(
    val id: Long,
    val timestampMillis: Long,
    val scriptName: String,
    val level: MslLogLevel,
    val message: String,
)

data class MslServerInfo(
    val host: String = "",
    val port: Int = 6667,
    val network: String = "",
    val nick: String = "",
    val altNick: String = "",
)

data class MslExecutionContext(
    val serverId: Long = 1L,
    val scriptId: String = "",
    val scriptFileName: String = "",
    val nick: String = "",
    val pnick: String = "",
    val address: String = "",
    val fullAddress: String = "",
    val site: String = "",
    val chan: String = "",
    val active: String = "",
    val targetNick: String = "",
    val rawArgs: String = "",
    val argTokens: List<String> = emptyList(),
    val rawNumeric: String = "",
    val banMask: String = "",
    val newNick: String = "",
)

data class MslExecutionResult(
    val handled: Boolean = false,
    val halted: Boolean = false,
    val haltedDefault: Boolean = false,
    val returnValue: String? = null,
    val rawIrcCommands: List<String> = emptyList(),
    val echoes: List<Pair<String, String>> = emptyList(),
)

interface MslVariableStore {
    fun loadAll(): Map<String, String>
    fun saveAll(vars: Map<String, String>)
}

class InMemoryMslVariableStore(
    initial: Map<String, String> = emptyMap(),
) : MslVariableStore {
    @Volatile
    private var snapshot: Map<String, String> = initial.toMap()

    override fun loadAll(): Map<String, String> = snapshot

    override fun saveAll(vars: Map<String, String>) {
        snapshot = vars.toMap()
    }
}

interface MslHostBridge {
    suspend fun sendRawIrc(serverId: Long, rawLine: String)
    fun appendEcho(serverId: Long, targetBuffer: String, text: String)
    fun getActiveBuffer(serverId: Long): String
    fun getServerInfo(serverId: Long): MslServerInfo
    fun getScriptDir(): File
}
