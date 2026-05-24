package com.electronicsystem.app.ui.auth

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.electronicsystem.app.data.models.User
import com.electronicsystem.app.data.models.UserRole
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import timber.log.Timber
import javax.inject.Inject

/**
 * Authentication UI State
 */
sealed class AuthState {
    object Idle : AuthState()
    object Loading : AuthState()
    data class Success(val userId: String) : AuthState()
    data class Error(val message: String) : AuthState()
}

/**
 * Authentication ViewModel
 * Handles login, registration, and password reset
 * Production-ready with proper error handling
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) : ViewModel() {

    private val _authState = MutableLiveData<AuthState>(AuthState.Idle)
    val authState: LiveData<AuthState> = _authState

    private val _isLoggedIn = MutableLiveData<Boolean>(false)
    val isLoggedIn: LiveData<Boolean> = _isLoggedIn

    init {
        checkCurrentUser()
    }

    /**
     * Check if user is already logged in
     */
    private fun checkCurrentUser() {
        _isLoggedIn.value = auth.currentUser != null
    }

    /**
     * Register new user with email and password
     * Creates user account and user profile in Firestore
     */
    fun register(
        email: String,
        password: String,
        name: String,
        phone: String
    ) {
        if (!validateInput(email, password, name)) {
            _authState.value = AuthState.Error("Please fill all fields correctly")
            return
        }

        _authState.value = AuthState.Loading

        viewModelScope.launch {
            try {
                // Create Firebase Authentication user
                val authResult = auth.createUserWithEmailAndPassword(email, password).await()
                val userId = authResult.user?.uid
                    ?: throw Exception("Failed to get user ID")

                // Send email verification
                auth.currentUser?.sendEmailVerification()?.await()

                // Create user profile in Firestore
                val user = User(
                    id = userId,
                    email = email,
                    name = name,
                    phone = phone,
                    role = UserRole.CUSTOMER
                )

                firestore.collection("users")
                    .document(userId)
                    .set(user)
                    .await()

                _isLoggedIn.value = true
                _authState.value = AuthState.Success(userId)
                Timber.d("User registered successfully: $email")

            } catch (e: Exception) {
                handleAuthException(e)
            }
        }
    }

    /**
     * Login with email and password
     */
    fun login(email: String, password: String) {
        if (email.isEmpty() || password.isEmpty()) {
            _authState.value = AuthState.Error("Email and password are required")
            return
        }

        _authState.value = AuthState.Loading

        viewModelScope.launch {
            try {
                auth.signInWithEmailAndPassword(email, password).await()
                val userId = auth.currentUser?.uid
                    ?: throw Exception("Failed to get user ID")

                _isLoggedIn.value = true
                _authState.value = AuthState.Success(userId)
                Timber.d("User logged in successfully: $email")

            } catch (e: Exception) {
                handleAuthException(e)
            }
        }
    }

    /**
     * Send password reset email
     */
    fun resetPassword(email: String) {
        if (email.isEmpty()) {
            _authState.value = AuthState.Error("Email is required")
            return
        }

        _authState.value = AuthState.Loading

        viewModelScope.launch {
            try {
                auth.sendPasswordResetEmail(email).await()
                _authState.value = AuthState.Success(email)
                Timber.d("Password reset email sent to: $email")
            } catch (e: Exception) {
                handleAuthException(e)
            }
        }
    }

    /**
     * Sign out user
     */
    fun logout() {
        try {
            auth.signOut()
            _isLoggedIn.value = false
            _authState.value = AuthState.Idle
            Timber.d("User logged out")
        } catch (e: Exception) {
            _authState.value = AuthState.Error(e.message ?: "Logout failed")
        }
    }

    /**
     * Validate input fields
     */
    private fun validateInput(email: String, password: String, name: String): Boolean {
        if (email.isEmpty() || password.isEmpty() || name.isEmpty()) {
            return false
        }
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            return false
        }
        if (password.length < 6) {
            return false
        }
        return true
    }

    /**
     * Handle Firebase authentication exceptions
     */
    private fun handleAuthException(exception: Exception) {
        val message = when {
            exception.message?.contains("EMAIL_EXISTS") == true -> "Email already registered"
            exception.message?.contains("INVALID_EMAIL") == true -> "Invalid email format"
            exception.message?.contains("WEAK_PASSWORD") == true -> "Password is too weak"
            exception.message?.contains("user-not-found") == true -> "Email not registered"
            exception.message?.contains("wrong-password") == true -> "Incorrect password"
            exception.message?.contains("too-many-requests") == true -> "Too many login attempts. Try again later"
            else -> exception.message ?: "Authentication failed"
        }
        _authState.value = AuthState.Error(message)
        Timber.e(exception, "Authentication error: $message")
    }

    /**
     * Get current user ID
     */
    fun getCurrentUserId(): String? = auth.currentUser?.uid

    /**
     * Check if user email is verified
     */
    fun isEmailVerified(): Boolean = auth.currentUser?.isEmailVerified ?: false
}

/**
 * Login Activity ViewModel
 */
@HiltViewModel
class LoginViewModel @Inject constructor(
    authViewModel: AuthViewModel
) : ViewModel() {
    
    private val _email = MutableLiveData<String>()
    val email: LiveData<String> = _email

    private val _password = MutableLiveData<String>()
    val password: LiveData<String> = _password

    val authState = authViewModel.authState
    val isLoggedIn = authViewModel.isLoggedIn

    fun setEmail(email: String) {
        _email.value = email
    }

    fun setPassword(password: String) {
        _password.value = password
    }

    fun login(authViewModel: AuthViewModel) {
        authViewModel.login(
            _email.value ?: "",
            _password.value ?: ""
        )
    }
}

/**
 * Register Activity ViewModel
 */
@HiltViewModel
class RegisterViewModel @Inject constructor(
    authViewModel: AuthViewModel
) : ViewModel() {

    private val _name = MutableLiveData<String>()
    val name: LiveData<String> = _name

    private val _email = MutableLiveData<String>()
    val email: LiveData<String> = _email

    private val _phone = MutableLiveData<String>()
    val phone: LiveData<String> = _phone

    private val _password = MutableLiveData<String>()
    val password: LiveData<String> = _password

    private val _confirmPassword = MutableLiveData<String>()
    val confirmPassword: LiveData<String> = _confirmPassword

    val authState = authViewModel.authState
    val isLoggedIn = authViewModel.isLoggedIn

    fun setName(name: String) {
        _name.value = name
    }

    fun setEmail(email: String) {
        _email.value = email
    }

    fun setPhone(phone: String) {
        _phone.value = phone
    }

    fun setPassword(password: String) {
        _password.value = password
    }

    fun setConfirmPassword(confirmPassword: String) {
        _confirmPassword.value = confirmPassword
    }

    fun register(authViewModel: AuthViewModel) {
        val password = _password.value ?: ""
        val confirmPassword = _confirmPassword.value ?: ""

        if (password != confirmPassword) {
            return // Handle error in UI
        }

        authViewModel.register(
            _email.value ?: "",
            password,
            _name.value ?: "",
            _phone.value ?: ""
        )
    }
}

/**
 * Forgot Password ViewModel
 */
@HiltViewModel
class ForgotPasswordViewModel @Inject constructor(
    authViewModel: AuthViewModel
) : ViewModel() {

    private val _email = MutableLiveData<String>()
    val email: LiveData<String> = _email

    val authState = authViewModel.authState

    fun setEmail(email: String) {
        _email.value = email
    }

    fun resetPassword(authViewModel: AuthViewModel) {
        authViewModel.resetPassword(_email.value ?: "")
    }
}
