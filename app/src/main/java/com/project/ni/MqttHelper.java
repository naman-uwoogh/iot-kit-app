package com.project.ni;

import org.eclipse.paho.client.mqttv3.MqttClient;

public class MqttHelper {

    private static MqttClient mqttClient = null;

    public static void setClient(MqttClient client) {
        mqttClient = client;
    }

    public static MqttClient getClient() {
        return mqttClient;
    }

    public static boolean isConnected() {
        return mqttClient != null && mqttClient.isConnected();
    }

    public static void disconnect() {
        if (mqttClient != null) {
            try {
                if (mqttClient.isConnected()) {
                    mqttClient.disconnect();
                }
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                mqttClient = null;
            }
        }
    }
}