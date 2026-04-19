package com.muteguard

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.res.Configuration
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.ContextCompat.startForegroundService
import com.muteguard.ui.theme.MuteGuardTheme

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
        savedInstanceState?.let { bundle ->
            for (stream in streamsToMute) {
                val key = "vol_$stream"
                if (bundle.containsKey(key)) savedVolumes[stream] = bundle.getInt(key)
            }
        }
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
                val current = audioManager.getStreamVolume(stream)
                try {
                    audioManager.setStreamVolume(stream, 0, 0)
                    savedVolumes[stream] = current  // only save if mute succeeded
                } catch (_: SecurityException) {
                    // Thrown on Android 6+ when DND mode is active and the app
                    // lacks ACCESS_NOTIFICATION_POLICY for ring/notification streams.
                    // Stream was not muted — skip saving so unmute won't touch it either.
                }
            }
        } else {
            for (stream in streamsToMute) {
                val restored = savedVolumes[stream] ?: continue
                try {
                    audioManager.setStreamVolume(stream, restored, 0)
                } catch (_: SecurityException) {
                    // Same DND guard as above.
                }
            }
            savedVolumes.clear()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        for ((stream, volume) in savedVolumes) {
            outState.putInt("vol_$stream", volume)
        }
    }

    private fun applyBlock(blocked: Boolean) {
        val intent = Intent(this, VolumeBlockerService::class.java)
        if (blocked) {
            VolumeBlockerService.blockingEnabled = true
            startForegroundService(this, intent)
        } else {
            VolumeBlockerService.blockingEnabled = false
            stopService(intent)
        }
    }
}

@Composable
fun MuteGuardScreen(
    onMuteChanged: (Boolean) -> Unit,
    onBlockChanged: (Boolean) -> Unit
) {
    // Explicit MutableState references needed so BroadcastReceiver can update them from its lambda.
    val isMutedState   = remember { mutableStateOf(false) }
    val isBlockedState = remember { mutableStateOf(false) }
    var isMuted   by isMutedState
    var isBlocked by isBlockedState

    val context      = LocalContext.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    // Returns true when the primary audio stream (STREAM_MUSIC) is silent.
    // STREAM_RING is intentionally excluded — it can be 0 in vibrate/DND mode
    // even when media audio is fully active, which would give false positives.
    fun isMusicMuted() = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0

    // BroadcastReceiver for android.media.VOLUME_CHANGED_ACTION — fires reliably
    // for every AudioManager volume change (physical buttons, other apps, system).
    // ContentObserver on Settings.System is NOT used because AudioManager writes
    // don't always propagate there on all devices/Android versions.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (isBlockedState.value) return
                val streamType = intent.getIntExtra(
                    "android.media.EXTRA_VOLUME_STREAM_TYPE", -1
                )
                if (streamType == AudioManager.STREAM_MUSIC) {
                    isMutedState.value = isMusicMuted()
                }
            }
        }
        ContextCompat.registerReceiver(
            context, receiver,
            IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            ContextCompat.RECEIVER_EXPORTED
        )
        onDispose {
            try { context.unregisterReceiver(receiver) } catch (_: IllegalArgumentException) {}
        }
    }

    // Sync icon on app start and every return from background (ON_RESUME covers both).
    // Skipped when blocking is active — service keeps volume at 0 regardless.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !isBlockedState.value) {
                isMutedState.value = isMusicMuted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val configuration = LocalConfiguration.current
    val isLandscape  = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val screenWidth  = configuration.screenWidthDp
    val screenHeight = configuration.screenHeightDp

    // Portrait: sizes relative to screen width
    // Landscape: sizes relative to screen height (the constraining dimension)
    val logoSize   = if (isLandscape) (screenHeight * 0.45f).dp else (screenWidth * 0.40f).dp
    val buttonSize = if (isLandscape) (screenHeight * 0.30f).dp else (screenWidth * 0.25f).dp

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        if (isLandscape) {
            // ── Landscape: logo left │ buttons right (side by side) ──
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.logo),
                    contentDescription = "Mute Guard",
                    modifier = Modifier.size(logoSize)
                )

                Spacer(modifier = Modifier.width(48.dp))

                // buttonMute
                if (!isBlocked) {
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
                            }
                    )

                    Spacer(modifier = Modifier.width(24.dp))
                }

                // buttonMuteAndBlock
                Image(
                    painter = painterResource(
                        id = if (isBlocked) R.drawable.speaker_block_muted else R.drawable.speaker_block
                    ),
                    contentDescription = if (isBlocked) "Zablokowano głośność" else "Wycisz i zablokuj",
                    modifier = Modifier
                        .size(buttonSize)
                        .clickable {
                            if (!isBlocked) {
                                isBlocked = true
                                if (!isMuted) {
                                    isMuted = true
                                    onMuteChanged(true)
                                }
                                onBlockChanged(true)
                            } else {
                                isBlocked = false
                                onBlockChanged(false)
                                isMuted = false
                                onMuteChanged(false)
                            }
                        }
                )
            }
        } else {
            // ── Portrait: logo top, buttons stacked below ──
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.logo),
                    contentDescription = "Mute Guard",
                    modifier = Modifier.size(logoSize)
                )

                Spacer(modifier = Modifier.height(40.dp))

                // buttonMute
                if (!isBlocked) {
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
                            }
                    )

                    Spacer(modifier = Modifier.height(24.dp))
                }

                // buttonMuteAndBlock
                Image(
                    painter = painterResource(
                        id = if (isBlocked) R.drawable.speaker_block_muted else R.drawable.speaker_block
                    ),
                    contentDescription = if (isBlocked) "Zablokowano głośność" else "Wycisz i zablokuj",
                    modifier = Modifier
                        .size(buttonSize)
                        .clickable {
                            if (!isBlocked) {
                                isBlocked = true
                                if (!isMuted) {
                                    isMuted = true
                                    onMuteChanged(true)
                                }
                                onBlockChanged(true)
                            } else {
                                isBlocked = false
                                onBlockChanged(false)
                                isMuted = false
                                onMuteChanged(false)
                            }
                        }
                )
            }
        }
    }
}
