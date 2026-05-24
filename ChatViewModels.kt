package com.electronicsystem.app.ui.chat

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.electronicsystem.app.data.models.ChatConversation
import com.electronicsystem.app.data.models.ChatMessage
import com.electronicsystem.app.data.models.ConversationType
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import timber.log.Timber
import javax.inject.Inject

/**
 * Chat UI State
 */
sealed class ChatState {
    object Loading : ChatState()
    data class Success(val messages: List<ChatMessage> = emptyList()) : ChatState()
    data class Error(val message: String) : ChatState()
}

/**
 * Chat Repository
 */
@Singleton
class ChatRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {

    /**
     * Get user's conversations
     */
    fun getUserConversations(): Flow<Result<List<ChatConversation>>> = callbackFlow {
        val userId = auth.currentUser?.uid
            ?: return@callbackFlow trySend(Result.failure(Exception("User not authenticated")))

        val listener = firestore.collection("conversations")
            .whereArrayContains("participants", userId)
            .orderBy("lastMessageTime", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                try {
                    val conversations = snapshot?.toObjects(ChatConversation::class.java) ?: emptyList()
                    trySend(Result.success(conversations))
                } catch (e: Exception) {
                    trySend(Result.failure(e))
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Get conversation messages
     */
    fun getConversationMessages(conversationId: String): Flow<Result<List<ChatMessage>>> = callbackFlow {
        val listener = firestore.collection("conversations")
            .document(conversationId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                try {
                    val messages = snapshot?.toObjects(ChatMessage::class.java) ?: emptyList()
                    trySend(Result.success(messages))
                } catch (e: Exception) {
                    trySend(Result.failure(e))
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Send message
     */
    suspend fun sendMessage(
        conversationId: String,
        message: ChatMessage
    ): Result<String> {
        return try {
            val userId = auth.currentUser?.uid ?: return Result.failure(Exception("User not authenticated"))
            
            val messageWithUser = message.copy(
                senderId = userId,
                conversationId = conversationId
            )

            val docRef = firestore.collection("conversations")
                .document(conversationId)
                .collection("messages")
                .add(messageWithUser)
                .await()

            // Update conversation's last message
            firestore.collection("conversations")
                .document(conversationId)
                .update(
                    "lastMessage", message.message,
                    "lastMessageTime", com.google.firebase.firestore.FieldValue.serverTimestamp()
                )
                .await()

            Result.success(docRef.id)
        } catch (e: Exception) {
            Timber.e(e, "Error sending message")
            Result.failure(e)
        }
    }

    /**
     * Create new conversation
     */
    suspend fun createConversation(
        type: ConversationType,
        participants: List<String>
    ): Result<String> {
        return try {
            val conversation = ChatConversation(
                participants = participants,
                type = type
            )

            val docRef = firestore.collection("conversations")
                .add(conversation)
                .await()

            Result.success(docRef.id)
        } catch (e: Exception) {
            Timber.e(e, "Error creating conversation")
            Result.failure(e)
        }
    }

    /**
     * Mark messages as read
     */
    suspend fun markAsRead(conversationId: String): Result<Unit> {
        return try {
            val userId = auth.currentUser?.uid ?: return Result.failure(Exception("User not authenticated"))
            
            firestore.collection("conversations")
                .document(conversationId)
                .collection("messages")
                .whereEqualTo("senderId", userId)
                .get()
                .await()
                .documents.forEach { doc ->
                    doc.reference.update("isRead", true).await()
                }

            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error marking as read")
            Result.failure(e)
        }
    }
}

/**
 * Chat ViewModel
 * Manages real-time messaging
 */
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    private val firebaseAuth: FirebaseAuth,
    private val firebaseStorage: FirebaseStorage
) : ViewModel() {

    private val _chatState = MutableLiveData<ChatState>(ChatState.Loading)
    val chatState: LiveData<ChatState> = _chatState

    private val _messageText = MutableLiveData<String>("")
    val messageText: LiveData<String> = _messageText

    private val _isTyping = MutableLiveData<Boolean>(false)
    val isTyping: LiveData<Boolean> = _isTyping

    private var currentConversationId: String? = null

    /**
     * Load conversation messages
     */
    fun loadMessages(conversationId: String) {
        currentConversationId = conversationId
        _chatState.value = ChatState.Loading

        viewModelScope.launch {
            chatRepository.getConversationMessages(conversationId)
                .catch { exception ->
                    Timber.e(exception, "Error loading messages")
                    _chatState.value = ChatState.Error(
                        exception.message ?: "Failed to load messages"
                    )
                }
                .collect { result ->
                    result
                        .onSuccess { messages ->
                            _chatState.value = ChatState.Success(messages = messages)
                            // Mark as read
                            chatRepository.markAsRead(conversationId)
                        }
                        .onFailure { exception ->
                            _chatState.value = ChatState.Error(
                                exception.message ?: "Failed to load messages"
                            )
                        }
                }
        }
    }

    /**
     * Send text message
     */
    fun sendMessage() {
        val message = _messageText.value?.trim() ?: return
        if (message.isEmpty() || currentConversationId == null) return

        viewModelScope.launch {
            val chatMessage = ChatMessage(
                message = message,
                senderName = firebaseAuth.currentUser?.displayName ?: "User",
                senderAvatar = firebaseAuth.currentUser?.photoUrl?.toString() ?: ""
            )

            currentConversationId?.let {
                chatRepository.sendMessage(it, chatMessage)
                    .onSuccess {
                        _messageText.value = ""
                    }
                    .onFailure { exception ->
                        Timber.e(exception, "Failed to send message")
                    }
            }
        }
    }

    /**
     * Send image message
     */
    fun sendImageMessage(imageUri: android.net.Uri) {
        if (currentConversationId == null) return

        _isTyping.value = true

        viewModelScope.launch {
            try {
                // Upload image to Firebase Storage
                val fileName = "chat_images/${System.currentTimeMillis()}.jpg"
                val uploadTask = firebaseStorage.reference
                    .child(fileName)
                    .putFile(imageUri)
                    .await()

                val downloadUrl = uploadTask.storage.downloadUrl.await().toString()

                // Create message with image
                val chatMessage = ChatMessage(
                    message = "[Image]",
                    attachmentUrl = downloadUrl,
                    senderName = firebaseAuth.currentUser?.displayName ?: "User",
                    senderAvatar = firebaseAuth.currentUser?.photoUrl?.toString() ?: ""
                )

                currentConversationId?.let {
                    chatRepository.sendMessage(it, chatMessage)
                        .onFailure { exception ->
                            Timber.e(exception, "Failed to send image")
                        }
                }
            } catch (e: Exception) {
                Timber.e(e, "Error uploading image")
            } finally {
                _isTyping.value = false
            }
        }
    }

    fun setMessageText(text: String) {
        _messageText.value = text
    }

    /**
     * Simulate typing indicator
     */
    fun startTyping() {
        _isTyping.value = true
    }

    fun stopTyping() {
        _isTyping.value = false
    }
}

/**
 * Support Bot ViewModel
 * Handles auto-reply and common questions
 */
@HiltViewModel
class SupportBotViewModel @Inject constructor() : ViewModel() {

    private val _botResponses = MutableLiveData<List<String>>(emptyList())
    val botResponses: LiveData<List<String>> = _botResponses

    /**
     * Get bot response for user query
     */
    fun getBotResponse(userMessage: String): String {
        return when {
            userMessage.contains("order", ignoreCase = true) -> {
                "You can track your order in the 'My Orders' section of your profile. You'll see the current status and estimated delivery date."
            }
            userMessage.contains("repair", ignoreCase = true) -> {
                "To book a repair service, go to the 'Repair Service' tab and fill out the form. Our technicians will contact you soon."
            }
            userMessage.contains("payment", ignoreCase = true) -> {
                "We accept GCash, Maya, Credit/Debit Cards, and Cash on Delivery. Choose your preferred payment method at checkout."
            }
            userMessage.contains("delivery", ignoreCase = true) -> {
                "Standard delivery takes 3-5 business days. You can track your order status in real-time."
            }
            userMessage.contains("return", ignoreCase = true) -> {
                "We offer 30-day returns for items in original condition. Contact our support team to initiate a return."
            }
            userMessage.contains("warranty", ignoreCase = true) -> {
                "Most electronics come with manufacturer warranty. Check your product details for warranty information."
            }
            else -> {
                "Thank you for your message! Our support team will respond shortly. For urgent issues, please call our hotline."
            }
        }
    }
}

/**
 * Conversations List ViewModel
 */
@HiltViewModel
class ConversationsViewModel @Inject constructor(
    private val chatRepository: ChatRepository
) : ViewModel() {

    private val _conversations = MutableLiveData<List<ChatConversation>>(emptyList())
    val conversations: LiveData<List<ChatConversation>> = _conversations

    private val _isLoading = MutableLiveData<Boolean>(true)
    val isLoading: LiveData<Boolean> = _isLoading

    init {
        loadConversations()
    }

    /**
     * Load user's conversations
     */
    fun loadConversations() {
        _isLoading.value = true

        viewModelScope.launch {
            chatRepository.getUserConversations()
                .catch { exception ->
                    Timber.e(exception, "Error loading conversations")
                    _isLoading.value = false
                }
                .collect { result ->
                    result
                        .onSuccess { conversations ->
                            _conversations.value = conversations
                        }
                        .onFailure { exception ->
                            Timber.e(exception, "Failed to load conversations")
                        }
                    _isLoading.value = false
                }
        }
    }

    /**
     * Create new support conversation
     */
    fun createSupportConversation() {
        val currentUserId = FirebaseAuth.getInstance().currentUser?.uid ?: return

        viewModelScope.launch {
            // Admin/support user ID - should be from config
            val supportTeamId = "admin_user_id"
            
            chatRepository.createConversation(
                type = ConversationType.CUSTOMER_SUPPORT,
                participants = listOf(currentUserId, supportTeamId)
            )
                .onSuccess { conversationId ->
                    Timber.d("Created support conversation: $conversationId")
                    loadConversations()
                }
                .onFailure { exception ->
                    Timber.e(exception, "Failed to create conversation")
                }
        }
    }
}
