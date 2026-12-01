package com.example.herdmanagementmobile.data.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.herdmanagementmobile.MainActivity
import com.example.herdmanagementmobile.R
import com.example.herdmanagementmobile.domain.reminders.DeadlineReminder
import com.example.herdmanagementmobile.domain.reminders.Reminders
import com.example.herdmanagementmobile.domain.reminders.WithdrawalEndReminder
import com.example.herdmanagementmobile.domain.text.zgloszen
import com.example.herdmanagementmobile.ui.navigation.Route
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Publikuje przypomnienia w obszarze powiadomień. Każdy rodzaj ma własny kanał, więc
 * hodowca może w ustawieniach systemu wyciszyć np. same karencje.
 *
 * Powiadomienia są zbiorcze — jedno o terminach i jedno o karencjach — i zastępują
 * poprzednie tego samego rodzaju, zamiast zasypywać pasek osobnymi wpisami.
 */
@Singleton
class ReminderNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun canNotify(): Boolean {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun ensureChannels() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_DEADLINES,
                "Terminy zgłoszeń IRZplus",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = "Zgłoszenia, którym kończy się 7-dniowy termin, i zgłoszenia odrzucone." },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_WITHDRAWAL,
                "Koniec karencji",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "Ostatni dzień karencji po leczeniu." },
        )
    }

    fun show(reminders: Reminders): Int {
        if (!canNotify()) return 0
        ensureChannels()
        var posted = 0
        if (reminders.deadlines.isNotEmpty()) {
            post(ID_DEADLINES, deadlinesNotification(reminders.deadlines))
            posted++
        }
        if (reminders.withdrawalEnds.isNotEmpty()) {
            post(ID_WITHDRAWAL, withdrawalNotification(reminders.withdrawalEnds))
            posted++
        }
        return posted
    }

    private fun deadlinesNotification(items: List<DeadlineReminder>): NotificationCompat.Builder {
        val first = items.first()
        val overdue = items.count { !it.rejected && it.daysLeft < 0 }
        val title = if (items.size == 1) {
            "Zgłoszenie do IRZplus: ${first.animalLabel}"
        } else {
            val noun = zgloszen(items.size)
            "${items.size} $noun ${if (noun == "zgłoszenia") "czekają" else "czeka"} na IRZplus"
        }
        val text = if (items.size == 1) {
            first.line
        } else {
            listOfNotNull(
                overdue.takeIf { it > 0 }?.let { "po terminie: $it" },
                items.count { it.rejected }.takeIf { it > 0 }?.let { "odrzucone: $it" },
                items.count { !it.rejected && it.daysLeft >= 0 }.takeIf { it > 0 }?.let { "termin wkrótce: $it" },
            ).joinToString(" · ")
        }
        return base(CHANNEL_DEADLINES, title, text, openRoute = Route.Compliance.path)
            .setStyle(inbox(items.map { it.line }, text))
            .setPriority(
                if (overdue > 0) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT,
            )
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
    }

    private fun withdrawalNotification(items: List<WithdrawalEndReminder>): NotificationCompat.Builder {
        val single = items.singleOrNull()
        return if (single != null) {
            val text = "Dziś ostatni dzień karencji po leku ${single.drug}. Od jutra mleko i mięso " +
                "mogą wrócić do obrotu."
            base(
                CHANNEL_WITHDRAWAL,
                "Koniec karencji: ${single.animalLabel}",
                text,
                openRoute = Route.AnimalDetail.build(single.animalId),
            ).setStyle(NotificationCompat.BigTextStyle().bigText(text))
        } else {
            val text = "Dziś ostatni dzień karencji — od jutra mleko i mięso mogą wrócić do obrotu."
            base(
                CHANNEL_WITHDRAWAL,
                "Koniec karencji u ${items.size} sztuk",
                text,
                openRoute = Route.AnimalList.path,
            ).setStyle(inbox(items.map { "${it.animalLabel} · ${it.drug}" }, text))
        }
    }

    private fun base(
        channel: String,
        title: String,
        text: String,
        openRoute: String,
    ): NotificationCompat.Builder =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification_herd)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent(openRoute))
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)

    private fun inbox(lines: List<String>, summary: String): NotificationCompat.InboxStyle =
        NotificationCompat.InboxStyle().also { style ->
            lines.take(MAX_LINES).forEach(style::addLine)
            if (lines.size > MAX_LINES) style.setSummaryText("i ${lines.size - MAX_LINES} więcej")
            else style.setSummaryText(summary)
        }

    /** Otwiera aplikację na wskazanym ekranie (zob. [MainActivity.EXTRA_OPEN_ROUTE]). */
    private fun openIntent(route: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            route.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    @android.annotation.SuppressLint("MissingPermission") // sprawdzane w canNotify()
    private fun post(id: Int, builder: NotificationCompat.Builder) {
        NotificationManagerCompat.from(context).notify(id, builder.build())
    }

    private companion object {
        const val CHANNEL_DEADLINES = "irz_deadlines"
        const val CHANNEL_WITHDRAWAL = "withdrawal_end"
        const val ID_DEADLINES = 1001
        const val ID_WITHDRAWAL = 1002
        const val MAX_LINES = 6
    }
}
