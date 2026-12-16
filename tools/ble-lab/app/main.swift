// Minimal launcher: carries NSBluetoothAlwaysUsageDescription so that macOS
// grants Bluetooth to the Python agent (child process, inherited responsibility).
import Foundation

let dir = CommandLine.arguments.count > 1
    ? CommandLine.arguments[1]
    : (Bundle.main.object(forInfoDictionaryKey: "SensorAgentDir") as? String ?? "")
let logPath = dir + "/agent.stderr"
FileManager.default.createFile(atPath: logPath, contents: nil)
let log = FileHandle(forWritingAtPath: logPath)!

let p = Process()
p.executableURL = URL(fileURLWithPath: "/opt/homebrew/bin/uv")
p.arguments = ["run", "--quiet", "--with", "bleak", "python", "-I", dir + "/ble_agent.py"]
p.currentDirectoryURL = URL(fileURLWithPath: dir)
p.standardOutput = log
p.standardError = log
do {
    try p.run()
} catch {
    log.write("cannot launch: \(error)\n".data(using: .utf8)!)
    exit(1)
}
p.waitUntilExit()
exit(p.terminationStatus)
