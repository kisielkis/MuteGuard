package com.example.muteguard

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.ContextCompat.startForegroundService
import com.example.muteguard.ui.theme.MuteGuardTheme

class MainActivity : ComponentActivity() {

    private lateinit var audioManager: AudioManager
    private val savedVolumes = mutableMapOf<Int, Int>()

    private val streamsToMute = listOf(
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_RING,
        AudioManager.STREAM_NOTIFICATION,
        AudioManager.STREAM_ALARM
    )

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Result handled silently — service shows notification if granted */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        requestNotificationPermissionIfNeeded()
        enableEdgeToEdge()
        setContent {
            MuteGuardTheme {
                MuteGuardScreen(
                    onMuteChanged = { muted -> applyMute(muted) },
                    onBlockChanged = { blocked -> applyBlock(blocked) }
                )
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun applyMute(muted: Boolean) {
        if (muted) {
            for (stream in streamsToMute) {
                savedVolumes[stream] = audioManager.getStreamVolume(stream)
                audioManager.setStreamVolume(stream, 0, 0)
            }
        } else {
            for (stream in streamsToMute) {
                val restored = savedVolumes[stream]
                    ?: (audioManager.getStreamMaxVolume(stream) / 2)
                audioManager.setStreamVolume(stream, restored, 0)
            }
            savedVolumes.clear()
        }
    }

    private fun applyBlock(blocked: Boolean) {
        val intent = Intent(this, VolumeBlockerService::class.java)
        if (blocked) {
            startForegroundService(this, intent)
        } else {
            stopService(intent)
        }
    }
}

@Composable
fun MuteGuardScreen(
    onMuteChanged: (Boolean) -> Unit,
    onBlockChanged: (Boolean) -> Unit
) {
    // muteBeforeBlock: stores isMuted state captured the moment blocking is enabled,
    // so it can be restored when blocking is turned off.
    var isMuted by remember { mutableStateOf(false) }
    var isBlocked by remember { mutableStateOf(false) }
    var muteBeforeBlock by remember { mutableStateOf(false) }

    val screenWidth = LocalConfiguration.current.screenWidthDp
    val logoSize   = (screenWidth * 0.60f).dp
    val buttonSize = (screenWidth * 0.35f).dp

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {

            // App logo
            Image(
                painter = painterResource(R.drawable.logo),
                contentDescription = "Mute Guard",
                modifier = Modifier.size(logoSize)
            )

            Spacer(modifier = Modifier.height(40.dp))

            // buttonMute — toggles mute only, does NOT auto-toggle buttonMuteAndBlock
            Image(
                painter = painterResource(
                    id = if (isMuted) R.drawable.speaker_muted else R.drawable.speaker
                ),
                contentDescription = if (isMuted) "Wyciszono" else "Wycisz",
                modifier = Modifier
                    .size(buttonSize)
                    .clickable {
                        isMuted = !isMuted
                        onMuteChanged(isMuted)
                        if (!isMuted && isBlocked) {
                            isBlocked = false
                            onBlockChanged(false)
                        }
                    }
            )

            Spacer(modifier = Modifier.height(24.dp))

            // buttonMuteAndBlock — turning ON also mutes; turning OFF restores prior mute state
            Image(
                painter = painterResource(
                    id = if (isBlocked) R.drawable.speaker_block_muted else R.drawable.speaker_block
                ),
                contentDescription = if (isBlocked) "Zablokowano głośność" else "Wycisz i zablokuj",
                modifier = Modifier
                    .size(buttonSize)
                    .clickable {
                        if (!isBlocked) {
                            muteBeforeBlock = isMuted
                            isBlocked = true
                            if (!isMuted) {
                                isMuted = true
                                onMuteChanged(true)
                            }
                            onBlockChanged(true)
                        } else {
                            isBlocked = false
                            onBlockChanged(false)
                            isMuted = muteBeforeBlock
                            onMuteChanged(muteBeforeBlock)
                        }
                    }
            )
        }
    }
}
