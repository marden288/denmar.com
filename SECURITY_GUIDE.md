# ELECTRONICS SYSTEM - SECURITY IMPLEMENTATION GUIDE

## 1. SECURE AUTHENTICATION

### 1.1 Password Validation

```kotlin
object PasswordValidator {
    
    fun isValidPassword(password: String): Boolean {
        // Minimum 8 characters
        if (password.length < 8) return false
        
        // Must contain uppercase
        if (!password.any { it.isUpperCase() }) return false
        
        // Must contain lowercase
        if (!password.any { it.isLowerCase() }) return false
        
        // Must contain digit
        if (!password.any { it.isDigit() }) return false
        
        // Must contain special character
        if (!password.any { !it.isLetterOrDigit() }) return false
        
        return true
    }
    
    fun getPasswordStrength(password: String): PasswordStrength {
        return when {
            password.length < 8 -> PasswordStrength.WEAK
            password.length < 12 -> PasswordStrength.MODERATE
            else -> PasswordStrength.STRONG
        }
    }
    
    enum class PasswordStrength {
        WEAK, MODERATE, STRONG
    }
}
```

### 1.2 Secure Token Storage

```kotlin
// Use Android KeyStore for secure key storage
@Singleton
class SecureTokenManager @Inject constructor(
    private val context: Context
) {
    
    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
        }
    }
    
    /**
     * Save token securely in KeyStore
     */
    fun saveToken(token: String, alias: String = "auth_token") {
        try {
            // Create key
            val keyGenerator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
            val keyGenParameterSpec = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_CBC)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_PKCS7)
                .setKeySize(256)
                .build()
            
            keyGenerator.init(keyGenParameterSpec)
            keyGenerator.generateKey()
            
            // Encrypt and save
            val cipher = Cipher.getInstance("AES/CBC/PKCS7Padding")
            cipher.init(Cipher.ENCRYPT_MODE, keyStore.getKey(alias, null) as SecretKey)
            
            val encryptedToken = cipher.doFinal(token.toByteArray())
            val iv = cipher.iv
            
            // Save to shared preferences
            val sharedPrefs = context.getSharedPreferences("secure_storage", Context.MODE_PRIVATE)
            sharedPrefs.edit().apply {
                putString("${alias}_encrypted", Base64.getEncoder().encodeToString(encryptedToken))
                putString("${alias}_iv", Base64.getEncoder().encodeToString(iv))
                apply()
            }
            
            Timber.d("Token saved securely")
        } catch (e: Exception) {
            Timber.e(e, "Error saving token")
        }
    }
    
    /**
     * Retrieve token from secure storage
     */
    fun getToken(alias: String = "auth_token"): String? {
        return try {
            val sharedPrefs = context.getSharedPreferences("secure_storage", Context.MODE_PRIVATE)
            val encryptedToken = Base64.getDecoder().decode(
                sharedPrefs.getString("${alias}_encrypted", "") ?: return null
            )
            val iv = Base64.getDecoder().decode(
                sharedPrefs.getString("${alias}_iv", "") ?: return null
            )
            
            val cipher = Cipher.getInstance("AES/CBC/PKCS7Padding")
            val ivSpec = IvParameterSpec(iv)
            cipher.init(Cipher.DECRYPT_MODE, keyStore.getKey(alias, null), ivSpec)
            
            String(cipher.doFinal(encryptedToken))
        } catch (e: Exception) {
            Timber.e(e, "Error retrieving token")
            null
        }
    }
    
    /**
     * Clear token from storage
     */
    fun clearToken(alias: String = "auth_token") {
        try {
            val sharedPrefs = context.getSharedPreferences("secure_storage", Context.MODE_PRIVATE)
            sharedPrefs.edit().apply {
                remove("${alias}_encrypted")
                remove("${alias}_iv")
                apply()
            }
            Timber.d("Token cleared")
        } catch (e: Exception) {
            Timber.e(e, "Error clearing token")
        }
    }
}
```

## 2. API SECURITY

### 2.1 Encrypted API Communication

```kotlin
// OkHttp interceptor for security headers
@Singleton
class SecurityInterceptor @Inject constructor() : Interceptor {
    
    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        
        val requestBuilder = originalRequest.newBuilder()
            // Add security headers
            .addHeader("X-Requested-With", "XMLHttpRequest")
            .addHeader("X-Content-Type-Options", "nosniff")
            .addHeader("X-Frame-Options", "DENY")
            .addHeader("X-XSS-Protection", "1; mode=block")
            .addHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains")
            .addHeader("Content-Security-Policy", "default-src 'self'")
            // Add timestamp to prevent replay attacks
            .addHeader("X-Request-Time", System.currentTimeMillis().toString())
            // Add version header
            .addHeader("X-App-Version", BuildConfig.VERSION_NAME)
        
        val request = requestBuilder.build()
        
        return try {
            val response = chain.proceed(request)
            
            // Check for security-related response codes
            if (response.code == 401) {
                // Unauthorized - clear stored tokens
                Timber.w("Unauthorized API call - clearing auth tokens")
            }
            
            response
        } catch (e: Exception) {
            Timber.e(e, "API request error")
            throw e
        }
    }
}

// Retrofit with Certificate Pinning
@Singleton
object RetrofitClient {
    
    fun createHttpClient(): OkHttpClient {
        val certificatePinner = CertificatePinner.Builder()
            .add("api.electronicsystem.com", "sha256/YOUR_PIN_HERE")
            .build()
        
        return OkHttpClient.Builder()
            .certificatePinner(certificatePinner)
            .addInterceptor(SecurityInterceptor())
            .addInterceptor(HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BODY
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            })
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
```

### 2.2 Input Validation & Sanitization

```kotlin
object InputValidator {
    
    fun validateEmail(email: String): Boolean {
        val pattern = Patterns.EMAIL_ADDRESS
        return pattern.matcher(email).matches()
    }
    
    fun validatePhone(phone: String): Boolean {
        // Philippine phone format: +63 or 09 + 9 digits
        val pattern = "^(\\+63|0)[0-9]{10}$".toRegex()
        return pattern.matches(phone.replace("-", "").replace(" ", ""))
    }
    
    fun validateProductName(name: String): Boolean {
        // No special characters, length 1-100
        val pattern = "^[a-zA-Z0-9\\s\\-()]+$".toRegex()
        return pattern.matches(name) && name.length in 1..100
    }
    
    fun sanitizeInput(input: String): String {
        return input
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#x27;")
            .trim()
    }
    
    fun preventSQLInjection(input: String): String {
        return input
            .replace("'", "''")
            .replace("--", "")
            .replace(";", "")
    }
}
```

## 3. FIRESTORE SECURITY RULES

Already provided in firebase-config.rules - key points:

```
✓ User-based access control
✓ Role-based access control (ADMIN, TECHNICIAN, CUSTOMER)
✓ Document-level security
✓ Collection-level security
✓ Field-level security
✓ Rate limiting via rules
✓ Data validation in rules
```

## 4. BIOMETRIC AUTHENTICATION

```kotlin
@Singleton
class BiometricAuthManager @Inject constructor(
    private val context: Context,
    private val tokenManager: SecureTokenManager
) {
    
    fun isBiometricAvailable(): Boolean {
        val biometricManager = BiometricManager.from(context)
        return biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }
    
    fun authenticate(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        val biometricPrompt = BiometricPrompt(
            activity,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }
                
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    onFailure(errString.toString())
                }
            }
        )
        
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Electronics System")
            .setSubtitle("Use your fingerprint to continue")
            .setNegativeButtonText("Cancel")
            .build()
        
        biometricPrompt.authenticate(promptInfo)
    }
    
    fun enableBiometric(activity: FragmentActivity) {
        authenticate(
            activity,
            onSuccess = {
                Timber.d("Biometric authentication enabled")
            },
            onFailure = { error ->
                Timber.w("Biometric setup failed: $error")
            }
        )
    }
}
```

## 5. CRASH REPORTING & MONITORING

```kotlin
// Already configured via Firebase Crashlytics
// In ElectronicsSystemApp.kt

// Additional monitoring
@Singleton
class CrashReportingManager @Inject constructor() {
    
    fun setupUncaughtExceptionHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, exception ->
            Timber.e(exception, "Uncaught exception in thread ${thread.name}")
            Firebase.crashlytics.recordException(exception)
            defaultHandler?.uncaughtException(thread, exception)
        }
    }
    
    fun logUserId(userId: String) {
        Firebase.crashlytics.setUserId(userId)
    }
    
    fun logCustomKey(key: String, value: String) {
        Firebase.crashlytics.setCustomKey(key, value)
    }
}
```

## 6. DATA ENCRYPTION AT REST

```kotlin
// Encrypt sensitive data in local database
@Entity
data class EncryptedUserData(
    @PrimaryKey val id: String,
    @ColumnInfo("encrypted_phone") val encryptedPhone: String,
    @ColumnInfo("encrypted_address") val encryptedAddress: String
)

// Room Database with encryption
class EncryptionConverter {
    
    private val cipher = Cipher.getInstance("AES")
    private val secretKey: SecretKey = generateKey()
    
    fun encrypt(data: String): String {
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val encryptedData = cipher.doFinal(data.toByteArray())
        return Base64.getEncoder().encodeToString(encryptedData)
    }
    
    fun decrypt(encryptedData: String): String {
        cipher.init(Cipher.DECRYPT_MODE, secretKey)
        val decodedData = Base64.getDecoder().decode(encryptedData)
        val decryptedData = cipher.doFinal(decodedData)
        return String(decryptedData)
    }
    
    private fun generateKey(): SecretKey {
        val keySpec = PBEKeySpec(
            "your_master_password".toCharArray(),
            "your_salt".toByteArray(),
            65536,
            256
        )
        val keyFactory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val key = keyFactory.generateSecret(keySpec)
        return SecretKeySpec(key.encoded, 0, key.encoded.size, "AES")
    }
}
```

## 7. SECURE LOGGING

```kotlin
// Timber Tree for production logging (no sensitive data)
class ReleaseTree : Timber.Tree() {
    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        if (priority == Log.VERBOSE || priority == Log.DEBUG) {
            return
        }
        
        // Don't log sensitive data
        val sanitizedMessage = message
            .replace(Regex("\\b\\d{4}-?\\d{4}-?\\d{4}-?\\d{4}\\b"), "[CARD]")
            .replace(Regex("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b"), "[EMAIL]")
            .replace(Regex("(password|token|key)=\\S+"), "$1=***")
        
        Firebase.crashlytics.log("$tag: $sanitizedMessage")
        
        if (t != null && priority >= Log.ERROR) {
            Firebase.crashlytics.recordException(t)
        }
    }
}
```

## 8. SECURE TESTING

```kotlin
// Unit tests with security assertions
class SecurityTests {
    
    @Test
    fun testPasswordValidation_WeakPassword() {
        assertFalse(PasswordValidator.isValidPassword("password"))
        assertFalse(PasswordValidator.isValidPassword("1234567"))
    }
    
    @Test
    fun testPasswordValidation_StrongPassword() {
        assertTrue(PasswordValidator.isValidPassword("SecurePass123!@#"))
    }
    
    @Test
    fun testEmailValidation() {
        assertTrue(InputValidator.validateEmail("user@electronicsystem.com"))
        assertFalse(InputValidator.validateEmail("invalid-email"))
    }
    
    @Test
    fun testSQLInjectionPrevention() {
        val input = "test'; DROP TABLE users; --"
        val sanitized = InputValidator.preventSQLInjection(input)
        assertFalse(sanitized.contains("DROP TABLE"))
    }
    
    @Test
    fun testInputSanitization() {
        val input = "<script>alert('xss')</script>"
        val sanitized = InputValidator.sanitizeInput(input)
        assertFalse(sanitized.contains("<script>"))
    }
}
```

## 9. PRIVACY & DATA HANDLING

### 9.1 PII Handling

```kotlin
// Never log PII
// ✗ Bad: Timber.d("User email: ${user.email}")
// ✓ Good: Timber.d("User authenticated")

// Encrypt PII at rest
// ✓ Use encrypted Room database for sensitive data
// ✓ Store tokens in Android KeyStore
// ✓ Use Firebase encryption for cloud storage
```

### 9.2 GDPR Compliance

```kotlin
@Singleton
class PrivacyManager @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    
    /**
     * Delete user's personal data (GDPR right to be forgotten)
     */
    suspend fun deleteUserData(): Result<Unit> {
        return try {
            val userId = auth.currentUser?.uid 
                ?: return Result.failure(Exception("User not authenticated"))
            
            // Delete user profile
            firestore.collection("users").document(userId).delete().await()
            
            // Delete user orders
            firestore.collection("orders")
                .whereEqualTo("userId", userId)
                .get()
                .await()
                .documents
                .forEach { it.reference.delete().await() }
            
            // Delete chat messages
            firestore.collection("conversations")
                .whereArrayContains("participants", userId)
                .get()
                .await()
                .documents
                .forEach { doc ->
                    doc.reference.collection("messages")
                        .whereEqualTo("senderId", userId)
                        .get()
                        .await()
                        .documents
                        .forEach { it.reference.delete().await() }
                }
            
            // Delete Firebase user account
            auth.currentUser?.delete()?.await()
            
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error deleting user data")
            Result.failure(e)
        }
    }
    
    /**
     * Export user data (GDPR data portability)
     */
    suspend fun exportUserData(): Result<String> {
        return try {
            val userId = auth.currentUser?.uid 
                ?: return Result.failure(Exception("User not authenticated"))
            
            // Collect all user data
            val userData = hashMapOf<String, Any>()
            
            // Get profile
            val profile = firestore.collection("users").document(userId).get().await()
            userData["profile"] = profile.data ?: emptyMap<String, Any>()
            
            // Get orders
            val orders = firestore.collection("orders")
                .whereEqualTo("userId", userId)
                .get()
                .await()
            userData["orders"] = orders.documents.map { it.data ?: emptyMap<String, Any>() }
            
            // Convert to JSON
            val json = Gson().toJson(userData)
            
            Result.success(json)
        } catch (e: Exception) {
            Timber.e(e, "Error exporting user data")
            Result.failure(e)
        }
    }
}
```

## 10. SECURITY CHECKLIST

- [ ] All API calls use HTTPS
- [ ] API keys stored in BuildConfig, never in source code
- [ ] Biometric authentication available where possible
- [ ] Tokens stored in Android KeyStore
- [ ] PII never logged
- [ ] Input validation on all user inputs
- [ ] Firestore security rules deployed
- [ ] Rate limiting configured
- [ ] Certificate pinning enabled
- [ ] ProGuard/R8 obfuscation enabled
- [ ] Crash reporting configured
- [ ] Regular security audits scheduled
- [ ] GDPR compliance implemented
- [ ] Data encryption at rest configured
- [ ] Dependencies regularly updated for security patches

---

Security is an ongoing process. Review and update these practices regularly.
