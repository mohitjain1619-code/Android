package com.mohit.camverz;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mohit.camverz.api.ApiClient;
import com.mohit.camverz.api.ApiService;
import com.mohit.camverz.api.TokenManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

import de.hdodenhof.circleimageview.CircleImageView;
import io.socket.client.Socket;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ChatActivity extends BaseActivity {

    private static final String TAG = "ChatActivity";
    private RecyclerView recyclerView;
    private ChatAdapter chatAdapter;
    private List<Message> messages;
    private EditText messageEditText;
    private Button sendButton;
    private View replyPreviewLayout;
    private TextView tvReplyName;
    private TextView tvReplyText;
    private TextView toolbarStatus;
    private ImageView btnCancelReply;
    private Message replyingToMessage = null;
    private String chatId;
    private String currentUserId;
    private String receiverId;
    private String receiverName;
    private String receiverAvatar;
    
    private ApiService api;
    private TokenManager tokenManager;
    private Socket socket;
    
    private boolean isBlocked = false;
    private boolean isBlockedByOther = false;
    private ProfileUpdateManager.OnProfileUpdatedListener profileUpdateListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);

        api = ApiClient.getInstance(this).getApi();
        tokenManager = TokenManager.getInstance(this);
        socket = SocketManager.getInstance();
        currentUserId = tokenManager.getUserId();
        
        chatId = getIntent().getStringExtra("chatId");
        receiverId = getIntent().getStringExtra("userId");
        if (receiverId == null || receiverId.isEmpty()) {
            receiverId = getIntent().getStringExtra("targetUserId");
        }
        if (receiverId == null || receiverId.isEmpty()) {
            receiverId = getIntent().getStringExtra("senderId");
        }

        receiverName = getIntent().getStringExtra("userName");
        if (receiverName == null || receiverName.isEmpty()) {
            receiverName = getIntent().getStringExtra("targetUserName");
        }
        if (receiverName == null || receiverName.isEmpty()) {
            receiverName = getIntent().getStringExtra("senderName");
        }

        receiverAvatar = getIntent().getStringExtra("userAvatar");
        if (receiverAvatar == null || receiverAvatar.isEmpty()) {
            receiverAvatar = getIntent().getStringExtra("targetUserAvatar");
        }
        if (receiverAvatar == null || receiverAvatar.isEmpty()) {
            receiverAvatar = getIntent().getStringExtra("senderAvatar");
        }
        String receiverPhotoUrl = getIntent().getStringExtra("userPhotoUrl");

        View toolbar = findViewById(R.id.toolbar);
        findViewById(R.id.back_button).setOnClickListener(v -> finish());

        View messageInputLayout = findViewById(R.id.message_input_layout);
        applyWindowInsets(toolbar, messageInputLayout);

        CircleImageView toolbarAvatar = findViewById(R.id.toolbar_avatar);
        TextView toolbarUsername = findViewById(R.id.toolbar_username);
        toolbarStatus = findViewById(R.id.toolbar_status);
        
        ImageView videoCallBtn = findViewById(R.id.video_call_button);
        ImageView voiceCallBtn = findViewById(R.id.voice_call_button);

        toolbarUsername.setText(receiverName != null && !receiverName.isEmpty() ? receiverName : getString(R.string.chat_title));
        AvatarHelper.loadAvatar(this, receiverPhotoUrl, receiverAvatar, receiverName, toolbarAvatar);

        if (receiverId != null && !receiverId.isEmpty()) {
            api.getUser(receiverId).enqueue(new Callback<JsonObject>() {
                @Override
                public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                    if (response.isSuccessful() && response.body() != null) {
                        JsonObject data = response.body();
                        if (data.has("ok") && data.get("ok").getAsBoolean() && data.has("user")) {
                            JsonObject u = data.getAsJsonObject("user");
                            String fetchedName = u.has("name") && !u.get("name").isJsonNull() ? u.get("name").getAsString() : null;
                            String fetchedAvatar = u.has("avatar") && !u.get("avatar").isJsonNull() ? u.get("avatar").getAsString() : null;
                            String fetchedPhotoUrl = u.has("photoUrl") && !u.get("photoUrl").isJsonNull() ? u.get("photoUrl").getAsString() : null;

                            if (fetchedName != null && !fetchedName.trim().isEmpty() && !"Community Poster".equalsIgnoreCase(fetchedName) && !"User".equalsIgnoreCase(fetchedName)) {
                                receiverName = fetchedName;
                                toolbarUsername.setText(receiverName);
                            }
                            if (fetchedAvatar != null && !fetchedAvatar.isEmpty()) {
                                receiverAvatar = fetchedAvatar;
                            }
                            String finalPhotoUrl = (fetchedPhotoUrl != null && !fetchedPhotoUrl.isEmpty()) ? fetchedPhotoUrl : receiverPhotoUrl;
                            AvatarHelper.loadAvatar(ChatActivity.this, finalPhotoUrl, receiverAvatar, receiverName, toolbarAvatar);
                            if (chatAdapter != null) {
                                chatAdapter.updateReceiverAvatar(receiverAvatar, finalPhotoUrl);
                            }
                        }
                    }
                }

                @Override
                public void onFailure(Call<JsonObject> call, Throwable t) {
                }
            });
        }

        profileUpdateListener = (userId, newName, newAvatar) -> {
            runOnUiThread(() -> {
                if (userId != null && userId.equals(receiverId)) {
                    if (newName != null && !newName.isEmpty()) {
                        receiverName = newName;
                        if (toolbarUsername != null) toolbarUsername.setText(receiverName);
                    }
                    if (newAvatar != null && !newAvatar.isEmpty()) {
                        receiverAvatar = newAvatar;
                        if (toolbarAvatar != null) {
                            AvatarHelper.loadAvatar(this, receiverAvatar, receiverAvatar, receiverName, toolbarAvatar);
                        }
                        if (chatAdapter != null) {
                            chatAdapter.updateReceiverAvatar(receiverAvatar, null);
                        }
                    }
                }
            });
        };
        ProfileUpdateManager.getInstance(this).registerListener(profileUpdateListener);

        View.OnClickListener profileListener = v -> navigateToProfileDirectly();
        toolbarAvatar.setOnClickListener(profileListener);
        toolbarUsername.setOnClickListener(profileListener);
        
        videoCallBtn.setOnClickListener(v -> initiateCall(true));
        voiceCallBtn.setOnClickListener(v -> initiateCall(false));

        recyclerView = findViewById(R.id.chat_recycler_view);
        recyclerView.setHasFixedSize(true);
        LinearLayoutManager linearLayoutManager = new LinearLayoutManager(getApplicationContext());
        linearLayoutManager.setStackFromEnd(true);
        recyclerView.setLayoutManager(linearLayoutManager);

        messageEditText = findViewById(R.id.message_edit_text);
        sendButton = findViewById(R.id.send_button);
        replyPreviewLayout = findViewById(R.id.reply_preview_layout);
        tvReplyName = findViewById(R.id.tv_reply_name);
        tvReplyText = findViewById(R.id.tv_reply_text);
        btnCancelReply = findViewById(R.id.btn_cancel_reply);

        if (btnCancelReply != null) {
            btnCancelReply.setOnClickListener(v -> cancelReply());
        }

        sendButton.setOnClickListener(v -> {
            if (isBlocked) {
                showBlockedDialog(getString(R.string.blocked_user_send_msg_error));
                return;
            }
            if (isBlockedByOther) {
                showBlockedDialog(getString(R.string.blocked_by_other_send_msg_error));
                return;
            }
            
            String msg = messageEditText.getText().toString();
            if (!msg.equals("")) {
                sendMessage(msg);
            }
            messageEditText.setText("");
        });

        messages = new ArrayList<>();
        chatAdapter = new ChatAdapter(this, messages, receiverAvatar, receiverPhotoUrl);
        chatAdapter.setOnMessageDeleteListener((message, position, forEveryone) -> {
            performDeleteMessage(message, position, forEveryone);
        });
        chatAdapter.setOnMessageReplyListener((message, position) -> {
            startReplyingTo(message);
        });
        recyclerView.setAdapter(chatAdapter);

        setupSocket();
        checkBlockStatus();

        boolean autoStartCall = getIntent().getBooleanExtra("autoStartCall", false);
        if (autoStartCall) {
            getIntent().removeExtra("autoStartCall");
            initiateCall(true);
        }
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        CamverzFirebaseMessagingService.activeChatUserId = receiverId;
        if (tokenManager.isLoggedIn()) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("uid", tokenManager.getUserId());
                socket.emit("register-user", obj);
            } catch (Exception e) {
                Log.e(TAG, "Error auto-registering user in ChatActivity.onResume", e);
            }
        }
        resolveChatIdAndLoadMessages();
        markAsRead();
    }

    private void setupSocket() {
        socket.on("new_message", args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String senderId = data.getString("senderId");
                
                // If message is from the user we are chatting with, or from ourselves (sync)
                if (senderId.equals(receiverId) || senderId.equals(currentUserId)) {
                    String msgChatId = data.has("chatId") ? data.getString("chatId") : null;
                    if (msgChatId != null && !msgChatId.isEmpty()) {
                        chatId = msgChatId;
                    }
                    runOnUiThread(() -> {
                        if (toolbarStatus != null) {
                            toolbarStatus.setVisibility(View.GONE);
                        }
                        loadMessages(); // reload messages to get the latest
                        markAsRead();
                    });
                }
            } catch (JSONException e) {
                Log.e(TAG, "Error handling new_message event", e);
            }
        });

        socket.on("message_deleted", args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String deletedMsgId = data.getString("messageId");
                String msgChatId = data.has("chatId") ? data.getString("chatId") : null;
                if (chatId != null && msgChatId != null && !chatId.equals(msgChatId)) {
                    return;
                }
                runOnUiThread(() -> removeMessageById(deletedMsgId));
            } catch (JSONException e) {
                Log.e(TAG, "Error handling message_deleted socket event", e);
            }
        });

        socket.on("user_typing", args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String senderId = data.getString("senderId");
                boolean isTyping = data.optBoolean("isTyping", false);
                if (senderId.equals(receiverId)) {
                    runOnUiThread(() -> {
                        if (toolbarStatus != null) {
                            if (isTyping) {
                                toolbarStatus.setText(R.string.typing_status);
                                toolbarStatus.setVisibility(View.VISIBLE);
                            } else {
                                toolbarStatus.setVisibility(View.GONE);
                            }
                        }
                    });
                }
            } catch (Exception e) {
                Log.e(TAG, "Error handling user_typing socket event", e);
            }
        });
    }

    private void checkBlockStatus() {
        if (!tokenManager.isLoggedIn()) return;
        
        api.getFriendStatus(receiverId).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean()) {
                        isBlocked = data.has("isBlocked") && data.get("isBlocked").getAsBoolean();
                        isBlockedByOther = data.has("isBlockedByOther") && data.get("isBlockedByOther").getAsBoolean();
                    }
                }
            }
            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                Log.e(TAG, "Error checking block status", t);
            }
        });
    }

    private void showBlockedDialog(String message) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LayoutInflater inflater = getLayoutInflater();
        View dialogView = inflater.inflate(R.layout.dialog_user_blocked, null);
        builder.setView(dialogView);
        
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        
        TextView msgView = dialogView.findViewById(R.id.messageBlocked);
        if (msgView != null) {
            msgView.setText(message);
        }
        
        Button btnOk = dialogView.findViewById(R.id.btn_ok);
        btnOk.setOnClickListener(v -> dialog.dismiss());
        
        dialog.show();
    }
    
    private void initiateCall(boolean isVideo) {
        if (isBlocked) {
            showBlockedDialog(getString(R.string.blocked_user_call_error));
            return;
        }
        if (isBlockedByOther) {
            showBlockedDialog(getString(R.string.blocked_by_other_call_error));
            return;
        }

        String callType = isVideo ? "Video Call" : "Voice Call";
        String targetName = (receiverName != null && !receiverName.isEmpty()) ? receiverName : "user";

        new AlertDialog.Builder(this)
                .setTitle("Start " + callType)
                .setMessage("Start private " + callType.toLowerCase(Locale.US) + " with " + targetName + "?\n\n(A short sponsor video will play after the call ends).")
                .setPositiveButton("Start Call", (dialog, which) -> {
                    Intent intent = new Intent(ChatActivity.this, CallActivity.class);
                    intent.putExtra("targetUserId", receiverId);
                    intent.putExtra("targetUserName", receiverName);
                    intent.putExtra("targetUserAvatar", receiverAvatar);
                    intent.putExtra("isVideoCall", isVideo);
                    intent.putExtra("isCaller", true);
                    intent.putExtra("isPrivateCall", true);
                    startActivity(intent);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startReplyingTo(Message message) {
        if (message == null) return;
        replyingToMessage = message;
        if (replyPreviewLayout != null) {
            replyPreviewLayout.setVisibility(View.VISIBLE);
        }
        if (tvReplyName != null) {
            boolean isMe = currentUserId != null && currentUserId.equals(message.getSenderId());
            tvReplyName.setText(isMe ? "Replying to yourself" : ("Replying to " + (receiverName != null ? receiverName : "user")));
        }
        if (tvReplyText != null) {
            tvReplyText.setText(message.getMessage());
        }
        if (messageEditText != null) {
            messageEditText.requestFocus();
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(messageEditText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }
        }
    }

    private void cancelReply() {
        replyingToMessage = null;
        if (replyPreviewLayout != null) {
            replyPreviewLayout.setVisibility(View.GONE);
        }
    }

    private void sendMessage(String msg) {
        Map<String, String> body = new HashMap<>();
        body.put("text", msg);
        
        if (replyingToMessage != null) {
            if (replyingToMessage.getMessageId() != null) {
                body.put("replyToId", replyingToMessage.getMessageId());
            }
            if (replyingToMessage.getMessage() != null) {
                body.put("replyToText", replyingToMessage.getMessage());
            }
            boolean isMe = currentUserId != null && currentUserId.equals(replyingToMessage.getSenderId());
            body.put("replyToSenderName", isMe ? "You" : (receiverName != null ? receiverName : "User"));
            cancelReply();
        }
        
        api.sendMessage(receiverId, body).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean()) {
                        if (data.has("chatId")) {
                            chatId = data.get("chatId").getAsString();
                        }
                        loadMessages(); // reload to show sent message
                    } else {
                        Toast.makeText(ChatActivity.this, getString(R.string.failed_to_send), Toast.LENGTH_SHORT).show();
                    }
                }
            }
            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                Toast.makeText(ChatActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void resolveChatIdAndLoadMessages() {
        if (chatId != null && !chatId.isEmpty()) {
            loadMessages();
            return;
        }
        if (!tokenManager.isLoggedIn() || receiverId == null) {
            loadMessages();
            return;
        }
        api.getChats().enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean() && data.has("chats")) {
                        JsonArray chatsArray = data.getAsJsonArray("chats");
                        for (int i = 0; i < chatsArray.size(); i++) {
                            JsonObject chatObj = chatsArray.get(i).getAsJsonObject();
                            if (chatObj.has("otherUser") && !chatObj.get("otherUser").isJsonNull()) {
                                JsonObject otherUserObj = chatObj.getAsJsonObject("otherUser");
                                String otherUserId = otherUserObj.has("id") ? otherUserObj.get("id").getAsString() : "";
                                if (otherUserId.equals(receiverId)) {
                                    chatId = chatObj.has("id") ? chatObj.get("id").getAsString() : "";
                                    break;
                                }
                            }
                        }
                    }
                }
                loadMessages();
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                Log.e(TAG, "Error resolving chatId in resolveChatIdAndLoadMessages", t);
                loadMessages();
            }
        });
    }

    private void loadMessages() {
        String targetId = (chatId != null && !chatId.isEmpty()) ? chatId : receiverId;
        api.getMessages(targetId, 50, null).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean()) {
                        messages.clear();
                        if (data.has("messages")) {
                            JsonArray msgArray = data.getAsJsonArray("messages");
                            // Backend returns messages in chronological order (oldest first)
                            for (int i = 0; i < msgArray.size(); i++) {
                                JsonElement element = msgArray.get(i);
                                JsonObject msgObj = element.getAsJsonObject();
                                Message m = new Message();
                                m.setMessageId(msgObj.has("id") ? msgObj.get("id").getAsString() : "");
                                m.setSenderId(msgObj.has("senderId") ? msgObj.get("senderId").getAsString() : "");
                                // Derive receiverId: if sender is me, receiver is the other user; else receiver is me
                                String senderId = msgObj.has("senderId") ? msgObj.get("senderId").getAsString() : "";
                                if (senderId.equals(currentUserId)) {
                                    m.setReceiverId(receiverId);
                                } else {
                                    m.setReceiverId(currentUserId);
                                }
                                m.setMessage(msgObj.has("text") ? msgObj.get("text").getAsString() : "");
                                if (msgObj.has("replyToId") && !msgObj.get("replyToId").isJsonNull()) {
                                    m.setReplyToId(msgObj.get("replyToId").getAsString());
                                }
                                if (msgObj.has("replyToText") && !msgObj.get("replyToText").isJsonNull()) {
                                    m.setReplyToText(msgObj.get("replyToText").getAsString());
                                }
                                if (msgObj.has("replyToSenderName") && !msgObj.get("replyToSenderName").isJsonNull()) {
                                    m.setReplyToSenderName(msgObj.get("replyToSenderName").getAsString());
                                }
                                // Parse createdAt ISO string to epoch millis
                                m.setTimestamp(parseIsoTimestamp(msgObj));
                                m.setSeen(msgObj.has("read") && msgObj.get("read").getAsBoolean());
                                messages.add(m);
                            }
                        }
                        chatAdapter.notifyDataSetChanged();
                        if (messages.size() > 0) {
                            recyclerView.scrollToPosition(messages.size() - 1);
                        }
                    }
                }
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                Log.e(TAG, "Error loading messages", t);
            }
        });
    }

    /**
     * Parse the "createdAt" ISO 8601 timestamp from a message JSON object to epoch millis.
     * Falls back to current time if parsing fails.
     */
    private long parseIsoTimestamp(JsonObject msgObj) {
        try {
            if (msgObj.has("createdAt") && !msgObj.get("createdAt").isJsonNull()) {
                String isoStr = msgObj.get("createdAt").getAsString();
                // Handle ISO 8601 format: "2026-08-12T14:30:00.000Z"
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
                sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                java.util.Date date = sdf.parse(isoStr);
                if (date != null) return date.getTime();
            }
        } catch (Exception e) {
            // Try alternate format without millis
            try {
                if (msgObj.has("createdAt") && !msgObj.get("createdAt").isJsonNull()) {
                    String isoStr = msgObj.get("createdAt").getAsString();
                    SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
                    sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                    java.util.Date date = sdf.parse(isoStr);
                    if (date != null) return date.getTime();
                }
            } catch (Exception ex) {
                Log.e(TAG, "Error parsing timestamp", ex);
            }
        }
        return System.currentTimeMillis();
    }

    private void markAsRead() {
        String targetId = (chatId != null && !chatId.isEmpty()) ? chatId : receiverId;
        if (currentUserId != null && targetId != null) {
            api.markChatRead(targetId).enqueue(new Callback<JsonObject>() {
                @Override
                public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {}
                @Override
                public void onFailure(Call<JsonObject> call, Throwable t) {}
            });
        }
    }
    
    private void performDeleteMessage(Message message, int position, boolean forEveryone) {
        if (message == null || message.getMessageId() == null || message.getMessageId().isEmpty()) {
            Toast.makeText(this, "Message identifier not found", Toast.LENGTH_SHORT).show();
            return;
        }

        api.deleteMessage(message.getMessageId(), forEveryone).enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (response.isSuccessful() && response.body() != null) {
                    JsonObject data = response.body();
                    if (data.has("ok") && data.get("ok").getAsBoolean()) {
                        removeMessageById(message.getMessageId());
                        Toast.makeText(ChatActivity.this,
                                forEveryone ? "Message deleted for everyone" : "Message deleted for you",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                Toast.makeText(ChatActivity.this, "Failed to delete message", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onFailure(Call<JsonObject> call, Throwable t) {
                Log.e(TAG, "deleteMessage network failure", t);
                Toast.makeText(ChatActivity.this, getString(R.string.network_error), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void removeMessageById(String messageId) {
        if (messageId == null || messages == null || messages.isEmpty()) return;
        for (int i = 0; i < messages.size(); i++) {
            if (messageId.equals(messages.get(i).getMessageId())) {
                messages.remove(i);
                chatAdapter.notifyItemRemoved(i);
                break;
            }
        }
    }

    private void navigateToProfileDirectly() {
        Intent intent = new Intent(ChatActivity.this, ProfileActivity.class);
        intent.putExtra("userId", receiverId);
        startActivity(intent);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (receiverId != null && receiverId.equals(CamverzFirebaseMessagingService.activeChatUserId)) {
            CamverzFirebaseMessagingService.activeChatUserId = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (receiverId != null && receiverId.equals(CamverzFirebaseMessagingService.activeChatUserId)) {
            CamverzFirebaseMessagingService.activeChatUserId = null;
        }
        if (profileUpdateListener != null) {
            ProfileUpdateManager.getInstance(this).unregisterListener(profileUpdateListener);
        }
        socket.off("new_message");
        socket.off("message_deleted");
        socket.off("user_typing");
    }

}
