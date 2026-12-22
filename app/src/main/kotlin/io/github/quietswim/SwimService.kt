package io.github.quietswim

import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.ACTIVITY_RECOGNITION
import android.Manifest.permission.BODY_SENSORS
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.health.services.client.ExerciseUpdateCallback
import androidx.health.services.client.HealthServices
import androidx.health.services.client.clearUpdateCallback
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.ExerciseConfig
import androidx.health.services.client.data.ExerciseLapSummary
import androidx.health.services.client.data.ExerciseTrackedStatus
import androidx.health.services.client.data.ExerciseType
import androidx.health.services.client.data.ExerciseUpdate
import androidx.health.services.client.endExercise
import androidx.health.services.client.getCapabilities
import androidx.health.services.client.getCurrentExerciseInfo
import androidx.health.services.client.pauseExercise
import androidx.health.services.client.resumeExercise
import androidx.health.services.client.startExercise
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import io.github.quietswim.SwimSession.Problem
import io.github.quietswim.SwimSession.ProblemKind
import io.github.quietswim.core.ActiveCheckpoint
import io.github.quietswim.core.LengthSample
import io.github.quietswim.core.Phase
import io.github.quietswim.core.SwimConfig
import io.github.quietswim.core.SwimEvent
import io.github.quietswim.core.SwimMode
import io.github.quietswim.core.SwimState
import io.github.quietswim.core.reduce
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

/** Records a swim with Health Services, and keeps recording while the app is off screen. */
// Lint takes the public ExerciseTrackedStatus constants for private ones.
@SuppressLint("RestrictedApi")
class SwimService : LifecycleService() {
    private val app get() = application as QuietSwimApp
    private val session get() = app.session
    private val client by lazy { HealthServices.getClient(this).exerciseClient }

    /** Commands to Health Services run one at a time, in the order they were given. */
    private val commands = Mutex()
    private var exerciseEnded = CompletableDeferred<Unit>()
    private var latestStartId = 0
    private var lastSavedMs = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        latestStartId = startId
        when (intent?.action) {
            ACTION_START -> {
                val config = Json.decodeFromString<SwimConfig>(intent.getStringExtra(EXTRA_CONFIG)!!)
                val replaceOther = intent.getBooleanExtra(EXTRA_REPLACE, false)
                command { start(config, replaceOther, it) }
            }
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_END -> end()
            // A null intent means the system restarted us after killing the process.
            else -> command { recover(it) }
        }
        return START_STICKY
    }

    /** [block] gets the id to stop with, so that stopping never cuts off a newer request. */
    private fun command(block: suspend (startId: Int) -> Unit) {
        val startId = latestStartId
        lifecycleScope.launch { commands.withLock { block(startId) } }
    }

    // region Commands

    private suspend fun start(config: SwimConfig, replaceOther: Boolean, startId: Int) {
        if (session.swim.value != null) return
        session.problem.value = null
        session.starting.value = true
        try {
            val problem = tryStart(config, replaceOther)
            if (problem != null) {
                session.problem.value = Problem(problem, config)
                stopEverything(startId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not start the swim", e)
            session.problem.value = Problem(ProblemKind.Failed, config)
            stopEverything(startId)
        } finally {
            session.starting.value = false
        }
    }

    private suspend fun tryStart(config: SwimConfig, replaceOther: Boolean): ProblemKind? {
        val openWater = config.mode == SwimMode.OpenWater
        if (!granted(ACTIVITY_RECOGNITION) || (openWater && !granted(ACCESS_FINE_LOCATION))) {
            return ProblemKind.Permission
        }
        goForeground(config.mode, Phase.Active)

        val type = if (openWater) ExerciseType.SWIMMING_OPEN_WATER else ExerciseType.SWIMMING_POOL
        val capabilities = client.getCapabilities()
        if (type !in capabilities.supportedExerciseTypes) return ProblemKind.Unsupported

        val tracked = client.getCurrentExerciseInfo().exerciseTrackedStatus
        if (tracked == ExerciseTrackedStatus.OTHER_APP_IN_PROGRESS && !replaceOther) {
            return ProblemKind.OtherApp
        }

        val wanted = buildSet<DataType<*, *>> {
            add(DataType.DISTANCE_TOTAL)
            add(DataType.CALORIES_TOTAL)
            add(DataType.SWIMMING_STROKES)
            if (!openWater) add(DataType.SWIMMING_LAP_COUNT)
            if (granted(BODY_SENSORS)) add(DataType.HEART_RATE_BPM)
        }
        val supported = capabilities.getExerciseTypeCapabilities(type).supportedDataTypes

        exerciseEnded = CompletableDeferred()
        client.setUpdateCallback(callback)
        client.startExercise(
            ExerciseConfig(
                exerciseType = type,
                dataTypes = wanted intersect supported,
                isAutoPauseAndResumeEnabled = false,
                isGpsEnabled = openWater,
                swimmingPoolLengthMeters =
                    if (openWater) ExerciseConfig.SWIMMING_POOL_LENGTH_UNSPECIFIED
                    else config.pool.meters.toFloat(),
            ),
        )
        session.endedElsewhere.value = false
        session.locked.value = true
        update(SwimState(config, System.currentTimeMillis()), save = true)
        buzz()
        return null
    }

    private fun pause() {
        val swim = session.swim.value ?: return
        if (swim.phase != Phase.Active) return
        apply(SwimEvent.Pause(System.currentTimeMillis()), save = true)
        buzz()
        goForeground(swim.config.mode, Phase.Paused)
        command { attempt("pause") { client.pauseExercise() } }
    }

    private fun resume() {
        val swim = session.swim.value ?: return
        if (swim.phase != Phase.Paused) return
        session.locked.value = true
        apply(SwimEvent.Resume(System.currentTimeMillis()), save = true)
        buzz()
        goForeground(swim.config.mode, Phase.Active)
        command { attempt("resume") { client.resumeExercise() } }
    }

    private fun end() {
        val swim = session.swim.value ?: return
        if (swim.phase == Phase.Ended) return
        finish()
        buzz(FINISH_BUZZ_MS)
        command { startId ->
            attempt("end") { client.endExercise() }
            // The last lengths can arrive with the final update, just after ending.
            withTimeoutOrNull(FINAL_UPDATE_TIMEOUT_MS) { exerciseEnded.await() }
            stopEverything(startId)
        }
    }

    /** Picks a swim back up after the process died. Health Services keeps tracking meanwhile. */
    private suspend fun recover(startId: Int) {
        if (session.swim.value != null) return
        val saved = app.history.current()
        if (saved == null) {
            stopSelf(startId)
            return
        }
        try {
            val tracked = client.getCurrentExerciseInfo().exerciseTrackedStatus
            if (tracked == ExerciseTrackedStatus.OWNED_EXERCISE_IN_PROGRESS) {
                goForeground(saved.config.mode, saved.phase)
                session.locked.value = true
                update(saved, save = false)
                client.setUpdateCallback(callback)
                return
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not pick the swim back up", e)
        }
        // It ended while we were gone. The clock is only known up to the last save.
        app.history.add(saved.reduce(SwimEvent.End(saved.checkpoint.atMs)))
        stopEverything(startId)
    }

    private suspend fun attempt(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Health Services refused to $what", e)
        }
    }

    private suspend fun stopEverything(startId: Int) {
        attempt("clear the callback") { client.clearUpdateCallback(callback) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    // endregion

    // region Sensor updates

    private val callback = object : ExerciseUpdateCallback {
        override fun onExerciseUpdateReceived(update: ExerciseUpdate) {
            apply(readings(update))
            if (update.exerciseStateInfo.state.isEnded) {
                exerciseEnded.complete(Unit)
                val phase = session.swim.value?.phase
                if (phase == Phase.Active || phase == Phase.Paused) {
                    session.endedElsewhere.value = true
                    finish()
                    command { stopEverything(it) }
                }
            }
        }

        override fun onLapSummaryReceived(lapSummary: ExerciseLapSummary) = Unit
        override fun onRegistered() = Unit
        override fun onRegistrationFailed(throwable: Throwable) {
            Log.e(TAG, "Not receiving swim updates", throwable)
        }
        override fun onAvailabilityChanged(dataType: DataType<*, *>, availability: Availability) = Unit
    }

    private fun readings(update: ExerciseUpdate): SwimEvent.Readings {
        val metrics = update.latestMetrics
        val boot = Instant.ofEpochMilli(System.currentTimeMillis() - SystemClock.elapsedRealtime())
        return SwimEvent.Readings(
            lengths = metrics.getData(DataType.SWIMMING_LAP_COUNT).map {
                LengthSample(it.value.toInt(), it.getEndInstant(boot).toEpochMilli())
            },
            strokes = metrics.getData(DataType.SWIMMING_STROKES).sumOf { it.value }.toInt(),
            heartRates = metrics.getData(DataType.HEART_RATE_BPM).map { it.value.roundToInt() },
            distanceTotalMeters = metrics.getData(DataType.DISTANCE_TOTAL)?.total,
            caloriesTotal = metrics.getData(DataType.CALORIES_TOTAL)?.total,
            checkpoint = update.activeDurationCheckpoint?.let {
                ActiveCheckpoint(it.time.toEpochMilli(), it.activeDuration.toMillis())
            },
        )
    }

    // endregion

    // region State

    private fun apply(event: SwimEvent, save: Boolean = false) {
        val before = session.swim.value ?: return
        val after = before.reduce(event)
        val due = System.currentTimeMillis() - lastSavedMs > SAVE_INTERVAL_MS
        update(after, save = save || due || after.lengths != before.lengths)
    }

    private fun update(swim: SwimState, save: Boolean) {
        session.swim.value = swim
        if (!save) return
        lastSavedMs = System.currentTimeMillis()
        if (swim.phase == Phase.Ended) app.history.add(swim)
        else app.history.saveCurrent(swim)
    }

    private fun finish() = apply(SwimEvent.End(System.currentTimeMillis()), save = true)

    // endregion

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PERMISSION_GRANTED

    private fun buzz(ms: Long = 150) {
        getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun goForeground(mode: SwimMode, phase: Phase) {
        val health =
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0
        val location =
            if (mode == SwimMode.OpenWater) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(phase), health or location)
    }

    private fun notification(phase: Phase): Notification {
        // Low importance: it must never pop up over the swim.
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val text = getString(
            if (phase == Phase.Paused) R.string.notification_paused else R.string.notification_active,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_swim)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setOngoing(true)
            .setSilent(true)
        OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, builder)
            .setStaticIcon(R.drawable.ic_swim)
            .setTouchIntent(open)
            .setStatus(Status.Builder().addTemplate(text).build())
            .build()
            .apply(applicationContext)
        return builder.build()
    }

    companion object {
        const val ACTION_START = "io.github.quietswim.START"
        const val ACTION_PAUSE = "io.github.quietswim.PAUSE"
        const val ACTION_RESUME = "io.github.quietswim.RESUME"
        const val ACTION_END = "io.github.quietswim.END"
        const val ACTION_RECOVER = "io.github.quietswim.RECOVER"
        private const val EXTRA_CONFIG = "config"
        private const val EXTRA_REPLACE = "replace"
        private const val TAG = "SwimService"
        private const val CHANNEL = "swim"
        private const val NOTIFICATION_ID = 1
        /** Long enough to tell apart from the pause and resume buzz without looking. */
        private const val FINISH_BUZZ_MS = 600L
        private const val SAVE_INTERVAL_MS = 30_000L
        private const val FINAL_UPDATE_TIMEOUT_MS = 5_000L

        fun start(context: Context, config: SwimConfig, replaceOther: Boolean = false) {
            context.startService(
                Intent(context, SwimService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_CONFIG, Json.encodeToString(SwimConfig.serializer(), config))
                    .putExtra(EXTRA_REPLACE, replaceOther),
            )
        }

        fun send(context: Context, action: String) {
            context.startService(Intent(context, SwimService::class.java).setAction(action))
        }
    }
}
