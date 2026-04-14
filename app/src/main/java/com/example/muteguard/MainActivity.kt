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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {

            Text(
                text = "MuteGuard",
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Kontrola dźwięku",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(40.dp))

            // Status indicator
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = when {
                    isBlocked -> MaterialTheme.colorScheme.errorContainer
                    isMuted -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier.fillMaxWidth(0.85f)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = when {
                            isBlocked -> "Wyciszono i zablokowano zmianę głośności"
                            isMuted -> "Wyciszono"
                            else -> "Dźwięk aktywny"
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = when {
                            isBlocked -> MaterialTheme.colorScheme.onErrorContainer
                            isMuted -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(modifier = Modifier.height(48.dp))

            // buttonMute
            // Toggles mute only. Does NOT auto-toggle buttonMuteAndBlock.
            // If mute is turned off while blocking is active, blocking is also stopped.
            Button(
                onClick = {
                    isMuted = !isMuted
                    onMuteChanged(isMuted)
                    if (!isMuted && isBlocked) {
                        isBlocked = false
                        onBlockChanged(false)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(64.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isMuted)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (isMuted)
                        MaterialTheme.colorScheme.onPrimary
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Image(
                    painter = painterResource(
                        id = if (isMuted) R.drawable.speaker_muted else R.drawable.speaker
                    ),
                    contentDescription = if (isMuted) "Wyciszono" else "Wycisz",
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // buttonMuteAndBlock
            // Turning ON: saves current isMuted, sets isMuted=true, starts blocking service.
            // Turning OFF: stops blocking service, restores isMuted to value before blocking.
            Button(
                onClick = {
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
                },
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(64.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isBlocked)
                        MaterialTheme.colorScheme.error
                    else
                        MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (isBlocked)
                        MaterialTheme.colorScheme.onError
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Image(
                    painter = painterResource(
                        id = if (isBlocked) R.drawable.speaker_block_muted else R.drawable.speaker_block
                    ),
                    contentDescription = if (isBlocked) "Zablokowano głośność" else "Wycisz i zablokuj",
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            Text(
                text = "\"Wycisz\" wycisza dźwięk.\n\"Wycisz i Zablokuj\" wycisza i blokuje zmianę\ngłośności przez inne aplikacje.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )
        }
    }
}
