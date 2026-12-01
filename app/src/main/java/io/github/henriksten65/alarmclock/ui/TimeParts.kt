package io.github.henriksten65.alarmclock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/*
 * Typing a time made of parts (alarm: hour and minutes; timer: hours, minutes and seconds).
 *
 * Typing straight away replaces the whole time, with the digits read as before ("630" → 6:30).
 * Tapping a part selects just that part: the next digits replace it and the other parts stay.
 * A part is full after two digits, and then the next part is selected.
 */

/** How one kind of time reads its digits. */
internal class TimePartRules(
    /** At most this many digits when typing the whole time. */
    val maxDigits: Int,
    /** The whole time's digits split into parts, e.g. "630" → ["6", "30"]. */
    val split: (String) -> List<String>,
    /** The parts joined back into the whole time's digits (the inverse of [split]). */
    val join: (List<String>) -> String = { it.joinToString("") },
    /** Backspace while the whole time is selected clears it (else it deletes the last digit). */
    val backspaceClearsSelection: Boolean = false,
    /** A part that can't take a second digit, e.g. an hour starting with 3–9. */
    val fullAfter: (part: Int, digit: Char) -> Boolean = { _, _ -> false },
)

internal const val PART_DIGITS = 2

/**
 * The digits of each part, which part is selected ([active], null = the whole time) and whether
 * the next digit replaces it ([replacing], shown like selected text).
 */
internal data class TimeParts(
    val parts: List<String>,
    val active: Int? = null,
    val replacing: Boolean = true,
) {
    fun select(part: Int) = copy(active = part, replacing = true)

    /** Back to the whole time, selected, so the next digit starts a new time. */
    fun selectAll() = copy(active = null, replacing = true)

    fun type(key: String, rules: TimePartRules): TimeParts =
        key.fold(this) { entry, digit -> if (digit.isDigit()) entry.typeDigit(digit, rules) else entry }

    private fun typeDigit(digit: Char, rules: TimePartRules): TimeParts {
        val part = active
        if (part == null) {
            val base = if (replacing) "" else rules.join(parts)
            val digits = (base + digit).take(rules.maxDigits)
            return TimeParts(rules.split(digits), active = null, replacing = false)
        }
        val typed = (if (replacing) "" else parts[part]) + digit
        val newParts = parts.toMutableList().also { it[part] = typed }
        val full = typed.length >= PART_DIGITS || rules.fullAfter(part, digit)
        return when {
            !full -> TimeParts(newParts, part, replacing = false)
            part < parts.lastIndex -> TimeParts(newParts, part + 1, replacing = true)
            else -> TimeParts(newParts, part, replacing = true) // the last part: more digits start it over
        }
    }

    fun backspace(rules: TimePartRules): TimeParts {
        val part = active
        if (part == null) {
            val digits = if (replacing && rules.backspaceClearsSelection) "" else rules.join(parts).dropLast(1)
            return TimeParts(rules.split(digits), active = null, replacing = false)
        }
        val current = parts[part]
        return when {
            replacing && current.isNotEmpty() -> TimeParts(parts.toMutableList().also { it[part] = "" }, part, replacing = false)
            // An empty part: go on deleting in the part before it.
            current.isEmpty() && part > 0 -> TimeParts(parts, part - 1, replacing = false)
            else -> TimeParts(parts.toMutableList().also { it[part] = current.dropLast(1) }, part, replacing = false)
        }
    }

    /** The value of part [index]; an empty part is 0. */
    fun value(index: Int): Int = parts[index].toIntOrNull() ?: 0

    fun isEmpty(): Boolean = parts.all { it.isEmpty() }

    companion object {
        /** Keeps the entry when the phone is rotated. */
        val Saver: Saver<TimeParts, Any> = listSaver(
            save = { listOf(it.parts.joinToString(","), it.active ?: -1, it.replacing) },
            restore = { TimeParts((it[0] as String).split(","), (it[1] as Int).takeIf { a -> a >= 0 }, it[2] as Boolean) },
        )
    }
}

/**
 * The parts side by side with [separator] between them; tapping a part selects it.
 * The whole time is highlighted while typing replaces it, otherwise the selected part:
 * like selected text while the next digit replaces it, with an outline while it's being typed.
 */
@Composable
internal fun TimePartsDisplay(
    texts: List<AnnotatedString>,
    entry: TimeParts,
    partLabels: List<String>,
    onSelect: (Int) -> Unit,
    style: TextStyle,
    modifier: Modifier = Modifier,
    separator: String = "",
    color: Color = Color.Unspecified,
) {
    val selection = LocalTextSelectionColors.current.backgroundColor
    val outline = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier.selectedHighlight(entry.active == null && entry.replacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        texts.forEachIndexed { i, text ->
            if (i > 0 && separator.isNotEmpty()) Text(separator, style = style, color = color, maxLines = 1)
            val active = entry.active == i
            Text(
                text,
                style = style,
                color = color,
                maxLines = 1,
                modifier = Modifier
                    .clip(shape)
                    .then(
                        when {
                            active && entry.replacing -> Modifier.background(selection, shape)
                            active -> Modifier.border(2.dp, outline, shape)
                            else -> Modifier
                        },
                    )
                    .semantics { selected = active }
                    .clickable(onClickLabel = partLabels[i], role = Role.Button) { onSelect(i) }
                    .padding(horizontal = 4.dp),
            )
        }
    }
}
