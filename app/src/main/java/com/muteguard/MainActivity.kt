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
import android.os.CountDownTimer
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        loadSavedVolumes()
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
                // Save original volume only once — first mute wins, never overwrite.
                // This ensures unmute always restores to the state before the very first mute,
                // regardless of how many mute actions were chained (mute → muteAndBlock, etc.).
                if (!savedVolumes.containsKey(stream)) {
                    val current = audioManager.getStreamVolume(stream)
                    if (current > 0) savedVolumes[stream] = current
                }
                try {
                    audioManager.setStreamVolume(stream, 0, 0)
                } catch (_: SecurityException) {
                    // Thrown on Android 6+ when DND mode is active and the app
                    // lacks ACCESS_NOTIFICATION_POLICY for ring/notification streams.
                }
            }
            persistSavedVolumes()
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
            persistSavedVolumes()
        }
    }

    private fun loadSavedVolumes() {
        val prefs = getSharedPreferences("muteguard", Context.MODE_PRIVATE)
        for (stream in streamsToMute) {
            val key = "vol_$stream"
            if (prefs.contains(key)) savedVolumes[stream] = prefs.getInt(key, 0)
        }
    }

    private fun persistSavedVolumes() {
        val prefs = getSharedPreferences("muteguard", Context.MODE_PRIVATE).edit()
        for ((stream, volume) in savedVolumes) prefs.putInt("vol_$stream", volume)
        for (stream in streamsToMute) {
            if (!savedVolumes.containsKey(stream)) prefs.remove("vol_$stream")
        }
        prefs.apply()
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

    var showTimePicker   by remember { mutableStateOf(false) }
    var isTimedMute      by rememberSaveable { mutableStateOf(false) }
    var timerEndTimeMs   by rememberSaveable { mutableLongStateOf(0L) }
    var remainingSeconds by remember { mutableIntStateOf(0) }

    val context      = LocalContext.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val prefs        = remember { context.getSharedPreferences("muteguard", Context.MODE_PRIVATE) }

    val timerRemembered = prefs.getBoolean("timer_remember", false)
    var rememberTimerSettings by remember { mutableStateOf(timerRemembered) }
    var selectedHours   by remember { mutableFloatStateOf(if (timerRemembered) prefs.getFloat("timer_hours", 0f) else 0f) }
    var selectedMinutes by remember { mutableFloatStateOf(if (timerRemembered) prefs.getFloat("timer_minutes", 30f) else 30f) }

    // Returns true when the primary audio stream (STREAM_MUSIC) is silent.
    // STREAM_RING is intentionally excluded — it can be 0 in vibrate/DND mode
    // even when media audio is fully active, which would give false positives.
    fun isMusicMuted() = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0

    fun stopTimedMute() {
        isTimedMute = false
        timerEndTimeMs = 0L
        remainingSeconds = 0
        isMuted = false
        onMuteChanged(false)
        onBlockChanged(false)
    }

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
            if (event == Lifecycle.Event.ON_RESUME && !isTimedMute) {
                isBlockedState.value = VolumeBlockerService.isRunning
                if (!isBlockedState.value) {
                    isMutedState.value = isMusicMuted()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // CountDownTimer — recreated each time timed mute is started or restored after process kill.
    // Uses timerEndTimeMs (absolute timestamp) so remaining time is always correct after restore.
    DisposableEffect(isTimedMute) {
        if (!isTimedMute) return@DisposableEffect onDispose {}
        val remaining = ((timerEndTimeMs - System.currentTimeMillis()) / 1000).toInt()
        if (remaining <= 0) {
            stopTimedMute()
            return@DisposableEffect onDispose {}
        }
        remainingSeconds = remaining
        onMuteChanged(true)
        onBlockChanged(true)
        val timer = object : CountDownTimer(remaining * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                remainingSeconds = (millisUntilFinished / 1000).toInt()
            }
            override fun onFinish() {
                stopTimedMute()
            }
        }.start()
        onDispose { timer.cancel() }
    }

    val configuration = LocalConfiguration.current
    val isLandscape  = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val screenWidth  = configuration.screenWidthDp
    val screenHeight = configuration.screenHeightDp

    // Portrait: sizes relative to screen width
    // Landscape: sizes relative to screen height (the constraining dimension)
    val logoSize   = if (isLandscape) (screenHeight * 0.45f).dp else (screenWidth * 0.40f).dp
    val buttonSize = if (isLandscape) (screenHeight * 0.30f).dp else (screenWidth * 0.25f).dp

    BackHandler(enabled = showTimePicker) { showTimePicker = false }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->

        // ── Time picker overlay ──
        if (showTimePicker) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val hours   = selectedHours.toInt()
                val minutes = selectedMinutes.toInt()
                Text(
                    text = "${hours} godz  ${minutes} min",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(text = "Godziny", fontSize = 14.sp)
                Slider(
                    value = selectedHours,
                    onValueChange = { selectedHours = it },
                    onValueChangeFinished = {
                        if (rememberTimerSettings) {
                            prefs.edit()
                                .putBoolean("timer_remember", true)
                                .putFloat("timer_hours", selectedHours)
                                .putFloat("timer_minutes", selectedMinutes)
                                .apply()
                        }
                    },
                    valueRange = 0f..14f,
                    steps = 13,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = "Minuty", fontSize = 14.sp)
                Slider(
                    value = selectedMinutes,
                    onValueChange = { selectedMinutes = it },
                    onValueChangeFinished = {
                        if (rememberTimerSettings) {
                            prefs.edit()
                                .putBoolean("timer_remember", true)
                                .putFloat("timer_hours", selectedHours)
                                .putFloat("timer_minutes", selectedMinutes)
                                .apply()
                        }
                    },
                    valueRange = 0f..60f,
                    steps = 59,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        val newVal = !rememberTimerSettings
                        rememberTimerSettings = newVal
                        if (newVal) {
                            prefs.edit()
                                .putBoolean("timer_remember", true)
                                .putFloat("timer_hours", selectedHours)
                                .putFloat("timer_minutes", selectedMinutes)
                                .apply()
                        } else {
                            prefs.edit()
                                .remove("timer_remember")
                                .remove("timer_hours")
                                .remove("timer_minutes")
                                .apply()
                        }
                    }
                ) {
                    Checkbox(checked = rememberTimerSettings, onCheckedChange = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Zapamiętaj stan")
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedButton(onClick = { showTimePicker = false }) {
                        Text("Anuluj")
                    }
                    Button(
                        enabled = selectedHours.toInt() + selectedMinutes.toInt() > 0,
                        onClick = {
                            showTimePicker = false
                            val totalSeconds = selectedHours.toInt() * 3600 + selectedMinutes.toInt() * 60
                            timerEndTimeMs = System.currentTimeMillis() + totalSeconds * 1000L
                            remainingSeconds = totalSeconds
                            isTimedMute = true
                            isMuted = true
                            onMuteChanged(true)
                            onBlockChanged(true)
                        }
                    ) {
                        Text("START")
                    }
                }
            }
            return@Scaffold
        }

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
                if (!isBlocked && !isTimedMute) {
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
                if (!isTimedMute) {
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

                    Spacer(modifier = Modifier.width(24.dp))
                }

                // buttonSpeakerTime
                if (!isBlocked) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            painter = painterResource(
                                id = if (isTimedMute) R.drawable.speaker_time_muted else R.drawable.speaker_time
                            ),
                            contentDescription = if (isTimedMute) "Anuluj timer" else "Wycisz z timerem",
                            modifier = Modifier
                                .size(buttonSize)
                                .clickable {
                                    if (isTimedMute) stopTimedMute()
                                    else showTimePicker = true
                                }
                        )
                        if (isTimedMute) {
                            val h = remainingSeconds / 3600
                            val m = (remainingSeconds % 3600) / 60
                            val s = remainingSeconds % 60
                            val label = if (h > 0) "%d:%02d:%02d".format(h, m, s)
                                        else "%d:%02d".format(m, s)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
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
                if (!isBlocked && !isTimedMute) {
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
                if (!isTimedMute) {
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

                    Spacer(modifier = Modifier.height(24.dp))
                }

                // buttonSpeakerTime
                if (!isBlocked) {
                    Image(
                        painter = painterResource(
                            id = if (isTimedMute) R.drawable.speaker_time_muted else R.drawable.speaker_time
                        ),
                        contentDescription = if (isTimedMute) "Anuluj timer" else "Wycisz z timerem",
                        modifier = Modifier
                            .size(buttonSize)
                            .clickable {
                                if (isTimedMute) stopTimedMute()
                                else showTimePicker = true
                            }
                    )

                    if (isTimedMute) {
                        val h = remainingSeconds / 3600
                        val m = (remainingSeconds % 3600) / 60
                        val s = remainingSeconds % 60
                        val label = if (h > 0) "%d:%02d:%02d".format(h, m, s)
                                    else "%d:%02d".format(m, s)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = label, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
