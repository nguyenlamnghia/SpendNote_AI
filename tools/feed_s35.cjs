// The host starts the mic only after the emulator has disabled physical input.
const { micEndpoint, inject } = require("./check_s31_voice.cjs");
const { createInterface } = require("node:readline");
const fs = require("node:fs/promises");
const path = require("node:path");

async function main() {
  const endpoint = await micEndpoint();
  const initial = await endpoint.call("getMicrophoneState", {});
  const lines = createInterface({ input: process.stdin });
  const input = lines[Symbol.asyncIterator]();
  try {
    const directory = path.join(__dirname, "../datasets/audio_samples");
    const files = (await fs.readdir(directory)).filter(name => /^s11-5-\d+\.wav$/.test(name));
    if (files.length !== 1) throw new Error("Expected one S1.1 phở/xăng recording");
    const wav = await fs.readFile(path.join(directory, files[0]));
    await endpoint.call("setMicrophoneState", { realAudioEnabled: false });
    console.log("ready");
    if ((await input.next()).value !== "feed") return;
    await inject(endpoint, wav.subarray(44), new AbortController().signal);
    console.log("injected");
    await input.next();
  } finally {
    try { await endpoint.call("setMicrophoneState", { realAudioEnabled: initial.realAudioEnabled === true }); }
    finally { lines.close(); process.stdin.unref(); endpoint.client.close(); }
  }
}
main().catch(e => { console.error(e.message); process.exitCode = 1; });
