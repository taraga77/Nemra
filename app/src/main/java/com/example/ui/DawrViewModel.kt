package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActivityLog
import com.example.data.BOOTSTRAPPED_SUPERVISOR_EMAIL
import com.example.data.DawrRepository
import com.example.data.DriverRecord
import com.example.data.NotificationRecord
import com.example.data.QueueEntry
import com.example.data.QueueMeta
import com.example.data.SupervisorRecord
import com.example.data.TripRecord
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.UserRole
import com.example.data.toArabicErrorMessage
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UiMessage(
    val text: String,
    val isError: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class DawrViewModel(
    private val repository: DawrRepository,
    val currentUserId: String
) : ViewModel() {

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _profileState = MutableStateFlow<UiState<UserProfile>>(UiState.Loading)
    val profileState: StateFlow<UiState<UserProfile>> = _profileState.asStateFlow()

    val isBootstrappedSupervisor: Boolean
        get() {
            val u = Firebase.auth.currentUser ?: return false
            return u.isEmailVerified && u.email?.equals(BOOTSTRAPPED_SUPERVISOR_EMAIL, ignoreCase = true) == true
        }

    init {
        bootstrapProfile()
    }

    private fun bootstrapProfile() {
        viewModelScope.launch {
            _profileState.value = UiState.Loading
            val ensured = repository.ensureCurrentUserProfile()
            if (ensured.isFailure) {
                val err = ensured.exceptionOrNull() ?: Exception("تعذر تحميل الحساب")
                _profileState.value = UiState.Error(toArabicErrorMessage(err, "تعذر تحميل ملف الحساب."))
                return@launch
            }

            repository.observeUserProfile(currentUserId)
                .map<UserProfile?, UiState<UserProfile>> { profile ->
                    if (profile == null) UiState.Error("ملف الحساب غير موجود.")
                    else UiState.Success(profile)
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    val root = fsError ?: error
                    Log.w(TAG, "Profile stream error", root)
                    emit(UiState.Error(toArabicErrorMessage(root, "تعذر مزامنة ملف الحساب.")))
                }
                .collect { state ->
                    _profileState.value = state
                }
        }
    }

    val queueState: StateFlow<UiState<List<QueueEntry>>> = repository.observeQueue(currentUserId)
        .map<List<QueueEntry>, UiState<List<QueueEntry>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Queue stream error", root)
            emit(UiState.Error(toArabicErrorMessage(root, "تعذر تحميل قائمة الدور.")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    val queueMetaState: StateFlow<QueueMeta?> = repository.observeQueueMeta(currentUserId)
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            Log.w(TAG, "QueueMeta stream error", fsError ?: error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val driversState: StateFlow<UiState<List<DriverRecord>>> = _profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile?.parsedRole == UserRole.SUPERVISOR) {
                repository.observeDriversForSupervisor(currentUserId)
                    .map<List<DriverRecord>, UiState<List<DriverRecord>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsError = unwrapFirestoreError(error)
                        if (fsError == null && error is CancellationException) throw error
                        emit(UiState.Error(toArabicErrorMessage(fsError ?: error, "تعذر تحميل قائمة السائقين.")))
                    }
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    val myDriverState: StateFlow<DriverRecord?> = _profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile != null && profile.parsedRole == UserRole.DRIVER) {
                repository.observeMyDriverRecord(currentUserId)
                    .catch { error ->
                        val fsError = unwrapFirestoreError(error)
                        if (fsError == null && error is CancellationException) throw error
                        emit(null)
                    }
            } else {
                flowOf(null)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val supervisorTripsState: StateFlow<UiState<List<TripRecord>>> = _profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile?.parsedRole == UserRole.SUPERVISOR) {
                repository.observeTripsForSupervisor(currentUserId)
                    .map<List<TripRecord>, UiState<List<TripRecord>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsError = unwrapFirestoreError(error)
                        if (fsError == null && error is CancellationException) throw error
                        emit(UiState.Error(toArabicErrorMessage(fsError ?: error, "تعذر تحميل سجل المشاوير.")))
                    }
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    val myTripsState: StateFlow<List<TripRecord>> = _profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile != null && profile.parsedRole == UserRole.DRIVER) {
                repository.observeMyTrips(currentUserId)
                    .catch { error ->
                        val fsError = unwrapFirestoreError(error)
                        if (fsError == null && error is CancellationException) throw error
                        emit(emptyList())
                    }
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val myNotificationsState: StateFlow<List<NotificationRecord>> = _profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile != null && profile.parsedRole == UserRole.DRIVER) {
                repository.observeMyNotifications(currentUserId)
                    .catch { error ->
                        val fsError = unwrapFirestoreError(error)
                        if (fsError == null && error is CancellationException) throw error
                        emit(emptyList())
                    }
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    val activityLogsState: StateFlow<UiState<List<ActivityLog>>> = _profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile?.parsedRole == UserRole.SUPERVISOR) {
                repository.observeActivityLogs(currentUserId)
                    .map<List<ActivityLog>, UiState<List<ActivityLog>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsError = unwrapFirestoreError(error)
                        if (fsError == null && error is CancellationException) throw error
                        emit(UiState.Error(toArabicErrorMessage(fsError ?: error, "تعذر تحميل سجل العمليات.")))
                    }
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), UiState.Loading)

    val supervisorsState: StateFlow<List<SupervisorRecord>> = _profileState
        .flatMapLatest { state ->
            val profile = (state as? UiState.Success)?.data
            if (profile?.parsedRole == UserRole.SUPERVISOR && isBootstrappedSupervisor) {
                repository.observeSupervisorsList(currentUserId)
                    .catch { error ->
                        val fsError = unwrapFirestoreError(error)
                        if (fsError == null && error is CancellationException) throw error
                        emit(emptyList())
                    }
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyList())

    // Actions
    fun retryProfile() {
        bootstrapProfile()
    }

    private fun currentProfileOrNull(): UserProfile? =
        (_profileState.value as? UiState.Success)?.data

    private fun launchAction(block: suspend (UserProfile) -> Unit) {
        if (_isBusy.value) return
        val profile = currentProfileOrNull()
        if (profile == null) {
            _messages.tryEmit(UiMessage("جاري تحميل بيانات الحساب، انتظر لحظة.", isError = true))
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                block(profile)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun registerDriver(
        fullName: String,
        rickshawNumber: String,
        phoneNumber: String,
        ownerUserId: String,
        ownerEmail: String,
        addToQueue: Boolean,
        onSuccess: () -> Unit = {}
    ) = launchAction { profile ->
        val res = repository.registerDriver(
            supervisor = profile,
            fullNameInput = fullName,
            rickshawInput = rickshawNumber,
            phoneInput = phoneNumber,
            ownerUserIdInput = ownerUserId,
            ownerEmailInput = ownerEmail,
            addToQueue = addToQueue
        )
        res.onSuccess {
            val msg = if (addToQueue) {
                "تم تسجيل السائق $fullName وإضافة الركشة إلى الدور بنجاح."
            } else {
                "تم تسجيل السائق $fullName بنجاح."
            }
            _messages.tryEmit(UiMessage(msg))
            onSuccess()
        }.onFailure { err ->
            _messages.tryEmit(UiMessage(toArabicErrorMessage(err, "تعذر تسجيل السائق."), isError = true))
        }
    }

    fun addExistingDriverToQueue(driver: DriverRecord, onSuccess: () -> Unit = {}) = launchAction { profile ->
        val res = repository.addExistingDriverToQueue(profile, driver)
        res.onSuccess { pos ->
            _messages.tryEmit(UiMessage("تمت إضافة الركشة ${driver.rickshawNumber} إلى الدور في الترتيب #$pos."))
            onSuccess()
        }.onFailure { err ->
            _messages.tryEmit(UiMessage(toArabicErrorMessage(err, "تعذر إضافة الركشة إلى الدور."), isError = true))
        }
    }

    fun toggleDriverActive(driver: DriverRecord) = launchAction { profile ->
        val next = !driver.active
        val res = repository.toggleDriverActive(profile, driver, next)
        res.onSuccess {
            _messages.tryEmit(
                UiMessage(
                    if (next) "تم تفعيل حساب السائق ${driver.fullName}."
                    else "تم تعطيل حساب السائق ${driver.fullName}."
                )
            )
        }.onFailure { err ->
            _messages.tryEmit(UiMessage(toArabicErrorMessage(err, "تعذر تحديث حالة الحساب."), isError = true))
        }
    }

    fun linkDriverAccount(
        driver: DriverRecord,
        ownerUserId: String,
        ownerEmail: String,
        onSuccess: () -> Unit = {}
    ) = launchAction { profile ->
        val res = repository.linkDriverAccount(profile, driver, ownerUserId, ownerEmail)
        res.onSuccess {
            _messages.tryEmit(UiMessage("تم ربط حساب السائق ${driver.fullName} بنجاح."))
            onSuccess()
        }.onFailure { err ->
            _messages.tryEmit(UiMessage(toArabicErrorMessage(err, "تعذر ربط حساب السائق."), isError = true))
        }
    }

    fun callNextRickshaw(onSuccess: () -> Unit = {}) = launchAction { profile ->
        val res = repository.callNextRickshaw(profile)
        res.onSuccess { called ->
            _messages.tryEmit(
                UiMessage("تم استدعاء الركشة ${called.rickshawNumber} (${called.driverName}) وإرسال التنبيه للسائق.")
            )
            onSuccess()
        }.onFailure { err ->
            _messages.tryEmit(UiMessage(toArabicErrorMessage(err, "تعذر استدعاء الركشة التالية."), isError = true))
        }
    }

    fun confirmDeparture(driverId: String, rickshawNumber: String, onSuccess: () -> Unit = {}) = launchAction { profile ->
        val res = repository.confirmRickshawDeparture(profile, driverId)
        res.onSuccess {
            _messages.tryEmit(UiMessage("تم تأكيد مغادرة الركشة $rickshawNumber وانتقالها إلى المشوار."))
            onSuccess()
        }.onFailure { err ->
            _messages.tryEmit(UiMessage(toArabicErrorMessage(err, "تعذر تأكيد المغادرة."), isError = true))
        }
    }

    fun reAddReturningRickshaw(trip: TripRecord, onSuccess: () -> Unit = {}) = launchAction { profile ->
        val res = repository.reAddReturningRickshaw(profile, trip)
        res.onSuccess { newPos ->
            _messages.tryEmit(
                UiMessage("تمت إعادة الركشة ${trip.rickshawNumber} إلى نهاية الدور (الترتيب #$newPos).")
            )
            onSuccess()
        }.onFailure { err ->
            _messages.tryEmit(UiMessage(toArabicErrorMessage(err, "تعذر إعادة الركشة إلى الدور."), isError = true))
        }
    }

    fun authorizeSupervisor(
        supervisorUid: String,
        email: String,
        fullName: String,
        onSuccess: () -> Unit = {}
    ) = launchAction { profile ->
        val res = repository.authorizeSupervisor(profile, supervisorUid, email, fullName)
        res.onSuccess {
            _messages.tryEmit(UiMessage("تم اعتماد المشرف $fullName بنجاح."))
            onSuccess()
        }.onFailure { err ->
            _messages.tryEmit(UiMessage(toArabicErrorMessage(err, "تعذر إضافة المشرف."), isError = true))
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            repository.markNotificationRead(notificationId)
        }
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private companion object {
        const val TAG = "DawrViewModel"
        const val STOP_TIMEOUT = 5000L
    }
}
