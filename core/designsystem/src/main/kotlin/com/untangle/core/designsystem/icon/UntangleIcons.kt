package com.untangle.core.designsystem.icon

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.untangle.core.designsystem.R

/**
 * Figma "[Design] UX-UI" [Icon] 시트 `31:1011` — 각 getter의 node id가 재export 앵커다
 * (프로퍼티명은 Figma 접미 약칭을 푼 것: `Arrow_r` → [ArrowRight]).
 *
 * 글리프는 20×20 그리드로 그려졌고([Memo]·Thumbs 계열 24×24, [Link] 16×16, [Tangle] 54×54,
 * [TangleFace] 68×68) 렌더 크기는 호출부 `Modifier.size(...)` 소관. 애셋은 [TangleFace]를 빼고 전부
 * 불투명 검정으로 정규화돼 있어 색은 `Icon(tint = ...)`로만 준다 — 애셋을 고쳐 칠하지 않는다.
 */
object UntangleIcons {

    /** Figma Icon/Plus `75:85`. */
    val Plus: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_plus)

    /** Figma Icon/X `196:16162`. */
    val X: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_x)

    /** Figma Icon/Setting `75:87`. */
    val Setting: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_setting)

    /** Figma Icon/Meatball_v `79:205`. */
    val MeatballVertical: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_meatball_v)

    /** Figma Icon/Meatball_h `126:3158`. */
    val MeatballHorizontal: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_meatball_h)

    /** Figma Icon/Menu `174:4325`. */
    val Menu: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_menu)

    /** Figma Icon/Handle `189:12900`. */
    val Handle: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_handle)

    /** Figma Icon/Arrow_r `79:815`. */
    val ArrowRight: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_arrow_r)

    /** Figma Icon/Arrow_l `82:1316`. */
    val ArrowLeft: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_arrow_l)

    /** Figma Icon/Arrow_u `82:1315`. */
    val ArrowUp: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_arrow_u)

    /** Figma Icon/Arrow_d `82:1314`. */
    val ArrowDown: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_arrow_d)

    /** Figma Icon/Align `79:502`. */
    val Align: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_align)

    /** Figma Icon/Refresh `79:501`. */
    val Refresh: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_refresh)

    /** Figma Icon/Check `79:167`. */
    val Check: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_check)

    /** Figma Icon/Star `79:543`. */
    val Star: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_star)

    /** Figma Icon/Flag `79:718`. */
    val Flag: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_flag)

    /** Figma Icon/Time `79:755`. */
    val Time: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_time)

    /** Figma Icon/Alarm `728:511`. */
    val Alarm: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_alarm)

    /** Figma Icon/Checkboard `79:789`. */
    val Checkboard: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_checkboard)

    /** Figma Icon/Calendar `1518:681`. */
    val Calendar: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_calendar)

    /** Figma Icon/Box `82:2341`. */
    val Box: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_box)

    /** Figma Icon/Scissors `110:2411`. */
    val Scissors: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_scissors)

    /** Figma Icon/Target `110:2410`. */
    val Target: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_target)

    /** Figma Icon/Message `110:2409`. */
    val Message: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_message)

    /** Figma Icon/Megaphone `2055:42750`. */
    val Megaphone: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_megaphone)

    /** Figma Icon/Pen `196:15365`. */
    val Pen: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_pen)

    /** Figma Icon/Trash `196:15364`. */
    val Trash: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_trash)

    /** Figma Icon/Mic `2244:54659`. */
    val Mic: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_mic)

    /** Figma Icon/Memo `196:16152`. */
    val Memo: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_memo)

    /** Figma Icon/Send `112:679`. */
    val Send: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_send)

    /** 디자이너 제공 글리프 — Figma [Icon] 시트 밖. */
    val ThumbsUp: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_thumbs_up)

    /** 디자이너 제공 글리프 — Figma [Icon] 시트 밖. */
    val ThumbsDown: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_thumbs_down)

    /** [ThumbsUp]의 weight 변형 — path 동일, `strokeWidth`만 2 → 2.6(원본 수정 시 동반 갱신). */
    val ThumbsUpBold: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_thumbs_up_bold)

    /** [ThumbsDown]의 weight 변형 — path 동일, `strokeWidth`만 2 → 2.6(원본 수정 시 동반 갱신). */
    val ThumbsDownBold: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_thumbs_down_bold)

    /** Figma Icon/Shield `845:590`. */
    val Shield: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_shield)

    /** 출처가 claude.ai/design 목업(`Tangle Prototype.dc.html`)이라 Figma node id가 없다. */
    val Link: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_link)

    /**
     * Figma Etc/Tangle `112:572`의 단색 실루엣 — 색이 살아남지 못하는 표면(알림 small icon)용이다.
     * 색이 있는 마스코트가 필요하면 [TangleFace]를 쓴다.
     */
    val Tangle: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_tangle)

    /**
     * Figma Btn/FAB `112:647` 안의 Etc/Tangle(Eye=Up) — 그라데이션과 눈 색이 자산에 들어 있는 원형 얼굴이다.
     * 틴트하면 색이 지워지므로 `Image`로 그리거나 `Icon(tint = Color.Unspecified)`로 그린다.
     */
    val TangleFace: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_tangle_face)
}
