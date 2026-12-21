package com.popovicialinc.gama

import android.content.Context
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.delay

/** Executes Tasker renderer changes outside BroadcastReceiver's ANR deadline. */
class TaskerRendererWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val WORK_NAME = "gama_tasker_renderer"
        const val INPUT_RENDERER = "renderer"
        const val INPUT_AGGRESSIVE = "aggressive"
        private const val BACKEND_WAIT_MS = 15_000L
        private const val BACKEND_POLL_MS = 500L
        private const val MAX_ATTEMPTS = 5
    }

    override suspend fun doWork(): Result {
        val target = inputData.getString(INPUT_RENDERER) ?: return Result.failure()
        val prefs = applicationContext.getSharedPreferences("gama_prefs", Context.MODE_PRIVATE)
        // Automations are conservative by default. They never inherit the
        // interactive UI's restart settings; only an explicit Tasker aggressive
        // extra can restart third-party apps.
        val aggressive = inputData.getBoolean(INPUT_AGGRESSIVE, false)
        val excludedApps = prefs.getStringSet("excluded_apps", emptySet()) ?: emptySet()

        // A Tasker broadcast can cold-start GAMA without ever creating the
        // activity that normally observes Shizuku's binder. On Android builds
        // where the binder arrives shortly after process startup, an immediate
        // one-shot check would discard an otherwise valid automation request.
        if (!waitForBackend()) {
            val isLastAttempt = runAttemptCount >= MAX_ATTEMPTS - 1
            if (isLastAttempt) {
                RendererActionHistory.record(
                    prefs,
                    "Tasker",
                    target,
                    false,
                    "No privileged backend became ready after Tasker requested the switch."
                )
            }
            return if (isLastAttempt) Result.failure() else Result.retry()
        }

        val result = RendererController.switch(
            applicationContext,
            RendererController.Request(
                target = target,
                source = "Tasker",
                aggressiveMode = aggressive,
                excludedApps = excludedApps
            )
        )
        if (!result.verified) {
            val isLastAttempt = runAttemptCount >= MAX_ATTEMPTS - 1
            if (isLastAttempt) {
                RendererActionHistory.record(prefs, "Tasker", target, false, result.message)
            }
            return if (isLastAttempt) Result.failure() else Result.retry()
        }

        return Result.success()
    }

    private suspend fun waitForBackend(): Boolean {
        val deadline = SystemClock.elapsedRealtime() + BACKEND_WAIT_MS
        while (true) {
            if (ShizukuHelper.isBackendReady()) {
                // Shizuku can report a live binder just before its process
                // spawner is accepting shell requests. Let it settle briefly.
                delay(BACKEND_POLL_MS)
                if (ShizukuHelper.isBackendReady()) return true
            }
            if (SystemClock.elapsedRealtime() >= deadline) return false
            delay(BACKEND_POLL_MS)
        }
    }
}
