# FIREBASE CLOUD FUNCTIONS - Backend Implementation
# Electronics System App - Serverless Backend

## 1. PROJECT SETUP

```bash
# Initialize Firebase Functions
firebase init functions

# Install dependencies
cd functions
npm install firebase-admin firebase-functions

# Deploy
firebase deploy --only functions
```

## 2. CREATE ORDER & SEND CONFIRMATION EMAIL

```javascript
// functions/src/orders.ts

import * as functions from 'firebase-functions';
import * as admin from 'firebase-admin';

admin.initializeApp();

/**
 * Send order confirmation email when order is created
 */
export const sendOrderConfirmation = functions.firestore
  .document('orders/{orderId}')
  .onCreate(async (snap, context) => {
    const order = snap.data();
    const orderId = context.params.orderId;

    try {
      // Get user email
      const userSnapshot = await admin.firestore()
        .collection('users')
        .doc(order.userId)
        .get();
      
      const user = userSnapshot.data();
      if (!user || !user.email) {
        console.log('User email not found');
        return;
      }

      // Prepare email content
      const itemsList = order.items
        .map((item: any) => `
          <tr>
            <td>${item.productName}</td>
            <td>${item.quantity}</td>
            <td>₱${item.price.toFixed(2)}</td>
            <td>₱${(item.price * item.quantity).toFixed(2)}</td>
          </tr>
        `)
        .join('');

      const emailContent = `
        <h2>Order Confirmation</h2>
        <p>Thank you for your order!</p>
        
        <h3>Order Details</h3>
        <p><strong>Order ID:</strong> ${orderId}</p>
        <p><strong>Date:</strong> ${new Date(order.createdAt.toDate()).toLocaleDateString()}</p>
        
        <h3>Items</h3>
        <table border="1" cellpadding="10">
          <tr>
            <th>Product</th>
            <th>Quantity</th>
            <th>Unit Price</th>
            <th>Total</th>
          </tr>
          ${itemsList}
        </table>
        
        <h3>Summary</h3>
        <p>Subtotal: ₱${order.subtotal.toFixed(2)}</p>
        <p>Shipping: ₱${order.shippingFee.toFixed(2)}</p>
        <p>Tax: ₱${order.tax.toFixed(2)}</p>
        <p><strong>Total: ₱${order.totalAmount.toFixed(2)}</strong></p>
        
        <h3>Delivery Address</h3>
        <p>${order.shippingAddress.street}</p>
        <p>${order.shippingAddress.barangay}, ${order.shippingAddress.city}</p>
        
        <p>Your order will be delivered within 3-5 business days.</p>
        <p>Track your order: https://electronicsystem.com/order/${orderId}</p>
      `;

      // Send email using SendGrid or similar
      // (Requires SendGrid API key in environment)
      await sendEmail(user.email, `Order Confirmation #${orderId}`, emailContent);

      // Log to Firestore for tracking
      await admin.firestore()
        .collection('emails')
        .add({
          userId: order.userId,
          orderId: orderId,
          recipient: user.email,
          subject: `Order Confirmation #${orderId}`,
          sentAt: admin.firestore.FieldValue.serverTimestamp(),
          status: 'sent'
        });

      console.log(`Order confirmation email sent to ${user.email}`);
    } catch (error) {
      console.error('Error sending order confirmation:', error);
      throw new functions.https.HttpsError('internal', 'Failed to send confirmation email');
    }
  });

/**
 * Update order status and send notification
 */
export const updateOrderStatus = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'User not authenticated');
  }

  const { orderId, status } = data;

  try {
    // Verify user is admin
    const userDoc = await admin.firestore()
      .collection('users')
      .doc(context.auth.uid)
      .get();
    
    const user = userDoc.data();
    if (!user || (user.role !== 'ADMIN' && user.role !== 'OWNER')) {
      throw new functions.https.HttpsError('permission-denied', 'User not authorized');
    }

    // Update order status
    await admin.firestore()
      .collection('orders')
      .doc(orderId)
      .update({
        status: status,
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      });

    // Send notification to customer
    const orderDoc = await admin.firestore()
      .collection('orders')
      .doc(orderId)
      .get();
    
    const order = orderDoc.data();
    if (order && order.userId) {
      await sendPushNotification(order.userId, 'Order Status Update', 
        `Your order ${orderId} is now ${status.toLowerCase()}`);
    }

    return { success: true, message: 'Order status updated' };
  } catch (error) {
    console.error('Error updating order status:', error);
    throw new functions.https.HttpsError('internal', 'Failed to update order status');
  }
});

/**
 * Auto-acknowledge orders after 24 hours if not manually processed
 */
export const autoAcknowledgeOrders = functions.pubsub
  .schedule('every 30 minutes')
  .onRun(async (context) => {
    try {
      const oneDayAgo = new Date(Date.now() - 24 * 60 * 60 * 1000);

      const snapshot = await admin.firestore()
        .collection('orders')
        .where('status', '==', 'PENDING')
        .where('createdAt', '<', oneDayAgo)
        .limit(100)
        .get();

      const batch = admin.firestore().batch();

      snapshot.docs.forEach((doc) => {
        batch.update(doc.ref, {
          status: 'AUTO_CONFIRMED',
          updatedAt: admin.firestore.FieldValue.serverTimestamp()
        });
      });

      await batch.commit();
      console.log(`Auto-confirmed ${snapshot.size} pending orders`);
    } catch (error) {
      console.error('Error in auto-acknowledge orders:', error);
    }
  });
```

## 3. REPAIR REQUEST MANAGEMENT

```javascript
// functions/src/repairs.ts

/**
 * Create repair request and assign to technician
 */
export const createRepairRequest = functions.firestore
  .document('repair_requests/{repairId}')
  .onCreate(async (snap, context) => {
    const repair = snap.data();

    try {
      // Get available technicians based on specialization
      const techniciansSnapshot = await admin.firestore()
        .collection('users')
        .where('role', '==', 'TECHNICIAN')
        .where('specializations', 'array-contains', repair.deviceType)
        .where('availability', '==', true)
        .get();

      if (techniciansSnapshot.empty) {
        // No available technicians
        await snap.ref.update({
          status: 'WAITING_FOR_TECHNICIAN',
          updatedAt: admin.firestore.FieldValue.serverTimestamp()
        });
        return;
      }

      // Assign to first available technician
      const technician = techniciansSnapshot.docs[0].data();
      
      await snap.ref.update({
        assignedTechnician: techniciansSnapshot.docs[0].id,
        status: 'ASSIGNED',
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      });

      // Notify technician
      await sendPushNotification(
        techniciansSnapshot.docs[0].id,
        'New Repair Request',
        `New repair request for ${repair.deviceBrand} ${repair.deviceModel}`
      );

      // Notify customer
      await sendPushNotification(
        repair.userId,
        'Technician Assigned',
        `Technician ${technician.name} has been assigned to your repair request`
      );

      console.log(`Repair assigned to technician ${technician.name}`);
    } catch (error) {
      console.error('Error creating repair request:', error);
    }
  });

/**
 * Auto-close repair requests after 30 days without updates
 */
export const autoCloseInactiveRepairs = functions.pubsub
  .schedule('every day 02:00')
  .timeZone('Asia/Manila')
  .onRun(async (context) => {
    try {
      const thirtyDaysAgo = new Date(Date.now() - 30 * 24 * 60 * 60 * 1000);

      const snapshot = await admin.firestore()
        .collection('repair_requests')
        .where('status', 'in', ['IN_PROGRESS', 'WAITING_FOR_PARTS'])
        .where('updatedAt', '<', thirtyDaysAgo)
        .get();

      const batch = admin.firestore().batch();

      snapshot.docs.forEach((doc) => {
        const repair = doc.data();
        batch.update(doc.ref, {
          status: 'CANCELLED',
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
          cancellationReason: 'Auto-closed due to inactivity'
        });

        // Notify customer
        sendPushNotification(
          repair.userId,
          'Repair Request Closed',
          'Your repair request was closed due to inactivity'
        );
      });

      await batch.commit();
      console.log(`Auto-closed ${snapshot.size} inactive repair requests`);
    } catch (error) {
      console.error('Error auto-closing repairs:', error);
    }
  });
```

## 4. PAYMENT PROCESSING

```javascript
// functions/src/payments.ts

/**
 * Verify payment and complete order
 */
export const verifyPayment = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'User not authenticated');
  }

  const { orderId, paymentId, paymentMethod } = data;

  try {
    // Verify with payment provider (example: PayMongo)
    const paymentVerified = await verifyPaymentWithProvider(paymentId, paymentMethod);

    if (!paymentVerified) {
      return { success: false, message: 'Payment verification failed' };
    }

    // Update order status
    await admin.firestore()
      .collection('orders')
      .doc(orderId)
      .update({
        paymentStatus: 'COMPLETED',
        status: 'CONFIRMED',
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        paidAt: admin.firestore.FieldValue.serverTimestamp()
      });

    // Update inventory
    const orderDoc = await admin.firestore()
      .collection('orders')
      .doc(orderId)
      .get();
    
    const order = orderDoc.data();
    if (order) {
      await updateInventory(order.items);
    }

    // Send confirmation
    await sendPushNotification(context.auth.uid, 'Payment Confirmed', 
      `Your payment for order ${orderId} has been confirmed`);

    return { success: true, message: 'Payment verified successfully' };
  } catch (error) {
    console.error('Error verifying payment:', error);
    throw new functions.https.HttpsError('internal', 'Payment verification failed');
  }
});

/**
 * Verify payment with PayMongo (example)
 */
async function verifyPaymentWithProvider(paymentId: string, method: string): Promise<boolean> {
  try {
    // Implementation depends on payment provider
    // Example: call PayMongo API
    const response = await fetch(`https://api.paymongo.com/v1/payments/${paymentId}`, {
      headers: {
        'Authorization': `Basic ${Buffer.from(process.env.PAYMONGO_SECRET_KEY || '').toString('base64')}`
      }
    });

    const data = await response.json();
    return data.data?.attributes?.status === 'paid';
  } catch (error) {
    console.error('Error verifying payment with provider:', error);
    return false;
  }
}

/**
 * Update inventory after successful payment
 */
async function updateInventory(items: any[]): Promise<void> {
  const batch = admin.firestore().batch();

  for (const item of items) {
    const productRef = admin.firestore()
      .collection('products')
      .doc(item.productId);

    batch.update(productRef, {
      stock: admin.firestore.FieldValue.increment(-item.quantity)
    });
  }

  await batch.commit();
}
```

## 5. REAL-TIME NOTIFICATIONS

```javascript
// functions/src/notifications.ts

/**
 * Send push notification to user
 */
export async function sendPushNotification(
  userId: string,
  title: string,
  message: string,
  data?: any
): Promise<void> {
  try {
    const userDoc = await admin.firestore()
      .collection('users')
      .doc(userId)
      .get();

    const user = userDoc.data();
    if (!user || !user.fcmToken) {
      console.log(`No FCM token for user ${userId}`);
      return;
    }

    const payload = {
      notification: {
        title,
        body: message,
        icon: 'ic_launcher'
      },
      data: data || {}
    };

    await admin.messaging().send({
      token: user.fcmToken,
      notification: payload.notification,
      data: payload.data,
      android: {
        ttl: 3600,
        priority: 'high'
      }
    });

    console.log(`Notification sent to user ${userId}`);
  } catch (error) {
    console.error(`Error sending notification to user ${userId}:`, error);
  }
}

/**
 * Send announcement to all users
 */
export const broadcastAnnouncement = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'User not authenticated');
  }

  // Verify admin role
  const userDoc = await admin.firestore()
    .collection('users')
    .doc(context.auth.uid)
    .get();

  const user = userDoc.data();
  if (!user || (user.role !== 'ADMIN' && user.role !== 'OWNER')) {
    throw new functions.https.HttpsError('permission-denied', 'Not authorized');
  }

  const { title, message } = data;

  try {
    // Get all users with FCM tokens
    const snapshot = await admin.firestore()
      .collection('users')
      .where('fcmToken', '!=', null)
      .get();

    const tokens = snapshot.docs
      .map((doc) => doc.data().fcmToken)
      .filter((token) => token !== null);

    if (tokens.length === 0) {
      return { success: true, sent: 0 };
    }

    // Send in batches (max 500 tokens per call)
    const batchSize = 500;
    let sentCount = 0;

    for (let i = 0; i < tokens.length; i += batchSize) {
      const batch = tokens.slice(i, i + batchSize);
      
      const responses = await admin.messaging().sendMulticast({
        tokens: batch,
        notification: {
          title,
          body: message
        },
        data: {
          type: 'announcement'
        }
      });

      sentCount += responses.successCount;
    }

    return { success: true, sent: sentCount };
  } catch (error) {
    console.error('Error broadcasting announcement:', error);
    throw new functions.https.HttpsError('internal', 'Failed to send announcement');
  }
});
```

## 6. ANALYTICS & REPORTING

```javascript
// functions/src/analytics.ts

/**
 * Calculate daily sales analytics
 */
export const calculateDailySalesAnalytics = functions.pubsub
  .schedule('every day 23:00')
  .timeZone('Asia/Manila')
  .onRun(async (context) => {
    try {
      const today = new Date();
      today.setHours(0, 0, 0, 0);
      const tomorrow = new Date(today);
      tomorrow.setDate(tomorrow.getDate() + 1);

      const snapshot = await admin.firestore()
        .collection('orders')
        .where('createdAt', '>=', today)
        .where('createdAt', '<', tomorrow)
        .where('paymentStatus', '==', 'COMPLETED')
        .get();

      let totalSales = 0;
      const productSales: { [key: string]: number } = {};

      snapshot.docs.forEach((doc) => {
        const order = doc.data();
        totalSales += order.totalAmount || 0;

        order.items?.forEach((item: any) => {
          productSales[item.productId] = (productSales[item.productId] || 0) + item.quantity;
        });
      });

      // Get top products
      const topProducts = Object.entries(productSales)
        .sort(([, a], [, b]) => b - a)
        .slice(0, 5)
        .map(([productId]) => productId);

      // Save analytics
      await admin.firestore()
        .collection('sales_analytics')
        .add({
          date: today,
          totalSales,
          orderCount: snapshot.size,
          averageOrderValue: snapshot.size > 0 ? totalSales / snapshot.size : 0,
          topProducts,
          createdAt: admin.firestore.FieldValue.serverTimestamp()
        });

      console.log(`Daily analytics calculated: ₱${totalSales} from ${snapshot.size} orders`);
    } catch (error) {
      console.error('Error calculating daily analytics:', error);
    }
  });

/**
 * Generate monthly report
 */
export const generateMonthlyReport = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'User not authenticated');
  }

  // Verify admin role
  const userDoc = await admin.firestore()
    .collection('users')
    .doc(context.auth.uid)
    .get();

  const user = userDoc.data();
  if (!user || (user.role !== 'ADMIN' && user.role !== 'OWNER')) {
    throw new functions.https.HttpsError('permission-denied', 'Not authorized');
  }

  const { year, month } = data;

  try {
    const startDate = new Date(year, month - 1, 1);
    const endDate = new Date(year, month, 1);

    // Get all orders for the month
    const ordersSnapshot = await admin.firestore()
      .collection('orders')
      .where('createdAt', '>=', startDate)
      .where('createdAt', '<', endDate)
      .get();

    // Get analytics
    const analyticsSnapshot = await admin.firestore()
      .collection('sales_analytics')
      .where('date', '>=', startDate)
      .where('date', '<', endDate)
      .get();

    // Calculate totals
    let totalRevenue = 0;
    let totalOrders = 0;
    let averageOrderValue = 0;

    ordersSnapshot.docs.forEach((doc) => {
      const order = doc.data();
      if (order.paymentStatus === 'COMPLETED') {
        totalRevenue += order.totalAmount || 0;
        totalOrders++;
      }
    });

    averageOrderValue = totalOrders > 0 ? totalRevenue / totalOrders : 0;

    return {
      month,
      year,
      totalRevenue: totalRevenue.toFixed(2),
      totalOrders,
      averageOrderValue: averageOrderValue.toFixed(2),
      analyticsCount: analyticsSnapshot.size
    };
  } catch (error) {
    console.error('Error generating monthly report:', error);
    throw new functions.https.HttpsError('internal', 'Failed to generate report');
  }
});
```

## 7. USER MANAGEMENT

```javascript
// functions/src/users.ts

/**
 * Set custom claims for new admin users
 */
export const setAdminClaims = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'User not authenticated');
  }

  // Verify caller is admin
  if (!context.auth.token.admin) {
    throw new functions.https.HttpsError('permission-denied', 'Only admins can set claims');
  }

  const { userId, role } = data;

  try {
    await admin.auth().setCustomUserClaims(userId, { admin: true, role });

    // Update Firestore
    await admin.firestore()
      .collection('users')
      .doc(userId)
      .update({ role });

    return { success: true, message: `User granted ${role} role` };
  } catch (error) {
    console.error('Error setting custom claims:', error);
    throw new functions.https.HttpsError('internal', 'Failed to set claims');
  }
});

/**
 * Delete user and cleanup data
 */
export const deleteUser = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'User not authenticated');
  }

  const { userId } = data;

  try {
    // Delete user document
    await admin.firestore()
      .collection('users')
      .doc(userId)
      .delete();

    // Delete user orders
    const ordersSnapshot = await admin.firestore()
      .collection('orders')
      .where('userId', '==', userId)
      .get();

    const batch = admin.firestore().batch();
    ordersSnapshot.docs.forEach((doc) => {
      batch.delete(doc.ref);
    });
    await batch.commit();

    // Delete authentication user
    await admin.auth().deleteUser(userId);

    return { success: true, message: 'User deleted successfully' };
  } catch (error) {
    console.error('Error deleting user:', error);
    throw new functions.https.HttpsError('internal', 'Failed to delete user');
  }
});
```

## 8. DEPLOYMENT

```bash
# Install dependencies
npm install

# Test locally
firebase emulators:start

# Deploy all functions
firebase deploy --only functions

# Deploy specific function
firebase deploy --only functions:sendOrderConfirmation

# View logs
firebase functions:log

# Delete function
firebase functions:delete functionName
```

## 9. ENVIRONMENT CONFIGURATION

```bash
# Set environment variables
firebase functions:config:set \
  sendgrid.api_key="your-sendgrid-key" \
  sendgrid.from_email="noreply@electronicsystem.com" \
  paymongo.secret_key="your-paymongo-secret"

# Get environment variables
firebase functions:config:get

# Delete environment variable
firebase functions:config:unset sendgrid.api_key
```

---

This completes the backend infrastructure for Electronics System app. Cloud Functions handle all complex business logic while maintaining clean separation of concerns.
