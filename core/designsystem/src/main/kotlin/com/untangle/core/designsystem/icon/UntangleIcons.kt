package com.untangle.core.designsystem.icon

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.untangle.core.designsystem.R

/**
 * Untangle's custom icon set — the designer glyphs from the Figma "[Design] UX-UI"
 * **[Icon] sheet (node `31:1011`)**, shipped as vector drawables
 * (`res/drawable/ic_untangle_*.xml`) and exposed as composable [ImageVector] getters.
 *
 * These replace the Material Icons set (`Icons.*`) as the canonical glyph source;
 * **call-site migration is a follow-up step** (#97 2단계) — nothing consumes these yet,
 * and the `material-icons-extended` dependency stays until that migration lands.
 *
 * Conventions:
 * - Glyphs are authored on a **20×20 grid** ([Memo] alone is 24×24 — designer base size).
 *   Render size is the call site's concern via `Modifier.size(...)`; the designer size
 *   system is Huge 32 / Large 24 / Medium 20 / Small 16 / Tiny 12 (no dimens slots on
 *   purpose — icons scale freely).
 * - All drawables are normalised to **opaque black** and recoloured with `Icon(tint = ...)`
 *   (theme tokens), never by editing the asset.
 * - Property names translate the Figma suffix shorthand (`Arrow_r` → [ArrowRight],
 *   `Meatball_v` → [MeatballVertical]); each getter carries its Figma symbol node id
 *   so re-exports stay mechanical. (`Icon/!Blank` `76:167` is a sheet placeholder —
 *   intentionally not shipped.)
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

    /** Figma Icon/Meatball_v `79:205` — vertical 3-dot overflow. */
    val MeatballVertical: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_meatball_v)

    /** Figma Icon/Meatball_h `126:3158` — horizontal 3-dot overflow. */
    val MeatballHorizontal: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_meatball_h)

    /** Figma Icon/Menu `174:4325` — 3-line hamburger. */
    val Menu: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_menu)

    /** Figma Icon/Handle `189:12900` — 2-line drag handle. */
    val Handle: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_handle)

    /** Figma Icon/Arrow_r `79:815` — chevron right. */
    val ArrowRight: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_arrow_r)

    /** Figma Icon/Arrow_l `82:1316` — chevron left. */
    val ArrowLeft: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_arrow_l)

    /** Figma Icon/Arrow_u `82:1315` — chevron up. */
    val ArrowUp: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_arrow_u)

    /** Figma Icon/Arrow_d `82:1314` — chevron down. */
    val ArrowDown: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_arrow_d)

    /** Figma Icon/Align `79:502` — up/down sort arrows. */
    val Align: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_align)

    /** Figma Icon/Refresh `79:501` — circular arrows. */
    val Refresh: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_refresh)

    /** Figma Icon/Check `79:167`. */
    val Check: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_check)

    /** Figma Icon/Star `79:543` — sparkle star (AI accent). */
    val Star: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_star)

    /** Figma Icon/Flag `79:718` — priority flag. */
    val Flag: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_flag)

    /** Figma Icon/Time `79:755` — clock. */
    val Time: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_time)

    /** Figma Icon/Checkboard `79:789` — clipboard with check. */
    val Checkboard: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_checkboard)

    /** Figma Icon/Box `82:2341` — archive/storage box. */
    val Box: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_box)

    /** Figma Icon/Scissors `110:2411` — split/쪼개기. */
    val Scissors: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_scissors)

    /** Figma Icon/Target `110:2410`. */
    val Target: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_target)

    /** Figma Icon/Message `110:2409` — chat bubble. */
    val Message: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_message)

    /** Figma Icon/Pen `196:15365` — edit. */
    val Pen: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_pen)

    /** Figma Icon/Trash `196:15364` — delete. */
    val Trash: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_trash)

    /** Figma Icon/Memo `196:16152` — note sheet. 24×24 designer base (only non-20 glyph). */
    val Memo: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_memo)

    /** Figma Icon/Send `112:679` — up arrow (chat send). */
    val Send: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_send)

    /** Designer-provided 좋아요 glyph (#117 AI 응답 피드백). 24×24 designer base (like [Memo]). */
    val ThumbsUp: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_thumbs_up)

    /** Designer-provided 신고 glyph (#117 AI 응답 피드백). 24×24 designer base (like [Memo]). */
    val ThumbsDown: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_thumbs_down)

    /**
     * [ThumbsUp]의 weight 변형 (#134) — path는 동일하고 strokeWidth만 2 → 2.6으로 굵다. 피드백 행이
     * 좋아요 **활성** 상태를 검정 bold로 표시할 때 쓴다.
     */
    val ThumbsUpBold: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_thumbs_up_bold)

    /**
     * [ThumbsDown]의 weight 변형 (#134) — path는 동일하고 strokeWidth만 2 → 2.6으로 굵다. 신고가
     * **접수 완료**된 메시지의 완료 표시를 검정 bold로 그릴 때 쓴다.
     */
    val ThumbsDownBold: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_thumbs_down_bold)

    /**
     * 홈 카드 하위작업 개수 `n/m` 선행 체인 글리프 (#133).
     *
     * 출처는 Figma `[Icon]` 시트가 아니라 **claude.ai/design 목업
     * `Tangle Prototype.dc.html` 홈 화면**(카드 메타 행)이라 node id가 없다.
     * 16×16 design base (목업 렌더 크기는 13 — 호출부 `Modifier.size(...)` 소관).
     */
    val Link: ImageVector
        @Composable get() = ImageVector.vectorResource(R.drawable.ic_untangle_link)
}
