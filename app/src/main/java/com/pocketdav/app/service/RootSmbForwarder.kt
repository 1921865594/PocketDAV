package com.pocketdav.app.service

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

/** Root-only IPv4 TCP/445 forwarding for the independent Root SMB mode. */
internal object RootSmbForwarder {
    const val EXTERNAL_PORT = 445
    private const val NAT_CHAIN = "PDAV_SMB445"
    private const val OUTPUT_CHAIN = "PDAV_SMB445_OUT"
    private const val INPUT_CHAIN = "PDAV_SMB445_IN"

    data class CommandResult(val success: Boolean, val output: String)

    fun hasRootAccess(): Boolean {
        val result = runAsRoot("id -u", timeoutMs = 30_000)
        return result.success && result.output.lineSequence().any { it.trim() == "0" }
    }

    /**
     * Install explicit per-address DNAT rules for incoming LAN packets, an OUTPUT rule for the
     * local 445 health probe, and an INPUT allow rule for the translated backend port.
     *
     * DNAT to the phone's own LAN address is intentional: it avoids depending on REDIRECT's
     * interface-address selection, which differs between Wi-Fi, SoftAP and OEM network stacks.
     */
    @Synchronized
    fun install(backendPort: Int, localIpv4: List<String>): CommandResult {
        require(backendPort in 1024..65535) { "内部 SMB 端口无效" }
        val ips = localIpv4.mapNotNull(::normalizeIpv4).distinct()
        if (ips.isEmpty()) return CommandResult(false, "没有检测到可供局域网访问的 IPv4 地址，无法安装 445 转发。")
        val script = buildInstallScript(backendPort, ips)
        return runAsRoot(script, timeoutMs = 30_000)
    }

    /** Run install and the local TCP probe as one serialized operation across network callbacks. */
    @Synchronized
    fun installAndProbe(backendPort: Int, localIpv4: List<String>): Pair<CommandResult, CommandResult> {
        val rules = install(backendPort, localIpv4)
        val probe = if (rules.success) probeLocal(localIpv4) else rules
        return rules to probe
    }

    /** Pure script builder, kept internal so the generated shell can be syntax-tested. */
    internal fun buildInstallScript(backendPort: Int, ips: List<String>): String {
        require(backendPort in 1024..65535) { "内部 SMB 端口无效" }
        val normalizedIps = ips.mapNotNull(::normalizeIpv4).distinct()
        require(normalizedIps.isNotEmpty()) { "没有可用的局域网 IPv4 地址" }
        val ipList = normalizedIps.joinToString(" ")
        return """
            set -eu
            IPT=${'$'}(command -v iptables 2>/dev/null || true)
            if [ -z "${'$'}IPT" ]; then
              for CANDIDATE in /system/bin/iptables /system/xbin/iptables /vendor/bin/iptables /system_ext/bin/iptables; do
                if [ -x "${'$'}CANDIDATE" ]; then IPT="${'$'}CANDIDATE"; break; fi
              done
            fi
            if [ -z "${'$'}IPT" ]; then IPT=${'$'}(command -v iptables-legacy 2>/dev/null || true); fi
            if [ -z "${'$'}IPT" ]; then IPT=${'$'}(command -v iptables-nft 2>/dev/null || true); fi
            [ -n "${'$'}IPT" ] || { echo IPTABLES_NOT_FOUND; exit 10; }

            # Serialize against netd/OEM firewall updates when this iptables build supports -w.
            IPT_WAIT=""
            if "${'$'}IPT" -w 2 -t filter -S INPUT >/dev/null 2>&1; then IPT_WAIT="-w 2"; fi
            ipt() { "${'$'}IPT" ${'$'}IPT_WAIT "${'$'}@"; }

            ipt -t nat -N $NAT_CHAIN 2>/dev/null || true
            ipt -t nat -N $OUTPUT_CHAIN 2>/dev/null || true
            ipt -t filter -N $INPUT_CHAIN 2>/dev/null || true
            ipt -t nat -F $NAT_CHAIN
            ipt -t nat -F $OUTPUT_CHAIN
            ipt -t filter -F $INPUT_CHAIN

            # Incoming packets from other devices: phone-IP:445 -> phone-IP:backendPort.
            for IP in $ipList; do
              ipt -t nat -A $NAT_CHAIN -d "${'$'}IP/32" -p tcp --dport $EXTERNAL_PORT \
                -j DNAT --to-destination "${'$'}IP:$backendPort"
              # Local health checks follow the same port mapping through nat/OUTPUT.
              ipt -t nat -A $OUTPUT_CHAIN -d "${'$'}IP/32" -p tcp --dport $EXTERNAL_PORT \
                -j DNAT --to-destination "${'$'}IP:$backendPort"
              ipt -t filter -A $INPUT_CHAIN -d "${'$'}IP/32" -p tcp --dport $backendPort -j ACCEPT
            done

            # Remove only our own previous jump references, then put the hooks before OEM drops.
            while ipt -t nat -D PREROUTING -j $NAT_CHAIN 2>/dev/null; do :; done
            while ipt -t nat -D OUTPUT -j $OUTPUT_CHAIN 2>/dev/null; do :; done
            while ipt -t filter -D INPUT -j $INPUT_CHAIN 2>/dev/null; do :; done
            ipt -t nat -I PREROUTING 1 -j $NAT_CHAIN
            ipt -t nat -I OUTPUT 1 -j $OUTPUT_CHAIN
            ipt -t filter -I INPUT 1 -j $INPUT_CHAIN

            # Verify the hooks and every per-address mapping. Do not report success on partial setup.
            ipt -t nat -C PREROUTING -j $NAT_CHAIN
            ipt -t nat -C OUTPUT -j $OUTPUT_CHAIN
            ipt -t filter -C INPUT -j $INPUT_CHAIN
            for IP in $ipList; do
              ipt -t nat -C $NAT_CHAIN -d "${'$'}IP/32" -p tcp --dport $EXTERNAL_PORT \
                -j DNAT --to-destination "${'$'}IP:$backendPort"
              ipt -t nat -C $OUTPUT_CHAIN -d "${'$'}IP/32" -p tcp --dport $EXTERNAL_PORT \
                -j DNAT --to-destination "${'$'}IP:$backendPort"
              ipt -t filter -C $INPUT_CHAIN -d "${'$'}IP/32" -p tcp --dport $backendPort -j ACCEPT
            done

            echo "ROOT_SMB445_RULES_READY backend=$backendPort external=$EXTERNAL_PORT ips=$ipList"
            echo "IPTABLES=${'$'}IPT"
            ipt -t nat -vnL $NAT_CHAIN 2>&1 || true
            ipt -t nat -vnL $OUTPUT_CHAIN 2>&1 || true
            ipt -t filter -vnL $INPUT_CHAIN 2>&1 || true
        """.trimIndent()
    }

    /** Verify that the in-app SMB listener is reachable through the phone's own TCP/445 mapping. */
    @Synchronized
    fun probeLocal(localIpv4: List<String>, timeoutMs: Int = 1_200): CommandResult {
        val ips = localIpv4.mapNotNull(::normalizeIpv4).distinct()
        if (ips.isEmpty()) return CommandResult(false, "没有可用于 445 本机检测的 IPv4 地址。")
        val failures = mutableListOf<String>()
        for (ip in ips) {
            try {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(ip, EXTERNAL_PORT), timeoutMs)
                }
                return CommandResult(true, "本机 TCP $ip:$EXTERNAL_PORT 回环连接成功。")
            } catch (e: Exception) {
                failures += "$ip: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        return CommandResult(false, "本机 TCP 445 回环检测失败：${failures.joinToString("；")}")
    }

    /** Removes only this app's dedicated NAT and INPUT chains; unrelated rules are untouched. */
    @Synchronized
    fun remove(): CommandResult {
        val script = """
            IPT=${'$'}(command -v iptables 2>/dev/null || true)
            if [ -z "${'$'}IPT" ]; then
              for CANDIDATE in /system/bin/iptables /system/xbin/iptables /vendor/bin/iptables /system_ext/bin/iptables; do
                if [ -x "${'$'}CANDIDATE" ]; then IPT="${'$'}CANDIDATE"; break; fi
              done
            fi
            if [ -z "${'$'}IPT" ]; then IPT=${'$'}(command -v iptables-legacy 2>/dev/null || true); fi
            if [ -z "${'$'}IPT" ]; then IPT=${'$'}(command -v iptables-nft 2>/dev/null || true); fi
            [ -n "${'$'}IPT" ] || { echo IPTABLES_NOT_FOUND; exit 10; }
            IPT_WAIT=""
            if "${'$'}IPT" -w 2 -t filter -S INPUT >/dev/null 2>&1; then IPT_WAIT="-w 2"; fi
            ipt() { "${'$'}IPT" ${'$'}IPT_WAIT "${'$'}@"; }

            while ipt -t nat -D PREROUTING -j $NAT_CHAIN 2>/dev/null; do :; done
            while ipt -t nat -D OUTPUT -j $OUTPUT_CHAIN 2>/dev/null; do :; done
            while ipt -t filter -D INPUT -j $INPUT_CHAIN 2>/dev/null; do :; done
            ipt -t nat -F $NAT_CHAIN 2>/dev/null || true
            ipt -t nat -F $OUTPUT_CHAIN 2>/dev/null || true
            ipt -t filter -F $INPUT_CHAIN 2>/dev/null || true
            ipt -t nat -X $NAT_CHAIN 2>/dev/null || true
            ipt -t nat -X $OUTPUT_CHAIN 2>/dev/null || true
            ipt -t filter -X $INPUT_CHAIN 2>/dev/null || true
            echo ROOT_SMB445_RULES_REMOVED
        """.trimIndent()
        return runAsRoot(script, timeoutMs = 10_000)
    }

    private fun normalizeIpv4(value: String): String? {
        val parts = value.trim().split('.')
        if (parts.size != 4) return null
        val numbers = parts.map { part ->
            if (part.isEmpty() || part.length > 3 || part.any { !it.isDigit() }) return null
            (part.toIntOrNull() ?: return null).also { if (it !in 0..255) return null }
        }
        return numbers.joinToString(".")
    }

    private fun runAsRoot(command: String, timeoutMs: Long): CommandResult {
        val process = try {
            ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        } catch (e: Exception) {
            return CommandResult(false, e.message ?: "无法启动 su")
        }
        val output = StringBuilder()
        val reader = Thread({
            runCatching { process.inputStream.bufferedReader().use { output.append(it.readText()) } }
        }, "pocketdav-root-output").apply { isDaemon = true; start() }
        return try {
            if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
                reader.join(1_000)
                CommandResult(false, "Root 命令执行超时，请检查 Root 授权和系统防火墙。\n$output")
            } else {
                reader.join(2_000)
                val text = output.toString().trim()
                CommandResult(process.exitValue() == 0, text)
            }
        } catch (e: Exception) {
            process.destroyForcibly()
            reader.join(1_000)
            CommandResult(false, "${e.message ?: "Root 命令执行失败"}\n$output")
        }
    }
}
