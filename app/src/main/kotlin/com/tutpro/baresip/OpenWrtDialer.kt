package com.tutpro.baresip

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.Call
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.delay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

private data class DialKey(val digit: String, val letters: String)

private val DIAL_ROWS = listOf(
    listOf(DialKey("1", ""), DialKey("2", "ABC"), DialKey("3", "DEF")),
    listOf(DialKey("4", "GHI"), DialKey("5", "JKL"), DialKey("6", "MNO")),
    listOf(DialKey("7", "PQRS"), DialKey("8", "TUV"), DialKey("9", "WXYZ")),
    listOf(DialKey("*", ""), DialKey("0", "+"), DialKey("#", ""))
)

private val GOOGLE_CALL_GREEN = Color(0xFF188038)

@Composable
fun GoogleSearchHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    isRegistered: Boolean,
    hasMissingPermissions: Boolean,
    onGuardClick: () -> Unit,
    onMenuClick: () -> Unit,
    menuContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(52.dp),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "Search",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search contacts",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(onClick = onGuardClick) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = "Permissions and background guard",
                    tint = if (hasMissingPermissions)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Box {
                IconButton(onClick = onMenuClick) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Menu",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                menuContent()
            }
        }
    }
}

private fun canonicalNumberKey(rawUri: String): String {
    val user = rawUri
        .removePrefix("sip:")
        .removePrefix("SIP:")
        .removePrefix("tel:")
        .removePrefix("TEL:")
        .substringBefore("@")
        .substringBefore(";")
    val digits = user.filter { it.isDigit() }
    return if (digits.length >= 10) digits.takeLast(10) else digits.ifEmpty { user.lowercase() }
}

private fun cleanDisplayNumber(rawUri: String): String {
    val user = rawUri
        .removePrefix("sip:")
        .removePrefix("SIP:")
        .removePrefix("tel:")
        .removePrefix("TEL:")
        .substringBefore("@")
        .substringBefore(";")
    val digits = user.filter { it.isDigit() }
    return when {
        digits.length == 11 && digits.startsWith("0") && digits[1] in '6'..'9' -> "+91 ${digits.substring(1, 6)} ${digits.substring(6)}"
        digits.length == 10 && digits[0] in '6'..'9' -> "+91 ${digits.substring(0, 5)} ${digits.substring(5)}"
        digits.length == 12 && digits.startsWith("91") && digits[2] in '6'..'9' -> "+91 ${digits.substring(2, 7)} ${digits.substring(7)}"
        else -> user
    }
}

private data class GroupedRecent(
    val key: String,
    val latest: CallHistory,
    val count: Int,
    val displayName: String,
    val contact: Contact?
)

@Composable
fun GoogleRecentsTab(
    ctx: Context,
    ua: UserAgent,
    query: String,
    onPlaceCall: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val grouped = remember(BaresipService.callHistory.size, BaresipService.contacts.size, ua.account.aor, query) {
        val q = query.trim()
        val raw = BaresipService.callHistory
            .filter { it.aor == ua.account.aor }
            .asReversed()

        val byKey = LinkedHashMap<String, MutableList<CallHistory>>()
        for (h in raw) {
            val k = canonicalNumberKey(h.peerUri)
            byKey.getOrPut(k) { mutableListOf() }.add(h)
        }

        byKey.entries.mapNotNull { (k, list) ->
            val latest = list.first()
            val contact = findContactSmart(latest.peerUri)
            val pretty = contact?.name()?.takeIf { it.isNotBlank() } ?: cleanDisplayNumber(latest.peerUri)
            if (q.isNotEmpty() &&
                !pretty.contains(q, ignoreCase = true) &&
                !k.contains(q.filter { it.isDigit() }, ignoreCase = true)
            ) {
                null
            } else {
                GroupedRecent(
                    key = k,
                    latest = latest,
                    count = list.size,
                    displayName = pretty,
                    contact = contact
                )
            }
        }
    }

    if (grouped.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (query.isBlank()) "No recent calls yet" else "No matching calls",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items(
            items = grouped,
            key = { "${it.key}_${it.latest.stopTime.timeInMillis}" }
        ) { item ->
            val entry = item.latest
            val labelWithCount = if (item.count > 1) "${item.displayName} (${item.count})" else item.displayName
            val timeText = DateUtils.getRelativeTimeSpanString(
                entry.stopTime.timeInMillis,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            ).toString()

            val dirIcon = when {
                entry.direction == "in" && entry.startTime == null -> Icons.AutoMirrored.Filled.CallMissed
                entry.direction == "in" -> Icons.AutoMirrored.Filled.CallReceived
                else -> Icons.AutoMirrored.Filled.CallMade
            }
            val dirTint = if (entry.direction == "in" && entry.startTime == null)
                MaterialTheme.colorScheme.error
            else
                MaterialTheme.colorScheme.onSurfaceVariant

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onPlaceCall(entry.peerUri) }
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ContactAvatarBadge(contact = item.contact, fallbackName = item.displayName)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = labelWithCount,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (entry.direction == "in" && entry.startTime == null)
                            MaterialTheme.colorScheme.error
                        else
                            MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = dirIcon,
                            contentDescription = null,
                            tint = dirTint,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { onPlaceCall(entry.peerUri) }) {
                    Icon(
                        imageVector = Icons.Outlined.Call,
                        contentDescription = "Call ${item.displayName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun GoogleContactsTab(
    query: String,
    onPlaceCall: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val contacts = remember(BaresipService.contacts.size, query) {
        val q = query.trim()
        BaresipService.contacts.filter { c ->
            if (q.isEmpty()) true
            else c.name().contains(q, ignoreCase = true) ||
                c.uris().any { it.uri.contains(q, ignoreCase = true) }
        }
    }

    if (contacts.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (query.isBlank()) "Grant Contacts permission from the shield icon above" else "No matching contacts",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp)
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items(
            items = contacts,
            key = { "${it.id()}_${it.name()}" }
        ) { contact ->
            val primaryUri = contact.uris().firstOrNull()?.uri ?: ""
            val cleanSub = primaryUri.removePrefix("sip:").removePrefix("tel:").substringBefore("@")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = primaryUri.isNotEmpty()) { onPlaceCall(primaryUri) }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ContactAvatarBadge(contact = contact, fallbackName = contact.name())
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.name(),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (cleanSub.isNotEmpty()) {
                        Text(
                            text = cleanSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (primaryUri.isNotEmpty()) {
                    IconButton(onClick = { onPlaceCall(primaryUri) }) {
                        Icon(
                            imageVector = Icons.Outlined.Call,
                            contentDescription = "Call ${contact.name()}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactAvatarBadge(contact: Contact?, fallbackName: String) {
    when (contact) {
        is Contact.AndroidContact -> {
            if (contact.thumbnailUri != null) {
                AsyncImage(
                    model = contact.thumbnailUri,
                    contentDescription = fallbackName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(42.dp).clip(CircleShape)
                )
                return
            }
        }
        is Contact.BaresipContact -> {
            val bmp = contact.avatarImage
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = fallbackName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(42.dp).clip(CircleShape)
                )
                return
            }
        }
        null -> {}
    }
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = fallbackName.firstOrNull()?.uppercase() ?: "#",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GoogleDialpad(
    ua: UserAgent,
    viewModel: ViewModel,
    onPlaceCall: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var number by rememberSaveable { mutableStateOf("") }

    val matches = remember(number, BaresipService.contacts.size) {
        val q = number.trim()
        if (q.length < 2) emptyList()
        else {
            val digitsOnly = q.filter { it.isDigit() || it == '+' }
            BaresipService.contacts.filter { c ->
                val name = c.name()
                val uris = c.uris().map { it.uri }
                name.contains(q, ignoreCase = true) ||
                    uris.any { u ->
                        val cleaned = u.removePrefix("sip:").removePrefix("tel:").substringBefore("@")
                            .filter { it.isDigit() || it == '+' }
                        digitsOnly.isNotEmpty() && cleaned.contains(digitsOnly)
                    }
            }.take(2)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom
    ) {
        // Matching contacts strip above dialpad
        if (matches.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                matches.forEach { contact ->
                    val name = contact.name()
                    val targetUri = contact.uris().firstOrNull()?.uri ?: ""
                    if (targetUri.isNotEmpty()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onPlaceCall(targetUri) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatarBadge(contact = contact, fallbackName = name)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = targetUri.removePrefix("sip:").removePrefix("tel:").substringBefore("@"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.Call,
                                    contentDescription = "Call $name",
                                    tint = GOOGLE_CALL_GREEN,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Number display bar with backspace
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(48.dp))
            Text(
                text = if (number.isEmpty()) "" else number,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                fontSize = if (number.length > 13) 26.sp else 34.sp,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .combinedClickable(
                        enabled = number.isNotEmpty(),
                        onClick = {
                            if (number.isNotEmpty()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                number = number.dropLast(1)
                            }
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            number = ""
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (number.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = "Backspace",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // 4x3 authentic Google Phone tonal pill keypad
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DIAL_ROWS.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.forEach { key ->
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .clip(RoundedCornerShape(32.dp))
                                .combinedClickable(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        number += key.digit
                                    },
                                    onLongClick = {
                                        if (key.digit == "0") {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            number += "+"
                                        }
                                    }
                                ),
                            shape = RoundedCornerShape(32.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = key.digit,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    lineHeight = 30.sp
                                )
                                if (key.letters.isNotEmpty()) {
                                    Text(
                                        text = key.letters,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        letterSpacing = 1.2.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        // Centered Google Phone emerald Call pill
        Button(
            onClick = {
                val target = number.trim()
                if (target.isNotEmpty()) onPlaceCall(target)
            },
            enabled = number.trim().isNotEmpty(),
            modifier = Modifier
                .width(148.dp)
                .height(58.dp),
            shape = RoundedCornerShape(29.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = GOOGLE_CALL_GREEN,
                contentColor = Color.White,
                disabledContainerColor = GOOGLE_CALL_GREEN.copy(alpha = 0.35f),
                disabledContentColor = Color.White.copy(alpha = 0.7f)
            )
        ) {
            Icon(
                imageVector = Icons.Filled.Call,
                contentDescription = "Call",
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Call",
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(Modifier.height(20.dp))
    }
}

private fun findContactSmart(peerUri: String): Contact? {
    Contact.findContact(peerUri)?.let { return it }
    val digits = peerUri.removePrefix("sip:").removePrefix("tel:")
        .substringBefore("@").filter { it.isDigit() }
    if (digits.length < 7) return null
    val tail = digits.takeLast(10)
    return BaresipService.contacts.firstOrNull { c ->
        c.uris().any { u ->
            val uDigits = u.uri.removePrefix("sip:").removePrefix("tel:")
                .substringBefore("@").filter { it.isDigit() }
            uDigits.length >= 7 && uDigits.takeLast(10) == tail
        }
    }
}

@Composable
fun GoogleActiveCallScreen(
    ctx: Context,
    call: Call,
    viewModel: ViewModel,
    onAnswer: () -> Unit,
    onReject: () -> Unit,
    onHangup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val status by call.status
    val onHold by call.callOnHold
    val isSpeakerOn by viewModel.isSpeakerOn.collectAsState()
    var isMuted by remember { mutableStateOf(BaresipService.isMicMuted) }
    var showDtmf by remember { mutableStateOf(false) }
    var dtmfDigits by remember { mutableStateOf("") }
    var elapsedSec by remember { mutableLongStateOf(0L) }

    val startTime = call.startTime
    LaunchedEffect(status, startTime) {
        if (status == "connected" && startTime != null) {
            while (true) {
                elapsedSec = ((System.currentTimeMillis() - startTime.timeInMillis) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            elapsedSec = 0L
        }
    }

    val rawNumber = call.peerUri
        .removePrefix("sip:")
        .removePrefix("tel:")
        .substringBefore("@")
        .substringBefore(";")
    val contact = remember(call.peerUri, BaresipService.contacts.size) { findContactSmart(call.peerUri) }
    val displayName = contact?.name()?.takeIf { it.isNotBlank() }
        ?: Utils.friendlyUri(ctx, call.peerUri, call.ua.account).removePrefix("sip:").substringBefore("@")
    val showSubtitle = displayName != rawNumber && rawNumber.isNotBlank()

    val statusLabel = when (status) {
        "incoming" -> "Incoming call"
        "outgoing" -> "Calling..."
        "ringing" -> "Ringing..."
        "connected" -> if (onHold) "On hold" else String.format("%02d:%02d", elapsedSec / 60, elapsedSec % 60)
        else -> status.replaceFirstChar { it.uppercase() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top caller identity block
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 16.dp)
        ) {
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(20.dp))
            Box(modifier = Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                when (contact) {
                    is Contact.AndroidContact -> {
                        if (contact.thumbnailUri != null) {
                            AsyncImage(
                                model = contact.thumbnailUri,
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(116.dp).clip(CircleShape)
                            )
                        } else {
                            LargeMonogramAvatar(displayName)
                        }
                    }
                    is Contact.BaresipContact -> {
                        val bmp = contact.avatarImage
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(116.dp).clip(CircleShape)
                            )
                        } else {
                            LargeMonogramAvatar(displayName)
                        }
                    }
                    null -> LargeMonogramAvatar(displayName)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = displayName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (showSubtitle) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = rawNumber,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            if (showDtmf && dtmfDigits.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = dtmfDigits,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 2.sp
                )
            }
        }

        // Middle: optional inline DTMF keypad or 2x3 Google Phone action grid
        if (status == "incoming") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Button(
                    onClick = onReject,
                    modifier = Modifier.weight(1f).height(60.dp),
                    shape = RoundedCornerShape(30.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDC2626),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Filled.CallEnd, contentDescription = "Decline", modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Decline", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
                Button(
                    onClick = onAnswer,
                    modifier = Modifier.weight(1f).height(60.dp),
                    shape = RoundedCornerShape(30.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GOOGLE_CALL_GREEN,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Filled.Call, contentDescription = "Answer", modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Answer", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (showDtmf) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                    ) {
                        DIAL_ROWS.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                row.forEach { key ->
                                    Surface(
                                        onClick = {
                                            dtmfDigits += key.digit
                                            Api.call_send_digit(call.callp, key.digit[0])
                                        },
                                        modifier = Modifier.weight(1f).height(50.dp),
                                        shape = RoundedCornerShape(25.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = key.digit,
                                                fontSize = 22.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                CallActionPill(
                                    icon = if (isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                    label = if (isMuted) "Unmute" else "Mute",
                                    active = isMuted,
                                    onClick = {
                                        val next = !isMuted
                                        isMuted = next
                                        BaresipService.setMicMute(next)
                                    }
                                )
                                CallActionPill(
                                    icon = Icons.Filled.Dialpad,
                                    label = "Keypad",
                                    active = showDtmf,
                                    onClick = { showDtmf = !showDtmf }
                                )
                                CallActionPill(
                                    icon = Icons.Filled.VolumeUp,
                                    label = "Speaker",
                                    active = isSpeakerOn,
                                    onClick = { BaresipService.instance?.toggleSpeakerphone() }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                CallActionPill(
                                    icon = if (onHold) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    label = if (onHold) "Resume" else "Hold",
                                    active = onHold,
                                    onClick = {
                                        if (onHold) call.resume() else call.hold()
                                    }
                                )
                                CallActionPill(
                                    icon = Icons.Filled.RadioButtonChecked,
                                    label = if (BaresipService.isRecOn) "Recording" else "Record",
                                    active = BaresipService.isRecOn,
                                    onClick = {
                                        if (status != "connected") {
                                            BaresipService.isRecOn = !BaresipService.isRecOn
                                            if (BaresipService.isRecOn) Api.module_load("sndfile")
                                            else Api.module_unload("sndfile")
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // Prominent crimson End Call pill
                Button(
                    onClick = onHangup,
                    modifier = Modifier.width(164.dp).height(60.dp),
                    shape = RoundedCornerShape(30.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDC2626),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Filled.CallEnd, contentDescription = "End call", modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("End call", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
                if (showDtmf) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        onClick = { showDtmf = false },
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Transparent
                    ) {
                        Text(
                            text = "Hide keypad",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LargeMonogramAvatar(name: String) {
    Box(
        modifier = Modifier
            .size(116.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.firstOrNull()?.uppercase() ?: "#",
            fontSize = 44.sp,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun CallActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(84.dp)
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(58.dp),
            shape = CircleShape,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
