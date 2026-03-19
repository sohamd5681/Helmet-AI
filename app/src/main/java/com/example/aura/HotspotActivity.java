package com.example.aura;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class HotspotActivity extends AppCompatActivity {

    private static final String TAG = "HotspotActivity";
    private EditText etSsid, etPass;
    private Button btnConnect;
    private SharedPreferences sharedPreferences;

    private static final String PREF_NAME = "FridayPrefs";
    private static final String KEY_WIFI_SSID = "wifi_ssid";
    private static final String KEY_WIFI_PASS = "wifi_pass";
    private static final String KEY_HOTSPOT_SENT = "hotspot_info_sent";
    private static final String KEY_ESP_IP = "esp_ip_address";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sharedPreferences = getSharedPreferences(PREF_NAME, MODE_PRIVATE);

        // Check if already sent
        if (sharedPreferences.getBoolean(KEY_HOTSPOT_SENT, false)) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_hotspot);

        etSsid = findViewById(R.id.etHotspotSsid);
        etPass = findViewById(R.id.etHotspotPassword);
        btnConnect = findViewById(R.id.btnConnect);

        // Pre-fill if exists
        etSsid.setText(sharedPreferences.getString(KEY_WIFI_SSID, ""));
        etPass.setText(sharedPreferences.getString(KEY_WIFI_PASS, ""));

        btnConnect.setOnClickListener(v -> sendWifiConfigToEsp());
    }

    private void sendWifiConfigToEsp() {
        String ssid = etSsid.getText().toString().trim();
        String pass = etPass.getText().toString().trim();

        if (ssid.isEmpty()) {
            Toast.makeText(this, "Please enter Hotspot Name", Toast.LENGTH_SHORT).show();
            return;
        }

        sharedPreferences.edit()
                .putString(KEY_WIFI_SSID, ssid)
                .putString(KEY_WIFI_PASS, pass)
                .apply();

        // ESP32 default SoftAP IP is usually 192.168.4.1
        // In the first time connection, we assume the user is connected to the ESP32's
        // AP
        final String targetIp = sharedPreferences.getString(KEY_ESP_IP, "192.168.4.1");

        new Thread(() -> {
            try {
                String encodedSsid = java.net.URLEncoder.encode(ssid, "UTF-8");
                String encodedPass = java.net.URLEncoder.encode(pass, "UTF-8");
                String postData = "ssid=" + encodedSsid + "&pass=" + encodedPass;

                URL url = new URL("http://" + targetIp + "/setting");
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");

                java.io.OutputStream os = connection.getOutputStream();
                os.write(postData.getBytes("UTF-8"));
                os.flush();
                os.close();

                int responseCode = connection.getResponseCode();

                if (responseCode == HttpURLConnection.HTTP_OK) {
                    runOnUiThread(() -> {
                        Toast.makeText(HotspotActivity.this, "Config Sent! Redirecting...", Toast.LENGTH_SHORT).show();
                        sharedPreferences.edit().putBoolean(KEY_HOTSPOT_SENT, true).apply();
                        startActivity(new Intent(HotspotActivity.this, MainActivity.class));
                        finish();
                    });
                } else {
                    runOnUiThread(() -> Toast
                            .makeText(HotspotActivity.this, "Failed: HTTP " + responseCode, Toast.LENGTH_LONG).show());
                }
                connection.disconnect();

            } catch (Exception e) {
                Log.e(TAG, "Error: " + e.getMessage());
                runOnUiThread(() -> Toast
                        .makeText(HotspotActivity.this,
                                "Connection Error: " + e.getMessage()
                                        + "\nMake sure you are connected to the Helmet Wi-Fi",
                                Toast.LENGTH_LONG)
                        .show());
            }
        }).start();
    }
}
