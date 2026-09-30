---
name: figma-remote-edit
description: "Untangle 디자인 파일을 원격 Figma MCP(`use_figma`)로 편집할 때의 실측 제약 — Pretendard 텍스트 편집 실패('The font family \"Pretendard\" does not exist'), 실패한 스크립트의 롤백, SECTION 자식 좌표, 이름이 중복된 컴포넌트 세트 판별. Figma 노드를 만들거나 고치기 전, 또는 이 오류를 만났을 때 사용. 파일 key와 페이지 node id는 자동 메모리에 있다."
---

<!-- learn-eval 2026-09-28 -->
# 원격 Figma MCP 편집 제약

원격 MCP(`mcp.figma.com`)는 클라우드에서 실행된다. 로컬 데스크톱 앱의 `figma-dev-mode` MCP는 읽기 전용이다.

1. **Pretendard 폰트를 로드할 수 없다.** 원격 MCP는 로컬 설치 폰트에 접근하지 못하므로, Pretendard가 적용된 기존 텍스트는 characters 편집조차 실패하고 `Title/*`·`Subtitle/*`·`Display/*`·`Button/Button1` 텍스트 스타일도 적용할 수 없다. 우회는 둘이다 — ① 그 텍스트 노드를 지우고 SF Pro(Semibold/Medium/Regular)로 새로 만든 뒤, 사용자가 데스크톱에서 텍스트 스타일을 일괄 적용한다(SF Pro는 한글 글리프가 정상 렌더된다) ② 기존 컴포넌트를 인스턴스로 재사용해 텍스트를 건드리지 않는다.
2. **`use_figma` 스크립트는 오류가 나면 전체가 롤백된다.** clone 뒤 폰트 로드에서 실패해도 clone된 노드가 남지 않으므로, 고친 스크립트를 그대로 다시 돌려도 중복 노드가 생기지 않는다.
3. **SECTION 자식의 `x`/`y`는 섹션 기준 상대 좌표다.** 절대 좌표를 넣으면 자식이 섹션 밖으로 밀려나 렌더 경계만 커진다(`absoluteBoundingBox`로 확인). FRAME 자식과 좌표계가 다르다.
4. **컴포넌트 세트 이름이 중복될 수 있다.** 예: `182:12055`(소요시간 칩)가 `Btn/Priority`로 잘못 이름 붙어 `180:11617`(우선순위 칩)과 같다. 인스턴스를 판별할 때는 이름이 아니라 `(await inst.getMainComponentAsync()).parent.id`로 세트 ID를 비교한다.
5. **`get_metadata`는 활성 페이지만 나열한다.** 다른 페이지는 node id가 있어야 한다 — 메모리의 node 맵을 보고, 맵 뒤에 생긴 페이지는 사용자에게 링크를 받는다.
