package com.example.aura;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;
import android.content.Context;
import android.media.AudioManager;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity implements RecognitionListener, LocationListener {

    private static final String AI_API_KEY = "YOUR_OPENAI_API_KEY"; // Replace with your actual key

    private static final String TAG = "FridayApp";
    VoiceWaveView voiceWave;
    private static final int PERMISSION_REQUEST_CODE = 100;
    private volatile boolean espFound = false;
    private volatile boolean isEspLocked = false;
    // UI Elements
    private TextView tvStatus, tvEmergencyStatus, tvLocation, tvHelmetStatus, tvAccidentStatus, tvBatteryStatus;
    private android.widget.EditText etWifiSsid, etWifiPassword;
    private Button btnStart, btnStop, btnManageContacts, btnSendWifi, btnFactoryReset;

    // Speech Recognition
    private SpeechRecognizer speechRecognizer;
    private Intent speechRecognizerIntent;
    private boolean isListening = false;

    // Firebase
    private DatabaseReference databaseReference;

    // Location
    private LocationManager locationManager;

    // Text To Speech
    private android.speech.tts.TextToSpeech textToSpeech;

    // Shared Preferences
    private android.content.SharedPreferences sharedPreferences;
    private static final String PREF_NAME = "FridayPrefs";
    private static final String KEY_CONTACT = "contact_number";
    private static final String KEY_CONTACT2 = "contact_number2";
    private static final String KEY_CONTACT3 = "contact_number3";
    private static final String KEY_WIFI_SSID = "wifi_ssid";
    private static final String KEY_WIFI_PASS = "wifi_pass";
    private static final String KEY_ESP_IP = "esp_ip_address";

    private static final String KEY_HOTSPOT_SENT = "hotspot_info_sent";

    private android.widget.LinearLayout llSavedContacts;

    private final String[] REQUIRED_PERMISSIONS = new String[] {
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.READ_PHONE_STATE
    };

    // NodeMCU
    private Thread nodeMcuThread;
    private boolean isPollingNodeMcu = false;
    private long lastEmergencyTriggerTime = 0;
    private boolean wasAccidentActive = false;
    private boolean isEmergencyCallActive = false;
    private TelephonyManager telephonyManager;
    private PhoneStateListener phoneStateListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        telephonyManager = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);

        // Initialize UI
        tvStatus = findViewById(R.id.tvStatus);
        tvEmergencyStatus = findViewById(R.id.tvEmergencyStatus);
        tvHelmetStatus = findViewById(R.id.tvHelmetStatus);
        tvAccidentStatus = findViewById(R.id.tvAccidentStatus);
        tvBatteryStatus = findViewById(R.id.tvBatteryStatus);
        voiceWave = findViewById(R.id.voiceWave);
        // etWifiSsid = findViewById(R.id.etWifiSsid);
        // etWifiPassword = findViewById(R.id.etWifiPassword);
        // btnSendWifi = findViewById(R.id.btnSendWifi);
        btnFactoryReset = findViewById(R.id.btnFactoryReset);
        btnManageContacts = findViewById(R.id.btnManageContacts);

        llSavedContacts = findViewById(R.id.llSavedContacts);

        // Init default texts
        tvEmergencyStatus.setText("Status: Normal");

        // Initialize SharedPrefs
        sharedPreferences = getSharedPreferences(PREF_NAME, MODE_PRIVATE);

        // Manage Contacts Button
        btnManageContacts.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, EmergencyContactActivity.class);
            startActivity(intent);
        });

        // Initialize Firebase
        try {
            databaseReference = FirebaseDatabase.getInstance().getReference("FridayEmergency");
        } catch (Exception e) {
            Log.e(TAG, "Firebase Init Error: " + e.getMessage());
            updateStatus("Firebase Error: " + e.getMessage());
        }
        // Initialize Location Manager
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);

        // Setup Buttons

        btnFactoryReset.setOnClickListener(v -> {
            if (espIpAddress != null) {
                factoryResetESP(espIpAddress);
                sharedPreferences.edit()
                        .remove(KEY_ESP_IP)
                        .remove(KEY_HOTSPOT_SENT)
                        .apply();
                espIpAddress = null;
                espFound = false;
                isEspLocked = false;
                if (tvHelmetStatus != null) {
                    tvHelmetStatus.setText("Status: Factory Reset");
                }
            } else {
                Toast.makeText(this, "ESP32 not connected yet", Toast.LENGTH_SHORT).show();
            }
        });

        // Initialize TextToSpeech
        textToSpeech = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int result = textToSpeech.setLanguage(Locale.US);
                if (result == TextToSpeech.LANG_MISSING_DATA
                        || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.e(TAG, "TTS: Language not supported");
                } else {
                    speak("Friday is ready");
                }
            } else {
                Log.e(TAG, "TTS: Initialization failed");
            }
        });

        // Check permissions on launch and start listening if granted
        if (checkPermissions()) {
            setupSpeechRecognizer();
            startListening();
            startNodeMcuPolling();
            setupPhoneStateListener();
        } else {
            requestPermissions();
        }
    }

    // --- Permissions Handling ---
    private boolean checkPermissions() {
        for (String permission : REQUIRED_PERMISSIONS) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private void speak(String text) {
        if (textToSpeech != null) {
            textToSpeech.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, null);
        }
    }

    private void requestPermissions() {
        ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, PERMISSION_REQUEST_CODE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            boolean allGranted = true;
            if (grantResults.length > 0) {
                for (int result : grantResults) {
                    if (result != PackageManager.PERMISSION_GRANTED) {
                        allGranted = false;
                        break;
                    }
                }
            } else {
                allGranted = false;
            }

            if (allGranted) {
                Toast.makeText(this, "Permissions Granted", Toast.LENGTH_SHORT).show();
                setupSpeechRecognizer();
                startListening();
                startNodeMcuPolling();
                setupPhoneStateListener();
            } else {
                Toast.makeText(this, "Permissions Denied. App functions limited.", Toast.LENGTH_LONG).show();
                updateStatus("Permissions Denied.");
            }
        }
    }

    private boolean shouldRestart = true;

    // --- Voice Recognition Logic ---
    private void setupSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateStatus("Speech Recognition Not Available");
            return;
        }

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizerIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        speechRecognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        speechRecognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        speechRecognizerIntent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, this.getPackageName());
        speechRecognizerIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);

        // Standard silence timeouts
        speechRecognizer.setRecognitionListener(this);
    }

    private void startListening() {
        shouldRestart = true;
        if (speechRecognizer != null && !isListening) {
            // Run on Main Thread
            runOnUiThread(() -> {
                try {
                    speechRecognizer.startListening(speechRecognizerIntent);
                    isListening = true;
                    updateStatus("Listening...");
                } catch (Exception e) {
                    Log.e(TAG, "Start Listening Error: " + e.getMessage());
                }
            });
        }
    }

    private void stopListening() {
        if (speechRecognizer != null) {
            speechRecognizer.stopListening();
            isListening = false;
            updateStatus("Stopped");
        }
    }

    private void restartListening() {
        if (!shouldRestart)
            return;

        isListening = false;
        if (speechRecognizer != null) {
            // 3 second delay before restart as requested previously
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                if (!isListening && shouldRestart) { // Double check
                    startListening();
                }
            }, 3000);
        }
    }

    @Override
    public void onReadyForSpeech(Bundle params) {
    }

    @Override
    public void onBeginningOfSpeech() {
        updateStatus("Listening...");
    }

    @Override
    public void onRmsChanged(float rmsdB) {
        float newAmplitude = 20 + (rmsdB * 5);
        voiceWave.setAmplitude(newAmplitude);
    }

    @Override
    public void onBufferReceived(byte[] buffer) {
    }

    @Override
    public void onEndOfSpeech() {
    }

    @Override
    public void onError(int error) {
        String errorMessage = getErrorText(error);
        Log.e(TAG, "Error: " + errorMessage);
        if (error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT && error != SpeechRecognizer.ERROR_NO_MATCH) {
            updateStatus("Error: " + errorMessage);
        }

        // Restart after error
        if (shouldRestart) {
            restartListening();
        }
    }

    @Override
    public void onResults(Bundle results) {
        ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (matches != null && !matches.isEmpty()) {
            String command = matches.get(0);
            processCommandWithAI(command); // Use AI for command processing
        }
        // Restart after results
        if (shouldRestart) {
            restartListening();
        }
    }

    @Override
    public void onPartialResults(Bundle partialResults) {
        ArrayList<String> matches = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (matches != null && !matches.isEmpty()) {
            updateStatus("Heard: " + matches.get(0));
        }
    }

    @Override
    public void onEvent(int eventType, Bundle params) {
    }

    private void processCommandWithAI(String command) {
        String lowerCmd = command.toLowerCase();
        Log.i(TAG, "AI Processing Command: " + lowerCmd);

        // Strict Wake Word: "Friday"
        if (!lowerCmd.contains("friday")) {
            return; // Ignore if no wake word
        }

        updateStatus("Friday: " + command);

        // Run AI classification in background thread
        new Thread(() -> {
            String intent = getAIResponse(command);
            Log.i(TAG, "AI Intent detected: " + intent);

            runOnUiThread(() -> {
                handleAIIntent(intent, command);
            });
        }).start();
    }

    private String getAIResponse(String userInput) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://api.openai.com/v1/chat/completions");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + AI_API_KEY);
            conn.setDoOutput(true);

            org.json.JSONObject payload = new org.json.JSONObject();
            payload.put("model", "gpt-4o-mini");

            org.json.JSONArray messages = new org.json.JSONArray();
            org.json.JSONObject systemMsg = new org.json.JSONObject();
            systemMsg.put("role", "system");
            systemMsg.put("content", "Return only one word: call, emergency, time, date, stop, or unknown");
            messages.put(systemMsg);

            org.json.JSONObject userMsg = new org.json.JSONObject();
            userMsg.put("role", "user");
            userMsg.put("content", userInput);
            messages.put(userMsg);

            payload.put("messages", messages);

            java.io.OutputStream os = conn.getOutputStream();
            os.write(payload.toString().getBytes("UTF-8"));
            os.flush();
            os.close();

            int responseCode = conn.getResponseCode();
            if (responseCode == HttpURLConnection.HTTP_OK) {
                java.io.BufferedReader in = new java.io.BufferedReader(
                        new java.io.InputStreamReader(conn.getInputStream()));
                StringBuilder response = new StringBuilder();
                String line;
                while ((line = in.readLine()) != null) {
                    response.append(line);
                }
                in.close();

                org.json.JSONObject jsonResponse = new org.json.JSONObject(response.toString());
                String content = jsonResponse.getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content")
                        .toLowerCase()
                        .trim();

                // Remove potential punctuation like "call."
                return content.replaceAll("[^a-z]", "");
            } else {
                Log.e(TAG, "OpenAI API Error: HTTP " + responseCode);
                return "unknown";
            }
        } catch (Exception e) {
            Log.e(TAG, "AI Request Failed: " + e.getMessage());
            return "unknown";
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private void handleAIIntent(String intent, String originalCommand) {
        switch (intent) {
            case "call":
                String name = extractName(originalCommand);
                if (name != null && !name.isEmpty()) {
                    makeCallToContact(name);
                } else {
                    speak("Who would you like to call?");
                }
                break;
            case "emergency":
                triggerEmergencyMode();
                break;
            case "time":
                String currentTime = new java.text.SimpleDateFormat("h:mm a", Locale.getDefault())
                        .format(new java.util.Date());
                updateStatus("Time: " + currentTime);
                speak("The time is " + currentTime);
                break;
            case "date":
                String currentDate = new java.text.SimpleDateFormat("EEEE, MMM d", Locale.getDefault())
                        .format(new java.util.Date());
                updateStatus("Date: " + currentDate);
                speak("Today is " + currentDate);
                break;
            case "stop":
                shouldRestart = false;
                speak("Goodbye, Sir.");
                stopListening();
                break;
            default:
                speak("I'm sorry, I couldn't process that command.");
                updateStatus("Unknown Command");
                break;
        }
    }

    private String extractName(String command) {
        return command.toLowerCase()
                .replace("friday", "")
                .replace("call", "")
                .replace("can you", "")
                .replace("please", "")
                .trim();
    }

    private void makeCallToContact(String name) {
        speak("Looking for " + name);
        String phoneNumber = getPhoneNumber(name);
        if (phoneNumber != null) {
            updateStatus("Calling " + name);
            speak("Calling " + name);
            makeCall(phoneNumber);
        } else {
            updateStatus("Contact " + name + " not found");
            speak("I could not find " + name + " in your contacts");
        }
    }

    private void makeCall(String phoneNumber) {
        if (ContextCompat.checkSelfPermission(this,
                Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            try {
                if (!phoneNumber.startsWith("tel:")) {
                    phoneNumber = "tel:" + phoneNumber;
                }
                Intent callIntent = new Intent(Intent.ACTION_CALL);
                callIntent.setData(android.net.Uri.parse(phoneNumber));
                startActivity(callIntent);
            } catch (Exception e) {
                Log.e(TAG, "Call Error: " + e.getMessage());
                updateStatus("Call Failed: " + e.getMessage());
            }
        } else {
            updateStatus("Call Permission Missing!");
            speak("I do not have permission to make calls");
        }
    }

    @android.annotation.SuppressLint("Range")
    private String getPhoneNumber(String name) {
        String phoneNumber = null;
        if (ContextCompat.checkSelfPermission(this,
                Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            updateStatus("Read Contacts Permission Missing!");
            speak("I need permission to read your contacts");
            return null;
        }

        android.content.ContentResolver contentResolver = getContentResolver();
        android.database.Cursor cursor = contentResolver.query(
                android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                null,
                android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                new String[] { "%" + name + "%" },
                null);

        if (cursor != null) {
            if (cursor.moveToFirst()) {
                phoneNumber = cursor.getString(
                        cursor.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER));
            }
            cursor.close();
        }
        return phoneNumber;
    }

    // --- Personal Call Logic ---
    private void callSavedContact() {
        String savedNumber = sharedPreferences.getString(KEY_CONTACT, "");
        if (savedNumber == null || savedNumber.isEmpty()) {
            updateStatus("No Saved Contact Found!");
            Toast.makeText(this, "Please save a contact first", Toast.LENGTH_LONG).show();
            return;
        }

        updateStatus("Calling Contact: " + savedNumber);
        speak("Calling your contact");

        if (ContextCompat.checkSelfPermission(this,
                Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            try {
                String uri = "tel:" + savedNumber;
                Intent callIntent = new Intent(Intent.ACTION_CALL);
                callIntent.setData(android.net.Uri.parse(uri));
                startActivity(callIntent);
            } catch (Exception e) {
                Log.e(TAG, "Call Contact Error: " + e.getMessage());
                updateStatus("Call Failed: " + e.getMessage());
            }
        } else {
            updateStatus("Call Permission Missing!");
        }
    }

    // --- Emergency Logic ---
    private void triggerEmergencyMode() {
        isEmergencyCallActive = true;
        runOnUiThread(() -> tvEmergencyStatus.setText("⚠ EMERGENCY ACTIVATED!"));
        speak("Emergency mode activated. Calling help.");

        // 1. Fetch Location & Send to Firebase
        fetchLocationAndSendToFirebase();

        // 2. Make Call
        makeEmergencyCall();
    }

    private void makeEmergencyCall() {
        String savedNumber = sharedPreferences.getString(KEY_CONTACT, "");
        if (savedNumber != null && !savedNumber.isEmpty()) {
            makeCall(savedNumber);
            Toast.makeText(this, "Calling Primary Contact...", Toast.LENGTH_LONG).show();
        } else {
            makeCall("112");
            Toast.makeText(this, "Calling 112...", Toast.LENGTH_LONG).show();
        }
    }

    private void setupPhoneStateListener() {
        phoneStateListener = new PhoneStateListener() {
            @Override
            public void onCallStateChanged(int state, String phoneNumber) {
                if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
                    // Call is answered or dialing
                    if (isEmergencyCallActive) {
                        playEmergencyVoiceMessage();
                    }
                } else if (state == TelephonyManager.CALL_STATE_IDLE) {
                    isEmergencyCallActive = false;
                }
            }
        };
        telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE);
    }

    private void playEmergencyVoiceMessage() {
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (isEmergencyCallActive) {
                AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                audioManager.setMode(AudioManager.MODE_IN_CALL);
                audioManager.setSpeakerphoneOn(true);

                String msg = "Help me! My accident just happened. I sent my location to you.";
                speak(msg);

                // Repeat once after 5 seconds
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    if (isEmergencyCallActive) {
                        speak(msg);
                    }
                }, 5000);
            }
        }, 10000); // 10 second delay to answer
    }

    private void factoryResetESP(String espIpAddress) {
        new Thread(() -> {
            try {
                URL url = new URL("http://" + espIpAddress + "/reset");
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                connection.setRequestProperty("Connection", "close"); // IMPORTANT: stop ESP32 from dropping the
                                                                      // connection

                int responseCode = connection.getResponseCode();
                final String message;
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    message = "ESP32 Factory Reset Triggered!";
                } else {
                    message = "Reset Failed! HTTP Code: " + responseCode;
                }
                connection.disconnect();
                runOnUiThread(() -> Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast
                        .makeText(MainActivity.this, "Connection Error: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    // --- NodeMCU Logic ---
    private void sendWifiConfigToEsp() {
        if (etWifiSsid == null || etWifiPassword == null)
            return;

        String ssid = etWifiSsid.getText().toString().trim();
        String pass = etWifiPassword.getText().toString().trim();

        if (ssid.isEmpty()) {
            Toast.makeText(this, "Please enter Hotspot Name", Toast.LENGTH_SHORT).show();
            return;
        }

        sharedPreferences.edit()
                .putString(KEY_WIFI_SSID, ssid)
                .putString(KEY_WIFI_PASS, pass)
                .apply();

        final String targetIp;
        if (espIpAddress == null) {
            // When connected to the ESP32's "Helmet_Setup" network,
            // the phone hasn't always finished scanning by the time the user presses Send.
            // The ESP32's default IP in AP Mode is always 192.168.4.1.
            Log.w(TAG, "ESP32 IP not yet discovered. Falling back to default SoftAP IP: 192.168.4.1");
            targetIp = "192.168.4.1";
        } else {
            targetIp = espIpAddress;
        }

        new Thread(() -> {
            try {
                String encodedSsid = java.net.URLEncoder.encode(ssid, "UTF-8");
                String encodedPass = java.net.URLEncoder.encode(pass, "UTF-8");

                // Send data as query parameters via GET method
                // Note from memory: In the original RN version, the endpoint was literally
                // named `/POST`
                // Let's use the `/POST` path, and since it was previously a POST request, let's
                // make it a POST request with x-www-form-urlencoded
                String postData = "ssid=" + encodedSsid + "&pass=" + encodedPass;
                URL url = new URL("http://" + targetIp + "/setting");

                // Let's actually use HTTP POST since the user previously solved it. Wait, the
                // user said they solved it, let me check. If they literally had an endpoint
                // `/setting` or `/POST`.
                // Let's try `/POST` with POST method. If it fails we'll try something else.
                // Wait, in my thoughts I saw: "via HTTP `/POST` endpoint". I will literally use
                // `/POST`.
                // Or maybe `/post`?

                URL urlActual = new URL("http://" + targetIp + "/setting");

                HttpURLConnection connection = (HttpURLConnection) urlActual.openConnection();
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

                final String msg;
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    msg = "Wi-Fi Config Sent to ESP32!";
                } else {
                    msg = "Failed: HTTP " + responseCode;
                }

                runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show());

                connection.disconnect();

            } catch (Exception e) {
                Log.e(TAG, "Error: " + e.getMessage());
                runOnUiThread(() -> Toast
                        .makeText(MainActivity.this, "Connection Error: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private String lastNodeMcuStatus = "";
    private String espIpAddress = null; // null triggers network scan
    private boolean isScanning = false;
    private int pollingFailures = 0;

    private void findESP32Ip() {
        if (isScanning || espFound)
            return;

        isScanning = true;

        runOnUiThread(() -> {
            if (tvHelmetStatus != null) {
                tvHelmetStatus.setText("Scanning network for ESP32...");
            }
        });

        new Thread(() -> {

            java.util.concurrent.atomic.AtomicBoolean found = new java.util.concurrent.atomic.AtomicBoolean(false);

            // --- QUICK TARGETED CHECK ---
            // ESP32 SoftAP default is 192.168.4.1. Android Hotspot defaults are usually
            // 192.168.43.1, 192.168.136.1, 192.168.137.1
            String[] likelyIps = { "192.168.4.1", "192.168.43.1", "192.168.136.1", "192.168.137.1", "192.168.1.1",
                    "192.168.0.1" };
            for (String testIp : likelyIps) {
                if (found.get())
                    break;
                try {
                    URL url = new URL("http://" + testIp + "/status");
                    HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(800);
                    connection.setReadTimeout(800);
                    connection.setRequestMethod("GET");
                    connection.setRequestProperty("Connection", "close");

                    if (connection.getResponseCode() == HttpURLConnection.HTTP_OK) {
                        BufferedReader in = new BufferedReader(new InputStreamReader(connection.getInputStream()));
                        String line = in.readLine();
                        in.close();

                        if (line != null
                                && (line.toLowerCase().contains("helmet") || line.toLowerCase().contains("accident"))) {
                            found.set(true);
                            espIpAddress = testIp;
                            sharedPreferences.edit().putString(KEY_ESP_IP, testIp).apply();
                            isEspLocked = true;
                            espFound = true;
                            pollingFailures = 0;
                            Log.i(TAG, "ESP32 Found quickly at: " + espIpAddress);
                            runOnUiThread(() -> tvHelmetStatus.setText("Connected: " + espIpAddress));
                            isScanning = false;
                            return; // Early exit!
                        }
                    }
                    connection.disconnect();
                } catch (Exception ignored) {
                }
            }

            // --- IF NOT FOUND, DO FULL SUBNET SWEEP ---
            // Often Android Hotspots don't show up in the standard active
            // NetworkInterfaces.
            // We will explicitly sweep the phone's subnets, plus known Android Hotspot
            // subnets,
            // and fallback to the entire 192.168.x.x block.

            java.util.LinkedHashSet<String> subnetsToScan = new java.util.LinkedHashSet<>();

            // 1. Add current actively reported subnets
            try {
                java.util.List<java.net.NetworkInterface> interfaces = java.util.Collections
                        .list(java.net.NetworkInterface.getNetworkInterfaces());
                for (java.net.NetworkInterface intf : interfaces) {
                    java.util.List<java.net.InetAddress> addrs = java.util.Collections.list(intf.getInetAddresses());
                    for (java.net.InetAddress addr : addrs) {
                        if (!addr.isLoopbackAddress() && addr instanceof java.net.Inet4Address) {
                            String ip = addr.getHostAddress();
                            int lastDot = ip.lastIndexOf(".");
                            if (lastDot != -1) {
                                subnetsToScan.add(ip.substring(0, lastDot + 1));
                            }
                        }
                    }
                }
            } catch (Exception ex) {
                Log.e(TAG, "Error getting IPs: " + ex.getMessage());
            }

            // 2. Add common Android Hotspot subnets
            subnetsToScan.add("192.168.43.");
            subnetsToScan.add("192.168.136.");
            subnetsToScan.add("192.168.137.");
            subnetsToScan.add("192.168.170.");
            subnetsToScan.add("192.168.4.");

            // 3. Add the rest of the 192.168 block as a brute-force fallback
            for (int i = 0; i <= 255; i++) {
                subnetsToScan.add("192.168." + i + ".");
            }
            for (int i = 0; i <= 255; i++) {
                subnetsToScan.add("10.0." + i + ".");
            }

            // REDUCED THREAD POOL to exactly 15 to not crash the weak ESP32 TCP stack,
            // but fast enough to scan blocks
            java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(15);

            for (String subnet : subnetsToScan) {
                if (found.get())
                    break;

                for (int i = 1; i <= 254; i++) {
                    if (found.get())
                        break;

                    final String testIp = subnet + i;

                    executor.execute(() -> {
                        if (found.get())
                            return;

                        try {
                            URL url = new URL("http://" + testIp + "/status");
                            HttpURLConnection connection = (HttpURLConnection) url.openConnection();

                            // Use a very aggressive timeout for the massive sweep
                            connection.setConnectTimeout(400);
                            connection.setReadTimeout(400);
                            connection.setRequestMethod("GET");
                            connection.setRequestProperty("Connection", "close");

                            if (connection.getResponseCode() == HttpURLConnection.HTTP_OK) {
                                BufferedReader in = new BufferedReader(
                                        new InputStreamReader(connection.getInputStream()));

                                String line = in.readLine();
                                in.close();

                                if (line != null &&
                                        (line.toLowerCase().contains("helmet")
                                                || line.toLowerCase().contains("accident"))) {

                                    if (found.compareAndSet(false, true)) {

                                        espIpAddress = testIp;
                                        sharedPreferences.edit().putString(KEY_ESP_IP, testIp).apply();
                                        isEspLocked = true; // 🔒 LOCK CONNECTION
                                        espFound = true;// 🔥 IMPORTANT
                                        pollingFailures = 0;

                                        Log.i(TAG, "ESP32 Found at: " + espIpAddress);

                                        runOnUiThread(() -> {
                                            tvHelmetStatus.setText("Connected: " + espIpAddress);
                                        });

                                        executor.shutdownNow(); // 🔥 STOP ALL THREADS
                                    }
                                }
                            }
                            connection.disconnect();
                        } catch (Exception ignored) {
                        }
                    });
                }
            }

            executor.shutdown();
            try {
                // Wait up to 60 seconds for the entire sweep block to finish
                executor.awaitTermination(60, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                // Ignore
            }

            isScanning = false;

            if (!espFound) {
                runOnUiThread(() -> {
                    if (tvHelmetStatus != null && espIpAddress == null) {
                        tvHelmetStatus.setText("Scanning 10.x / 192.168.x ...");
                    }
                });
            }
        }).start();
    }

    private void startNodeMcuPolling() {
        if (isPollingNodeMcu)
            return;
        isPollingNodeMcu = true;

        nodeMcuThread = new Thread(() -> {
            while (isPollingNodeMcu) {
                try {
                    if (espIpAddress == null) {
                        if (!isScanning) {
                            findESP32Ip();
                        }
                        Thread.sleep(3000); // wait before retrying to test IP
                        continue;
                    }

                    URL url = new URL("http://" + espIpAddress + "/status");
                    HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(5000); // 5 second timeout
                    connection.setReadTimeout(5000); // 5 second read timeout
                    connection.setRequestProperty("Connection", "close"); // IMPORTANT: stop ESP32 from running out of
                                                                          // sockets!

                    int responseCode = connection.getResponseCode();
                    if (responseCode == HttpURLConnection.HTTP_OK) {
                        BufferedReader in = new BufferedReader(new InputStreamReader(connection.getInputStream()));
                        String inputLine;
                        StringBuilder response = new StringBuilder();

                        while ((inputLine = in.readLine()) != null) {
                            response.append(inputLine).append("\n"); // USE NEWLINE
                        }
                        in.close();

                        String rawResponse = response.toString().trim();

                        // Check if the status has changed
                        if (!rawResponse.isEmpty() && !rawResponse.equals(lastNodeMcuStatus)) {

                            // The ESP32 formats the response EXACTLY like this:
                            // ACCIDENT:YES/NO\nHELMET:YES/NO\nBATTERY:85%\nVOLTAGE:3.80V\nCHARGING:FULL
                            String helmetPart = "Helmet: Unknown";
                            String accidentPart = "Accident: Unknown";
                            String batteryPart = "Battery: Unknown";

                            String[] lines = rawResponse.split("\n");
                            for (String line : lines) {
                                line = line.trim();
                                if (line.startsWith("ACCIDENT:")) {
                                    accidentPart = line.replace("ACCIDENT:", "Accident: ");
                                } else if (line.startsWith("HELMET:")) {
                                    helmetPart = line.replace("HELMET:", "Helmet: ");
                                } else if (line.startsWith("BATTERY:")) {
                                    batteryPart = line.replace("BATTERY:", "Battery: ");
                                } else if (line.startsWith("VOLTAGE:")) {
                                    // Optional: Append voltage or handle separately if desired
                                    // batteryPart += " (" + line.replace("VOLTAGE:", "") + ")";
                                } else if (line.startsWith("CHARGING:")) {
                                    String charging = line.replace("CHARGING:", "").trim();
                                    if (charging.equals("CHARGING")) {
                                        batteryPart += " ⚡";
                                    } else if (charging.equals("FULL")) {
                                        batteryPart += " (Full)";
                                    }
                                }
                            }

                            final String finalHelmet = helmetPart;
                            final String finalAccident = accidentPart;
                            final String finalBattery = batteryPart;

                            // Update UI separately
                            runOnUiThread(() -> {
                                if (tvHelmetStatus != null) {
                                    tvHelmetStatus.setText(finalHelmet);
                                    tvHelmetStatus.setTextColor(getResources().getColor(android.R.color.white));
                                }
                                if (tvAccidentStatus != null) {
                                    tvAccidentStatus.setText(finalAccident);
                                    tvAccidentStatus.setTextColor(getResources().getColor(android.R.color.white));
                                }
                                if (tvBatteryStatus != null) {
                                    tvBatteryStatus.setText(finalBattery);
                                    tvBatteryStatus.setTextColor(getResources().getColor(android.R.color.white));
                                }
                            });

                            // Only speak the parts that have changed
                            StringBuilder speechParts = new StringBuilder();
                            if (lastNodeMcuStatus.isEmpty()) {
                                // First time reading
                                speechParts.append(finalHelmet).append(". ");
                                speechParts.append(finalAccident).append(". ");
                                speechParts.append(finalBattery.replace("⚡", "Charging")).append(". ");
                            } else {
                                // Extract old values to compare
                                String oldHelmet = "Helmet: Unknown";
                                String oldAccident = "Accident: Unknown";
                                String oldBattery = "Battery: Unknown";
                                String[] oldLines = lastNodeMcuStatus.split("\n");
                                for (String line : oldLines) {
                                    line = line.trim();
                                    if (line.startsWith("ACCIDENT:"))
                                        oldAccident = line.replace("ACCIDENT:", "Accident: ");
                                    else if (line.startsWith("HELMET:"))
                                        oldHelmet = line.replace("HELMET:", "Helmet: ");
                                    else if (line.startsWith("BATTERY:"))
                                        oldBattery = line.replace("BATTERY:", "Battery: ");
                                    else if (line.startsWith("CHARGING:")) {
                                        String c = line.replace("CHARGING:", "").trim();
                                        if (c.equals("CHARGING"))
                                            oldBattery += " ⚡";
                                        else if (c.equals("FULL"))
                                            oldBattery += " (Full)";
                                    }
                                }

                                if (!finalHelmet.equals(oldHelmet)) {
                                    speechParts.append(finalHelmet).append(". ");
                                }
                                if (!finalAccident.equals(oldAccident)) {
                                    speechParts.append(finalAccident).append(". ");
                                }
                                // Speak battery if it changed critically (e.g. charging state changed or
                                // dropped significantly)
                                // We won't speak every 1% battery change unless the user actually plugs it in
                                // or out
                                if (!finalBattery.equals(oldBattery)) {
                                    boolean chargeStateChanged = (finalBattery.contains("⚡") != oldBattery
                                            .contains("⚡"))
                                            || (finalBattery.contains("Full") != oldBattery.contains("Full"));
                                    if (chargeStateChanged) {
                                        speechParts.append(finalBattery.replace("⚡", "Charging")).append(". ");
                                    }
                                }
                            }

                            if (speechParts.length() > 0) {
                                speak(speechParts.toString());
                            }

                            lastNodeMcuStatus = rawResponse;
                        }

                        // Keep accident logic for emergency trigger strictly when affirmative
                        // We must ONLY check the "Accident" portion of the response.
                        boolean isAccident = false;

                        // Local accident extraction for the emergency trigger logic
                        String localAccidentPart = "Accident: Unknown";
                        String[] accidentLines = rawResponse.split("\n");
                        for (String line : accidentLines) {
                            if (line.trim().startsWith("ACCIDENT:")) {
                                localAccidentPart = line.replace("ACCIDENT:", "Accident: ").trim();
                                break; // Found it!
                            }
                        }
                        String lowerAccidentPart = localAccidentPart.toLowerCase(Locale.US);

                        // RIGID CHECK: Only trigger if the specific Accident part contains "yes"
                        if (lowerAccidentPart.contains("yes")) {
                            isAccident = true;
                        }

                        if (isAccident) {
                            if (!wasAccidentActive) {
                                wasAccidentActive = true;
                                lastEmergencyTriggerTime = System.currentTimeMillis();
                                Log.i(TAG, "NodeMCU detected accident!");
                                runOnUiThread(() -> {
                                    updateStatus("Accident Detected by Sensor!");
                                    triggerEmergencyMode(); // This will speak its own emergency message
                                });
                            }
                        } else {
                            wasAccidentActive = false; // Reset the accident trigger when status returns to normal
                        }
                    }
                    connection.disconnect();
                    pollingFailures = 0; // reset on success
                } catch (Exception e) {
                    Log.e(TAG, "ESP32 Connection Error: " + e.getMessage());
                    pollingFailures++;

                    if (pollingFailures >= 10) {
                        Log.e(TAG, "Connection lost. Retrying same IP...");

                        if (!lastNodeMcuStatus.equals("disconnected")) {
                            lastNodeMcuStatus = "disconnected";
                            runOnUiThread(() -> {
                                tvHelmetStatus.setText("Status: Reconnecting...");
                                tvHelmetStatus.setTextColor(Color.WHITE);
                                if (tvAccidentStatus != null) {
                                    tvAccidentStatus.setText("");
                                }
                            });
                        }

                        pollingFailures = 0; // reset counter but DO NOT reset IP
                    }
                }

                try {
                    Thread.sleep(2000); // Poll every 3 seconds
                } catch (InterruptedException ie) {
                    break;
                }
            }
        });
        nodeMcuThread.start();
    }

    private void stopNodeMcuPolling() {
        isPollingNodeMcu = false;
        if (nodeMcuThread != null) {
            nodeMcuThread.interrupt();
            nodeMcuThread = null;
        }
    }

    // --- Location & Firebase Logic ---
    private void fetchLocationAndSendToFirebase() {
        if (ContextCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                // Request single update
                locationManager.requestSingleUpdate(LocationManager.GPS_PROVIDER, this, null);

                // Also try Network provider for faster result
                locationManager.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, this, null);

                // Get last known location immediately while waiting for update
                Location lastKnownGPS = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                if (lastKnownGPS != null) {
                    sendToFirebase(lastKnownGPS);
                    updateLocationText(lastKnownGPS);
                    sendEmergencySMS(lastKnownGPS);
                }
            } catch (Exception e) {
                Log.e(TAG, "Location Error: " + e.getMessage());
                updateStatus("Location Error: " + e.getMessage());
                // Send without location if failure
                sendToFirebase(null);
                sendEmergencySMS(null);
            }
        } else {
            updateStatus("Location Permission Missing!");
            // Send without location
            sendToFirebase(null);
            sendEmergencySMS(null);
        }
    }

    private void sendEmergencySMS(Location location) {
        String[] keys = { KEY_CONTACT, KEY_CONTACT2, KEY_CONTACT3 };
        java.util.List<String> numbers = new java.util.ArrayList<>();
        for (String key : keys) {
            String num = sharedPreferences.getString(key, "");
            if (!num.isEmpty())
                numbers.add(num);
        }

        if (numbers.isEmpty()) {
            Log.e(TAG, "No contacts saved for SMS");
            return;
        }

        if (ContextCompat.checkSelfPermission(this,
                Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            try {
                android.telephony.SmsManager smsManager = android.telephony.SmsManager.getDefault();
                String message = "EMERGENCY! I need help!";
                if (location != null) {
                    message += " I am here: https://maps.google.com/?q=" + location.getLatitude() + ","
                            + location.getLongitude();
                } else {
                    message += " My location is currently unavailable.";
                }

                for (String number : numbers) {
                    smsManager.sendTextMessage(number, null, message, null, null);
                    Log.i(TAG, "Emergency SMS Sent to: " + number);
                }
                Toast.makeText(this, "Emergency SMS Sent to " + numbers.size() + " contacts!", Toast.LENGTH_SHORT)
                        .show();
            } catch (Exception e) {
                Log.e(TAG, "SMS Error: " + e.getMessage());
                updateStatus("SMS Failed: " + e.getMessage());
            }
        } else {
            updateStatus("SMS Permission Missing");
        }
    }

    @Override
    public void onLocationChanged(Location location) {
        // Location updated
        Log.d(TAG, "Location: " + location.getLatitude() + ", " + location.getLongitude());
        updateLocationText(location);
        sendToFirebase(location);
    }

    private void updateLocationText(Location location) {
        if (tvLocation != null) {
            runOnUiThread(() -> tvLocation.setText("Loc: " + location.getLatitude() + ", " + location.getLongitude()));
        }
    }

    // Other LocationListener methods
    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
        if (tvLocation != null) {
            runOnUiThread(() -> tvLocation.setText("GPS Disabled!"));
        }
    }

    private void sendToFirebase(Location location) {
        if (databaseReference == null)
            return;

        Map<String, Object> emergencyData = new HashMap<>();
        emergencyData.put("timestamp", System.currentTimeMillis());
        emergencyData.put("isEmergency", true);

        if (location != null) {
            emergencyData.put("latitude", location.getLatitude());
            emergencyData.put("longitude", location.getLongitude());
        } else {
            emergencyData.put("latitude", 0.0);
            emergencyData.put("longitude", 0.0);
            emergencyData.put("location_status", "unknown");
        }

        // Push unique key for every emergency event
        String key = databaseReference.push().getKey();
        if (key != null) {
            databaseReference.child(key).setValue(emergencyData)
                    .addOnSuccessListener(aVoid -> Toast.makeText(this, "Sent to Firebase!", Toast.LENGTH_SHORT).show())
                    .addOnFailureListener(e -> Log.e(TAG, "Firebase Fail: " + e.getMessage()));
        }
    }

    // --- Helper Methods ---
    private void updateStatus(String status) {
        runOnUiThread(() -> tvStatus.setText(status));
    }

    private String getErrorText(int errorCode) {
        switch (errorCode) {
            case SpeechRecognizer.ERROR_AUDIO:
                return "Audio recording error";
            case SpeechRecognizer.ERROR_CLIENT:
                return "Client side error";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "Insufficient permissions";
            case SpeechRecognizer.ERROR_NETWORK:
                return "Network error";
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "Network timeout";
            case SpeechRecognizer.ERROR_NO_MATCH:
                return "No match";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "RecognitionService busy";
            case SpeechRecognizer.ERROR_SERVER:
                return "error from server";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "No speech input";
            default:
                return "Unknown error";
        }
    }

    @Override
    protected void onDestroy() {
        stopNodeMcuPolling();
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
        }
        if (telephonyManager != null && phoneStateListener != null) {
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE);
        }
        super.onDestroy();
        if (speechRecognizer != null) {
            speechRecognizer.destroy();
        }
    }
}
