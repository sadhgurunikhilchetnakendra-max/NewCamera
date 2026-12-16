package com.vijay.view

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Single entry point for Vijay's View.
 *
 * Owns two responsibilities the Compose layer cannot:
 *  - requesting the CAMERA runtime permission, and
 *  - catching shared images via ACTION_SEND / ACTION_VIEW, both on cold start
 *    ([onCreate]) and while the app is already open ([onNewIntent], singleTask).
 */
class MainActivity : ComponentActivity() {

    /** Latest image handed to us by another app; drives the ghost-pose overlay. */
    private var sharedImageUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sharedImageUri = extractSharedImage(intent)

        setContent {
            VijaysViewTheme {
                VijaysViewRoot(sharedImageUri = sharedImageUri)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedImage(intent)?.let { sharedImageUri = it }
    }

    /**
     * Pulls a usable image [Uri] out of an inbound intent. Returns null for a normal launch.
     * ACTION_SEND carries the image in EXTRA_STREAM; ACTION_VIEW carries it in data.
     */
    private fun extractSharedImage(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            }
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
    }
}

@Composable
private fun VijaysViewRoot(sharedImageUri: Uri?) {
    val context = LocalContext.current
    val viewModel: CameraViewModel = viewModel()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Box(modifier = Modifier.fillMaxSize().background(Ink)) {
        CameraScreen(
            viewModel = viewModel,
            hasPermission = hasPermission,
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            sharedImageUri = sharedImageUri
        )
    }
}
