package app.daymark.sync

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

private val BrandBlue = Color(0xFF248DDE)
private val DeepText = Color(0xFF1E2227)
private val LightBackground = Color(0xFFFFFFFF)
private val SectionGrey = Color(0xFF8C9095)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = DaymarkStore(applicationContext)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = BrandBlue,
                    onPrimary = Color.White,
                    background = LightBackground,
                    surface = LightBackground,
                    onSurface = DeepText
                )
            ) { DaymarkApp(store) }
        }
    }
}

private data class NavItem(val id: String, val name: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val color: Color)
private val baseNav = listOf(
    NavItem("inbox", "Inbox", Icons.Default.Inbox, Color(0xFF218DD8)),
    NavItem("today", "Today", Icons.Default.Star, Color(0xFFF5BD16)),
    NavItem("upcoming", "Upcoming", Icons.Default.CalendarMonth, Color(0xFFE76087)),
    NavItem("anytime", "Anytime", Icons.Default.ListAlt, Color(0xFF42B5B9)),
    NavItem("someday", "Someday", Icons.Default.WbTwilight, Color(0xFFE0AD4B)),
    NavItem("logbook", "Logbook", Icons.Default.CheckCircle, Color(0xFF40AE73))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DaymarkApp(store: DaymarkStore) {
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(initialValue = DrawerValue.Closed)
    var selected by remember { mutableStateOf("today") }
    var query by remember { mutableStateOf("") }
    var isSearch by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<BoardItem?>(null) }
    var newListOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }

    LaunchedEffect(store) {
        while (true) {
            store.sync()
            delay(6000)
        }
    }

    val title = baseNav.firstOrNull { it.id == selected }?.name
        ?: store.items.firstOrNull { ("project:" + it.id) == selected || ("area:" + it.id) == selected }?.title
        ?: "Tasks"
    val icon = baseNav.firstOrNull { it.id == selected }?.icon ?: Icons.Default.Folder
    val iconColor = baseNav.firstOrNull { it.id == selected }?.color ?: BrandBlue
    val current = store.items.filter {
        matchesView(it, selected, store.items) && (query.isBlank() || it.title.contains(query, ignoreCase = true) ||
            it.notes.contains(query, ignoreCase = true) || it.tags.any { t -> t.contains(query, ignoreCase = true) })
    }.sortedWith(compareBy<BoardItem> { if (selected == "upcoming") it.startDate ?: it.deadline ?: "9999" else "" }.thenBy { it.sortOrder })
    val normal = if (selected == "today") current.filter { it.whenBucket != "evening" } else current
    val evening = if (selected == "today") current.filter { it.whenBucket == "evening" } else emptyList()

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(306.dp),
                drawerContainerColor = Color(0xFFF7F8FA)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 28.dp, bottom = 24.dp)
                ) {
                    Box(
                        modifier = Modifier.size(30.dp).background(BrandBlue, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.width(11.dp))
                    Text("Daymark", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                baseNav.forEach { entry ->
                    NavigationDrawerItem(
                        label = { Text(entry.name, fontSize = 14.sp) },
                        selected = selected == entry.id,
                        onClick = { selected = entry.id; query = ""; scope.launch { drawer.close() } },
                        icon = { Icon(entry.icon, null, tint = entry.color, modifier = Modifier.size(21.dp)) },
                        modifier = Modifier.padding(horizontal = 11.dp).height(46.dp),
                        shape = RoundedCornerShape(8.dp)
                    )
                }
                HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 17.dp), color = Color(0xFFE1E4E8))
                Text("PROJECTS & AREAS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SectionGrey,
                    modifier = Modifier.padding(start = 26.dp, bottom = 9.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    store.getAreas().forEach { area ->
                        NavigationDrawerItem(
                            label = { Text(area.title, fontSize = 13.sp, fontWeight = FontWeight.Medium) },
                            selected = selected == "area:${area.id}",
                            onClick = { selected = "area:${area.id}"; scope.launch { drawer.close() } },
                            icon = { Icon(Icons.Default.Folder, null, modifier = Modifier.size(18.dp), tint = SectionGrey) },
                            modifier = Modifier.padding(horizontal = 11.dp).height(43.dp), shape = RoundedCornerShape(8.dp)
                        )
                        store.getProjects().filter { it.areaId == area.id }.forEach { project ->
                            NavigationDrawerItem(
                                label = { Text(project.title, fontSize = 13.sp) },
                                selected = selected == "project:${project.id}",
                                onClick = { selected = "project:${project.id}"; scope.launch { drawer.close() } },
                                icon = { Icon(Icons.Default.MoreHoriz, null, modifier = Modifier.size(17.dp), tint = SectionGrey) },
                                modifier = Modifier.padding(start = 32.dp, end = 11.dp).height(42.dp),
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }
                    store.getProjects().filter { it.areaId == null }.forEach { project ->
                        NavigationDrawerItem(
                            label = { Text(project.title, fontSize = 13.sp) },
                            selected = selected == "project:${project.id}",
                            onClick = { selected = "project:${project.id}"; scope.launch { drawer.close() } },
                            icon = { Icon(Icons.Default.MoreHoriz, null, modifier = Modifier.size(17.dp), tint = SectionGrey) },
                            modifier = Modifier.padding(horizontal = 11.dp).height(42.dp), shape = RoundedCornerShape(8.dp)
                        )
                    }
                }
                HorizontalDivider(color = Color(0xFFE1E4E8))
                TextButton(
                    onClick = { newListOpen = true; scope.launch { drawer.close() } },
                    modifier = Modifier.fillMaxWidth().padding(12.dp)
                ) { Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(7.dp)); Text("New List") }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("", fontSize = 15.sp) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Default.Menu, "Open lists") }
                    },
                    actions = {
                        IconButton(onClick = { isSearch = !isSearch; if (!isSearch) query = "" }) { Icon(Icons.Default.Search, "Search") }
                        IconButton(onClick = { scope.launch { store.sync() } }) {
                            Icon(if (store.syncStatus == "Synced") Icons.Default.CloudDone else Icons.Default.CloudOff, "Sync status",
                                tint = if (store.syncStatus == "Synced") SectionGrey else Color(0xFFDC9853))
                        }
                        IconButton(onClick = { settingsOpen = true }) { Icon(Icons.Default.Settings, "Sync settings") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = LightBackground)
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { editor = store.newDraft(selected = selected) },
                    containerColor = BrandBlue,
                    contentColor = Color.White,
                    shape = CircleShape,
                    modifier = Modifier.size(58.dp)
                ) { Icon(Icons.Default.Add, "New to-do", Modifier.size(28.dp)) }
            },
            containerColor = LightBackground
        ) { insets ->
            Column(Modifier.fillMaxSize().padding(insets)) {
                if (isSearch) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        label = { Text("Find to-dos") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 10.dp)
                    )
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 24.dp, end = 20.dp, top = 26.dp, bottom = 105.dp)
                ) {
                    item(key = "title") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, null, tint = iconColor, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(13.dp))
                            Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
                        }
                        if (selected == "today") Text(
                            LocalDate.now().dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() } + ", " + LocalDate.now().toString(),
                            fontSize = 12.sp, color = SectionGrey, modifier = Modifier.padding(top = 11.dp)
                        )
                        Spacer(Modifier.height(30.dp))
                    }
                    if (current.isEmpty()) {
                        item(key = "empty") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = 74.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Default.CheckCircle, null, tint = Color(0xFFD2D5D9), modifier = Modifier.size(44.dp))
                                Spacer(Modifier.height(16.dp))
                                Text(if (query.isNotBlank()) "No matching tasks" else "Nothing here yet", color = SectionGrey)
                                Text("Tap + to create a to-do", fontSize = 12.sp, color = Color(0xFFB8BCC1))
                            }
                        }
                    } else if (selected == "upcoming") {
                        val grouped = current.groupBy { it.startDate ?: it.deadline ?: "Later" }
                        grouped.keys.sorted().forEach { date ->
                            item(key = "date:$date") { ListHeading(date) }
                            items(grouped[date] ?: emptyList(), key = { it.id }) { task ->
                                TaskListRow(task, store.parentName(task), onComplete = { store.complete(task) }, onOpen = { editor = task })
                            }
                        }
                    } else {
                        items(normal, key = { it.id }) { task ->
                            TaskListRow(task, store.parentName(task), onComplete = { store.complete(task) }, onOpen = { editor = task })
                        }
                        if (evening.isNotEmpty()) {
                            item(key = "evening") {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 30.dp, bottom = 10.dp)) {
                                    Icon(Icons.Default.WbTwilight, null, tint = Color(0xFF8276B4), modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("This Evening", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            items(evening, key = { it.id }) { task ->
                                TaskListRow(task, store.parentName(task), onComplete = { store.complete(task) }, onOpen = { editor = task })
                            }
                        }
                    }
                }
                Text(
                    store.syncStatus,
                    color = SectionGrey,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(start = 22.dp, bottom = 8.dp)
                )
            }
        }
    }

    editor?.let { task ->
        ModalBottomSheet(
            onDismissRequest = { editor = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            TaskEditorSheet(
                task = task,
                store = store,
                onSave = { store.save(it); editor = null; scope.launch { store.sync() } },
                onDelete = { store.delete(task); editor = null },
                onClose = { editor = null }
            )
        }
    }
    if (newListOpen) NewListDialog(
        store = store,
        selected = selected,
        onDismiss = { newListOpen = false },
        onCreated = { id, kind -> selected = "$kind:$id"; newListOpen = false }
    )
    if (settingsOpen) ConnectionDialog(
        store = store,
        onDismiss = { settingsOpen = false },
        onSave = { address, secret ->
            store.configure(address, secret)
            settingsOpen = false
            scope.launch { store.sync() }
        }
    )
}

@Composable
private fun ListHeading(title: String) {
    Column(Modifier.padding(top = 21.dp, bottom = 4.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = BrandBlue)
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = BrandBlue.copy(alpha = 0.18f))
    }
}

@Composable
private fun TaskListRow(task: BoardItem, parent: String?, onComplete: () -> Unit, onOpen: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            IconButton(onClick = onComplete, modifier = Modifier.size(30.dp)) {
                Icon(
                    if (task.completed) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    "Complete",
                    tint = if (task.completed) Color(0xFF45AE74) else Color(0xFFC7CCD2),
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clickable(onClick = onOpen).padding(top = 2.dp)) {
                Text(task.title.ifBlank { "Untitled To-Do" }, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (parent != null) {
                    Spacer(Modifier.height(5.dp))
                    Text(parent, color = SectionGrey, fontSize = 11.sp)
                } else if (task.notes.isNotBlank()) {
                    Text(task.notes, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp,
                        color = SectionGrey, modifier = Modifier.padding(top = 4.dp))
                }
                if (task.tags.isNotEmpty() || task.checklist.isNotEmpty()) {
                    Spacer(Modifier.height(5.dp))
                    val progress = if (task.checklist.isNotEmpty()) "${task.checklist.count { it.done }}/${task.checklist.size}  " else ""
                    Text(progress + task.tags.take(3).joinToString(" · "), fontSize = 10.sp, color = Color(0xFF9BA0A6))
                }
            }
            IconButton(onClick = onOpen, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.ChevronRight, null, tint = Color(0xFFD0D3D6), modifier = Modifier.size(19.dp))
            }
        }
        HorizontalDivider(color = Color(0xFFF1F1F1), thickness = 0.7.dp)
    }
}

@Composable
private fun SelectionMenu(label: String, current: String, choices: List<Pair<String, String>>, onChoose: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = SectionGrey)
        Spacer(Modifier.height(6.dp))
        Box {
            OutlinedButton(onClick = { expanded = true }, shape = RoundedCornerShape(9.dp)) {
                Text(choices.firstOrNull { it.first == current }?.second ?: "None", fontSize = 12.sp)
                Spacer(Modifier.width(5.dp))
                Icon(Icons.Default.ChevronRight, null, modifier = Modifier.size(15.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                choices.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.second) },
                        onClick = { onChoose(option.first); expanded = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskEditorSheet(task: BoardItem, store: DaymarkStore, onSave: (BoardItem) -> Unit,
                            onDelete: () -> Unit, onClose: () -> Unit) {
    var draft by remember(task.id) { mutableStateOf(task) }
    var tags by remember(task.id) { mutableStateOf(task.tags.joinToString(", ")) }
    var startText by remember(task.id) { mutableStateOf(task.startDate ?: LocalDate.now().toString()) }
    var deadlineText by remember(task.id) { mutableStateOf(task.deadline ?: "") }
    var message by remember { mutableStateOf("") }
    val whenOptions = listOf(
        "inbox" to "Inbox", "today" to "Today", "evening" to "This Evening",
        "anytime" to "Anytime", "scheduled" to "Upcoming", "someday" to "Someday"
    )

    Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 700.dp).verticalScroll(rememberScrollState())
            .padding(start = 22.dp, end = 22.dp, bottom = 32.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("TO-DO", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = SectionGrey)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Delete", tint = SectionGrey) }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close", tint = SectionGrey) }
        }
        OutlinedTextField(
            value = draft.title, onValueChange = { draft = draft.copy(title = it) },
            label = { Text("To-do title") },
            modifier = Modifier.fillMaxWidth(), singleLine = false, maxLines = 3
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = draft.notes, onValueChange = { draft = draft.copy(notes = it) },
            label = { Text("Notes") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp), minLines = 2
        )
        Spacer(Modifier.height(18.dp))
        SelectionMenu("When", draft.whenBucket, whenOptions) { draft = draft.copy(whenBucket = it) }
        if (draft.whenBucket == "scheduled") {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = startText, onValueChange = { startText = it },
                label = { Text("Start date · YYYY-MM-DD") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        }
        Spacer(Modifier.height(13.dp))
        OutlinedTextField(
            value = deadlineText, onValueChange = { deadlineText = it },
            label = { Text("Deadline · YYYY-MM-DD (optional)") },
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Spacer(Modifier.height(16.dp))
        SelectionMenu("Project", draft.projectId ?: "", listOf("" to "No project") + store.getProjects().map { it.id to it.title }) {
            draft = draft.copy(projectId = it.ifBlank { null })
        }
        Spacer(Modifier.height(14.dp))
        SelectionMenu("Area", draft.areaId ?: "", listOf("" to "No area") + store.getAreas().map { it.id to it.title }) {
            draft = draft.copy(areaId = it.ifBlank { null })
        }
        Spacer(Modifier.height(15.dp))
        OutlinedTextField(value = tags, onValueChange = { tags = it },
            label = { Text("Tags (comma-separated)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(Modifier.height(12.dp))
        if (draft.projectId != null) {
            OutlinedTextField(value = draft.heading, onValueChange = { draft = draft.copy(heading = it) },
                label = { Text("Project heading (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(12.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("CHECKLIST", color = SectionGrey, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            if (draft.checklist.isNotEmpty()) Text("${draft.checklist.count { it.done }}/${draft.checklist.size}", fontSize = 11.sp, color = SectionGrey)
        }
        draft.checklist.forEach { entry ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = entry.done, onCheckedChange = { checked ->
                    draft = draft.copy(checklist = draft.checklist.map { if (it.id == entry.id) it.copy(done = checked) else it })
                })
                OutlinedTextField(value = entry.title, onValueChange = { value ->
                    draft = draft.copy(checklist = draft.checklist.map { if (it.id == entry.id) it.copy(title = value) else it })
                }, placeholder = { Text("Step") }, modifier = Modifier.weight(1f), singleLine = true)
                IconButton(onClick = { draft = draft.copy(checklist = draft.checklist.filterNot { it.id == entry.id }) }) {
                    Icon(Icons.Default.Close, "Remove step", tint = SectionGrey, modifier = Modifier.size(17.dp))
                }
            }
            Spacer(Modifier.height(5.dp))
        }
        TextButton(onClick = { draft = draft.copy(checklist = draft.checklist + CheckItem()) }) {
            Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
            Text("Add checklist item")
        }
        if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = {
                val startValid = draft.whenBucket != "scheduled" || runCatching { LocalDate.parse(startText) }.isSuccess
                val deadlineValid = deadlineText.isBlank() || runCatching { LocalDate.parse(deadlineText) }.isSuccess
                if (draft.title.isBlank()) message = "Give this to-do a title."
                else if (!startValid || !deadlineValid) message = "Use dates in YYYY-MM-DD format."
                else onSave(draft.copy(
                    title = draft.title.trim(),
                    startDate = if (draft.whenBucket == "scheduled") startText else null,
                    deadline = deadlineText.takeIf { it.isNotBlank() },
                    tags = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                    checklist = draft.checklist.filter { it.title.isNotBlank() }
                ))
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) { Text("Save To-Do") }
    }
}

@Composable
private fun NewListDialog(store: DaymarkStore, selected: String, onDismiss: () -> Unit, onCreated: (String, String) -> Unit) {
    var kind by remember { mutableStateOf("project") }
    var name by remember { mutableStateOf("") }
    var area by remember { mutableStateOf(selected.takeIf { it.startsWith("area:") }?.removePrefix("area:") ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New List") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SelectionMenu("Type", kind, listOf("project" to "Project", "area" to "Area")) { kind = it }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                if (kind == "project") SelectionMenu("Inside area", area, listOf("" to "No area") + store.getAreas().map { it.id to it.title }) { area = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) {
                    val draft = BoardItem(kind = kind, title = name.trim(), areaId = area.takeIf { kind == "project" && it.isNotBlank() })
                    store.save(draft)
                    onCreated(draft.id, kind)
                }
            }, enabled = name.isNotBlank()) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ConnectionDialog(store: DaymarkStore, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var url by remember { mutableStateOf(store.serverURL) }
    var secret by remember { mutableStateOf(store.token) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wi-Fi Sync") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Enter the Wi-Fi address and token printed by the Daymark server running on your Mac.", fontSize = 13.sp)
                OutlinedTextField(value = url, onValueChange = { url = it },
                    label = { Text("Mac server URL") }, placeholder = { Text("http://192.168.1.5:8787") }, singleLine = true)
                OutlinedTextField(value = secret, onValueChange = { secret = it },
                    label = { Text("Sync token") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                Text("Same Wi-Fi network · offline edits are stored locally · your tasks never use Things Cloud",
                    color = SectionGrey, fontSize = 11.sp)
                Text(store.syncStatus, fontSize = 11.sp, color = SectionGrey)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(url, secret) }, enabled = url.startsWith("http") && secret.isNotBlank()) { Text("Save & Sync") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
