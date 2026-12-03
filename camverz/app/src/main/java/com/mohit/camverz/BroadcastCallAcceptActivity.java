package com.mohit.camverz;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.gson.JsonObject;
import com.mohit.camverz.api.ApiClient;
import com.mohit.camverz.api.TokenManager;

import java.util.HashMap;
import java.util.Map;

import de.hdodenhof.circleimageview.CircleImageView;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Production-grade Broadcast Call Accept Activity.
 * Handles instant one-tap connection to broadcast matching video calls.
 * Enforces female profile verification before live connection.
 * Handles first-come-first-served concurrency and race condition fallbacks.
 */
public class BroadcastCallAcceptActivity extends BaseActivity {

    private static final String TAG = "BroadcastCallAccept";
    private static final int REQ_CODE_VERIFY = 9012;

    private CircleImageView ivCallerAvatar;
    private View pulseRing;
    private TextView tvCallerName;
    private TextView tvCallStatus;
    private ProgressBar progressBar;
    private LinearLayout layoutAlertBox;
    private TextView tvAlertMessage;
    private MaterialButton btnBottomAction;
    private ImageButton btnClose;

    private String broadcastId;
    private String callerId;
    private String callerName;
    private String callerAvatar;
    private String category;

    private boolean isConnecting = false;
    private ObjectAnimator pulseAnimator;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        NotificationHelper.cancelIncomingCallNotification(this);
        // Warm up Socket.IO in parallel while HTTP accept request runs (eliminates cold-start room join delay)
        try {
            SocketManager.getInstance();
        } catch (Exception ignored) {}
        setContentView(R.layout.activity_broadcast_call_accept);

        initViews();
        extractIntentData();
        setupPulseAnimation();

        checkVerificationAndProceed();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        NotificationHelper.cancelIncomingCallNotification(this);
        isConnecting = false;
        extractIntentData();
        checkVerificationAndProceed();
    }

    private void initViews() {
        ivCallerAvatar = findViewById(R.id.ivCallerAvatar);
        pulseRing = findViewById(R.id.pulseRing);
        tvCallerName = findViewById(R.id.tvCallerName);
        tvCallStatus = findViewById(R.id.tvCallStatus);
        progressBar = findViewById(R.id.progressBar);
        layoutAlertBox = findViewById(R.id.layoutAlertBox);
        tvAlertMessage = findViewById(R.id.tvAlertMessage);
        btnBottomAction = findViewById(R.id.btnBottomAction);
        btnClose = findViewById(R.id.btnClose);

        btnClose.setOnClickListener(v -> finish());
        btnBottomAction.setOnClickListener(v -> handleBottomActionClick());
    }

    private void extractIntentData() {
        Intent intent = getIntent();
        if (intent == null) return;

        broadcastId = intent.getStringExtra("broadcastId");
        callerId = intent.getStringExtra("callerId");
        callerName = intent.getStringExtra("callerName");
        callerAvatar = intent.getStringExtra("callerAvatar");
        category = intent.getStringExtra("category");

        if (callerName != null && !callerName.trim().isEmpty()) {
            tvCallerName.setText(callerName);
        } else {
            tvCallerName.setText("Camverz User");
        }

        AvatarHelper.loadAvatar(this, callerAvatar, callerName, ivCallerAvatar);
    }

    private void setupPulseAnimation() {
        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
                pulseRing,
                PropertyValuesHolder.ofFloat("scaleX", 1.0f, 1.35f),
                PropertyValuesHolder.ofFloat("scaleY", 1.0f, 1.35f),
                PropertyValuesHolder.ofFloat("alpha", 0.4f, 0.0f)
        );
        pulseAnimator.setDuration(1200);
        pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnimator.setRepeatMode(ValueAnimator.RESTART);
        pulseAnimator.start();
    }

    private void checkVerificationAndProceed() {
        TokenManager tokenManager = TokenManager.getInstance(this);
        String gender = tokenManager.getUserGender();
        boolean isFemale = "female".equalsIgnoreCase(gender);
        boolean isVerified = tokenManager.isVerified();

        if (isFemale && !isVerified) {
            // Female user must complete verification first
            showVerificationRequiredUI();
        } else {
            // Male or already verified female -> connect immediately!
            acceptCallOnServer();
        }
    }

    private void showVerificationRequiredUI() {
        if (pulseAnimator != null) pulseAnimator.cancel();
        pulseRing.setVisibility(View.GONE);
        progressBar.setVisibility(View.GONE);

        tvCallStatus.setText("Profile Verification Required");
        layoutAlertBox.setVisibility(View.VISIBLE);
        tvAlertMessage.setText("⚠️ Female users must complete quick face verification before answering live video calls.");

        btnBottomAction.setText("Verify Profile Now");
        btnBottomAction.setTag("VERIFY");
    }

    private void acceptCallOnServer() {
        if (broadcastId == null || broadcastId.isEmpty()) {
            showErrorUI("Invalid call broadcast link.", false);
            return;
        }

        if (isConnecting) return;
        isConnecting = true;

        progressBar.setVisibility(View.VISIBLE);
        layoutAlertBox.setVisibility(View.GONE);
        tvCallStatus.setText("Connecting you to " + (callerName != null ? callerName : "match") + "...");
        btnBottomAction.setText("Cancel");
        btnBottomAction.setTag("CANCEL");

        Map<String, Object> body = new HashMap<>();
        body.put("broadcastId", broadcastId);

        ApiClient.getInstance(this).getApi().acceptBroadcastCall(body).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (isFinishing() || isDestroyed()) return;
                isConnecting = false;

                if (response.isSuccessful() && response.body() != null) {
                    JsonObject res = response.body();
                    boolean ok = res.has("ok") && res.get("ok").getAsBoolean();

                    if (ok) {
                        String peer = res.has("peerId") ? res.get("peerId").getAsString() : callerId;
                        String pName = res.has("peerName") ? res.get("peerName").getAsString() : callerName;
                        String pAvatar = res.has("peerAvatar") ? res.get("peerAvatar").getAsString() : callerAvatar;
                        String room = res.has("roomName") ? res.get("roomName").getAsString() : null;

                        tvCallStatus.setText("Connected! Opening call...");
                        transitionToCall(peer, pName, pAvatar, room);
                        return;
                    }
                }

                // Handle error responses
                int code = response.code();
                if (code == 403) {
                    showVerificationRequiredUI();
                } else if (code == 409) {
                    showErrorUI("⚡ Someone else connected to this call first! Be quicker next time.", true);
                } else if (code == 410) {
                    showErrorUI("The caller left or this call expired.", true);
                } else {
                    showErrorUI("Call connection failed. Please try again.", true);
                }
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                if (isFinishing() || isDestroyed()) return;
                isConnecting = false;
                Log.e(TAG, "acceptBroadcastCall API failure", t);
                showErrorUI("Network error connecting to call. Please check connection.", true);
            }
        });
    }

    private void showErrorUI(String message, boolean canSearchNow) {
        if (pulseAnimator != null) pulseAnimator.cancel();
        pulseRing.setVisibility(View.GONE);
        progressBar.setVisibility(View.GONE);

        tvCallStatus.setText("Call Unavailable");
        layoutAlertBox.setVisibility(View.VISIBLE);
        tvAlertMessage.setText(message);

        if (canSearchNow) {
            btnBottomAction.setText("Search My Own Match");
            btnBottomAction.setTag("SEARCH");
        } else {
            btnBottomAction.setText("Close");
            btnBottomAction.setTag("CLOSE");
        }
    }

    private void handleBottomActionClick() {
        Object tag = btnBottomAction.getTag();
        String action = tag != null ? tag.toString() : "CANCEL";

        if ("VERIFY".equals(action)) {
            Intent verifyIntent = new Intent(this, VerificationActivity.class);
            startActivityForResult(verifyIntent, REQ_CODE_VERIFY);
        } else if ("SEARCH".equals(action)) {
            Intent searchIntent = new Intent(this, ConnectingActivity.class);
            if (category != null) searchIntent.putExtra("category", category);
            startActivity(searchIntent);
            finish();
        } else {
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CODE_VERIFY) {
            TokenManager tokenManager = TokenManager.getInstance(this);
            if (resultCode == RESULT_OK || tokenManager.isVerified()) {
                tokenManager.setVerified(true);
                Toast.makeText(this, "✅ Profile verified! Connecting to call...", Toast.LENGTH_SHORT).show();
                acceptCallOnServer();
            } else {
                Toast.makeText(this, "Profile verification was not completed.", Toast.LENGTH_SHORT).show();
                showVerificationRequiredUI();
            }
        }
    }

    private void transitionToCall(String peer, String pName, String pAvatar, String room) {
        Intent callIntent = new Intent(this, CallActivity.class);
        callIntent.putExtra("peer", peer);
        callIntent.putExtra("callerId", peer);
        callIntent.putExtra("targetUserId", peer);
        callIntent.putExtra("peerName", pName);
        callIntent.putExtra("callerName", pName);
        callIntent.putExtra("peerAvatar", pAvatar);
        callIntent.putExtra("callerAvatar", pAvatar);
        if (room != null && !room.isEmpty()) {
            callIntent.putExtra("roomName", room);
        }
        callIntent.putExtra("isVideoCall", true);
        callIntent.putExtra("isCaller", false);
        callIntent.putExtra("isPrivateCall", false);
        callIntent.putExtra("isBotCall", false);
        callIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        startActivity(callIntent);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        CallRingtoneManager.getInstance().stop();
        if (pulseAnimator != null) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }
    }
}
