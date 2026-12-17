package com.vanie.ai.control

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.vanie.ai.accessibility.VanieAccessibilityService
import com.vanie.ai.nlp.ActionCommand
import com.vanie.ai.notification.VanieNotificationService
import com.vanie.ai.receiver.VanieCallReceiver
import com.vanie.ai.service.VanieVoiceService
import com.vanie.ai.telephony.ContactResolutionResult
import com.vanie.ai.telephony.VaniePendingActionStore
import com.vanie.ai.telephony.VanieTelephonyController
import kotlinx.coroutines.runBlocking
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Lightweight pure-Java localhost-only System Control HTTP/JSON API Server (127.0.0.1).
 * Works across all CPU architectures (ARM64, ARMv7, x86, x86_64) without external server deps.
 */
class VanieLocalControlServer(
    private val context: Context,
    private val systemControlApi: VanieSystemControlApi,
    private val automationConfig: VanieAutomationConfig
) {
    private val gson = Gson()
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null
    @Volatile
    private var running = false

    fun isRunning(): Boolean = running

    @Synchronized
    fun start(port: Int = automationConfig.load().localControlPort) {
        if (running) return
        try {
            val socket = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = socket
            workerPool = Executors.newCachedThreadPool()
            running = true
            acceptThread = Thread({
                while (running && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        workerPool?.execute { handleClient(client) }
                    } catch (_: Exception) {
                        if (!running) break
                    }
                }
            }, "VanieLocalControlServer").apply {
                isDaemon = true
                start()
            }
            Log.d(TAG, "Local System Control API started on 127.0.0.1:$port")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start local control server: ${e.message}", e)
            stop()
        }
    }

    @Synchronized
    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        try {
            workerPool?.shutdownNow()
        } catch (_: Exception) {
        }
        workerPool = null
        acceptThread = null
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            sock.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                writeJsonResponse(sock.getOutputStream(), 400, """{"ok":false,"error":"Malformed HTTP request"}""")
                return
            }

            val method = parts[0].uppercase()
            val path = parts[1].substringBefore("?")
            val headers = mutableMapOf<String, String>()
            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val name = line.substring(0, colon).trim().lowercase()
                    val value = line.substring(colon + 1).trim()
                    headers[name] = value
                    if (name == "content-length") {
                        contentLength = value.toIntOrNull()?.coerceIn(0, 65536) ?: 0
                    }
                }
            }

            val body = if (contentLength > 0) {
                val buf = CharArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = reader.read(buf, readTotal, contentLength - readTotal)
                    if (n == -1) break
                    readTotal += n
                }
                String(buf, 0, readTotal)
            } else ""

            if (path == "/api/health" && method == "GET") {
                val report = systemControlApi.getSystemArchitectureReport()
                writeJsonResponse(
                    sock.getOutputStream(),
                    200,
                    gson.toJson(mapOf("ok" to true, "service" to "VANIE System Control API", "primaryAbi" to report.primaryAbi, "oem" to report.oemLayer))
                )
                return
            }

            val expectedToken = automationConfig.load().localApiToken
            val authHeader = headers["authorization"].orEmpty()
            val suppliedToken = authHeader.removePrefix("Bearer ").removePrefix("bearer ").trim()
            if (expectedToken.isBlank() || suppliedToken != expectedToken) {
                writeJsonResponse(sock.getOutputStream(), 401, """{"ok":false,"error":"Unauthorized"}""")
                return
            }

            when {
                path == "/api/system/status" && method == "GET" -> {
                    writeJsonResponse(sock.getOutputStream(), 200, systemControlApi.getSystemArchitectureJson())
                }
                path == "/api/call/state" && method == "GET" -> {
                    val snap = VanieCallReceiver.getLiveCallSnapshot()
                    writeJsonResponse(sock.getOutputStream(), 200, gson.toJson(mapOf("ok" to true, "call" to snap, "summary" to VanieCallReceiver.getCallerInfoSummary())))
                }
                path == "/api/call/action" && method == "POST" -> {
                    val res = handleCallActionJson(body)
                    writeJsonResponse(sock.getOutputStream(), if (res.ok) 200 else 400, gson.toJson(res))
                }
                path == "/api/notifications" && method == "GET" -> {
                    val items = VanieNotificationService.getRecentMessagesSnapshot(12)
                    writeJsonResponse(sock.getOutputStream(), 200, gson.toJson(mapOf("ok" to true, "messages" to items, "sendersSummary" to VanieNotificationService.getMessageSendersSummary())))
                }
                path == "/api/notifications/reply" && method == "POST" -> {
                    val obj = JsonParser.parseString(body).asJsonObject
                    val sender = obj.get("sender")?.takeIf { !it.isJsonNull }?.asString
                    val msg = obj.get("message")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                    val (ok, replyMsg) = VanieNotificationService.replyToNotification(sender, msg)
                    writeJsonResponse(sock.getOutputStream(), if (ok) 200 else 400, gson.toJson(mapOf("ok" to ok, "message" to replyMsg)))
                }
                path == "/api/notifications/dismiss" && method == "POST" -> {
                    val obj = if (body.isNotBlank()) JsonParser.parseString(body).asJsonObject else null
                    val target = obj?.get("target")?.takeIf { !it.isJsonNull }?.asString
                    val out = VanieNotificationService.dismissNotifications(target)
                    writeJsonResponse(sock.getOutputStream(), 200, gson.toJson(mapOf("ok" to true, "message" to out)))
                }
                path == "/api/screen/inspect" && method == "GET" -> {
                    val screen = VanieAccessibilityService.inspectInteractiveNodes()
                    writeJsonResponse(sock.getOutputStream(), 200, gson.toJson(mapOf("ok" to true, "screen" to screen)))
                }
                path == "/api/apps" && method == "GET" -> {
                    val apps = VanieDeviceController(context).getLaunchableAppsList(60)
                        .map { mapOf("label" to it.first, "packageName" to it.second) }
                    writeJsonResponse(sock.getOutputStream(), 200, gson.toJson(mapOf("ok" to true, "apps" to apps)))
                }
                path == "/api/contacts/search" && method == "POST" -> {
                    val obj = if (body.isNotBlank()) JsonParser.parseString(body).asJsonObject else null
                    val q = obj?.get("query")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    val tc = VanieTelephonyController(context)
                    val res = tc.resolveContactPrecision(q)
                    val matches = when (res) {
                        is ContactResolutionResult.SingleMatch -> listOf(res.contact)
                        is ContactResolutionResult.MultipleMatches -> res.matches
                        is ContactResolutionResult.NoMatch -> emptyList()
                    }
                    writeJsonResponse(sock.getOutputStream(), 200, gson.toJson(mapOf("ok" to true, "query" to q, "matches" to matches)))
                }
                path == "/api/pending" && method == "GET" -> {
                    val pending = VaniePendingActionStore.getActive()
                    writeJsonResponse(sock.getOutputStream(), 200, gson.toJson(mapOf("ok" to true, "pending" to pending)))
                }
                path == "/api/pending" && method == "POST" -> {
                    val obj = JsonParser.parseString(body).asJsonObject
                    val decision = obj.get("decision")?.takeIf { !it.isJsonNull }?.asString?.lowercase()?.trim().orEmpty()
                    val choice = obj.get("choice")?.takeIf { !it.isJsonNull }?.asString
                    val msgText = obj.get("message")?.takeIf { !it.isJsonNull }?.asString
                    val tc = VanieTelephonyController(context)
                    val feedback = when (decision) {
                        "confirm", "yes", "agree" -> tc.confirmPendingInteraction()
                        "cancel", "no", "disagree" -> tc.cancelPendingInteraction()
                        "select" -> tc.selectCandidateFromPending(choice.orEmpty())
                        "body", "message" -> tc.supplyPendingMessageBody(msgText.orEmpty())
                        else -> "Unknown pending decision: $decision"
                    }
                    writeJsonResponse(sock.getOutputStream(), 200, gson.toJson(mapOf("ok" to true, "message" to feedback, "pending" to VaniePendingActionStore.getActive())))
                }
                path == "/api/events" && method == "GET" -> {
                    val events = automationConfig.getRecentEvents()
                    writeJsonResponse(sock.getOutputStream(), 200, gson.toJson(mapOf("ok" to true, "events" to events)))
                }
                path == "/api/system/command" && method == "POST" -> {
                    val result = systemControlApi.executeJsonCommand(body)
                    writeJsonResponse(sock.getOutputStream(), if (result.ok) 200 else 400, gson.toJson(result))
                }
                path == "/api/system/plan" && method == "POST" -> {
                    val planResult = executeStepPlanFromJson(body)
                    writeJsonResponse(sock.getOutputStream(), if (planResult.first) 200 else 400, planResult.second)
                }
                path == "/api/automation" && method == "POST" -> {
                    val updated = updateAutomationFromJson(body)
                    writeJsonResponse(sock.getOutputStream(), 200, gson.toJson(mapOf("ok" to true, "automation" to updated)))
                }
                else -> {
                    writeJsonResponse(sock.getOutputStream(), 404, """{"ok":false,"error":"Endpoint not found"}""")
                }
            }
        }
    }

    private fun handleCallActionJson(jsonStr: String): SystemApiCommandResult {
        return try {
            val obj = JsonParser.parseString(jsonStr).asJsonObject
            val op = obj.get("action")?.takeIf { !it.isJsonNull }?.asString?.lowercase()?.trim().orEmpty()
            val msg = obj.get("message")?.takeIf { !it.isJsonNull }?.asString
            val cmd = when (op) {
                "answer", "pick", "pickup" -> ActionCommand.ANSWER_CALL
                "reject", "cut", "disconnect", "end" -> ActionCommand.REJECT_CALL
                "mute", "silence" -> ActionCommand.MUTE_CALL
                "unmute" -> ActionCommand.UNMUTE_CALL
                "speaker_on" -> ActionCommand.SPEAKER_ON
                "speaker_off" -> ActionCommand.SPEAKER_OFF
                "caller", "caller_info", "who" -> ActionCommand.CALLER_INFO
                else -> return SystemApiCommandResult(false, op, "Unknown call action: $op")
            }
            val reply = systemControlApi.executeAction(cmd, null, msg) ?: "Done"
            SystemApiCommandResult(true, cmd.name, reply)
        } catch (e: Exception) {
            SystemApiCommandResult(false, "ERROR", "Invalid call action payload: ${e.message}")
        }
    }

    private fun executeStepPlanFromJson(jsonStr: String): Pair<Boolean, String> {
        return try {
            val obj = JsonParser.parseString(jsonStr).asJsonObject
            val arr = obj.getAsJsonArray("steps")
                ?: return false to """{"ok":false,"error":"Missing 'steps' array"}"""
            val steps = mutableListOf<DeviceControlStep>()
            for (el in arr) {
                val item = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val act = item.get("action")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                if (act.isBlank()) continue
                val target = item.get("target")?.takeIf { !it.isJsonNull }?.asString?.trim()
                val msg = item.get("message")?.takeIf { !it.isJsonNull }?.asString?.trim()
                val delayMs = item.get("delayAfterMs")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
                    ?.asLong?.coerceIn(120L, 5000L) ?: 380L
                steps.add(DeviceControlStep(act, target, msg, delayMs))
            }
            if (steps.isEmpty()) {
                return false to """{"ok":false,"error":"No valid steps provided"}"""
            }
            val report = runBlocking { systemControlApi.executeStepPlan(steps) }
            true to gson.toJson(mapOf("ok" to true, "stepsCount" to steps.size, "report" to report))
        } catch (e: Exception) {
            false to gson.toJson(mapOf("ok" to false, "error" to (e.message ?: "Plan execution failed")))
        }
    }

    private fun updateAutomationFromJson(jsonStr: String): AutomationSettingsSnapshot {
        val obj = JsonParser.parseString(jsonStr).asJsonObject
        val updated = automationConfig.update { current ->
            current.copy(
                bgVoiceControlEnabled = obj.get("bgVoiceControlEnabled")?.takeIf { !it.isJsonNull }?.asBoolean ?: current.bgVoiceControlEnabled,
                autoAnnounceIncomingCalls = obj.get("autoAnnounceIncomingCalls")?.takeIf { !it.isJsonNull }?.asBoolean ?: current.autoAnnounceIncomingCalls,
                autoAnswerCalls = obj.get("autoAnswerCalls")?.takeIf { !it.isJsonNull }?.asBoolean ?: current.autoAnswerCalls,
                autoAnswerDelaySec = obj.get("autoAnswerDelaySec")?.takeIf { !it.isJsonNull }?.asInt ?: current.autoAnswerDelaySec,
                autoAnswerSpeakerAndGreet = obj.get("autoAnswerSpeakerAndGreet")?.takeIf { !it.isJsonNull }?.asBoolean ?: current.autoAnswerSpeakerAndGreet,
                autoReplyMissedCalls = obj.get("autoReplyMissedCalls")?.takeIf { !it.isJsonNull }?.asBoolean ?: current.autoReplyMissedCalls,
                autoReplyMessages = obj.get("autoReplyMessages")?.takeIf { !it.isJsonNull }?.asBoolean ?: current.autoReplyMessages,
                autoReadMessages = obj.get("autoReadMessages")?.takeIf { !it.isJsonNull }?.asBoolean ?: current.autoReadMessages,
                autoReplyUseOnlineAi = obj.get("autoReplyUseOnlineAi")?.takeIf { !it.isJsonNull }?.asBoolean ?: current.autoReplyUseOnlineAi,
                stepByStepFeedbackEnabled = obj.get("stepByStepFeedbackEnabled")?.takeIf { !it.isJsonNull }?.asBoolean ?: current.stepByStepFeedbackEnabled
            )
        }
        VanieVoiceService.setVoiceEnabled(context, updated.bgVoiceControlEnabled)
        return updated
    }

    private fun writeJsonResponse(out: OutputStream, statusCode: Int, jsonBody: String) {
        val statusText = when (statusCode) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            else -> "Error"
        }
        val payloadBytes = jsonBody.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${payloadBytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.US_ASCII)
        out.write(header)
        out.write(payloadBytes)
        out.flush()
    }

    companion object {
        private const val TAG = "VanieLocalControlServer"
    }
}
