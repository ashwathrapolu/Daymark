import SwiftUI

struct TaskEditor: View {
    @EnvironmentObject var store: SyncStore
    @Environment(\.dismiss) var dismiss
    @State private var draft: BoardItem
    @State private var tagsText: String
    @State private var plannedDate: Date
    @State private var deadlineDate: Date
    @State private var hasDeadline: Bool

    init(item: BoardItem) {
        _draft = State(initialValue: item)
        _tagsText = State(initialValue: item.tags.joined(separator: ", "))
        _plannedDate = State(initialValue: parseDaymarkDate(item.startDate))
        _deadlineDate = State(initialValue: parseDaymarkDate(item.deadline))
        _hasDeadline = State(initialValue: item.deadline != nil)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack {
                Text("TO-DO").font(.system(size: 10, weight: .semibold)).foregroundStyle(.secondary)
                Spacer()
                Button(role: .destructive) {
                    if store.items.contains(where: { $0.id == draft.id }) { store.delete(draft) }
                    dismiss()
                } label: { Image(systemName: "trash") }
                .buttonStyle(.plain)
                .help("Delete task")
            }
            TextField("What needs to be done?", text: $draft.title)
                .font(.system(size: 22, weight: .semibold))
                .textFieldStyle(.plain)
            VStack(alignment: .leading, spacing: 7) {
                Text("NOTES").font(.system(size: 10, weight: .semibold)).foregroundStyle(.secondary)
                TextEditor(text: $draft.notes)
                    .font(.system(size: 13))
                    .frame(minHeight: 60, maxHeight: 100)
                    .scrollContentBackground(.hidden)
                    .padding(6).background(Color.gray.opacity(0.07), in: RoundedRectangle(cornerRadius: 8))
            }
            HStack(alignment: .top, spacing: 18) {
                VStack(alignment: .leading, spacing: 8) {
                    Picker("When", selection: $draft.whenBucket) {
                        Text("Inbox").tag("inbox")
                        Text("Today").tag("today")
                        Text("This Evening").tag("evening")
                        Text("Anytime").tag("anytime")
                        Text("Upcoming").tag("scheduled")
                        Text("Someday").tag("someday")
                    }
                    if draft.whenBucket == "scheduled" {
                        DatePicker("Start on", selection: $plannedDate, displayedComponents: .date)
                            .datePickerStyle(.compact)
                    }
                    Toggle("Deadline", isOn: $hasDeadline)
                        .toggleStyle(.checkbox)
                    if hasDeadline { DatePicker("Due", selection: $deadlineDate, displayedComponents: .date) }
                }
                VStack(alignment: .leading, spacing: 8) {
                    Picker("Project", selection: Binding(get: { draft.projectId ?? "" }, set: { draft.projectId = $0.isEmpty ? nil : $0 })) {
                        Text("No project").tag("")
                        ForEach(store.projects) { project in Text(project.title).tag(project.id) }
                    }
                    Picker("Area", selection: Binding(get: { draft.areaId ?? "" }, set: { draft.areaId = $0.isEmpty ? nil : $0 })) {
                        Text("No area").tag("")
                        ForEach(store.areas) { area in Text(area.title).tag(area.id) }
                    }
                }
            }
            VStack(alignment: .leading, spacing: 8) {
                Text("TAGS").font(.system(size: 10, weight: .semibold)).foregroundStyle(.secondary)
                TextField("e.g. important, errands", text: $tagsText).textFieldStyle(.roundedBorder)
            }
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("CHECKLIST").font(.system(size: 10, weight: .semibold)).foregroundStyle(.secondary)
                    Spacer()
                    if !draft.checklist.isEmpty {
                        Text("\(draft.checklist.filter(\.done).count) / \(draft.checklist.count)")
                            .font(.caption2).foregroundStyle(.tertiary)
                    }
                }
                ForEach($draft.checklist) { $subitem in
                    HStack {
                        Toggle("", isOn: $subitem.done).labelsHidden().toggleStyle(.checkbox)
                        TextField("Checklist step", text: $subitem.title).textFieldStyle(.plain)
                        Button {
                            draft.checklist.removeAll { $0.id == subitem.id }
                        } label: { Image(systemName: "minus.circle") }
                        .buttonStyle(.plain).foregroundStyle(.tertiary)
                    }
                }
                Button { draft.checklist.append(CheckItem()) } label: {
                    Label("Add checklist item", systemImage: "plus.circle")
                }.buttonStyle(.plain).foregroundStyle(.blue)
            }
            Spacer(minLength: 0)
            HStack {
                Text("Saved offline, synced when connected")
                    .font(.caption2).foregroundStyle(.secondary)
                Spacer()
                Button("Cancel") { dismiss() }.keyboardShortcut(.cancelAction)
                Button("Save") {
                    draft.tags = tagsText.split(separator: ",").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
                    draft.startDate = draft.whenBucket == "scheduled" ? plannedDate.daymarkDate : nil
                    draft.deadline = hasDeadline ? deadlineDate.daymarkDate : nil
                    draft.checklist = draft.checklist.filter { !$0.title.trimmingCharacters(in: .whitespaces).isEmpty }
                    if !draft.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { store.update(draft) }
                    else if store.items.contains(where: { $0.id == draft.id }) { store.delete(draft) }
                    dismiss()
                }
                .buttonStyle(.borderedProminent)
                .keyboardShortcut(.defaultAction)
            }
        }
        .padding(25)
        .frame(width: 560, height: 660)
    }
}

struct NewListSheet: View {
    @EnvironmentObject var store: SyncStore
    @Environment(\.dismiss) var dismiss
    let selection: String
    @State private var kind = "project"
    @State private var title = ""
    @State private var areaId = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            Text("New List").font(.system(size: 22, weight: .bold))
            Picker("Type", selection: $kind) {
                Text("Project").tag("project")
                Text("Area").tag("area")
            }.pickerStyle(.segmented)
            TextField(kind == "area" ? "Area name" : "Project name", text: $title)
            if kind == "project" {
                Picker("Inside area", selection: $areaId) {
                    Text("None").tag("")
                    ForEach(store.areas) { area in Text(area.title).tag(area.id) }
                }
            }
            HStack {
                Spacer()
                Button("Cancel") { dismiss() }
                Button("Create") {
                    var created = store.create(kind: kind, title: title, in: selection)
                    if kind == "project", !areaId.isEmpty {
                        created.areaId = areaId
                        store.update(created)
                    }
                    dismiss()
                }.buttonStyle(.borderedProminent).disabled(title.trimmingCharacters(in: .whitespaces).isEmpty)
            }
        }.padding(28).frame(width: 380)
        .onAppear {
            if selection.hasPrefix("area:") { areaId = String(selection.dropFirst(5)) }
        }
    }
}

struct ConnectionSheet: View {
    @EnvironmentObject var store: SyncStore
    @Environment(\.dismiss) var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack {
                Image(systemName: "arrow.triangle.2.circlepath").foregroundStyle(.blue)
                Text("Sync Settings").font(.system(size: 22, weight: .bold))
            }
            Text("Run the included sync server on your Mac. Enter its address and token here. Android uses the same token and your Mac's local Wi-Fi address.")
                .font(.system(size: 12)).foregroundStyle(.secondary)
            TextField("Server address", text: $store.serverURL)
                .textFieldStyle(.roundedBorder)
            SecureField("Sync token", text: $store.token)
                .textFieldStyle(.roundedBorder)
            HStack(spacing: 8) {
                Circle().fill(store.syncStatus == "Synced" ? .green : .orange).frame(width: 7, height: 7)
                Text(store.syncStatus).font(.caption)
                Spacer()
                if !store.lastSynced.isEmpty { Text("Last synced \(store.lastSynced)").font(.caption2).foregroundStyle(.secondary) }
            }
            HStack {
                Spacer()
                Button("Sync Now") { Task { await store.sync() } }
                Button("Done") { dismiss() }.buttonStyle(.borderedProminent)
            }
        }.padding(28).frame(width: 470)
    }
}
