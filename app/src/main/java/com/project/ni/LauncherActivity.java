package com.project.ni;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

/**
 * LauncherActivity is the true entry point (see AndroidManifest launcher intent-filter).
 * It reads SharedPreferences: if a broker URL was previously saved, it routes the user
 * directly to MainActivity; otherwise it shows LoginActivity.
 *
 * This activity has no layout – it just routes and finishes immediately.
 */
public class LauncherActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SharedPreferences prefs = getSharedPreferences("mqtt_prefs", MODE_PRIVATE);
        String savedBroker = prefs.getString("broker_url", "");

        if (!savedBroker.isEmpty()) {
            // Credentials exist – go straight to main dashboard
            startActivity(new Intent(this, MainActivity.class));
        } else {
            // First launch – show login
            startActivity(new Intent(this, LoginActivity.class));
        }

        // Remove this activity from the back stack so pressing Back on the next
        // screen exits the app cleanly rather than returning here.
        finish();
    }
}
