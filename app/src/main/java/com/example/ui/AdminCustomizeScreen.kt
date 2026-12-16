package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.AdChatThread
import com.example.data.SocialAndAdsRepository
import com.example.data.UiState
import com.example.media.VideoProcessor
import com.example.media.VideoStorage
import com.example.ui.theme.EmeraldAccent
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminCustomizeScreen(
    viewModel: SocialAndAdsViewModel,
    onBack: () -> Unit
) {
    val isUnlocked by viewModel.isAdminUnlocked.collectAsStateWithLifecycle()
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
    val isProcessingVideo by viewModel.isProcessingAdVideo.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedThread by remember { mutableStateOf<AdChatThread?>(null) }

    BackHandler {
        if (selectedThread != null) {
            selectedThread = null
        } else {
            onBack()
        }
    }

    LaunchedEffect(feedback) {
        val msg = feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    if (isUnlocked && selectedThread != null) {
        val activeThread = selectedThread!!
        AdminAdChatDetail(
            thread = activeThread,
            viewModel = viewModel,
            isProcessingVideo = isProcessingVideo,
            onBack = { selectedThread = null }
        )
        return
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("admin_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.detail_back)
                        )
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.customize_admin_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                },
                actions = {
                    if (isUnlocked) {
                        IconButton(
                            onClick = { viewModel.lockAdminCustomize() },
                            modifier = Modifier.testTag("admin_lock_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "প্যানেল লক করুন"
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            if (!isUnlocked) {
                AdminPasswordGate(viewModel = viewModel)
            } else {
                AdminDashboardContent(
                    viewModel = viewModel,
                    onOpenThread = { selectedThread = it }
                )
            }
        }
    }
}

@Composable
private fun AdminPasswordGate(viewModel: SocialAndAdsViewModel) {
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isConfigured by remember { mutableStateOf<Boolean?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var isChecking by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel.isAdminUser) {
        if (viewModel.isAdminUser) {
            isConfigured = viewModel.isAdminPasswordConfigured()
        }
    }

    Column(
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .widthIn(max = 460.dp)
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(22.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.LockOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.admin_password_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                if (!viewModel.isAdminUser) {
                    Text(
                        text = "এই কাস্টমাইজ ও বিজ্ঞাপন ম্যানেজমেন্ট প্যানেল শুধুমাত্র অ্যাডমিন জিমেইল (${SocialAndAdsRepository.ADMIN_EMAIL}) অ্যাকাউন্টের জন্য সংরক্ষিত। অনুগ্রহ করে অ্যাডমিন জিমেইল দিয়ে লগইন করুন।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text(
                        text = when (isConfigured) {
                            false -> "প্রথমবার ব্যবহারের জন্য কমপক্ষে ৪ অক্ষরের একটি কাস্টমাইজ পাসওয়ার্ড সেট করুন।"
                            else -> "সকল বিজ্ঞাপন পরিচালনা এবং যে কারো সাথে চ্যাট করতে আপনার কাস্টমাইজ পাসওয়ার্ড দিন।"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            errorText = null
                        },
                        label = { Text(stringResource(R.string.admin_password_hint)) },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "পাসওয়ার্ড দেখুন"
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_password_input")
                    )

                    if (errorText != null) {
                        Text(
                            text = errorText!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Button(
                        onClick = {
                            isChecking = true
                            errorText = null
                            viewModel.unlockAdminCustomize(password) { ok, err ->
                                isChecking = false
                                if (!ok) errorText = err
                            }
                        },
                        enabled = !isChecking && password.trim().length >= 4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("admin_unlock_button")
                    ) {
                        Text(
                            text = if (isChecking) "যাচাই হচ্ছে…" else stringResource(R.string.admin_unlock),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminDashboardContent(
    viewModel: SocialAndAdsViewModel,
    onOpenThread: (AdChatThread) -> Unit
) {
    val context = LocalContext.current
    val allAdsFlow = remember { viewModel.observeAdminAdRequests() }
    val allChatsFlow = remember { viewModel.observeAdminAdChats() }

    val allAdsState by allAdsFlow.collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val allChatsState by allChatsFlow.collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val customizeConfig by viewModel.customizePublicState.collectAsStateWithLifecycle()

    var tabIndex by remember { mutableIntStateOf(0) }
    var previewFile by remember { mutableStateOf<File?>(null) }

    previewFile?.let { file ->
        LocalChatVideoDialog(file = file, onDismiss = { previewFile = null })
    }

    Column(
        modifier = Modifier
            .widthIn(max = 840.dp)
            .fillMaxSize()
    ) {
        TabRow(selectedTabIndex = tabIndex) {
            Tab(
                selected = tabIndex == 0,
                onClick = { tabIndex = 0 },
                text = { Text("অ্যাডস ও চ্যাট") },
                modifier = Modifier.testTag("admin_tab_ads_chat")
            )
            Tab(
                selected = tabIndex == 1,
                onClick = { tabIndex = 1 },
                text = { Text("অ্যাপ কাস্টমাইজ") },
                modifier = Modifier.testTag("admin_tab_settings")
            )
        }

        if (tabIndex == 0) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "admin_chats_header") {
                    Text(
                        text = "বিজ্ঞাপনদাতাদের সাথে চ্যাট (${(allChatsState as? UiState.Success)?.data?.size ?: 0})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                when (val chats = allChatsState) {
                    is UiState.Loading -> {
                        item(key = "admin_chats_loading") { CircularProgressIndicator() }
                    }

                    is UiState.Error -> {
                        item(key = "admin_chats_err") {
                            Text(chats.message, color = MaterialTheme.colorScheme.error)
                        }
                    }

                    is UiState.Success -> {
                        if (chats.data.isEmpty()) {
                            item(key = "admin_chats_empty") {
                                Text(
                                    text = "এখনো কেউ অ্যাডস চ্যাটে মেসেজ দেয়নি।",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(chats.data, key = { "thread_${it.id}" }) { thread ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { onOpenThread(thread) }
                                        .testTag("admin_ad_thread_${thread.id}")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(14.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Forum,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${thread.advertiserName} • ${thread.adTitle}",
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = thread.lastMessage,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = "চ্যাট খুলুন",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "admin_ads_header") {
                    Text(
                        text = "সকল বিজ্ঞাপনের আবেদন",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                when (val ads = allAdsState) {
                    is UiState.Loading -> {
                        item(key = "admin_ads_loading") { CircularProgressIndicator() }
                    }

                    is UiState.Error -> {
                        item(key = "admin_ads_err") {
                            Text(ads.message, color = MaterialTheme.colorScheme.error)
                        }
                    }

                    is UiState.Success -> {
                        if (ads.data.isEmpty()) {
                            item(key = "admin_ads_empty") {
                                Text(
                                    text = "কোনো বিজ্ঞাপন আবেদন নেই।",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(ads.data, key = { "ad_${it.id}" }) { ad ->
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AdRequestCard(
                                        ad = ad,
                                        showStatusBadge = true,
                                        onPlayVideo = { fileName ->
                                            val file = VideoStorage.getVideoFile(context, fileName)
                                            if (file.exists() && file.length() > 0L) previewFile = file
                                        }
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { viewModel.updateAdStatus(ad.id, "approved") },
                                            enabled = ad.status != "approved",
                                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("admin_approve_${ad.id}")
                                        ) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("অনুমোদন")
                                        }
                                        OutlinedButton(
                                            onClick = { viewModel.updateAdStatus(ad.id, "rejected") },
                                            enabled = ad.status != "rejected",
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("admin_reject_${ad.id}")
                                        ) {
                                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("বাতিল")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                onOpenThread(
                                                    AdChatThread(
                                                        id = ad.advertiserId,
                                                        advertiserId = ad.advertiserId,
                                                        advertiserName = ad.advertiserName,
                                                        adTitle = ad.title
                                                    )
                                                )
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("admin_chat_user_${ad.id}")
                                        ) {
                                            Text("চ্যাট")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // App Customize Settings Tab
            var bannerDraft by remember(customizeConfig.featuredBannerText) {
                mutableStateOf(customizeConfig.featuredBannerText)
            }
            var adsEnabledDraft by remember(customizeConfig.adsEnabled) {
                mutableStateOf(customizeConfig.adsEnabled)
            }
            var newPassword by remember { mutableStateOf("") }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "customize_public_card") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = "হোম ফিড ও বিজ্ঞাপন কাস্টমাইজেশন",
                                style = MaterialTheme.typography.titleMedium
                            )
                            OutlinedTextField(
                                value = bannerDraft,
                                onValueChange = { if (it.length <= 140) bannerDraft = it },
                                label = { Text("ফিচার্ড ঘোষণা / ব্যানার টেক্সট") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_banner_input")
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "হোম ফিডে অনুমোদিত বিজ্ঞাপন দেখান",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Switch(
                                    checked = adsEnabledDraft,
                                    onCheckedChange = { adsEnabledDraft = it },
                                    modifier = Modifier.testTag("admin_ads_enabled_switch")
                                )
                            }
                            Button(
                                onClick = {
                                    viewModel.updateCustomizePublic(bannerDraft, adsEnabledDraft)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("admin_save_customize_button")
                            ) {
                                Text("কাস্টমাইজেশন সেভ করুন")
                            }
                        }
                    }
                }

                item(key = "change_password_card") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = "কাস্টমাইজ পাসওয়ার্ড পরিবর্তন করুন",
                                style = MaterialTheme.typography.titleMedium
                            )
                            OutlinedTextField(
                                value = newPassword,
                                onValueChange = { newPassword = it },
                                label = { Text("নতুন পাসওয়ার্ড (কমপক্ষে ৪ অক্ষর)") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_new_password_input")
                            )
                            OutlinedButton(
                                onClick = {
                                    viewModel.updateAdminPassword(newPassword)
                                    newPassword = ""
                                },
                                enabled = newPassword.trim().length >= 4,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("admin_update_password_button")
                            ) {
                                Text("পাসওয়ার্ড আপডেট করুন")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminAdChatDetail(
    thread: AdChatThread,
    viewModel: SocialAndAdsViewModel,
    isProcessingVideo: Boolean,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val processor = remember(context) { VideoProcessor(context) }
    val messagesFlow = remember(thread.id) { viewModel.observeAdChatMessages(thread.id) }
    val messagesState by messagesFlow.collectAsStateWithLifecycle(initialValue = UiState.Loading)

    var draft by remember { mutableStateOf("") }
    var previewFile by remember { mutableStateOf<File?>(null) }
    val listState = rememberLazyListState()

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.sendAdMessage(
                threadId = thread.id,
                advertiserId = thread.advertiserId,
                advertiserName = thread.advertiserName,
                adTitle = thread.adTitle,
                text = "অ্যাডমিন থেকে ভিডিও পাঠানো হয়েছে",
                fromAdmin = true,
                videoUri = uri,
                processor = processor
            )
        }
    }

    previewFile?.let { file ->
        LocalChatVideoDialog(file = file, onDismiss = { previewFile = null })
    }

    val messages = (messagesState as? UiState.Success)?.data ?: emptyList()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.detail_back))
                    }
                },
                title = {
                    Column {
                        Text(
                            text = thread.advertiserName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = thread.adTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            if (isProcessingVideo) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            when (messagesState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                is UiState.Error -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        Text((messagesState as UiState.Error).message, color = MaterialTheme.colorScheme.error)
                    }
                }

                is UiState.Success -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            AdChatMessageBubble(
                                message = msg,
                                isMine = msg.fromAdmin,
                                onPlayVideo = { fileName ->
                                    val file = VideoStorage.getVideoFile(context, fileName)
                                    if (file.exists() && file.length() > 0L) previewFile = file
                                }
                            )
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    IconButton(
                        onClick = {
                            videoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        enabled = !isProcessingVideo
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoFile,
                            contentDescription = stringResource(R.string.chat_send_video),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }

                    OutlinedTextField(
                        value = draft,
                        onValueChange = { if (it.length <= 1000) draft = it },
                        placeholder = { Text("উত্তর লিখুন…") },
                        maxLines = 3,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_chat_reply_input")
                    )

                    IconButton(
                        onClick = {
                            viewModel.sendAdMessage(
                                threadId = thread.id,
                                advertiserId = thread.advertiserId,
                                advertiserName = thread.advertiserName,
                                adTitle = thread.adTitle,
                                text = draft,
                                fromAdmin = true,
                                onSent = { draft = "" }
                            )
                        },
                        enabled = draft.isNotBlank(),
                        modifier = Modifier.testTag("admin_chat_reply_send")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "পাঠান",
                            tint = if (draft.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
