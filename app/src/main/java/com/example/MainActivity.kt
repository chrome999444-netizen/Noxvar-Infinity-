package com.example

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthScreen
import com.example.auth.authStateFlow
import com.example.auth.signOutUser
import com.example.data.CallSession
import com.example.data.SocialAndAdsRepository
import com.example.data.UiState
import com.example.data.VideoRepository
import com.example.ui.AdminCustomizeScreen
import com.example.ui.AdsScreen
import com.example.ui.CallScreen
import com.example.ui.ChatScreen
import com.example.ui.HomeScreen
import com.example.ui.SocialAndAdsViewModel
import com.example.ui.UploadScreen
import com.example.ui.VideoDetailScreen
import com.example.ui.VideoHubViewModel
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.VideoHubTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

sealed interface AppDestination {
    data object Home : AppDestination
    data object Chat : AppDestination
    data object Ads : AppDestination
    data object Upload : AppDestination
    data class Detail(val videoId: String) : AppDestination
    data class ActiveCall(val callId: String) : AppDestination
    data object AdminCustomize : AppDestination
}

class MainActivity : ComponentActivity() {
    private val isInPipModeState = mutableStateOf(false)
    private var isPipEligible: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val inPip by isInPipModeState
            VideoHubTheme(darkTheme = true) {
                AppContent(
                    isInPipMode = inPip,
                    onEnterPip = { enterPipDisplayMode() },
                    onPipEligibleChanged = { eligible -> isPipEligible = eligible }
                )
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState.value = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isPipEligible) {
            enterPipDisplayMode()
        }
    }

    private fun enterPipDisplayMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
fun AppContent(
    isInPipMode: Boolean = false,
    onEnterPip: () -> Unit = {},
    onPipEligibleChanged: (Boolean) -> Unit = {}
) {
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    var authTrigger by remember { mutableStateOf(0) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { authTrigger++ }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        LaunchedEffect(Unit) { onPipEligibleChanged(false) }
        AuthScreen(onAuthSuccess = { authTrigger++ })
    } else {
        val uid = user.uid
        val displayName = user.displayName?.takeIf { it.isNotBlank() }
            ?: user.phoneNumber?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
            ?: "ব্যবহারকারী"

        key(uid) {
            AuthenticatedVideoHub(
                currentUserId = uid,
                currentUserName = displayName,
                isInPipMode = isInPipMode,
                onEnterPip = onEnterPip,
                onPipEligibleChanged = onPipEligibleChanged
            )
        }
    }
}

@Composable
private fun AuthenticatedVideoHub(
    currentUserId: String,
    currentUserName: String,
    isInPipMode: Boolean,
    onEnterPip: () -> Unit,
    onPipEligibleChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val videoViewModel: VideoHubViewModel = viewModel(
        key = "video_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                VideoHubViewModel(
                    repository = VideoRepository(db),
                    currentUserId = currentUserId,
                    currentUserName = currentUserName
                )
            }
        }
    )

    val socialViewModel: SocialAndAdsViewModel = viewModel(
        key = "social_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                SocialAndAdsViewModel(
                    repository = SocialAndAdsRepository(db),
                    currentUserId = currentUserId,
                    currentUserName = currentUserName
                )
            }
        }
    )

    var destination by remember(currentUserId) {
        mutableStateOf<AppDestination>(AppDestination.Home)
    }
    var previousPrimaryTab by remember(currentUserId) {
        mutableStateOf<AppDestination>(AppDestination.Home)
    }
    var isChatDetailOpen by remember(currentUserId) { mutableStateOf(false) }

    val activeCalls by socialViewModel.activeCallsState.collectAsStateWithLifecycle()
    val customizeConfig by socialViewModel.customizePublicState.collectAsStateWithLifecycle()
    val approvedAdsState by socialViewModel.approvedAdsState.collectAsStateWithLifecycle()
    val approvedAds = (approvedAdsState as? UiState.Success)?.data ?: emptyList()

    LaunchedEffect(destination) {
        if (destination is AppDestination.Home || destination is AppDestination.Chat || destination is AppDestination.Ads) {
            previousPrimaryTab = destination
        }
        onPipEligibleChanged(
            destination is AppDestination.Detail || destination is AppDestination.ActiveCall
        )
    }

    val incomingRingingCall = remember(activeCalls, destination) {
        val currentCallId = (destination as? AppDestination.ActiveCall)?.callId
        activeCalls.firstOrNull {
            it.calleeId == currentUserId &&
                it.status == "ringing" &&
                it.id != currentCallId
        }
    }

    val showBottomBar = !isInPipMode &&
        !isChatDetailOpen &&
        (destination is AppDestination.Home || destination is AppDestination.Chat || destination is AppDestination.Ads)

    val performSignOut: () -> Unit = {
        signOutUser(
            credentialManager = credentialManager,
            scope = scope
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        NavigationBarItem(
                            selected = destination is AppDestination.Home,
                            onClick = { destination = AppDestination.Home },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.VideoLibrary,
                                    contentDescription = stringResource(R.string.nav_videos)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_videos)) },
                            modifier = Modifier.testTag("nav_videos_tab")
                        )
                        NavigationBarItem(
                            selected = destination is AppDestination.Chat,
                            onClick = { destination = AppDestination.Chat },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Forum,
                                    contentDescription = stringResource(R.string.nav_chat)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_chat)) },
                            modifier = Modifier.testTag("nav_chat_tab")
                        )
                        NavigationBarItem(
                            selected = destination is AppDestination.Ads,
                            onClick = { destination = AppDestination.Ads },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Campaign,
                                    contentDescription = stringResource(R.string.nav_ads)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_ads)) },
                            modifier = Modifier.testTag("nav_ads_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Crossfade(
                targetState = destination,
                label = "destination_transition",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) { current ->
                when (current) {
                    is AppDestination.Home -> {
                        HomeScreen(
                            viewModel = videoViewModel,
                            customizeConfig = customizeConfig,
                            approvedAds = approvedAds,
                            onOpenUpload = { destination = AppDestination.Upload },
                            onOpenVideo = { videoId -> destination = AppDestination.Detail(videoId) },
                            onOpenAds = { destination = AppDestination.Ads },
                            onOpenCustomize = { destination = AppDestination.AdminCustomize },
                            onSignOut = performSignOut
                        )
                    }

                    is AppDestination.Chat -> {
                        ChatScreen(
                            viewModel = socialViewModel,
                            onOpenCall = { callId -> destination = AppDestination.ActiveCall(callId) },
                            onOpenCustomize = { destination = AppDestination.AdminCustomize },
                            onSignOut = performSignOut,
                            onInDetailChanged = { isChatDetailOpen = it }
                        )
                    }

                    is AppDestination.Ads -> {
                        AdsScreen(
                            viewModel = socialViewModel,
                            onOpenCustomize = { destination = AppDestination.AdminCustomize },
                            onSignOut = performSignOut
                        )
                    }

                    is AppDestination.Upload -> {
                        UploadScreen(
                            viewModel = videoViewModel,
                            onBack = { destination = AppDestination.Home },
                            onVideoPublished = { videoId ->
                                destination = AppDestination.Detail(videoId)
                            }
                        )
                    }

                    is AppDestination.Detail -> {
                        VideoDetailScreen(
                            videoId = current.videoId,
                            viewModel = videoViewModel,
                            isInPipMode = isInPipMode,
                            onEnterPip = onEnterPip,
                            onBack = { destination = AppDestination.Home }
                        )
                    }

                    is AppDestination.ActiveCall -> {
                        CallScreen(
                            callId = current.callId,
                            viewModel = socialViewModel,
                            isInPipMode = isInPipMode,
                            onEnterPip = onEnterPip,
                            onClose = { destination = AppDestination.Chat }
                        )
                    }

                    is AppDestination.AdminCustomize -> {
                        AdminCustomizeScreen(
                            viewModel = socialViewModel,
                            onBack = { destination = previousPrimaryTab }
                        )
                    }
                }
            }
        }

        // Global Incoming Call Floating Overlay when not already in CallScreen
        if (incomingRingingCall != null && !isInPipMode) {
            GlobalIncomingCallCard(
                call = incomingRingingCall,
                onAccept = {
                    socialViewModel.updateCallStatus(incomingRingingCall.id, "connected")
                    destination = AppDestination.ActiveCall(incomingRingingCall.id)
                },
                onDecline = {
                    socialViewModel.updateCallStatus(incomingRingingCall.id, "declined")
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }
}

@Composable
private fun GlobalIncomingCallCard(
    call: CallSession,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = EmeraldContainer,
        shadowElevation = 10.dp,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (call.callType == "video") Icons.Rounded.Videocam else Icons.Rounded.Call,
                    contentDescription = null,
                    tint = EmeraldAccent,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${call.callerName} কল করছেন",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (call.callType == "video") "ইনকামিং ভিডিও কল" else "ইনকামিং অডিও কল",
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldAccent
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onAccept,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("global_accept_call")
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.call_accept))
                }
                Button(
                    onClick = onDecline,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("global_decline_call")
                ) {
                    Icon(Icons.Rounded.CallEnd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.call_decline))
                }
            }
        }
    }
}
