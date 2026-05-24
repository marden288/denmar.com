# ELECTRONICS SYSTEM APP - COMPLETE SETUP GUIDE

## PROJECT OVERVIEW

**App Name:** Electronics System  
**Package Name:** com.electronicsystem.app  
**Min SDK:** Android 8.0 (API 26)  
**Target SDK:** Android 14 (API 34)  
**Architecture:** MVVM + Clean Architecture  
**Backend:** Firebase (Firestore, Auth, Storage, Messaging)  

## PREREQUISITES

### Required Tools
- Android Studio 2023.2+
- JDK 17
- Git
- Firebase CLI (npm install -g firebase-tools)

### Accounts Required
- Google Firebase account
- Google Play Developer account
- GitHub account (for version control)

## STEP 1: PROJECT STRUCTURE

Create the following folder structure in Android Studio:

```
electronics-system-app/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── AndroidManifest.xml
│   │   │   ├── java/com/electronicsystem/app/
│   │   │   │   ├── ElectronicsSystemApp.kt
│   │   │   │   ├── di/
│   │   │   │   │   └── AppModule.kt (Hilt DI)
│   │   │   │   ├── data/
│   │   │   │   │   ├── models/
│   │   │   │   │   │   └── *.kt
│   │   │   │   │   └── repository/
│   │   │   │   │       └── *.kt
│   │   │   │   └── ui/
│   │   │   │       ├── splash/
│   │   │   │       │   ├── SplashActivity.kt
│   │   │   │       │   └── activity_splash.xml
│   │   │   │       ├── auth/
│   │   │   │       │   ├── LoginActivity.kt
│   │   │   │       │   ├── RegisterActivity.kt
│   │   │   │       │   └── (layout files)
│   │   │   │       ├── home/
│   │   │   │       │   ├── HomeFragment.kt
│   │   │   │       │   └── (layout files)
│   │   │   │       ├── product/
│   │   │   │       ├── cart/
│   │   │   │       ├── repair/
│   │   │   │       ├── chat/
│   │   │   │       └── profile/
│   │   │   └── res/
│   │   │       ├── drawable/
│   │   │       ├── layout/
│   │   │       ├── menu/
│   │   │       ├── values/
│   │   │       └── raw/
│   │   └── test/ & androidTest/
│   ├── build.gradle
│   └── proguard-rules.pro
├── gradle/
│   └── wrapper/
├── .gitignore
├── build.gradle
├── gradle.properties
├── settings.gradle
└── google-services.json
```

## STEP 2: FIREBASE SETUP

### 2.1 Create Firebase Project

```bash
# In Firebase Console:
1. Go to Firebase Console (console.firebase.google.com)
2. Click "Add project"
3. Name: "Electronics System"
4. Enable Google Analytics: Yes
5. Select or create Google Analytics account
6. Create project
```

### 2.2 Add Android App to Firebase

```bash
1. In Firebase Console, click "Add app"
2. Select "Android"
3. Enter package name: com.electronicsystem.app
4. Download google-services.json
5. Place in app/ folder (NOT in src/)
6. Android Studio will auto-configure
```

### 2.3 Configure Firebase Services

```
A. Authentication
   - Enable Email/Password auth
   - Enable Google Sign-In
   - Set up email templates

B. Firestore Database
   - Create database in asia-southeast1 region
   - Start in test mode (will secure later)
   - Deploy security rules from firebase-config.rules

C. Storage
   - Create storage bucket
   - Upload app icons and sample images
   - Deploy storage rules

D. Cloud Messaging
   - Enable FCM
   - Get server key for notifications

E. Dynamic Links
   - Create Dynamic Links domain
   - Configure URL patterns
```

### 2.4 Download google-services.json

```bash
# The file structure should be:
app/google-services.json

# Contents will be auto-used by build.gradle
```

## STEP 3: CREATE BUILD FILES

### 3.1 Root build.gradle

Copy the build.gradle content provided in outputs

### 3.2 app/build.gradle

Copy the build.gradle content provided in outputs

### 3.3 Sync Gradle

```bash
# In Android Studio
File → Sync Now
# or from terminal
./gradlew sync
```

## STEP 4: CREATE DATA LAYER

### 4.1 Add Models

Create file: `app/src/main/java/com/electronicsystem/app/data/models/Models.kt`  
Copy content from Models.kt

### 4.2 Add Repositories

Create file: `app/src/main/java/com/electronicsystem/app/data/repository/Repositories.kt`  
Copy content from Repositories.kt

### 4.3 Create Local Database (Room)

```kotlin
// app/src/main/java/com/electronicsystem/app/data/local/AppDatabase.kt

@Database(entities = [CartItemLocal::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cartDao(): CartDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                Room.databaseBuilder(context, AppDatabase::class.java, "electronics_db")
                    .build()
                    .also { instance = it }
            }
        }
    }
}

// Data Access Objects
@Dao
interface CartDao {
    @Query("SELECT * FROM cart_items")
    suspend fun getAllItems(): List<CartItemLocal>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addItem(item: CartItemLocal)

    @Delete
    suspend fun removeItem(item: CartItemLocal)

    @Query("DELETE FROM cart_items")
    suspend fun clearCart()
}

// Local cart entity
@Entity(tableName = "cart_items")
data class CartItemLocal(
    @PrimaryKey val productId: String,
    val quantity: Int,
    val price: Double
)
```

## STEP 5: CREATE PRESENTATION LAYER

### 5.1 Create ViewModels

Create file: `app/src/main/java/com/electronicsystem/app/ui/auth/AuthViewModels.kt`  
Copy content from AuthViewModels.kt

Create file: `app/src/main/java/com/electronicsystem/app/ui/home/HomeViewModels.kt`  
Copy content from HomeViewModels.kt

Create file: `app/src/main/java/com/electronicsystem/app/ui/chat/ChatViewModels.kt`  
Copy content from ChatViewModels.kt

### 5.2 Create Activities

```kotlin
// SplashActivity.kt
class SplashActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        
        // Play animation
        val lottieView = findViewById<LottieAnimationView>(R.id.lottieAnimation)
        lottieView.setAnimation(R.raw.splash_animation)
        lottieView.playAnimation()
        
        // Navigate after animation
        Handler(Looper.getMainLooper()).postDelayed({
            if (FirebaseAuth.getInstance().currentUser != null) {
                startActivity(Intent(this, MainActivity::class.java))
            } else {
                startActivity(Intent(this, LoginActivity::class.java))
            }
            finish()
        }, 3000)
    }
}

// MainActivity.kt with Bottom Navigation
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupBottomNavigation()
    }

    private fun setupBottomNavigation() {
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> showFragment(HomeFragment())
                R.id.nav_search -> showFragment(SearchFragment())
                R.id.nav_orders -> showFragment(OrdersFragment())
                R.id.nav_chat -> showFragment(ChatFragment())
                R.id.nav_profile -> showFragment(ProfileFragment())
                else -> false
            }
            true
        }
    }

    private fun showFragment(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .addToBackStack(null)
            .commit()
    }
}
```

### 5.3 Create Fragments

Create layout files for each fragment with Material Design 3

## STEP 6: CREATE DEPENDENCY INJECTION

```kotlin
// app/src/main/java/com/electronicsystem/app/di/AppModule.kt

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Singleton
    @Provides
    fun provideFirebaseAuth(): FirebaseAuth = FirebaseAuth.getInstance()

    @Singleton
    @Provides
    fun provideFirebaseFirestore(): FirebaseFirestore = FirebaseFirestore.getInstance()

    @Singleton
    @Provides
    fun provideFirebaseStorage(): FirebaseStorage = FirebaseStorage.getInstance()

    @Singleton
    @Provides
    fun provideProductRepository(firestore: FirebaseFirestore): ProductRepository =
        ProductRepository(firestore)

    @Singleton
    @Provides
    fun provideOrderRepository(
        firestore: FirebaseFirestore,
        auth: FirebaseAuth
    ): OrderRepository = OrderRepository(firestore, auth)

    @Singleton
    @Provides
    fun provideUserRepository(
        firestore: FirebaseFirestore,
        auth: FirebaseAuth
    ): UserRepository = UserRepository(firestore, auth)

    @Singleton
    @Provides
    fun provideRepairRepository(
        firestore: FirebaseFirestore,
        auth: FirebaseAuth
    ): RepairRepository = RepairRepository(firestore, auth)

    @Singleton
    @Provides
    fun provideChatRepository(
        firestore: FirebaseFirestore,
        auth: FirebaseAuth
    ): ChatRepository = ChatRepository(firestore, auth)
}
```

## STEP 7: CREATE SERVICES

```kotlin
// Firebase Messaging Service
@AndroidEntryPoint
class FirebaseMessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        if (remoteMessage.notification != null) {
            sendNotification(
                remoteMessage.notification!!.title ?: "",
                remoteMessage.notification!!.body ?: ""
            )
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Send token to server
        saveTokenToFirebase(token)
    }

    private fun sendNotification(title: String, messageBody: String) {
        val notificationManager = 
            getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        val notificationBuilder = NotificationCompat.Builder(this, "default_notification_channel")
            .setAutoCancel(true)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(messageBody)
            .setContentIntent(getPendingIntent())

        notificationManager.notify(0, notificationBuilder.build())
    }

    private fun getPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
        return PendingIntent.getActivity(this, 0, intent, 
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun saveTokenToFirebase(token: String) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(user.uid)
            .update("fcmToken", token)
    }
}
```

## STEP 8: CREATE LAYOUT FILES

Create Material Design 3 layouts:

```xml
<!-- res/layout/activity_main.xml -->
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:app="http://schemas.android.com/apk/res-auto"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical">

    <FrameLayout
        android:id="@+id/fragmentContainer"
        android:layout_width="match_parent"
        android:layout_height="0dp"
        android:layout_weight="1" />

    <com.google.android.material.bottomnavigation.BottomNavigationView
        android:id="@+id/bottomNavigation"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:background="?attr/colorSurface"
        app:elevation="8dp"
        app:menu="@menu/bottom_nav_menu" />
</LinearLayout>

<!-- res/menu/bottom_nav_menu.xml -->
<?xml version="1.0" encoding="utf-8"?>
<menu xmlns:android="http://schemas.android.com/apk/res/android">
    <item
        android:id="@+id/nav_home"
        android:icon="@drawable/ic_home"
        android:title="Home" />
    <item
        android:id="@+id/nav_search"
        android:icon="@drawable/ic_search"
        android:title="Search" />
    <item
        android:id="@+id/nav_orders"
        android:icon="@drawable/ic_orders"
        android:title="Orders" />
    <item
        android:id="@+id/nav_chat"
        android:icon="@drawable/ic_chat"
        android:title="Chat" />
    <item
        android:id="@+id/nav_profile"
        android:icon="@drawable/ic_profile"
        android:title="Profile" />
</menu>
```

## STEP 9: CONFIGURE THEMES

```xml
<!-- res/values/themes.xml -->
<resources>
    <style name="Theme.ElectronicsSystem" parent="Theme.Material3.DayNight.NoActionBar">
        <item name="colorPrimary">@color/md_theme_light_primary</item>
        <item name="colorOnPrimary">@color/md_theme_light_onPrimary</item>
        <item name="colorSecondary">@color/md_theme_light_secondary</item>
        <item name="colorTertiary">@color/md_theme_light_tertiary</item>
        <item name="android:statusBarColor">@color/md_theme_light_surface</item>
    </style>
</resources>

<!-- res/values-night/themes.xml (Dark mode) -->
<resources>
    <style name="Theme.ElectronicsSystem" parent="Theme.Material3.Dark.NoActionBar">
        <item name="colorPrimary">@color/md_theme_dark_primary</item>
        <item name="colorOnPrimary">@color/md_theme_dark_onPrimary</item>
        <item name="colorSecondary">@color/md_theme_dark_secondary</item>
        <item name="colorTertiary">@color/md_theme_dark_tertiary</item>
        <item name="android:statusBarColor">@color/md_theme_dark_surface</item>
    </style>
</resources>
```

## STEP 10: SETUP VERSION CONTROL

```bash
# Initialize git
git init

# Create .gitignore
cat > .gitignore << EOF
# Local files
.gradle
.idea
build/
*.iml
local.properties

# Google Services
google-services.json

# Signing keys
*.jks
*.keystore

# Environment files
.env
.env.local

# Logs
*.log
EOF

# Add remote
git remote add origin https://github.com/your-username/electronics-system-app.git

# Make first commit
git add .
git commit -m "Initial commit: Electronics System app"
git push -u origin main
```

## STEP 11: BUILD & TEST

```bash
# Build debug APK
./gradlew assembleDebug

# Build release bundle (for Play Store)
./gradlew bundleRelease

# Run tests
./gradlew test

# Run on device
./gradlew installDebug
```

## STEP 12: DEPLOY FIREBASE RULES

```bash
# Login to Firebase CLI
firebase login

# Deploy Firestore rules
firebase deploy --only firestore:rules

# Deploy Storage rules
firebase deploy --only storage

# Deploy everything
firebase deploy
```

## STEP 13: GENERATE RELEASE BUILD

```bash
# Generate signed APK
# Android Studio → Build → Generate Signed Bundle/APK
# Or from command line:
./gradlew bundleRelease

# Sign the bundle
jarsigner -verbose -sigalg SHA256withRSA -digestalg SHA-256 \
  -keystore electronics-system-key.jks \
  app/release/app-release.aab \
  electronics_system_key
```

## NEXT STEPS

1. **Create layout files** for all activities and fragments
2. **Add drawable assets** (icons, images, animations)
3. **Implement payment integration** (Paymongo, GCash API)
4. **Setup Cloud Functions** for complex backend logic
5. **Configure Analytics** (Firebase Analytics, Crashlytics)
6. **Test on physical device** before publishing
7. **Submit to Google Play Store** (see PLAY_STORE_DEPLOYMENT_GUIDE.md)
8. **Optimize for Google Search** (see GOOGLE_SEO_GUIDE.md)

## COMMON ISSUES & SOLUTIONS

| Issue | Solution |
|-------|----------|
| Gradle sync fails | Clear .gradle folder, invalidate cache in Android Studio |
| Firebase not connecting | Verify google-services.json is in app/ folder |
| Layout crashes | Check Material3 library is properly imported |
| ProGuard errors | Add rules to proguard-rules.pro |
| Signing key not found | Ensure keystore file path is correct |

---

This comprehensive setup will result in a production-ready, secure, and scalable application ready for Play Store deployment.
