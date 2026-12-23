package io.nekohasekai.sagernet.bg.carrier.byedpi

/** Builds the ciadpi argv from ByeDPI profile settings or a strategy string. */
object ByeDpiArgsBuilder {

    const val DEFAULT_MAX_CONNECTIONS = 2048

    private val LONG_NO_ARG_FLAGS = setOf(
        "--daemon", "--no-domain", "--no-ipv6", "--no-udp", "--help", "--version",
        "--transparent", "--tfo", "--md5sig", "--wait-send", "--drop-sack",
    )

    private const val SHORT_NO_ARG_CHARS = "DNXUhvEFSZY"

    fun build(settings: ByeDpiSettings, pidFile: String? = null): Array<String> =
        if (settings.mode.equals("cmd", ignoreCase = true)) {
            fromCommand(
                command = settings.cmdArgs,
                fallbackIp = settings.ip,
                fallbackPort = settings.port,
                maxConnections = settings.maxConnections,
                disableUdp = settings.disableUdp,
                pidFile = pidFile,
            )
        } else {
            withRuntimeArgs(
                tokens = uiArgs(settings),
                ip = settings.ip,
                port = settings.port,
                maxConnections = settings.maxConnections,
                disableUdp = settings.disableUdp,
                pidFile = pidFile,
            )
        }

    fun fromCommand(
        command: String,
        fallbackIp: String,
        fallbackPort: Int,
        maxConnections: Int = DEFAULT_MAX_CONNECTIONS,
        disableUdp: Boolean = false,
        pidFile: String? = null,
    ): Array<String> {
        val tokens = sanitizeTokens(
            shellSplit(command).dropWhile { !it.startsWith("-") },
        )
        return withRuntimeArgs(
            tokens = tokens,
            ip = fallbackIp,
            port = fallbackPort,
            maxConnections = maxConnections,
            disableUdp = disableUdp,
            pidFile = pidFile,
        )
    }

    /**
     * Strips flags owned by the app supervisor so a pasted strategy cannot move the
     * loopback listener, fork into an unmanaged background daemon, hijack pidfiles,
     * enable transparent proxy mode, or print help/version and exit.
     */
    internal fun sanitizeTokens(tokens: List<String>): List<String> {
        val result = ArrayList<String>(tokens.size)
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            if (token == "--") {
                result.addAll(tokens.subList(index, tokens.size))
                break
            }
            if (token.startsWith("--")) {
                val eq = token.indexOf('=')
                val key = if (eq >= 0) token.substring(0, eq) else token
                val hasValue = eq >= 0
                val isStrippedWithArg = key == "--ip" ||
                    (key.length >= 4 && "--port".startsWith(key)) ||
                    (key.length >= 5 && "--pidfile".startsWith(key))
                val isStrippedNoArg = (key.length >= 6 && "--daemon".startsWith(key)) ||
                    (key.length >= 7 && "--transparent".startsWith(key)) ||
                    (key.length >= 5 && "--help".startsWith(key)) ||
                    (key.length >= 5 && "--version".startsWith(key))
                when {
                    isStrippedWithArg -> index += if (!hasValue && index + 1 < tokens.size) 2 else 1
                    isStrippedNoArg -> index++
                    else -> {
                        result.add(token)
                        index++
                        val takesArg = !hasValue && key !in LONG_NO_ARG_FLAGS
                        if (takesArg && index < tokens.size) {
                            result.add(tokens[index++])
                        }
                    }
                }
                continue
            }
            if (token.startsWith("-") && token.length >= 2) {
                val kept = StringBuilder()
                var pos = 1
                var consumedNext = false
                var keptTakesNext = false
                while (pos < token.length) {
                    val ch = token[pos]
                    if (ch in SHORT_NO_ARG_CHARS) {
                        if (ch != 'D' && ch != 'E' && ch != 'h' && ch != 'v') {
                            kept.append(ch)
                        }
                        pos++
                    } else {
                        val rest = token.substring(pos + 1)
                        val takesNext = rest.isEmpty() && index + 1 < tokens.size
                        if (ch == 'i' || ch == 'p' || ch == 'w') {
                            if (takesNext) consumedNext = true
                        } else {
                            kept.append(ch)
                            kept.append(rest)
                            if (takesNext) keptTakesNext = true
                        }
                        break
                    }
                }
                if (kept.isNotEmpty()) {
                    result.add("-$kept")
                }
                index++
                if (consumedNext) {
                    index++
                } else if (keptTakesNext && index < tokens.size) {
                    result.add(tokens[index++])
                }
                continue
            }
            result.add(token)
            index++
        }
        return result
    }

    private fun withRuntimeArgs(
        tokens: List<String>,
        ip: String,
        port: Int,
        maxConnections: Int,
        disableUdp: Boolean,
        pidFile: String?,
    ): Array<String> {
        val hasMaxConn = hasFlag(tokens, short = 'c', longPrefix = "--max-conn")
        val hasNoUdp = hasFlag(tokens, short = 'U', longPrefix = "--no-udp")
        val prefix = buildList {
            add("--ip")
            add(ip)
            add("--port")
            add(port.toString())
            if (!pidFile.isNullOrBlank()) {
                add("--pidfile")
                add(pidFile)
            }
            if (!hasMaxConn && maxConnections > 0) {
                add("--max-conn")
                add(maxConnections.toString())
            }
            if (disableUdp && !hasNoUdp) {
                add("--no-udp")
            }
        }
        return (listOf("ciadpi") + prefix + tokens).toTypedArray()
    }

    private fun hasFlag(args: List<String>, short: Char, longPrefix: String): Boolean {
        var index = 0
        while (index < args.size) {
            val arg = args[index++]
            if (arg == "--") break
            if (arg.startsWith("--")) {
                val key = arg.substringBefore('=')
                if (key.length >= 5 && longPrefix.startsWith(key)) return true
                if (key in LONG_NO_ARG_FLAGS) continue
                if ('=' !in arg) index++
            } else if (arg.startsWith("-") && arg.length >= 2) {
                for (position in 1 until arg.length) {
                    val key = arg[position]
                    if (key == short) return true
                    if (key in SHORT_NO_ARG_CHARS) continue
                    if (position + 1 == arg.length) index++
                    break
                }
            }
        }
        return false
    }

    private fun uiArgs(s: ByeDpiSettings): List<String> {
        val args = mutableListOf<String>()
        if (s.maxConnections > 0) args.add("-c${s.maxConnections}")
        if (s.bufferSize > 0) args.add("-b${s.bufferSize}")

        val protocols = buildList {
            if (s.desyncHttps) add("t")
            if (s.desyncHttp) add("h")
        }
        if (s.hosts.isNotBlank() && (s.hostsMode == "blacklist" || s.hostsMode == "whitelist")) {
            val hostStr = ":${s.hosts.replace("\n", " ")}"
            when (s.hostsMode) {
                "blacklist" -> {
                    args.add("-H$hostStr")
                    args.add("-An")
                    if (protocols.isNotEmpty()) args.add("-K${protocols.joinToString(",")}")
                }
                "whitelist" -> {
                    if (protocols.isNotEmpty()) args.add("-K${protocols.joinToString(",")}")
                    args.add("-H$hostStr")
                }
            }
        } else if (protocols.isNotEmpty()) {
            args.add("-K${protocols.joinToString(",")}")
        }

        if (s.defaultTtl != 0) args.add("-g${s.defaultTtl}")
        if (s.noDomain) args.add("-N")

        if (s.splitPosition != 0) {
            val pos = s.splitPosition.toString() + if (s.splitAtHost) "+h" else ""
            val option = when (s.desyncMethod) {
                "split" -> "-s"
                "disorder" -> "-d"
                "oob" -> "-o"
                "disoob" -> "-q"
                "fake" -> "-f"
                else -> ""
            }
            if (option.isNotEmpty()) args.add("$option$pos")
        }

        if (s.desyncMethod == "fake") {
            if (s.fakeTtl != 0) args.add("-t${s.fakeTtl}")
            if (s.fakeSni.isNotBlank()) args.add("-n${s.fakeSni}")
            if (s.fakeOffset != 0) args.add("-O${s.fakeOffset}")
        }

        if (s.desyncMethod == "oob" || s.desyncMethod == "disoob") {
            args.add("-e${s.oobChar.firstOrNull() ?: 'a'}")
        }

        val modHttp = buildList {
            if (s.hostMixedCase) add("h")
            if (s.domainMixedCase) add("d")
            if (s.hostRemoveSpaces) add("r")
        }
        if (modHttp.isNotEmpty()) args.add("-M${modHttp.joinToString(",")}")

        if (s.tlsRecordSplit && s.tlsRecordSplitPosition != 0) {
            val pos = s.tlsRecordSplitPosition.toString() + if (s.tlsRecordSplitAtSni) "+s" else ""
            args.add("-r$pos")
        }
        if (s.tcpFastOpen) args.add("-F")
        if (s.dropSack) args.add("-Y")

        args.add("-An")

        if (s.desyncUdp && !s.disableUdp) {
            args.add("-Ku")
            if (s.udpFakeCount != 0) args.add("-a${s.udpFakeCount}")
            args.add("-An")
        }
        return args
    }

    /** The address flags already present in a command, as ByeByeDPI's checkIpAndPortInArgs. */
    fun checkIpAndPort(args: List<String>): Pair<String?, String?> {
        var host: String? = null
        var port: String? = null
        var index = 0
        while (index < args.size) {
            val arg = args[index++]
            if (arg == "--") break
            if (arg.startsWith("--")) {
                val key = arg.substringBefore('=')
                if (LONG_NO_ARG_FLAGS.any { it.startsWith(key) }) continue
                val value = if ('=' in arg) arg.substringAfter('=') else args.getOrNull(index++)
                when (key) {
                    "--ip" -> host = value
                    "--po", "--por", "--port" -> port = value
                }
            } else if (arg.startsWith("-")) {
                for (position in 1 until arg.length) {
                    val key = arg[position]
                    if (key in SHORT_NO_ARG_CHARS) continue
                    val value = arg.substring(position + 1).ifEmpty { args.getOrNull(index++) }
                    when (key) {
                        'i' -> host = value
                        'p' -> port = value
                    }
                    break
                }
            }
        }
        return host to port
    }

    /** Shell-like splitter from ByeByeDPI's ArgumentsUtils.kt. */
    fun shellSplit(string: CharSequence): List<String> {
        val tokens = mutableListOf<String>()
        var quoteChar = ' '
        var escaping = false
        var quoting = false
        var lastCloseQuoteIndex = Int.MIN_VALUE
        val current = StringBuilder()
        for (i in string.indices) {
            val c = string[i]
            if (escaping) {
                current.append(c)
                escaping = false
            } else if (c == '\\' && quoting) {
                if (i + 1 < string.length && string[i + 1] == quoteChar) {
                    escaping = true
                } else {
                    current.append(c)
                }
            } else if (quoting && c == quoteChar) {
                quoting = false
                lastCloseQuoteIndex = i
            } else if (!quoting && (c == '\'' || c == '"')) {
                quoting = true
                quoteChar = c
            } else if (!quoting && Character.isWhitespace(c)) {
                if (current.isNotEmpty() || lastCloseQuoteIndex == i - 1) {
                    tokens.add(current.toString())
                    current.clear()
                }
            } else {
                current.append(c)
            }
        }
        if (current.isNotEmpty() || lastCloseQuoteIndex == string.length - 1) {
            tokens.add(current.toString())
        }
        return tokens
    }
}
