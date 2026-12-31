package com.taehyeon.workcalendar

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.widget.NestedScrollView

/**
 * v1.3.7: 일별 상세 시트 전용 NestedScrollView.
 *
 *  - 좌우 스와이프: 왼쪽 → 다음날, 오른쪽 → 전날 ([DaySwipeLogic] 판정 사용)
 *  - 세로 스크롤은 그대로 NestedScrollView에 맡기고, 가로 의도가 명확할 때만(onInterceptTouchEvent)
 *    자식 터치를 취소하고 가로챕니다. 그래서 스크롤·탭·버튼 클릭과 충돌하지 않습니다.
 *  - 터치가 EditText(메모 입력란 등)에서 시작되면 스와이프 판정을 하지 않아 커서·선택 조작을 방해하지 않습니다.
 *  - [onSwipe]가 null이면 일반 NestedScrollView처럼 동작합니다.
 */
class SwipeNestedScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : NestedScrollView(context, attrs) {

    /** 스와이프 확정 시 호출: [DaySwipeLogic.NEXT_DAY](+1) / [DaySwipeLogic.PREV_DAY](-1). null이면 비활성. */
    var onSwipe: ((Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val minDistance = DaySwipeLogic.MIN_DISTANCE_DP * density
    private val flickMinDistance = DaySwipeLogic.FLICK_MIN_DISTANCE_DP * density
    private val flickMinVelocity = DaySwipeLogic.FLICK_MIN_VELOCITY_DP * density

    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var horizontalLock = false
    private var velocityTracker: VelocityTracker? = null

    private fun recycleTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    /** 터치 시작 지점이 EditText(또는 그 안쪽)인지 확인합니다. */
    private fun isTouchOnEditText(ev: MotionEvent): Boolean {
        val content = getChildAt(0) ?: return false
        val x = ev.x + scrollX - content.left
        val y = ev.y + scrollY - content.top
        return hitEditText(content, x, y)
    }

    private fun hitEditText(v: View, x: Float, y: Float): Boolean {
        if (v.visibility != View.VISIBLE) return false
        if (x < 0f || y < 0f || x >= v.width || y >= v.height) return false
        if (v is EditText) return true
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val c = v.getChildAt(i)
                if (hitEditText(c, x - c.left + v.scrollX, y - c.top + v.scrollY)) return true
            }
        }
        return false
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                recycleTracker()
                horizontalLock = false
                downX = ev.x
                downY = ev.y
                tracking = onSwipe != null && ev.pointerCount == 1 && !isTouchOnEditText(ev)
                if (tracking) {
                    velocityTracker = VelocityTracker.obtain()
                    velocityTracker?.addMovement(ev)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (ev.pointerCount > 1) {
                    // 멀티터치는 스와이프로 보지 않습니다.
                    tracking = false
                    recycleTracker()
                } else if (tracking) {
                    velocityTracker?.addMovement(ev)
                    if (!horizontalLock) {
                        val dx = ev.x - downX
                        val dy = ev.y - downY
                        if (DaySwipeLogic.isHorizontalIntent(dx, dy, touchSlop)) {
                            // 가로 의도 확정 → onInterceptTouchEvent가 자식 터치를 취소(ACTION_CANCEL)하고 가로챕니다.
                            horizontalLock = true
                        } else if (DaySwipeLogic.isVerticalIntent(dx, dy, touchSlop)) {
                            // 세로 스크롤에 맡깁니다.
                            tracking = false
                            recycleTracker()
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                if (horizontalLock) {
                    velocityTracker?.addMovement(ev)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vx = velocityTracker?.xVelocity ?: 0f
                    val dir = DaySwipeLogic.resolveSwipe(
                        ev.x - downX, ev.y - downY, vx, touchSlop,
                        minDistance, flickMinDistance, flickMinVelocity
                    )
                    resetGesture()
                    if (dir != 0) onSwipe?.invoke(dir)
                    // 자식(버튼·탭)에게 UP을 넘기지 않아 스와이프 뒤 잘못된 클릭이 일어나지 않습니다.
                    return true
                }
                resetGesture()
            }
            MotionEvent.ACTION_CANCEL -> resetGesture()
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (horizontalLock) return true
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (horizontalLock) {
            // 가로 스와이프로 가로챈 동안에는 스크롤·클릭에 이벤트를 넘기지 않습니다.
            return true
        }
        return super.onTouchEvent(ev)
    }

    private fun resetGesture() {
        tracking = false
        horizontalLock = false
        recycleTracker()
    }
}
