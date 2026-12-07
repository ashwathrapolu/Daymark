// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "DaymarkMac",
    platforms: [.macOS(.v13)],
    products: [.executable(name: "DaymarkMac", targets: ["DaymarkMac"])],
    targets: [.executableTarget(name: "DaymarkMac", path: "Sources/DaymarkMac")]
)
