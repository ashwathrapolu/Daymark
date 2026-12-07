import SwiftUI

private struct BuiltinList: Identifiable {
    let id: String
    let title: String
    let icon: String
    let color: Color
}

private let builtinLists: [BuiltinList] = [
    .init(id: "inbox", title: "Inbox", icon: "tray.fill", color: .blue),
    .init(id: "today", title: "Today", icon: "star.fill", color: .yellow),
    .init(id: "upcoming", title: "Upcoming", icon: "calendar", color: .pink),
    .init(id: "anytime", title: "Anytime", icon: "square.stack.3d.up.fill", color: .teal),
    .init(id: "someday", title: "Someday", icon: "shippingbox.fill", color: .orange),
    .init(id: "logbook", title: "Logbook", icon: "checkmark.seal.fill", color: .green),
]

struct MainView: View {
    @EnvironmentObject var store: SyncStore
    @State private var selectedList: String? = "today"
    private var selection: String { selectedList ?? "today" }
    @State private var search = ""
    @State private var editing: BoardItem?
    @State private var createList = false
    @State private var showConnection = false

    private var title: String {
        if let standard = builtinLists.first(where: { $0.id == selection }) { return standard.title }
        if selection.hasPrefix("project:") { return store.projects.first(where: { $0.id == String(selection.dropFirst(8)) })?.title ?? "Project" }
        if selection.hasPrefix("area:") { return store.areas.first(where: { $0.id == String(selection.dropFirst(5)) })?.title ?? "Area" }
        return "Daymark"
    }

    private var icon: String {
        if let standard = builtinLists.first(where: { $0.id == selection }) { return standard.icon }
        return selection.hasPrefix("project:") ? "circle.dotted.circle" : "square.stack.3d.up"
    }

    private var iconColor: Color {
        builtinLists.first(where: { $0.id == selection })?.color ?? .blue
    }

    private var visibleTasks: [BoardItem] {
        store.items.filter { task in
            matchesView(task, selection: selection, universe: store.items) &&
                (search.isEmpty || task.title.localizedCaseInsensitiveContains(search) || task.notes.localizedCaseInsensitiveContains(search) || task.tags.joined(separator: " ").localizedCaseInsensitiveContains(search))
        }.sorted { a, b in
            if selection == "upcoming", a.startDate != b.startDate { return (a.startDate ?? "9999") < (b.startDate ?? "9999") }
            return a.sortOrder < b.sortOrder
        }
    }

    private var mainTasks: [BoardItem] { visibleTasks.filter { selection != "today" || $0.whenBucket != "evening" } }
    private var eveningTasks: [BoardItem] { selection == "today" ? visibleTasks.filter { $0.whenBucket == "evening" } : [] }

    var body: some View {
        NavigationSplitView {
            List(selection: $selectedList) {
                Section {
                    ForEach(builtinLists) { item in
                        HStack(spacing: 10) {
                            Image(systemName: item.icon).font(.system(size: 14, weight: .medium))
                                .foregroundStyle(item.color).frame(width: 18)
                            Text(item.title).font(.system(size: 13))
                            Spacer(minLength: 0)
                            if item.id == "inbox" {
                                let count = store.items.filter { matchesView($0, selection: "inbox", universe: store.items) }.count
                                if count > 0 { Text("\(count)").font(.caption).foregroundStyle(.secondary) }
                            }
                        }
                        .padding(.vertical, 2)
                        .tag(item.id)
                    }
                }
                Section {
                    ForEach(store.areas) { area in
                        HStack(spacing: 9) {
                            Image(systemName: "square.stack.3d.up").font(.system(size: 12)).foregroundStyle(.gray).frame(width: 18)
                            Text(area.title).fontWeight(.medium)
                        }
                        .tag("area:\(area.id)")
                        ForEach(store.projects.filter { $0.areaId == area.id }) { project in
                            HStack(spacing: 9) {
                                Image(systemName: "circle.dotted.circle").font(.system(size: 12)).foregroundStyle(.gray).frame(width: 18)
                                Text(project.title)
                            }
                            .padding(.leading, 13)
                            .tag("project:\(project.id)")
                        }
                    }
                    ForEach(store.projects.filter { $0.areaId == nil }) { project in
                        HStack(spacing: 9) {
                            Image(systemName: "circle.dotted.circle").font(.system(size: 12)).foregroundStyle(.gray).frame(width: 18)
                            Text(project.title)
                        }.tag("project:\(project.id)")
                    }
                } header: {
                    Text("PROJECTS & AREAS").font(.system(size: 10, weight: .semibold))
                }
            }
            .listStyle(.sidebar)
            .navigationSplitViewColumnWidth(min: 210, ideal: 246, max: 295)
            .safeAreaInset(edge: .bottom) {
                HStack {
                    Button { createList = true } label: { Label("New List", systemImage: "plus").font(.system(size: 12)) }
                        .buttonStyle(.plain)
                    Spacer()
                    Button { showConnection = true } label: { Image(systemName: "slider.horizontal.3") }
                        .buttonStyle(.plain)
                        .help("Sync settings")
                }
                .foregroundStyle(.secondary)
                .padding(.horizontal, 17).padding(.vertical, 12)
                .background(.regularMaterial)
            }
        } detail: {
            VStack(spacing: 0) {
                HStack {
                    Spacer()
                    Image(systemName: "magnifyingglass").foregroundStyle(.tertiary)
                    TextField("Search", text: $search).textFieldStyle(.plain).frame(width: 175)
                    Button { showConnection = true } label: {
                        Image(systemName: store.syncStatus == "Synced" ? "checkmark.icloud" : "icloud.slash")
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(store.syncStatus == "Synced" ? Color.secondary : Color.orange)
                    .help(store.syncStatus)
                }
                .padding(.horizontal, 28).padding(.vertical, 15)
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        HStack(alignment: .center, spacing: 12) {
                            Image(systemName: icon).foregroundStyle(iconColor).font(.system(size: 25))
                            Text(title).font(.system(size: 28, weight: .bold, design: .rounded))
                        }
                        .padding(.bottom, 24)
                        if selection == "today" {
                            Text(Date.now.formatted(.dateTime.weekday(.wide).month(.wide).day()))
                                .font(.caption).foregroundStyle(.tertiary).padding(.bottom, 18)
                        }
                        if selection.hasPrefix("project:"),
                           let project = store.projects.first(where: { "project:\($0.id)" == selection }),
                           !project.notes.isEmpty {
                            Text(project.notes).font(.system(size: 13)).foregroundStyle(.secondary).padding(.bottom, 20)
                        }
                        if mainTasks.isEmpty && eveningTasks.isEmpty {
                            VStack(spacing: 9) {
                                Image(systemName: "checkmark.circle").font(.system(size: 36, weight: .ultraLight))
                                Text(search.isEmpty ? "Nothing here yet" : "No matching tasks")
                                    .font(.system(size: 15))
                                Text("Add a to-do to get started.").font(.caption)
                            }
                            .foregroundStyle(.tertiary)
                            .frame(maxWidth: .infinity).padding(.top, 105)
                        } else {
                            if selection == "upcoming" {
                                ForEach(Array(Dictionary(grouping: mainTasks) { $0.startDate ?? $0.deadline ?? "No date" }.keys.sorted()), id: \.self) { day in
                                    sectionTitle(day == "No date" ? "Later" : parseDaymarkDate(day).formatted(.dateTime.weekday(.wide).month(.abbreviated).day()))
                                    taskRows(mainTasks.filter { ($0.startDate ?? $0.deadline ?? "No date") == day })
                                }
                            } else if selection.hasPrefix("project:") {
                                let grouped = Dictionary(grouping: mainTasks) { $0.heading }
                                if let ungrouped = grouped[""] { taskRows(ungrouped) }
                                ForEach(grouped.keys.filter { !$0.isEmpty }.sorted(), id: \.self) { name in
                                    sectionTitle(name)
                                    taskRows(grouped[name] ?? [])
                                }
                            } else {
                                taskRows(mainTasks)
                            }
                            if !eveningTasks.isEmpty {
                                HStack(spacing: 7) {
                                    Image(systemName: "moon.fill").foregroundStyle(.indigo)
                                    Text("This Evening")
                                }.font(.system(size: 13, weight: .semibold)).padding(.top, 30).padding(.bottom, 10)
                                taskRows(eveningTasks)
                            }
                        }
                        Button { addTask() } label: {
                            Label("New To-Do", systemImage: "plus").font(.system(size: 13))
                        }
                        .buttonStyle(.plain)
                        .foregroundStyle(.secondary)
                        .padding(.top, 20)
                        Spacer(minLength: 80)
                    }
                    .frame(maxWidth: 720, alignment: .leading)
                    .padding(.horizontal, 45).padding(.top, 48)
                    .frame(maxWidth: .infinity, alignment: .center)
                }
                HStack(spacing: 20) {
                    Button { addTask() } label: { Image(systemName: "plus") }.help("New To-Do — ⌘N")
                        .keyboardShortcut("n", modifiers: [.command])
                    Button { createList = true } label: { Image(systemName: "plus.circle") }.help("New Area or Project")
                    Spacer()
                    Text(store.syncStatus).font(.caption2).foregroundStyle(.tertiary)
                    Button { Task { await store.sync() } } label: { Image(systemName: "arrow.clockwise") }.help("Sync now")
                }
                .buttonStyle(.plain).foregroundStyle(.secondary)
                .padding(.horizontal, 28).padding(.vertical, 13)
                .background(Color(nsColor: .windowBackgroundColor))
            }
            .background(Color(nsColor: .textBackgroundColor))
        }
        .sheet(item: $editing) { item in
            TaskEditor(item: item).environmentObject(store)
        }
        .sheet(isPresented: $createList) {
            NewListSheet(selection: selection).environmentObject(store)
        }
        .sheet(isPresented: $showConnection) {
            ConnectionSheet().environmentObject(store)
        }
    }

    @ViewBuilder private func taskRows(_ tasks: [BoardItem]) -> some View {
        ForEach(tasks) { item in
            HStack(alignment: .top, spacing: 11) {
                Button { store.complete(item) } label: {
                    Image(systemName: item.completed ? "checkmark.circle.fill" : "circle")
                        .font(.system(size: 17, weight: .ultraLight))
                        .foregroundStyle(item.completed ? Color.green : Color.gray.opacity(0.6))
                }.buttonStyle(.plain).padding(.top, 2)
                Button { editing = item } label: {
                    VStack(alignment: .leading, spacing: 5) {
                        HStack(spacing: 7) {
                            Text(item.title.isEmpty ? "Untitled To-Do" : item.title)
                                .font(.system(size: 13.5, weight: .medium))
                                .foregroundStyle(.primary)
                            if item.deadline != nil && (item.deadline ?? "") <= Date().daymarkDate {
                                Image(systemName: "flag.fill").font(.system(size: 10)).foregroundStyle(.red)
                            }
                        }
                        if let parent = store.projectName(for: item) {
                            Text(parent).font(.system(size: 11)).foregroundStyle(.secondary)
                        } else if !item.notes.isEmpty {
                            Text(item.notes).lineLimit(1).font(.system(size: 11)).foregroundStyle(.secondary)
                        }
                        if !item.tags.isEmpty || !item.checklist.isEmpty {
                            HStack(spacing: 7) {
                                if !item.checklist.isEmpty {
                                    Label("\(item.checklist.filter(\.done).count)/\(item.checklist.count)", systemImage: "checklist")
                                }
                                ForEach(item.tags.prefix(3), id: \.self) { tag in Text(tag) }
                            }.font(.system(size: 10)).foregroundStyle(.tertiary)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .buttonStyle(.plain)
                .contentShape(Rectangle())
                Button { editing = item } label: {
                    Image(systemName: "chevron.right").foregroundStyle(.quaternary).font(.system(size: 10))
                }.buttonStyle(.plain)
            }
            .padding(.vertical, 9)
            Divider().opacity(0.25)
        }
    }

    @ViewBuilder private func sectionTitle(_ text: String) -> some View {
        Text(text).font(.system(size: 12, weight: .semibold)).foregroundStyle(.blue)
            .padding(.top, 25).padding(.bottom, 8)
        Rectangle().fill(Color.blue.opacity(0.22)).frame(height: 1).padding(.bottom, 4)
    }

    private func addTask() {
        let item = store.makeDraft(kind: "task", in: selection)
        editing = item
    }
}
