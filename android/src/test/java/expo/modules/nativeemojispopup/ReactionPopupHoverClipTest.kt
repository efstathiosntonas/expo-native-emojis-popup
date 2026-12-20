package expo.modules.nativeemojispopup

import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import androidx.activity.ComponentActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class ReactionPopupHoverClipTest {
  private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
  private val activity = controller.get()
  private var tray: ReactionPopupLayout? = null
  private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

  @After
  fun tearDown() {
    ShadowChoreographer.setPaused(false)
    tray?.clearHover()
    advance(1200)
    controller.pause().stop().destroy()
  }

  private fun mount(count: Int, maxWidth: Int, rtl: Boolean = false): ReactionPopupLayout {
    if (rtl) activity.applicationInfo.flags = activity.applicationInfo.flags or ApplicationInfo.FLAG_SUPPORTS_RTL
    val params = ReactionPopupShowParams.fromMap(
      mapOf(
        "anchorId" to "post",
        "items" to (1..count).map { mapOf("id" to "$it", "emoji" to ".", "emoji_name" to "Item $it") },
        "plusEnabled" to true,
        "showLabels" to false,
        "style" to mapOf(
          "backgroundColor" to "#0000FF",
          "itemBackgroundColor" to "#FF0000",
          "plusBackgroundColor" to "#00FF00",
          "itemBorderRadius" to 0,
          "itemSize" to 40,
          "gap" to 4,
          "paddingHorizontal" to 12,
          "paddingVertical" to 8,
          "hoverScale" to 1.6,
          "hoverTranslationY" to 6,
        ),
        "animation" to mapOf("openDurationMs" to 0),
      ),
    )
    val layout = ReactionPopupLayout(activity, params)
    tray = layout
    val size = requireNotNull(layout.preferredSize(maxWidth, 200))
    activity.setContentView(
      FrameLayout(activity).apply {
        setBackgroundColor(Color.WHITE)
        addView(layout, FrameLayout.LayoutParams(size.width, size.height, Gravity.CENTER))
      },
    )
    if (rtl) row(layout).layoutDirection = View.LAYOUT_DIRECTION_RTL
    advance(100)
    return layout
  }

  // A paused choreographer draws one frame per clock step.
  private fun stepFrames() {
    ShadowChoreographer.setPaused(true)
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
  }

  private fun scroll(layout: ReactionPopupLayout) = layout.getChildAt(0) as HorizontalScrollView
  private fun row(layout: ReactionPopupLayout) = scroll(layout).getChildAt(0) as ViewGroup

  private fun hover(layout: ReactionPopupLayout, button: View) {
    val origin = IntArray(2)
    button.getLocationOnScreen(origin)
    layout.updateHover(origin[0] + button.width / 2f, origin[1] + button.height / 2f)
    advance(1500)
  }

  // Window pixel at a viewport-relative x and the hovered row's lifted centre line.
  private fun pixel(layout: ReactionPopupLayout, viewportX: Int): Int {
    val decor = activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    decor.draw(Canvas(bitmap))
    val origin = IntArray(2)
    scroll(layout).getLocationInWindow(origin)
    val y = origin[1] + scroll(layout).height / 2 - 6
    return bitmap.getPixel(origin[0] + viewportX, y)
  }

  @Test fun hoveredEdgeItemsDrawPastTheViewportInATrayThatFits() {
    val layout = mount(count = 3, maxWidth = 380)
    val width = scroll(layout).width
    hover(layout, row(layout).getChildAt(0))
    assertEquals(Color.RED, pixel(layout, -6))
    hover(layout, row(layout).getChildAt(3))
    assertEquals(Color.GREEN, pixel(layout, width + 6))
  }

  @Test fun anEdgeItemStaysWholeWhileItSpringsBackAfterHoverMoves() {
    val layout = mount(count = 3, maxWidth = 380)
    hover(layout, row(layout).getChildAt(0))
    val next = row(layout).getChildAt(1)
    val origin = IntArray(2)
    next.getLocationOnScreen(origin)
    stepFrames()
    layout.updateHover(origin[0] + next.width / 2f, origin[1] + next.height / 2f)
    advance(16)
    assertEquals(Color.RED, pixel(layout, -6))
    advance(1500)
    assertEquals(Color.BLUE, pixel(layout, -6))
  }

  @Test fun aReleasedEdgeItemStaysWholeWhileItSpringsBack() {
    val layout = mount(count = 3, maxWidth = 380)
    val width = scroll(layout).width
    hover(layout, row(layout).getChildAt(3))
    stepFrames()
    layout.clearHover()
    advance(16)
    assertEquals(Color.GREEN, pixel(layout, width + 6))
    advance(1500)
    assertEquals(Color.BLUE, pixel(layout, width + 6))
  }

  @Test fun rtlHoveredPlusDrawsPastTheLeftEdge() {
    val layout = mount(count = 3, maxWidth = 380, rtl = true)
    val plus = row(layout).getChildAt(3)
    hover(layout, plus)
    assertEquals(Color.GREEN, pixel(layout, -6))
  }

  @Test fun aRaisedItemFadesOutWithoutALayerThatCropsIt() {
    val layout = mount(count = 3, maxWidth = 380)
    assertEquals(true, layout.hasOverlappingRendering())
    hover(layout, row(layout).getChildAt(3))
    layout.clearHover()
    layout.animateOut()
    assertEquals(false, layout.hasOverlappingRendering())
  }

  @Test fun onlyTheHoveredItemEscapesAScrolledOverflowingTray() {
    val layout = mount(count = 12, maxWidth = 220)
    val viewport = scroll(layout)
    // Scroll two strides so the left item is whole and a neighbour straddles the right edge.
    viewport.scrollX = 2 * 44
    advance(100)
    val right = viewport.width
    assertEquals(Color.BLUE, pixel(layout, right + 6))
    hover(layout, row(layout).getChildAt(2))
    assertEquals(Color.RED, pixel(layout, -6))
    assertEquals(Color.BLUE, pixel(layout, right + 6))
  }
}
