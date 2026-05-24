package com.electronicsystem.app.data.repository

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.electronicsystem.app.data.models.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Product Repository - Handles all product-related Firestore operations
 * Real-time updates via Flow for reactive UI
 */
@Singleton
class ProductRepository @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    /**
     * Get all featured products as real-time Flow
     */
    fun getFeaturedProducts(): Flow<Result<List<Product>>> = callbackFlow {
        val listener = firestore.collection("products")
            .whereEqualTo("isFeatured", true)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(10)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                try {
                    val products = snapshot?.toObjects(Product::class.java) ?: emptyList()
                    trySend(Result.success(products))
                } catch (e: Exception) {
                    trySend(Result.failure(e))
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Search products by name and category
     */
    fun searchProducts(query: String, category: String = ""): Flow<Result<List<Product>>> = flow {
        try {
            var firebaseQuery: Query = firestore.collection("products")
            
            if (category.isNotEmpty()) {
                firebaseQuery = firebaseQuery.whereEqualTo("category", category)
            }
            
            firebaseQuery = firebaseQuery.orderBy("name")
            
            val snapshot = firebaseQuery.get().await()
            val products = snapshot.toObjects(Product::class.java)
                .filter { it.name.contains(query, ignoreCase = true) }
            
            emit(Result.success(products))
        } catch (e: Exception) {
            Timber.e(e, "Error searching products")
            emit(Result.failure(e))
        }
    }

    /**
     * Get products by category with pagination
     */
    fun getProductsByCategory(
        category: String,
        pageSize: Int = 20
    ): Flow<Result<List<Product>>> = callbackFlow {
        val listener = firestore.collection("products")
            .whereEqualTo("category", category)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(pageSize.toLong())
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                try {
                    val products = snapshot?.toObjects(Product::class.java) ?: emptyList()
                    trySend(Result.success(products))
                } catch (e: Exception) {
                    trySend(Result.failure(e))
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Get single product by ID
     */
    fun getProductById(productId: String): Flow<Result<Product>> = flow {
        try {
            val snapshot = firestore.collection("products")
                .document(productId)
                .get()
                .await()
            
            val product = snapshot.toObject(Product::class.java)
            if (product != null) {
                emit(Result.success(product))
            } else {
                emit(Result.failure(Exception("Product not found")))
            }
        } catch (e: Exception) {
            Timber.e(e, "Error fetching product")
            emit(Result.failure(e))
        }
    }

    /**
     * Get product reviews
     */
    fun getProductReviews(productId: String): Flow<Result<List<ProductReview>>> = callbackFlow {
        val listener = firestore.collection("products")
            .document(productId)
            .collection("reviews")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                try {
                    val reviews = snapshot?.toObjects(ProductReview::class.java) ?: emptyList()
                    trySend(Result.success(reviews))
                } catch (e: Exception) {
                    trySend(Result.failure(e))
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Add product review
     */
    suspend fun addProductReview(productId: String, review: ProductReview): Result<Unit> {
        return try {
            firestore.collection("products")
                .document(productId)
                .collection("reviews")
                .add(review)
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error adding review")
            Result.failure(e)
        }
    }
}

/**
 * Order Repository - Handles all order-related operations
 */
@Singleton
class OrderRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {

    /**
     * Create new order
     */
    suspend fun createOrder(order: Order): Result<String> {
        return try {
            val userId = auth.currentUser?.uid ?: return Result.failure(Exception("User not authenticated"))
            
            val orderWithUserId = order.copy(userId = userId)
            val documentRef = firestore.collection("orders").add(orderWithUserId).await()
            
            Result.success(documentRef.id)
        } catch (e: Exception) {
            Timber.e(e, "Error creating order")
            Result.failure(e)
        }
    }

    /**
     * Get user's orders in real-time
     */
    fun getUserOrders(): Flow<Result<List<Order>>> = callbackFlow {
        val userId = FirebaseAuth.getInstance().currentUser?.uid
            ?: return@callbackFlow trySend(Result.failure(Exception("User not authenticated")))

        val listener = firestore.collection("orders")
            .whereEqualTo("userId", userId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                try {
                    val orders = snapshot?.toObjects(Order::class.java) ?: emptyList()
                    trySend(Result.success(orders))
                } catch (e: Exception) {
                    trySend(Result.failure(e))
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Get order by ID
     */
    fun getOrderById(orderId: String): Flow<Result<Order>> = callbackFlow {
        val listener = firestore.collection("orders")
            .document(orderId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                try {
                    val order = snapshot?.toObject(Order::class.java)
                    if (order != null) {
                        trySend(Result.success(order))
                    } else {
                        trySend(Result.failure(Exception("Order not found")))
                    }
                } catch (e: Exception) {
                    trySend(Result.failure(e))
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Update order status (Admin only)
     */
    suspend fun updateOrderStatus(orderId: String, status: OrderStatus): Result<Unit> {
        return try {
            firestore.collection("orders")
                .document(orderId)
                .update("status", status)
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error updating order")
            Result.failure(e)
        }
    }
}

/**
 * Repair Repository - Handles repair service operations
 */
@Singleton
class RepairRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {

    /**
     * Create repair request
     */
    suspend fun createRepairRequest(request: RepairRequest): Result<String> {
        return try {
            val userId = auth.currentUser?.uid ?: return Result.failure(Exception("User not authenticated"))
            
            val requestWithUserId = request.copy(userId = userId)
            val documentRef = firestore.collection("repair_requests")
                .add(requestWithUserId)
                .await()
            
            Result.success(documentRef.id)
        } catch (e: Exception) {
            Timber.e(e, "Error creating repair request")
            Result.failure(e)
        }
    }

    /**
     * Get user's repair requests
     */
    fun getUserRepairRequests(): Flow<Result<List<RepairRequest>>> = callbackFlow {
        val userId = FirebaseAuth.getInstance().currentUser?.uid
            ?: return@callbackFlow trySend(Result.failure(Exception("User not authenticated")))

        val listener = firestore.collection("repair_requests")
            .whereEqualTo("userId", userId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                try {
                    val requests = snapshot?.toObjects(RepairRequest::class.java) ?: emptyList()
                    trySend(Result.success(requests))
                } catch (e: Exception) {
                    trySend(Result.failure(e))
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Get repair request by ID with real-time updates
     */
    fun getRepairRequestById(repairId: String): Flow<Result<RepairRequest>> = callbackFlow {
        val listener = firestore.collection("repair_requests")
            .document(repairId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                try {
                    val request = snapshot?.toObject(RepairRequest::class.java)
                    if (request != null) {
                        trySend(Result.success(request))
                    } else {
                        trySend(Result.failure(Exception("Repair request not found")))
                    }
                } catch (e: Exception) {
                    trySend(Result.failure(e))
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Update repair status
     */
    suspend fun updateRepairStatus(repairId: String, status: RepairStatus): Result<Unit> {
        return try {
            firestore.collection("repair_requests")
                .document(repairId)
                .update(
                    "status", status,
                    "updatedAt", com.google.firebase.firestore.FieldValue.serverTimestamp()
                )
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error updating repair status")
            Result.failure(e)
        }
    }
}

/**
 * User Repository - Handles user profile operations
 */
@Singleton
class UserRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {

    /**
     * Create or update user profile
     */
    suspend fun saveUserProfile(user: User): Result<Unit> {
        return try {
            val userId = auth.currentUser?.uid ?: return Result.failure(Exception("User not authenticated"))
            
            firestore.collection("users")
                .document(userId)
                .set(user.copy(id = userId))
                .await()
            
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error saving user profile")
            Result.failure(e)
        }
    }

    /**
     * Get current user profile
     */
    fun getCurrentUserProfile(): Flow<Result<User>> = callbackFlow {
        val userId = FirebaseAuth.getInstance().currentUser?.uid
            ?: return@callbackFlow trySend(Result.failure(Exception("User not authenticated")))

        val listener = firestore.collection("users")
            .document(userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                try {
                    val user = snapshot?.toObject(User::class.java)
                    if (user != null) {
                        trySend(Result.success(user))
                    } else {
                        trySend(Result.failure(Exception("User profile not found")))
                    }
                } catch (e: Exception) {
                    trySend(Result.failure(e))
                }
            }
        awaitClose { listener.remove() }
    }

    /**
     * Add address to user profile
     */
    suspend fun addAddress(address: Address): Result<Unit> {
        return try {
            val userId = auth.currentUser?.uid ?: return Result.failure(Exception("User not authenticated"))
            
            firestore.collection("users")
                .document(userId)
                .update("addresses", com.google.firebase.firestore.FieldValue.arrayUnion(address))
                .await()
            
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error adding address")
            Result.failure(e)
        }
    }

    /**
     * Add product to wishlist
     */
    suspend fun addToWishlist(productId: String): Result<Unit> {
        return try {
            val userId = auth.currentUser?.uid ?: return Result.failure(Exception("User not authenticated"))
            
            firestore.collection("users")
                .document(userId)
                .update("savedProducts", com.google.firebase.firestore.FieldValue.arrayUnion(productId))
                .await()
            
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error adding to wishlist")
            Result.failure(e)
        }
    }

    /**
     * Remove product from wishlist
     */
    suspend fun removeFromWishlist(productId: String): Result<Unit> {
        return try {
            val userId = auth.currentUser?.uid ?: return Result.failure(Exception("User not authenticated"))
            
            firestore.collection("users")
                .document(userId)
                .update("savedProducts", com.google.firebase.firestore.FieldValue.arrayRemove(productId))
                .await()
            
            Result.success(Unit)
        } catch (e: Exception) {
            Timber.e(e, "Error removing from wishlist")
            Result.failure(e)
        }
    }
}
