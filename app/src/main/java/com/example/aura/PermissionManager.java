package com.example.aura;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Helper class to manage runtime permissions.
 */
public class PermissionManager {

    private final AppCompatActivity activity;
    private final PermissionCallback callback;
    private final ActivityResultLauncher<String[]> permissionLauncher;

    public interface PermissionCallback {
        void onPermissionsGranted();

        void onPermissionsDenied(List<String> deniedPermissions);
    }

    // Define required permissions specifically for this app
    public static final String[] REQUIRED_PERMISSIONS = {
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
    };

    public PermissionManager(@NonNull AppCompatActivity activity, @NonNull PermissionCallback callback) {
        this.activity = activity;
        this.callback = callback;

        // Register the ActivityResultLauncher in the constructor (must be done before
        // ON_START)
        this.permissionLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                this::handlePermissionsResult);
    }

    public void checkAndRequestPermissions() {
        if (hasAllPermissions()) {
            callback.onPermissionsGranted();
        } else {
            permissionLauncher.launch(REQUIRED_PERMISSIONS);
        }
    }

    public boolean hasAllPermissions() {
        for (String permission : REQUIRED_PERMISSIONS) {
            if (ContextCompat.checkSelfPermission(activity, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private void handlePermissionsResult(Map<String, Boolean> result) {
        List<String> deniedPermissions = new ArrayList<>();
        boolean allGranted = true;

        for (Map.Entry<String, Boolean> entry : result.entrySet()) {
            if (!entry.getValue()) {
                allGranted = false;
                deniedPermissions.add(entry.getKey());
            }
        }

        if (allGranted) {
            callback.onPermissionsGranted();
        } else {
            callback.onPermissionsDenied(deniedPermissions);
        }
    }
}
