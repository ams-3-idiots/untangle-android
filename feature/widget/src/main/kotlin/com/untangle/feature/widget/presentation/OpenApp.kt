package com.untangle.feature.widget.presentation

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.appwidget.action.actionStartActivity

/** 로그인 게이트를 한 Activity에 유지하고 feature → app 의존 없이 정규화된 이름으로 연다. */
private const val MAIN_ACTIVITY = "com.untangle.app.MainActivity"

/** 위젯의 모든 앱 진입은 이 하나로 나간다 — [uri] 가 계획 탭의 오늘·추가·할 일 중 어디로 갈지를 정한다. */
@Composable
internal fun openApp(uri: Uri): Action = actionStartActivity(
    Intent(Intent.ACTION_VIEW, uri).setComponent(
        ComponentName(LocalContext.current.packageName, MAIN_ACTIVITY),
    ),
)
