package com.untangle.feature.timer.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.untangle.core.designsystem.R as DesignsystemR
import com.untangle.feature.timer.R
import com.untangle.feature.timer.domain.model.TimerPhase
import com.untangle.feature.timer.service.ACTION_PAUSE
import com.untangle.feature.timer.service.ACTION_RESUME
import com.untangle.feature.timer.service.timerCommandIntent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private const val CHANNEL_ID = "timer_session"

/**
 * 이 모듈은 `app`을 의존할 수 없어 여는 Activity를 클래스가 아니라 FQCN 문자열로 가리킨다 —
 * Activity를 리네임하면 이 문자열을 함께 고쳐야 한다.
 */
private const val MAIN_ACTIVITY = "com.untangle.app.MainActivity"

/** foreground 알림 id — `startForeground`와 갱신·취소가 같은 id를 써야 한 장으로 겹친다. */
internal const val TIMER_NOTIFICATION_ID = 1403

internal class TimerNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    // 채널 생성은 멱등이라 여기서 부른다 — 이 클래스 밖에 초기화 지점을 두면 그 호출 순서가 계약이 된다.
    private val manager = NotificationManagerCompat.from(context).also {
        it.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.timer_channel_name),
                // 진행 중 알림이라 헤드업으로 뜨면 방해가 된다.
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    fun build(title: String, remainingMillis: Long, phase: TimerPhase): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(DesignsystemR.drawable.ic_untangle_tangle)
            .setContentTitle(title)
            .setContentText(
                if (phase == TimerPhase.FINISHED) context.getString(R.string.timer_finished_body)
                else formatRemaining(context, remainingMillis),
            )
            .setContentIntent(openApp())
            .setOngoing(true)
            // 매 초 다시 게시하므로 게시 시각을 숨긴다 — 남은 시간과 나란히 놓이면 둘이 섞여 읽힌다.
            .setShowWhen(false)
        // 시간이 흐르지 않는 상태(완료·휴식)에는 누를 것이 없다 — 다음 갈래는 화면이 묻는다.
        val command = when (phase) {
            TimerPhase.RUNNING -> R.string.timer_stop_button to ACTION_PAUSE
            TimerPhase.PAUSED -> R.string.timer_resume_button to ACTION_RESUME
            else -> null
        }
        if (command != null) {
            // 액션 아이콘은 API 24+ 알림 템플릿이 그리지 않는다.
            builder.addAction(0, context.getString(command.first), commandIntent(command.second))
        }
        return builder.build()
    }

    fun show(title: String, remainingMillis: Long, phase: TimerPhase) {
        manager.notify(TIMER_NOTIFICATION_ID, build(title, remainingMillis, phase))
    }

    fun cancel() {
        manager.cancel(TIMER_NOTIFICATION_ID)
    }

    /**
     * 알림 액션은 서비스로 직행한다. 서비스가 이미 내려갔을 수 있어 `getForegroundService`여야
     * 백그라운드 시작 제한에 걸리지 않는다.
     */
    private fun commandIntent(action: String): PendingIntent =
        PendingIntent.getForegroundService(
            context,
            0,
            timerCommandIntent(context, action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun openApp(): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent()
                .setClassName(context, MAIN_ACTIVITY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

/** 올림 — 마지막 1초가 00:00으로 보이면 아직 남은 시간을 끝난 것으로 읽는다. */
internal fun formatRemaining(context: Context, millis: Long): String {
    val seconds = (millis + 999) / 1000
    return context.getString(R.string.timer_remaining_format, seconds / 60, seconds % 60)
}
