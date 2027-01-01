package com.taehyeon.workcalendar

/**
 * v1.0.1 알람 소리 · 진동 재생 주체 (포그라운드 서비스 ↔ 울림 화면 중복 재생 방지 상태).
 *
 *  - 화면이 켜져 있을 때도 소리 · 진동이 즉시 울리도록 [AlarmRingService] 가 재생을 맡습니다.
 *  - 서비스 시작이 실패한 폴백에서만 [AlarmRingActivity] 가 직접 재생합니다.
 *  - 상태 전이는 이 파일의 순수 Kotlin 객체가 관리해 JVM 단위 테스트로 검증합니다.
 */
enum class RingSoundOwner {
    /** 아무도 재생하지 않음. */
    NONE,
    /** 수신기가 포그라운드 서비스 시작을 요청한 직후 (서비스 onStartCommand 전). */
    SERVICE_STARTING,
    /** 포그라운드 서비스가 소리 · 진동을 재생 중. */
    SERVICE_RINGING,
    /** 서비스 시작 실패 폴백 등으로 울림 화면이 직접 재생 중. */
    ACTIVITY_RINGING
}

object AlarmRingSession {

    @Volatile
    private var owner: RingSoundOwner = RingSoundOwner.NONE

    @Synchronized
    fun owner(): RingSoundOwner = owner

    @Synchronized
    fun isServiceRinging(): Boolean = owner == RingSoundOwner.SERVICE_RINGING

    /**
     * 수신기가 `startForegroundService()` 를 호출하기 전에 부릅니다.
     *  - 아무도 재생 중이 아니거나( NONE ) 화면 폴백 재생 중이면 → 서비스 대기 상태로 바꿉니다.
     *  - 이미 서비스가 재생 중이면 그대로 둡니다(다른 알람이 동시에 · 이어서 울린 경우).
     */
    @Synchronized
    fun beforeStartService() {
        if (owner == RingSoundOwner.NONE || owner == RingSoundOwner.ACTIVITY_RINGING) {
            owner = RingSoundOwner.SERVICE_STARTING
        }
    }

    /**
     * 서비스가 `startForeground()` 를 성공한 뒤 부릅니다.
     * @return true면 이 서비스가 소리 · 진동을 새로 재생해야 함. false면 이미 재생 중이라 중복 재생 금지.
     */
    @Synchronized
    fun serviceStartForeground(): Boolean {
        if (owner == RingSoundOwner.SERVICE_RINGING) return false
        owner = RingSoundOwner.SERVICE_RINGING
        return true
    }

    /**
     * 서비스 시작 실패(예외 · startForeground 실패) 시 부릅니다.
     * @return true면 SERVICE_STARTING → NONE 으로 되돌려 화면 폴백이 소리를 맡을 수 있음.
     */
    @Synchronized
    fun serviceFailedToStart(): Boolean {
        if (owner == RingSoundOwner.SERVICE_STARTING) {
            owner = RingSoundOwner.NONE
            return true
        }
        return false
    }

    /**
     * 울림 화면이 소리를 직접 재생하기 전에 부릅니다.
     * @return true면 화면이 직접 재생(폴백). false면 서비스가 재생 중이거나 이미 화면이 재생 중이라 중복 재생 금지.
     */
    @Synchronized
    fun claimForActivity(): Boolean {
        if (owner == RingSoundOwner.NONE) {
            owner = RingSoundOwner.ACTIVITY_RINGING
            return true
        }
        return false
    }

    /** 울림 화면이 직접 재생하던 소리를 멈추거나 화면이 닫힐 때 부릅니다. */
    @Synchronized
    fun releaseFromActivity() {
        if (owner == RingSoundOwner.ACTIVITY_RINGING) owner = RingSoundOwner.NONE
    }

    /** 서비스가 완전히 종료(onDestroy)될 때 부릅니다. */
    @Synchronized
    fun serviceStopped() {
        if (owner == RingSoundOwner.SERVICE_RINGING || owner == RingSoundOwner.SERVICE_STARTING) {
            owner = RingSoundOwner.NONE
        }
    }

    /** 테스트 초기화 전용. */
    @Synchronized
    fun reset() {
        owner = RingSoundOwner.NONE
    }
}

/**
 * v1.0.1 알람 알림 액션 · 스누즈 처리 순수 로직 (JVM 단위 테스트 대상).
 */
object AlarmRingActionLogic {

    /** 수신기([CommuteAlarmReceiver])가 Intent action 으로 갈라지는 경로. */
    enum class ReceiverRoute {
        /** 상단 알림 「끄기」 → 울림 정지 + 다음 알람 재예약. */
        STOP_RINGING,
        /** 상단 알림 「5분 뒤」 → 울림 정지 + 5분 뒤 스누즈 예약. */
        SNOOZE_FROM_NOTIFICATION,
        /** 실제 알람 · 테스트 알람 · 5분 뒤 스누즈 울림. */
        FIRE
    }

    fun routeFor(action: String?): ReceiverRoute = when (action) {
        CommuteAlarmScheduler.ACTION_STOP_RINGING -> ReceiverRoute.STOP_RINGING
        CommuteAlarmScheduler.ACTION_SNOOZE_RINGING -> ReceiverRoute.SNOOZE_FROM_NOTIFICATION
        else -> ReceiverRoute.FIRE
    }

    /** 스누즈(5분 뒤 다시 울림)에 넘길 라벨. 비어 있으면 별도 알람 · 출근 알람 기본 라벨을 씁니다. */
    fun snoozeLabel(label: String?, custom: Boolean): String {
        val trimmed = (label ?: "").trim()
        if (trimmed.isNotEmpty()) return trimmed
        return if (custom) CustomAlarmLogic.DEFAULT_LABEL else "5분 뒤 다시 울림"
    }
}
