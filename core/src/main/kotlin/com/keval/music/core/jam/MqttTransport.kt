package com.keval.music.core.jam

import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Talks to a free public MQTT relay over TLS. No account or setup needed; everything we send is
 * end-to-end encrypted by [JamSession], so the relay only ever sees ciphertext.
 */
class MqttTransport(
    val brokerUri: String,
    private val log: (String) -> Unit = {},
) : JamTransport {
    private val client = MqttAsyncClient(brokerUri, "keval-" + UUID.randomUUID().toString().take(18), MemoryPersistence())
    private val handlers = ConcurrentHashMap<String, MutableList<(ByteArray) -> Unit>>()
    /** The latest retained message per topic (the room state, host online flag), re-sent after a reconnect. */
    private val retainedOut = ConcurrentHashMap<String, ByteArray>()
    override val description: String get() = brokerUri

    override fun connect(will: Triple<String, ByteArray, Boolean>?) {
        val opts = MqttConnectOptions().apply {
            isCleanSession = true
            isAutomaticReconnect = true
            keepAliveInterval = 30
            connectionTimeout = 8
            maxInflight = 64
            will?.let { (topic, payload, retained) -> setWill(topic, payload, 1, retained) }
        }
        client.setCallback(object : MqttCallbackExtended {
            override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                log("connected to $serverURI (reconnect=$reconnect)")
                // Clean sessions drop subscriptions on reconnect; restore them.
                if (reconnect) {
                    handlers.keys.forEach { runCatching { client.subscribe(it, 1) } }
                    // Anything sent while the connection was down was lost: send the latest state again.
                    retainedOut.forEach { (topic, payload) -> runCatching { client.publish(topic, payload, 1, true) } }
                }
            }
            override fun connectionLost(cause: Throwable?) { log("connection lost: $cause") }
            override fun messageArrived(topic: String, message: MqttMessage) {
                handlers[topic]?.toList()?.forEach { h -> runCatching { h(message.payload) }.onFailure { log("handler failed: $it") } }
            }
            override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
        })
        try {
            client.connect(opts).waitForCompletion(12_000)
        } catch (e: Exception) {
            // Don't leave a half-open client retrying in the background.
            runCatching { client.close(true) }
            throw e
        }
    }

    override fun subscribe(topic: String, handler: (ByteArray) -> Unit) {
        val first = handlers[topic] == null
        handlers.getOrPut(topic) { java.util.concurrent.CopyOnWriteArrayList() } += handler
        if (first) client.subscribe(topic, 1).waitForCompletion(10_000)
    }

    override fun publish(topic: String, payload: ByteArray, retained: Boolean, reliable: Boolean) {
        if (retained) retainedOut[topic] = payload
        try {
            client.publish(topic, payload, if (reliable) 1 else 0, retained)
        } catch (e: Exception) {
            log("publish failed: $e")
        }
    }

    // Subscribing again makes the relay send each topic's kept (retained) message once more.
    override fun refresh() {
        handlers.keys.forEach { runCatching { client.subscribe(it, 1) } }
    }

    override fun close() {
        handlers.clear()
        runCatching { if (client.isConnected) client.disconnect(2_000).waitForCompletion(3_000) }
        runCatching { client.close() }
    }

    companion object {
        /**
         * Free public relays, tried in order. Everyone tries the same order, so rooms meet on the
         * same relay. Each relay is also reachable over secure WebSockets, for mobile and office
         * networks that block the MQTT port; both ways lead to the same relay.
         */
        val BROKERS = listOf(
            "ssl://broker.hivemq.com:8883",
            "wss://broker.hivemq.com:8884/mqtt",
            "ssl://broker.emqx.io:8883",
            "wss://broker.emqx.io:8084/mqtt",
        )
    }
}
