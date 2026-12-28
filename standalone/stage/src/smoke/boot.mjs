// Run against an unpacked distribution. Each first run gets a new offline CEF directory.
import path from "node:path";
import os from "node:os";
import fs from "node:fs";
import {spawn} from "node:child_process";
import {createInterface} from "node:readline";
import {once} from "node:events";
import assert from "node:assert/strict";
const dist = path.resolve(process.argv[2]);
const java = process.env.GRAALVM_HOME || process.env.JAVA_HOME;
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "stage-boot-"));
try {
    for (let i = 0; i < 4; i++) {
        const child = spawn(java ? path.join(java, "bin", "java") : "java", [
            "--enable-native-access=ALL-UNNAMED", "-Daic.timings=true", "-Daic.offline=true",
            "-Daic.cache=" + path.join(tmp, "cef"), "-Daic.saves=" + path.join(tmp,"saves"),
            "-Daic.archive=windows_amd64.tar.gz", "-cp", path.join("lib", "*"),
            "dev.engine_room.flywheel.stage.Stage", "game.json", "--console"
        ], {cwd: dist, windowsHide: true, stdio: ["pipe","pipe","inherit"]});
        const result = once(child, "exit");
        const timer = setTimeout(() => child.kill(), 120000);
        const times = {};
        for await (const line of createInterface({input: child.stdout})) {
            if (line.startsWith("STAGE_START ")) {
                const [,name,millis] = line.split(" ");
                times[name] = Number(millis);
                if (name === "cef" || name === "native") child.stdin.end("quit\n");
            }
        }
        clearTimeout(timer);
        assert.equal((await result)[0], 0);
        assert.ok(times.cef > 0 && times.first_frame > 0 && times.window > 0);
        console.log(i === 0 ? "empty" : "cached", times);
    }
} finally {
    fs.rmSync(tmp, {recursive: true, force: true, maxRetries: 4});
}
