// node boot.mjs <unpacked stage> [project directory] [process count]
import path from "node:path";
import os from "node:os";
import fs from "node:fs";
import {spawn} from "node:child_process";
import {createInterface} from "node:readline";
import {once} from "node:events";
import assert from "node:assert/strict";
const dist = path.resolve(process.argv[2]);
const game = path.resolve(process.argv[3] || dist, 'game.json');
const count = Number(process.argv[4] || 4);
assert.ok(Number.isInteger(count) && count > 0 && count <= 100);
const java = process.env.GRAALVM_HOME || process.env.JAVA_HOME;
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "stage-boot-"));
try {
    for (let i = 0; i < count; i++) {
        const child = spawn(java ? path.join(java, "bin", "java") : "java", [
            "--enable-native-access=ALL-UNNAMED", "-Daic.timings=true", "-Daic.hidden=true", "-Daic.mute=true",
            "-Daic.saves=" + path.join(tmp,"saves"), "-cp", path.join("lib", "*"),
            "dev.engine_room.flywheel.stage.Stage", game, "--console"
        ], {cwd: dist, windowsHide: true, stdio: ["pipe","pipe","inherit"]});
        const result = once(child, "exit");
        const timer = setTimeout(() => child.kill(), 120000);
        const times = {};
        for await (const line of createInterface({input: child.stdout})) {
            if (line.startsWith("STAGE_START ")) {
                const [,name,millis] = line.split(" ");
                times[name] = Number(millis);
                if (name === "flywheel" || name === "native") child.stdin.end("quit\n");
            }
        }
        clearTimeout(timer);
        assert.equal((await result)[0], 0);
        assert.ok(times.flywheel >= times.first_frame && times.first_frame >= times.window && times.window > 0);
        console.log("STAGE_BOOT", i + 1, JSON.stringify(times));
    }
} finally {
    fs.rmSync(tmp, {recursive: true, force: true, maxRetries: 4});
}
