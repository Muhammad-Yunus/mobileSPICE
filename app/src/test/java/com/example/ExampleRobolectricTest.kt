package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import com.caverock.androidsvg.SVG
import com.example.data.CircuitJsonRegistry
import com.example.ui.components.SvgSchematicGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("mobileSPICE", appName)
  }

  @Test
  fun `androidsvg parses and renders all built-in schematics cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val circuits = CircuitJsonRegistry.loadBuiltInCircuits(context)
    assertEquals(28, circuits.size)
    val bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    for (circuit in circuits) {
      val doc = SvgSchematicGenerator.generate(
        circuit = circuit,
        isManualEditMode = false,
        selectedComponentId = null,
        pendingWireStart = null,
        isPlacingComponent = false,
        sevenSegMasks = emptyMap()
      )
      assertTrue("${circuit.id} router diagnostics failed: ${doc.routed.diagnostics}", doc.routed.diagnostics.isClean)
      val svg = SVG.getFromString(doc.svgXml)
      svg.setDocumentWidth(doc.viewWidth)
      svg.setDocumentHeight(doc.viewHeight)
      svg.setDocumentViewBox(0f, 0f, doc.viewWidth, doc.viewHeight)
      svg.renderToCanvas(canvas)
    }
  }
}
