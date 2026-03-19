package com.example.aura;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

public class EmergencyContactActivity extends AppCompatActivity {

    private EditText etContactNumber;
    private Button btnSaveContact;
    private LinearLayout llSavedContacts;
    private ImageButton btnBack;
    private SharedPreferences sharedPreferences;

    private static final String PREF_NAME = "FridayPrefs";
    private static final String KEY_CONTACT = "contact_number";
    private static final String KEY_CONTACT2 = "contact_number2";
    private static final String KEY_CONTACT3 = "contact_number3";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_emergency_contact);

        sharedPreferences = getSharedPreferences(PREF_NAME, MODE_PRIVATE);

        etContactNumber = findViewById(R.id.etContactNumber);
        btnSaveContact = findViewById(R.id.btnSaveContact);
        llSavedContacts = findViewById(R.id.llSavedContacts);
        btnBack = findViewById(R.id.btnBack);

        btnBack.setOnClickListener(v -> finish());

        btnSaveContact.setOnClickListener(v -> {
            String number = etContactNumber.getText().toString().trim();
            if (number.isEmpty()) {
                Toast.makeText(this, "Enter a valid number", Toast.LENGTH_SHORT).show();
                return;
            }

            // Find first empty slot
            String c1 = sharedPreferences.getString(KEY_CONTACT, "");
            String c2 = sharedPreferences.getString(KEY_CONTACT2, "");
            String c3 = sharedPreferences.getString(KEY_CONTACT3, "");

            if (c1.isEmpty()) {
                sharedPreferences.edit().putString(KEY_CONTACT, number).apply();
            } else if (c2.isEmpty()) {
                sharedPreferences.edit().putString(KEY_CONTACT2, number).apply();
            } else if (c3.isEmpty()) {
                sharedPreferences.edit().putString(KEY_CONTACT3, number).apply();
            } else {
                Toast.makeText(this, "Max 3 contacts reached. Clear to add new.", Toast.LENGTH_LONG).show();
                return;
            }

            etContactNumber.setText(""); // Clear input
            refreshContactDisplay();
            Toast.makeText(this, "Contact Added!", Toast.LENGTH_SHORT).show();
        });

        refreshContactDisplay();
    }

    private void refreshContactDisplay() {
        runOnUiThread(() -> {
            llSavedContacts.removeAllViews();

            String[] keys = { KEY_CONTACT, KEY_CONTACT2, KEY_CONTACT3 };
            for (int i = 0; i < keys.length; i++) {
                final String key = keys[i];
                String number = sharedPreferences.getString(key, "");
                if (!number.isEmpty()) {
                    TextView tv = new TextView(this);
                    tv.setText("Contact " + (i + 1) + ": " + number + "  [TAP TO REMOVE]");
                    tv.setTextColor(android.graphics.Color.parseColor("#00f2ff"));
                    tv.setPadding(0, 15, 0, 15);
                    tv.setTextSize(14);
                    tv.setOnClickListener(v -> {
                        sharedPreferences.edit().putString(key, "").apply();
                        refreshContactDisplay();
                        Toast.makeText(this, "Contact Removed", Toast.LENGTH_SHORT).show();
                    });
                    llSavedContacts.addView(tv);
                }
            }
        });
    }
}
