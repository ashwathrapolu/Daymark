import Foundation
import Combine

@MainActor final class SyncStore: ObservableObject {
    @Published private(set) var items: [BoardItem] = []
    @Published private(set) var syncStatus = "Not connected"
    @Published private(set) var lastSynced = ""
    @Published var serverURL: String {
        didSet { UserDefaults.standard.set(serverURL, forKey: "daymark.url") }
    }
    @Published var token: String {
        didSet { UserDefaults.standard.set(token, forKey: "daymark.token") }
    }
    private var pending: [PendingOperation] = []
    private var pollingTask: Task<Void, Never>?
    private var syncing = false

    private let cacheURL: URL = {
        let root = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Daymark", isDirectory: true)
        try? FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        return root.appendingPathComponent("cache.json")
    }()

    init() {
        serverURL = UserDefaults.standard.string(forKey: "daymark.url") ?? "http://127.0.0.1:8787"
        token = UserDefaults.standard.string(forKey: "daymark.token") ?? ""
        if token.isEmpty {
            let file = FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent(".daymark/server.json")
            if let data = try? Data(contentsOf: file),
               let config = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
               let value = config["token"] as? String { token = value }
        }
        if let data = try? Data(contentsOf: cacheURL),
           let cache = try? JSONDecoder().decode(LocalCache.self, from: data) {
            items = cache.items
            pending = cache.pending
        }
    }

    func startSync() {
        guard pollingTask == nil else { return }
        pollingTask = Task { [weak self] in
            while !Task.isCancelled {
                await self?.sync()
                try? await Task.sleep(nanoseconds: 4_000_000_000)
            }
        }
    }

    func stopSync() {
        pollingTask?.cancel()
        pollingTask = nil
    }

    private func persist() {
        if let bytes = try? JSONEncoder().encode(LocalCache(items: items, pending: pending)) {
            try? bytes.write(to: cacheURL, options: .atomic)
        }
    }

    private func object(_ item: BoardItem) -> [String: JSONValue] {
        guard let data = try? JSONEncoder().encode(item),
              var result = try? JSONDecoder().decode([String: JSONValue].self, from: data) else { return [:] }
        // Codable omits nil optionals by default, but sync requires explicit nulls
        // to clear dates, project and area assignments on other devices.
        for key in ["startDate", "deadline", "projectId", "areaId", "completedAt"] {
            if result[key] == nil { result[key] = .null }
        }
        return result
    }

    func makeDraft(kind: String, title: String = "", in selection: String = "inbox") -> BoardItem {
        var item = BoardItem(kind: kind, title: title)
        if kind == "task" {
            switch selection {
            case "today": item.whenBucket = "today"
            case "upcoming": item.whenBucket = "scheduled"; item.startDate = Calendar.current.date(byAdding: .day, value: 1, to: Date())?.daymarkDate
            case "anytime": item.whenBucket = "anytime"
            case "someday": item.whenBucket = "someday"
            default: item.whenBucket = "inbox"
            }
            if selection.hasPrefix("project:") {
                item.projectId = String(selection.dropFirst(8))
                item.whenBucket = "anytime"
            } else if selection.hasPrefix("area:") {
                item.areaId = String(selection.dropFirst(5))
                item.whenBucket = "anytime"
            }
        }
        if kind == "project", selection.hasPrefix("area:") {
            item.areaId = String(selection.dropFirst(5))
        }
        return item
    }

    @discardableResult func create(kind: String, title: String, in selection: String = "inbox") -> BoardItem {
        let item = makeDraft(kind: kind, title: title, in: selection)
        update(item)
        return item
    }

    func update(_ item: BoardItem) {
        let old = items.first(where: { $0.id == item.id })
        let newFields = object(item)
        let oldFields = old.map { object($0) } ?? [:]
        let protected: Set<String> = ["id", "kind", "revision", "updatedAt"]
        let patch = newFields.filter { !protected.contains($0.key) && oldFields[$0.key] != $0.value }
        guard !patch.isEmpty else { return }
        if let index = items.firstIndex(where: { $0.id == item.id }) { items[index] = item }
        else { items.append(item) }
        pending.append(PendingOperation(id: item.id, kind: item.kind, fields: patch))
        persist()
    }

    func complete(_ item: BoardItem) {
        var copy = item
        copy.completed.toggle()
        copy.completedAt = copy.completed ? ISO8601DateFormatter().string(from: Date()) : nil
        update(copy)
    }

    func delete(_ item: BoardItem) {
        var copy = item
        copy.deleted = true
        update(copy)
    }

    private func overlay(_ remote: [BoardItem], operations: [PendingOperation]) -> [BoardItem] {
        var merged = remote
        for op in operations {
            var value = merged.first(where: { $0.id == op.id }) ?? BoardItem(kind: op.kind)
            if value.id != op.id { value.id = op.id }
            var data = object(value)
            data["id"] = .string(op.id)
            data["kind"] = .string(op.kind)
            data.merge(op.fields) { _, new in new }
            if let encoded = try? JSONEncoder().encode(data),
               let result = try? JSONDecoder().decode(BoardItem.self, from: encoded) {
                if let position = merged.firstIndex(where: { $0.id == op.id }) { merged[position] = result }
                else { merged.append(result) }
            }
        }
        return merged
    }

    func sync() async {
        guard !syncing else { return }
        let rawURL = serverURL.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard let base = URL(string: rawURL), ["http", "https"].contains(base.scheme ?? ""), !token.isEmpty else {
            syncStatus = "Set a server address and sync token"
            return
        }
        syncing = true
        defer { syncing = false }
        do {
            if !pending.isEmpty {
                let batch = pending
                var request = URLRequest(url: base.appendingPathComponent("api/ops"))
                request.httpMethod = "POST"
                request.addValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
                request.addValue("application/json", forHTTPHeaderField: "Content-Type")
                request.httpBody = try JSONEncoder().encode(OpBatch(ops: batch))
                request.timeoutInterval = 6
                let (_, result) = try await URLSession.shared.data(for: request)
                guard let http = result as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                    throw URLError(.userAuthenticationRequired)
                }
                let sentIDs = Set(batch.map(\.op_id))
                pending.removeAll { sentIDs.contains($0.op_id) }
                persist()
            }
            var request = URLRequest(url: base.appendingPathComponent("api/state"))
            request.addValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
            request.timeoutInterval = 6
            let (body, response) = try await URLSession.shared.data(for: request)
            guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                throw URLError(.userAuthenticationRequired)
            }
            let snapshot = try JSONDecoder().decode(RemoteSnapshot.self, from: body)
            items = overlay(snapshot.items, operations: pending)
            persist()
            syncStatus = "Synced"
            lastSynced = Date().formatted(date: .omitted, time: .shortened)
        } catch {
            syncStatus = "Offline — edits saved on this Mac"
        }
    }

    var areas: [BoardItem] {
        items.filter { $0.kind == "area" && !$0.deleted }.sorted { $0.sortOrder < $1.sortOrder }
    }

    var projects: [BoardItem] {
        items.filter { $0.kind == "project" && !$0.deleted }.sorted { $0.sortOrder < $1.sortOrder }
    }

    func projectName(for item: BoardItem) -> String? {
        if let id = item.projectId, let target = items.first(where: { $0.id == id }) { return target.title }
        if let id = item.areaId, let target = items.first(where: { $0.id == id }) { return target.title }
        return nil
    }
}
