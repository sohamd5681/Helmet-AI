# Friday Emergency Assistant - User Guide

This guide provides instructions on how to set up and use the **Friday** application effectively.

## 1. Initial Setup & Permissions
When you open the app for the first time, you must grant the necessary permissions for the assistant to function correctly.

1.  **Launch the App**: Open "Friday" on your Android device.
2.  **Grant Permissions**: Accept all permission requests, including:
    *   🎙️ **Microphone**: To listen to your voice commands.
    *   📞 **Phone**: To make emergency calls.
    *   📍 **Location**: To send your GPS coordinates in emergency SMS.
    *   📖 **Contacts**: To call people by name (e.g., "Call Mom").
    *   💬 **SMS**: To send emergency alerts.

> [!IMPORTANT]
> If you deny any permissions, key features like Emergency Calling or SMS location sharing will **not work**.

## 2. Configuration
Before starting the voice service, configure your emergency settings.

1.  **Set Emergency Contact**:
    *   Enter the mobile number of your trusted contact in the text field on the main screen.
    *   Tap the **"Save Contact"** button.
    *   *Note: This number is used for Emergency SMS alerts and the "Call Contact" command.*

## 3. Using the Assistant
### Starting the Service
*   Tap the **"START"** button to activate the voice assistant.
*   The status will change to **"Listening..."**.
*   Friday is now ready for your commands.

### Stopping the Service
*   Tap the **"STOP"** button to deactivate the assistant.
*   Alternatively, say **"Friday stop"** or **"Friday bye"**.

## 4. Voice Commands
You must always say the wake word **"Friday"** before any command.

### 🚨 Emergency Mode
Triggers: **"Friday help"**, **"Friday emergency"**, **"Friday danger"**, **"Friday accident"**
*   **Action**: 
    1.  Immediately calls **112** (Emergency Services).
    2.  Sends an **SMS** to your saved contact with the message: *"EMERGENCY! I need help! I am here: [Google Maps Link]"*.
    3.  Uploads your location and alert status to the Firebase cloud database.

### 📞 Calling Features
*   **Call Saved Contact**: Say **"Friday call contact"** or **"Friday call family"**.
    *   *Action*: Calls the number you saved in the app settings.
*   **Call by Name**: Say **"Friday call [Name]"** (e.g., *"Friday call John"*).
    *   *Action*: Searches your phone contacts for "John" and calls them.

### 📅 Utilities
*   **Check Time**: Say **"Friday time"**.
    *   *Action*: Reads out the current time.
*   **Check Date**: Say **"Friday date"**.
    *   *Action*: Reads out today's date.

## 5. Troubleshooting
*   **"Listening..." but no response?**
    *   Ensure you are speaking clearly and saying "Friday" first.
    *   Check your internet connection for speech recognition accuracy.
*   **Location shows "0.0, 0.0"?**
    *   Ensure GPS is enabled on your phone.
    *   Go outside for a better GPS signal.
*   **SMS not sending?**
    *   Verify you have sufficient credit/balance on your SIM card.
    *   Confirm the saved contact number is correct.

---
*Stay Safe with Friday.*
