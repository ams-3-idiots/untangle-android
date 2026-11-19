package com.untangle.core.calendar

/** 연결한 캘린더가 기기에 없다. 쓰지 않았다. */
class CalendarNotFoundException : IllegalStateException("연결한 캘린더를 기기에서 찾지 못했습니다")

/** 그 회차가 없거나 연결한 캘린더의 일정이 아니다. 쓰지 않았다. */
class CalendarEventNotFoundException : IllegalStateException("기기 캘린더에서 일정을 찾지 못했습니다")

/** 동기화 계정의 자동 동기화나 그 계정의 캘린더 동기화가 꺼져 있다. 쓰지 않았다. */
class CalendarSyncDisabledException : IllegalStateException("캘린더 계정의 동기화가 꺼져 있습니다")
