package com.mohit.camverz;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import android.widget.TextView;
import android.widget.Button;

import org.json.JSONException;
import org.json.JSONObject;

import io.socket.client.Socket;
import io.socket.emitter.Emitter;
import com.mohit.camverz.api.TokenManager;

/**
 * Singleton handler for incoming private calls.
 * Registers listeners on the global socket so incoming calls are received
 * regardless of which Activity is currently in the foreground.
 * 
 * Handles:
 * - Showing incoming call dialog on any screen
 * - Dismissing dialog if caller cancels
 * - Preventing duplicate dialogs
 * - Preventing accept of already-cancelled calls
 * - Rejecting calls when user is busy
 */
public class IncomingCallHandler implements Application.ActivityLifecycleCallbacks {

    private static final String TAG = "IncomingCallHandler";
    private static IncomingCallHandler instance;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Socket socket;
    private Activity currentActivity;
    private AlertDialog currentIncomingDialog;
    private boolean isRegistered = false;

    // Pending call data
    private String pendingCallerId;
    private String pendingCallerName;
    private String pendingCallerAvatar;
    private boolean pendingIsVideo;
    private String pendingRoomName;

    private Emitter.Listener incomingCallListener;
    private Emitter.Listener callCancelledListener;
    private Emitter.Listener callFailedListener;
    private Emitter.Listener connectListener;
    private Emitter.Listener matchBroadcastListener;
    
    private android.content.Context appContext;

    private IncomingCallHandler() {}

    public static synchronized IncomingCallHandler getInstance() {
        if (instance == null) {
            instance = new IncomingCallHandler();
        }
        return instance;
    }

    /**
     * Initialize the handler. Call this once from the first activity after login.
     * @param app The Application instance for activity lifecycle tracking
     * @param socket The socket instance
     */
    public void init(Application app, Socket socket) {
        if (isRegistered) {
            // Already registered, just update socket reference
            unregisterListeners();
        }
        this.appContext = app.getApplicationContext();
        this.socket = socket;
        app.registerActivityLifecycleCallbacks(this);
        registerListeners();
        isRegistered = true;
        UnreadManager.getInstance().init(appContext, socket);
        Log.d(TAG, "IncomingCallHandler & UnreadManager initialized");
    }

    /**
     * Clean up. Call on logout.
     */
    public void destroy(Application app) {
        unregisterListeners();
        app.unregisterActivityLifecycleCallbacks(this);
        dismissIncomingDialog();
        isRegistered = false;
        currentActivity = null;
        appContext = null;
        Log.d(TAG, "IncomingCallHandler destroyed");
    }

    private void registerListeners() {
        if (socket == null) return;

        connectListener = args -> {
            Log.d(TAG, "Socket connected/reconnected, auto-emitting register-user");
            try {
                if (appContext != null) {
                    TokenManager tokenManager = TokenManager.getInstance(appContext);
                    if (tokenManager.isLoggedIn()) {
                        JSONObject obj = new JSONObject();
                        obj.put("uid", tokenManager.getUserId());
                        socket.emit("register-user", obj);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error in auto-register-user connect listener", e);
            }
        };
        socket.on(Socket.EVENT_CONNECT, connectListener);

        incomingCallListener = args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String callerId = data.getString("callerId");
                String callerName = data.optString("callerName", "Unknown");
                String callerAvatar = data.optString("callerAvatar", "");
                boolean isVideo = data.optBoolean("isVideo", true);
                String roomName = data.getString("room");

                Log.d(TAG, "Incoming private call from " + callerName + " (id: " + callerId + ")");

                // If already in a call, check if it's the SAME active call before auto-rejecting
                if (CallManager.isCallActive()) {
                    String activePeer = CallManager.getCurrentPeerId();
                    String activeRoom = CallManager.getCurrentRoomName();
                    if ((callerId != null && callerId.equals(activePeer)) ||
                        (roomName != null && roomName.equals(activeRoom))) {
                        Log.d(TAG, "Duplicate incoming-private-call event for active call (caller: " + callerId + ", room: " + roomName + "), ignoring.");
                        return;
                    }
                    Log.d(TAG, "Already in a call with " + activePeer + ", auto-rejecting incoming call from " + callerId);
                    try {
                        JSONObject reject = new JSONObject();
                        reject.put("callerId", callerId);
                        socket.emit("reject-private-call", reject);
                    } catch (JSONException ex) {
                        Log.e(TAG, "Error emitting reject-private-call", ex);
                    }
                    return;
                }

                // If another incoming call is already pending, check if it's duplicate before rejecting
                if (CallManager.isIncomingCallPending()) {
                    if ((callerId != null && callerId.equals(pendingCallerId)) ||
                        (roomName != null && roomName.equals(pendingRoomName))) {
                        Log.d(TAG, "Duplicate incoming-private-call event for pending call from " + callerId + ", ignoring.");
                        return;
                    }
                    Log.d(TAG, "Already have a pending incoming call from " + pendingCallerId + ", rejecting new one from " + callerId);
                    try {
                        JSONObject reject = new JSONObject();
                        reject.put("callerId", callerId);
                        socket.emit("reject-private-call", reject);
                    } catch (JSONException ex) {
                        Log.e(TAG, "Error emitting reject-private-call", ex);
                    }
                    return;
                }

                // Store pending call data
                pendingCallerId = callerId;
                pendingCallerName = callerName;
                pendingCallerAvatar = callerAvatar;
                pendingIsVideo = isVideo;
                pendingRoomName = roomName;
                CallManager.setIncomingCallPending(true);

                mainHandler.post(() -> showIncomingCallDialog());

            } catch (JSONException e) {
                Log.e(TAG, "Error handling incoming-private-call", e);
            }
        };
        socket.on("incoming-private-call", incomingCallListener);

        callCancelledListener = args -> {
            Log.d(TAG, "Private call cancelled by caller");
            mainHandler.post(() -> {
                dismissIncomingDialog();
                CallRingtoneManager.getInstance().stop();
                NotificationHelper.cancelIncomingCallNotification(appContext);
                CallManager.setIncomingCallPending(false);
                pendingCallerId = null;
            });
        };
        socket.on("private-call-cancelled", callCancelledListener);
        matchBroadcastListener = args -> {
            try {
                if (args == null || args.length == 0) return;
                JSONObject data = (JSONObject) args[0];
                String bId = data.optString("broadcastId");
                String cId = data.optString("callerId");
                String cName = data.optString("callerName", "Camverz User");
                String cAvatar = data.optString("callerAvatar", "av1");
                String cGender = data.optString("callerGender", "");
                String cat = data.optString("category", "");
                boolean tVerified = "true".equalsIgnoreCase(data.optString("targetVerified"));

                Context ctx = currentActivity != null && !currentActivity.isFinishing() && !currentActivity.isDestroyed()
                        ? currentActivity
                        : (appContext != null ? appContext : CamverzApp.getInstance());

                mainHandler.post(() -> {
                    NotificationHelper.showIncomingBroadcastNotification(
                            ctx, bId, cId, cName, cAvatar, cGender, cat, tVerified
                    );
                });
            } catch (Exception e) {
                Log.e(TAG, "Error handling match_broadcast socket event", e);
            }
        };
        socket.on("match_broadcast", matchBroadcastListener);
    }

    private void unregisterListeners() {
        if (socket == null) return;
        if (incomingCallListener != null) socket.off("incoming-private-call", incomingCallListener);
        if (callCancelledListener != null) socket.off("private-call-cancelled", callCancelledListener);
        if (matchBroadcastListener != null) socket.off("match_broadcast", matchBroadcastListener);
        if (connectListener != null) socket.off(Socket.EVENT_CONNECT, connectListener);
        incomingCallListener = null;
        callCancelledListener = null;
        matchBroadcastListener = null;
        connectListener = null;
    }

    private void showIncomingCallDialog() {
        if (currentActivity == null || currentActivity.isFinishing() || currentActivity.isDestroyed()) {
            Log.d(TAG, "No foreground activity to show dialog. Dispatching heads-up call notification with ringtone.");
            // Do NOT auto-reject! Dispatch full heads-up notification with incoming ringtone
            Context ctx = appContext != null ? appContext : CamverzApp.getInstance();
            if (ctx != null) {
                NotificationHelper.showIncomingCallNotification(
                        ctx,
                        pendingCallerId,
                        pendingCallerName,
                        pendingCallerAvatar,
                        pendingIsVideo,
                        pendingRoomName
                );
            }
            return;
        }

        // Don't show dialog if we're already on CallActivity
        if (currentActivity instanceof CallActivity) {
            String activePeer = CallManager.getCurrentPeerId();
            String activeRoom = CallManager.getCurrentRoomName();
            if ((pendingCallerId != null && pendingCallerId.equals(activePeer)) ||
                (pendingRoomName != null && pendingRoomName.equals(activeRoom))) {
                Log.d(TAG, "Already on CallActivity for this active call, ignoring incoming call dialog");
                return;
            }
            Log.d(TAG, "Already on CallActivity, auto-rejecting new call from " + pendingCallerId);
            rejectPendingCall();
            return;
        }

        dismissIncomingDialog(); // Dismiss any previous dialog

        // Play incoming ringtone immediately while dialog is shown
        CallRingtoneManager.getInstance().startIncomingRinging(currentActivity);

        String callType = pendingIsVideo ? "Video Call" : "Voice Call";
        
        AlertDialog.Builder builder = new AlertDialog.Builder(currentActivity);
        builder.setTitle("Incoming " + callType);
        builder.setMessage(pendingCallerName + " is calling you" + (pendingIsVideo ? " with video." : " with voice.") + "\n\n(A short sponsor video will play after the call ends).");
        builder.setCancelable(false);
        
        builder.setPositiveButton("Accept", (dialog, which) -> {
            CallRingtoneManager.getInstance().stop();
            NotificationHelper.cancelIncomingCallNotification(appContext != null ? appContext : currentActivity);
            // Verify call is still valid before accepting
            if (!CallManager.isIncomingCallPending() || pendingCallerId == null) {
                Log.w(TAG, "Call was already cancelled, not opening CallActivity");
                return;
            }
            
            String callerToStart = pendingCallerId;
            String callerNameToStart = pendingCallerName;
            String callerAvatarToStart = pendingCallerAvatar;
            boolean isVideoToStart = pendingIsVideo;
            String roomToStart = pendingRoomName;

            CallManager.setIncomingCallPending(false);
            CallManager.setCallActive(true);
            CallManager.setCurrentPeerId(callerToStart);
            CallManager.setCurrentRoomName(roomToStart);
            
            Intent intent = new Intent(currentActivity, CallActivity.class);
            intent.putExtra("targetUserId", callerToStart);
            intent.putExtra("targetUserName", callerNameToStart);
            intent.putExtra("targetUserAvatar", callerAvatarToStart);
            intent.putExtra("isVideoCall", isVideoToStart);
            intent.putExtra("isCaller", false);
            intent.putExtra("isPrivateCall", true);
            intent.putExtra("roomName", roomToStart);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            currentActivity.startActivity(intent);
            
            pendingCallerId = null;
        });
        
        builder.setNegativeButton("Reject", (dialog, which) -> {
            CallRingtoneManager.getInstance().stop();
            NotificationHelper.cancelIncomingCallNotification(appContext != null ? appContext : currentActivity);
            rejectPendingCall();
        });

        try {
            currentIncomingDialog = builder.create();
            currentIncomingDialog.show();

            // Enforce dark high-contrast text colors so dialog is 100% visible regardless of app theme
            int titleId = currentActivity.getResources().getIdentifier("alertTitle", "id", "android");
            if (titleId > 0) {
                TextView titleView = currentIncomingDialog.findViewById(titleId);
                if (titleView != null) {
                    titleView.setTextColor(android.graphics.Color.parseColor("#1F2937"));
                    titleView.setTypeface(null, android.graphics.Typeface.BOLD);
                }
            }
            TextView messageView = currentIncomingDialog.findViewById(android.R.id.message);
            if (messageView != null) {
                messageView.setTextColor(android.graphics.Color.parseColor("#374151"));
            }
            Button posBtn = currentIncomingDialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (posBtn != null) {
                posBtn.setTextColor(android.graphics.Color.parseColor("#059669"));
                posBtn.setTypeface(null, android.graphics.Typeface.BOLD);
            }
            Button negBtn = currentIncomingDialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            if (negBtn != null) {
                negBtn.setTextColor(android.graphics.Color.parseColor("#DC2626"));
                negBtn.setTypeface(null, android.graphics.Typeface.BOLD);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error showing incoming call dialog", e);
            rejectPendingCall();
        }
    }

    private void rejectPendingCall() {
        CallRingtoneManager.getInstance().stop();
        NotificationHelper.cancelIncomingCallNotification(appContext);
        if (pendingCallerId != null && socket != null) {
            try {
                JSONObject reject = new JSONObject();
                reject.put("callerId", pendingCallerId);
                socket.emit("reject-private-call", reject);
            } catch (JSONException ex) {
                Log.e(TAG, "Error emitting reject-private-call", ex);
            }
        }
        CallManager.setIncomingCallPending(false);
        pendingCallerId = null;
    }

    private void dismissIncomingDialog() {
        CallRingtoneManager.getInstance().stop();
        NotificationHelper.cancelIncomingCallNotification(appContext);
        if (currentIncomingDialog != null && currentIncomingDialog.isShowing()) {
            try {
                currentIncomingDialog.dismiss();
            } catch (Exception e) {
                Log.e(TAG, "Error dismissing incoming call dialog", e);
            }
            currentIncomingDialog = null;
        }
    }

    // ============================================
    // Activity Lifecycle Callbacks
    // ============================================

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        currentActivity = activity;
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
        if (currentActivity == activity) {
            // Don't null out immediately — the dialog might still need the reference
            // during activity transition
        }
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
        if (currentActivity == activity) {
            dismissIncomingDialog();
            currentActivity = null;
        }
    }

    @Override public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {}
    @Override public void onActivityStarted(@NonNull Activity activity) {}
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {}
    @Override public void onActivityDestroyed(@NonNull Activity activity) {}
}
