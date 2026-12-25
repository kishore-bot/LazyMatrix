package bot.demo.xy

import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import bot.lazymatrix.GridLayoutInfo
import bot.lazymatrix.GridPrefetchRange
import bot.lazymatrix.GridScrollState
import bot.lazymatrix.LazyMatrixX
import bot.lazymatrix.LazyMatrixXY
import bot.lazymatrix.LazyMatrixY
import bot.lazymatrix.rememberGridScrollState
import bot.demo.xy.ui.GridScreen
import bot.demo.xy.ui.GridViewModel
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LazyMatrixTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun rapidFlingsCanBeInterruptedAndReversed() {
        lateinit var state: GridScrollState
        compose.setContent {
            state = rememberGridScrollState(10_000_000, 1_000)
            LazyMatrixXY(state, Modifier.fillMaxWidth().height(200.dp).testTag("fling-grid")) { row, column ->
                Text("$row/$column")
            }
        }
        val grid = compose.onNodeWithTag("fling-grid")
        grid.performTouchInput {
            repeat(3) { swipeUp(durationMillis = 50) }
        }
        val forward = compose.runOnIdle {
            assertTrue(state.scrollY > 0)
            assertTrue(checkNotNull(state.layoutInfo).visibleRows.first > 0)
            state.scrollY
        }
        grid.performTouchInput { swipeDown(durationMillis = 50) }
        compose.runOnIdle {
            assertTrue(state.scrollY < forward)
            assertFalse(checkNotNull(state.layoutInfo).visibleRows.isEmpty())
        }
    }

    @Test
    fun selectedCsvCellCanResizeItsRowAndColumnFromEitherCorner() {
        val model = GridViewModel()
        compose.setContent {
            val state by model.state.collectAsState()
            GridScreen(state, model::select, model::resize, model::jump, model::completeJump)
        }
        compose.onNodeWithText("SKU").performClick()
        val right = compose.onNodeWithContentDescription("Bottom-right resize handle", useUnmergedTree = true)
        right.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(700)
        right.performTouchInput {
            moveBy(Offset(48f, 32f))
            up()
        }
        compose.runOnIdle {
            assertTrue(checkNotNull(model.state.value.columnWidths[0L]) > 124.dp)
            assertTrue(checkNotNull(model.state.value.rowHeights[0L]) > 42.dp)
        }
        val width = checkNotNull(model.state.value.columnWidths[0L])
        val left = compose.onNodeWithContentDescription("Bottom-left resize handle", useUnmergedTree = true)
        left.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(700)
        left.performTouchInput {
            moveBy(Offset(-48f, 0f))
            up()
        }
        compose.runOnIdle { assertTrue(checkNotNull(model.state.value.columnWidths[0L]) > width) }
    }

    @Test
    fun offsetsRestoreAcrossLinkedPanesAndAnimationReachesItsTarget() {
        val restoration = StateRestorationTester(compose)
        lateinit var state: GridScrollState
        lateinit var animate: () -> Unit
        restoration.setContent {
            state = rememberGridScrollState(200, 100)
            val scope = rememberCoroutineScope()
            animate = {
                scope.launch { state.animateScrollTo(500, 650, tween(durationMillis = 150)) }
            }
            Column {
                LazyMatrixX(state, Modifier.fillMaxWidth().height(38.dp)) { _, column ->
                    Text("Column $column")
                }
                LazyMatrixXY(state, Modifier.fillMaxWidth().height(140.dp)) { row, column ->
                    Text("$row/$column")
                }
            }
        }

        compose.runOnIdle { state.scrollTo(900, 1100) }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertEquals(900L, state.scrollX)
            assertEquals(1100L, state.scrollY)
            animate()
        }
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle {
            assertEquals("Animated X offset", 500L, state.scrollX)
            assertEquals("Animated Y offset", 650L, state.scrollY)
            assertTrue(checkNotNull(state.layoutInfo).visibleRows.first > 0)
        }
    }

    @Test
    fun verticalPaneReportsViewportAndUsesCallerFling() {
        lateinit var state: GridScrollState
        var lastLayout: GridLayoutInfo? = null
        var lastPrefetch: GridPrefetchRange? = null
        var flingCount = 0
        val fling = object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                flingCount++
                return 0f
            }
        }
        compose.setContent {
            state = rememberGridScrollState(100, 4)
            LazyMatrixY(
                state,
                Modifier.fillMaxWidth().height(160.dp).testTag("matrix"),
                flingBehavior = fling,
                prefetchPadding = 160.dp,
                onPrefetch = { lastPrefetch = it },
                onLayoutInfo = { lastLayout = it }
            ) { row, column ->
                Text("Custom cell $row / $column")
            }
        }
        compose.onNodeWithTag("matrix").performTouchInput { swipeUp(durationMillis = 120) }
        compose.runOnIdle {
            assertTrue(flingCount > 0)
            assertTrue(state.scrollY > 0)
            assertEquals(0L, state.scrollX)
            val visible = checkNotNull(lastLayout).visibleRows
            val prefetched = checkNotNull(lastPrefetch).rows
            assertTrue(visible.first in prefetched && visible.last in prefetched)
            assertTrue(prefetched.last > visible.last)
        }
    }

    @Test
    fun emptyGridAcceptsDataAndKeepsOffsetsAcrossGeometryChanges() {
        var rows by mutableLongStateOf(0)
        lateinit var state: GridScrollState
        compose.setContent {
            state = rememberGridScrollState(rows, 100)
            LazyMatrixXY(state, Modifier.fillMaxWidth().height(160.dp)) { row, column ->
                Text("$row/$column")
            }
        }
        compose.runOnIdle {
            assertTrue(checkNotNull(state.layoutInfo).visibleRows.isEmpty())
            rows = 200
        }
        compose.runOnIdle {
            state.scrollTo(500, 600)
            rows = 300
        }
        compose.runOnIdle {
            assertEquals(500L, state.scrollX)
            assertEquals(600L, state.scrollY)
            rows = 1
        }
        compose.runOnIdle {
            assertEquals(500L, state.scrollX)
            assertEquals(0L, state.scrollY)
        }
    }

    @Test
    fun prefetchCoversTheForwardBufferBetweenAnchorUpdates() {
        lateinit var state: GridScrollState
        var prepared: GridPrefetchRange? = null
        var columnWidth = 0
        var padding = 0
        compose.setContent {
            with(LocalDensity.current) {
                columnWidth = 4.dp.roundToPx()
                padding = 160.dp.roundToPx()
            }
            state = rememberGridScrollState(1, 10_000, rowHeight = 100.dp, columnWidth = 4.dp)
            LazyMatrixX(
                state, Modifier.width(100.dp).height(64.dp),
                prefetchPadding = 160.dp,
                onPrefetch = { prepared = it }
            ) { _, _ -> }
        }
        compose.runOnIdle { state.scrollTo(63, 0) }
        compose.runOnIdle {
            val width = checkNotNull(state.layoutInfo).viewportSize.width
            val lastBufferedColumn = (state.scrollX + width + padding - 1) / columnWidth
            assertTrue(lastBufferedColumn in checkNotNull(prepared).columns)
        }
    }

    @Test
    fun bufferedCellsArePlacedOnlyWhenTheyEnterTheViewport() {
        lateinit var state: GridScrollState
        var prepared: GridPrefetchRange? = null
        var columnWidth = 0
        val placed = mutableSetOf<Long>()
        compose.setContent {
            with(LocalDensity.current) { columnWidth = 40.dp.roundToPx() }
            state = rememberGridScrollState(1, 100, columnWidth = 40.dp)
            LazyMatrixX(
                state, Modifier.width(100.dp).height(42.dp),
                onPrefetch = { prepared = it }
            ) { _, column ->
                Text("$column", Modifier.onPlaced { placed.add(column) })
            }
        }
        compose.runOnIdle {
            assertTrue(4L in checkNotNull(prepared).columns)
            assertFalse(4L in placed)
            state.scrollTo(4L * columnWidth, 0)
        }
        compose.runOnIdle { assertTrue(4L in placed) }
    }

    @Test
    fun linkedPanesTranslateByOnePixelWithinTheSameWindow() {
        lateinit var state: GridScrollState
        var pixel = 0.dp
        compose.setContent {
            with(LocalDensity.current) { pixel = 1.toDp() }
            state = rememberGridScrollState(100, 100)
            Column {
                LazyMatrixX(state, Modifier.width(240.dp).height(42.dp)) { _, column ->
                    Text("Header", Modifier.testTag("header-$column"))
                }
                LazyMatrixXY(state, Modifier.width(240.dp).height(140.dp)) { row, column ->
                    Text("Cell", Modifier.testTag("cell-$row-$column"))
                }
            }
        }

        val header = compose.onNodeWithTag("header-1")
        val cell = compose.onNodeWithTag("cell-0-1")
        val initialLeft = header.getUnclippedBoundsInRoot().left
        assertEquals(initialLeft.value, cell.getUnclippedBoundsInRoot().left.value, 0.01f)

        compose.runOnIdle { state.scrollTo(1, 0) }
        val expectedLeft = (initialLeft - pixel).value
        assertEquals(expectedLeft, header.getUnclippedBoundsInRoot().left.value, 0.01f)
        assertEquals(expectedLeft, cell.getUnclippedBoundsInRoot().left.value, 0.01f)
    }

    @Test
    fun jumpAndLinkedPaneDragCancelBodyFling() {
        lateinit var state: GridScrollState
        var started = 0
        var stopped = 0
        val bodyFling = object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                started++
                try {
                    awaitCancellation()
                } finally {
                    stopped++
                }
            }
        }
        val headerFling = object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float = initialVelocity
        }
        compose.setContent {
            state = rememberGridScrollState(200, 100)
            Row {
                LazyMatrixY(
                    state, Modifier.width(80.dp).height(160.dp).testTag("header"),
                    flingBehavior = headerFling
                ) { row, _ -> Text("$row") }
                LazyMatrixXY(
                    state, Modifier.weight(1f).height(160.dp).testTag("body"),
                    flingBehavior = bodyFling
                ) { row, column -> Text("$row/$column") }
            }
        }

        compose.onNodeWithTag("body").performTouchInput { swipeUp(durationMillis = 120) }
        compose.runOnIdle {
            assertEquals(1, started)
            assertEquals(0, stopped)
            state.scrollTo(0, 600)
        }
        compose.runOnIdle {
            assertEquals(1, stopped)
            assertEquals(600L, state.scrollY)
        }
        compose.onNodeWithTag("body").performTouchInput { swipeUp(durationMillis = 120) }
        compose.runOnIdle { assertEquals(2, started) }
        compose.onNodeWithTag("header").performTouchInput { swipeUp(durationMillis = 120) }
        compose.runOnIdle { assertEquals(2, stopped) }
    }
}
