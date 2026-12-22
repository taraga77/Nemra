package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private val VALID_RICKSHAW_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")

fun normalizeRickshawNumber(input: String): String {
    val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    val sb = StringBuilder()
    input.trim().forEach { ch ->
        when {
            ch in arabicDigits -> sb.append('0' + arabicDigits.indexOf(ch))
            ch in persianDigits -> sb.append('0' + persianDigits.indexOf(ch))
            ch.isWhitespace() -> Unit
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

class DawrRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول عبر Google أولاً.")
    }

    private fun isCurrentUserBootstrappedSupervisor(): Boolean {
        val user = auth.currentUser ?: return false
        return user.isEmailVerified &&
            user.email?.equals(BOOTSTRAPPED_SUPERVISOR_EMAIL, ignoreCase = true) == true
    }

    private suspend fun resolveSupervisorUids(currentUid: String): List<String> {
        val result = linkedSetOf(currentUid)
        if (isCurrentUserBootstrappedSupervisor()) {
            try {
                val snaps = db.collection("supervisors").get().await()
                for (doc in snaps.documents) {
                    if (result.size >= 3) break
                    val supUid = doc.getString("supervisorUid") ?: doc.id
                    if (supUid.isNotBlank()) result.add(supUid)
                }
            } catch (_: Exception) {
                // Keep creator UID if lookup fails
            }
        }
        return result.take(3)
    }

    private fun <T> Flow<T>.logFirestoreErrors(uid: String, op: OperationType, path: String): Flow<T> =
        this.catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val toLog = fsError ?: (error as? Exception)
            if (toLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(toLog, op, path)
            }
            throw error
        }

    // region Auth Profile & Role Bootstrap

    suspend fun ensureCurrentUserProfile(): Result<UserProfile> {
        var docPath = "users/unknown"
        return try {
            val user = auth.currentUser
                ?: throw IllegalStateException("لا توجد جلسة دخول نشطة.")
            val uid = user.uid
            val ref = db.collection("users").document(uid)
            docPath = ref.path

            val snap = ref.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserProfile(id = uid, userId = uid)
                return Result.success(existing)
            }

            // Check if authorized supervisor (bootstrapped email or /supervisors/{uid})
            val isAuthorizedSup = isCurrentUserBootstrappedSupervisor() || try {
                db.collection("supervisors").document(uid).get().await().exists()
            } catch (_: Exception) {
                false
            }

            val role = if (isAuthorizedSup) UserRole.SUPERVISOR else UserRole.DRIVER
            val displayName = user.displayName?.trim().takeUnless { it.isNullOrBlank() }
                ?: if (role == UserRole.SUPERVISOR) "مشرف خط 61" else "سائق خط 61"
            val email = user.email?.trim().orEmpty().ifBlank { "unknown@dawr61.sd" }

            val payload = mapOf(
                "userId" to uid,
                "fullName" to displayName.take(100),
                "email" to email.take(160),
                "role" to role.name,
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()

            val created = ref.get().await().toObject(
                UserProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: UserProfile(
                id = uid,
                userId = uid,
                fullName = displayName,
                email = email,
                role = role.name,
                active = true
            )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(userId, OperationType.GET, path)
        )
    }

    // endregion

    // region Realtime Streams

    fun observeQueue(userId: String): Flow<List<QueueEntry>> = flow {
        val path = "queue"
        emitAll(
            db.collection(path)
                .whereEqualTo("queueScope", QUEUE_SCOPE_ROUTE_61)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        QueueEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.position }
                }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    fun observeQueueMeta(userId: String): Flow<QueueMeta?> = flow {
        val path = "queue_meta/state"
        emitAll(
            db.collection("queue_meta").document("state")
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        QueueMeta::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(userId, OperationType.GET, path)
        )
    }

    fun observeDriversForSupervisor(supervisorUid: String): Flow<List<DriverRecord>> = flow {
        val path = "drivers"
        val query = if (isCurrentUserBootstrappedSupervisor()) {
            db.collection(path)
        } else {
            db.collection(path).whereArrayContains("supervisorUids", supervisorUid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(
                        DriverRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(supervisorUid, OperationType.LIST, path)
        )
    }

    fun observeMyDriverRecord(userId: String): Flow<DriverRecord?> = flow {
        val path = "drivers"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerUserId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        DriverRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).firstOrNull()
                }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    fun observeTripsForSupervisor(supervisorUid: String): Flow<List<TripRecord>> = flow {
        val path = "trips"
        val query = if (isCurrentUserBootstrappedSupervisor()) {
            db.collection(path)
        } else {
            db.collection(path).whereArrayContains("supervisorUids", supervisorUid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(
                        TripRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.departureTime ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(supervisorUid, OperationType.LIST, path)
        )
    }

    fun observeMyTrips(userId: String): Flow<List<TripRecord>> = flow {
        val path = "trips"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerUserId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        TripRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.departureTime ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    fun observeMyNotifications(userId: String): Flow<List<NotificationRecord>> = flow {
        val path = "notifications"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerUserId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        NotificationRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    fun observeActivityLogs(supervisorUid: String): Flow<List<ActivityLog>> = flow {
        val path = "activity_logs"
        val query = if (isCurrentUserBootstrappedSupervisor()) {
            db.collection(path)
        } else {
            db.collection(path).whereArrayContains("supervisorUids", supervisorUid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(
                        ActivityLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.timestamp ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(supervisorUid, OperationType.LIST, path)
        )
    }

    fun observeSupervisorsList(currentUid: String): Flow<List<SupervisorRecord>> = flow {
        val path = "supervisors"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        SupervisorRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(currentUid, OperationType.LIST, path)
        )
    }

    // endregion

    // region Supervisor Mutations (Atomic Transactions)

    suspend fun registerDriver(
        supervisor: UserProfile,
        fullNameInput: String,
        rickshawInput: String,
        phoneInput: String,
        ownerUserIdInput: String,
        ownerEmailInput: String,
        addToQueue: Boolean
    ): Result<String> {
        val path = "drivers"
        return try {
            val supUid = requireUserId()
            require(supervisor.parsedRole == UserRole.SUPERVISOR) {
                "هذه العملية مخصصة للمشرفين المعتمدين فقط."
            }
            val fullName = fullNameInput.trim()
            val rickshawNumber = normalizeRickshawNumber(rickshawInput)
            val phoneNumber = phoneInput.trim()
            val ownerUserId = ownerUserIdInput.trim()
            val ownerEmail = ownerEmailInput.trim().lowercase()

            require(fullName.length in 2..100) { "الرجاء إدخال اسم السائق الكامل (حرفان على الأقل)." }
            require(rickshawNumber.length in 1..32 && VALID_RICKSHAW_REGEX.matches(rickshawNumber)) {
                "رقم الركشة غير صالح (استخدم أرقاماً أو حروفاً إنجليزية بدون مسافات)."
            }
            require(phoneNumber.length in 6..30) { "الرجاء إدخال رقم هاتف صحيح." }

            val supUids = resolveSupervisorUids(supUid)
            val driverRef = db.collection("drivers").document()
            val driverId = driverRef.id
            val indexRef = db.collection("rickshaw_index").document(rickshawNumber)
            val metaRef = db.collection("queue_meta").document("state")
            val queueRef = db.collection("queue").document(driverId)
            val logRef = db.collection("activity_logs").document()

            db.runTransaction { tx ->
                val idxSnap = tx.get(indexRef)
                if (idxSnap.exists()) {
                    throw IllegalStateException("رقم الركشة ($rickshawNumber) مسجل مسبقاً لسائق آخر.")
                }

                val metaSnap = tx.get(metaRef)
                val metaWaiting = if (metaSnap.exists()) {
                    (metaSnap.get("waitingIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                } else emptyList()
                val metaOnTrip = if (metaSnap.exists()) {
                    (metaSnap.get("onTripIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                } else emptyList()
                val metaVersion = if (metaSnap.exists()) {
                    (metaSnap.getLong("version") ?: 0L)
                } else 0L

                val driverMap = mutableMapOf<String, Any>(
                    "fullName" to fullName,
                    "rickshawNumber" to rickshawNumber,
                    "phoneNumber" to phoneNumber,
                    "active" to true,
                    "supervisorUids" to supUids,
                    "createdBy" to supUid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (ownerUserId.isNotBlank()) driverMap["ownerUserId"] = ownerUserId.take(128)
                if (ownerEmail.isNotBlank()) driverMap["ownerEmail"] = ownerEmail.take(160)
                tx.set(driverRef, driverMap)

                tx.set(
                    indexRef,
                    mapOf(
                        "driverId" to driverId,
                        "rickshawNumber" to rickshawNumber,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                val newPosition = if (addToQueue) {
                    val updatedWaiting = metaWaiting + driverId
                    val pos = updatedWaiting.size.toLong()
                    if (metaSnap.exists()) {
                        tx.update(
                            metaRef,
                            mapOf(
                                "waitingIds" to updatedWaiting,
                                "version" to (metaVersion + 1L),
                                "lastUpdatedBy" to supUid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        tx.set(
                            metaRef,
                            mapOf(
                                "queueScope" to QUEUE_SCOPE_ROUTE_61,
                                "waitingIds" to updatedWaiting,
                                "onTripIds" to metaOnTrip,
                                "version" to 1L,
                                "lastUpdatedBy" to supUid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }

                    val queueMap = mutableMapOf<String, Any>(
                        "driverId" to driverId,
                        "driverName" to fullName,
                        "rickshawNumber" to rickshawNumber,
                        "position" to pos,
                        "status" to QueueStatus.WAITING.name,
                        "queueScope" to QUEUE_SCOPE_ROUTE_61,
                        "supervisorId" to supUid,
                        "addedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (ownerUserId.isNotBlank()) queueMap["ownerUserId"] = ownerUserId.take(128)
                    tx.set(queueRef, queueMap)
                    pos
                } else {
                    0L
                }

                val details = if (addToQueue) {
                    "تسجيل السائق $fullName وإضافة الركشة $rickshawNumber إلى الدور (الترتيب #$newPosition)"
                } else {
                    "تسجيل السائق $fullName بركشة رقم $rickshawNumber"
                }

                tx.set(
                    logRef,
                    mapOf(
                        "supervisorId" to supUid,
                        "supervisorName" to supervisor.fullName.ifBlank { "مشرف" },
                        "action" to if (addToQueue) ActivityAction.REGISTER_AND_ADD.name else ActivityAction.REGISTER_DRIVER.name,
                        "driverId" to driverId,
                        "driverName" to fullName,
                        "rickshawNumber" to rickshawNumber,
                        "details" to details.take(400),
                        "supervisorUids" to supUids,
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(driverId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleDriverActive(
        supervisor: UserProfile,
        driver: DriverRecord,
        nextActive: Boolean
    ): Result<Unit> {
        val path = "drivers/${driver.id}"
        return try {
            val supUid = requireUserId()
            require(supervisor.parsedRole == UserRole.SUPERVISOR) { "صلاحية مشرف مطلوبة." }
            val supUids = resolveSupervisorUids(supUid)
            val driverRef = db.collection("drivers").document(driver.id)
            val logRef = db.collection("activity_logs").document()

            db.runBatch { batch ->
                batch.update(
                    driverRef,
                    mapOf(
                        "active" to nextActive,
                        "supervisorUids" to supUids,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    logRef,
                    mapOf(
                        "supervisorId" to supUid,
                        "supervisorName" to supervisor.fullName.ifBlank { "مشرف" },
                        "action" to ActivityAction.TOGGLE_DRIVER_STATUS.name,
                        "driverId" to driver.id,
                        "driverName" to driver.fullName,
                        "rickshawNumber" to driver.rickshawNumber,
                        "details" to if (nextActive) {
                            "تفعيل حساب السائق ${driver.fullName} (ركشة ${driver.rickshawNumber})"
                        } else {
                            "تعطيل حساب السائق ${driver.fullName} (ركشة ${driver.rickshawNumber})"
                        },
                        "supervisorUids" to supUids,
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun linkDriverAccount(
        supervisor: UserProfile,
        driver: DriverRecord,
        ownerUserIdInput: String,
        ownerEmailInput: String
    ): Result<Unit> {
        val path = "drivers/${driver.id}"
        return try {
            val supUid = requireUserId()
            require(supervisor.parsedRole == UserRole.SUPERVISOR) { "صلاحية مشرف مطلوبة." }
            val ownerUserId = ownerUserIdInput.trim()
            val ownerEmail = ownerEmailInput.trim().lowercase()
            require(ownerUserId.isNotBlank()) { "الرجاء إدخال معرّف حساب Google (UID) الخاص بالسائق." }

            val supUids = resolveSupervisorUids(supUid)
            val driverRef = db.collection("drivers").document(driver.id)
            val queueRef = db.collection("queue").document(driver.id)
            val logRef = db.collection("activity_logs").document()

            db.runTransaction { tx ->
                val qSnap = tx.get(queueRef)
                val driverUpdate = mutableMapOf<String, Any>(
                    "ownerUserId" to ownerUserId.take(128),
                    "supervisorUids" to supUids,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (ownerEmail.isNotBlank()) driverUpdate["ownerEmail"] = ownerEmail.take(160)
                tx.update(driverRef, driverUpdate)

                if (qSnap.exists()) {
                    tx.update(
                        queueRef,
                        mapOf(
                            "ownerUserId" to ownerUserId.take(128),
                            "supervisorId" to supUid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    logRef,
                    mapOf(
                        "supervisorId" to supUid,
                        "supervisorName" to supervisor.fullName.ifBlank { "مشرف" },
                        "action" to ActivityAction.LINK_DRIVER_ACCOUNT.name,
                        "driverId" to driver.id,
                        "driverName" to driver.fullName,
                        "rickshawNumber" to driver.rickshawNumber,
                        "details" to "ربط حساب السائق ${driver.fullName} (ركشة ${driver.rickshawNumber}) بمعرّف المستخدم".take(400),
                        "supervisorUids" to supUids,
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addExistingDriverToQueue(
        supervisor: UserProfile,
        driver: DriverRecord
    ): Result<Long> {
        val path = "queue/${driver.id}"
        return try {
            val supUid = requireUserId()
            require(supervisor.parsedRole == UserRole.SUPERVISOR) { "صلاحية مشرف مطلوبة." }
            require(driver.active) { "حساب السائق معطّل. يرجى تفعيله قبل إضافته إلى الدور." }

            val supUids = resolveSupervisorUids(supUid)
            val metaRef = db.collection("queue_meta").document("state")
            val queueRef = db.collection("queue").document(driver.id)
            val logRef = db.collection("activity_logs").document()

            val newPosition = db.runTransaction { tx ->
                val metaSnap = tx.get(metaRef)
                val queueSnap = tx.get(queueRef)

                if (queueSnap.exists()) {
                    when (QueueStatus.fromRaw(queueSnap.getString("status"))) {
                        QueueStatus.WAITING ->
                            throw IllegalStateException("الركشة ${driver.rickshawNumber} موجودة بالفعل في قائمة الانتظار.")
                        QueueStatus.ACTIVE ->
                            throw IllegalStateException("الركشة ${driver.rickshawNumber} مستدعاة ونشطة للتحميل حالياً.")
                        QueueStatus.ON_TRIP ->
                            throw IllegalStateException("الركشة ${driver.rickshawNumber} في المشوار حالياً. أعدها من شاشة \"الركشات في المشوار\".")
                        QueueStatus.IDLE -> Unit
                    }
                }

                val waitingIds = if (metaSnap.exists()) {
                    (metaSnap.get("waitingIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                } else emptyList()
                val activeDriverId = if (metaSnap.exists()) metaSnap.getString("activeDriverId") else null
                val onTripIds = if (metaSnap.exists()) {
                    (metaSnap.get("onTripIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                } else emptyList()
                val version = if (metaSnap.exists()) metaSnap.getLong("version") ?: 0L else 0L

                if (driver.id in waitingIds || activeDriverId == driver.id || driver.id in onTripIds) {
                    throw IllegalStateException("الركشة ${driver.rickshawNumber} مدرجة بالفعل في دورة حالية.")
                }

                val updatedWaiting = waitingIds + driver.id
                val pos = updatedWaiting.size.toLong()

                if (metaSnap.exists()) {
                    tx.update(
                        metaRef,
                        mapOf(
                            "waitingIds" to updatedWaiting,
                            "version" to (version + 1L),
                            "lastUpdatedBy" to supUid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.set(
                        metaRef,
                        mapOf(
                            "queueScope" to QUEUE_SCOPE_ROUTE_61,
                            "waitingIds" to updatedWaiting,
                            "onTripIds" to onTripIds,
                            "version" to 1L,
                            "lastUpdatedBy" to supUid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (queueSnap.exists()) {
                    val updateMap = mutableMapOf<String, Any>(
                        "driverName" to driver.fullName,
                        "rickshawNumber" to driver.rickshawNumber,
                        "position" to pos,
                        "status" to QueueStatus.WAITING.name,
                        "supervisorId" to supUid,
                        "addedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "activeTripId" to FieldValue.delete()
                    )
                    if (driver.ownerUserId.isNotBlank()) updateMap["ownerUserId"] = driver.ownerUserId
                    tx.update(queueRef, updateMap)
                } else {
                    val createMap = mutableMapOf<String, Any>(
                        "driverId" to driver.id,
                        "driverName" to driver.fullName,
                        "rickshawNumber" to driver.rickshawNumber,
                        "position" to pos,
                        "status" to QueueStatus.WAITING.name,
                        "queueScope" to QUEUE_SCOPE_ROUTE_61,
                        "supervisorId" to supUid,
                        "addedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (driver.ownerUserId.isNotBlank()) createMap["ownerUserId"] = driver.ownerUserId
                    tx.set(queueRef, createMap)
                }

                tx.set(
                    logRef,
                    mapOf(
                        "supervisorId" to supUid,
                        "supervisorName" to supervisor.fullName.ifBlank { "مشرف" },
                        "action" to ActivityAction.ADD_TO_QUEUE.name,
                        "driverId" to driver.id,
                        "driverName" to driver.fullName,
                        "rickshawNumber" to driver.rickshawNumber,
                        "details" to "إضافة الركشة ${driver.rickshawNumber} (${driver.fullName}) إلى الدور في الترتيب #$pos",
                        "supervisorUids" to supUids,
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )

                pos
            }.await()

            Result.success(newPosition)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun callNextRickshaw(supervisor: UserProfile): Result<QueueEntry> {
        val path = "queue_meta/state"
        return try {
            val supUid = requireUserId()
            require(supervisor.parsedRole == UserRole.SUPERVISOR) { "صلاحية مشرف مطلوبة." }

            val supUids = resolveSupervisorUids(supUid)
            val metaRef = db.collection("queue_meta").document("state")
            val notifRef = db.collection("notifications").document()
            val logRef = db.collection("activity_logs").document()

            val calledEntry = db.runTransaction { tx ->
                val metaSnap = tx.get(metaRef)
                if (!metaSnap.exists()) {
                    throw IllegalStateException("لا توجد ركشات في قائمة الانتظار حالياً.")
                }

                val currentActive = metaSnap.getString("activeDriverId")
                if (!currentActive.isNullOrBlank()) {
                    throw IllegalStateException("توجد ركشة نشطة حالياً في انتظار تأكيد المغادرة. الرجاء تأكيد مغادرتها أولاً.")
                }

                val waitingIds = (metaSnap.get("waitingIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?.toMutableList() ?: mutableListOf()
                if (waitingIds.isEmpty()) {
                    throw IllegalStateException("لا توجد ركشات في قائمة الانتظار حالياً.")
                }

                val targetDriverId = waitingIds.removeAt(0)
                val targetRef = db.collection("queue").document(targetDriverId)
                val targetSnap = tx.get(targetRef)
                if (!targetSnap.exists()) {
                    throw IllegalStateException("تعذر العثور على بيانات الركشة الأولى في الدور.")
                }

                val targetStatus = QueueStatus.fromRaw(targetSnap.getString("status"))
                if (targetStatus != QueueStatus.WAITING) {
                    throw IllegalStateException("تم استدعاء هذه الركشة بالفعل بواسطة مشرف آخر.")
                }

                // Read remaining waiting docs inside the transaction before writing
                val remainingSnaps = waitingIds.map { id ->
                    tx.get(db.collection("queue").document(id))
                }

                val targetName = targetSnap.getString("driverName") ?: "سائق"
                val targetRickshaw = targetSnap.getString("rickshawNumber") ?: ""
                val targetOwnerUid = targetSnap.getString("ownerUserId").orEmpty()
                val version = metaSnap.getLong("version") ?: 0L

                // Atomic updates
                tx.update(
                    metaRef,
                    mapOf(
                        "waitingIds" to waitingIds,
                        "activeDriverId" to targetDriverId,
                        "version" to (version + 1L),
                        "lastUpdatedBy" to supUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                tx.update(
                    targetRef,
                    mapOf(
                        "status" to QueueStatus.ACTIVE.name,
                        "position" to 0L,
                        "calledAt" to FieldValue.serverTimestamp(),
                        "supervisorId" to supUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                remainingSnaps.forEachIndexed { idx, snap ->
                    if (snap.exists()) {
                        tx.update(
                            snap.reference,
                            mapOf(
                                "position" to (idx + 1).toLong(),
                                "supervisorId" to supUid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                val notifMap = mutableMapOf<String, Any>(
                    "driverId" to targetDriverId,
                    "title" to TURN_NOTIFICATION_TITLE,
                    "message" to TURN_NOTIFICATION_BODY,
                    "read" to false,
                    "supervisorUids" to supUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                if (targetOwnerUid.isNotBlank()) notifMap["ownerUserId"] = targetOwnerUid
                tx.set(notifRef, notifMap)

                tx.set(
                    logRef,
                    mapOf(
                        "supervisorId" to supUid,
                        "supervisorName" to supervisor.fullName.ifBlank { "مشرف" },
                        "action" to ActivityAction.CALL_NEXT.name,
                        "driverId" to targetDriverId,
                        "driverName" to targetName,
                        "rickshawNumber" to targetRickshaw,
                        "details" to "استدعاء الركشة $targetRickshaw ($targetName) للتحميل",
                        "supervisorUids" to supUids,
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )

                QueueEntry(
                    id = targetDriverId,
                    driverId = targetDriverId,
                    ownerUserId = targetOwnerUid,
                    driverName = targetName,
                    rickshawNumber = targetRickshaw,
                    position = 0L,
                    status = QueueStatus.ACTIVE.name,
                    queueScope = QUEUE_SCOPE_ROUTE_61,
                    supervisorId = supUid
                )
            }.await()

            Result.success(calledEntry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun confirmRickshawDeparture(
        supervisor: UserProfile,
        driverId: String
    ): Result<Unit> {
        val path = "queue/$driverId"
        return try {
            val supUid = requireUserId()
            require(supervisor.parsedRole == UserRole.SUPERVISOR) { "صلاحية مشرف مطلوبة." }

            val supUids = resolveSupervisorUids(supUid)
            val metaRef = db.collection("queue_meta").document("state")
            val queueRef = db.collection("queue").document(driverId)
            val tripRef = db.collection("trips").document()
            val logRef = db.collection("activity_logs").document()

            db.runTransaction { tx ->
                val metaSnap = tx.get(metaRef)
                if (!metaSnap.exists()) {
                    throw IllegalStateException("سجل الدور غير موجود.")
                }
                val activeDriverId = metaSnap.getString("activeDriverId")
                if (activeDriverId != driverId) {
                    throw IllegalStateException("هذه الركشة لم تعد في الحالة النشطة (ربما أكدها مشرف آخر).")
                }

                val queueSnap = tx.get(queueRef)
                if (!queueSnap.exists() || QueueStatus.fromRaw(queueSnap.getString("status")) != QueueStatus.ACTIVE) {
                    throw IllegalStateException("حالة الركشة غير صالحة لتأكيد المغادرة.")
                }

                val driverName = queueSnap.getString("driverName") ?: "سائق"
                val rickshawNumber = queueSnap.getString("rickshawNumber") ?: ""
                val ownerUid = queueSnap.getString("ownerUserId").orEmpty()
                val version = metaSnap.getLong("version") ?: 0L
                val onTripIds = ((metaSnap.get("onTripIds") as? List<*>)
                    ?.mapNotNull { it as? String } ?: emptyList())
                    .plus(driverId)
                    .distinct()

                tx.update(
                    metaRef,
                    mapOf(
                        "activeDriverId" to FieldValue.delete(),
                        "onTripIds" to onTripIds,
                        "version" to (version + 1L),
                        "lastUpdatedBy" to supUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                tx.update(
                    queueRef,
                    mapOf(
                        "status" to QueueStatus.ON_TRIP.name,
                        "position" to 0L,
                        "activeTripId" to tripRef.id,
                        "supervisorId" to supUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val tripMap = mutableMapOf<String, Any>(
                    "driverId" to driverId,
                    "driverName" to driverName,
                    "rickshawNumber" to rickshawNumber,
                    "calledBy" to supUid,
                    "calledByName" to supervisor.fullName.ifBlank { "مشرف" },
                    "status" to TripStatus.ON_TRIP.name,
                    "supervisorUids" to supUids,
                    "departureTime" to FieldValue.serverTimestamp()
                )
                if (ownerUid.isNotBlank()) tripMap["ownerUserId"] = ownerUid
                tx.set(tripRef, tripMap)

                tx.set(
                    logRef,
                    mapOf(
                        "supervisorId" to supUid,
                        "supervisorName" to supervisor.fullName.ifBlank { "مشرف" },
                        "action" to ActivityAction.CONFIRM_DEPARTURE.name,
                        "driverId" to driverId,
                        "driverName" to driverName,
                        "rickshawNumber" to rickshawNumber,
                        "details" to "تأكيد مغادرة الركشة $rickshawNumber ($driverName) في مشوار",
                        "supervisorUids" to supUids,
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun reAddReturningRickshaw(
        supervisor: UserProfile,
        trip: TripRecord
    ): Result<Long> {
        val path = "queue/${trip.driverId}"
        return try {
            val supUid = requireUserId()
            require(supervisor.parsedRole == UserRole.SUPERVISOR) { "صلاحية مشرف مطلوبة." }

            val supUids = resolveSupervisorUids(supUid)
            val metaRef = db.collection("queue_meta").document("state")
            val queueRef = db.collection("queue").document(trip.driverId)
            val tripRef = if (trip.id.isNotBlank()) db.collection("trips").document(trip.id) else null
            val logRef = db.collection("activity_logs").document()

            val newPosition = db.runTransaction { tx ->
                val metaSnap = tx.get(metaRef)
                val queueSnap = tx.get(queueRef)
                val tripSnap = tripRef?.let { tx.get(it) }

                if (!metaSnap.exists() || !queueSnap.exists()) {
                    throw IllegalStateException("سجل الدور غير موجود.")
                }

                if (QueueStatus.fromRaw(queueSnap.getString("status")) != QueueStatus.ON_TRIP) {
                    throw IllegalStateException("هذه الركشة ليست في المشوار حالياً (ربما تمت إعادتها بواسطة مشرف آخر).")
                }

                val waitingIds = (metaSnap.get("waitingIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?.toMutableList() ?: mutableListOf()
                val activeDriverId = metaSnap.getString("activeDriverId")
                val onTripIds = (metaSnap.get("onTripIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?.filter { it != trip.driverId } ?: emptyList()
                val version = metaSnap.getLong("version") ?: 0L

                if (trip.driverId in waitingIds || activeDriverId == trip.driverId) {
                    throw IllegalStateException("الركشة موجودة بالفعل في قائمة الانتظار أو نشطة.")
                }

                waitingIds.add(trip.driverId)
                val pos = waitingIds.size.toLong()

                val driverName = queueSnap.getString("driverName") ?: trip.driverName
                val rickshawNumber = queueSnap.getString("rickshawNumber") ?: trip.rickshawNumber

                tx.update(
                    metaRef,
                    mapOf(
                        "waitingIds" to waitingIds,
                        "onTripIds" to onTripIds,
                        "version" to (version + 1L),
                        "lastUpdatedBy" to supUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                tx.update(
                    queueRef,
                    mapOf(
                        "status" to QueueStatus.WAITING.name,
                        "position" to pos,
                        "returnedAt" to FieldValue.serverTimestamp(),
                        "addedAt" to FieldValue.serverTimestamp(),
                        "supervisorId" to supUid,
                        "activeTripId" to FieldValue.delete(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (tripRef != null && tripSnap != null && tripSnap.exists()) {
                    tx.update(
                        tripRef,
                        mapOf(
                            "status" to TripStatus.COMPLETED.name,
                            "returnTime" to FieldValue.serverTimestamp(),
                            "reAddedBy" to supUid,
                            "reAddedByName" to supervisor.fullName.ifBlank { "مشرف" },
                            "supervisorUids" to supUids
                        )
                    )
                }

                tx.set(
                    logRef,
                    mapOf(
                        "supervisorId" to supUid,
                        "supervisorName" to supervisor.fullName.ifBlank { "مشرف" },
                        "action" to ActivityAction.RE_ADD_TO_QUEUE.name,
                        "driverId" to trip.driverId,
                        "driverName" to driverName,
                        "rickshawNumber" to rickshawNumber,
                        "details" to "إعادة الركشة $rickshawNumber ($driverName) إلى نهاية الدور في الترتيب #$pos",
                        "supervisorUids" to supUids,
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )

                pos
            }.await()

            Result.success(newPosition)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun authorizeSupervisor(
        currentSupervisor: UserProfile,
        supervisorUidInput: String,
        emailInput: String,
        fullNameInput: String
    ): Result<Unit> {
        val path = "supervisors"
        return try {
            val myUid = requireUserId()
            require(isCurrentUserBootstrappedSupervisor()) {
                "إضافة مشرفين جدد متاحة للمشرف الرئيسي فقط."
            }
            val supUid = supervisorUidInput.trim()
            val email = emailInput.trim().lowercase()
            val fullName = fullNameInput.trim()
            require(supUid.length in 6..128) { "الرجاء إدخال معرّف حساب Google (UID) للمشرف." }
            require(email.contains("@")) { "الرجاء إدخال بريد إلكتروني صحيح." }
            require(fullName.length in 2..100) { "الرجاء إدخال اسم المشرف." }

            val existingSups = db.collection("supervisors").get().await()
            if (existingSups.size() >= 3 && existingSups.documents.none { it.id == supUid }) {
                throw IllegalStateException("تم الوصول للحد الأقصى وهو 3 مشرفين معتمدين.")
            }

            val supUids = resolveSupervisorUids(myUid)
            val supRef = db.collection("supervisors").document(supUid)
            val logRef = db.collection("activity_logs").document()

            db.runBatch { batch ->
                batch.set(
                    supRef,
                    mapOf(
                        "supervisorUid" to supUid,
                        "email" to email.take(160),
                        "fullName" to fullName.take(100),
                        "addedBy" to myUid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    logRef,
                    mapOf(
                        "supervisorId" to myUid,
                        "supervisorName" to currentSupervisor.fullName.ifBlank { "مشرف" },
                        "action" to ActivityAction.ADD_SUPERVISOR.name,
                        "driverId" to supUid,
                        "driverName" to fullName,
                        "rickshawNumber" to "SUP",
                        "details" to "اعتماد مشرف جديد: $fullName ($email)".take(400),
                        "supervisorUids" to supUids,
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // endregion

    // region Driver Mutations

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        val path = "notifications/$notificationId"
        return try {
            requireUserId()
            require(notificationId.isNotBlank()) { "معرف الإشعار غير صالح." }
            db.collection("notifications").document(notificationId)
                .update("read", true)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // endregion
}
