@file:OptIn(ExperimentalMaterial3Api::class)

package com.oxkrish.glyphiq.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface as AndroidTypeface
import com.oxkrish.glyphiq.ui.theme.AndroidTextRasterizer
import com.glyphiq.core.render.TextFont
import com.glyphiq.core.ringtone.TextEffects
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextAlign
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.unit.dp
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.MusicSync
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.ringtone.ParamGroup
import androidx.compose.material3.Switch
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.Tunable

// Effect controls, shared by the ringtone composer, the live visualizer and Animations.

/**
 * The current effect with ‹ › to flip through them (handy while the music plays) and a browser
 * showing every effect live at once. Used wherever an effect is chosen.
 */
@Composable
fun EffectPickerCard(
    effect: RingtoneEffect,
    values: EffectValues,
    heard: HeardSource?,
    surface: MatrixSurface = DeviceProfiles.PHONE_3.surface as MatrixSurface,
    modifier: Modifier = Modifier,
    onSelect: (RingtoneEffect) -> Unit,
) = TunablePickerCard(effect, values, heard, RingtoneEffects.all, EffectTiles, surface, modifier, onSelect = onSelect)

/**
 * The picker card for any list of [Tunable]s (music effects, moment looks): the current one with
 * ‹ › to flip through them, and a sheet previewing all of them at once. [title] heads the card,
 * [sheetTitle] the sheet; [noun] counts them ("See all 19 looks").
 */
@Composable
fun <T : Tunable> TunablePickerCard(
    effect: T,
    values: EffectValues,
    heard: HeardSource?,
    all: List<T>,
    previews: TilePreviews<T>,
    surface: MatrixSurface = DeviceProfiles.PHONE_3.surface as MatrixSurface,
    modifier: Modifier = Modifier,
    title: String = "Light effect",
    sheetTitle: String = "Light effects",
    noun: String = "effects",
    /** Each item's own saved settings for its tile (else its defaults). */
    saved: ((T) -> EffectValues)? = null,
    /** The light effects library, listed below [all] (‹ › flip through both). */
    more: List<T> = emptyList(),
    onSelect: (T) -> Unit,
) {
    val own = all
    val all = remember(own, more) { own + more }
    val index = all.indexOfFirst { it.id == effect.id }.coerceAtLeast(0)
    var browsing by rememberSaveable { mutableStateOf(false) }
    SectionCard(title, modifier, trailing = {
        Text(
            "${index + 1} / ${all.size}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 16.dp, bottom = 2.dp),
        )
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onSelect(all[(index - 1 + all.size) % all.size]) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous effect")
            }
            Column(
                Modifier.weight(1f).clickable { browsing = true }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(effect.title, style = MaterialTheme.typography.titleMedium)
                NoteText(effect.description, textAlign = TextAlign.Center)
            }
            IconButton(onClick = { onSelect(all[(index + 1) % all.size]) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next effect")
            }
        }
        OutlinedButton(onClick = { browsing = true }, modifier = Modifier.fillMaxWidth()) {
            Text("See all ${all.size} $noun")
        }
    }
    if (browsing) {
        EffectBrowserSheet(effect, values, surface, heard, own, previews, sheetTitle, onSelect = onSelect, onDismiss = { browsing = false }, saved = saved, more = more)
    }
}

/**
 * An effect's settings in three cards: its Shape, its Look (with the shared brightness, contrast
 * and background glow) and Music sync (react on/off, what to follow, sensitivity, fade, and the
 * effect's own music settings). Music settings are hidden while "React to music" is off.
 * [hide] leaves groups out (Animations has no music, so no Music sync) and [hideKeys] single
 * settings; [textFocus] goes on a text effect's field, for the pinned header's "Edit text" button.
 * Any [Tunable] works: the moment lights' looks use it too.
 */
@Composable
fun EffectSettingsCard(
    effect: Tunable,
    values: EffectValues,
    onParam: (String, Float) -> Unit,
    onReset: () -> Unit,
    onText: (String) -> Unit = {},
    hide: Set<ParamGroup> = emptySet(),
    textFocus: FocusRequester? = null,
    hideKeys: Set<String> = emptySet(),
) {
    if (effect.defaultText != null) TextCard(values.text, onText, textFocus)
    val byGroup = effect.params.filter { it.group !in hide && it.key !in hideKeys }.groupBy { it.group }
    var first = true
    for (group in ParamGroup.entries) {
        val params = byGroup[group] ?: continue
        val title = if (group == ParamGroup.SHAPE) "${effect.title} · ${group.label.lowercase()}" else group.label
        val trailing: @Composable () -> Unit = if (first) {
            {
                TextButton(onClick = onReset) {
                    Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset all")
                }
            }
        } else {
            {}
        }
        first = false
        SectionCard(title, trailing = trailing) {
            when (group) {
                ParamGroup.MUSIC -> MusicParams(params, values, onParam)
                ParamGroup.TRANSITION -> params.filter { it.key !in Transitions.unused(values) }.forEach { p ->
                    // A time shows what plays: never under the transition's shortest.
                    if (p.options == null) ParamSlider(p, Transitions.shown(p.key, values)) { onParam(p.key, it) } else Param(p, values, onParam)
                }
                else -> params.forEach { Param(it, values, onParam) }
            }
        }
    }
}

@Composable
private fun MusicParams(params: List<EffectParam>, values: EffectValues, onParam: (String, Float) -> Unit) {
    val react = values.flag(MusicSync.REACT.key)
    ParamToggle(MusicSync.REACT, react) { onParam(MusicSync.REACT.key, if (it) 1f else 0f) }
    if (!react) {
        InfoNote("The effect ignores the music and moves on its own steady rhythm.")
        return
    }
    for (p in params) {
        if (p.key == MusicSync.REACT.key) continue
        Param(p, values, onParam)
        if (p.key == MusicSync.FOLLOW.key) {
            NoteText(FOLLOW_HELP[values[p.key].toInt().coerceIn(0, FOLLOW_HELP.size - 1)])
        }
    }
}

/** What each [com.glyphiq.core.ringtone.Follow] choice reacts to, in [MusicSync.FOLLOW] order. */
private val FOLLOW_HELP = listOf(
    "Hits on the kick drum (and snare): the beat you tap along to.",
    "The bass line and kick: low, heavy motion.",
    "Overall loudness: calm in quiet parts, big in loud ones.",
    "Vocals, guitars and keys.",
    "Hi-hats and cymbals: fast, sparkly motion.",
)

@Composable
private fun Param(p: EffectParam, values: EffectValues, onParam: (String, Float) -> Unit) = when {
    p.toggle -> ParamToggle(p, values.flag(p.key)) { onParam(p.key, if (it) 1f else 0f) }
    p.options != null -> ParamChoice(p, values[p.key].toInt()) { onParam(p.key, it.toFloat()) }
    else -> ParamSlider(p, values[p.key]) { onParam(p.key, it) }
}

@Composable
private fun ParamToggle(p: EffectParam, checked: Boolean, onChange: (Boolean) -> Unit) {
    // The whole row toggles (as SwitchRow does), not only the switch.
    Row(
        Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(p.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** The words a text effect shows, as typed (the Pixel font shows capitals only). */
@Composable
private fun TextCard(text: String, onText: (String) -> Unit, focus: FocusRequester?) {
    val focusManager = LocalFocusManager.current
    SectionCard("Text") {
        OutlinedTextField(
            value = text,
            onValueChange = { onText(it.take(EffectValues.MAX_TEXT)) },
            singleLine = true,
            label = { Text("Text to show") },
            supportingText = { Text("${text.length} / ${EffectValues.MAX_TEXT}") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
        )
    }
}

/** A choice setting as chips. Font choices show each name in its own font. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParamChoice(p: EffectParam, selected: Int, onChange: (Int) -> Unit) {
    val options = p.options ?: return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(p.label, style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, label ->
                val family = if (p.key == TextEffects.FONT.key) fontFamily(TextFont.entries[i]) else null
                FilterChip(
                    selected = i == selected,
                    onClick = { onChange(i) },
                    label = { Text(label, fontFamily = family) },
                )
            }
        }
    }
}

private val fontFamilies = HashMap<TextFont, FontFamily>()

/** The UI version of a [TextFont], for previews of the choice. */
private fun fontFamily(font: TextFont): FontFamily = fontFamilies.getOrPut(font) {
    if (font == TextFont.PIXEL) FontFamily.Monospace else FontFamily(AndroidTypeface(AndroidTextRasterizer.typeface(font)))
}

@Composable
private fun ParamSlider(p: EffectParam, value: Float, onChange: (Float) -> Unit) = DefaultSlider(
    label = p.label,
    value = value,
    default = p.default,
    range = p.min..p.max,
    valueText = p.format(value),
    onChange = onChange,
    step = p.step,
)

