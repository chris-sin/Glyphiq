@file:OptIn(ExperimentalMaterial3Api::class)

package com.oxkrish.glyphiq.ui.components

import com.oxkrish.glyphiq.ui.LocalMatrix
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface as AndroidTypeface
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.TextFont
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.MusicSync
import com.glyphiq.core.ringtone.ParamGroup
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.TextEffects
import com.glyphiq.core.ringtone.Tunable
import com.oxkrish.glyphiq.ui.theme.AndroidTextRasterizer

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
    surface: MatrixSurface = LocalMatrix.current,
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
    surface: MatrixSurface = LocalMatrix.current,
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
    // Only what fits this matrix.
    val own = remember(all, surface) { all.filter { it.fits(surface) } }
    val more = remember(more, surface) { more.filter { it.fits(surface) } }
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
        EffectBrowserSheet(effect, values, surface, heard, own, previews, sheetTitle, onSelect = onSelect, onDismiss = { browsing = false }, saved = saved, library = more)
    }
}

/**
 * An effect's settings, in the same cards on every screen ([BaseSettings.Card]): its own
 * settings ("Iris settings"), then the ones every effect shares: Look (Brightness, Contrast),
 * Music sync, Timing (Speed, Plays) and In, during and out. Only settings that act right now show
 * ([com.glyphiq.core.ringtone.Tunable.shown]): no music settings while "React to music" is off,
 * no time while a transition is None. [hide] leaves groups out (Animations has no music, so no
 * Music sync) and [hideKeys] single settings; [perLight] says under Look that the shared
 * settings stay when another effect is picked (pages that keep them per light). [textFocus] goes
 * on a text effect's field, for the pinned header's "Edit text" button. Any [Tunable] works.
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
    perLight: Boolean = false,
) {
    if (effect.defaultText != null) TextCard(values.text, onText, textFocus)
    if (effect is RingtoneEffect && effect.ownPicture) PictureCard(effect, values)
    // "React to music" itself always shows, so it can be switched back on.
    val surface = LocalMatrix.current
    val shown = effect.params.filter { p -> p.fits(surface) && (p.key == MusicSync.REACT.key || p in effect.shown(values)) }
    val byCard = shown.filter { it.group !in hide && it.key !in hideKeys }.groupBy(BaseSettings::cardOf)
    var first = true
    for (card in BaseSettings.Card.entries) {
        val params = byCard[card] ?: continue
        val title = if (card == BaseSettings.Card.OWN) "${effect.title} settings" else card.label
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
            when (card) {
                BaseSettings.Card.MUSIC -> MusicParams(params, values, onParam)
                BaseSettings.Card.IN_OUT -> params.forEach { p ->
                    // A time shows what plays: never under the transition's shortest.
                    if (p.options == null) ParamSlider(p, Transitions.shown(p.key, values)) { onParam(p.key, it) } else Param(p, values, onParam)
                }
                else -> params.forEach { Param(it, values, onParam) }
            }
            if (card == BaseSettings.Card.LOOK && perLight) NoteText("Brightness, speed, and in, during and out stay the same when you pick another effect.")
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
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(p.label, style = MaterialTheme.typography.bodyLarge)
            if (p.summary.isNotEmpty()) NoteText(p.summary)
        }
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

/** A choice setting: chips for a few options, a [ChoiceStepper] for many (In, during and out always use one, so they match). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParamChoice(p: EffectParam, selected: Int, onChange: (Int) -> Unit) {
    val options = p.options ?: return
    fun family(i: Int) = if (p.key == TextEffects.FONT.key) fontFamily(TextFont.entries[i]) else null
    if (options.size > MAX_CHIPS || p.group == ParamGroup.TRANSITION) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (p.summary.isNotEmpty()) NoteText(p.summary)
            ChoiceStepper(p.label, options, selected, ::family, onChange)
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(p.label, style = MaterialTheme.typography.bodyMedium)
        if (p.summary.isNotEmpty()) NoteText(p.summary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, label ->
                FilterChip(selected = i == selected, onClick = { onChange(i) }, label = { Text(label, fontFamily = family(i)) })
            }
        }
    }
}

/** More options than this and chips would fill the screen. */
private const val MAX_CHIPS = 6

/** One line for a long choice: its [label], then ‹ the current option › to step through them (round and round); a tap on the option lists them all. */
@Composable
private fun ChoiceStepper(label: String, options: List<String>, selected: Int, family: (Int) -> FontFamily?, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = selected.coerceIn(options.indices)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        IconButton(onClick = { onChange((current - 1 + options.size) % options.size) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "$label: previous")
        }
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.width(148.dp), contentPadding = PaddingValues(start = 16.dp, end = 8.dp)) {
                Text(options[current], Modifier.weight(1f), fontFamily = family(current), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Filled.ArrowDropDown, "Show all")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEachIndexed { i, option ->
                    DropdownMenuItem(
                        text = { Text(option, fontFamily = family(i)) },
                        trailingIcon = if (i == current) ({ Icon(Icons.Filled.Check, "Selected") }) else null,
                        onClick = { open = false; onChange(i) },
                    )
                }
            }
        }
        IconButton(onClick = { onChange((current + 1) % options.size) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "$label: next")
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

