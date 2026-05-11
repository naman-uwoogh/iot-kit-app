package com.project.ni;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet;

import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final String RELAY_TOPIC = "home/relay/set";
    private static final String CHANNEL_ID = "iot_alerts";
    private static final int NOTIF_THRESHOLD_ID = 1001;
    private static final int NOTIF_CO2_ID = 1002;
    private static final int POST_NOTIF_REQUEST_CODE = 200;

    // Auto-relay cooldown: 10 seconds between repeated triggers
    private static final long RELAY_COOLDOWN_MS = 10_000;
    private long lastRelayTriggerTime = 0;


    // Sensor value holders
    private double currentTemp = Double.NaN;
    private double currentHumidity = Double.NaN;
    private double currentCO2 = Double.NaN;

    // UI references
    private TextView tvTemperature;
    private TextView tvHumidity;
    private TextView tvCO2;
    private Button btnRelayOn;
    private Button btnStartRecording;
    private Button btnStopRecording;
    private LineChart lineChart;

    // Chart data – keep only last 5 readings
    private final List<Entry> tempEntries = new ArrayList<>();
    private int readingIndex = 0;

    // CSV recording state
    private boolean isRecording = false;
    private final List<String[]> recordedRows = new ArrayList<>();

    // MQTT
    private MqttService mqttService;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        createNotificationChannel();
        requestNotificationPermission();
        setupChart();
        setupMqtt();
        setupButtons();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // UI binding
    // ─────────────────────────────────────────────────────────────────────────

    private void bindViews() {
        tvTemperature = findViewById(R.id.tv_temperature);
        tvHumidity = findViewById(R.id.tv_humidity);
        tvCO2 = findViewById(R.id.tv_co2);
        btnRelayOn = findViewById(R.id.btn_relay_on);
        btnStartRecording = findViewById(R.id.btn_start_recording);
        btnStopRecording = findViewById(R.id.btn_stop_recording);
        lineChart = findViewById(R.id.line_chart);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Chart setup
    // ─────────────────────────────────────────────────────────────────────────

    private void setupChart() {
        lineChart.getDescription().setEnabled(false);
        lineChart.setTouchEnabled(true);
        lineChart.setDragEnabled(true);
        lineChart.setScaleEnabled(false);
        lineChart.getLegend().setEnabled(true);
        lineChart.setDrawGridBackground(false);
        lineChart.animateX(300);

        // X axis
        XAxis xAxis = lineChart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setDrawGridLines(false);
        xAxis.setGranularity(1f);
        xAxis.setLabelCount(5);

        // Left Y axis — Temperature
        lineChart.getAxisLeft().setDrawGridLines(true);
        lineChart.getAxisLeft().setGridColor(0xFFEEEEEE);
        lineChart.getAxisLeft().setAxisMinimum(0f);

        // Right Y axis — Humidity
        lineChart.getAxisRight().setEnabled(true);
        lineChart.getAxisRight().setDrawGridLines(false);
        lineChart.getAxisRight().setAxisMinimum(0f);
        lineChart.getAxisRight().setAxisMaximum(100f);

        // Temperature dataset
        LineDataSet tempSet = new LineDataSet(new ArrayList<>(), "Temp (°C)");
        tempSet.setColor(0xFF1976D2);
        tempSet.setCircleColor(0xFF1976D2);
        tempSet.setLineWidth(2f);
        tempSet.setCircleRadius(3f);
        tempSet.setDrawValues(false);
        tempSet.setMode(LineDataSet.Mode.HORIZONTAL_BEZIER); // smooth, no overshoot
        tempSet.setCubicIntensity(0.2f);
        tempSet.setAxisDependency(YAxis.AxisDependency.LEFT);

        // Humidity dataset
        LineDataSet humSet = new LineDataSet(new ArrayList<>(), "Humidity (%)");
        humSet.setColor(0xFF43A047);
        humSet.setCircleColor(0xFF43A047);
        humSet.setLineWidth(2f);
        humSet.setCircleRadius(3f);
        humSet.setDrawValues(false);
        humSet.setMode(LineDataSet.Mode.HORIZONTAL_BEZIER); // smooth, no overshoot
        humSet.setCubicIntensity(0.2f);
        humSet.setAxisDependency(YAxis.AxisDependency.RIGHT);

        LineData lineData = new LineData(tempSet, humSet);
        lineChart.setData(lineData);
        lineChart.invalidate();
    }

    private void updateChart(float tempValue, float humValue) {
        LineData data = lineChart.getData();
        if (data == null) return;

        ILineDataSet tempSet = data.getDataSetByIndex(0);
        ILineDataSet humSet  = data.getDataSetByIndex(1);
        if (tempSet == null || humSet == null) return;

        // Add new entries
        tempSet.addEntry(new Entry(tempSet.getEntryCount(), tempValue));
        humSet.addEntry(new Entry(humSet.getEntryCount(), humValue));

        // Keep only last 10 readings
        if (tempSet.getEntryCount() > 10) {
            tempSet.removeFirst();
            humSet.removeFirst();
        }

        // Reindex X values so chart stays left-aligned
        for (int i = 0; i < tempSet.getEntryCount(); i++) {
            tempSet.getEntryForIndex(i).setX(i);
            humSet.getEntryForIndex(i).setX(i);
        }

        data.notifyDataChanged();
        lineChart.notifyDataSetChanged();
        lineChart.setVisibleXRangeMaximum(10);
        lineChart.moveViewToX(tempSet.getEntryCount());
        lineChart.invalidate();
    }
    private void updateChart(float tempValue) {
        tempEntries.add(new Entry(readingIndex++, tempValue));

        // Keep only last 5
        if (tempEntries.size() > 5) {
            tempEntries.remove(0);
        }

        // Rebuild entries with sequential X so the chart always looks clean
        List<Entry> reindexed = new ArrayList<>();
        for (int i = 0; i < tempEntries.size(); i++) {
            reindexed.add(new Entry(i, tempEntries.get(i).getY()));
        }

        LineDataSet dataSet = new LineDataSet(reindexed, "Temperature (°C)");
        dataSet.setColor(0xFF1976D2);
        dataSet.setCircleColor(0xFF1976D2);
        dataSet.setLineWidth(2f);
        dataSet.setCircleRadius(4f);
        dataSet.setDrawValues(true);
        dataSet.setValueTextSize(10f);
        dataSet.setMode(LineDataSet.Mode.CUBIC_BEZIER);

        lineChart.setData(new LineData(dataSet));
        lineChart.notifyDataSetChanged();
        lineChart.invalidate();
    }

    private void setupMqtt() {
        if (MqttHelper.isConnected()) {
            // Already connected — just set callback and subscribe
            setCallbackAndSubscribe();
            return;
        }

        // Not connected — reconnect using saved credentials
        Toast.makeText(this, "Reconnecting...", Toast.LENGTH_SHORT).show();

        SharedPreferences prefs = getSharedPreferences("mqtt_prefs", MODE_PRIVATE);
        String brokerUrl = prefs.getString("broker_url", "");
        String deviceId  = prefs.getString("device_id", "");

        if (brokerUrl.isEmpty()) {
            // No saved credentials — send back to login
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        // Fix URL scheme
        if (brokerUrl.contains("hivemq.cloud")) {
            if (!brokerUrl.startsWith("ssl://")) brokerUrl = "ssl://" + brokerUrl;
            if (!brokerUrl.contains(":8883"))   brokerUrl = brokerUrl + ":8883";
        } else {
            if (!brokerUrl.startsWith("tcp://")) brokerUrl = "tcp://" + brokerUrl;
            if (!brokerUrl.contains(":1883"))    brokerUrl = brokerUrl + ":1883";
        }

        final String finalBrokerUrl = brokerUrl;

        MqttService mqttService = new MqttService(this);
        mqttService.setCallback(new MqttService.MqttConnectionCallback() {

            @Override
            public void onConnected() {
                Toast.makeText(MainActivity.this,
                        "Reconnected!", Toast.LENGTH_SHORT).show();
                setCallbackAndSubscribe();
            }

            @Override
            public void onConnectionFailed(String reason) {
                Toast.makeText(MainActivity.this,
                        "Reconnect failed: " + reason,
                        Toast.LENGTH_LONG).show();
            }

            @Override
            public void onMessageReceived(String topic, String payload) {
                handleIncomingMessage(topic, payload);
            }
        });

        // Use hardcoded credentials same as LoginActivity
        mqttService.connect(finalBrokerUrl,
                LoginActivity.MQTT_USERNAME,
                LoginActivity.MQTT_PASSWORD,
                deviceId);
    }



    /**
     * Set a raw MqttCallback on the already-connected client so MainActivity
     * receives incoming sensor messages without going through MqttService again.
     */
    private void setCallbackAndSubscribe() {
        if (!MqttHelper.isConnected()) return;

        MqttHelper.getClient().setCallback(new MqttCallback() {
            @Override
            public void connectionLost(Throwable cause) {
                Log.w(TAG, "Connection lost");
            }

            @Override
            public void messageArrived(String topic, MqttMessage message) {
                String payload = new String(message.getPayload());
                Log.d(TAG, "Message arrived: " + payload);
                runOnUiThread(() -> handleIncomingMessage(topic, payload));
            }

            @Override
            public void deliveryComplete(IMqttDeliveryToken token) {}
        });

        new Thread(() -> {
            try {
                String deviceId = getSharedPreferences("mqtt_prefs", MODE_PRIVATE)
                        .getString("device_id", "");

                String topic = deviceId.isEmpty() ?
                        "home/sensors/#" :
                        "home/sensors/" + deviceId;

                try {
                    MqttHelper.getClient().unsubscribe(topic);
                } catch (Exception ignored) {}

                Thread.sleep(500);

                MqttHelper.getClient().subscribe(topic, 0);
                Log.i(TAG, "Subscribed to: " + topic);

                runOnUiThread(() ->
                        Toast.makeText(MainActivity.this,
                                "Listening: " + topic,
                                Toast.LENGTH_LONG).show());

            } catch (Exception e) {
                Log.e(TAG, "Subscribe error: " + e.getMessage());
            }
        }).start();
    }


//    private void attachMqttCallback() {
//        if (!MqttHelper.isConnected()) {
//            Toast.makeText(this,"MQTT not connected",Toast.LENGTH_SHORT).show();
//            return;
//        }
//
//
//        MqttHelper.getClient().setCallback(new MqttCallback() {
//
//            @Override
//            public void connectionLost(Throwable cause) {
//                Log.w(TAG, "Connection lost");
//            }
//
//            @Override
//            public void messageArrived(String topic, MqttMessage msg) {
//                String payload = new String(msg.getPayload());
//                //new Handler(Looper.getMainLooper()).post(() -> handleIncomingMessage(topic, payload));
//                Log.d(TAG,"Message arrived: " + payload);
//                runOnUiThread(() -> handleIncomingMessage(topic,payload));
//            }
//
//            @Override
//            public void deliveryComplete(IMqttDeliveryToken token) {}
//        });
//
//        // Re-subscribe on the main thread after a short delay
//        new Handler(Looper.getMainLooper()).postDelayed(() -> {
////            if (!MqttHelper.isConnected()) {
////                Toast.makeText(this, "Subscription failed: not connected", Toast.LENGTH_SHORT).show();
////                return;
////            }
//            try {
//                String deviceID = getSharedPreferences("mqtt_prefs",MODE_PRIVATE).getString("device_ID","");
//                String topic = deviceID.isEmpty() ?
//                        "home/sensors/#":"home/sensors/" + deviceID;
//
//                MqttHelper.getClient().subscribe(topic, 0);
//                Log.i(TAG, "Resubscribed to: " + topic);
//                Toast.makeText(MainActivity.this,"listening to: "+topic, Toast.LENGTH_LONG).show();
//            } catch (Exception e) {
//                Toast.makeText(this, "Subscription failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
//                Toast.makeText(MainActivity.this, "Subscribe failed: " + e.getMessage(),Toast.LENGTH_SHORT).show();
//            }
//        }, 800);
//    }

    // ─────────────────────────────────────────────────────────────────────────
    // Incoming message processing
    // ─────────────────────────────────────────────────────────────────────────

    private void handleIncomingMessage(String topic, String payload) {
        if (!topic.startsWith("home/sensors")) return;

        try {
            JSONObject json = new JSONObject(payload);

            double temp     = json.optDouble("temp", Double.NaN);
            double humidity = json.optDouble("hum", Double.NaN);
            double co2      = json.optDouble("CO2", Double.NaN);

            currentTemp     = temp;
            currentHumidity = humidity;
            currentCO2      = co2;

            // Update TextViews
            tvTemperature.setText(!Double.isNaN(temp) ?
                    String.format(Locale.US, "Temperature: %.1f °C", temp) :
                    "Temperature: --");

            tvHumidity.setText(!Double.isNaN(humidity) ?
                    String.format(Locale.US, "Humidity: %.1f %%", humidity) :
                    "Humidity: --");

            // CO2 guard: > 1200 → sensor error
            if (!Double.isNaN(co2) && co2 > 1200) {
                tvCO2.setText("CO2: Sensor Error");
                sendNotification(NOTIF_CO2_ID, "CO2 Sensor Error",
                        "CO2 reading " + (int) co2 + " ppm is out of range.");
            } else {
                tvCO2.setText(!Double.isNaN(co2) ?
                        String.format(Locale.US, "CO2: %.0f ppm", co2) :
                        "CO2: --");
            }

            // Update chart
            if (!Double.isNaN(temp) && !Double.isNaN(humidity)) {
                updateChart((float) temp, (float) humidity);
            }

            // Check thresholds → possible auto relay + notification
            checkThresholds(temp, humidity);

            // Record row if recording is active
            if (isRecording) {
                recordedRows.add(new String[]{
                        Double.isNaN(temp)     ? "" : String.format(Locale.US, "%.1f", temp),
                        Double.isNaN(humidity) ? "" : String.format(Locale.US, "%.1f", humidity),
                        Double.isNaN(co2)      ? "" : String.format(Locale.US, "%.0f", co2)
                });
            }

        } catch (JSONException e) {
            Log.e(TAG, "JSON parse error: " + e.getMessage());
            Toast.makeText(this, "Bad JSON payload", Toast.LENGTH_SHORT).show();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Relay logic
    // ─────────────────────────────────────────────────────────────────────────

    private void checkThresholds(double temp, double humidity) {
        boolean tempTrigger     = !Double.isNaN(temp) && temp > 30.0;
        boolean humidityTrigger = !Double.isNaN(humidity) && humidity < 70.0;

        if (tempTrigger || humidityTrigger) {
            // Notify user
            String reason = tempTrigger ? "Temperature " + String.format(Locale.US, "%.1f", temp) + "°C > 30°C"
                    : "Humidity " + String.format(Locale.US, "%.1f", humidity) + "% < 70%";
            sendNotification(NOTIF_THRESHOLD_ID, "Sensor Threshold Crossed", reason);

            long now = System.currentTimeMillis();
            if (now - lastRelayTriggerTime >= RELAY_COOLDOWN_MS) {
                lastRelayTriggerTime = now;
                triggerRelay();
            }
        }
    }

    private void triggerRelay() {
        if (!MqttHelper.isConnected()) {
            Toast.makeText(this, "MQTT not connected", Toast.LENGTH_SHORT).show();
            return;
        }
        MqttService.publish(RELAY_TOPIC, "ON");
        Log.i(TAG, "Relay ON published");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Button handlers
    // ─────────────────────────────────────────────────────────────────────────

    private void setupButtons() {
        btnRelayOn.setOnClickListener(v -> {
            if (!MqttHelper.isConnected()) {
                Toast.makeText(this, "MQTT not connected", Toast.LENGTH_SHORT).show();
                return;
            }
            triggerRelay();
            Toast.makeText(this, "Relay ON sent", Toast.LENGTH_SHORT).show();
        });

        btnStartRecording.setOnClickListener(v -> {
            if (isRecording) {
                Toast.makeText(this, "Already recording", Toast.LENGTH_SHORT).show();
                return;
            }
            recordedRows.clear();
            isRecording = true;
            btnStartRecording.setEnabled(false);
            btnStopRecording.setEnabled(true);
            Toast.makeText(this, "Recording started", Toast.LENGTH_SHORT).show();
        });

        btnStopRecording.setOnClickListener(v -> {
            if (!isRecording) {
                Toast.makeText(this, "Not recording", Toast.LENGTH_SHORT).show();
                return;
            }
            isRecording = false;
            btnStartRecording.setEnabled(true);
            btnStopRecording.setEnabled(false);
            saveCSV();
        });

        // Initial button state
        btnStopRecording.setEnabled(false);
        Button btnRelogin = findViewById(R.id.btn_relogin);
        btnRelogin.setOnClickListener(v -> {
            MqttHelper.disconnect();
            startActivity(new Intent(MainActivity.this, LoginActivity.class));
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CSV export
    // ─────────────────────────────────────────────────────────────────────────

    private void saveCSV() {
        if (recordedRows.isEmpty()) {
            Toast.makeText(this, "No data to save", Toast.LENGTH_SHORT).show();
            return;
        }

        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String fileName  = "sensor_data_" + timestamp + ".csv";
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME,fileName);
        values.put(MediaStore.Downloads.MIME_TYPE,"text/csv");
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS);

        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values
        );
        if(uri == null){
            Toast.makeText(this,"Failed to create file", Toast.LENGTH_SHORT).show();
        }


        try (OutputStream os = getContentResolver().openOutputStream(uri);
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(os))) {
            writer.write("Temp,Humidity,CO2");
            writer.newLine();
            for (String[] row : recordedRows) {
                writer.write(row[0] + "," + row[1] + "," + row[2]);
                writer.newLine();
            }
            Toast.makeText(this, "Saved to Documents/: " + fileName, Toast.LENGTH_LONG).show();
           // Log.i(TAG, "CSV saved : " + file.getAbsolutePath());
        } catch (IOException e) {
            Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            Log.e(TAG, "CSV save error: " + e.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Notifications
    // ─────────────────────────────────────────────────────────────────────────

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "IoT Alerts",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Sensor threshold and error alerts");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        POST_NOTIF_REQUEST_CODE);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == POST_NOTIF_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Log.i(TAG, "POST_NOTIFICATIONS permission granted");
            } else {
                Log.w(TAG, "POST_NOTIFICATIONS permission denied");
            }
        }
    }

    private void sendNotification(int notificationId, String title, String text) {
        // Check permission for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "Cannot send notification – POST_NOTIFICATIONS not granted");
                return;
            }
        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true);

        NotificationManagerCompat notificationManager = NotificationManagerCompat.from(this);
        notificationManager.notify(notificationId, builder.build());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Don't disconnect here – the user may rotate the screen.
        // Call MqttHelper.disconnect() from a dedicated "Logout" action instead.
    }
}
