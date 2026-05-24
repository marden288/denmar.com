package com.electronicsystem.app.data.models

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.ServerTimestamp
import java.io.Serializable
import java.util.Date

// ==================== PRODUCT MODELS ====================

/**
 * Product model for electronics catalog
 * Includes all product information for browsing and ordering
 */
data class Product(
    @DocumentId
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val price: Double = 0.0,
    val originalPrice: Double = 0.0,
    val category: String = "", // Smartphones, Laptops, etc.
    val imageUrls: List<String> = emptyList(),
    val rating: Double = 0.0,
    val reviewCount: Int = 0,
    val stock: Int = 0,
    val isFeatured: Boolean = false,
    val specifications: Map<String, String> = emptyMap(),
    val discount: Int = 0, // percentage
    @ServerTimestamp
    val createdAt: Date? = null,
    val lastUpdated: Date? = null
) : Serializable

/**
 * Shopping cart item - Product with quantity
 */
data class CartItem(
    val product: Product = Product(),
    val quantity: Int = 1,
    val addedAt: Date? = null
) : Serializable

/**
 * Product review
 */
data class ProductReview(
    @DocumentId
    val id: String = "",
    val productId: String = "",
    val userId: String = "",
    val userName: String = "",
    val userPhotoUrl: String = "",
    val rating: Int = 0,
    val reviewText: String = "",
    @ServerTimestamp
    val createdAt: Date? = null
) : Serializable

// ==================== ORDER MODELS ====================

/**
 * Order model
 * Tracks complete order information and status
 */
data class Order(
    @DocumentId
    val id: String = "",
    val userId: String = "",
    val items: List<OrderItem> = emptyList(),
    val subtotal: Double = 0.0,
    val shippingFee: Double = 0.0,
    val tax: Double = 0.0,
    val totalAmount: Double = 0.0,
    val status: OrderStatus = OrderStatus.PENDING, // PENDING, CONFIRMED, SHIPPED, DELIVERED, CANCELLED
    val paymentMethod: PaymentMethod = PaymentMethod.CASH_ON_DELIVERY,
    val paymentStatus: PaymentStatus = PaymentStatus.PENDING,
    val shippingAddress: Address = Address(),
    val notes: String = "",
    @ServerTimestamp
    val createdAt: Date? = null,
    val estimatedDelivery: Date? = null,
    val deliveredAt: Date? = null,
    val trackingNumber: String = ""
) : Serializable

/**
 * Individual item in an order
 */
data class OrderItem(
    val productId: String = "",
    val productName: String = "",
    val price: Double = 0.0,
    val quantity: Int = 1,
    val productImage: String = ""
) : Serializable

/**
 * Order status enum
 */
enum class OrderStatus {
    PENDING,
    CONFIRMED,
    PROCESSING,
    SHIPPED,
    DELIVERED,
    CANCELLED,
    RETURNED
}

/**
 * Payment method enum
 */
enum class PaymentMethod {
    CASH_ON_DELIVERY,
    GCASH,
    MAYA,
    CREDIT_DEBIT_CARD
}

/**
 * Payment status enum
 */
enum class PaymentStatus {
    PENDING,
    COMPLETED,
    FAILED,
    REFUNDED
}

// ==================== REPAIR SERVICE MODELS ====================

/**
 * Repair request model
 * Customers can book repair services for their electronics
 */
data class RepairRequest(
    @DocumentId
    val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userPhone: String = "",
    val deviceType: String = "", // Phone, Laptop, etc.
    val deviceBrand: String = "",
    val deviceModel: String = "",
    val problemDescription: String = "",
    val devicePhotos: List<String> = emptyList(),
    val estimatedCost: Double = 0.0,
    val actualCost: Double? = null,
    val status: RepairStatus = RepairStatus.PENDING,
    val assignedTechnician: String? = null,
    val technicianNotes: String = "",
    val completionDate: Date? = null,
    @ServerTimestamp
    val createdAt: Date? = null,
    @ServerTimestamp
    val updatedAt: Date? = null
) : Serializable

/**
 * Repair status enum
 */
enum class RepairStatus {
    PENDING,
    ASSIGNED,
    IN_PROGRESS,
    WAITING_FOR_PARTS,
    COMPLETED,
    CANCELLED,
    PICKUP_READY
}

/**
 * Technician profile
 */
data class Technician(
    @DocumentId
    val id: String = "",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val photoUrl: String = "",
    val specializations: List<String> = emptyList(), // Phone, Laptop, etc.
    val rating: Double = 0.0,
    val completedRepairs: Int = 0,
    val availability: Boolean = true
) : Serializable

// ==================== USER MODELS ====================

/**
 * User profile
 */
data class User(
    @DocumentId
    val id: String = "",
    val email: String = "",
    val name: String = "",
    val phone: String = "",
    val photoUrl: String = "",
    val role: UserRole = UserRole.CUSTOMER,
    val addresses: List<Address> = emptyList(),
    val savedProducts: List<String> = emptyList(), // Wishlist
    @ServerTimestamp
    val createdAt: Date? = null,
    val updatedAt: Date? = null
) : Serializable

/**
 * User address for delivery
 */
data class Address(
    val id: String = "",
    val name: String = "",
    val phone: String = "",
    val street: String = "",
    val barangay: String = "",
    val city: String = "",
    val province: String = "",
    val postalCode: String = "",
    val isDefault: Boolean = false
) : Serializable

/**
 * User role enum
 */
enum class UserRole {
    CUSTOMER,
    TECHNICIAN,
    ADMIN,
    OWNER
}

// ==================== CHAT MODELS ====================

/**
 * Chat message
 */
data class ChatMessage(
    @DocumentId
    val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderAvatar: String = "",
    val message: String = "",
    val messageType: MessageType = MessageType.TEXT, // TEXT, IMAGE, FILE
    val attachmentUrl: String? = null,
    val isRead: Boolean = false,
    @ServerTimestamp
    val timestamp: Date? = null
) : Serializable

/**
 * Chat conversation
 */
data class ChatConversation(
    @DocumentId
    val id: String = "",
    val participants: List<String> = emptyList(),
    val lastMessage: String = "",
    val lastMessageTime: Date? = null,
    val unreadCount: Int = 0,
    val type: ConversationType = ConversationType.CUSTOMER_SUPPORT
) : Serializable

/**
 * Message type enum
 */
enum class MessageType {
    TEXT,
    IMAGE,
    FILE,
    SYSTEM
}

/**
 * Conversation type enum
 */
enum class ConversationType {
    CUSTOMER_SUPPORT,
    REPAIR_TECHNICIAN,
    ORDER_INQUIRY
}

// ==================== ANALYTICS MODELS ====================

/**
 * Daily sales analytics
 */
data class SalesAnalytics(
    @DocumentId
    val id: String = "",
    val date: Date? = null,
    val totalSales: Double = 0.0,
    val orderCount: Int = 0,
    val averageOrderValue: Double = 0.0,
    val topProducts: List<String> = emptyList()
) : Serializable

/**
 * Inventory item
 */
data class InventoryItem(
    @DocumentId
    val id: String = "",
    val productId: String = "",
    val productName: String = "",
    val currentStock: Int = 0,
    val minStockLevel: Int = 10,
    val lastRestocked: Date? = null,
    val reorderQuantity: Int = 50
) : Serializable
