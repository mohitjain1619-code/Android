package com.mohit.camverz;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import org.json.JSONObject;

import io.socket.client.Socket;

/**
 * Handles Mute, Cut/Decline, and Swipe-Dismiss actions directly from
 * incoming call and live match broadcast notifications without launching UI.
 */
public class CallNotificationActionReceiver extends BroadcastReceiver {
    private static final String TAG = "CallNotifAction";

    public static final String ACTION_MUTE_CALL = "com.mohit.camverz.ACTION_MUTE_CALL";
    public static final String ACTION_DECLINE_CALL = "com.mohit.camverz.ACTION_DECLINE_CALL";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (action == null) return;

        Log.d(TAG, "📲 Notification action received: " + action);

        if (ACTION_MUTE_CALL.equals(action)) {
            // Instantly silence looping ringtone + vibration and update notification silently
            CallRingtoneManager.getInstance().stop();
            NotificationHelper.muteIncomingCallNotification(context, intent);
        } else if (ACTION_DECLINE_CALL.equals(action)) {
            // Instantly cut/dismiss call notification and silence all ringing/vibration
            CallRingtoneManager.getInstance().stop();
            NotificationHelper.cancelIncomingCallNotification(context);

            boolean isPrivateCall = intent.getBooleanExtra("isPrivateCall", false);
            String callerId = intent.getStringExtra("callerId");
            if (isPrivateCall) {
                CallManager.setIncomingCallPending(false);
                if (callerId != null && !callerId.isEmpty()) {
                    try {
                        Socket socket = SocketManager.getInstance();
                        if (socket != null && socket.connected()) {
                            JSONObject reject = new JSONObject();
                            reject.put("callerId", callerId);
                            socket.emit("reject-private-call", reject);
                            Log.d(TAG, "📤 Emitted reject-private-call from notification for caller: " + callerId);
                        }
                    } catch (Exception e) {
                        Log.w(TAG, "Could not emit reject-private-call: " + e.getMessage());
                    }
                }
            }
        }
    }
}
