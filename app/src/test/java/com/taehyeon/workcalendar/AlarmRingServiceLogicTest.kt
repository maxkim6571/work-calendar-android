package com.taehyeon.workcalendar

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * v1.0.1 화면 켜짐 알람 수정 — 포그라운드 알람 서비스 중복 재생 방지 상태 · 알림 액션 구분 · 스누즈 처리 단위 테스트.
 */
class AlarmRingServiceLogicTest {

    @Before
    fun setUp() {
        AlarmRingSession.reset()
    }

    @After
    fun tearDown() {
        AlarmRingSession.reset()
    }

    // ── 1. 서비스 ↔ 울림 화면 중복 재생 방지 상태 ──

    @Test
    fun initialState_nobodyOwnsSound() {
        assertEquals(RingSoundOwner.NONE, AlarmRingSession.owner())
        assertFalse(AlarmRingSession.isServiceRinging())
    }

    @Test
    fun serviceStartsWithSound_activityDoesNotPlayAgain() {
        // 수신기가 FGS 시작 요청 → 서비스가 startForeground 성공 → 소리 재생
        AlarmRingSession.beforeStartService()
        assertEquals(RingSoundOwner.SERVICE_STARTING, AlarmRingSession.owner())
        assertTrue(AlarmRingSession.serviceStartForeground())
        assertEquals(RingSoundOwner.SERVICE_RINGING, AlarmRingSession.owner())
        // 같은 시각에 울림 화면이 열려도 중복 재생하지 않음
        assertFalse(AlarmRingSession.claimForActivity())
        assertEquals(RingSoundOwner.SERVICE_RINGING, AlarmRingSession.owner())
    }

    @Test
    fun sameTimeTwoAlarms_serviceDoesNotRestartSoundTwice() {
        AlarmRingSession.beforeStartService()
        assertTrue(AlarmRingSession.serviceStartForeground())
        // 두 번째 알람이 이어서 울림: 이미 서비스가 재생 중
        AlarmRingSession.beforeStartService()
        assertEquals(RingSoundOwner.SERVICE_RINGING, AlarmRingSession.owner())
        assertFalse("이미 재생 중이면 플레이어를 다시 시작하지 않아야 합니다", AlarmRingSession.serviceStartForeground())
        assertTrue(AlarmRingSession.isServiceRinging())
    }

    @Test
    fun serviceStop_releasesOwner_soActivityCanFallbackLater() {
        AlarmRingSession.beforeStartService()
        assertTrue(AlarmRingSession.serviceStartForeground())
        AlarmRingSession.serviceStopped()
        assertEquals(RingSoundOwner.NONE, AlarmRingSession.owner())
        // 다음 알람에서 서비스가 막히면 화면이 직접 재생 가능
        assertTrue(AlarmRingSession.claimForActivity())
        assertEquals(RingSoundOwner.ACTIVITY_RINGING, AlarmRingSession.owner())
    }

    @Test
    fun serviceStartFailure_allowsActivityFallbackToPlay() {
        AlarmRingSession.beforeStartService()
        assertTrue("SERVICE_STARTING → NONE 으로 되돌려 폴백을 허용", AlarmRingSession.serviceFailedToStart())
        assertEquals(RingSoundOwner.NONE, AlarmRingSession.owner())
        // 폴백: 울림 화면이 직접 재생
        assertTrue(AlarmRingSession.claimForActivity())
        assertFalse(AlarmRingSession.claimForActivity()) // 중복 재생 금지
        AlarmRingSession.releaseFromActivity()
        assertEquals(RingSoundOwner.NONE, AlarmRingSession.owner())
    }

    @Test
    fun serviceFailureWhileAlreadyRinging_keepsRingingState() {
        AlarmRingSession.beforeStartService()
        assertTrue(AlarmRingSession.serviceStartForeground())
        assertFalse("이미 재생 중이면 실패 처리로 상태를 풀지 않습니다", AlarmRingSession.serviceFailedToStart())
        assertEquals(RingSoundOwner.SERVICE_RINGING, AlarmRingSession.owner())
        assertTrue(AlarmRingSession.isServiceRinging())
    }

    @Test
    fun activityRinging_thenNewAlarmStartsService_pendingOwnsSound() {
        assertTrue(AlarmRingSession.claimForActivity())
        assertEquals(RingSoundOwner.ACTIVITY_RINGING, AlarmRingSession.owner())
        AlarmRingSession.beforeStartService()
        assertEquals(RingSoundOwner.SERVICE_STARTING, AlarmRingSession.owner())
    }

    @Test
    fun serviceStarting_blocksActivityFromPlaying() {
        AlarmRingSession.beforeStartService()
        assertFalse("서비스 시작 직후 화면이 먼저 열려도 소리를 겹쳐 재생하지 않아야 합니다", AlarmRingSession.claimForActivity())
        assertEquals(RingSoundOwner.SERVICE_STARTING, AlarmRingSession.owner())
    }

    // ── 2. 알림 액션 · 스누즈 처리 구분 ──

    @Test
    fun receiverRoutes_notificationActionsSeparatelyFromFire() {
        assertEquals(
            AlarmRingActionLogic.ReceiverRoute.STOP_RINGING,
            AlarmRingActionLogic.routeFor(CommuteAlarmScheduler.ACTION_STOP_RINGING)
        )
        assertEquals(
            AlarmRingActionLogic.ReceiverRoute.SNOOZE_FROM_NOTIFICATION,
            AlarmRingActionLogic.routeFor(CommuteAlarmScheduler.ACTION_SNOOZE_RINGING)
        )
        // 실제 알람 울림 · 테스트 · 예약된 스누즈 울림은 모두 FIRE 경로
        for (fire in listOf(
            CommuteAlarmScheduler.ACTION_FIRE,
            CommuteAlarmScheduler.ACTION_TEST,
            CommuteAlarmScheduler.ACTION_SNOOZE,
            CommuteAlarmScheduler.ACTION_CUSTOM_FIRE,
            null
        )) {
            assertEquals("action=$fire", AlarmRingActionLogic.ReceiverRoute.FIRE, AlarmRingActionLogic.routeFor(fire))
        }
    }

    @Test
    fun notificationActions_areDistinctFromEachOtherAndFromOtherBroadcasts() {
        val actions = listOf(
            CommuteAlarmScheduler.ACTION_STOP_RINGING,
            CommuteAlarmScheduler.ACTION_SNOOZE_RINGING,
            CommuteAlarmScheduler.ACTION_SNOOZE,
            CommuteAlarmScheduler.ACTION_RING_STOP,
            CommuteAlarmScheduler.ACTION_FIRE,
            CommuteAlarmScheduler.ACTION_TEST,
            CommuteAlarmScheduler.ACTION_CUSTOM_FIRE
        )
        assertEquals("같은 action 이 겹치면 안 됩니다", actions.size, actions.toSet().size)
        assertNotEquals(CommuteAlarmScheduler.ACTION_SNOOZE_RINGING, CommuteAlarmScheduler.ACTION_SNOOZE)
        assertNotEquals(CommuteAlarmScheduler.ACTION_SNOOZE_RINGING, CommuteAlarmScheduler.ACTION_STOP_RINGING)
    }

    @Test
    fun snoozeLabel_keepsGivenLabelOrUsesDefault() {
        assertEquals("오일 교환", AlarmRingActionLogic.snoozeLabel("  오일 교환 ", custom = true))
        assertEquals(
            "출근 준비 시간이에요",
            AlarmRingActionLogic.snoozeLabel("출근 준비 시간이에요", custom = false)
        )
        assertEquals("5분 뒤 다시 울림", AlarmRingActionLogic.snoozeLabel("", custom = false))
        assertEquals("5분 뒤 다시 울림", AlarmRingActionLogic.snoozeLabel(null, custom = false))
        assertEquals(CustomAlarmLogic.DEFAULT_LABEL, AlarmRingActionLogic.snoozeLabel("   ", custom = true))
    }

    // ── 3. v1.0.1 업데이트 내역 ──

    @Test
    fun changelog_currentVersionDescribesScreenOnAlarmFixAndNotificationActions() {
        assertEquals("1.0.1", AppChangelog.currentVersion)
        val entry = AppChangelog.ENTRIES.first { it.version == AppChangelog.currentVersion }
        val text = entry.items.joinToString("\n")
        assertTrue(text.contains("화면이 켜져"))
        assertTrue(text.contains("즉시 울려요"))
        assertTrue(text.contains("끄기"))
        assertTrue(text.contains("5분 뒤"))
        assertTrue(text.contains("포그라운드 알람 서비스"))
    }
}
