package com.example.herdmanagementmobile.data.reminders

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.herdmanagementmobile.data.repository.AnimalRepository
import com.example.herdmanagementmobile.data.repository.EventRepository
import com.example.herdmanagementmobile.data.repository.TreatmentRepository
import com.example.herdmanagementmobile.data.settings.ReminderSettingsRepository
import com.example.herdmanagementmobile.domain.reminders.ReminderPlanner
import com.example.herdmanagementmobile.domain.reminders.Reminders
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Zbiera dane z ewidencji, wybiera przypomnienia na dziś ([ReminderPlanner]) i pokazuje
 * je jako powiadomienia. Działa na lokalnej bazie, więc przypomina także bez zasięgu.
 */
@Singleton
class ReminderService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val events: EventRepository,
    private val treatments: TreatmentRepository,
    private val animals: AnimalRepository,
    private val notifier: ReminderNotifier,
    private val settings: ReminderSettingsRepository,
) {

    suspend fun today(): Reminders = ReminderPlanner.plan(
        compliance = events.observeComplianceItems().first(),
        treatments = treatments.all(),
        animals = animals.observeAnimals().first(),
        today = LocalDate.now(),
    )

    /** @return liczba opublikowanych powiadomień (0, gdy przypomnienia są wyłączone). */
    suspend fun notifyNow(): Int {
        if (!settings.current().enabled) return 0
        return notifier.show(today())
    }

    /**
     * Planuje codzienne sprawdzenie o [HOUR]:00. Polityka KEEP sprawia, że kolejne starty
     * aplikacji nie przesuwają harmonogramu.
     */
    fun scheduleDaily() {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(LocalTime.of(HOUR, 0))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    private companion object {
        const val WORK_NAME = "daily_reminders"

        /** Godzina porannego obrządku — wtedy hodowca i tak bierze telefon do ręki. */
        const val HOUR = 7
    }
}

@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val reminders: ReminderService,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        reminders.notifyNow()
        return Result.success()
    }
}
