package com.project.ni;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;

public class MqttService {

    private static final String TAG = "MqttService";
    private static final int SUBSCRIBE_DELAY_MS = 1000;

    private final Context context;
    private MqttConnectionCallback callback;
    private String deviceId = "";

    public interface MqttConnectionCallback {
        void onConnected();
        void onConnectionFailed(String reason);
        void onMessageReceived(String topic, String payload);
    }

    public MqttService(Context context) {
        this.context = context;
    }

    public void setCallback(MqttConnectionCallback callback) {
        this.callback = callback;
    }

    public void connect(final String brokerUrl,
                        final String username,
                        final String password,
                        final String deviceId) {
        this.deviceId = deviceId;

        // Run on background thread — never block UI
        new Thread(() -> {
            try {
                String clientId = MqttClient.generateClientId();

                // Plain MqttClient with memory persistence
                MqttClient client = new MqttClient(brokerUrl, clientId, new MemoryPersistence());

                MqttConnectOptions options = new MqttConnectOptions();
                options.setCleanSession(true);
                options.setConnectionTimeout(10);
                options.setKeepAliveInterval(60);
                options.setAutomaticReconnect(true);

                if (username != null && !username.isEmpty()) {
                    options.setUserName(username);
                }
                if (password != null && !password.isEmpty()) {
                    options.setPassword(password.toCharArray());
                }

                // SSL for HiveMQ cloud
                if (brokerUrl.startsWith("ssl://")) {
                    try {
                        SSLContext sslContext = SSLContext.getInstance("TLS");
                        sslContext.init(null, null, null);
                        SSLSocketFactory factory = sslContext.getSocketFactory();
                        options.setSocketFactory(factory);
                        Log.i(TAG, "SSL enabled");
                    } catch (Exception e) {
                        Log.e(TAG, "SSL setup failed: " + e.getMessage());
                    }
                }

                // Set callback before connecting
                client.setCallback(new MqttCallback() {
                    @Override
                    public void connectionLost(Throwable cause) {
                        Log.w(TAG, "Connection lost: " +
                                (cause != null ? cause.getMessage() : "unknown"));
                    }

                    @Override
                    public void messageArrived(String topic, MqttMessage message) {
                        String payload = new String(message.getPayload());
                        Log.d(TAG, "Message [" + topic + "]: " + payload);
                        new Handler(Looper.getMainLooper()).post(() -> {
                            if (callback != null)
                                callback.onMessageReceived(topic, payload);
                        });
                    }

                    @Override
                    public void deliveryComplete(IMqttDeliveryToken token) {}
                });

                // Blocking connect — safe because we're on background thread
                client.connect(options);
                MqttHelper.setClient(client);
                Log.i(TAG, "MQTT connected to " + brokerUrl);

                // Notify UI
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onConnected();
                });

                // Subscribe after delay
                new Handler(Looper.getMainLooper()).postDelayed(
                        this::subscribeToSensors, SUBSCRIBE_DELAY_MS);

            } catch (MqttException e) {
                Log.e(TAG, "MQTT connect failed: " + e.getMessage());
                final String reason = e.getMessage();
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null)
                        callback.onConnectionFailed(reason);
                });
            }
        }).start();
    }

    private void subscribeToSensors() {
        if (!MqttHelper.isConnected()) {
            Log.w(TAG, "Not connected — skipping subscribe");
            return;
        }

        String topic = (deviceId == null || deviceId.isEmpty()) ?
                "home/sensors/#" :
                "home/sensors/" + deviceId;

        try {
            MqttHelper.getClient().subscribe(topic, 0);
            Log.i(TAG, "Subscribed to: " + topic);
        } catch (MqttException e) {
            Log.e(TAG, "Subscribe failed: " + e.getMessage());
        }
    }

    public static void publish(String topic, String payload) {
        if (!MqttHelper.isConnected()) {
            Log.w(TAG, "Not connected — cannot publish");


            return;
        }
        new Thread(() -> {
            try {
                MqttMessage message = new MqttMessage(payload.getBytes());
                message.setQos(0);
                message.setRetained(false);
                MqttHelper.getClient().publish(topic, message);
                Log.i(TAG, "Published [" + payload + "] to " + topic);
            } catch (MqttException e) {
                Log.e(TAG, "Publish failed: " + e.getMessage());
            }
        }).start();
    }
}