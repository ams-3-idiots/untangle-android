package com.untangle.feature.chat.presentation

import com.untangle.feature.chat.domain.model.HomeSnapshot

/**
 * 챗을 열었을 때(그리고 저장/스킵으로 한 단계가 끝났을 때) **어떤 대화로 시작할지** (#148).
 *
 * 온보딩을 끝낸 사용자에게는 4모드 칩 picker를 더 이상 보여주지 않는다 — "무엇을 할지 고르라"는
 * 질문 자체가 ADHD 사용자에게 또 하나의 결정이라, 대신 **오늘 배정된 할 일 개수**([HomeSnapshot])로
 * 알맞은 플로우를 자동으로 연다. "오늘 할 일 3개"([BD_PICK_LIMIT])가 그 판정의 기준선이다.
 *
 * 진입 판정은 [toChatEntry] 하나로 끝나고(순수 함수 — UI 없이 테스트한다), 리듀서는
 * [ChatContract.Event.EntryResolved]로 결과만 받는다. Feature-local, `internal`.
 */
internal sealed interface ChatEntry {

    /**
     * 기존 동작 그대로 — 진입 정책이 개입하지 않는 경로. 온보딩(`onboarding = true`)·컨텍스트 진입
     * (`ChatRoute.itemId`)·Revisit의 BD 직행(`ChatRoute.startMode`, #141)이 여기 해당한다. 세 경로는
     * 각자 자기 진입 계약이 있어서 개수 판정이 그 위에 대화를 하나 더 얹으면 안 된다.
     */
    data object Standard : ChatEntry

    /** 오늘 배정된 할 일이 **0개** — 인사 후 곧바로 생각 쏟아내기를 시작한다(픽 상한 3). */
    data object FreshStart : ChatEntry

    /**
     * 오늘 배정이 **1~2개** — 남은 일을 되짚어주고 [remaining]개를 더 고르도록 권한다.
     *
     * @param titles 아직 끝내지 않은 할 일 제목(안내 문구용, DAO 정렬 순서).
     * @param remaining 3개를 채우기까지 더 고를 수 있는 수 = 그대로 이 세션의 BD 픽 상한.
     * @param canSplit 미완료가 하나라도 있어 [쪼개기] 칩을 띄울 수 있는가(전부 완료면 쪼갤 대상이
     *   없으므로 [쏟아내기] 칩만 남긴다).
     */
    data class Refill(
        val titles: List<String>,
        val remaining: Int,
        val canSplit: Boolean,
    ) : ChatEntry

    /**
     * 오늘 배정이 **3개 이상 + 미완료가 있음** — 더 담을 자리가 없으니 담기 대신 **쪼개기**만
     * 제안한다(대상 선택 카드 + 입력바 비활성).
     */
    data object SplitOnly : ChatEntry

    /** 오늘 배정이 **3개 이상 + 전부 완료** — 축하만 하고 대화를 열지 않는다(입력바 비활성). */
    data object AllDone : ChatEntry
}

/**
 * 오늘 홈 스냅샷 → 진입 분기 (#148, 확정 정책 5분기). 순수 함수라 ViewModel 없이 경계값을 고정할 수
 * 있다. 순서가 곧 정책이다: 0개 → 새로 시작, 3개 이상이면 (미완료 유무로) 축하/쪼개기, 그 사이는
 * 채우기.
 */
internal fun HomeSnapshot.toChatEntry(): ChatEntry = when {
    total == 0 -> ChatEntry.FreshStart
    total >= BD_PICK_LIMIT && activeTasks.isEmpty() -> ChatEntry.AllDone
    total >= BD_PICK_LIMIT -> ChatEntry.SplitOnly
    else -> ChatEntry.Refill(
        titles = activeTasks.map { it.title },
        remaining = BD_PICK_LIMIT - total,
        canSplit = activeTasks.isNotEmpty(),
    )
}

/**
 * 이 세션의 BD 픽 상한 (#148) — 오늘 이미 배정된 만큼을 3개에서 뺀 수. 1 미만으로는 내려가지
 * 않는다(0이면 카드에서 아무것도 고를 수 없어 저장 CTA가 영구 비활성이 된다 — 그 상황은 애초에
 * [ChatEntry.SplitOnly]/[ChatEntry.AllDone]로 갈라져 BD가 열리지 않지만, 파생값 자체는 방어적으로
 * 유효 범위를 지킨다).
 */
internal fun HomeSnapshot.pickLimit(): Int = (BD_PICK_LIMIT - total).coerceIn(1, BD_PICK_LIMIT)
