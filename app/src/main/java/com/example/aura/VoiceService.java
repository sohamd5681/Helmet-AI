package com.example.aura;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import java.util.ArrayList;
import java.util.Locale;

public class VoiceService extends Service {
    private static final String TAG = "VoiceService";
    private static final String CHANNEL_ID = "VoiceServiceChannel";
    private SpeechRecognizer speechRecognizer;
    private Intent speechRecognizerIntent;
    private boolean isListening = false;

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, createNotification());

        if (speechRecognizer == null) {
            setupSpeechRecognizer();
        }

        startListening();

        return START_STICKY;
    }

    private void setupSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Log.e(TAG, "Speech Recognition not available on this device!");
            broadcastUpdate("Error: Speech Recognition not available");
            return;
        }

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizerIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        speechRecognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        speechRecognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        speechRecognizerIntent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, this.getPackageName());
        speechRecognizerIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);

        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle params) {
                Log.d(TAG, "onReadyForSpeech");
            }

            @Override
            public void onBeginningOfSpeech() {
                Log.d(TAG, "onBeginningOfSpeech");
                broadcastUpdate("Listening...");
            }

            @Override
            public void onRmsChanged(float rmsdB) {
            }

            @Override
            public void onBufferReceived(byte[] buffer) {
            }

            @Override
            public void onEndOfSpeech() {
                Log.d(TAG, "onEndOfSpeech");
            }

            @Override
            public void onError(int error) {
                String errorMessage = getErrorText(error);
                Log.e(TAG, "onError: " + errorMessage);
                broadcastUpdate("Error: " + errorMessage);

                // Add delay before restart to avoid busy loop
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> restartListening(), 3000);
            }

            @Override
            public void onResults(Bundle results) {
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    String recognizedText = matches.get(0);
                    Log.d(TAG, "Detected: " + recognizedText);
                    broadcastUpdate(recognizedText);
                    processCommand(recognizedText);
                }
                // Delay restart after result as well
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> restartListening(), 3000);
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
                ArrayList<String> matches = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    String partialText = matches.get(0);
                    broadcastUpdate(partialText);
                }
            }

            @Override
            public void onEvent(int eventType, Bundle params) {
            }
        });
    }

    private void restartListening() {
        if (speechRecognizer != null) {
            speechRecognizer.stopListening();
            startListening();
        }
    }

    private void startListening() {
        if (speechRecognizer != null) {
            // Run on Main Thread
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                try {
                    speechRecognizer.startListening(speechRecognizerIntent);
                    isListening = true;
                    Log.d(TAG, "Listening started");
                } catch (Exception e) {
                    Log.e(TAG, "Error starting listener: " + e.getMessage());
                }
            });
        }
    }

    private void broadcastUpdate(String text) {
        Intent intent = new Intent("com.example.aura.VOICE_UPDATE");
        intent.putExtra("recognized_text", text);
        intent.setPackage(getPackageName()); // Ensure explicit delivery to our app
        sendBroadcast(intent);
    }

    private void processCommand(String command) {
        String lowerCmd = command.toLowerCase();

        // 1. Strict Wake Word Check
        if (!lowerCmd.contains("friday")) {
            Log.d(TAG, "Ignored (no wake word): " + command);
            // We do not broadcast update here to keep UI clean, or maybe show "Ignored" if
            // debugging needed.
            return;
        }

        // Wake word detected, proceed to process
        Log.i(TAG, "Wake Word Detected in: " + command);

        boolean emergencyDetected = false;
        if (lowerCmd.contains("help") ||
                lowerCmd.contains("emergency") ||
                lowerCmd.contains("danger") ||
                lowerCmd.contains("accident")) {
            emergencyDetected = true;
        }

        if (emergencyDetected) {
            Log.i(TAG, "Emergency detected! " + command);
            broadcastUpdate("Emergency Activated");

            // Trigger Call
            makeEmergencyCall();
        } else {
            // Wake word said, but no matching command found yet
            broadcastUpdate("Friday: " + command);
        }
    }

    private void makeEmergencyCall() {
        if (checkSelfPermission(
                android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            try {
                // Hardcoded emergency number as requested
                String phoneNumber = "tel:112";
                Intent callIntent = new Intent(Intent.ACTION_CALL);
                callIntent.setData(android.net.Uri.parse(phoneNumber));
                callIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(callIntent);
                Log.i(TAG, "Calling " + phoneNumber);
                broadcastUpdate("Calling Emergency Service...");
            } catch (SecurityException e) {
                Log.e(TAG, "Call Permission missing despite check: " + e.getMessage());
                broadcastUpdate("Error: Call Permission Denied");
            } catch (Exception e) {
                Log.e(TAG, "Error making call: " + e.getMessage());
                broadcastUpdate("Error dialing: " + e.getMessage());
            }
        } else {
            Log.e(TAG, "CALL_PHONE permission not granted.");
            broadcastUpdate("Error: Call Permission Missing");
        }
    }

    private String getErrorText(int errorCode) {
        String message;
        switch (errorCode) {
            case SpeechRecognizer.ERROR_AUDIO:
                message = "Audio recording error";
                break;
            case SpeechRecognizer.ERROR_CLIENT:
                message = "Client side error";
                break;
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                message = "Insufficient permissions";
                break;
            case SpeechRecognizer.ERROR_NETWORK:
                message = "Network error";
                break;
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                message = "Network timeout";
                break;
            case SpeechRecognizer.ERROR_NO_MATCH:
                message = "No match";
                break;
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                message = "RecognitionService busy";
                break;
            case SpeechRecognizer.ERROR_SERVER:
                message = "error from server";
                break;
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                message = "No speech input";
                break;
            default:
                message = "Didn't understand, please try again.";
                break;
        }
        return message;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (speechRecognizer != null) {
            speechRecognizer.destroy();
            speechRecognizer = null;
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null; // We are not binding
    }

    private Notification createNotification() {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this,
                0, notificationIntent, PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Friday Activated")
                .setContentText("Listening for emergency commands...")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(pendingIntent)
                .build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel serviceChannel = new NotificationChannel(
                    CHANNEL_ID,
                    "Voice Service Channel",
                    NotificationManager.IMPORTANCE_DEFAULT);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(serviceChannel);
            }
        }
    }
}
