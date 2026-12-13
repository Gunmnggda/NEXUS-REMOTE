package com.nexusremote.controller.data.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class NexusSocketClient(
    rawWsBaseUrl: String,
    private val scope: CoroutineScope
) {
    @Volatile
    private var wsBaseUrl = rawWsBaseUrl.trimEnd('/')

    fun updateWsBaseUrl(newWsBaseUrl: String) {
        wsBaseUrl = newWsBaseUrl.trimEnd('/')
    }
    private val client = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected

    private val _events = MutableSharedFlow<JSONObject>(extraBufferCapacity = 64)
    val events: SharedFlow<JSONObject> = _events

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var activeToken: String? = null

    private var reconnectJob: Job? = null

    fun connect(token: String) {
        activeToken = token
        reconnectJob?.cancel()
        openSocket(token)
    }

    private fun openSocket(token: String) {
        webSocket?.cancel()
        val req = Request.Builder()
            .url("$wsBaseUrl/ws?role=controller&token=$token")
            .build()

        webSocket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connected.value = true
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { JSONObject(text) }.onSuccess { json ->
                    _events.tryEmit(json)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _connected.value = false
                scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _connected.value = false
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        val token = activeToken ?: return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(3000)
            if (activeToken == token) {
                openSocket(token)
            }
        }
    }

    fun reconnectNow() {
        val token = activeToken ?: return
        if (!_connected.value || webSocket == null) {
            reconnectJob?.cancel()
            openSocket(token)
        } else {
            val ok = send(JSONObject().put("type", "ping"))
            if (!ok) {
                reconnectJob?.cancel()
                openSocket(token)
            }
        }
    }

    fun send(payload: JSONObject): Boolean {
        val ws = webSocket ?: return false
        return runCatching { ws.send(payload.toString()) }.getOrDefault(false)
    }

    fun disconnect() {
        activeToken = null
        reconnectJob?.cancel()
        webSocket?.close(1000, "Keluar dari Pengendali")
        webSocket = null
        _connected.value = false
    }
}
