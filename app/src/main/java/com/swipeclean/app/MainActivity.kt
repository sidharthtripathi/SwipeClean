package com.swipeclean.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.swipeclean.app.data.model.ReviewScope
import com.swipeclean.app.data.model.formatBytes
import com.swipeclean.app.data.model.formatMonthLabel
import com.swipeclean.app.data.repository.MediaStorePhotoRepository
import com.swipeclean.app.ui.GalleryViewModel
import com.swipeclean.app.ui.screens.FoldersScreen
import com.swipeclean.app.ui.screens.ReviewQueueScreen
import com.swipeclean.app.ui.screens.SwipeDeckScreen
import com.swipeclean.app.ui.screens.TimelineScreen
import com.swipeclean.app.ui.theme.SwipeCleanTheme
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

private object Routes {
    const val TIMELINE = "timeline"
    const val FOLDERS = "folders/{monthKey}"
    const val SWIPE = "swipe/{monthKey}/{bucketName}"
    const val REVIEW = "review"

    fun folders(monthKey: String) = "folders/$monthKey"
    fun swipe(monthKey: String, bucketName: String): String {
        val encoded = URLEncoder.encode(bucketName, StandardCharsets.UTF_8.name())
        return "swipe/$monthKey/$encoded"
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SwipeCleanTheme {
                val repository = remember { MediaStorePhotoRepository(applicationContext.contentResolver) }
                val viewModel: GalleryViewModel = viewModel(factory = GalleryViewModel.Factory(repository))
                SwipeCleanApp(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeCleanApp(viewModel: GalleryViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val requiredPermissions = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasMediaAccess(): Boolean {
        return requiredPermissions.any { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    var permissionGranted by remember { mutableStateOf(hasMediaAccess()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionGranted = hasMediaAccess()
        if (permissionGranted) {
            viewModel.loadPhotos()
        }
    }

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onBatchDeleteResult(approved = result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(permissionGranted) {
        if (permissionGranted && uiState.photos.isEmpty()) {
            viewModel.loadPhotos()
        }
    }

    LaunchedEffect(uiState.statusBannerMessage) {
        val msg = uiState.statusBannerMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.TIMELINE

    val headerTitle = when {
        currentRoute == Routes.TIMELINE -> "SwipeClean"
        currentRoute.startsWith("folders/") -> {
            val mk = backStackEntry?.arguments?.getString("monthKey").orEmpty()
            formatMonthLabel(mk)
        }
        currentRoute.startsWith("swipe/") -> {
            val raw = backStackEntry?.arguments?.getString("bucketName").orEmpty()
            URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
        }
        currentRoute == Routes.REVIEW -> "Deletion Queue"
        else -> "SwipeClean"
    }

    val canNavigateBack = currentRoute != Routes.TIMELINE

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = headerTitle,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    if (canNavigateBack) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    }
                },
                actions = {
                    if (permissionGranted && currentRoute != Routes.REVIEW) {
                        IconButton(onClick = {
                            viewModel.setReviewScope(ReviewScope.ALL)
                            navController.navigate(Routes.REVIEW)
                        }) {
                            BadgedBox(
                                badge = {
                                    if (uiState.totalQueuedDeleteCount > 0) {
                                        Badge { Text("${uiState.totalQueuedDeleteCount}") }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Open deletion queue"
                                )
                            }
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
        ) {
            when {
                !permissionGranted -> {
                    PermissionRationaleScreen(
                        onGrantClick = { permissionLauncher.launch(requiredPermissions) }
                    )
                }
                uiState.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                uiState.errorMessage != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = uiState.errorMessage ?: "Something went wrong",
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { viewModel.loadPhotos() }) {
                                Text("Retry")
                            }
                        }
                    }
                }
                else -> {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.TIMELINE,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(Routes.TIMELINE) {
                            TimelineScreen(
                                uiState = uiState,
                                onMonthSelected = { monthKey ->
                                    viewModel.selectMonth(monthKey)
                                    navController.navigate(Routes.folders(monthKey))
                                }
                            )
                        }

                        composable(
                            route = Routes.FOLDERS,
                            arguments = listOf(navArgument("monthKey") { type = NavType.StringType })
                        ) { entry ->
                            val monthKey = entry.arguments?.getString("monthKey") ?: return@composable
                            FoldersScreen(
                                monthKey = monthKey,
                                uiState = uiState,
                                onFolderSelected = { bucketName ->
                                    viewModel.selectFolder(monthKey, bucketName)
                                    navController.navigate(Routes.swipe(monthKey, bucketName))
                                },
                                onReviewMonthQueued = {
                                    viewModel.selectMonth(monthKey)
                                    viewModel.setReviewScope(ReviewScope.CURRENT_CONTEXT)
                                    navController.navigate(Routes.REVIEW)
                                }
                            )
                        }

                        composable(
                            route = Routes.SWIPE,
                            arguments = listOf(
                                navArgument("monthKey") { type = NavType.StringType },
                                navArgument("bucketName") { type = NavType.StringType }
                            )
                        ) { entry ->
                            val monthKey = entry.arguments?.getString("monthKey") ?: return@composable
                            val rawBucket = entry.arguments?.getString("bucketName") ?: return@composable
                            val bucketName = URLDecoder.decode(rawBucket, StandardCharsets.UTF_8.name())

                            SwipeDeckScreen(
                                monthKey = monthKey,
                                bucketName = bucketName,
                                uiState = uiState,
                                onSortOrderChange = viewModel::setSortOrder,
                                onSwipe = viewModel::swipePhoto,
                                onUndo = { viewModel.undoLastInFolder(monthKey, bucketName) },
                                onResetFolder = { viewModel.resetFolder(monthKey, bucketName) },
                                onOpenReview = {
                                    viewModel.selectFolder(monthKey, bucketName)
                                    viewModel.setReviewScope(ReviewScope.CURRENT_CONTEXT)
                                    navController.navigate(Routes.REVIEW)
                                },
                                onBackToFolders = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.REVIEW) {
                            ReviewQueueScreen(
                                uiState = uiState,
                                onScopeChange = viewModel::setReviewScope,
                                onRemoveFromDeletionList = viewModel::removeFromDeletionList,
                                onKeepEntireGroup = viewModel::keepEntireGroup,
                                onConfirmDeleteClick = {
                                    val intentSender = viewModel.requestPermanentDelete(uiState.reviewScope)
                                    if (intentSender != null) {
                                        deleteRequestLauncher.launch(
                                            IntentSenderRequest.Builder(intentSender).build()
                                        )
                                    }
                                },
                                onBrowseTimeline = {
                                    navController.popBackStack(Routes.TIMELINE, inclusive = false)
                                }
                            )
                        }
                    }

                    // Persistent bottom floating queue bar when photos are queued in memory
                    AnimatedVisibility(
                        visible = uiState.totalQueuedDeleteCount > 0 && currentRoute != Routes.REVIEW && currentRoute != Routes.SWIPE,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            tonalElevation = 8.dp,
                            shadowElevation = 8.dp,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${uiState.totalQueuedDeleteCount} marked for deletion",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${formatBytes(uiState.totalQueuedDeleteBytes)} held in memory",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Button(
                                    onClick = {
                                        viewModel.setReviewScope(ReviewScope.ALL)
                                        navController.navigate(Routes.REVIEW)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) {
                                    Text("Review & Clear")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRationaleScreen(onGrantClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.PhotoLibrary,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Organize & clean your photos",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "SwipeClean needs access to your device photos so it can group them by month and folder (Camera, WhatsApp, Snapchat, Screenshots). Photos are never deleted until you review and confirm.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onGrantClick) {
                Text("Allow Photo Access")
            }
        }
    }
}
