package com.mohit.camverz;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
// import com.applovin.mediation.ads.MaxInterstitialAd;
// import com.applovin.mediation.MaxAd;
// import com.applovin.mediation.MaxAdListener;
// import com.applovin.mediation.MaxError;
import com.google.gson.JsonObject;
import com.mohit.camverz.api.ApiClient;
import com.mohit.camverz.api.ApiService;
import com.mohit.camverz.api.TokenManager;

import de.hdodenhof.circleimageview.CircleImageView;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONException;
import org.json.JSONObject;
import org.webrtc.AudioSource;
import io.socket.emitter.Emitter;

import org.webrtc.AudioTrack;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.DataChannel;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpReceiver;
import org.webrtc.RtpTransceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.SurfaceViewRenderer;
import org.webrtc.VideoCapturer;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

import io.socket.client.Socket;

public class CallActivity extends BaseActivity {

    private static final String TAG = "CALL_ACTIVITY";
    private static final int PERMISSION_REQ = 101;

    // Optimized 360p portrait video configuration to minimize data usage, bandwidth & server costs
    private static final int VIDEO_WIDTH = 360;
    private static final int VIDEO_HEIGHT = 640;
    private static final int VIDEO_FPS = 30;

    private SurfaceViewRenderer localView, remoteView;
    private ImageButton btnMute, btnSwitchCamera, btnEnd, btnToggleVideo, btnSpeaker;
    private RelativeLayout controlsContainer, callContainer;
    private FrameLayout localViewContainer;
    private LinearLayout bottomControls, topUserInfoBar;
    private CircleImageView peerAvatar;
    private TextView connectionStatus, peerName, followButton;
    private View connectionDot;
    private androidx.cardview.widget.CardView followButtonCard;

    private RelativeLayout remoteAvatarOverlay;
    private FrameLayout localAvatarOverlay;
    private ImageView remoteAvatarBlurBg;
    private CircleImageView remoteAvatarLarge, localAvatarSmall;
    private TextView remoteAvatarNameText, remoteAvatarStatusText;

    private boolean isMuted = false, isVideoOff = false, isSpeakerOn = false;
    private boolean isCameraSwitching = false;
    private boolean areControlsVisible = true;
    private boolean turnFallbackAttempted = false; // Track if TURN fallback was triggered
    private volatile boolean isReconnectingIce = false; // Guard against CLOSED callback during TURN swap
    private volatile boolean botVideoPrepared = false; // Guard against premature 0ms MediaPlayer completion
    private boolean isCaller = false;
    private boolean isPrivateCall = false;
    private boolean isVideoCall = true;
    private boolean isBotCall = false;
    private String botVideoUrl = null;
    private String botAssetPath = null;
    private CenterCropVideoView botVideoView;
    private boolean connectionAnimationActive = true;
    private boolean isCallAccepted = false;
    private boolean isCameraCapturing = false;

    private final List<IceCandidate> pendingIceCandidates = java.util.Collections.synchronizedList(new ArrayList<>());
    private volatile boolean isRemoteDescriptionSet = false;
    private volatile SessionDescription pendingRemoteOffer = null;

    private Object audioFocusRequest = null; // Use Object to support API < 26 and API >= 26
    private final android.media.AudioManager.OnAudioFocusChangeListener audioFocusChangeListener = focusChange -> {
        Log.d(TAG, "OnAudioFocusChangeListener: " + focusChange);
    };

    private void requestAudioFocus() {
        if (audioManager == null) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                android.media.AudioAttributes playbackAttributes = new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build();
                android.media.AudioFocusRequest focusRequest = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(playbackAttributes)
                        .setAcceptsDelayedFocusGain(true)
                        .setOnAudioFocusChangeListener(audioFocusChangeListener)
                        .build();
                audioFocusRequest = focusRequest;
                audioManager.requestAudioFocus(focusRequest);
            } else {
                audioManager.requestAudioFocus(audioFocusChangeListener, android.media.AudioManager.STREAM_VOICE_CALL, android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error requesting audio focus: " + e.getMessage());
        }
    }

    private void abandonAudioFocus() {
        if (audioManager == null) return;
        try {
            audioManager.setMode(android.media.AudioManager.MODE_NORMAL);
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && audioFocusRequest instanceof android.media.AudioFocusRequest) {
                audioManager.abandonAudioFocusRequest((android.media.AudioFocusRequest) audioFocusRequest);
                audioFocusRequest = null;
            } else {
                audioManager.abandonAudioFocus(audioFocusChangeListener);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error abandoning audio focus: " + e.getMessage());
        }
    }

    private android.os.PowerManager.WakeLock wakeLock = null;

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                android.os.PowerManager pm = (android.os.PowerManager) getSystemService(android.content.Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "Camverz:CallWakeLock");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(60 * 60 * 1000L); // 1 hour safety timeout
                Log.d(TAG, "🔒 Call WakeLock acquired");
            }
        } catch (Exception e) {
            Log.e(TAG, "Error acquiring WakeLock", e);
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
                Log.d(TAG, "🔓 Call WakeLock released");
            }
        } catch (Exception e) {
            Log.e(TAG, "Error releasing WakeLock", e);
        }
    }

    private void drainRemoteIceCandidates() {
        synchronized (pendingIceCandidates) {
            isRemoteDescriptionSet = true;
            Log.d(TAG, "Draining " + pendingIceCandidates.size() + " remote ICE candidates");
            for (IceCandidate candidate : pendingIceCandidates) {
                if (peerConnection != null) {
                    peerConnection.addIceCandidate(candidate);
                }
            }
            pendingIceCandidates.clear();
        }
    }

    private EglBase eglBase;
    private VideoCapturer videoCapturer;
    private PeerConnectionFactory factory;
    private PeerConnection peerConnection;
    private SurfaceTextureHelper surfaceTextureHelper;
    private Emitter.Listener receivePrivateOfferListener;
    private Emitter.Listener receivePrivateAnswerListener;
    private Emitter.Listener receivePrivateIceListener;
    private Emitter.Listener privateCallAcceptedListener;
    private Emitter.Listener privateCallRejectedListener;
    private Emitter.Listener privateCallEndedListener;
    private Emitter.Listener callFailedListener;
    private Emitter.Listener privateCallCancelledListener;

    private VideoTrack localVideoTrack;
    private AudioTrack localAudioTrack;
    private VideoTrack remoteVideoTrack;
    private AudioTrack remoteAudioTrack;

    private String peerId, myUid, roomName;
    private String peerNameValue, peerAvatarUrl;
    private Socket socket;
    private Emitter.Listener socketConnectListener;
    private Emitter.Listener peerReadyListener;
    private Emitter.Listener receiveOfferListener;
    private Emitter.Listener receiveAnswerListener;
    private Emitter.Listener receiveIceListener;
    private Emitter.Listener peerDisconnectedListener;
    private Emitter.Listener callControlListener;

    private boolean isAdLoading = false;
    private boolean isInitiator = false;

    private long callConnectedTime = 0;
    private android.os.Handler limitCountdownHandler;
    private Runnable limitCountdownRunnable;

    private final android.content.BroadcastReceiver headsetReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context context, android.content.Intent intent) {
            String action = intent.getAction();
            if (android.content.Intent.ACTION_HEADSET_PLUG.equals(action) ||
                android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED.equals(action) ||
                android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
                updateAudioRouting();
            }
        }
    };
    private boolean callEnded = false;
    private boolean isFollowing = false;
    private boolean isUpdatingFollow = false;

    private ApiService api;
    private TokenManager tokenManager;
    private android.media.AudioManager audioManager;

    private final Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private final Handler autoHideHandler = new Handler(Looper.getMainLooper());
    private Runnable autoHideRunnable;
    private final Runnable timeoutRunnable = () -> {
        if (!callEnded) {
            // If call is actively established, never let a connection timeout cut the call!
            if (callConnectedTime > 0) {
                Log.d(TAG, "Call is already actively connected. Ignoring connection timeout.");
                return;
            }
            Toast.makeText(CallActivity.this, "Call Timed Out!", Toast.LENGTH_SHORT).show();
            disconnect();
        }
    };

    private class SimpleSdp implements SdpObserver {
        private final String eventName;
        private final boolean isRemote;
        private final Runnable onSetSuccessAction;

        public SimpleSdp(String eventName, boolean isRemote) {
            this(eventName, isRemote, null);
        }

        public SimpleSdp(String eventName, boolean isRemote, Runnable onSetSuccessAction) {
            this.eventName = eventName;
            this.isRemote = isRemote;
            this.onSetSuccessAction = onSetSuccessAction;
        }

        @Override public void onCreateSuccess(SessionDescription s) { Log.d(TAG, eventName + " - onCreateSuccess"); }
        @Override public void onSetSuccess() {
            Log.d(TAG, eventName + " - onSetSuccess");
            if (isRemote) {
                drainRemoteIceCandidates();
            }
            if (onSetSuccessAction != null) {
                onSetSuccessAction.run();
            }
        }
        @Override public void onCreateFailure(String s) { Log.e(TAG, eventName + " - onCreateFailure: " + s); }
        @Override public void onSetFailure(String s) { Log.e(TAG, eventName + " - onSetFailure: " + s); }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (isVpnActive()) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("VPN Detected")
                .setMessage("Please turn off your VPN for video calling to work properly. VPN connections cause calls to fail.\n\nBehtar video call quality ke liye kripya apna VPN/Proxy band kijiye.")
                .setCancelable(false)
                .setPositiveButton("OK", (dialog, which) -> finish())
                .show();
            return;
        }

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_call);

        boolean isDebug = com.mohit.camverz.BuildConfig.DEBUG;
        if (!isDebug) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }

        // Ensure screen remains ON and awake throughout any call (regardless of Android version)
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        acquireWakeLock();

        // Cancel any lingering ringing notification immediately
        NotificationHelper.cancelIncomingCallNotification(this);
        CallRingtoneManager.getInstance().stop();

        // Allow incoming call to wake screen and show over keyguard/lockscreen
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
            android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(android.content.Context.KEYGUARD_SERVICE);
            if (km != null) {
                km.requestDismissKeyguard(this, null);
            }
        } else {
            getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD |
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            );
        }

        api = ApiClient.getInstance(this).getApi();
        tokenManager = TokenManager.getInstance(this);

        peerId = getIntent().getStringExtra("peer");
        if (peerId == null || peerId.isEmpty()) {
            peerId = getIntent().getStringExtra("targetUserId");
        }
        if (peerId == null || peerId.isEmpty()) {
            peerId = getIntent().getStringExtra("callerId");
        }
        if (peerId == null || peerId.isEmpty()) {
            peerId = getIntent().getStringExtra("userId");
        }

        isCaller = getIntent().getBooleanExtra("isCaller", false);
        isPrivateCall = getIntent().getBooleanExtra("isPrivateCall", false);
        isVideoCall = getIntent().getBooleanExtra("isVideoCall", true);
        isBotCall = getIntent().getBooleanExtra("isBotCall", false);
        botVideoUrl = getIntent().getStringExtra("botVideoUrl");
        botAssetPath = getIntent().getStringExtra("botAssetPath");
        isCallAccepted = !isCaller;

        myUid = tokenManager.getUserId();
        socket = SocketManager.getInstance();

        if (myUid == null || peerId == null) {
            finish();
            return;
        }

        roomName = getIntent().getStringExtra("roomName");
        if (roomName == null || roomName.isEmpty()) {
            roomName = myUid.compareTo(peerId) < 0 ? myUid + "_" + peerId : peerId + "_" + myUid;
        }
        isInitiator = myUid.compareTo(peerId) < 0;

        CallManager.setIncomingCallPending(false);
        CallManager.setCallActive(true);
        CallManager.setCurrentPeerId(peerId);
        CallManager.setCurrentRoomName(roomName);

        initUI();
        checkPermissions();

        // Preload Dual Bidding (Interstitial & Rewarded) auctions for post-call monetization
        preloadPostCallDualBiddingAds();
    }
 
    @Override
    protected void setupAutomaticWindowInsets() {
        // Do NOT apply window inset margins to remoteView (SurfaceViewRenderer).
        // RemoteView must remain fullscreen without layout margin shifts.
    }

    @Override
    protected void onPause() {
        super.onPause();
        CamverzFirebaseMessagingService.isCallScreenActive = false;
        // Only stop videoCapturer when actually finishing or call ended
        // This avoids destroying camera session during temporary pauses, incoming notifications, or lockscreen events
        if (isFinishing() || callEnded) {
            if (videoCapturer != null && isCameraCapturing) {
                try {
                    videoCapturer.stopCapture();
                } catch (Exception e) {
                    Log.e(TAG, "Error stopping video capturer: " + e.getMessage());
                } finally {
                    isCameraCapturing = false;
                }
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (callContainer != null) {
            callContainer.setKeepScreenOn(true);
        }
        acquireWakeLock();
        CamverzFirebaseMessagingService.isCallScreenActive = true;
        if (videoCapturer != null && isVideoCall && !isVideoOff && !isCameraCapturing) {
            try {
                videoCapturer.startCapture(VIDEO_WIDTH, VIDEO_HEIGHT, VIDEO_FPS);
                isCameraCapturing = true;
            } catch (Exception e) {
                Log.e(TAG, "Error resuming video capturer: " + e.getMessage());
            }
        }
        // Ensure WebRTC surfaces re-render smoothly if screen was unlocked and views are initialized
        if (remoteView != null && eglBase != null) {
            remoteView.setKeepScreenOn(true);
            remoteView.requestLayout();
            if (remoteVideoTrack != null) {
                try {
                    remoteVideoTrack.removeSink(remoteView);
                    remoteVideoTrack.addSink(remoteView);
                } catch (Exception ignored) {}
            }
        }
        if (localView != null && eglBase != null) {
            localView.setKeepScreenOn(true);
            localView.requestLayout();
            if (localVideoTrack != null && isVideoCall && !isVideoOff) {
                try {
                    localVideoTrack.removeSink(localView);
                    localVideoTrack.addSink(localView);
                } catch (Exception ignored) {}
            }
        }
    }
    
    private void initUI() {
        localView = findViewById(R.id.localView);
        remoteView = findViewById(R.id.remoteView);
        botVideoView = findViewById(R.id.botVideoView);
        btnMute = findViewById(R.id.btnMute);
        btnSwitchCamera = findViewById(R.id.btnSwitchCamera);
        btnEnd = findViewById(R.id.btnEnd);
        btnToggleVideo = findViewById(R.id.btnToggleVideo);
        btnSpeaker = findViewById(R.id.btnSpeaker);
        controlsContainer = findViewById(R.id.controls_container);
        callContainer = findViewById(R.id.call_container);
        if (callContainer != null) {
            callContainer.setKeepScreenOn(true);
        }
        if (remoteView != null) {
            remoteView.setKeepScreenOn(true);
        }
        if (localView != null) {
            localView.setKeepScreenOn(true);
        }
        localViewContainer = findViewById(R.id.local_view_container);
        bottomControls = findViewById(R.id.bottom_controls);
        topUserInfoBar = findViewById(R.id.top_user_info_bar);
        connectionStatus = findViewById(R.id.connection_status);
        connectionDot = findViewById(R.id.connection_dot);
        peerAvatar = findViewById(R.id.peer_avatar);
        peerName = findViewById(R.id.peer_name);
        followButton = findViewById(R.id.follow_button);
        followButtonCard = findViewById(R.id.follow_button_card);

        remoteAvatarOverlay = findViewById(R.id.remote_avatar_overlay);
        localAvatarOverlay = findViewById(R.id.local_avatar_overlay);
        remoteAvatarBlurBg = findViewById(R.id.remote_avatar_blur_bg);
        remoteAvatarLarge = findViewById(R.id.remote_avatar_large);
        localAvatarSmall = findViewById(R.id.local_avatar_small);
        remoteAvatarNameText = findViewById(R.id.remote_avatar_name_text);
        remoteAvatarStatusText = findViewById(R.id.remote_avatar_status_text);

        isSpeakerOn = isVideoCall;
        updateSpeakerButtonUI();
        updateMuteButtonUI();
        updateVideoButtonUI();

        btnMute.setOnClickListener(v -> toggleMute());
        btnSwitchCamera.setOnClickListener(v -> switchCamera());
        btnEnd.setOnClickListener(v -> disconnect());
        btnToggleVideo.setOnClickListener(v -> toggleVideo());
        if (followButton != null) {
            followButton.setOnClickListener(v -> handleFollowClick());
        }
        if (followButtonCard != null) {
            followButtonCard.setOnClickListener(v -> handleFollowClick());
        }
        ImageButton btnReportCall = findViewById(R.id.btn_report_call);
        if (btnReportCall != null) {
            btnReportCall.setOnClickListener(v -> {
                String peerNameStr = peerName != null ? peerName.getText().toString() : "";
                SafetyFeedbackDialog.show(CallActivity.this, peerId, peerNameStr);
            });
        }

        AvatarHelper.loadAvatar(this, null, tokenManager.getUserAvatar(), tokenManager.getUserName(), localAvatarSmall);
        
        // Show remote avatar overlay while calling / connecting
        if (remoteAvatarOverlay != null) {
            remoteAvatarOverlay.setVisibility(View.VISIBLE);
        }
        
        if (!isVideoCall) {
            localViewContainer.setVisibility(View.GONE);
            btnToggleVideo.setVisibility(View.GONE);
            btnSwitchCamera.setVisibility(View.GONE);
            if (btnSpeaker != null) btnSpeaker.setVisibility(View.VISIBLE);
            
            // For audio calls, force earpiece default or speaker based on preference
            if (remoteAvatarStatusText != null) {
                remoteAvatarStatusText.setText(isPrivateCall && isCaller && !isCallAccepted ? "Calling..." : "Voice Call");
            }
        } else {
            if (remoteAvatarStatusText != null) {
                remoteAvatarStatusText.setText(isPrivateCall && isCaller && !isCallAccepted ? "Calling..." : "Connecting...");
            }
        }
        
        ViewCompat.setOnApplyWindowInsetsListener(topUserInfoBar, (v, insets) -> {
            androidx.core.graphics.Insets statusBarInsets = insets.getInsets(WindowInsetsCompat.Type.statusBars());
            int minTop = (int) (44 * getResources().getDisplayMetrics().density);
            int topPadding = Math.max(statusBarInsets.top + (int) (6 * getResources().getDisplayMetrics().density), minTop);
            v.setPadding(v.getPaddingLeft(), topPadding, v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });

        remoteView.setOnClickListener(v -> {
            if (isVideoCall) {
                toggleControlsVisibility();
            }
        });
        setupDraggableLocalView();
        setupButtonAnimations();
        
        // Peer user info header and call controls remain visible throughout the call
        areControlsVisible = true;
        topUserInfoBar.setVisibility(View.VISIBLE);
        topUserInfoBar.setAlpha(1.0f);
        topUserInfoBar.setTranslationY(0f);
        bottomControls.setVisibility(View.VISIBLE);
        bottomControls.setAlpha(1.0f);
        bottomControls.setTranslationY(0f);
        startConnectionAnimation();
        loadPeerUserInfo();
    }

    private void checkPermissions() {
        List<String> permissions = new ArrayList<>();
        permissions.add(Manifest.permission.CAMERA);
        permissions.add(Manifest.permission.RECORD_AUDIO);
        
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        
        List<String> listPermissionsNeeded = new ArrayList<>();
        for (String p : permissions) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                listPermissionsNeeded.add(p);
            }
        }
        
        if (!listPermissionsNeeded.isEmpty()) {
            ActivityCompat.requestPermissions(this, listPermissionsNeeded.toArray(new String[0]), PERMISSION_REQ);
        } else {
            startCall();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQ && grantResults.length > 0) {
            boolean allGranted = true;
            for (int i = 0; i < permissions.length; i++) {
                String permission = permissions[i];
                int result = grantResults[i];
                // BLUETOOTH_CONNECT is optional; we only fail if CAMERA or RECORD_AUDIO are denied
                if (result != PackageManager.PERMISSION_GRANTED) {
                    if (permission.equals(Manifest.permission.CAMERA) || permission.equals(Manifest.permission.RECORD_AUDIO)) {
                        allGranted = false;
                    }
                }
            }
            if (allGranted) {
                startCall();
            } else {
                Toast.makeText(this, "Camera & Audio permissions are required.", Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    private void startCall() {
        if (isBotCall) {
            startBotCall();
            return;
        }
        CallManager.setIncomingCallPending(false);
        CallManager.setCallActive(true);
        CallManager.setCurrentPeerId(peerId);
        CallManager.setCurrentRoomName(roomName);
        NotificationHelper.cancelIncomingCallNotification(this);
        CallRingtoneManager.getInstance().stop();
        setupViews();
        initWebRTC();
        setupSocket();
        initPeerConnection();
        if (socket != null && socket.connected()) {
            emitRegisterAndJoinCallRoom();
        } else if (socket != null) {
            Log.d(TAG, "⏳ Socket not connected yet in CallActivity (cold start); waiting for EVENT_CONNECT to join room: " + roomName);
            socket.connect();
            // Force fresh reconnect if socket was stuck in background backoff after 2s
            timeoutHandler.postDelayed(() -> {
                if (!callEnded && !isBotCall && socket != null && !socket.connected()) {
                    Log.w(TAG, "🔄 Forcing fresh Socket.IO reconnect in CallActivity...");
                    socket.disconnect();
                    socket.connect();
                }
            }, 2000);
        }
        if (isPrivateCall && isCaller) {
            sendStartPrivateCall();
        }
        if (isPrivateCall && !isCaller) {
            sendAcceptPrivateCall();
        }

        // Route WebRTC call audio to Speakerphone or Earphones dynamically
        try {
            audioManager = (android.media.AudioManager) getSystemService(android.content.Context.AUDIO_SERVICE);
            if (audioManager != null) {
                audioManager.setMode(android.media.AudioManager.MODE_IN_COMMUNICATION);
                requestAudioFocus();
                updateAudioRouting();
                
                // Register dynamic listener for earphones plug/unplug events + bluetooth device connect/disconnect
                android.content.IntentFilter filter = new android.content.IntentFilter();
                filter.addAction(android.content.Intent.ACTION_HEADSET_PLUG);
                filter.addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED);
                filter.addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED);
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(headsetReceiver, filter, android.content.Context.RECEIVER_EXPORTED);
                } else {
                    registerReceiver(headsetReceiver, filter);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error setting up AudioManager: " + e.getMessage());
        }

        if (isCaller) {
            if (connectionStatus != null) {
                connectionStatus.setText("Calling...");
            }
            // Start outgoing dial tone while waiting for receiver to pick up
            CallRingtoneManager.getInstance().startOutgoingRinging();
            timeoutHandler.postDelayed(timeoutRunnable, 45000); // 45s ringing timeout for caller
        } else {
            if (connectionStatus != null) {
                connectionStatus.setText("Connecting...");
            }
            timeoutHandler.postDelayed(timeoutRunnable, 30000); // 30s connection timeout (covers cold start + TURN fallback)
        }
    }

    private void emitRegisterAndJoinCallRoom() {
        if (socket == null || callEnded || isBotCall) return;
        try {
            if (myUid != null && !myUid.isEmpty()) {
                JSONObject regObj = new JSONObject();
                regObj.put("uid", myUid);
                socket.emit("register-user", regObj);
            }
            if (roomName != null && !roomName.isEmpty()) {
                Log.d(TAG, "📤 Emitting join-call-room for room: " + roomName);
                JSONObject roomInfo = new JSONObject();
                roomInfo.put("room", roomName);
                roomInfo.put("uid", myUid);
                socket.emit("join-call-room", roomInfo);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error emitting register-user / join-call-room: " + e.getMessage());
        }
    }

    private void startBotCall() {
        Log.d(TAG, "🤖 [Level 3] Starting Bot Call with peer: " + peerId);
        CallManager.setIncomingCallPending(false);
        CallManager.setCallActive(true);
        CallManager.setCurrentPeerId(peerId);
        CallManager.setCurrentRoomName(roomName);
        NotificationHelper.cancelIncomingCallNotification(this);
        CallRingtoneManager.getInstance().stop();
        if (timeoutHandler != null) {
            timeoutHandler.removeCallbacks(timeoutRunnable);
        }

        setupViews();
        initWebRTC(); // Starts local camera capturer and attaches localView

        if (remoteView != null) {
            remoteView.setVisibility(View.GONE);
        }
        if (remoteAvatarOverlay != null) {
            remoteAvatarOverlay.setVisibility(View.GONE);
        }

        if (botVideoView != null) {
            botVideoView.setVisibility(View.VISIBLE);
            playBotVideo();
        }

        markConnected();
        if (callConnectedTime == 0) {
            callConnectedTime = System.currentTimeMillis();
            startLimitCountdown();
        }

        // Setup Audio routing
        try {
            audioManager = (android.media.AudioManager) getSystemService(android.content.Context.AUDIO_SERVICE);
            if (audioManager != null) {
                audioManager.setMode(android.media.AudioManager.MODE_IN_COMMUNICATION);
                requestAudioFocus();
                updateAudioRouting();
            }
        } catch (Exception ignored) {}


    }

    private void playBotVideo() {
        if (botVideoView == null) return;
        try {
            if (remoteView != null) remoteView.setVisibility(View.GONE);
            if (remoteAvatarOverlay != null) remoteAvatarOverlay.setVisibility(View.GONE);
            botVideoView.setVisibility(View.VISIBLE);

            botVideoPrepared = false;
            botVideoView.setOnPreparedListener(mp -> {
                Log.d(TAG, "▶️ Bot video onPrepared callback fired!");
                botVideoPrepared = true;
                try {
                    mp.setLooping(false);
                    mp.setVolume(1.0f, 1.0f);
                    int vw = mp.getVideoWidth();
                    int vh = mp.getVideoHeight();
                    if (botVideoView != null && vw > 0 && vh > 0) {
                        botVideoView.setVideoDimensions(vw, vh);
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Error configuring mediaPlayer in onPrepared", e);
                }
                if (remoteAvatarOverlay != null) {
                    remoteAvatarOverlay.setVisibility(View.GONE);
                }
                botVideoView.start();
                Log.d(TAG, "▶️ Bot video started playing!");
            });

            botVideoView.setOnCompletionListener(mp -> {
                if (!botVideoPrepared) {
                    Log.w(TAG, "⚠️ Ignoring premature bot VideoView completion before prepared.");
                    return;
                }
                Log.d(TAG, "⏹️ Bot video finished! Disconnecting call as other user ended.");
                runOnUiThread(() -> {
                    Toast.makeText(CallActivity.this, "User disconnected the call", Toast.LENGTH_SHORT).show();
                    disconnect();
                });
            });

            botVideoView.setOnErrorListener((mp, what, extra) -> {
                Log.e(TAG, "❌ Bot VideoView error: what=" + what + ", extra=" + extra);
                try {
                    botVideoView.setOnErrorListener(null);
                    // Fallback to local cached asset if remote streaming fails
                    String fallbackAsset = (botAssetPath != null && !botAssetPath.isEmpty()) 
                        ? botAssetPath 
                        : "bot_videos/gay_straightgirls/Video_!.mp4";
                    java.io.File cachedVideo = getOrExtractAssetVideo(fallbackAsset);
                    if (cachedVideo != null && cachedVideo.exists() && cachedVideo.length() > 50000) {
                        Log.d(TAG, "🤖 Falling back to local cached asset: " + cachedVideo.getAbsolutePath());
                        botVideoView.setVideoPath(cachedVideo.getAbsolutePath());
                        botVideoView.start();
                        return true;
                    }
                } catch (Exception ex) {
                    Log.e(TAG, "Failed fallback to local cached asset", ex);
                }
                return true;
            });

            // Prioritize dynamic server botVideoUrl so new videos added to backend/cloud play dynamically without PlayStore app updates!
            if (botVideoUrl != null && !botVideoUrl.trim().isEmpty()) {
                String baseUrl = com.mohit.camverz.BuildConfig.BASE_URL;
                String fullUrl = botVideoUrl.startsWith("http") ? botVideoUrl : baseUrl + botVideoUrl;
                Log.d(TAG, "🤖 Streaming dynamic bot video from server URL: " + fullUrl);
                botVideoView.setVideoURI(android.net.Uri.parse(fullUrl));
            } else {
                String assetPathToUse = (botAssetPath != null && !botAssetPath.isEmpty()) 
                    ? botAssetPath 
                    : "bot_videos/gay_straightgirls/Video_!.mp4";

                java.io.File cachedVideo = getOrExtractAssetVideo(assetPathToUse);
                if (cachedVideo != null && cachedVideo.exists() && cachedVideo.length() > 50000) {
                    Log.d(TAG, "🤖 Playing bot video from local cached asset: " + cachedVideo.getAbsolutePath() + " (size: " + cachedVideo.length() + ")");
                    botVideoView.setVideoPath(cachedVideo.getAbsolutePath());
                } else {
                    Log.w(TAG, "⚠️ No valid bot video source found.");
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error playing bot video", e);
        }
    }

    private java.io.File getOrExtractAssetVideo(String assetPath) {
        String[] candidatePaths = new String[] {
            assetPath,
            "bot_videos/gay_straightgirls/Video_!.mp4",
            "bot_videos/gay_straightgirls/video_1.mp4"
        };

        for (String path : candidatePaths) {
            if (path == null || path.isEmpty()) continue;
            try {
                java.io.File cacheFile = new java.io.File(getCacheDir(), "bot_vid_" + Math.abs(path.hashCode()) + ".mp4");
                if (cacheFile.exists() && cacheFile.length() > 50000) {
                    return cacheFile;
                }
                try (java.io.InputStream is = getAssets().open(path);
                     java.io.OutputStream os = new java.io.FileOutputStream(cacheFile)) {
                    byte[] buffer = new byte[32768];
                    int read;
                    while ((read = is.read(buffer)) != -1) {
                        os.write(buffer, 0, read);
                    }
                    os.flush();
                    if (cacheFile.length() > 50000) {
                        Log.d(TAG, "Successfully extracted asset video: " + path + " to " + cacheFile.getAbsolutePath());
                        return cacheFile;
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Could not extract asset candidate: " + path + " (" + e.getMessage() + ")");
            }
        }
        return null;
    }

    private void setupViews() {
        eglBase = EglBase.create();
        localView.init(eglBase.getEglBaseContext(), null);
        if (remoteView != null) {
            remoteView.init(eglBase.getEglBaseContext(), null);
            remoteView.setMirror(false);
            remoteView.setScalingType(org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FILL);
            remoteView.setEnableHardwareScaler(true);
            remoteView.setVisibility(View.VISIBLE);
        }
        localView.setZOrderMediaOverlay(true);
        localView.setMirror(true);
        localView.setScalingType(org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FILL);
        localView.setEnableHardwareScaler(true);
    }

    private void initWebRTC() {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(this).createInitializationOptions());

        // Build JavaAudioDeviceModule with software AEC and NS (hardware disabled to resolve driver feedback)
        org.webrtc.audio.AudioDeviceModule audioDeviceModule = org.webrtc.audio.JavaAudioDeviceModule.builder(this)
                .setUseHardwareAcousticEchoCanceler(false)
                .setUseHardwareNoiseSuppressor(false)
                .createAudioDeviceModule();

        factory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(audioDeviceModule)
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(eglBase.getEglBaseContext(), true, true))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(eglBase.getEglBaseContext()))
                .createPeerConnectionFactory();

        MediaConstraints audioConstraints = new MediaConstraints();
        audioConstraints.mandatory.add(new MediaConstraints.KeyValuePair("googEchoCancellation", "true"));
        audioConstraints.mandatory.add(new MediaConstraints.KeyValuePair("googNoiseSuppression", "true"));
        audioConstraints.mandatory.add(new MediaConstraints.KeyValuePair("googAutoGainControl", "true"));
        audioConstraints.mandatory.add(new MediaConstraints.KeyValuePair("googHighpassFilter", "true"));
        audioConstraints.mandatory.add(new MediaConstraints.KeyValuePair("googTypingNoiseDetection", "true"));
        audioConstraints.optional.add(new MediaConstraints.KeyValuePair("googAudioMirroring", "false"));
        AudioSource audioSource = factory.createAudioSource(audioConstraints);
        localAudioTrack = factory.createAudioTrack("AUDIO", audioSource);

        if (isVideoCall) {
            try {
                videoCapturer = createCapturer();
                surfaceTextureHelper = SurfaceTextureHelper.create("capture", eglBase.getEglBaseContext());
                VideoSource videoSource = factory.createVideoSource(videoCapturer.isScreencast());

                videoCapturer.initialize(surfaceTextureHelper, getApplicationContext(), videoSource.getCapturerObserver());
                videoCapturer.startCapture(VIDEO_WIDTH, VIDEO_HEIGHT, VIDEO_FPS);
                isCameraCapturing = true;

                localVideoTrack = factory.createVideoTrack("VIDEO", videoSource);
                localVideoTrack.addSink(localView);
            } catch (Exception e) {
                Log.e(TAG, "Error initializing video capture: " + e.getMessage());
            }
        }
    }

    private VideoCapturer createCapturer() {
        Camera2Enumerator enumerator = new Camera2Enumerator(this);
        for (String deviceName : enumerator.getDeviceNames()) {
            if (enumerator.isFrontFacing(deviceName)) {
                return enumerator.createCapturer(deviceName, null);
            }
        }
        return enumerator.createCapturer(enumerator.getDeviceNames()[0], null);
    }

    private synchronized void attachRemoteVideoTrack(VideoTrack track) {
        if (track == null) return;
        if (remoteVideoTrack == track) {
            Log.d(TAG, "attachRemoteVideoTrack: already attached same track");
            return;
        }
        Log.d(TAG, "attachRemoteVideoTrack: attaching remote video track " + track.id());
        if (remoteVideoTrack != null) {
            try {
                remoteVideoTrack.removeSink(remoteView);
            } catch (Exception e) {
                Log.e(TAG, "Error removing previous remote video sink", e);
            }
        }
        remoteVideoTrack = track;
        remoteVideoTrack.setEnabled(true);
        runOnUiThread(() -> {
            if (remoteView != null && remoteVideoTrack != null) {
                try {
                    remoteView.setVisibility(View.VISIBLE);
                    remoteVideoTrack.addSink(remoteView);
                } catch (Exception e) {
                    Log.e(TAG, "Error adding sink to remoteView", e);
                }
            }
            markConnected();
        });
    }

    private synchronized void attachRemoteAudioTrack(AudioTrack track) {
        if (track == null) return;
        if (remoteAudioTrack == track) {
            Log.d(TAG, "attachRemoteAudioTrack: already attached same track");
            return;
        }
        Log.d(TAG, "attachRemoteAudioTrack: attaching remote audio track " + track.id());
        remoteAudioTrack = track;
        remoteAudioTrack.setEnabled(true);
        remoteAudioTrack.setVolume(1.0);
        runOnUiThread(CallActivity.this::markConnected);
    }

    private void initPeerConnection() {
        List<PeerConnection.IceServer> iceServers = new ArrayList<>();
        iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("stun:stun3.l.google.com:19302").createIceServer());

        // OpenRelay TURN Servers for NAT Traversal on Mobile Networks
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer());

        PeerConnection.RTCConfiguration rtcConfig = new PeerConnection.RTCConfiguration(iceServers);
        rtcConfig.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        rtcConfig.bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE;
        rtcConfig.rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE;
        rtcConfig.continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY;
        rtcConfig.tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED;
        rtcConfig.iceTransportsType = PeerConnection.IceTransportsType.ALL;
        isRemoteDescriptionSet = false;
        pendingIceCandidates.clear();
        
        if (isFinishing() || isDestroyed() || factory == null) {
            Log.w(TAG, "Activity finishing/destroyed or factory is null in initializePeerConnection, skipping");
            return;
        }

        peerConnection = factory.createPeerConnection(rtcConfig, new PeerConnection.Observer() {
            @Override
            public void onIceCandidate(IceCandidate iceCandidate) {
                Log.d(TAG, "onIceCandidate: Sending ICE candidate");
                sendIce(iceCandidate);
            }

            @Override
            public void onTrack(RtpTransceiver transceiver) {
                Log.d(TAG, "onTrack: Remote track received");
                if (transceiver != null && transceiver.getReceiver() != null && transceiver.getReceiver().track() != null) {
                    org.webrtc.MediaStreamTrack track = transceiver.getReceiver().track();
                    if (track instanceof VideoTrack) {
                        attachRemoteVideoTrack((VideoTrack) track);
                    } else if (track instanceof AudioTrack) {
                        attachRemoteAudioTrack((AudioTrack) track);
                    }
                }
            }
            
            @Override public void onConnectionChange(PeerConnection.PeerConnectionState s) {
                Log.d(TAG, "onConnectionChange: " + s);
                if (s == PeerConnection.PeerConnectionState.FAILED) {
                    if (!turnFallbackAttempted) {
                        Log.w(TAG, "WebRTC connection failed, attempting TURN fallback...");
                        turnFallbackAttempted = true;
                        fetchTurnServersAndReconnect();
                    } else {
                        Log.e(TAG, "WebRTC connection failed after TURN fallback");
                        disconnect();
                    }
                } else if (s == PeerConnection.PeerConnectionState.CLOSED) {
                    if (isReconnectingIce) {
                        Log.d(TAG, "🔄 Ignoring CLOSED state during TURN fallback PeerConnection swap");
                        return;
                    }
                    disconnect();
                }
            }

            @Override public void onSignalingChange(PeerConnection.SignalingState s) {}
            @Override public void onIceConnectionChange(PeerConnection.IceConnectionState s) {
                Log.d(TAG, "onIceConnectionChange: " + s);
                if (s == PeerConnection.IceConnectionState.CONNECTED || s == PeerConnection.IceConnectionState.COMPLETED) {
                    timeoutHandler.removeCallbacks(timeoutRunnable);
                    Log.d(TAG, "WebRTC connected, timeout cancelled.");
                    if (callConnectedTime == 0) {
                        callConnectedTime = System.currentTimeMillis();
                        startLimitCountdown();
                    }
                } else if (s == PeerConnection.IceConnectionState.FAILED) {
                    if (!turnFallbackAttempted) {
                        Log.w(TAG, "STUN failed, attempting TURN fallback...");
                        turnFallbackAttempted = true;
                        fetchTurnServersAndReconnect();
                    }
                }
            }
            @Override public void onIceConnectionReceivingChange(boolean b) {}
            @Override public void onIceGatheringChange(PeerConnection.IceGatheringState s) {}
            @Override public void onIceCandidatesRemoved(IceCandidate[] i) {}
            @Override
            public void onAddStream(MediaStream s) {
                Log.d(TAG, "onAddStream: Remote stream received");
                if (s != null) {
                    if (!s.videoTracks.isEmpty()) {
                        attachRemoteVideoTrack(s.videoTracks.get(0));
                    }
                    if (!s.audioTracks.isEmpty()) {
                        attachRemoteAudioTrack(s.audioTracks.get(0));
                    }
                }
            }
            @Override public void onRemoveStream(MediaStream s) {}
            @Override public void onDataChannel(DataChannel d) {}
            @Override public void onRenegotiationNeeded() {}
            @Override
            public void onAddTrack(RtpReceiver r, MediaStream[] s) {
                Log.d(TAG, "onAddTrack: Remote track received");
                if (r != null && r.track() != null) {
                    org.webrtc.MediaStreamTrack track = r.track();
                    if (track instanceof VideoTrack) {
                        attachRemoteVideoTrack((VideoTrack) track);
                    } else if (track instanceof AudioTrack) {
                        attachRemoteAudioTrack((AudioTrack) track);
                    }
                }
            }
        });

        List<String> streamIds = java.util.Collections.singletonList("ARDAMS");
        if (localVideoTrack != null && peerConnection != null) {
            peerConnection.addTrack(localVideoTrack, streamIds);
        }
        if (localAudioTrack != null && peerConnection != null) {
            peerConnection.addTrack(localAudioTrack, streamIds);
        }
    }

    private void fetchIceServersAndStartCall() {
        fetchIceServersWithTurn(true);
    }

    private void fetchTurnServersAndReconnect() {
        fetchIceServersWithTurn(true);
    }

    private void fetchIceServersWithTurn(boolean useTurn) {
        api.getIceServers(useTurn).enqueue(new retrofit2.Callback<JsonObject>() {
            @Override
            public void onResponse(retrofit2.Call<JsonObject> call, retrofit2.Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    String body = response.body().toString();
                    List<PeerConnection.IceServer> iceServers = parseIceServers(body);
                    runOnUiThread(() -> startCallWithIceServers(iceServers));
                } else {
                    Log.e(TAG, "Failed to fetch ICE servers: " + response.code());
                    runOnUiThread(() -> {
                        Toast.makeText(CallActivity.this, "Failed to fetch ICE servers", Toast.LENGTH_LONG).show();
                        finish();
                    });
                }
            }

            @Override
            public void onFailure(retrofit2.Call<JsonObject> call, Throwable t) {
                Log.e(TAG, "Failed to fetch ICE servers: " + t.getMessage());
                runOnUiThread(() -> {
                    Toast.makeText(CallActivity.this, "Failed to fetch ICE servers", Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        });
    }

    private List<PeerConnection.IceServer> parseIceServers(String json) {
        List<PeerConnection.IceServer> iceServers = new ArrayList<>();
        try {
            JSONObject jsonObj = new JSONObject(json);
            if (jsonObj.has("iceServers")) {
                org.json.JSONArray array = jsonObj.getJSONArray("iceServers");
                for (int i = 0; i < array.length(); i++) {
                    JSONObject serverObj = array.getJSONObject(i);
                    String username = serverObj.optString("username", serverObj.optString("username", null));
                    String credential = serverObj.optString("credential", serverObj.optString("password", null));

                    if (serverObj.has("urls")) {
                        Object urlsObj = serverObj.get("urls");
                        
                        if (urlsObj instanceof String) {
                            String u = (String) urlsObj;
                            if (!u.contains("localhost") && !u.contains("127.0.0.1")) {
                                PeerConnection.IceServer.Builder builder = PeerConnection.IceServer.builder(u);
                                if (username != null && !username.isEmpty()) builder.setUsername(username);
                                if (credential != null && !credential.isEmpty()) builder.setPassword(credential);
                                iceServers.add(builder.createIceServer());
                            }
                        } else if (urlsObj instanceof org.json.JSONArray) {
                            org.json.JSONArray urlArray = (org.json.JSONArray) urlsObj;
                            List<String> urls = new ArrayList<>();
                            for (int j = 0; j < urlArray.length(); j++) {
                                String u = urlArray.getString(j);
                                if (!u.contains("localhost") && !u.contains("127.0.0.1")) {
                                    urls.add(u);
                                }
                            }
                            if (!urls.isEmpty()) {
                                PeerConnection.IceServer.Builder builder = PeerConnection.IceServer.builder(urls);
                                if (username != null && !username.isEmpty()) builder.setUsername(username);
                                if (credential != null && !credential.isEmpty()) builder.setPassword(credential);
                                iceServers.add(builder.createIceServer());
                            }
                        }
                    } else if (serverObj.has("url")) {
                        String u = serverObj.getString("url");
                        if (!u.contains("localhost") && !u.contains("127.0.0.1")) {
                            PeerConnection.IceServer.Builder builder = PeerConnection.IceServer.builder(u);
                            if (username != null && !username.isEmpty()) builder.setUsername(username);
                            if (credential != null && !credential.isEmpty()) builder.setPassword(credential);
                            iceServers.add(builder.createIceServer());
                        }
                    }
                }
            }
        } catch (JSONException e) {
            Log.e(TAG, "Error parsing ICE servers: " + e.getMessage());
        }
        
        // Always append Google STUN servers as reliable fallback
        iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("stun:stun3.l.google.com:19302").createIceServer());

        // Always append OpenRelay TURN servers for mobile carrier NAT traversal (Jio, Airtel, Vi 4G/5G)
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer());
        iceServers.add(PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer());
        
        return iceServers;
    }

    private void startCallWithIceServers(List<PeerConnection.IceServer> iceServers) {
        if (isFinishing() || isDestroyed() || factory == null) {
            Log.w(TAG, "Activity finishing/destroyed or factory is null, skipping startCallWithIceServers");
            return;
        }
        if (peerConnection != null) {
            isReconnectingIce = true;
            try {
                peerConnection.close();
                peerConnection.dispose();
            } catch (Exception e) {
                Log.w(TAG, "Error closing old peerConnection during TURN swap: " + e.getMessage());
            } finally {
                peerConnection = null;
            }
        }

        PeerConnection.RTCConfiguration rtcConfig = new PeerConnection.RTCConfiguration(iceServers);
        rtcConfig.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        rtcConfig.bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE;
        rtcConfig.rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE;
        rtcConfig.continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY;
        rtcConfig.tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED;
        rtcConfig.iceTransportsType = PeerConnection.IceTransportsType.ALL;
        isRemoteDescriptionSet = false;
        pendingIceCandidates.clear();
        
        peerConnection = factory.createPeerConnection(rtcConfig, new PeerConnection.Observer() {
            @Override
            public void onIceCandidate(IceCandidate iceCandidate) {
                sendIce(iceCandidate);
            }

            @Override
            public void onTrack(RtpTransceiver transceiver) {
                if (transceiver != null && transceiver.getReceiver() != null && transceiver.getReceiver().track() != null) {
                    org.webrtc.MediaStreamTrack track = transceiver.getReceiver().track();
                    if (track instanceof VideoTrack) {
                        attachRemoteVideoTrack((VideoTrack) track);
                    } else if (track instanceof AudioTrack) {
                        attachRemoteAudioTrack((AudioTrack) track);
                    }
                }
            }
            
            @Override public void onConnectionChange(PeerConnection.PeerConnectionState s) {
                Log.d(TAG, "reconnected peerConnection onConnectionChange: " + s);
                if (s == PeerConnection.PeerConnectionState.CLOSED) {
                    if (isReconnectingIce) return;
                    disconnect();
                }
            }

            @Override public void onSignalingChange(PeerConnection.SignalingState s) {}
            @Override public void onIceConnectionChange(PeerConnection.IceConnectionState s) {
                Log.d(TAG, "reconnected onIceConnectionChange: " + s);
                if (s == PeerConnection.IceConnectionState.CONNECTED || s == PeerConnection.IceConnectionState.COMPLETED) {
                    timeoutHandler.removeCallbacks(timeoutRunnable);
                    if (callConnectedTime == 0) {
                        callConnectedTime = System.currentTimeMillis();
                        startLimitCountdown();
                    }
                }
            }
            @Override public void onIceConnectionReceivingChange(boolean b) {}
            @Override public void onIceGatheringChange(PeerConnection.IceGatheringState s) {}
            @Override public void onIceCandidatesRemoved(IceCandidate[] i) {}
            @Override
            public void onAddStream(MediaStream s) {
                Log.d(TAG, "onAddStream: Remote stream received");
                if (s != null) {
                    if (!s.videoTracks.isEmpty()) {
                        attachRemoteVideoTrack(s.videoTracks.get(0));
                    }
                    if (!s.audioTracks.isEmpty()) {
                        attachRemoteAudioTrack(s.audioTracks.get(0));
                    }
                }
            }
            @Override public void onRemoveStream(MediaStream s) {}
            @Override public void onDataChannel(DataChannel d) {}
            @Override public void onRenegotiationNeeded() {}
            @Override
            public void onAddTrack(RtpReceiver r, MediaStream[] s) {
                Log.d(TAG, "onAddTrack: Remote track received");
                if (r != null && r.track() != null) {
                    org.webrtc.MediaStreamTrack track = r.track();
                    if (track instanceof VideoTrack) {
                        attachRemoteVideoTrack((VideoTrack) track);
                    } else if (track instanceof AudioTrack) {
                        attachRemoteAudioTrack((AudioTrack) track);
                    }
                }
            }
        });

        List<String> streamIds = java.util.Collections.singletonList("ARDAMS");
        if (localVideoTrack != null && peerConnection != null) {
            peerConnection.addTrack(localVideoTrack, streamIds);
        }
        if (localAudioTrack != null && peerConnection != null) {
            peerConnection.addTrack(localAudioTrack, streamIds);
        }

        isReconnectingIce = false;
        if (pendingRemoteOffer != null && peerConnection != null) {
            SessionDescription queuedOffer = pendingRemoteOffer;
            pendingRemoteOffer = null;
            Log.d(TAG, "📥 Applying buffered remote offer after TURN PeerConnection creation");
            peerConnection.setRemoteDescription(new SimpleSdp("BufferedRemoteOffer", true, this::createAnswer), queuedOffer);
        }
        emitRegisterAndJoinCallRoom();
        if (!isPrivateCall || isCallAccepted) {
            timeoutHandler.removeCallbacks(timeoutRunnable);
            timeoutHandler.postDelayed(timeoutRunnable, 25000);
        }
    }
    
    private void setupButtonAnimations() {
        View.OnTouchListener buttonAnimator = (v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.88f).scaleY(0.88f).alpha(0.85f).setDuration(100).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1.0f).scaleY(1.0f).alpha(1.0f).setDuration(100).start();
                    break;
            }
            return false;
        };

        btnMute.setOnTouchListener(buttonAnimator);
        btnSwitchCamera.setOnTouchListener(buttonAnimator);
        btnEnd.setOnTouchListener(buttonAnimator);
        btnToggleVideo.setOnTouchListener(buttonAnimator);
        if (btnSpeaker != null) {
            btnSpeaker.setOnTouchListener(buttonAnimator);
        }
        
        followButton.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    followButtonCard.animate().scaleX(0.92f).scaleY(0.92f).setDuration(100).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    followButtonCard.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start();
                    break;
            }
            return false;
        });
    }
    
    private void setupAutoHideControls() {
        // Disabled: User header and call controls stay visible during call
    }
    
    private void resetAutoHideTimer() {
        // Disabled
    }
    
    private void cancelAutoHideTimer() {
        // Disabled
    }
    
    private void startConnectionAnimation() {
        if (!connectionAnimationActive) return;
        connectionDot.animate()
                .scaleX(1.3f)
                .scaleY(1.3f)
                .alpha(0.7f)
                .setDuration(800)
                .withEndAction(() -> {
                    if (!connectionAnimationActive) return;
                    connectionDot.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .alpha(1.0f)
                            .setDuration(800)
                            .withEndAction(this::startConnectionAnimation)
                            .start();
                })
                .start();
    }

    private void stopConnectionAnimation() {
        connectionAnimationActive = false;
        if (connectionDot != null) {
            connectionDot.animate().cancel();
            connectionDot.setScaleX(1.0f);
            connectionDot.setScaleY(1.0f);
            connectionDot.setAlpha(1.0f);
        }
    }

    private void markConnected() {
        stopConnectionAnimation();
        runOnUiThread(() -> {
            if (isPrivateCall && !isCallAccepted && isCaller) {
                if (connectionStatus != null) {
                    connectionStatus.setText("Calling...");
                }
                if (remoteAvatarStatusText != null) {
                    remoteAvatarStatusText.setText("Calling...");
                }
                return;
            }
            if (connectionStatus != null) {
                connectionStatus.setText("Connected");
            }
            if (isVideoCall) {
                if (remoteVideoTrack != null) {
                    fadeOutRemoteOverlay(null);
                }
            } else {
                if (remoteAvatarStatusText != null) {
                    remoteAvatarStatusText.setText("Voice Call");
                }
                fadeInRemoteOverlay();
            }
        });
    }

    private void fadeInRemoteOverlay() {
        if (remoteAvatarOverlay == null) return;
        remoteAvatarOverlay.setAlpha(0f);
        remoteAvatarOverlay.setVisibility(View.VISIBLE);
        remoteAvatarOverlay.animate()
                .alpha(1f)
                .setDuration(350)
                .start();
    }

    private void fadeOutRemoteOverlay(Runnable onComplete) {
        if (remoteAvatarOverlay == null || remoteAvatarOverlay.getVisibility() != View.VISIBLE) {
            if (onComplete != null) onComplete.run();
            return;
        }
        remoteAvatarOverlay.animate()
                .alpha(0f)
                .setDuration(250)
                .withEndAction(() -> {
                    remoteAvatarOverlay.setVisibility(View.GONE);
                    remoteAvatarOverlay.setAlpha(1f);
                    if (onComplete != null) onComplete.run();
                })
                .start();
    }

    private void toggleControlsVisibility() {
        // Peer user info header always remains visible
        topUserInfoBar.setVisibility(View.VISIBLE);
        topUserInfoBar.setAlpha(1.0f);
        topUserInfoBar.setTranslationY(0f);

        areControlsVisible = !areControlsVisible;
        if (areControlsVisible) {
            bottomControls.setVisibility(View.VISIBLE);
            bottomControls.animate().alpha(1.0f).translationY(0).setDuration(300).start();
        } else {
            bottomControls.animate().alpha(0.0f).translationY(bottomControls.getHeight()).setDuration(300)
                    .withEndAction(() -> bottomControls.setVisibility(View.GONE)).start();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupDraggableLocalView() {
        localViewContainer.setOnTouchListener(new View.OnTouchListener() {
            private float dX, dY;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dX = view.getX() - event.getRawX();
                        dY = view.getY() - event.getRawY();
                        view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(100).start();
                        break;

                    case MotionEvent.ACTION_MOVE:
                        view.setY(event.getRawY() + dY);
                        view.setX(event.getRawX() + dX);
                        break;

                    case MotionEvent.ACTION_UP:
                        view.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start();
                        break;

                    default:
                        return false;
                }
                return true;
            }
        });
    }

    private void setupSocket() {
        removeSocketListeners();

        socketConnectListener = args -> {
            Log.d(TAG, "🔌 Socket connected/reconnected in CallActivity; joining room: " + roomName);
            emitRegisterAndJoinCallRoom();
        };
        socket.on(Socket.EVENT_CONNECT, socketConnectListener);

        peerReadyListener = args -> {
            timeoutHandler.removeCallbacks(timeoutRunnable);
            if (isInitiator && peerConnection != null) {
                PeerConnection.IceConnectionState iceState = peerConnection.iceConnectionState();
                PeerConnection.SignalingState sigState = peerConnection.signalingState();
                if ((iceState == PeerConnection.IceConnectionState.CONNECTED || iceState == PeerConnection.IceConnectionState.COMPLETED)
                        && sigState == PeerConnection.SignalingState.STABLE) {
                    Log.d(TAG, "✅ Ignoring redundant peer-ready; WebRTC already connected.");
                    return;
                }
                if (sigState == PeerConnection.SignalingState.STABLE) {
                    createOffer();
                }
            }
        };
        socket.on("peer-ready", peerReadyListener);

        receiveOfferListener = args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String offerSdp = data.getString("offer");
                String tunedOffer = tuneOpusSdp(offerSdp);
                SessionDescription sdp = new SessionDescription(SessionDescription.Type.OFFER, tunedOffer);
                if (peerConnection != null) {
                    synchronized (pendingIceCandidates) {
                        isRemoteDescriptionSet = false;
                    }
                    peerConnection.setRemoteDescription(
                            new SimpleSdp("RemoteOffer", true, this::createAnswer),
                            sdp
                    );
                } else {
                    Log.w(TAG, "⏳ peerConnection null when receive-offer arrived; buffering offer");
                    pendingRemoteOffer = sdp;
                }
            } catch (JSONException e) {
                Log.e(TAG, "Error processing receive-offer", e);
            }
        };
        socket.on("receive-offer", receiveOfferListener);

        receiveAnswerListener = args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String answerSdp = data.getString("answer");
                String tunedAnswer = tuneOpusSdp(answerSdp);
                SessionDescription sdp = new SessionDescription(SessionDescription.Type.ANSWER, tunedAnswer);
                if (peerConnection != null) {
                    peerConnection.setRemoteDescription(new SimpleSdp("RemoteAnswer", true), sdp);
                }
            } catch (JSONException e) {
                Log.e(TAG, "Error processing receive-answer", e);
            }
        };
        socket.on("receive-answer", receiveAnswerListener);

        receiveIceListener = args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                IceCandidate candidate = new IceCandidate(
                        data.getString("sdpMid"),
                        data.getInt("sdpMLineIndex"),
                        data.getString("candidate")
                );
                synchronized (pendingIceCandidates) {
                    if (isRemoteDescriptionSet && peerConnection != null) {
                        peerConnection.addIceCandidate(candidate);
                    } else {
                        pendingIceCandidates.add(candidate);
                    }
                }
            } catch (JSONException e) {
                Log.e(TAG, "Error processing receive-ice", e);
            }
        };
        socket.on("receive-ice", receiveIceListener);

        if (isPrivateCall) {
            receivePrivateOfferListener = args -> {
                try {
                    JSONObject data = (JSONObject) args[0];
                    String offerSdp = data.getString("offer");
                    String tunedOffer = tuneOpusSdp(offerSdp);
                    SessionDescription sdp = new SessionDescription(SessionDescription.Type.OFFER, tunedOffer);
                    if (peerConnection != null) {
                        synchronized (pendingIceCandidates) {
                            isRemoteDescriptionSet = false;
                        }
                        peerConnection.setRemoteDescription(
                                new SimpleSdp("RemotePrivateOffer", true, this::createAnswer),
                                sdp
                        );
                    } else {
                        pendingRemoteOffer = sdp;
                    }
                } catch (JSONException e) {
                    Log.e(TAG, "Error processing receive-private-offer", e);
                }
            };
            socket.on("receive-private-offer", receivePrivateOfferListener);

            receivePrivateAnswerListener = args -> {
                try {
                    JSONObject data = (JSONObject) args[0];
                    String answerSdp = data.getString("answer");
                    String tunedAnswer = tuneOpusSdp(answerSdp);
                    SessionDescription sdp = new SessionDescription(SessionDescription.Type.ANSWER, tunedAnswer);
                    if (peerConnection != null) {
                        peerConnection.setRemoteDescription(new SimpleSdp("RemotePrivateAnswer", true), sdp);
                    }
                } catch (JSONException e) {
                    Log.e(TAG, "Error processing receive-private-answer", e);
                }
            };
            socket.on("receive-private-answer", receivePrivateAnswerListener);

            receivePrivateIceListener = args -> {
                try {
                    JSONObject data = (JSONObject) args[0];
                    IceCandidate candidate = new IceCandidate(
                            data.getString("sdpMid"),
                            data.getInt("sdpMLineIndex"),
                            data.getString("candidate")
                    );
                    synchronized (pendingIceCandidates) {
                        if (isRemoteDescriptionSet && peerConnection != null) {
                            peerConnection.addIceCandidate(candidate);
                        } else {
                            pendingIceCandidates.add(candidate);
                        }
                    }
                } catch (JSONException e) {
                    Log.e(TAG, "Error processing receive-private-ice", e);
                }
            };
            socket.on("receive-private-ice", receivePrivateIceListener);

            privateCallAcceptedListener = args -> runOnUiThread(() -> {
                Log.d(TAG, "private-call-accepted received");
                isCallAccepted = true;
                CallRingtoneManager.getInstance().stop();
                NotificationHelper.cancelIncomingCallNotification(CallActivity.this);
                timeoutHandler.removeCallbacks(timeoutRunnable);
                // Start 15s connection timeout
                timeoutHandler.postDelayed(timeoutRunnable, 15000);
                stopConnectionAnimation();
                if (connectionStatus != null) {
                    connectionStatus.setText("Call accepted. Connecting...");
                }
                if (remoteAvatarStatusText != null) {
                    remoteAvatarStatusText.setText("Connecting...");
                }
                Toast.makeText(CallActivity.this, "Private call accepted.", Toast.LENGTH_SHORT).show();
            });
            socket.on("private-call-accepted", privateCallAcceptedListener);

            socket.on("private-call-ringing", args -> runOnUiThread(() -> {
                Log.d(TAG, "private-call-ringing received from server");
                if (connectionStatus != null) {
                    connectionStatus.setText("Ringing...");
                }
            }));

            privateCallRejectedListener = args -> runOnUiThread(() -> {
                CallRingtoneManager.getInstance().stop();
                NotificationHelper.cancelIncomingCallNotification(CallActivity.this);
                Toast.makeText(CallActivity.this, "Call was rejected.", Toast.LENGTH_SHORT).show();
                disconnect();
            });
            socket.on("private-call-rejected", privateCallRejectedListener);

            privateCallCancelledListener = args -> runOnUiThread(() -> {
                CallRingtoneManager.getInstance().stop();
                NotificationHelper.cancelIncomingCallNotification(CallActivity.this);
                Toast.makeText(CallActivity.this, "Call cancelled by caller.", Toast.LENGTH_SHORT).show();
                disconnect();
            });
            socket.on("private-call-cancelled", privateCallCancelledListener);

            privateCallEndedListener = args -> runOnUiThread(() -> {
                CallRingtoneManager.getInstance().stop();
                NotificationHelper.cancelIncomingCallNotification(CallActivity.this);
                Toast.makeText(CallActivity.this, "Call ended by the other user.", Toast.LENGTH_SHORT).show();
                disconnect();
            });
            socket.on("private-call-ended", privateCallEndedListener);

            callFailedListener = args -> runOnUiThread(() -> {
                CallRingtoneManager.getInstance().stop();
                NotificationHelper.cancelIncomingCallNotification(CallActivity.this);
                try {
                    JSONObject data = (JSONObject) args[0];
                    String reason = data.optString("reason", "Call failed.");
                    Toast.makeText(CallActivity.this, reason, Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    Toast.makeText(CallActivity.this, "Call failed.", Toast.LENGTH_LONG).show();
                }
                disconnect();
            });
            socket.on("call-failed", callFailedListener);
        }

        peerDisconnectedListener = args -> runOnUiThread(() -> {
            try {
                if (args != null && args.length > 0 && args[0] instanceof JSONObject) {
                    String disconnectedUid = ((JSONObject) args[0]).optString("uid", "");
                    if (myUid != null && myUid.equals(disconnectedUid)) {
                        Log.d(TAG, "🛡️ Ignoring peer-disconnected event for self uid: " + disconnectedUid);
                        return;
                    }
                }
            } catch (Exception ignored) {}
            Toast.makeText(CallActivity.this, "Other user ended the call.", Toast.LENGTH_SHORT).show();
            disconnect();
        });
        socket.on("peer-disconnected", peerDisconnectedListener);

        callControlListener = args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String type = data.getString("type");
                boolean enabled = data.getBoolean("enabled");
                String senderId = data.getString("senderId");

                if (!myUid.equals(senderId) && "video".equals(type)) {
                    runOnUiThread(() -> {
                        if (enabled) {
                            fadeOutRemoteOverlay(null);
                        } else {
                            if (remoteAvatarStatusText != null) {
                                remoteAvatarStatusText.setText("Camera is off");
                            }
                            fadeInRemoteOverlay();
                        }
                    });
                }
            } catch (Exception e) {
                Log.e(TAG, "Error processing call-control event", e);
            }
        };
        socket.on("call-control", callControlListener);
    }

    /**
     * Munges SDP to enable Opus Forward Error Correction (FEC), disable DTX,
     * and enforce 10ms frame packets for crystal-clear voice on mobile cellular networks (Jio/Airtel 4G/5G).
     */
    private static String tuneOpusSdp(String sdpDescription) {
        if (sdpDescription == null) return null;
        try {
            java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("a=rtpmap:(\\d+) opus/48000/2");
            java.util.regex.Matcher matcher = pattern.matcher(sdpDescription);
            if (matcher.find()) {
                String opusPayload = matcher.group(1);
                String fmtpPrefix = "a=fmtp:" + opusPayload;
                int fmtpIndex = sdpDescription.indexOf(fmtpPrefix);
                if (fmtpIndex != -1) {
                    int endLine = sdpDescription.indexOf("\r\n", fmtpIndex);
                    if (endLine == -1) endLine = sdpDescription.indexOf("\n", fmtpIndex);
                    if (endLine != -1) {
                        String existingFmtp = sdpDescription.substring(fmtpIndex, endLine);
                        if (!existingFmtp.contains("useinbandfec=1")) {
                            String tunedFmtp = existingFmtp + ";useinbandfec=1;usedtx=0;minptime=10;maxaveragebitrate=32000";
                            return sdpDescription.substring(0, fmtpIndex) + tunedFmtp + sdpDescription.substring(endLine);
                        }
                    }
                } else {
                    int rtpmapEnd = matcher.end();
                    int endLine = sdpDescription.indexOf("\r\n", rtpmapEnd);
                    if (endLine == -1) endLine = sdpDescription.indexOf("\n", rtpmapEnd);
                    if (endLine != -1) {
                        String newFmtp = "\r\na=fmtp:" + opusPayload + " minptime=10;useinbandfec=1;usedtx=0;maxaveragebitrate=32000";
                        return sdpDescription.substring(0, endLine) + newFmtp + sdpDescription.substring(endLine);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Error tuning Opus SDP: " + e.getMessage());
        }
        return sdpDescription;
    }

    private void createOffer() {
        if (peerConnection == null) return;
        MediaConstraints sdpMediaConstraints = new MediaConstraints();
        sdpMediaConstraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"));
        sdpMediaConstraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveVideo", isVideoCall ? "true" : "false"));

        peerConnection.createOffer(new SimpleSdp("CreateOffer", false) {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                super.onCreateSuccess(sdp);
                if (peerConnection != null) {
                    String tunedDesc = tuneOpusSdp(sdp.description);
                    SessionDescription tunedSdp = new SessionDescription(sdp.type, tunedDesc);
                    peerConnection.setLocalDescription(
                            new SimpleSdp("LocalOffer", false, () -> sendOffer(tunedSdp)),
                            tunedSdp
                    );
                }
            }
        }, sdpMediaConstraints);
    }

    private void createAnswer() {
        if (peerConnection == null) return;
        MediaConstraints sdpMediaConstraints = new MediaConstraints();
        sdpMediaConstraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"));
        sdpMediaConstraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveVideo", isVideoCall ? "true" : "false"));

        peerConnection.createAnswer(new SimpleSdp("CreateAnswer", false) {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                super.onCreateSuccess(sdp);
                if (peerConnection != null) {
                    String tunedDesc = tuneOpusSdp(sdp.description);
                    SessionDescription tunedSdp = new SessionDescription(sdp.type, tunedDesc);
                    peerConnection.setLocalDescription(
                            new SimpleSdp("LocalAnswer", false, () -> sendAnswer(tunedSdp)),
                            tunedSdp
                    );
                }
            }
        }, sdpMediaConstraints);
    }

    private void sendOffer(SessionDescription sdp) {
        try {
            JSONObject offer = new JSONObject();
            if (isPrivateCall) {
                offer.put("targetId", peerId);
                offer.put("offer", sdp.description);
                offer.put("room", roomName);
                socket.emit("send-private-offer", offer);
            } else {
                offer.put("to", peerId);
                offer.put("offer", sdp.description);
                offer.put("room", roomName);
                socket.emit("send-offer", offer);
            }
        } catch (JSONException e) {
            Log.e(TAG, "Error sending offer", e);
        }
    }

    private void sendAnswer(SessionDescription sdp) {
        try {
            JSONObject answer = new JSONObject();
            if (isPrivateCall) {
                answer.put("targetId", peerId);
                answer.put("answer", sdp.description);
                answer.put("room", roomName);
                socket.emit("send-private-answer", answer);
            } else {
                answer.put("to", peerId);
                answer.put("answer", sdp.description);
                answer.put("room", roomName);
                socket.emit("send-answer", answer);
            }
        } catch (JSONException e) {
            Log.e(TAG, "Error sending answer", e);
        }
    }

    private void sendIce(IceCandidate candidate) {
        try {
            JSONObject ice = new JSONObject();
            if (isPrivateCall) {
                ice.put("targetId", peerId);
                ice.put("room", roomName);
                ice.put("candidate", candidate.sdp);
                ice.put("sdpMid", candidate.sdpMid);
                ice.put("sdpMLineIndex", candidate.sdpMLineIndex);
                socket.emit("send-private-ice", ice);
            } else {
                ice.put("to", peerId);
                ice.put("candidate", candidate.sdp);
                ice.put("sdpMid", candidate.sdpMid);
                ice.put("sdpMLineIndex", candidate.sdpMLineIndex);
                ice.put("room", roomName);
                socket.emit("send-ice", ice);
            }
        } catch (JSONException e) {
            Log.e(TAG, "Error sending ICE candidate", e);
        }
    }

    private void sendStartPrivateCall() {
        try {
            JSONObject data = new JSONObject();
            data.put("callerId", myUid);
            data.put("targetId", peerId);
            data.put("isVideo", isVideoCall);
            data.put("room", roomName);
            data.put("callerName", tokenManager.getUserName() != null ? tokenManager.getUserName() : "");
            data.put("callerAvatar", tokenManager.getUserAvatar() != null ? tokenManager.getUserAvatar() : "");
            socket.emit("start-private-call", data);
        } catch (JSONException e) {
            Log.e(TAG, "Error emitting start-private-call", e);
        }
    }

    private void sendAcceptPrivateCall() {
        try {
            JSONObject data = new JSONObject();
            data.put("callerId", peerId);
            data.put("room", roomName);
            socket.emit("accept-private-call", data);
        } catch (JSONException e) {
            Log.e(TAG, "Error emitting accept-private-call", e);
        }
    }

    private void toggleMute() {
        isMuted = !isMuted;
        if (localAudioTrack != null) {
            try {
                localAudioTrack.setEnabled(!isMuted);
            } catch (Exception e) {
                Log.e(TAG, "Error toggling local audio track", e);
            }
        }
        updateMuteButtonUI();
        resetAutoHideTimer();
    }

    private void updateMuteButtonUI() {
        if (btnMute != null) {
            btnMute.setImageResource(isMuted ? R.drawable.ic_mic_off : R.drawable.ic_mic_on);
            btnMute.setBackgroundResource(isMuted ? R.drawable.bg_call_btn_red : R.drawable.bg_round_white);
            if (isMuted) {
                btnMute.setImageTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE));
            } else {
                btnMute.setImageTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#0F172A")));
            }
        }
    }

    private void toggleVideo() {
        isVideoOff = !isVideoOff;
        if (localVideoTrack != null) {
            try {
                localVideoTrack.setEnabled(!isVideoOff);
            } catch (Exception e) {
                Log.e(TAG, "Error toggling local video track", e);
            }
        }
        updateVideoButtonUI();
        if (localAvatarOverlay != null) {
            localAvatarOverlay.setVisibility(isVideoOff ? View.VISIBLE : View.GONE);
        }

        // Emit call-control event to notify peer
        try {
            if (socket != null) {
                JSONObject data = new JSONObject();
                data.put("room", roomName);
                data.put("type", "video");
                data.put("enabled", !isVideoOff);
                data.put("senderId", myUid);
                socket.emit("call-control", data);
            }
        } catch (JSONException e) {
            Log.e(TAG, "Error emitting video call-control event", e);
        }
        
        resetAutoHideTimer();
    }

    private void updateVideoButtonUI() {
        if (btnToggleVideo != null) {
            btnToggleVideo.setImageResource(isVideoOff ? R.drawable.ic_videocam_off : R.drawable.ic_videocam_on);
            btnToggleVideo.setBackgroundResource(isVideoOff ? R.drawable.bg_call_btn_red : R.drawable.bg_round_white);
            if (isVideoOff) {
                btnToggleVideo.setImageTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE));
            } else {
                btnToggleVideo.setImageTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#0F172A")));
            }
        }
    }

    private void switchCamera() {
        if (videoCapturer instanceof CameraVideoCapturer && !isCameraSwitching) {
            isCameraSwitching = true;
            try {
                ((CameraVideoCapturer) videoCapturer).switchCamera(new CameraVideoCapturer.CameraSwitchHandler() {
                    @Override
                    public void onCameraSwitchDone(boolean isFront) {
                        isCameraSwitching = false;
                        runOnUiThread(() -> {
                            if (localView != null) {
                                localView.setMirror(isFront);
                            }
                        });
                    }
                    @Override
                    public void onCameraSwitchError(String s) {
                        isCameraSwitching = false;
                        Log.e(TAG, "Camera switch error: " + s);
                    }
                });
            } catch (Exception e) {
                isCameraSwitching = false;
                Log.e(TAG, "Exception during switchCamera: " + e.getMessage());
            }
        }
        resetAutoHideTimer();
    }

    private void disconnect() {
        if (callEnded) return;
        callEnded = true;

        if (botVideoView != null) {
            try {
                botVideoView.stopPlayback();
            } catch (Exception ignored) {}
        }

        releaseWakeLock();
        try {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (callContainer != null) {
                callContainer.setKeepScreenOn(false);
            }
        } catch (Exception ignored) {}

        if (limitCountdownHandler != null && limitCountdownRunnable != null) {
            limitCountdownHandler.removeCallbacks(limitCountdownRunnable);
            limitCountdownHandler = null;
            limitCountdownRunnable = null;
        }

        if (botVideoView != null) {
            try {
                botVideoView.stopPlayback();
            } catch (Exception ignored) {}
        }

        CallManager.setCallActive(false);
        timeoutHandler.removeCallbacks(timeoutRunnable);
        autoHideHandler.removeCallbacks(autoHideRunnable);
        NotificationHelper.cancelIncomingCallNotification(this);
        CallRingtoneManager.getInstance().stop();

        // Reset AudioManager state when call disconnects
        try {
            if (audioManager != null) {
                abandonAudioFocus();
                audioManager.setMode(android.media.AudioManager.MODE_NORMAL);
                audioManager.setSpeakerphoneOn(false);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error resetting AudioManager: " + e.getMessage());
        }
        
        if (isPrivateCall) {
            try {
                JSONObject data = new JSONObject();
                data.put("targetId", peerId);
                if (!isCallAccepted && isCaller) {
                    socket.emit("cancel-private-call", data);
                } else {
                    socket.emit("end-private-call", data);
                }
            } catch (JSONException e) {
                Log.e(TAG, "Error emitting end/cancel-private-call", e);
            }
        } else {
            try {
                JSONObject leaveData = new JSONObject();
                leaveData.put("room", roomName);
                leaveData.put("uid", myUid);
                socket.emit("leave-call-room", leaveData);
            } catch (JSONException e) {
                Log.e(TAG, "Error leaving room", e);
            }
        }

        removeSocketListeners();

        // Release WebRTC on a background thread to prevent UI freezing / deadlock!
        new Thread(() -> {
            if (remoteVideoTrack != null) {
                try {
                    remoteVideoTrack.removeSink(remoteView);
                } catch (Exception e) {
                    Log.e(TAG, "Error removing remote video sink: " + e.getMessage());
                }
                remoteVideoTrack = null;
            }
            remoteAudioTrack = null;

            if (localVideoTrack != null) {
                try {
                    localVideoTrack.removeSink(localView);
                } catch (Exception e) {
                    Log.e(TAG, "Error removing sink: " + e.getMessage());
                }
            }

            if (videoCapturer != null) {
                if (isCameraCapturing) {
                    try { 
                        videoCapturer.stopCapture(); 
                    } catch (Exception e) { 
                        Log.e(TAG, "Error stopping capturer: " + e.getMessage());
                    } finally {
                        isCameraCapturing = false;
                    }
                }
                try {
                    videoCapturer.dispose();
                } catch (Exception e) {
                    Log.e(TAG, "Error disposing capturer: " + e.getMessage());
                }
                videoCapturer = null;
            }
            
            if (localVideoTrack != null) {
                try { localVideoTrack.dispose(); } catch (Exception e) {}
                localVideoTrack = null;
            }
            if (localAudioTrack != null) {
                try { localAudioTrack.dispose(); } catch (Exception e) {}
                localAudioTrack = null;
            }
            
            if (surfaceTextureHelper != null) {
                try { surfaceTextureHelper.dispose(); } catch (Exception e) {}
                surfaceTextureHelper = null;
            }

            if (peerConnection != null) {
                try {
                    peerConnection.close();
                    peerConnection.dispose();
                } catch (Exception e) {}
                peerConnection = null;
            }

            if (factory != null) {
                try {
                    factory.dispose();
                } catch (Exception e) {
                    Log.e(TAG, "Error disposing factory: " + e.getMessage());
                }
                factory = null;
            }

            if (eglBase != null) {
                try { eglBase.release(); } catch (Exception e) {}
                eglBase = null;
            }
            
            // Release SurfaceViews and finish on Main Thread
            runOnUiThread(() -> {
                if (localView != null) {
                    try { localView.release(); } catch (Exception e) {}
                }
                if (remoteView != null) {
                    try { remoteView.release(); } catch (Exception e) {}
                }
                
                fadeOutRemoteOverlay(null);

                // Update call counter stats
                try {
                    android.content.SharedPreferences prefs = getSharedPreferences("app_stats", MODE_PRIVATE);
                    int currentCount = prefs.getInt("call_counter", 0);
                    currentCount++;
                    prefs.edit().putInt("call_counter", currentCount).apply();
                } catch (Exception e) {}

                // Enforce post-call dual-bidding ads logic (Random video call & Private call)
                long durationMs = callConnectedTime > 0 ? (System.currentTimeMillis() - callConnectedTime) : 0;
                long durationSec = durationMs / 1000;
                Log.d(TAG, "📞 Call finished. Duration: " + durationSec + " seconds. isPrivate: " + isPrivateCall);

                if (tokenManager != null && tokenManager.isVideoCallAdFree()) {
                    Log.d(TAG, "User has video call ad-free pass. Finishing immediately.");
                    finish();
                } else if (isPrivateCall && durationSec >= 30) {
                    Log.d(TAG, "Private call lasted >= 30s (" + durationSec + "s). Triggering post-call Rewarded ad.");
                    showPostCallRewardAdAndFinish();
                } else if (!isPrivateCall) {
                    if (callConnectedTime > 0) {
                        android.content.SharedPreferences statsPrefs = getSharedPreferences("camverz_call_limits", MODE_PRIVATE);
                        if (durationSec >= 120) {
                            // Call lasted 2 minutes or more: show ad immediately
                            Log.d(TAG, "Random call lasted >= 2 min (" + durationSec + "s). Triggering post-call Interstitial ad directly.");
                            statsPrefs.edit().putInt("random_call_count", 0).apply();
                            showPostCallInterstitialAdAndFinish();
                        } else {
                            // Call lasted less than 2 minutes: show ad every 2 completed calls
                            int randomCallCount = statsPrefs.getInt("random_call_count", 0);
                            randomCallCount++;
                            Log.d(TAG, "Short random call (< 2 min, " + durationSec + "s). Completed count: " + randomCallCount);
                            if (randomCallCount >= 2) {
                                statsPrefs.edit().putInt("random_call_count", 0).apply();
                                Log.d(TAG, "Short call threshold reached (every 2 calls). Triggering post-call Interstitial ad.");
                                showPostCallInterstitialAdAndFinish();
                            } else {
                                statsPrefs.edit().putInt("random_call_count", randomCallCount).apply();
                                finish();
                            }
                        }
                    } else {
                        finish();
                    }
                } else {
                    finish();
                }
            });
        }).start();
    }

    private String friendStatus = "none";
    private String friendRequestId = null;

    private void loadPeerUserInfo() {
        String passedName = getIntent().getStringExtra("peerName");
        if (passedName == null || passedName.isEmpty()) passedName = getIntent().getStringExtra("targetUserName");
        if (passedName == null || passedName.isEmpty()) passedName = getIntent().getStringExtra("callerName");

        String passedAvatar = getIntent().getStringExtra("peerAvatar");
        if (passedAvatar == null || passedAvatar.isEmpty()) passedAvatar = getIntent().getStringExtra("targetUserAvatar");
        if (passedAvatar == null || passedAvatar.isEmpty()) passedAvatar = getIntent().getStringExtra("callerAvatar");

        if (passedName != null && !passedName.isEmpty()) {
            peerNameValue = passedName;
            if (peerName != null) peerName.setText(peerNameValue);
            if (remoteAvatarNameText != null) remoteAvatarNameText.setText(peerNameValue);
        }

        if (passedAvatar != null && !passedAvatar.isEmpty()) {
            peerAvatarUrl = passedAvatar;
            AvatarHelper.loadAvatar(CallActivity.this, null, peerAvatarUrl, peerNameValue, peerAvatar);
            AvatarHelper.loadAvatar(CallActivity.this, null, peerAvatarUrl, peerNameValue, remoteAvatarLarge);
            AvatarHelper.loadAvatar(CallActivity.this, null, peerAvatarUrl, peerNameValue, remoteAvatarBlurBg);
        }

        if (peerId == null || peerId.isEmpty()) {
            if (passedName == null || passedName.isEmpty()) {
                if (peerName != null) peerName.setText("User");
                if (remoteAvatarNameText != null) remoteAvatarNameText.setText("User");
            }
            return;
        }

        if (isBotCall) {
            // For bot calls: The name and avatar are known and deterministic.
            // Do NOT let unseeded server fallbacks overwrite them with generic "User" / "av1"!
            if (peerNameValue == null || peerNameValue.isEmpty() || "User".equalsIgnoreCase(peerNameValue)) {
                peerNameValue = (passedName != null && !passedName.isEmpty()) ? passedName : "Kabir Sharma";
            }
            if (peerAvatarUrl == null || peerAvatarUrl.isEmpty() || "av1".equalsIgnoreCase(peerAvatarUrl)) {
                peerAvatarUrl = (passedAvatar != null && !passedAvatar.isEmpty()) ? passedAvatar : "av2";
            }
            if (peerName != null) peerName.setText(peerNameValue);
            if (remoteAvatarNameText != null) remoteAvatarNameText.setText(peerNameValue);
            AvatarHelper.loadAvatar(CallActivity.this, null, peerAvatarUrl, peerNameValue, peerAvatar);
            AvatarHelper.loadAvatar(CallActivity.this, null, peerAvatarUrl, peerNameValue, remoteAvatarLarge);
            AvatarHelper.loadAvatar(CallActivity.this, null, peerAvatarUrl, peerNameValue, remoteAvatarBlurBg);
            friendStatus = "none";
            updateFollowButtonUI();
            return;
        }

        checkFriendStatus();

        final String fallbackName = passedName;
        final String fallbackAvatar = passedAvatar;

        api.getUser(peerId).enqueue(new retrofit2.Callback<JsonObject>() {
            @Override
            public void onResponse(retrofit2.Call<JsonObject> call, retrofit2.Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean() && data.has("user")) {
                        JsonObject user = data.getAsJsonObject("user");
                        String serverName = user.has("name") && !user.get("name").isJsonNull() ? user.get("name").getAsString() : "";
                        if (!serverName.isEmpty() && !"User".equalsIgnoreCase(serverName)) {
                            peerNameValue = serverName;
                        } else if (fallbackName != null && !fallbackName.isEmpty()) {
                            peerNameValue = fallbackName;
                        } else {
                            peerNameValue = "User";
                        }

                        String serverAvatar = user.has("avatar") && !user.get("avatar").isJsonNull() ? user.get("avatar").getAsString() : "";
                        if (!serverAvatar.isEmpty()) {
                            peerAvatarUrl = serverAvatar;
                        } else if (fallbackAvatar != null && !fallbackAvatar.isEmpty()) {
                            peerAvatarUrl = fallbackAvatar;
                        }

                        if (user.has("id") && !user.get("id").isJsonNull()) {
                            String realId = user.get("id").getAsString();
                            if (realId != null && !realId.isEmpty()) {
                                peerId = realId;
                            }
                        }

                        String photoUrl = user.has("photoUrl") && !user.get("photoUrl").isJsonNull() ? user.get("photoUrl").getAsString() : null;

                        if (peerName != null) peerName.setText(peerNameValue);
                        if (remoteAvatarNameText != null) remoteAvatarNameText.setText(peerNameValue);
                        AvatarHelper.loadAvatar(CallActivity.this, photoUrl, peerAvatarUrl, peerNameValue, peerAvatar);
                        AvatarHelper.loadAvatar(CallActivity.this, photoUrl, peerAvatarUrl, peerNameValue, remoteAvatarLarge);
                        AvatarHelper.loadAvatar(CallActivity.this, photoUrl, peerAvatarUrl, peerNameValue, remoteAvatarBlurBg);
                        return;
                    }
                }
            }

            @Override
            public void onFailure(retrofit2.Call<JsonObject> call, Throwable t) {}
        });
    }

    private void checkFriendStatus() {
        if (peerId == null || peerId.isEmpty()) return;
        api.getFriendStatus(peerId).enqueue(new retrofit2.Callback<JsonObject>() {
            @Override
            public void onResponse(retrofit2.Call<JsonObject> call, retrofit2.Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean() && data.has("status")) {
                        friendStatus = data.get("status").getAsString();
                        if (data.has("requestId") && !data.get("requestId").isJsonNull()) {
                            friendRequestId = data.get("requestId").getAsString();
                        }
                        updateFollowButtonUI();
                    }
                }
            }

            @Override
            public void onFailure(retrofit2.Call<JsonObject> call, Throwable t) {}
        });
    }

    private void updateFollowButtonUI() {
        if (followButton == null) return;
        if ("friends".equalsIgnoreCase(friendStatus)) {
            followButton.setText("Friends");
            followButton.setBackgroundResource(R.drawable.bg_following_button);
            followButton.setEnabled(false);
        } else if ("sent".equalsIgnoreCase(friendStatus)) {
            followButton.setText("Requested");
            followButton.setBackgroundResource(R.drawable.bg_following_button);
            followButton.setEnabled(false);
        } else if ("received".equalsIgnoreCase(friendStatus)) {
            followButton.setText("Accept");
            followButton.setBackgroundResource(R.drawable.bg_follow_button);
            followButton.setEnabled(true);
        } else {
            followButton.setText("Add Friend");
            followButton.setBackgroundResource(R.drawable.bg_follow_button);
            followButton.setEnabled(true);
        }
    }

    private void handleFollowClick() {
        if (isUpdatingFollow) return;
        if (myUid == null || peerId == null || peerId.isEmpty() || "Unknown User".equals(peerId)) {
            Toast.makeText(this, "Connecting with user... please wait", Toast.LENGTH_SHORT).show();
            return;
        }
        Log.d(TAG, "handleFollowClick triggered for peer: " + peerId + ", current status: " + friendStatus);
        
        if ("friends".equalsIgnoreCase(friendStatus)) {
            Toast.makeText(this, "You are already friends!", Toast.LENGTH_SHORT).show();
            return;
        }

        if (isBotCall) {
            // For bot calls: Instant accept and update UI to Friends
            isUpdatingFollow = false;
            friendStatus = "friends";
            updateFollowButtonUI();
            Toast.makeText(CallActivity.this, "Friend Request Accepted! 🎉", Toast.LENGTH_SHORT).show();

            try {
                java.util.Map<String, String> body = new java.util.HashMap<>();
                body.put("targetUserId", peerId);
                api.sendFriendRequest(body).enqueue(new retrofit2.Callback<JsonObject>() {
                    @Override
                    public void onResponse(retrofit2.Call<JsonObject> call, retrofit2.Response<JsonObject> response) {}
                    @Override
                    public void onFailure(retrofit2.Call<JsonObject> call, Throwable t) {}
                });
            } catch (Exception ignored) {}
            return;
        }

        if ("sent".equalsIgnoreCase(friendStatus)) {
            Toast.makeText(this, "Friend request already sent", Toast.LENGTH_SHORT).show();
            return;
        }

        isUpdatingFollow = true;
        followButton.setEnabled(false);

        if ("received".equalsIgnoreCase(friendStatus) && friendRequestId != null && !friendRequestId.isEmpty()) {
            api.acceptFriendRequest(friendRequestId).enqueue(new retrofit2.Callback<JsonObject>() {
                @Override
                public void onResponse(retrofit2.Call<JsonObject> call, retrofit2.Response<JsonObject> response) {
                    isUpdatingFollow = false;
                    if (response.isSuccessful() && response.body() != null) {
                        JsonObject data = response.body();
                        if (data.has("ok") && data.get("ok").getAsBoolean()) {
                            friendStatus = "friends";
                            updateFollowButtonUI();
                            Toast.makeText(CallActivity.this, "Friend Request Accepted! 🎉", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    followButton.setEnabled(true);
                    Toast.makeText(CallActivity.this, "Failed to accept request", Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onFailure(retrofit2.Call<JsonObject> call, Throwable t) {
                    isUpdatingFollow = false;
                    followButton.setEnabled(true);
                    Toast.makeText(CallActivity.this, "Network error", Toast.LENGTH_SHORT).show();
                }
            });
        } else {
            java.util.Map<String, String> body = new java.util.HashMap<>();
            body.put("targetUserId", peerId);

            api.sendFriendRequest(body).enqueue(new retrofit2.Callback<JsonObject>() {
                @Override
                public void onResponse(retrofit2.Call<JsonObject> call, retrofit2.Response<JsonObject> response) {
                    isUpdatingFollow = false;
                    if (response.isSuccessful() && response.body() != null) {
                        JsonObject data = response.body();
                        if (data.has("ok") && data.get("ok").getAsBoolean()) {
                            friendStatus = "sent";
                            updateFollowButtonUI();
                            Toast.makeText(CallActivity.this, "Friend Request Sent!", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    followButton.setEnabled(true);
                    Toast.makeText(CallActivity.this, "Friend request already sent or failed", Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onFailure(retrofit2.Call<JsonObject> call, Throwable t) {
                    isUpdatingFollow = false;
                    followButton.setEnabled(true);
                    Toast.makeText(CallActivity.this, "Network error", Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    private boolean isVpnActive() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    android.net.Network activeNetwork = cm.getActiveNetwork();
                    android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(activeNetwork);
                    return caps != null && caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
                } else {
                    java.util.List<java.net.NetworkInterface> interfaces = java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces());
                    for (java.net.NetworkInterface networkInterface : interfaces) {
                        if (networkInterface.isUp()) {
                            String name = networkInterface.getName().toLowerCase();
                            if (name.contains("tun") || name.contains("ppp") || name.contains("p2p") || name.contains("tap")) {
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error checking VPN connection state", e);
        }
        return false;
    }

    private void updateSpeakerButtonUI() {
        if (btnSpeaker != null) {
            btnSpeaker.setImageResource(isSpeakerOn ? R.drawable.ic_volume_up : R.drawable.ic_volume_off);
            btnSpeaker.setBackgroundResource(isSpeakerOn ? R.drawable.bg_round_white : R.drawable.bg_call_btn_red);
            if (isSpeakerOn) {
                btnSpeaker.setImageTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#0F172A")));
            } else {
                btnSpeaker.setImageTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE));
            }
        }
    }

    private void toggleSpeaker() {
        isSpeakerOn = !isSpeakerOn;
        updateSpeakerButtonUI();
        updateAudioRouting();
        resetAutoHideTimer();
    }

    private void updateAudioRouting() {
        if (audioManager == null) return;
        try {
            boolean isWiredHeadset = audioManager.isWiredHeadsetOn();
            boolean isBluetoothSco = audioManager.isBluetoothScoOn();
            
            boolean isBluetoothConnected = false;
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S || 
                androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                try {
                    android.bluetooth.BluetoothAdapter btAdapter = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
                    if (btAdapter != null && btAdapter.isEnabled()) {
                        isBluetoothConnected = isBluetoothSco || audioManager.isBluetoothA2dpOn();
                    }
                } catch (Exception btEx) {
                    Log.e(TAG, "Bluetooth check error: " + btEx.getMessage());
                }
            }
            
            Log.d(TAG, "updateAudioRouting: wired=" + isWiredHeadset + ", bluetooth=" + isBluetoothConnected + ", isVideoCall=" + isVideoCall + ", isSpeakerOn=" + isSpeakerOn);
            
            if (isWiredHeadset) {
                if (isBluetoothSco) {
                    try {
                        audioManager.stopBluetoothSco();
                        audioManager.setBluetoothScoOn(false);
                    } catch (Exception ignored) {}
                }
                setSpeakerphone(false);
            } else if (isBluetoothConnected && !isSpeakerOn) {
                if (!isBluetoothSco) {
                    try {
                        audioManager.startBluetoothSco();
                        audioManager.setBluetoothScoOn(true);
                    } catch (Exception ignored) {}
                }
                setSpeakerphone(false);
            } else {
                if (isBluetoothSco) {
                    try {
                        audioManager.stopBluetoothSco();
                        audioManager.setBluetoothScoOn(false);
                    } catch (Exception ignored) {}
                }
                setSpeakerphone(isSpeakerOn);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error updating audio routing: " + e.getMessage());
        }
    }

    private void setSpeakerphone(boolean on) {
        if (audioManager == null) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                if (on) {
                    java.util.List<android.media.AudioDeviceInfo> devices = audioManager.getAvailableCommunicationDevices();
                    for (android.media.AudioDeviceInfo device : devices) {
                        if (device.getType() == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                            audioManager.setCommunicationDevice(device);
                            break;
                        }
                    }
                } else {
                    audioManager.clearCommunicationDevice();
                }
            } else {
                audioManager.setSpeakerphoneOn(on);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error setting speakerphone state: " + e.getMessage());
            try {
                audioManager.setSpeakerphoneOn(on);
            } catch (Exception ignored) {}
        }
    }

    private void removeSocketListeners() {
        if (socket == null) return;
        if (socketConnectListener != null) socket.off(Socket.EVENT_CONNECT, socketConnectListener);
        if (peerReadyListener != null) socket.off("peer-ready", peerReadyListener);
        if (receiveOfferListener != null) socket.off("receive-offer", receiveOfferListener);
        if (receiveAnswerListener != null) socket.off("receive-answer", receiveAnswerListener);
        if (receiveIceListener != null) socket.off("receive-ice", receiveIceListener);
        if (receivePrivateOfferListener != null) socket.off("receive-private-offer", receivePrivateOfferListener);
        if (receivePrivateAnswerListener != null) socket.off("receive-private-answer", receivePrivateAnswerListener);
        if (receivePrivateIceListener != null) socket.off("receive-private-ice", receivePrivateIceListener);
        if (privateCallAcceptedListener != null) socket.off("private-call-accepted", privateCallAcceptedListener);
        if (privateCallRejectedListener != null) socket.off("private-call-rejected", privateCallRejectedListener);
        if (privateCallCancelledListener != null) socket.off("private-call-cancelled", privateCallCancelledListener);
        if (privateCallEndedListener != null) socket.off("private-call-ended", privateCallEndedListener);
        if (callFailedListener != null) socket.off("call-failed", callFailedListener);
        if (peerDisconnectedListener != null) socket.off("peer-disconnected", peerDisconnectedListener);
        if (callControlListener != null) socket.off("call-control", callControlListener);

        socketConnectListener = null;
        peerReadyListener = null;
        receiveOfferListener = null;
        receiveAnswerListener = null;
        receiveIceListener = null;
        peerDisconnectedListener = null;
        callControlListener = null;
        privateCallCancelledListener = null;
    }

    @Override
    protected void onDestroy() {
        CamverzFirebaseMessagingService.isCallScreenActive = false;
        releaseWakeLock();
        disconnect();
        try {
            unregisterReceiver(headsetReceiver);
        } catch (Exception e) {
            // Ignore if not registered
        }
        super.onDestroy();
    }

    private void startLimitCountdown() {
        if (tokenManager.hasVideoCallPlan() || isBotCall || callEnded) return;
        if (limitCountdownHandler != null && limitCountdownRunnable != null) {
            limitCountdownHandler.removeCallbacks(limitCountdownRunnable);
        }
        limitCountdownHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        limitCountdownRunnable = new Runnable() {
            @Override
            public void run() {
                if (callEnded || isFinishing() || isDestroyed()) {
                    return;
                }
                CallLimitManager.decrementFreeSeconds(CallActivity.this);
                long secondsLeft = CallLimitManager.getFreeSecondsLeft(CallActivity.this);
                Log.d(TAG, "⏱️ Free seconds left: " + secondsLeft);
                if (secondsLeft <= 0) {
                    Log.w(TAG, "⏱️ Free seconds reached 0! Disconnecting call due to limit over.");
                    CallLimitManager.setDisconnectedDueToLimit(CallActivity.this, true);
                    disconnect();
                    return;
                }
                if (limitCountdownHandler != null) {
                    limitCountdownHandler.postDelayed(this, 1000);
                }
            }
        };
        limitCountdownHandler.postDelayed(limitCountdownRunnable, 1000);
    }

    private void showPostCallRewardAdAndFinish() {
        if (isFinishing() || isDestroyed()) return;
        // Strictly prevent any ad display while the call is still ongoing
        if (!callEnded) {
            Log.w(TAG, "Call is still active. Blocking ad from interrupting live call.");
            return;
        }

        String placement = isPrivateCall ? "private_call_rewarded" : "call_exit_rewarded";
        Log.d(TAG, "🚀 [POST-CALL DUAL-AUCTION] Requesting Dual-Auction ad on call exit (placement: " + placement + ", isPrivate: " + isPrivateCall + ")");

        if (AdManager.getInstance().isDualBiddingReady()) {
            executePostCallDualAdAndFinish(placement);
        } else {
            android.app.ProgressDialog progress = new android.app.ProgressDialog(this);
            progress.setMessage("Loading ad... Please wait");
            progress.setCancelable(false);
            try { progress.show(); } catch (Exception ignored) {}

            AdManager.getInstance().preloadDualBiddingAds(this);

            final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
            final Runnable[] checkRunnable = new Runnable[1];
            final int[] attempts = new int[]{0};

            checkRunnable[0] = new Runnable() {
                @Override
                public void run() {
                    if (isFinishing() || isDestroyed()) {
                        try { progress.dismiss(); } catch (Exception ignored) {}
                        return;
                    }
                    if (AdManager.getInstance().isDualBiddingReady()) {
                        try { progress.dismiss(); } catch (Exception ignored) {}
                        executePostCallDualAdAndFinish(placement);
                    } else if (++attempts[0] < 10) { // 2.5s timeout (10 * 250ms)
                        handler.postDelayed(this, 250);
                    } else {
                        try { progress.dismiss(); } catch (Exception ignored) {}
                        Log.w(TAG, "Dual bidding ad buffer timeout on call exit. Finishing call.");
                        finish();
                    }
                }
            };
            handler.postDelayed(checkRunnable[0], 250);
        }
    }

    private void executePostCallDualAdAndFinish(String placement) {
        AdManager.getInstance().showRewardedAd(this, placement, new AdManager.RewardedAdCallback() {
            @Override
            public void onRewardEarned() {
                Log.d(TAG, "Post-call dual-auction ad completed.");
            }

            @Override
            public void onAdDismissed(boolean rewarded) {
                runOnUiThread(() -> finish());
            }

            @Override
            public void onAdFailed(String reason) {
                Log.w(TAG, "Post-call dual ad failed (" + reason + "). Finishing call.");
                runOnUiThread(() -> finish());
            }
        });
    }

    private void showPostCallInterstitialAdAndFinish() {
        if (isFinishing() || isDestroyed()) return;
        // Strictly prevent any ad display while the call is still ongoing
        if (!callEnded) {
            Log.w(TAG, "Call is still active. Blocking interstitial ad from interrupting live call.");
            return;
        }

        String placement = isPrivateCall ? "private_call_exit" : "call_exit";
        Log.d(TAG, "🚀 [POST-CALL INTERSTITIAL] Requesting interstitial ad for placement: " + placement);
        AdManager.getInstance().showInterstitialWithFallback(this, placement, false, watched -> {
            Log.d(TAG, "Post-call interstitial ad completed (watched: " + watched + "). Finishing call.");
            runOnUiThread(() -> finish());
        });
    }

    private void preloadPostCallDualBiddingAds() {
        if (tokenManager != null && tokenManager.isVideoCallAdFree()) return;
        if (isFinishing() || isDestroyed()) return;

        AdManager.getInstance().preloadDualBiddingAds(getApplicationContext());
    }
}
