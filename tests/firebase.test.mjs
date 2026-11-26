import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { readFile } from "node:fs/promises";
import { after, before, test } from "node:test";
import { initializeApp, deleteApp } from "firebase/app";
import {
  connectAuthEmulator, createUserWithEmailAndPassword, getAuth, signInWithEmailAndPassword
} from "firebase/auth";
import {
  Timestamp, collection, connectFirestoreEmulator, deleteDoc, disableNetwork, doc,
  enableNetwork, getDocFromCache, getDocFromServer, getDocsFromCache, getDocsFromServer, getFirestore,
  serverTimestamp, setDoc, terminate, updateDoc, writeBatch
} from "firebase/firestore";

// Test accounts and writes must stay on the two local emulators.
const projectId = "demo-spendnote";
assert.equal(process.env.FIREBASE_AUTH_EMULATOR_HOST, "127.0.0.1:9099");
assert.equal(process.env.FIRESTORE_EMULATOR_HOST, "127.0.0.1:8080");
const apps = [];
const password = "test-password-local";
const createdAt = Timestamp.fromMillis(Date.UTC(2026, 10, 26, 3));
const categories = JSON.parse(await readFile(new URL("../datasets/categories.json", import.meta.url)));
let alice, bob, guest, secondDevice;

async function client(name, email, returning = false) {
  const app = initializeApp({ projectId, apiKey: "demo-api-key" }, name);
  const auth = getAuth(app);
  connectAuthEmulator(auth, "http://127.0.0.1:9099", { disableWarnings: true });
  const db = getFirestore(app);
  connectFirestoreEmulator(db, "127.0.0.1", 8080);
  apps.push({ app, db });
  if (email) {
    const authenticate = returning ? signInWithEmailAndPassword : createUserWithEmailAndPassword;
    await authenticate(auth, email, password);
  }
  return { db, uid: auth.currentUser?.uid };
}

before(async () => {
  const email = `a-${randomUUID()}@example.test`;
  alice = await client("a", email);
  secondDevice = await client("a-device-2", email, true);
  bob = await client("b", `b-${randomUUID()}@example.test`);
  guest = await client("guest");
  assert.equal(secondDevice.uid, alice.uid);
  assert.notEqual(bob.uid, alice.uid);
});

after(async () => {
  for (const { app, db } of apps) {
    await terminate(db);
    await deleteApp(app);
  }
});

function transaction() {
  return {
    amountVnd: 45000, description: "Ăn phở", categoryId: "food", expenseDate: "2026-11-26",
    inputSource: "voice", createdAt, updatedAt: serverTimestamp()
  };
}

function budget() {
  return { limitVnd: 3000000, updatedAt: serverTimestamp() };
}

function entry(client, kind, key, owner = client.uid) {
  return doc(client.db, "users", owner, kind, key);
}

function denied(operation) {
  return assert.rejects(operation, { code: "permission-denied" });
}

for (const [kind, makeData, key, otherKey, patch] of [
  ["transactions", transaction, randomUUID(), randomUUID(), { description: "Ăn sáng" }],
  ["budgets", budget, "2026-11", "2026-12", { limitVnd: 2500000 }]
]) {
  test(`${kind}: owner CRUD and list, cross-account and guest denied`, async t => {
    const target = entry(bob, kind, key);
    await setDoc(target, makeData());
    try {
      const saved = await getDocFromServer(target);
      assert.ok(saved.data().updatedAt instanceof Timestamp);
      assert.ok((await getDocsFromServer(target.parent)).docs.some(d => d.id === key));
      await updateDoc(target, { ...patch, updatedAt: serverTimestamp() });
      const edited = await getDocFromServer(target);
      for (const [field, value] of Object.entries(patch)) assert.equal(edited.get(field), value);
      for (const [who, actor] of [["another account", alice], ["guest", guest]]) {
        const existing = entry(actor, kind, key, bob.uid);
        const fresh = entry(actor, kind, otherKey, bob.uid);
        for (const [action, attempt] of [
          ["get", () => getDocFromServer(existing)],
          ["list", () => getDocsFromServer(existing.parent)],
          ["create", () => setDoc(fresh, makeData())],
          ["update", () => updateDoc(existing, { ...patch, updatedAt: serverTimestamp() })],
          ["delete", () => deleteDoc(existing)]
        ]) await t.test(`${who} ${action}`, () => denied(attempt()));
      }
    } finally {
      await deleteDoc(target);
    }
    assert.equal((await getDocFromServer(target)).exists(), false);
  });
}

test("valid category IDs and input sources from the data contract", async () => {
  const writes = writeBatch(alice.db);
  for (const [index, { id }] of categories.entries()) {
    writes.set(entry(alice, "transactions", randomUUID()), {
      ...transaction(), categoryId: id, inputSource: index % 2 ? "manual" : "voice"
    });
  }
  await writes.commit();
});

test("transaction and budget schemas", async t => {
  const noAmount = transaction();
  delete noAmount.amountVnd;
  const invalid = [
    ["transactions", "bad-id", transaction(), "non-UUID key"],
    ["transactions", randomUUID(), noAmount, "missing amount"],
    ["budgets", "2026-13", budget(), "invalid month"],
    ["budgets", "2026-01", { updatedAt: serverTimestamp() }, "missing limit"]
  ];
  for (const patch of [
    { amountVnd: 0 }, { amountVnd: -1 }, { amountVnd: 1.5 }, { expenseDate: "26/11/2026" },
    { expenseDate: "2026-13-01" }, { categoryId: "unknown" }, { inputSource: "ocr" },
    { description: 12 }, { createdAt: "2026-11-26" }, { updatedAt: createdAt }, { extra: 1 }
  ]) invalid.push(["transactions", randomUUID(), { ...transaction(), ...patch }, JSON.stringify(patch)]);
  for (const patch of [{ limitVnd: 0 }, { limitVnd: -1 }, { limitVnd: 1.5 }, { updatedAt: createdAt }, { extra: 1 }])
    invalid.push(["budgets", "2026-01", { ...budget(), ...patch }, JSON.stringify(patch)]);
  for (const [kind, key, data, label] of invalid)
    await t.test(`${kind} ${label}`, () => denied(setDoc(entry(alice, kind, key), data)));
});

for (const offline of [false, true]) {
  test(`immutable fields and server timestamp, ${offline ? "queued offline" : "online"}`, async t => {
    const ref = entry(alice, "transactions", randomUUID());
    await setDoc(ref, transaction());
    const original = (await getDocFromServer(ref)).data();
    for (const changes of [
      { createdAt: Timestamp.fromMillis(1) }, { inputSource: "manual" },
      { description: "Sửa", updatedAt: original.updatedAt }
    ]) await t.test(Object.keys(changes).join("+"), async () => {
      if (offline) await disableNetwork(alice.db);
      const rejected = denied(updateDoc(ref, { updatedAt: serverTimestamp(), ...changes }));
      if (offline) {
        try {
          const pending = await getDocFromCache(ref);
          assert.equal(pending.metadata.hasPendingWrites, true);
          assert.deepEqual(pending.get(Object.keys(changes)[0]), Object.values(changes)[0]);
        } finally {
          await enableNetwork(alice.db);
        }
      }
      await rejected;
      const local = await getDocFromCache(ref);
      assert.equal(local.metadata.hasPendingWrites, false);
      assert.deepEqual(local.data(), original);
      const result = await getDocFromServer(ref);
      assert.equal(result.metadata.hasPendingWrites, false);
      assert.deepEqual(result.data(), original);
    });
  });

  test(`budget rejects a stale timestamp, ${offline ? "queued offline" : "online"}`, async () => {
    const ref = entry(alice, "budgets", "2026-05");
    await setDoc(ref, budget());
    const original = (await getDocFromServer(ref)).data();
    if (offline) await disableNetwork(alice.db);
    const rejected = denied(updateDoc(ref, { limitVnd: 500000, updatedAt: original.updatedAt }));
    if (offline) {
      try {
        const pending = await getDocFromCache(ref);
        assert.equal(pending.metadata.hasPendingWrites, true);
        assert.equal(pending.get("limitVnd"), 500000);
      } finally {
        await enableNetwork(alice.db);
      }
    }
    await rejected;
    assert.deepEqual((await getDocFromCache(ref)).data(), original);
    assert.deepEqual((await getDocFromServer(ref)).data(), original);
  });
}

test("offline batches update both devices only after a valid commit", async t => {
  const total = snapshot => snapshot.docs.reduce((sum, d) => sum + d.get("amountVnd"), 0);
  const ledger = collection(alice.db, "users", alice.uid, "transactions");
  const remote = collection(secondDevice.db, ledger.path);
  for (const valid of [false, true]) await t.test(valid ? "accept both" : "roll back both", async () => {
    const initial = total(await getDocsFromServer(remote));
    assert.equal(total(await getDocsFromServer(ledger)), initial);
    const refs = [doc(ledger, randomUUID()), doc(ledger, randomUUID())];
    await disableNetwork(alice.db);
    const batch = writeBatch(alice.db);
    batch.set(refs[0], transaction());
    batch.set(refs[1], { ...transaction(), amountVnd: 60000, categoryId: valid ? "transport" : "invalid" });
    const committed = batch.commit();
    const settled = valid ? committed : denied(committed);
    try {
      const pending = await Promise.all(refs.map(ref => getDocFromCache(ref)));
      assert.ok(pending.every(d => d.metadata.hasPendingWrites));
      assert.equal(pending.reduce((sum, d) => sum + d.get("amountVnd"), 0), 105000);
      assert.equal(total(await getDocsFromCache(ledger)), initial + 105000);
      assert.equal(total(await getDocsFromServer(remote)), initial);
    } finally {
      await enableNetwork(alice.db);
    }
    await settled;
    assert.equal(total(await getDocsFromCache(ledger)), initial + (valid ? 105000 : 0));
    for (const records of [ledger, remote]) {
      const snapshot = await getDocsFromServer(records);
      assert.equal(total(snapshot), initial + (valid ? 105000 : 0));
      for (const ref of refs) assert.equal(snapshot.docs.some(d => d.id === ref.id), valid);
    }
  });
});
