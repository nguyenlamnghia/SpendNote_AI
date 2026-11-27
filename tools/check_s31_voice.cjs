// S3.1 acceptance on one AVD with the local Firebase project and the real AudioRecord path.
const assert = require("node:assert/strict");
const { execFile } = require("node:child_process");
const { promisify } = require("node:util");
const fs = require("node:fs/promises");
const path = require("node:path");
const { setTimeout: sleep } = require("node:timers/promises");
const grpc = require("@grpc/grpc-js");
const loader = require("@grpc/proto-loader");

const exec = promisify(execFile);
const root = path.resolve(__dirname, "..");
const pkg = "vn.edu.hust.spendnote.authtest";
const fixture = "s11-1-1795692386286.wav";
const serial = process.env.ANDROID_SERIAL;
const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT;
assert(sdk && serial, "Set ANDROID_HOME and ANDROID_SERIAL to select the AVD");
if (require.main === module) assert.equal(process.env.FIREBASE_AUTH_EMULATOR_HOST, "127.0.0.1:9099");
const adbExe = path.join(sdk, "platform-tools", process.platform === "win32" ? "adb.exe" : "adb");

async function adb(args, binary = false) {
  const { stdout } = await exec(adbExe, ["-s", serial, ...args], {
    encoding: binary ? "buffer" : "utf8", timeout: 180000, maxBuffer: 4 * 1024 * 1024
  });
  return binary ? stdout : stdout.trim();
}
const shell = (...args) => adb(["shell", ...args]);
const file = name => ["exec-out", "run-as", pkg, "cat", "files/" + name];

async function test(method) {
  const output = await shell("am", "instrument", "-w", "-e", "class",
    "vn.edu.hust.spendnote.VoiceFlowTest#" + method, pkg + ".test/androidx.test.runner.AndroidJUnitRunner");
  assert.match(output, /OK \(1 test\)/, output);
  console.log(method + " passed");
}

async function micEndpoint() {
  const discovery = (await adb(["emu", "avd", "discoverypath"])).split(/[\r\n]/)[0];
  const lines = (await fs.readFile(discovery, "utf8")).split(/\r?\n/);
  const field = key => lines.find(line => line.startsWith(key + "="))?.slice(key.length + 1);
  const proto = grpc.loadPackageDefinition(loader.loadSync(path.join(sdk, "emulator/lib/emulator_controller.proto")));
  const client = new proto.android.emulation.control.EmulatorController("127.0.0.1:" + field("grpc.port"),
    grpc.credentials.createInsecure());
  const metadata = new grpc.Metadata();
  metadata.set("authorization", "Bearer " + field("grpc.token"));
  const call = (method, args) => promisify(client[method].bind(client))(args, metadata, { deadline: Date.now() + 10000 });
  return { client, metadata, call };
}

async function inject(endpoint, pcm, signal) {
  // 20 ms per packet. The emulator consumes little-endian signed mono samples at 16 kHz.
  let stream;
  const drained = new Promise((resolve, reject) => {
    stream = endpoint.client.injectAudio(endpoint.metadata, { deadline: Date.now() + 14000 },
      (error) => error ? reject(error) : resolve());
  });
  const send = async () => {
    const start = performance.now();
    try {
      for (let pos = 0; pos < pcm.length && !stream.destroyed && !signal.aborted; pos += 640) {
        stream.write({ format: { samplingRate: 16000, channels: 0, format: 1 },
          audio: pcm.subarray(pos, pos + 640) });
        await sleep(Math.max(0, start + (pos + 640) / 32 - performance.now()));
      }
    } finally { stream.end(); }
  };
  await Promise.all([send(), drained]);
}

async function feedMic(endpoint, pcm, signal) {
  for (const pass of [1, 2]) {
    const deadline = Date.now() + 80000;
    for (;;) {
      if (signal.aborted) return;
      const names = (await shell("run-as", pkg, "ls", "files")).split(/\s+/);
      if (names.includes("s31-ready-" + pass)) break;
      assert(Date.now() < deadline, "AudioRecord did not start pass " + pass);
      await sleep(120);
    }
    if (signal.aborted) return;
    await inject(endpoint, pcm, signal);
    if (pass === 1) await shell("run-as", pkg, "touch", "files/s31-stop");
  }
}

async function main() {
  assert.equal(await shell("getprop", "ro.kernel.qemu"), "1");
  const airplane = await shell("settings", "get", "global", "airplane_mode_on");
  const wifi = await shell("settings", "get", "global", "wifi_on");
  assert(["0", "1"].includes(airplane) && ["0", "1"].includes(wifi));
  const wav = await fs.readFile(path.join(root, "datasets/audio_samples", fixture));
  assert.equal(wav.toString("ascii", 36, 40), "data");
  assert.equal(wav.readUInt32LE(24), 16000);
  const endpoint = await micEndpoint();
  const initialMic = await endpoint.call("getMicrophoneState", {});
  let forwarded = false;
  try {
    await adb(["reverse", "--no-rebind", "tcp:9099", "tcp:9099"]);
    forwarded = true;
    assert.equal(await shell("pm", "clear", pkg), "Success");
    await shell("pm", "revoke", pkg, "android.permission.RECORD_AUDIO");
    await shell("pm", "clear-permission-flags", pkg, "android.permission.RECORD_AUDIO", "user-set", "user-fixed");
    await endpoint.call("setMicrophoneState", { realAudioEnabled: false });
    await test("prepareSession");
    await adb(["reverse", "--remove", "tcp:9099"]);
    forwarded = false;
    await shell("cmd", "connectivity", "airplane-mode", "enable");
    await shell("svc", "wifi", "disable");
    const deadline = Date.now() + 30000;
    while (!/Active default network:\s*none/i.test(await shell("dumpsys", "connectivity"))) {
      assert(Date.now() < deadline, "AVD still has a default network");
      await sleep(300);
    }
    await test("deniedMicManualAndWav");
    const controller = new AbortController();
    const tasks = [test("microphonesAndCancellation"), feedMic(endpoint, wav.subarray(44), controller.signal)];
    try { await Promise.all(tasks); }
    catch (error) {
      controller.abort();
      await shell("am", "force-stop", pkg);
      await Promise.allSettled(tasks);
      throw error;
    }
    const report = { finishedUtc: new Date().toISOString(), runtime: "sherpa-onnx-1.12.35",
      model: "zipformer-vi-30M-int8-2026-02-09",
      sdk: await shell("getprop", "ro.build.version.sdk"), abi: await shell("getprop", "ro.product.cpu.abi"),
      airplaneMode: true, defaultNetwork: false, microphoneInput: fixture, results: {} };
    for (const name of ["wav", "wav-warm", "mic-1", "mic-2"]) {
      report.results[name] = JSON.parse(await adb(file("s31-" + name + ".json")));
    }
    const out = path.join(root, "app/build/s31-results");
    await fs.mkdir(out, { recursive: true });
    await fs.writeFile(path.join(out, "results.json"), JSON.stringify(report, null, 2) + "\n");
    await fs.writeFile(path.join(out, "transcript.png"), await adb(file("s31-transcript.png"), true));
    console.log(JSON.stringify(report));
  } finally {
    try {
      await shell("am", "force-stop", pkg);
      if (forwarded) await adb(["reverse", "--remove", "tcp:9099"]);
      await shell("cmd", "connectivity", "airplane-mode", airplane === "1" ? "enable" : "disable");
      await shell("svc", "wifi", wifi === "1" ? "enable" : "disable");
      await endpoint.call("setMicrophoneState", { realAudioEnabled: initialMic.realAudioEnabled === true });
    } finally { endpoint.client.close(); }
  }
}
module.exports = { micEndpoint, inject };
if (require.main === module) main().catch(error => { console.error(error.message); process.exitCode = 1; });
