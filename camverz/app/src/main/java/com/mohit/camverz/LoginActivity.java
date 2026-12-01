package com.mohit.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.Toast;
import android.widget.TextView;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import androidx.annotation.NonNull;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;
import com.google.gson.JsonObject;
import com.mohit.camverz.api.ApiClient;
import com.mohit.camverz.api.ApiService;
import com.mohit.camverz.api.TokenManager;

import java.util.HashMap;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import com.android.installreferrer.api.InstallReferrerClient;
import com.android.installreferrer.api.InstallReferrerStateListener;
import com.android.installreferrer.api.ReferrerDetails;

public class LoginActivity extends BaseActivity {

    private static final String TAG = "LoginActivity";
    private static final int RC_SIGN_IN = 9001;

    private GoogleSignInClient mGoogleSignInClient;
    private TokenManager tokenManager;
    private ApiService api;
    private android.view.View loadingOverlay;
    private Button getStartedButton;
    private AppUpdateHelper appUpdateHelper;
    private ActivityResultLauncher<Intent> googleSignInLauncher;
    private final android.os.Handler watchdogHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable watchdogRunnable;

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        android.content.Context contextWithLocale = newBase != null ? LocaleHelper.applyLocale(newBase) : null;
        super.attachBaseContext(contextWithLocale != null ? contextWithLocale : newBase);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Language selection MUST happen before Google Sign-In on first launch
        if (!LocaleHelper.isLanguageSelected(this)) {
            Intent intent = new Intent(this, LanguageSelectionActivity.class);
            startActivity(intent);
            finish();
            return;
        }

        setContentView(R.layout.activity_main);

        tokenManager = TokenManager.getInstance(this);
        api = ApiClient.getInstance(this).getApi();

        // Modern ActivityResultLauncher for Google Sign-In (API 24 to API 36 resilient across activity recreation)
        googleSignInLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    isSigningIn = false;
                    cancelWatchdog();
                    handleGoogleSignInIntentResult(result.getData());
                }
        );

        if (getIntent().getBooleanExtra("account_deleted", false)) {
            Toast.makeText(this, "⚠️ Account deleted or session reset. Please sign in again.", Toast.LENGTH_LONG).show();
        }

        try {
            appUpdateHelper = new AppUpdateHelper(this);
            appUpdateHelper.checkForUpdates();
        } catch (Throwable t) {
            Log.e(TAG, "Error initializing appUpdateHelper", t);
        }

        // Check Play Install Referrer for referrals
        try {
            checkInstallReferrer();
        } catch (Throwable t) {
            Log.e(TAG, "Error checking install referrer", t);
        }

        // Check if already signed in (has JWT token)
        try {
            if (tokenManager.isLoggedIn()) {
                if (tokenManager.isOnboardingComplete()) {
                    Log.d(TAG, "User already signed in & profile complete, going to MainScreen");
                    goToMainScreen();
                    return;
                } else {
                    Log.d(TAG, "User signed in but onboarding incomplete, routing to GenderSelection");
                    goToGenderSelection();
                    return;
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Error checking login status", t);
        }

        // Configure Google Sign-In (same as before — still using Google OAuth)
        try {
            GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestIdToken(getString(R.string.default_web_client_id))
                    .requestEmail()
                    .build();

            mGoogleSignInClient = GoogleSignIn.getClient(this, gso);
        } catch (Throwable t) {
            Log.e(TAG, "Error initializing GoogleSignInClient", t);
        }

        loadingOverlay = findViewById(R.id.loading_overlay);
        getStartedButton = findViewById(R.id.get_started_button);
        android.view.View logoHero = findViewById(R.id.logo_hero_container);
        android.view.View appTitle = findViewById(R.id.app_title);
        android.view.View appSubtitle = findViewById(R.id.app_subtitle);

        // Entrance Animations
        if (logoHero != null) {
            logoHero.setAlpha(0f);
            logoHero.setTranslationY(-30f);
            logoHero.animate().alpha(1f).translationY(0f).setDuration(600).start();
        }
        if (appTitle != null) {
            appTitle.setAlpha(0f);
            appTitle.animate().alpha(1f).setDuration(800).setStartDelay(200).start();
        }
        if (appSubtitle != null) {
            appSubtitle.setAlpha(0f);
            appSubtitle.animate().alpha(1f).setDuration(800).setStartDelay(350).start();
        }

        if (getStartedButton != null) {
            // Button Micro-interaction
            getStartedButton.setOnTouchListener((v, event) -> {
                switch (event.getAction()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(120).start();
                        break;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(120).start();
                        break;
                }
                return false;
            });

            getStartedButton.setOnClickListener(v -> {
                Log.d(TAG, "🔐 Get Started button clicked");
                showLoadingState();
                signInWithGoogle();
            });
        }

        TextView tvTermsPrivacy = findViewById(R.id.tv_terms_privacy);
        if (tvTermsPrivacy != null) {
            tvTermsPrivacy.setOnClickListener(v -> {
                Log.d(TAG, "⚖️ Legal & Privacy link clicked");
                startActivity(new Intent(this, LegalActivity.class));
            });
        }

        TextView testerLoginLink = findViewById(R.id.tester_login_link);
        if (testerLoginLink != null) {
            testerLoginLink.setOnClickListener(v -> {
                Log.d(TAG, "🔓 Tester login link clicked");
                showTesterLoginDialog();
            });
        }

        // Secret Developer Easter Egg: tap logo 5 times to reveal tester login link
        View logoHeroContainer = findViewById(R.id.logo_hero_container);
        if (logoHeroContainer != null) {
            logoHeroContainer.setOnClickListener(new View.OnClickListener() {
                private int clickCount = 0;
                private long lastClickTime = 0;

                @Override
                public void onClick(View v) {
                    long currentTime = System.currentTimeMillis();
                    if (currentTime - lastClickTime < 1000) {
                        clickCount++;
                    } else {
                        clickCount = 1;
                    }
                    lastClickTime = currentTime;

                    if (clickCount >= 5) {
                        clickCount = 0;
                        if (testerLoginLink != null) {
                            testerLoginLink.setVisibility(View.VISIBLE);
                            Toast.makeText(LoginActivity.this, "Tester Mode Enabled", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            });
        }

        // Debug helper to print the actual runtime SHA-1 fingerprint
        printAppSignature();

        // Warm up backend server in advance so login executes instantly when user taps Google Sign-In
        triggerServerWarmUp();
    }

    private void triggerServerWarmUp() {
        if (api != null) {
            api.getHealth().enqueue(new Callback<JsonObject>() {
                @Override
                public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                    Log.d(TAG, "⚡ Server warm-up ping completed: " + response.code());
                }

                @Override
                public void onFailure(Call<JsonObject> call, Throwable t) {
                    Log.w(TAG, "⚡ Server warm-up ping sent (waking up dormant backend...)");
                }
            });
        }
    }

    private void printAppSignature() {
        try {
            android.content.pm.Signature[] signatures = null;
            android.content.pm.PackageInfo packageInfo;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                packageInfo = getPackageManager().getPackageInfo(
                        getPackageName(), android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);
                if (packageInfo.signingInfo != null) {
                    signatures = packageInfo.signingInfo.getApkContentsSigners();
                }
            } else {
                packageInfo = getPackageManager().getPackageInfo(
                        getPackageName(), android.content.pm.PackageManager.GET_SIGNATURES);
                signatures = packageInfo.signatures;
            }
            if (signatures != null && signatures.length > 0) {
                for (android.content.pm.Signature signature : signatures) {
                    java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
                    byte[] publicKey = md.digest(signature.toByteArray());
                    StringBuilder hexString = new StringBuilder();
                    for (byte b : publicKey) {
                        String appendString = Integer.toHexString(0xFF & b);
                        if (appendString.length() == 1) hexString.append("0");
                        hexString.append(appendString).append(":");
                    }
                    if (hexString.length() > 0) hexString.setLength(hexString.length() - 1);
                    String sha1 = hexString.toString().toUpperCase();
                    Log.e("CAMVERZ_SIGNATURE", "🔑 CURRENT ACTIVE APP SHA-1: " + sha1);
                }
            } else {
                Log.e("CAMVERZ_SIGNATURE", "❌ Signatures list is null or empty");
            }
        } catch (Exception e) {
            Log.e("CAMVERZ_SIGNATURE", "❌ Error getting signature", e);
        }
    }

    private boolean isSigningIn = false;

    private void signInWithGoogle() {
        if (isSigningIn) {
            Log.d(TAG, "Sign in already in progress, ignoring extra click.");
            return;
        }

        // Check Google Play Services availability (critical for low-end / custom ROM devices)
        try {
            GoogleApiAvailability apiAvailability = GoogleApiAvailability.getInstance();
            int resultCode = apiAvailability.isGooglePlayServicesAvailable(this);
            if (resultCode != ConnectionResult.SUCCESS) {
                if (apiAvailability.isUserResolvableError(resultCode)) {
                    apiAvailability.getErrorDialog(this, resultCode, 9000).show();
                } else {
                    Toast.makeText(this, "Google Play Services is not supported on this device.", Toast.LENGTH_LONG).show();
                }
                return;
            }
        } catch (Exception e) {
            Log.w(TAG, "GooglePlayServices check warning: " + e.getMessage());
        }

        isSigningIn = true;
        showLoadingState();
        startWatchdog();

        try {
            if (mGoogleSignInClient == null) {
                GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestIdToken(getString(R.string.default_web_client_id))
                        .requestEmail()
                        .build();
                mGoogleSignInClient = GoogleSignIn.getClient(this, gso);
            }
            // Always sign out prior cached session so the Google Account Picker dialog
            // ALWAYS appears, allowing the user to select their desired account every time
            mGoogleSignInClient.signOut().addOnCompleteListener(this, task -> {
                try {
                    Intent signInIntent = mGoogleSignInClient.getSignInIntent();
                    if (googleSignInLauncher != null) {
                        googleSignInLauncher.launch(signInIntent);
                    } else {
                        startActivityForResult(signInIntent, RC_SIGN_IN);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error launching Google Sign-In intent", e);
                    cancelWatchdog();
                    isSigningIn = false;
                    hideLoadingState();
                    Toast.makeText(LoginActivity.this, "Sign-in error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error starting Google Sign-In intent", e);
            cancelWatchdog();
            isSigningIn = false;
            hideLoadingState();
            Toast.makeText(this, "Google Sign-In initialization error. Please try again.", Toast.LENGTH_SHORT).show();
        }
    }

    private void startWatchdog() {
        cancelWatchdog();
        watchdogRunnable = () -> {
            if (isSigningIn) {
                Log.w(TAG, "Sign-in watchdog timeout hit (25s). Resetting loading overlay.");
                isSigningIn = false;
                hideLoadingState();
                Toast.makeText(LoginActivity.this, "Sign-in timed out. Please check connection and try again.", Toast.LENGTH_SHORT).show();
            }
        };
        watchdogHandler.postDelayed(watchdogRunnable, 25000L);
    }

    private void cancelWatchdog() {
        if (watchdogRunnable != null) {
            watchdogHandler.removeCallbacks(watchdogRunnable);
            watchdogRunnable = null;
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == AppUpdateHelper.RC_APP_UPDATE) {
            if (resultCode != RESULT_OK) {
                Log.e(TAG, "Immediate update flow failed or cancelled. Restarting update flow...");
                if (appUpdateHelper != null) {
                    appUpdateHelper.checkForUpdates();
                }
            }
        }

        if (requestCode == RC_SIGN_IN) {
            handleGoogleSignInIntentResult(data);
        }
    }

    private void handleGoogleSignInIntentResult(Intent data) {
        cancelWatchdog();
        isSigningIn = false;
        if (data == null) {
            hideLoadingState();
            return;
        }
        Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(data);
        try {
            GoogleSignInAccount account = task.getResult(ApiException.class);
            if (account != null && account.getIdToken() != null) {
                Log.d(TAG, "✅ Google Sign In successful");
                authenticateWithBackend(account.getIdToken());
            } else {
                hideLoadingState();
            }
        } catch (ApiException e) {
            Log.w(TAG, "❌ Google sign in status code: " + e.getStatusCode(), e);
            hideLoadingState();
            if (mGoogleSignInClient != null) {
                try { mGoogleSignInClient.signOut(); } catch (Exception ignored) {}
            }
            if (e.getStatusCode() == 12501) {
                // SIGN_IN_CANCELLED: User dismissed the account selection dialog — dismiss spinner silently
                Log.d(TAG, "User dismissed Google Sign In picker dialog.");
            } else if (e.getStatusCode() == 7) {
                Toast.makeText(LoginActivity.this, "Network error. Please check your internet connection.", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(LoginActivity.this, "Sign in cancelled or unavailable (Error " + e.getStatusCode() + ").", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("is_signing_in", isSigningIn);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        isSigningIn = savedInstanceState.getBoolean("is_signing_in", false);
        if (isSigningIn) {
            // Activity was killed and recreated during sign-in attempt; reset safely
            isSigningIn = false;
            hideLoadingState();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelWatchdog();
    }

    /**
     * Send Google ID token to OUR backend (not Firebase).
     * Backend verifies with Google, creates/finds user in PostgreSQL, returns JWT.
     */
    private void authenticateWithBackend(final String idToken) {
        authenticateWithBackend(idToken, 1);
    }

    private void authenticateWithBackend(final String idToken, final int retriesLeft) {
        final Map<String, Object> body = new HashMap<>();
        body.put("idToken", idToken);

        // Retrieve and send secondary device emails to backend for anti-abuse verification
        try {
            java.util.List<String> emails = getDeviceGoogleEmails();
            if (!emails.isEmpty()) {
                body.put("deviceEmails", emails);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error adding device emails to request", e);
        }

        // Include unique device ID (ANDROID_ID) & platform
        try {
            String androidId = android.provider.Settings.Secure.getString(getContentResolver(), android.provider.Settings.Secure.ANDROID_ID);
            if (androidId != null && !androidId.trim().isEmpty()) {
                body.put("deviceId", androidId);
                body.put("platform", "android");
                Log.d(TAG, "Sending deviceId: " + androidId);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting ANDROID_ID", e);
        }

        // Include device locale country code as fallback for GeoIP
        try {
            java.util.Locale currentLocale = null;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                android.os.LocaleList locales = getResources().getConfiguration().getLocales();
                if (locales != null && !locales.isEmpty()) {
                    currentLocale = locales.get(0);
                }
            }
            if (currentLocale == null) {
                currentLocale = java.util.Locale.getDefault();
            }
            if (currentLocale != null && currentLocale.getCountry() != null && !currentLocale.getCountry().trim().isEmpty()) {
                body.put("countryCode", currentLocale.getCountry().trim());
                Log.d(TAG, "Sending countryCode: " + currentLocale.getCountry());
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting device locale country", e);
        }

        // Fetch saved referrer code
        String affiliateRef = getSharedPreferences("camverz_prefs", MODE_PRIVATE)
                .getString("affiliate_ref", null);
        if (affiliateRef != null && !affiliateRef.trim().isEmpty()) {
            body.put("affiliateRef", affiliateRef);
            Log.d(TAG, "Sending affiliateRef to backend: " + affiliateRef);
        }

        api.authWithGoogle(body).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();

                    if (data.has("ok") && data.get("ok").getAsBoolean()) {
                        // Save JWT token
                        String token = data.get("token").getAsString();
                        tokenManager.saveToken(token);

                        // Sync FCM token immediately upon successful login
                        com.google.firebase.messaging.FirebaseMessaging.getInstance().getToken().addOnCompleteListener(fcmTask -> {
                            if (fcmTask.isSuccessful() && fcmTask.getResult() != null) {
                                tokenManager.syncFcmTokenToServer(LoginActivity.this, fcmTask.getResult());
                            }
                        });

                        // Clear saved referrer code once successfully registered
                        getSharedPreferences("camverz_prefs", MODE_PRIVATE)
                                .edit()
                                .remove("affiliate_ref")
                                .apply();

                        // Save user data
                        JsonObject user = data.getAsJsonObject("user");
                        tokenManager.saveUser(
                                user.get("id").getAsString(),
                                user.has("name") ? user.get("name").getAsString() : "",
                                user.has("email") ? user.get("email").getAsString() : "",
                                user.has("gender") ? user.get("gender").getAsString() : "",
                                user.has("avatar") ? user.get("avatar").getAsString() : "",
                                user.has("verified") && user.get("verified").getAsBoolean()
                        );
                        String sexPref = "";
                        if (user.has("sexPreference") && !user.get("sexPreference").isJsonNull()) {
                            sexPref = user.get("sexPreference").getAsString();
                        } else if (user.has("sex_preference") && !user.get("sex_preference").isJsonNull()) {
                            sexPref = user.get("sex_preference").getAsString();
                        }
                        if (sexPref != null && !sexPref.trim().isEmpty()) {
                            tokenManager.setSexPreference(sexPref.trim());
                        }

                        boolean isNewUser = data.has("isNewUser") && data.get("isNewUser").getAsBoolean();
                        boolean deviceAccountWarning = data.has("deviceAccountWarning") && data.get("deviceAccountWarning").getAsBoolean();

                        Log.d(TAG, "✅ Backend authentication successful. New user: " + isNewUser + " | DeviceReused: " + deviceAccountWarning);

                        runOnUiThread(() -> {
                            Toast.makeText(LoginActivity.this, "Sign in successful!", Toast.LENGTH_SHORT).show();
                        });

                        // Navigate based on profile completeness
                        String gender = user.has("gender") ? user.get("gender").getAsString() : "";
                        String userName = user.has("name") ? user.get("name").getAsString() : "";
                        String city = user.has("city") ? user.get("city").getAsString() : "";
                        String dob = user.has("dob") ? user.get("dob").getAsString() : "";
                        boolean isProfileComplete = !isNewUser
                                && (gender != null && !gender.trim().isEmpty())
                                && (userName != null && !userName.trim().isEmpty())
                                && (city != null && !city.trim().isEmpty())
                                && (dob != null && !dob.trim().isEmpty());

                        if (isProfileComplete) {
                            tokenManager.saveUserCity(city);
                            tokenManager.saveUserDob(dob);
                            tokenManager.setOnboardingComplete(true);
                            goToMainScreen();
                        } else {
                            tokenManager.saveUserCity("");
                            tokenManager.saveUserDob("");
                            tokenManager.setOnboardingComplete(false);
                            goToGenderSelection(userName, gender, city, dob);
                        }
                    } else {
                        Log.w(TAG, "❌ Backend auth response not ok");
                        hideLoadingState();
                        if (mGoogleSignInClient != null) {
                            try { mGoogleSignInClient.signOut(); } catch (Exception ignored) {}
                        }
                        runOnUiThread(() ->
                                Toast.makeText(LoginActivity.this, "Authentication failed", Toast.LENGTH_SHORT).show()
                        );
                    }
                } else {
                    Log.w(TAG, "❌ Backend auth failed: " + response.code());
                    hideLoadingState();
                    if (mGoogleSignInClient != null) {
                        try { mGoogleSignInClient.signOut(); } catch (Exception ignored) {}
                    }
                    String errorMsg = "Authentication failed";
                    if (response.code() == 403) {
                        try {
                            String errStr = response.errorBody().string();
                            com.google.gson.JsonObject errObj = com.google.gson.JsonParser.parseString(errStr).getAsJsonObject();
                            if (errObj.has("message")) {
                                errorMsg = errObj.get("message").getAsString();
                            }
                        } catch (Exception e) {
                            Log.e(TAG, "Error parsing error body", e);
                        }
                    }
                    final String finalMsg = errorMsg;
                    runOnUiThread(() -> {
                        new androidx.appcompat.app.AlertDialog.Builder(LoginActivity.this)
                                .setTitle("Access Denied")
                                .setMessage(finalMsg)
                                .setPositiveButton("Choose Another Account", (dialog, which) -> {
                                    signInWithGoogle();
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    });
                }
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                if (retriesLeft > 0 && (t instanceof java.net.SocketTimeoutException || t instanceof java.io.IOException)) {
                    Log.w(TAG, "⚠️ Network timeout during auth, auto-retrying authentication... Retries left: " + retriesLeft);
                    authenticateWithBackend(idToken, retriesLeft - 1);
                    return;
                }
                Log.e(TAG, "❌ Network error during auth", t);
                hideLoadingState();
                runOnUiThread(() ->
                        Toast.makeText(LoginActivity.this, "Network error: " + t.getMessage(), Toast.LENGTH_SHORT).show()
                );
            }
        });
    }

    private java.util.List<String> getDeviceGoogleEmails() {
        java.util.List<String> emails = new java.util.ArrayList<>();
        try {
            if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.GET_ACCOUNTS)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                android.accounts.AccountManager am = android.accounts.AccountManager.get(this);
                android.accounts.Account[] accounts = am.getAccountsByType("com.google");
                if (accounts != null) {
                    for (android.accounts.Account account : accounts) {
                        if (account.name != null && account.name.contains("@")) {
                            emails.add(account.name);
                        }
                    }
                }
            } else {
                Log.w(TAG, "GET_ACCOUNTS permission not granted during authentication call.");
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting device Google accounts", e);
        }
        return emails;
    }

    private void showLoadingState() {
        runOnUiThread(() -> {
            if (loadingOverlay != null) loadingOverlay.setVisibility(android.view.View.VISIBLE);
            if (getStartedButton != null) getStartedButton.setEnabled(false);
        });
    }

    private void hideLoadingState() {
        isSigningIn = false;
        runOnUiThread(() -> {
            if (loadingOverlay != null) loadingOverlay.setVisibility(android.view.View.GONE);
            if (getStartedButton != null) getStartedButton.setEnabled(true);
        });
    }

    private void goToGenderSelection() {
        goToGenderSelection(tokenManager.getUserName(), null, null, null);
    }

    private void goToGenderSelection(String name, String gender, String city, String dob) {
        Intent intent = new Intent(LoginActivity.this, OnboardingActivity.class);
        intent.putExtra("userName", (name != null && !name.trim().isEmpty()) ? name : tokenManager.getUserName());
        if (gender != null && !gender.trim().isEmpty()) intent.putExtra("gender", gender);
        if (city != null && !city.trim().isEmpty()) intent.putExtra("city", city);
        if (dob != null && !dob.trim().isEmpty()) intent.putExtra("dob", dob);
        startActivity(intent);
        finish();
    }

    private void goToMainScreen() {
        Intent intent = new Intent(LoginActivity.this, MainScreenActivity.class);
        startActivity(intent);
        finish();
    }

    private void showTesterLoginDialog() {
        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(this);
        builder.setTitle("Tester Login");

        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setPadding(60, 40, 60, 10);

        final android.widget.EditText emailInput = new android.widget.EditText(this);
        emailInput.setHint("Tester Email");
        emailInput.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailInput.setText("tester@camverz.com");
        layout.addView(emailInput);

        final android.widget.EditText passwordInput = new android.widget.EditText(this);
        passwordInput.setHint("Password");
        passwordInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordInput.setText("camverz_tester_2026");
        layout.addView(passwordInput);

        builder.setView(layout);

        builder.setPositiveButton("Login", (dialog, which) -> {
            String email = emailInput.getText().toString().trim();
            String password = passwordInput.getText().toString().trim();

            if (email.equalsIgnoreCase("tester@camverz.com") && password.equals("camverz_tester_2026")) {
                Log.d(TAG, "🔓 Tester bypass credentials matched. Authenticating with backend...");
                authenticateWithBackend("google-play-reviewer-bypass-key-2026");
            } else {
                Toast.makeText(LoginActivity.this, "Invalid Tester Credentials", Toast.LENGTH_SHORT).show();
            }
        });
        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.cancel());

        builder.show();
    }

    private void checkInstallReferrer() {
        if (getSharedPreferences("camverz_prefs", MODE_PRIVATE).getBoolean("referrer_checked", false)) {
            return;
        }

        try {
            final InstallReferrerClient referrerClient = InstallReferrerClient.newBuilder(this).build();
            referrerClient.startConnection(new InstallReferrerStateListener() {
                @Override
                public void onInstallReferrerSetupFinished(int responseCode) {
                    if (responseCode == InstallReferrerClient.InstallReferrerResponse.OK) {
                        try {
                            ReferrerDetails response = referrerClient.getInstallReferrer();
                            String referrerUrl = response.getInstallReferrer();
                            if (referrerUrl != null && !referrerUrl.isEmpty()) {
                                Log.d(TAG, "Install Referrer: " + referrerUrl);
                                String refCode = null;
                                if (referrerUrl.contains("utm_campaign=")) {
                                    int startIndex = referrerUrl.indexOf("utm_campaign=") + "utm_campaign=".length();
                                    int endIndex = referrerUrl.indexOf("&", startIndex);
                                    if (endIndex == -1) {
                                        refCode = referrerUrl.substring(startIndex);
                                    } else {
                                        refCode = referrerUrl.substring(startIndex, endIndex);
                                    }
                                } else if (!referrerUrl.contains("=") && !referrerUrl.contains("&")) {
                                    refCode = referrerUrl;
                                } else {
                                    if (referrerUrl.contains("ref=")) {
                                        int startIndex = referrerUrl.indexOf("ref=") + 4;
                                        int endIndex = referrerUrl.indexOf("&", startIndex);
                                        refCode = (endIndex == -1) ? referrerUrl.substring(startIndex) : referrerUrl.substring(startIndex, endIndex);
                                    } else if (referrerUrl.contains("referrer=")) {
                                        int startIndex = referrerUrl.indexOf("referrer=") + 9;
                                        int endIndex = referrerUrl.indexOf("&", startIndex);
                                        refCode = (endIndex == -1) ? referrerUrl.substring(startIndex) : referrerUrl.substring(startIndex, endIndex);
                                    }
                                }

                                if (refCode != null && !refCode.trim().isEmpty()) {
                                    String finalCode = refCode.trim().toUpperCase();
                                    getSharedPreferences("camverz_prefs", MODE_PRIVATE)
                                            .edit()
                                            .putString("affiliate_ref", finalCode)
                                            .apply();
                                    Log.d(TAG, "Referral Code captured & saved: " + finalCode);
                                }
                            }
                            getSharedPreferences("camverz_prefs", MODE_PRIVATE)
                                    .edit()
                                    .putBoolean("referrer_checked", true)
                                    .apply();
                            referrerClient.endConnection();
                        } catch (Exception e) {
                            Log.w(TAG, "Error getting referrer details", e);
                        }
                    }
                }

                @Override
                public void onInstallReferrerServiceDisconnected() {
                    // Disconnected
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "Error initializing InstallReferrerClient", e);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @androidx.annotation.NonNull String[] permissions, @androidx.annotation.NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 101) {
            if (grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "✅ GET_ACCOUNTS permission granted. Launching Google Sign-In...");
                signInWithGoogle();
            } else {
                Log.w(TAG, "❌ GET_ACCOUNTS permission denied");
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Permission Required")
                        .setMessage("Kripya device accounts access allow kijiye taaki aapka device identity securely verify kiya ja sake.")
                        .setPositiveButton("OK", null)
                        .show();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (appUpdateHelper != null) {
            appUpdateHelper.checkUpdateInProgress();
        }
    }
}
