package io.github.henriksten65.alarmclock.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/*
 * Drag to reorder the cards of a plain Column (the Timer tab's list sits in a verticalScroll, not a
 * LazyColumn). While a card is dragged the Column keeps its order: the card follows the finger and
 * the cards it passes slide out of its way ([ReorderState.displacement]); the list itself changes
 * once, when it's dropped. So no card moves in the composition mid-drag, which would cancel the gesture.
 */

/** Material's "drag handle" (two lines); not in material-icons-core. */
internal val DragHandleIcon: ImageVector by lazy {
    materialIcon(name = "Filled.DragHandle") {
        materialPath {
            moveTo(20f, 9f)
            horizontalLineTo(4f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(16f)
            verticalLineTo(9f)
            close()
            moveTo(4f, 15f)
            horizontalLineToRelative(16f)
            verticalLineToRelative(-2f)
            horizontalLineTo(4f)
            verticalLineToRelative(2f)
            close()
        }
    }
}

/** The drag state of one list: which card is lifted, how far it moved, where it would land. */
@Stable
internal class ReorderState(private val spacingPx: Float) {
    private val heights = mutableMapOf<Int, Int>()
    /** The ids in list order when the drag started. */
    private var ids: List<Int> = emptyList()
    private var from = -1

    var draggedId by mutableStateOf<Int?>(null)
        private set
    /** How far the dragged card is from its place in the list, in px (finger movement + scrolling). */
    var offset by mutableFloatStateOf(0f)
        private set
    /** Where the dragged card would land: an index into the list. */
    var target by mutableIntStateOf(-1)
        private set
    /** The finger, in window coordinates (for scrolling at the edges). */
    var pointerY = 0f
        private set
    /** The visible part of the list, in window coordinates. */
    var viewport: Rect? = null

    fun setHeight(id: Int, height: Int) {
        heights[id] = height
        if (draggedId != null) updateTarget()
    }

    fun start(id: Int, order: List<Int>, pointerWindowY: Float) {
        ids = order
        from = order.indexOf(id)
        if (from < 0) return
        offset = 0f
        target = from
        pointerY = pointerWindowY
        draggedId = id
    }

    fun drag(dy: Float) {
        if (draggedId == null) return
        offset += dy
        pointerY += dy
        updateTarget()
    }

    /** The list scrolled by [dy] px under a still finger: the dragged card stays under it. */
    fun scrolled(dy: Float) {
        if (draggedId == null) return
        offset += dy
        updateTarget()
    }

    /** Drops the card: returns its id and new index, or null if there was no drag. */
    fun end(): Pair<Int, Int>? {
        val id = draggedId ?: return null
        draggedId = null
        offset = 0f
        return id to target
    }

    fun cancel() {
        draggedId = null
        offset = 0f
    }

    private fun height(index: Int) = (heights[ids[index]] ?: 0).toFloat()

    /** The card lands past each card whose middle its own middle has passed. */
    private fun updateTarget() {
        val tops = FloatArray(ids.size)
        for (i in 1 until ids.size) tops[i] = tops[i - 1] + height(i - 1) + spacingPx
        val middle = tops[from] + height(from) / 2 + offset
        var t = from
        while (t + 1 < ids.size && middle > tops[t + 1] + height(t + 1) / 2) t++
        while (t - 1 >= 0 && middle < tops[t - 1] + height(t - 1) / 2) t--
        target = t
    }

    /** How far the card [id] is moved now: the dragged one follows the finger, the ones it passed make room. */
    fun displacement(id: Int): Float {
        val dragged = draggedId ?: return 0f
        if (id == dragged) return offset
        val i = ids.indexOf(id)
        if (i < 0) return 0f
        val room = height(from) + spacingPx
        return when {
            i in (from + 1)..target -> -room
            i in target until from -> room
            else -> 0f
        }
    }
}

/**
 * The ≡ handle on a card: drag it up or down to move the card. Screen readers get "Move up" /
 * "Move down" actions instead ([onMoveBy] with −1 / +1; null where the card can't go).
 */
@Composable
internal fun DragHandle(
    state: ReorderState,
    id: Int,
    order: List<Int>,
    description: String,
    moveUpLabel: String,
    moveDownLabel: String,
    onMoveBy: (Int) -> Unit,
    onDrop: (id: Int, toIndex: Int) -> Unit,
) {
    val currentOrder by rememberUpdatedState(order)
    val currentOnDrop by rememberUpdatedState(onDrop)
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val downY = remember { floatArrayOf(0f) }
    val index = order.indexOf(id)
    Box(
        Modifier
            .size(48.dp)
            .onGloballyPositioned { coordinates[0] = it }
            .semantics {
                contentDescription = description
                customActions = listOfNotNull(
                    CustomAccessibilityAction(moveUpLabel) { onMoveBy(-1); true }.takeIf { index > 0 },
                    CustomAccessibilityAction(moveDownLabel) { onMoveBy(1); true }.takeIf { index in 0 until order.size - 1 },
                )
            }
            // Where the finger went down: the drag counts from there, touch slop included, so the card stays under it.
            .pointerInput(id) {
                awaitEachGesture { downY[0] = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position.y }
            }
            // While dragging, every event is ours, also those without movement (a finger held at the edge
            // to scroll): the list's own scrolling would otherwise take over and scroll it all back.
            .pointerInput(id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (state.draggedId == id) event.changes.forEach { it.consume() }
                    }
                }
            }
            .pointerInput(id) {
                var started = false
                detectDragGestures(
                    onDragStart = { started = false },
                    onDrag = { change, amount ->
                        change.consume()
                        if (started) {
                            state.drag(amount.y)
                        } else {
                            started = true
                            val down = Offset(change.position.x, downY[0])
                            state.start(id, currentOrder, coordinates[0]?.takeIf { it.isAttached }?.localToWindow(down)?.y ?: 0f)
                            state.drag(change.position.y - downY[0])
                        }
                    },
                    onDragEnd = { state.end()?.let { (dropped, to) -> currentOnDrop(dropped, to) } },
                    onDragCancel = { state.end()?.let { (dropped, to) -> currentOnDrop(dropped, to) } },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(DragHandleIcon, contentDescription = null)
    }
}
