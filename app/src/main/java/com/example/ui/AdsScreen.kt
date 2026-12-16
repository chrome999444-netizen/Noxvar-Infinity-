package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoFile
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.AdChatMessage
import com.example.data.AdRequest
import com.example.data.UiState
import com.example.media.VideoProcessor
import com.example.media.VideoStorage
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.SkyCyan
import com.example.ui.theme.SkyCyanContainer
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdsScreen(
    viewModel: SocialAndAdsViewModel,
    onOpenCustomize: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val processor = remember(context) { VideoProcessor(context) }

    val approvedAdsState by viewModel.approvedAdsState.collectAsStateWithLifecycle()
    val myAdRequestsState by viewModel.myAdRequestsState.collectAsStateWithLifecycle()
    val isProcessingVideo by viewModel.isProcessingAdVideo.collectAsStateWithLifecycle()
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var previewFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(feedback) {
        val msg = feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    previewFile?.let { file ->
        LocalChatVideoDialog(file = file, onDismiss = { previewFile = null })
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Text(
                        text = stringResource(R.string.ads_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    IconButton(
                        onClick = onOpenCustomize,
                        modifier = Modifier.testTag("customize_admin_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.customize_admin_title),
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("ads_sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = stringResource(R.string.sign_out),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.widthIn(max = 840.dp)
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("বিজ্ঞাপন দেখুন") },
                    modifier = Modifier.testTag("ads_tab_showcase")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.ads_submit_cta)) },
                    modifier = Modifier.testTag("ads_tab_submit")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("অ্যাডমিন চ্যাট") },
                    modifier = Modifier.testTag("ads_tab_chat")
                )
            }

            if (isProcessingVideo) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Box(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (selectedTab) {
                    0 -> ApprovedAdsShowcaseTab(
                        approvedAdsState = approvedAdsState,
                        onOpenSubmit = { selectedTab = 1 },
                        onOpenOwnerChat = { selectedTab = 2 },
                        onPlayVideo = { fileName ->
                            val file = VideoStorage.getVideoFile(context, fileName)
                            if (file.exists() && file.length() > 0L) previewFile = file
                        }
                    )

                    1 -> SubmitAdAndRequestsTab(
                        myAdRequestsState = myAdRequestsState,
                        isSubmitting = isProcessingVideo,
                        processor = processor,
                        viewModel = viewModel,
                        onSubmitted = { selectedTab = 2 },
                        onPlayVideo = { fileName ->
                            val file = VideoStorage.getVideoFile(context, fileName)
                            if (file.exists() && file.length() > 0L) previewFile = file
                        }
                    )

                    else -> OwnerAdChatTab(
                        viewModel = viewModel,
                        processor = processor,
                        isProcessingVideo = isProcessingVideo,
                        onPlayVideo = { fileName ->
                            val file = VideoStorage.getVideoFile(context, fileName)
                            if (file.exists() && file.length() > 0L) previewFile = file
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ApprovedAdsShowcaseTab(
    approvedAdsState: UiState<List<AdRequest>>,
    onOpenSubmit: () -> Unit,
    onOpenOwnerChat: () -> Unit,
    onPlayVideo: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "ads_hero_cta") {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                        RoundedCornerShape(22.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Campaign,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "আপনার ব্র্যান্ড বা পণ্যের বিজ্ঞাপন দিন",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "যে কেউ বিজ্ঞাপনের আবেদন ও ভিডিও পাঠাতে পারবেন। অ্যাডমিনের সাথে সরাসরি কথা বলে আপনার বিজ্ঞাপন অনুমোদন করান।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onOpenSubmit,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ads_cta_submit_button")
                        ) {
                            Text(stringResource(R.string.ads_submit_cta))
                        }
                        OutlinedButton(
                            onClick = onOpenOwnerChat,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ads_cta_chat_button")
                        ) {
                            Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("চ্যাট করুন")
                        }
                    }
                }
            }
        }

        when (approvedAdsState) {
            is UiState.Loading -> {
                item(key = "ads_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            is UiState.Error -> {
                item(key = "ads_error") {
                    Text(
                        text = approvedAdsState.message,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            is UiState.Success -> {
                val ads = approvedAdsState.data
                if (ads.isEmpty()) {
                    item(key = "ads_empty") {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        ) {
                            Text(
                                text = stringResource(R.string.ads_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(ads, key = { it.id }) { ad ->
                        AdRequestCard(ad = ad, onPlayVideo = onPlayVideo)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubmitAdAndRequestsTab(
    myAdRequestsState: UiState<List<AdRequest>>,
    isSubmitting: Boolean,
    processor: VideoProcessor,
    viewModel: SocialAndAdsViewModel,
    onSubmitted: () -> Unit,
    onPlayVideo: (String) -> Unit
) {
    var brandName by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var contactNote by remember { mutableStateOf("") }
    var budgetNote by remember { mutableStateOf("") }
    var pickedVideoUri by remember { mutableStateOf<Uri?>(null) }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) pickedVideoUri = uri
    }

    val anyFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pickedVideoUri = uri
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "ad_form_card") {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "বিজ্ঞাপনের তথ্য ও ভিডিও পাঠান",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    OutlinedTextField(
                        value = brandName,
                        onValueChange = { if (it.length <= 80) brandName = it },
                        label = { Text("ব্র্যান্ড বা প্রতিষ্ঠানের নাম *") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ad_brand_input")
                    )

                    OutlinedTextField(
                        value = title,
                        onValueChange = { if (it.length <= 120) title = it },
                        label = { Text("বিজ্ঞাপনের শিরোনাম *") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ad_title_input")
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (it.length <= 1000) description = it },
                        label = { Text("বিজ্ঞাপনের বিবরণ *") },
                        minLines = 3,
                        maxLines = 5,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ad_desc_input")
                    )

                    OutlinedTextField(
                        value = contactNote,
                        onValueChange = { if (it.length <= 200) contactNote = it },
                        label = { Text("যোগাযোগের নম্বর বা ইমেইল *") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ad_contact_input")
                    )

                    OutlinedTextField(
                        value = budgetNote,
                        onValueChange = { if (it.length <= 120) budgetNote = it },
                        label = { Text("বাজেট বা সময়কাল (ঐচ্ছিক)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ad_budget_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                videoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            enabled = !isSubmitting,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ad_pick_video_gallery")
                        ) {
                            Icon(Icons.Rounded.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (pickedVideoUri == null) "ভিডিও যোগ করুন" else "ভিডিও বদলান")
                        }
                        OutlinedButton(
                            onClick = { anyFilePicker.launch(arrayOf("video/*")) },
                            enabled = !isSubmitting,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ad_pick_video_file")
                        ) {
                            Text("ফাইল বাছুন")
                        }
                    }

                    if (pickedVideoUri != null) {
                        Surface(
                            color = EmeraldContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "ভিডিও নির্বাচিত হয়েছে — জমা দিলে স্বয়ংক্রিয়ভাবে অপ্টিমাইজ হয়ে অ্যাডমিনের কাছে যাবে।",
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldAccent,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    val canSubmit = !isSubmitting &&
                        brandName.isNotBlank() &&
                        title.isNotBlank() &&
                        description.isNotBlank() &&
                        contactNote.isNotBlank()

                    Button(
                        onClick = {
                            viewModel.submitAdWithOptionalVideo(
                                brandName = brandName,
                                title = title,
                                description = description,
                                contactNote = contactNote,
                                budgetNote = budgetNote,
                                videoUri = pickedVideoUri,
                                processor = processor,
                                onSubmitted = {
                                    brandName = ""
                                    title = ""
                                    description = ""
                                    contactNote = ""
                                    budgetNote = ""
                                    pickedVideoUri = null
                                    onSubmitted()
                                }
                            )
                        },
                        enabled = canSubmit,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("ad_submit_button")
                    ) {
                        Text(
                            text = if (isSubmitting) "প্রসেস ও জমা হচ্ছে…" else "আবেদন পাঠান ও অ্যাডমিনের সাথে চ্যাট করুন",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        item(key = "my_ads_header") {
            Text(
                text = "আমার বিজ্ঞাপন আবেদনসমূহ",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        when (myAdRequestsState) {
            is UiState.Loading -> {
                item(key = "my_ads_loading") { CircularProgressIndicator() }
            }

            is UiState.Error -> {
                item(key = "my_ads_error") {
                    Text(myAdRequestsState.message, color = MaterialTheme.colorScheme.error)
                }
            }

            is UiState.Success -> {
                if (myAdRequestsState.data.isEmpty()) {
                    item(key = "my_ads_empty") {
                        Text(
                            text = "আপনি এখনো কোনো বিজ্ঞাপনের আবেদন করেননি।",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(myAdRequestsState.data, key = { "my_${it.id}" }) { ad ->
                        AdRequestCard(ad = ad, showStatusBadge = true, onPlayVideo = onPlayVideo)
                    }
                }
            }
        }
    }
}

@Composable
private fun OwnerAdChatTab(
    viewModel: SocialAndAdsViewModel,
    processor: VideoProcessor,
    isProcessingVideo: Boolean,
    onPlayVideo: (String) -> Unit
) {
    val threadId = viewModel.currentUserId
    val messagesFlow = remember(threadId) { viewModel.observeAdChatMessages(threadId) }
    val messagesState by messagesFlow.collectAsStateWithLifecycle(initialValue = UiState.Loading)

    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.sendAdMessage(
                threadId = threadId,
                advertiserId = viewModel.currentUserId,
                advertiserName = viewModel.currentUserName,
                adTitle = "বিজ্ঞাপন আলোচনা",
                text = "বিজ্ঞাপনের ভিডিও পাঠানো হয়েছে",
                fromAdmin = false,
                videoUri = uri,
                processor = processor
            )
        }
    }

    val messages = (messagesState as? UiState.Success)?.data ?: emptyList()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = SkyCyanContainer.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "অ্যাডমিনের সাথে সরাসরি কথা বলুন এবং বিজ্ঞাপনের ভিডিও শেয়ার করুন।",
                style = MaterialTheme.typography.bodySmall,
                color = SkyCyan,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        when (messagesState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is UiState.Error -> {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text((messagesState as UiState.Error).message, color = MaterialTheme.colorScheme.error)
                }
            }

            is UiState.Success -> {
                if (messages.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "বিজ্ঞাপন দিতে চাইলে এখানে মেসেজ বা ভিডিও পাঠান।",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            AdChatMessageBubble(
                                message = msg,
                                isMine = !msg.fromAdmin,
                                onPlayVideo = onPlayVideo
                            )
                        }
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
                    enabled = !isProcessingVideo,
                    modifier = Modifier.testTag("owner_ad_chat_video_btn")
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
                    placeholder = { Text("অ্যাডমিনকে মেসেজ লিখুন…") },
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("owner_ad_chat_input")
                )

                IconButton(
                    onClick = {
                        viewModel.sendAdMessage(
                            threadId = threadId,
                            advertiserId = viewModel.currentUserId,
                            advertiserName = viewModel.currentUserName,
                            adTitle = "বিজ্ঞাপন আলোচনা",
                            text = draft,
                            fromAdmin = false,
                            onSent = { draft = "" }
                        )
                    },
                    enabled = draft.isNotBlank(),
                    modifier = Modifier.testTag("owner_ad_chat_send_btn")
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

@Composable
fun AdRequestCard(
    ad: AdRequest,
    showStatusBadge: Boolean = false,
    onPlayVideo: (String) -> Unit
) {
    val context = LocalContext.current
    val hasPlayableLocal = remember(ad.localFileName) {
        ad.localFileName.isNotBlank() && VideoStorage.getVideoFile(context, ad.localFileName).exists()
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = ad.brandName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (showStatusBadge) {
                    val (bg, fg, label) = when (ad.status) {
                        "approved" -> Triple(EmeraldContainer, EmeraldAccent, "অনুমোদিত")
                        "rejected" -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error, "বাতিল")
                        else -> Triple(SkyCyanContainer, AmberAccent, "অপেক্ষমাণ")
                    }
                    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = if (ad.status == "approved") Icons.Rounded.CheckCircle else Icons.Rounded.HourglassTop,
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = label, style = MaterialTheme.typography.labelSmall, color = fg)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (ad.videoTitle.isNotBlank() || ad.thumbnailBase64.isNotBlank()) {
                VideoThumbnailPreview(
                    thumbnailBase64 = ad.thumbnailBase64,
                    durationMs = ad.durationMs,
                    codec = "AD",
                    savingsPercent = 0,
                    contentDescription = ad.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = hasPlayableLocal) {
                            onPlayVideo(ad.localFileName)
                        }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            Text(
                text = ad.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = ad.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "যোগাযোগ: ${ad.contactNote}" + if (ad.budgetNote.isNotBlank()) " • বাজেট: ${ad.budgetNote}" else "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun AdChatMessageBubble(
    message: AdChatMessage,
    isMine: Boolean,
    onPlayVideo: (String) -> Unit
) {
    val context = LocalContext.current
    val hasPlayableLocal = remember(message.localFileName) {
        message.localFileName.isNotBlank() && VideoStorage.getVideoFile(context, message.localFileName).exists()
    }

    Row(
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            color = if (isMine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .widthIn(max = 300.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = if (message.fromAdmin) "অ্যাডমিন" else message.senderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.fromAdmin) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                if (message.videoTitle.isNotBlank()) {
                    VideoThumbnailPreview(
                        thumbnailBase64 = message.thumbnailBase64,
                        durationMs = 0L,
                        codec = "MP4",
                        savingsPercent = 0,
                        contentDescription = message.videoTitle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = hasPlayableLocal) {
                                onPlayVideo(message.localFileName)
                            }
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = message.videoTitle,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = formatRelativeTime(message.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
