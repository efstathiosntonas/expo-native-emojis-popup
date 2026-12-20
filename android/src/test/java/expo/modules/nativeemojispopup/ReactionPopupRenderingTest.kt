package expo.modules.nativeemojispopup

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
@Config(sdk = [34], qualifiers = "w390dp-h844dp-hdpi")
class ReactionPopupRenderingTest {
  private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
  private val activity = controller.get()
  private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
  private fun frames(totalMs: Long) = repeat((totalMs / 16).toInt()) { advance(16) }

  private fun params(style: Map<String, Any> = emptyMap(), openDurationMs: Int = 0) = ReactionPopupShowParams.fromMap(
    mapOf(
      "anchorId" to "post",
      "items" to listOf(
        mapOf("id" to "check", "emoji" to "✔", "emoji_name" to "Check"),
        mapOf("id" to "heart", "emoji" to "❤", "emoji_name" to "Heart"),
      ),
      "plusEnabled" to true,
      "style" to style,
      "animation" to mapOf("openDurationMs" to openDurationMs),
    ),
  )

  private fun ReactionPopupLayout.button(index: Int) =
    ((getChildAt(0) as HorizontalScrollView).getChildAt(0) as ViewGroup).getChildAt(index) as TextView

  @After
  fun tearDown() {
    ShadowChoreographer.setPaused(false)
    advance(1200)
    controller.pause().stop().destroy()
  }

  @Test fun textSizesIgnoreFontScaleLikeIosPoints() {
    val config = Configuration(activity.resources.configuration).apply { fontScale = 2f }
    val tray = ReactionPopupLayout(activity.createConfigurationContext(config), params())
    assertEquals(26f * 1.5f, tray.button(0).textSize, 0.01f)
    assertEquals(12f * 1.5f, (tray.getChildAt(1) as TextView).textSize, 0.01f)
  }

  @Test fun elevationAndHairlineStrokesUseDensityPixels() {
    val tray = ReactionPopupLayout(activity, params(mapOf("borderWidth" to 0.5, "itemBorderWidth" to 0.3)))
    assertEquals(15f, tray.elevation, 0.01f)
    assertEquals(1, shadowOf(tray.background as GradientDrawable).strokeWidth)
    val item = tray.button(0).background.current as GradientDrawable
    assertEquals(1, shadowOf(item).strokeWidth)
    assertEquals(0, tray.strokePx(0f))
    assertEquals(2, tray.dp(1f))
  }

  @Test fun textGlyphsContrastWithTheTray() {
    assertEquals(Color.WHITE, ReactionPopupLayout(activity, params()).button(0).currentTextColor)
    val light = ReactionPopupLayout(activity, params(mapOf("backgroundColor" to "#F2F2F2")))
    assertEquals(Color.BLACK, light.button(0).currentTextColor)
    val chip = ReactionPopupLayout(activity, params(mapOf("itemBackgroundColor" to "#FFFFFF")))
    assertEquals(Color.BLACK, chip.button(1).currentTextColor)
  }

  @Test fun labelSitsAboveTheSameLiftTheClipAllows() {
    val tray = ReactionPopupLayout(activity, params())
    activity.setContentView(tray, FrameLayout.LayoutParams(400, 200, Gravity.CENTER))
    advance(100)
    val scroll = tray.getChildAt(0) as HorizontalScrollView
    val label = tray.getChildAt(1) as TextView
    val button = tray.button(0)
    val origin = IntArray(2)
    scroll.getLocationOnScreen(origin)
    tray.updateHover(origin[0] + button.left + button.width / 2f, origin[1] + scroll.height / 2f)
    val overhang = tray.dp(14f + 26f * 1.6f / 2f)
    val centerY = scroll.top + button.top + button.height / 2f
    assertEquals(centerY - overhang - label.measuredHeight - tray.dp(4f), label.y, 0.01f)
    tray.clearHover()
  }

  @Test fun theOverlayFadesOnlyTheBackdropBesideTheTray() {
    val options = params(openDurationMs = 200)
    val tray = ReactionPopupLayout(activity, options)
    val overlay = ReactionPopupOverlayView(activity, options, tray)
    val backdrop = overlay.getChildAt(0)
    assertEquals(Color.argb(41, 0, 0, 0), (backdrop.background as ColorDrawable).color)
    activity.setContentView(overlay)
    advance(16)
    ShadowChoreographer.setPaused(true)
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    overlay.animateIn()
    frames(112)
    assertEquals(1f, overlay.alpha, 0f)
    assertTrue(backdrop.alpha in 0.2f..0.8f)
    assertTrue(tray.alpha in 0.2f..0.8f)
    frames(320)
    assertEquals(1f, backdrop.alpha, 0f)
    assertEquals(1f, tray.alpha, 0f)

    overlay.enableTaps {}
    overlay.animateOut()
    frames(80)
    assertEquals(1f, overlay.alpha, 0f)
    assertTrue(tray.alpha < 1f)
    frames(400)
    assertNull(overlay.parent)
  }
}
