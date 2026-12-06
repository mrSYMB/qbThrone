package io.nekohasekai.sagernet.bg.carrier.byedpi

/** Builds the ciadpi argv from the global ByeDPI settings. */
object ByeDpiArgsBuilder {

    fun build(settings: ByeDpiSettings): Array<String> =
        if (settings.mode.equals("cmd", ignoreCase = true)) {
            fromCommand(settings.cmdArgs, settings.ip, settings.port)
        } else {
            withAddress(uiArgs(settings), settings.ip, settings.port)
        }

    fun fromCommand(command: String, fallbackIp: String, fallbackPort: Int): Array<String> {
        val blacklist = setOf("--help", "--version", "-h", "-v")
        val tokens = stripAddress(
            shellSplit(command)
                .dropWhile { !it.startsWith("-") }
                .filterNot { it in blacklist },
        )
        return withAddress(tokens, fallbackIp, fallbackPort)
    }

    /**
     * The loopback listener belongs to the profile, not to the pasted strategy: a port or IP in
     * the command would make ciadpi listen somewhere sing-box does not dial.
     */
    private fun stripAddress(tokens: List<String>): List<String> {
        val result = ArrayList<String>(tokens.size)
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            when {
                token == "--" -> {
                    result.addAll(tokens.subList(index, tokens.size))
                    break
                }
                token == "-i" || token == "-p" || token == "--ip" || token == "--port" ->
                    index += if (index + 1 < tokens.size) 2 else 1
                token.startsWith("--ip=") || token.startsWith("--port=") -> index++
                token.startsWith("-i") && token.length > 2 -> index++
                token.startsWith("-p") && token.length > 2 -> index++
                else -> {
                    result.add(token)
                    index++
                }
            }
        }
        return result
    }

    private fun withAddress(tokens: List<String>, ip: String, port: Int): Array<String> {
        val (cmdIp, cmdPort) = checkIpAndPort(tokens)
        val prefix = buildList {
            if (cmdIp == null) addAll(listOf("--ip", ip))
            if (cmdPort == null) addAll(listOf("--port", port.toString()))
        }
        return (listOf("ciadpi") + prefix + tokens).toTypedArray()
    }

    private fun uiArgs(s: ByeDpiSettings): List<String> {
        val args = mutableListOf<String>()
        if (s.maxConnections != 0) args.add("-c${s.maxConnections}")
        if (s.bufferSize != 0) args.add("-b${s.bufferSize}")

        val protocols = buildList {
            if (s.desyncHttps) add("t")
            if (s.desyncHttp) add("h")
        }
        if (s.hosts.isNotBlank()) {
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

        if (s.desyncUdp) {
            args.add("-Ku")
            if (s.udpFakeCount != 0) args.add("-a${s.udpFakeCount}")
            args.add("-An")
        }
        return args
    }

    /** The address flags already present in a command, as ByeByeDPI's checkIpAndPortInArgs. */
    fun checkIpAndPort(args: List<String>): Pair<String?, String?> {
        val flags = setOf(
            "--daemon", "--no-domain", "--no-ipv6", "--no-udp", "--help", "--version",
            "--transparent", "--tfo", "--md5sig", "--wait-send", "--drop-sack",
        )
        var host: String? = null
        var port: String? = null
        var index = 0
        while (index < args.size) {
            val arg = args[index++]
            if (arg == "--") break
            if (arg.startsWith("--")) {
                val key = arg.substringBefore('=')
                if (flags.any { it.startsWith(key) }) continue
                val value = if ('=' in arg) arg.substringAfter('=') else args.getOrNull(index++)
                when (key) {
                    "--ip" -> host = value
                    "--po", "--por", "--port" -> port = value
                }
            } else if (arg.startsWith("-")) {
                for (position in 1 until arg.length) {
                    val key = arg[position]
                    if (key in "DNXUhvEFSZY") continue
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
