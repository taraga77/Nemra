package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.DawrRepository
import com.example.data.UiState
import com.example.data.UserRole
import com.example.data.authStateFlow
import com.example.data.signOutSafely
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.rememberIsOnline
import com.example.ui.screens.ActiveTripsScreen
import com.example.ui.screens.ActivityLogsScreen
import com.example.ui.screens.AddRickshawScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DriverDashboardScreen
import com.example.ui.screens.QueueViewScreen
import com.example.ui.screens.SupervisorDashboardScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_QUEUE = "queue"
const val ROUTE_ADD_RICKSHAW = "add_rickshaw"
const val ROUTE_TRIPS = "trips"
const val ROUTE_LOGS = "logs"

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun AppNavigation() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    if (currentUser == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        val uid = currentUser!!.uid
        key(uid) {
            AuthenticatedDawrApp(currentUserId = uid)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedDawrApp(currentUserId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val isOnline = rememberIsOnline()

    val viewModel: DawrViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                DawrViewModel(DawrRepository(db), currentUserId)
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val queueState by viewModel.queueState.collectAsStateWithLifecycle()
    val queueMeta by viewModel.queueMetaState.collectAsStateWithLifecycle()
    val driversState by viewModel.driversState.collectAsStateWithLifecycle()
    val myDriver by viewModel.myDriverState.collectAsStateWithLifecycle()
    val supervisorTripsState by viewModel.supervisorTripsState.collectAsStateWithLifecycle()
    val myTrips by viewModel.myTripsState.collectAsStateWithLifecycle()
    val myNotifications by viewModel.myNotificationsState.collectAsStateWithLifecycle()
    val activityLogsState by viewModel.activityLogsState.collectAsStateWithLifecycle()
    val supervisors by viewModel.supervisorsState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg.text)
        }
    }

    val handleSignOut = {
        signOutSafely(credentialManager = CredentialManager.create(context), scope = scope)
    }

    when (val pState = profileState) {
        is UiState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_dawr_foreground_1797929295655),
                        contentDescription = "شعار دور 61",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                    CircularProgressIndicator()
                    Text(
                        text = "جاري تحميل حسابك...",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ErrorRetryCard(
                        message = pState.message,
                        onRetry = { viewModel.retryProfile() }
                    )
                    Button(
                        onClick = handleSignOut,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("تسجيل الخروج")
                    }
                }
            }
        }

        is UiState.Success -> {
            val profile = pState.data
            if (!profile.active) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "تم تعطيل هذا الحساب",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "الرجاء مراجعة أحد مشرفي خط 61 لإعادة تفعيل حسابك.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = handleSignOut,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("تسجيل الخروج")
                        }
                    }
                }
                return
            }

            val isSupervisor = profile.parsedRole == UserRole.SUPERVISOR
            val navItems = remember(isSupervisor) {
                if (isSupervisor) {
                    listOf(
                        NavDestinationItem(
                            route = ROUTE_DASHBOARD,
                            label = "لوحة التحكم",
                            selectedIcon = Icons.Filled.Dashboard,
                            unselectedIcon = Icons.Outlined.Dashboard
                        ),
                        NavDestinationItem(
                            route = ROUTE_QUEUE,
                            label = "قائمة الدور",
                            selectedIcon = Icons.AutoMirrored.Filled.FormatListBulleted,
                            unselectedIcon = Icons.AutoMirrored.Outlined.FormatListBulleted
                        ),
                        NavDestinationItem(
                            route = ROUTE_ADD_RICKSHAW,
                            label = "إضافة ركشة",
                            selectedIcon = Icons.Filled.AddCircle,
                            unselectedIcon = Icons.Outlined.AddCircleOutline
                        ),
                        NavDestinationItem(
                            route = ROUTE_TRIPS,
                            label = "في المشوار",
                            selectedIcon = Icons.Filled.DirectionsCar,
                            unselectedIcon = Icons.Outlined.DirectionsCar
                        ),
                        NavDestinationItem(
                            route = ROUTE_LOGS,
                            label = "السجل",
                            selectedIcon = Icons.Filled.History,
                            unselectedIcon = Icons.Outlined.History
                        )
                    )
                } else {
                    listOf(
                        NavDestinationItem(
                            route = ROUTE_DASHBOARD,
                            label = "لوحة التحكم",
                            selectedIcon = Icons.Filled.Dashboard,
                            unselectedIcon = Icons.Outlined.Dashboard
                        ),
                        NavDestinationItem(
                            route = ROUTE_QUEUE,
                            label = "قائمة الدور",
                            selectedIcon = Icons.AutoMirrored.Filled.FormatListBulleted,
                            unselectedIcon = Icons.AutoMirrored.Outlined.FormatListBulleted
                        )
                    )
                }
            }

            val navBackStack by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStack?.destination?.route ?: ROUTE_DASHBOARD

            fun navigateTo(route: String) {
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 680.dp

                Scaffold(
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_dawr_foreground_1797929295655),
                                        contentDescription = "شعار دور 61",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Column {
                                        Text(
                                            text = "دور 61",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            text = if (isSupervisor) "مشرف خط 61" else "حساب سائق",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            },
                            actions = {
                                ConnectionStatusPill(
                                    isOnline = isOnline,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                                IconButton(
                                    onClick = handleSignOut,
                                    modifier = Modifier.testTag("logout_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Logout,
                                        contentDescription = "تسجيل الخروج",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        )
                    },
                    snackbarHost = {
                        SnackbarHost(hostState = snackbarHostState) { data ->
                            Snackbar(
                                snackbarData = data,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                shape = MaterialTheme.shapes.medium
                            )
                        }
                    },
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar(
                                windowInsets = WindowInsets.navigationBars,
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                navItems.forEach { item ->
                                    val selected = currentRoute == item.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTo(item.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = item.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.testTag("nav_${item.route}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                Spacer(modifier = Modifier.height(12.dp))
                                navItems.forEach { item ->
                                    val selected = currentRoute == item.route
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTo(item.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        },
                                        label = { Text(item.label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth()
                                    .widthIn(max = 760.dp)
                            ) {
                                NavHost(
                                    navController = navController,
                                    startDestination = ROUTE_DASHBOARD
                                ) {
                                    composable(ROUTE_DASHBOARD) {
                                        if (isSupervisor) {
                                            SupervisorDashboardScreen(
                                                profile = profile,
                                                queueState = queueState,
                                                queueMeta = queueMeta,
                                                driversState = driversState,
                                                isBusy = isBusy,
                                                onCallNext = { viewModel.callNextRickshaw() },
                                                onConfirmDeparture = { driverId, rickshaw ->
                                                    viewModel.confirmDeparture(driverId, rickshaw)
                                                },
                                                onNavigateAddRickshaw = { navigateTo(ROUTE_ADD_RICKSHAW) },
                                                onNavigateTrips = { navigateTo(ROUTE_TRIPS) },
                                                onNavigateQueue = { navigateTo(ROUTE_QUEUE) },
                                                onNavigateLogs = { navigateTo(ROUTE_LOGS) },
                                                onRetry = { viewModel.retryProfile() }
                                            )
                                        } else {
                                            DriverDashboardScreen(
                                                profile = profile,
                                                myDriver = myDriver,
                                                queueState = queueState,
                                                myTrips = myTrips,
                                                myNotifications = myNotifications,
                                                onMarkNotificationRead = { viewModel.markNotificationRead(it) },
                                                onRetry = { viewModel.retryProfile() },
                                                onShowMessage = { text ->
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar(text)
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    composable(ROUTE_QUEUE) {
                                        QueueViewScreen(
                                            profile = profile,
                                            myDriver = myDriver,
                                            queueState = queueState,
                                            onRetry = { viewModel.retryProfile() }
                                        )
                                    }

                                    composable(ROUTE_ADD_RICKSHAW) {
                                        if (isSupervisor) {
                                            AddRickshawScreen(
                                                driversState = driversState,
                                                queueState = queueState,
                                                isBusy = isBusy,
                                                onRegisterDriver = { name, rickshaw, phone, uid, email, autoAdd, onSuccess ->
                                                    viewModel.registerDriver(name, rickshaw, phone, uid, email, autoAdd, onSuccess)
                                                },
                                                onAddExistingToQueue = { viewModel.addExistingDriverToQueue(it) },
                                                onToggleDriverActive = { viewModel.toggleDriverActive(it) },
                                                onLinkDriverAccount = { drv, uid, email, onSuccess ->
                                                    viewModel.linkDriverAccount(drv, uid, email, onSuccess)
                                                },
                                                onRetry = { viewModel.retryProfile() }
                                            )
                                        } else {
                                            QueueViewScreen(
                                                profile = profile,
                                                myDriver = myDriver,
                                                queueState = queueState,
                                                onRetry = { viewModel.retryProfile() }
                                            )
                                        }
                                    }

                                    composable(ROUTE_TRIPS) {
                                        if (isSupervisor) {
                                            ActiveTripsScreen(
                                                tripsState = supervisorTripsState,
                                                isBusy = isBusy,
                                                onReAddToQueue = { viewModel.reAddReturningRickshaw(it) },
                                                onRetry = { viewModel.retryProfile() }
                                            )
                                        } else {
                                            QueueViewScreen(
                                                profile = profile,
                                                myDriver = myDriver,
                                                queueState = queueState,
                                                onRetry = { viewModel.retryProfile() }
                                            )
                                        }
                                    }

                                    composable(ROUTE_LOGS) {
                                        if (isSupervisor) {
                                            ActivityLogsScreen(
                                                logsState = activityLogsState,
                                                tripsState = supervisorTripsState,
                                                supervisors = supervisors,
                                                isBootstrappedSupervisor = viewModel.isBootstrappedSupervisor,
                                                isBusy = isBusy,
                                                onAuthorizeSupervisor = { uid, email, name, onSuccess ->
                                                    viewModel.authorizeSupervisor(uid, email, name, onSuccess)
                                                },
                                                onRetry = { viewModel.retryProfile() }
                                            )
                                        } else {
                                            QueueViewScreen(
                                                profile = profile,
                                                myDriver = myDriver,
                                                queueState = queueState,
                                                onRetry = { viewModel.retryProfile() }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
