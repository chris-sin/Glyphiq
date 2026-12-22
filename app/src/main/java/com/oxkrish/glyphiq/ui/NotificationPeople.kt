package com.oxkrish.glyphiq.ui

import com.oxkrish.glyphiq.ui.components.rememberPermissionRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.oxkrish.glyphiq.trigger.GlyphNotificationListener
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.ui.components.AllowRow
import com.oxkrish.glyphiq.ui.components.NavTile
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.rememberOnResume
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.NothingModal
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The people and group chats of Notification lights, in any app.

/**
 * The people and group chats that light up, in any app. Added from the contact list (Android's
 * own picker: Glyphiq sees only the name chosen), by typing with suggestions (contacts, once
 * allowed, and chats that recently notified), or freely (part of a name is enough).
 */
@Composable
internal fun PeoplePanel(people: List<String>, s: TriggerSettings, onChange: (List<String>) -> Unit) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) } // bumps when a person's look or exception changes
    fun add(name: String) {
        val n = name.trim().take(40)
        if (n.isNotEmpty() && people.none { it.equals(n, ignoreCase = true) }) onChange(people + n)
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        uri?.let { contactName(context, it) }?.let(::add)
    }
    GroupPanel {
        NoteText(
            "Their messages light up in any app (WhatsApp, Telegram, Messages...), even if the app isn't picked.",
            Modifier.padding(16.dp),
        )
        for (p in people) {
            TileDivider()
            val look = remember(p, version) { s.personLook(p) }
            val always = remember(p, version) { s.personAlways(p) }
            NavTile(
                title = p,
                summary = listOfNotNull("Effect: " + (look?.title ?: "Default"), if (always) "Also in quiet hours" else null).joinToString(" · "),
                onClick = { editing = p },
                leading = { Initial(p) },
            )
        }
        TileDivider()
        AddPerson(people, ::add)
        TileDivider()
        NavTile("Pick from contacts", "Glyphiq gets only the name you pick", { pick.launch(null) })
        ContactsSuggestRow()
    }
    editing?.let { p ->
        PersonModal(
            p, s,
            onRemove = {
                s.forgetPerson(p)
                onChange(people - p)
                editing = null
            },
            onClose = {
                version++
                editing = null
            },
        )
    }
}

/** A round initial, standing in for a contact photo (no contact data is read for it). */
@Composable
private fun Initial(name: String) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•",
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

/** The field to add someone: suggestions while typing, Add, and the contact list. */
@Composable
private fun AddPerson(people: List<String>, onAdd: (String) -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    val recent = remember { GlyphNotificationListener.Recent.names() }
    var fromContacts by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(text) {
        val q = text.trim()
        // Checked each time: the permission may have been granted a moment ago.
        fromContacts = if (q.isEmpty() || !hasContacts(context)) emptyList() else withContext(Dispatchers.IO) { contactNames(context, q) }
    }
    val q = text.trim()
    val taken = { n: String -> people.any { it.equals(n, ignoreCase = true) } }
    val suggestions = (fromContacts + recent.filter { q.isNotEmpty() && it.contains(q, ignoreCase = true) })
        .distinctBy { it.lowercase() }.filterNot(taken).take(5)
    val recentChips = recent.filterNot(taken).take(6)
    fun add(n: String) {
        onAdd(n)
        text = ""
    }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(40) },
                placeholder = { Text("A name, like Mum or Family chat") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (q.isNotEmpty()) add(q) }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { add(q) }, enabled = q.isNotEmpty()) { Text("Add") }
        }
        for (n in suggestions) {
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { add(n) }.padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Initial(n)
                Spacer(Modifier.width(12.dp))
                Text(n, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text("Add", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (q.isEmpty() && recentChips.isNotEmpty()) {
            Text("Recent chats", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in recentChips) {
                    androidx.compose.material3.SuggestionChip(onClick = { add(n) }, label = { Text(n) })
                }
            }
        }
        NoteText("Part of a name is enough. For a group chat, type the chat's name.")
    }
}

/** Until contacts are allowed: a row offering suggestions as you type (asks for the permission). */
@Composable
private fun ContactsSuggestRow() {
    val context = LocalContext.current
    val ok = rememberOnResume { hasContacts(context) }
    // Android's dialog pauses the screen, so the answer is read again on resume.
    val ask = rememberPermissionRequest(Manifest.permission.READ_CONTACTS, "Tap Permissions › Contacts › Allow")
    if (ok) return
    TileDivider()
    AllowRow("Suggest names as I type", "Searches your contacts as you type") { ask() }
}

/** A person's own look, whether they break through quiet hours, and remove. */
@Composable
private fun PersonModal(name: String, s: TriggerSettings, onRemove: () -> Unit, onClose: () -> Unit) {
    var look by remember { mutableStateOf(s.personLook(name)) }
    var always by remember { mutableStateOf(s.personAlways(name)) }
    NothingModal(name, "Messages from this person or chat, in any app.", onBack = onClose) {
        LookMenu(look) {
            look = it
            s.setPersonLook(name, it)
        }
        SwitchRow("Also in quiet hours", "Lights up even when the schedule keeps others dark", always) {
            always = it
            s.setPersonAlways(name, it)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Done") }
            OutlinedButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) { Text("Remove") }
        }
    }
}

private fun hasContacts(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

/** Contact names matching [q] (Android's own filter: any part of the name), with permission only. */
private fun contactNames(context: Context, q: String): List<String> = runCatching {
    val uri = ContactsContract.Contacts.CONTENT_FILTER_URI.buildUpon().appendPath(q).build()
    context.contentResolver.query(uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null)?.use { c ->
        buildList { while (c.moveToNext() && size < 6) c.getString(0)?.takeIf { it.isNotBlank() }?.let(::add) }
    }.orEmpty()
}.getOrDefault(emptyList())

/** The name of a contact picked with Android's picker (the pick grants reading just that contact). */
private fun contactName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()
