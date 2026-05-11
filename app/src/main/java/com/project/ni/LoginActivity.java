package com.project.ni;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/**
 * LoginActivity lets the user enter broker credentials and connects to MQTT.
 * On success it saves the credentials to SharedPreferences and opens MainActivity.
 */
public class LoginActivity extends AppCompatActivity {

    private EditText etBrokerUrl;
    private EditText etUsername;
    private EditText etPassword;
    private EditText etDeviceID;
    private Button btnConnect;
    private ProgressBar progressBar;

    private MqttService mqttService;

    static final String MQTT_USERNAME = "Admin123";
    static final String MQTT_PASSWORD = "Admin123";

    private static final String PREFS_NAME = "mqtt_prefs";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        etBrokerUrl = findViewById(R.id.et_broker_url);
        etUsername  = findViewById(R.id.et_username);
        etPassword  = findViewById(R.id.et_password);
        etDeviceID  = findViewById(R.id.et_device_id);
        btnConnect  = findViewById(R.id.btn_connect);
        progressBar = findViewById(R.id.progress_bar);

        // Restore previously saved values
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        etBrokerUrl.setText(prefs.getString("broker_url", ""));
        etUsername.setText(prefs.getString("username", "Admin123"));
        etPassword.setText(prefs.getString("password", "Admin123"));
        etDeviceID.setText(prefs.getString("device_id",""));

        mqttService = new MqttService(getApplicationContext());
        mqttService.setCallback(new MqttService.MqttConnectionCallback() {
            @Override
            public void onConnected() {
                progressBar.setVisibility(View.GONE);
                btnConnect.setEnabled(true);

                // Save credentials so LauncherActivity can skip login next time
                SharedPreferences.Editor editor = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit();
                editor.putString("broker_url", etBrokerUrl.getText().toString().trim());
                editor.putString("username",   etUsername.getText().toString().trim());
                editor.putString("password",   etPassword.getText().toString().trim());
                editor.putString("device_id",etDeviceID.getText().toString().trim());
                editor.apply();

                Toast.makeText(LoginActivity.this, "Connected!", Toast.LENGTH_SHORT).show();
                startActivity(new Intent(LoginActivity.this, MainActivity.class));
                finish();
            }

            @Override
            public void onConnectionFailed(String reason) {
                progressBar.setVisibility(View.GONE);
                btnConnect.setEnabled(true);
                Toast.makeText(LoginActivity.this,
                        "Connection failed: " + reason, Toast.LENGTH_LONG).show();
            }

            @Override
            public void onMessageReceived(String topic, String payload) {
                // Not expected during login; ignore
            }
        });

        btnConnect.setOnClickListener(v -> {
            String brokerUrl = etBrokerUrl.getText().toString().trim();
            if (brokerUrl.isEmpty()) {
                etBrokerUrl.setError("Broker URL is required");
                return;
            }
            if (!brokerUrl.startsWith("tcp://") && !brokerUrl.startsWith("ssl://")){
                brokerUrl = "ssl://" + brokerUrl;
                brokerUrl = brokerUrl + ":8883";
            }// jab hive chorna to ssl ko tcp aur 1883 krna

            btnConnect.setEnabled(false);
            progressBar.setVisibility(View.VISIBLE);

            String username = etUsername.getText().toString().trim();
            String password = etPassword.getText().toString().trim();
            String device = etDeviceID.getText().toString().trim();
            mqttService.connect(brokerUrl, username, password, device);
        });
    }
}
