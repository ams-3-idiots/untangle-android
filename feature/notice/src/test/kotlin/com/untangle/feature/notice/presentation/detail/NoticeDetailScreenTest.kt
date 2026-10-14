package com.untangle.feature.notice.presentation.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.notice.domain.model.Notice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w402dp-h874dp")
@LooperMode(LooperMode.Mode.PAUSED)
class NoticeDetailScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `사진이 없는 소식은 날짜 제목 평문 본문을 그리고 끝까지 스크롤된다`() {
        val body = (1..30).joinToString("\n") { line -> "**마크다운 아님** $line" }
        compose.setContent {
            UntangleTheme {
                Box(Modifier.requiredSize(width = 402.dp, height = 874.dp)) {
                    NoticeDetailScreen(
                        state = NoticeDetailContract.State(notice = notice(body)),
                        onIntent = {},
                    )
                }
            }
        }

        compose.onNodeWithText("소식").assertIsDisplayed()
        compose.onNodeWithText("2026년 9월 30일").assertIsDisplayed()
        compose.onNodeWithText("업데이트 소식").assertIsDisplayed()
        compose.onAllNodesWithTag(NOTICE_IMAGE_TAG).assertCountEquals(0)
        compose.onNodeWithText(body).performScrollTo().assertIsDisplayed()
    }

    private fun notice(body: String) = Notice(
        id = "notice-1",
        title = "업데이트 소식",
        body = body,
        imageUrl = null,
        createdAt = Instant.parse("2026-09-30T03:00:00Z"),
        isPersonal = false,
    )

    private companion object {
        const val NOTICE_IMAGE_TAG = "notice_image"
    }
}
