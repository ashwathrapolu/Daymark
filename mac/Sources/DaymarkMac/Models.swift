import Foundation

struct CheckItem: Codable, Equatable, Identifiable {
    var id: String = UUID().uuidString
    var title: String = ""
    var done: Bool = false
}

struct BoardItem: Codable, Equatable, Identifiable {
    var id: String = UUID().uuidString
    var kind: String = "task"
    var title: String = ""
    var notes: String = ""
    var whenBucket: String = "inbox"
    var startDate: String? = nil
    var deadline: String? = nil
    var projectId: String? = nil
    var areaId: String? = nil
    var tags: [String] = []
    var checklist: [CheckItem] = []
    var completed: Bool = false
    var completedAt: String? = nil
    var deleted: Bool = false
    var createdAt: String = ISO8601DateFormatter().string(from: Date())
    var updatedAt: String? = nil
    var heading: String = ""
    var repeatRule: String = "none"
    var sortOrder: Double = Date().timeIntervalSince1970
    var revision: Int = 0

    init(kind: String = "task", title: String = "", whenBucket: String = "inbox", projectId: String? = nil, areaId: String? = nil) {
        self.kind = kind
        self.title = title
        self.whenBucket = whenBucket
        self.projectId = projectId
        self.areaId = areaId
    }

    enum CodingKeys: String, CodingKey {
        case id, kind, title, notes, whenBucket, startDate, deadline, projectId, areaId
        case tags, checklist, completed, completedAt, deleted, createdAt, updatedAt
        case heading, repeatRule, sortOrder, revision
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        kind = try c.decodeIfPresent(String.self, forKey: .kind) ?? "task"
        title = try c.decodeIfPresent(String.self, forKey: .title) ?? ""
        notes = try c.decodeIfPresent(String.self, forKey: .notes) ?? ""
        whenBucket = try c.decodeIfPresent(String.self, forKey: .whenBucket) ?? "inbox"
        startDate = try c.decodeIfPresent(String.self, forKey: .startDate)
        deadline = try c.decodeIfPresent(String.self, forKey: .deadline)
        projectId = try c.decodeIfPresent(String.self, forKey: .projectId)
        areaId = try c.decodeIfPresent(String.self, forKey: .areaId)
        tags = try c.decodeIfPresent([String].self, forKey: .tags) ?? []
        checklist = try c.decodeIfPresent([CheckItem].self, forKey: .checklist) ?? []
        completed = try c.decodeIfPresent(Bool.self, forKey: .completed) ?? false
        completedAt = try c.decodeIfPresent(String.self, forKey: .completedAt)
        deleted = try c.decodeIfPresent(Bool.self, forKey: .deleted) ?? false
        createdAt = try c.decodeIfPresent(String.self, forKey: .createdAt) ?? ISO8601DateFormatter().string(from: Date())
        updatedAt = try c.decodeIfPresent(String.self, forKey: .updatedAt)
        heading = try c.decodeIfPresent(String.self, forKey: .heading) ?? ""
        repeatRule = try c.decodeIfPresent(String.self, forKey: .repeatRule) ?? "none"
        sortOrder = try c.decodeIfPresent(Double.self, forKey: .sortOrder) ?? 0
        revision = try c.decodeIfPresent(Int.self, forKey: .revision) ?? 0
    }
}

enum JSONValue: Codable, Equatable {
    case string(String), number(Double), boolean(Bool), array([JSONValue]), object([String: JSONValue]), null

    init(from decoder: Decoder) throws {
        let c = try decoder.singleValueContainer()
        if c.decodeNil() { self = .null }
        else if let b = try? c.decode(Bool.self) { self = .boolean(b) }
        else if let n = try? c.decode(Double.self) { self = .number(n) }
        else if let s = try? c.decode(String.self) { self = .string(s) }
        else if let a = try? c.decode([JSONValue].self) { self = .array(a) }
        else { self = .object(try c.decode([String: JSONValue].self)) }
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        switch self {
        case .string(let s): try c.encode(s)
        case .number(let n): try c.encode(n)
        case .boolean(let b): try c.encode(b)
        case .array(let a): try c.encode(a)
        case .object(let o): try c.encode(o)
        case .null: try c.encodeNil()
        }
    }
}

struct PendingOperation: Codable, Identifiable {
    var op_id: String = UUID().uuidString
    var id: String
    var kind: String
    var fields: [String: JSONValue]
}

struct LocalCache: Codable {
    var items: [BoardItem]
    var pending: [PendingOperation]
}

struct RemoteSnapshot: Codable {
    var schemaVersion: Int
    var revision: Int
    var items: [BoardItem]
}

struct OpBatch: Codable {
    var ops: [PendingOperation]
}

extension Date {
    var daymarkDate: String {
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.dateFormat = "yyyy-MM-dd"
        return fmt.string(from: self)
    }
}

func parseDaymarkDate(_ raw: String?) -> Date {
    let fmt = DateFormatter()
    fmt.locale = Locale(identifier: "en_US_POSIX")
    fmt.dateFormat = "yyyy-MM-dd"
    return fmt.date(from: raw ?? "") ?? Date()
}

func matchesView(_ item: BoardItem, selection: String, universe: [BoardItem], today: String = Date().daymarkDate) -> Bool {
    guard item.kind == "task", !item.deleted else { return false }
    if selection == "logbook" { return item.completed }
    if item.completed { return false }
    if selection.hasPrefix("project:") { return item.projectId == String(selection.dropFirst(8)) }
    if selection.hasPrefix("area:") {
        let area = String(selection.dropFirst(5))
        return item.areaId == area || universe.contains(where: { $0.id == item.projectId && $0.areaId == area })
    }
    let due = item.deadline != nil && item.deadline! <= today
    switch selection {
    case "inbox": return item.whenBucket == "inbox"
    case "today": return ["today", "evening"].contains(item.whenBucket) || (item.whenBucket == "scheduled" && (item.startDate ?? "9999") <= today) || due
    case "upcoming": return (item.whenBucket == "scheduled" && (item.startDate ?? "") > today) || (item.deadline ?? "") > today
    case "anytime": return ["anytime", "today", "evening"].contains(item.whenBucket) || (item.whenBucket == "scheduled" && (item.startDate ?? "9999") <= today)
    case "someday": return item.whenBucket == "someday"
    default: return false
    }
}
