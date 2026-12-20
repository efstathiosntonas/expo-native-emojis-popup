package expo.modules.nativeemojispopup

import android.app.Activity
import android.content.pm.ApplicationInfo
import android.os.Looper
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class ReactionPopupLayoutTest {
  private val controller = Robolectric.buildActivity(Activity::class.java).setup()
  private val params = ReactionPopupShowParams.fromMap(
    mapOf(
      "anchorId" to "post",
      "items" to (1..24).map {
        val id = if (it == 1) "__plus__" else it.toString()
        mapOf("id" to id, "emoji" to "👍", "emoji_name" to "Item $it")
      },
      "selectedId" to "__plus__",
      "plusEnabled" to true,
      "style" to mapOf("itemSize" to 46, "gap" to 2, "paddingHorizontal" to 8, "paddingVertical" to 10),
      "animation" to mapOf("openDurationMs" to 0, "itemStaggerMs" to Int.MAX_VALUE),
    ),
  )
  private val tray = ReactionPopupLayout(controller.get(), params)
  private val scroll = tray.getChildAt(0) as HorizontalScrollView
  private val row = scroll.getChildAt(0) as ViewGroup
  private val label = tray.getChildAt(1) as TextView
  private fun button(index: Int): View = row.getChildAt(index)
  private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

  @Before
  fun mount() {
    // Six full 48dp strides fit in the viewport. The seventh button is fully clipped.
    val size = requireNotNull(tray.preferredSize(304, 120))
    controller.get().setContentView(tray, FrameLayout.LayoutParams(size.width, size.height, Gravity.CENTER))
    advance(100)
  }

  @After
  fun tearDown() {
    ShadowChoreographer.setPaused(false)
    // Let AndroidX's thread-local spring handler finish before Robolectric resets the looper.
    tray.clearHover()
    advance(1200)
    controller.pause().stop().destroy()
  }

  private fun hover(x: Float, y: Float = scroll.height / 2f): ReactionAction? {
    val origin = IntArray(2)
    scroll.getLocationOnScreen(origin)
    return tray.updateHover(origin[0] + x, origin[1] + y)
  }

  @Test fun requiresSpaceForOneFullButtonAndPadding() {
    assertNull(tray.preferredSize(61, 66))
    assertNull(tray.preferredSize(62, 65))
    assertEquals(Size(62, 66), tray.preferredSize(62, 66))
  }

  @Test fun realItemIdAndPlusButtonAreDistinctForTapsAndDrags() {
    val actions = mutableListOf<ReactionAction>()
    tray.onActivate = { actions.add(it) }
    val selected = ReactionAction.Select("__plus__")
    assertTrue(button(0).createAccessibilityNodeInfo().isSelected)
    assertFalse(button(1).createAccessibilityNodeInfo().isSelected)
    assertEquals(selected, hover(23f))
    assertEquals("Item 1", label.text.toString())
    button(0).performClick()

    scroll.scrollX = row.width - scroll.width
    assertEquals(ReactionAction.Plus, hover(scroll.width - 23f))
    button(row.childCount - 1).performClick()
    assertEquals(listOf(selected, ReactionAction.Plus), actions)
  }

  @Test fun restingFramesBeatOverlapAndGapsUseTheNearestCenter() {
    assertEquals(ReactionAction.Select("__plus__"), hover(46.25f))
    assertEquals(ReactionAction.Select("2"), hover(47.75f))
    assertEquals(ReactionAction.Select("2"), hover(49f))
    assertNull(hover(scroll.width + 23f))
    assertNull(tray.hoveredAction)
  }

  @Test fun aTrayScaleChangeCannotLeaveStaleHitPositions() {
    tray.scaleX = 0.85f
    tray.scaleY = 0.85f
    hover(20f)
    tray.scaleX = 1f
    tray.scaleY = 1f
    assertEquals(ReactionAction.Select("2"), hover(58f))
  }

  @Test fun rtlHoverFollowsTheActualButtonPositions() {
    val app = controller.get().applicationInfo
    app.flags = app.flags or ApplicationInfo.FLAG_SUPPORTS_RTL
    row.layoutDirection = View.LAYOUT_DIRECTION_RTL
    advance(100)
    scroll.scrollX = row.width - scroll.width
    assertEquals(ReactionAction.Select("__plus__"), hover(scroll.width - 23f))
    assertEquals(ReactionAction.Select("2"), hover(scroll.width - 71f))
    scroll.scrollX = 0
    assertEquals(ReactionAction.Plus, hover(23f))
  }

  @Test fun edgeScrollingStopsOnVerticalDepartureAndClear() {
    val edge = scroll.width - 3f
    hover(edge)
    advance(100)
    val offset = scroll.scrollX
    assertTrue(offset > 0)
    assertNull(hover(edge, 240f))
    advance(100)
    assertEquals(offset, scroll.scrollX)
    hover(edge)
    tray.clearHover()
    advance(100)
    assertEquals(offset, scroll.scrollX)
  }

  @Test fun labelTracksTheRestingButtonCenterAsTheViewportScrolls() {
    scroll.scrollX = 7 * 48
    assertEquals(ReactionAction.Select("10"), hover(119f))
    advance(200)
    assertEquals("Item 10", label.text.toString())
    assertEquals(scroll.left + 119f, label.x + label.width / 2f, 1f)
    scroll.scrollBy(12, 0)
    assertEquals(scroll.left + 107f, label.x + label.width / 2f, 1f)
    scroll.scrollBy(160, 0)
    assertEquals(0f, label.alpha, 0f)
  }

  @Test fun hoveringDuringTheStaggerRevealsAndRaisesOnlyTheActivePreview() {
    tray.animateIn()
    assertEquals(0f, button(1).alpha, 0f)
    assertEquals(1f, button(16).alpha, 0f)
    hover(71f)
    assertEquals(1f, button(1).alpha, 0f)
    assertEquals(0f, button(2).alpha, 0f)
    advance(1200)
    assertEquals(params.style.hoverScale, button(1).scaleX, 0.01f)
    hover(119f)
    assertTrue(button(2).z > button(1).z)
    assertTrue(button(1).z > button(0).z)
    advance(1200)
    assertEquals(button(0).z, button(1).z, 0f)
  }

  @Test fun entranceBoundsTheDelayAndSkipsAnimatorsBeyondTheCutoffEvenDuringCleanup() {
    // Calling View.animate() to inspect these buttons would itself allocate the animator.
    val animator = View::class.java.getDeclaredField("mAnimator").apply { isAccessible = true }
    assertNull(animator.get(button(16)))
    tray.animateIn()
    assertEquals(0L, button(0).animate().startDelay)
    assertEquals(180L, button(15).animate().startDelay)
    assertNull(animator.get(button(16)))
    scroll.scrollX = 16 * 48
    assertEquals(ReactionAction.Select("17"), hover(23f))
    assertTrue(button(16).z > button(17).z)
    tray.cancelAnimations()
    assertNull(animator.get(button(16)))
    assertNull(animator.get(button(17)))
    val scale = button(16).scaleX
    advance(500)
    assertEquals(scale, button(16).scaleX, 0f)
  }

  @Test fun transparentButtonsDeclineTouchButRemainAccessible() {
    tray.animateIn()
    val target = button(1)
    val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 12f, 12f, 0)
    try {
      assertFalse(target.dispatchTouchEvent(down))
    } finally {
      down.recycle()
    }
    var action: ReactionAction? = null
    tray.onActivate = { action = it }
    assertTrue(target.performClick())
    assertEquals(ReactionAction.Select("2"), action)
  }

  private fun mountTray(options: ReactionPopupShowParams, gravity: Int): ReactionPopupLayout {
    val other = ReactionPopupLayout(controller.get(), options)
    val size = requireNotNull(other.preferredSize(304, 120))
    controller.get().setContentView(other, FrameLayout.LayoutParams(size.width, size.height, gravity))
    advance(100)
    return other
  }

  private fun longFirstLabel() = params.copy(
    items = params.items.mapIndexed { index, item ->
      if (index == 0) item.copy(emojiName = "A deliberately long reaction label") else item
    },
  )

  private fun hoverOn(target: ReactionPopupLayout, x: Float): ReactionAction? {
    val viewport = target.getChildAt(0)
    val origin = IntArray(2)
    viewport.getLocationOnScreen(origin)
    return target.updateHover(origin[0] + x, origin[1] + viewport.height / 2f)
  }

  @Test fun labelStaysInsideTheWindowNearTheLeftEdge() {
    val other = mountTray(longFirstLabel(), Gravity.LEFT or Gravity.TOP)
    val otherLabel = other.getChildAt(1) as TextView
    try {
      assertEquals(ReactionAction.Select("__plus__"), hoverOn(other, 23f))
      val window = IntArray(2)
      other.getLocationInWindow(window)
      val centered = window[0] + other.paddingLeft + 23f - otherLabel.measuredWidth / 2f
      assertTrue(centered < params.edgePadding)
      assertEquals(params.edgePadding, window[0] + otherLabel.x, 0.5f)
    } finally {
      other.clearHover()
    }
  }

  @Test fun rtlLabelStaysInsideTheWindowNearTheRightEdgeAndEdgeScrollRunsLeft() {
    val app = controller.get().applicationInfo
    app.flags = app.flags or ApplicationInfo.FLAG_SUPPORTS_RTL
    val other = mountTray(longFirstLabel(), Gravity.RIGHT or Gravity.TOP)
    val otherScroll = other.getChildAt(0) as HorizontalScrollView
    val otherRow = otherScroll.getChildAt(0) as ViewGroup
    val otherLabel = other.getChildAt(1) as TextView
    try {
      otherRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
      advance(100)
      otherScroll.scrollX = otherRow.width - otherScroll.width
      assertEquals(ReactionAction.Select("__plus__"), hoverOn(other, otherScroll.width - 23f))
      val window = IntArray(2)
      other.getLocationInWindow(window)
      val windowWidth = other.rootView.width
      assertEquals(windowWidth - params.edgePadding, window[0] + otherLabel.x + otherLabel.measuredWidth, 0.5f)

      val start = otherScroll.scrollX
      hoverOn(other, 1f)
      advance(100)
      assertTrue(otherScroll.scrollX < start)
      assertTrue(other.hoveredAction != null)
    } finally {
      other.clearHover()
    }
  }

  // A paused choreographer draws one frame per clock step.
  private fun stepFrames(frameMs: Long) {
    ShadowChoreographer.setPaused(true)
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(frameMs))
  }

  private fun frames(frameMs: Long, totalMs: Long) = repeat((totalMs / frameMs).toInt()) { advance(frameMs) }

  @Test fun edgeScrollSpeedMatchesIosAndScalesWithFrameTime() {
    for (frameMs in listOf(16L, 33L)) {
      scroll.scrollX = 0
      stepFrames(frameMs)
      hover(scroll.width - 1f)
      frames(frameMs, 99)
      val first = scroll.scrollX
      frames(frameMs, 396)
      // 960dp/s at 45/46 penetration is about 372dp per 396ms at any frame rate.
      assertEquals(372f, (scroll.scrollX - first).toFloat(), 12f)
      tray.clearHover()
    }
  }

  @Test fun settingTheLabelTextNeedsNoLayoutPass() {
    assertFalse(tray.isLayoutRequested)
    assertEquals(ReactionAction.Select("2"), hover(71f))
    assertEquals("Item 2", label.text.toString())
    assertFalse(tray.isLayoutRequested)
    assertEquals(label.measuredWidth, label.width)
    assertTrue(label.width > 0)
    assertEquals(scroll.left + 71f, label.x + label.width / 2f, 1f)
  }

  @Test fun retargetingAPreviewKeepsItsSpringVelocity() {
    stepFrames(16)
    hover(71f)
    frames(16, 48)
    val rising = button(1).scaleX
    assertTrue(rising > 1f && rising < params.style.hoverScale)
    hover(119f)
    frames(16, 16)
    assertTrue(button(1).scaleX > rising)
    frames(16, 1200)
    assertEquals(1f, button(1).scaleX, 0.01f)
    assertEquals(params.style.hoverScale, button(2).scaleX, 0.01f)
  }

  @Test fun emojiPopFollowsTheOpenDuration() {
    tray.animateIn()
    assertEquals(122L, button(0).animate().duration)
    val slow = ReactionPopupLayout(
      controller.get(),
      params.copy(animation = params.animation.copy(openDurationMs = 400L, itemStaggerMs = 0L)),
    )
    slow.animateIn()
    val slowRow = (slow.getChildAt(0) as ViewGroup).getChildAt(0) as ViewGroup
    assertEquals(245L, slowRow.getChildAt(0).animate().duration)
    slow.cancelAnimations()
  }

  @Test
  @Config(sdk = [24])
  fun openingHoveringAndClosingWorkBeforeApi26() {
    tray.animateIn()
    assertEquals(ReactionAction.Select("2"), hover(71f))
    tray.clearHover()
    tray.animateOut()
    advance(300)
    assertEquals(0f, tray.alpha, 0f)
  }
}
