@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.blazeftl.tgdownloader.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun CountryPickerDialog(current: Country, onPick: (Country) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val state = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    val list = remember(q, current) {
        val t = q.trim().removePrefix("+")
        if (t.isEmpty()) listOf(current) + Countries.all.filter { it.iso != current.iso }
        else Countries.all.filter { it.name.contains(t, true) || it.dial.startsWith(t) || it.iso.equals(t, true) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Bg) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Public, null, tint = Primary)
                Spacer(Modifier.width(10.dp))
                Text("Choose country", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = q, onValueChange = { q = it },
                label = { Text("Country or code") }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) scope.launch { state.expand() } },
                shape = RoundedCornerShape(16.dp), colors = fieldColors(),
            )
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
                itemsIndexed(list, key = { _, c -> c.iso }) { i, c ->
                    Entry(
                        i, list.size, c.name,
                        modifier = Modifier.padding(bottom = ListItemDefaults.SegmentedGap),
                        supporting = "+${c.dial}",
                        onClick = { onPick(c) },
                        leading = { Text(c.flag, fontSize = 28.sp) },
                        trailing = { if (c.iso == current.iso) Icon(Icons.Rounded.Check, "Selected", tint = Primary) },
                    )
                }
            }
        }
    }
}
