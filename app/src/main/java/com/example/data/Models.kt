package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val QUEUE_SCOPE_ROUTE_61 = "route_61"
const val BOOTSTRAPPED_SUPERVISOR_EMAIL = "taraga0918@gmail.com"
const val TURN_NOTIFICATION_TITLE = "دورك جاء!"
const val TURN_NOTIFICATION_BODY = "الرجاء التوجه الآن لتحميل الركاب في خط 61."

enum class UserRole {
    SUPERVISOR,
    DRIVER;

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: DRIVER
    }
}

enum class QueueStatus(val arabicLabel: String) {
    WAITING("في الانتظار"),
    ACTIVE("نشط للتحميل"),
    ON_TRIP("في المشوار"),
    IDLE("غير مدرج");

    companion object {
        fun fromRaw(raw: String?): QueueStatus =
            entries.firstOrNull { it.name == raw } ?: IDLE
    }
}

enum class TripStatus(val arabicLabel: String) {
    ON_TRIP("في المشوار"),
    COMPLETED("مكتمل");

    companion object {
        fun fromRaw(raw: String?): TripStatus =
            entries.firstOrNull { it.name == raw } ?: ON_TRIP
    }
}

enum class ActivityAction(val arabicLabel: String) {
    REGISTER_DRIVER("تسجيل سائق"),
    REGISTER_AND_ADD("تسجيل وإضافة للدور"),
    ADD_TO_QUEUE("إضافة للدور"),
    CALL_NEXT("استدعاء للتحميل"),
    CONFIRM_DEPARTURE("مغادرة في المشوار"),
    RE_ADD_TO_QUEUE("إعادة إلى الدور"),
    TOGGLE_DRIVER_STATUS("تعديل حالة حساب"),
    LINK_DRIVER_ACCOUNT("ربط حساب سائق"),
    ADD_SUPERVISOR("إضافة مشرف");

    companion object {
        fun fromRaw(raw: String?): ActivityAction =
            entries.firstOrNull { it.name == raw } ?: ADD_TO_QUEUE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val email: String = "",
    val phoneNumber: String = "",
    val rickshawNumber: String = "",
    val linkedDriverId: String = "",
    val role: String = UserRole.DRIVER.name,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: UserRole get() = UserRole.fromRaw(role)
}

@Keep
@IgnoreExtraProperties
data class SupervisorRecord(
    @DocumentId val id: String = "",
    val supervisorUid: String = "",
    val email: String = "",
    val fullName: String = "",
    val addedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DriverRecord(
    @DocumentId val id: String = "",
    val fullName: String = "",
    val rickshawNumber: String = "",
    val phoneNumber: String = "",
    val ownerUserId: String = "",
    val ownerEmail: String = "",
    val active: Boolean = true,
    val supervisorUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QueueMeta(
    @DocumentId val id: String = "",
    val queueScope: String = QUEUE_SCOPE_ROUTE_61,
    val waitingIds: List<String> = emptyList(),
    val activeDriverId: String = "",
    val onTripIds: List<String> = emptyList(),
    val version: Long = 0L,
    val lastUpdatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QueueEntry(
    @DocumentId val id: String = "",
    val driverId: String = "",
    val ownerUserId: String = "",
    val driverName: String = "",
    val rickshawNumber: String = "",
    val position: Long = 0L,
    val status: String = QueueStatus.IDLE.name,
    val queueScope: String = QUEUE_SCOPE_ROUTE_61,
    val supervisorId: String = "",
    val activeTripId: String = "",
    @ServerTimestamp val addedAt: Timestamp? = null,
    @ServerTimestamp val calledAt: Timestamp? = null,
    @ServerTimestamp val returnedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: QueueStatus get() = QueueStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class TripRecord(
    @DocumentId val id: String = "",
    val driverId: String = "",
    val ownerUserId: String = "",
    val driverName: String = "",
    val rickshawNumber: String = "",
    val calledBy: String = "",
    val calledByName: String = "",
    val reAddedBy: String = "",
    val reAddedByName: String = "",
    val status: String = TripStatus.ON_TRIP.name,
    val supervisorUids: List<String> = emptyList(),
    @ServerTimestamp val departureTime: Timestamp? = null,
    @ServerTimestamp val returnTime: Timestamp? = null
) {
    val parsedStatus: TripStatus get() = TripStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class NotificationRecord(
    @DocumentId val id: String = "",
    val driverId: String = "",
    val ownerUserId: String = "",
    val title: String = "",
    val message: String = "",
    val read: Boolean = false,
    val supervisorUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ActivityLog(
    @DocumentId val id: String = "",
    val supervisorId: String = "",
    val supervisorName: String = "",
    val action: String = "",
    val driverId: String = "",
    val driverName: String = "",
    val rickshawNumber: String = "",
    val details: String = "",
    val supervisorUids: List<String> = emptyList(),
    @ServerTimestamp val timestamp: Timestamp? = null
) {
    val parsedAction: ActivityAction get() = ActivityAction.fromRaw(action)
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
