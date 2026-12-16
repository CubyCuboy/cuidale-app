// Fakes mínimos de firebase-functions y firebase-admin para probar pagos.js en memoria.
const Module = require("module");
const crypto = require("crypto");

class HttpsError extends Error {
  constructor(code, message) { super(message); this.code = code; }
}

// ---------------- Firestore en memoria ----------------
const store = new Map(); // path -> data
let autoId = 0;
const SERVER_TS = { __serverTimestamp: true };
const DELETE_SENTINEL = { __deleteSentinel: true };

function clone(v) { return v === undefined ? undefined : JSON.parse(JSON.stringify(v)); }

class DocSnap {
  constructor(ref, data) { this.ref = ref; this.id = ref.id; this._d = data; this.exists = data !== undefined; }
  data() { return clone(this._d); }
  get(f) { return this._d ? this._d[f] : undefined; }
}
class DocRef {
  constructor(path) { this.path = path; this.id = path.split("/").pop(); }
  get parent() {
    const col = this.path.split("/").slice(0, -1).join("/");
    const ref = new ColRef(col);
    const dueno = col.split("/").slice(0, -1).join("/");
    ref.parent = dueno ? new DocRef(dueno) : null;
    return ref;
  }
  collection(n) { return new ColRef(`${this.path}/${n}`); }
  async get() { return new DocSnap(this, store.get(this.path)); }
  async set(d, opts) { writeSet(this.path, d, opts); }
  async update(d) { writeUpdate(this.path, d); }
  async delete() { store.delete(this.path); }
}
class Query {
  constructor(path, filters, lim) { this.path = path; this.filters = filters || []; this.lim = lim; }
  where(f, op, v) { return new Query(this.path, [...this.filters, [f, op, v]], this.lim); }
  limit(n) { return new Query(this.path, this.filters, n); }
  async get() {
    const depth = this.path.split("/").length + 1;
    let docs = [...store.entries()].filter(([p]) => p.startsWith(this.path + "/") && p.split("/").length === depth)
      .filter(([, d]) => this.filters.every(([f, , v]) => d[f] === v))
      .map(([p, d]) => new DocSnap(new DocRef(p), d));
    if (this.lim) docs = docs.slice(0, this.lim);
    return { docs, empty: docs.length === 0, size: docs.length };
  }
}
// Consulta sobre todas las subcolecciones con ese nombre (collectionGroup).
class GroupQuery {
  constructor(name, filters, lim) { this.name = name; this.filters = filters || []; this.lim = lim; }
  where(f, op, v) { return new GroupQuery(this.name, [...this.filters, [f, op, v]], this.lim); }
  limit(n) { return new GroupQuery(this.name, this.filters, n); }
  async get() {
    let docs = [...store.entries()].filter(([p]) => {
      const s = p.split("/");
      return s.length % 2 === 0 && s[s.length - 2] === this.name;
    })
      .filter(([, d]) => this.filters.every(([f, , v]) => d[f] === v))
      .map(([p, d]) => new DocSnap(new DocRef(p), d));
    if (this.lim) docs = docs.slice(0, this.lim);
    return { docs, empty: docs.length === 0, size: docs.length };
  }
}
class ColRef extends Query {
  constructor(path) { super(path); }
  doc(id) { return new DocRef(`${this.path}/${id || "auto" + (++autoId)}`); }
}
function resolve(d) {
  const out = {};
  for (const [k, v] of Object.entries(d)) {
    if (v === DELETE_SENTINEL) continue;
    out[k] = v === SERVER_TS ? Date.now() : v;
  }
  return clone(out);
}
function writeSet(path, d, opts) {
  const prev = store.get(path);
  const merged = { ...prev, ...resolve(d) };
  for (const k of Object.keys(d)) {
    if (d[k] === DELETE_SENTINEL) delete merged[k];
  }
  store.set(path, opts && opts.merge && prev ? merged : resolve(d));
}
function writeUpdate(path, d) {
  const prev = store.get(path);
  if (!prev) throw new Error(`NOT_FOUND update ${path}`);
  const merged = { ...prev, ...resolve(d) };
  for (const k of Object.keys(d)) {
    if (d[k] === DELETE_SENTINEL) delete merged[k];
  }
  store.set(path, merged);
}

let txLock = Promise.resolve();
const firestore = {
  collection: (n) => new ColRef(n),
  collectionGroup: (n) => new GroupQuery(n),
  batch: () => {
    const ops = [];
    return {
      delete: (r) => ops.push(() => store.delete(r.path)),
      set: (r, d, o) => ops.push(() => writeSet(r.path, d, o)),
      update: (r, d) => ops.push(() => writeUpdate(r.path, d)),
      commit: async () => ops.forEach((o) => o())
    };
  },
  // Transacciones serializadas: emula el aislamiento de Firestore.
  runTransaction: (fn) => {
    const run = txLock.then(async () => {
      const writes = []; let wrote = false;
      const tx = {
        create: (ref, d) => {
          if (store.has(ref.path)) throw new Error("document already exists");
          wrote = true;
          writes.push(() => writeSet(ref.path, d));
        },
        get: async (ref) => { if (wrote) throw new Error("read after write in transaction"); return ref.get(); },
        set: (ref, d, o) => { wrote = true; writes.push(() => writeSet(ref.path, d, o)); },
        update: (ref, d) => { wrote = true; writes.push(() => writeUpdate(ref.path, d)); },
        delete: (ref) => { wrote = true; writes.push(() => store.delete(ref.path)); }
      };
      const res = await fn(tx);
      writes.forEach((w) => w());
      return res;
    });
    txLock = run.catch(() => {});
    return run;
  }
};
const admin = {
  database: () => ({
    ref: (path) => ({
      key: path.split("/").pop(),
      set: async (valor) => store.set(path, clone(valor)),
      push: () => {
        const key = "push" + (++autoId);
        return { key, set: async (valor) => store.set(`${path}/${key}`, clone(valor)) };
      },
      orderByKey: () => ({
        limitToLast: (n) => ({
          get: async () => {
            const depth = path.split("/").length + 1;
            const hijos = [...store.entries()]
              .filter(([p]) => p.startsWith(path + "/") && p.split("/").length === depth)
              .sort(([a], [b]) => (a < b ? -1 : 1))
              .slice(-n);
            return { forEach: (fn) => hijos.forEach(([p, v]) => { fn({ key: p.split("/").pop(), val: () => clone(v) }); }) };
          }
        })
      }),
      get: async () => {
        const depth = path.split("/").length + 1;
        const hijos = [...store.entries()].filter(([p]) => p.startsWith(path + "/") && p.split("/").length === depth);
        return {
          exists: () => store.has(path) || hijos.length > 0,
          val: () => clone(store.get(path)),
          forEach: (fn) => hijos.forEach(([p, v]) => { fn({ key: p.split("/").pop(), val: () => clone(v) }); })
        };
      },
      update: async (cambios) => {
        for (const [clave, valor] of Object.entries(cambios)) {
          const [id, campo] = clave.split("/");
          const destino = `${path}/${id}`;
          const actual = { ...(store.get(destino) || {}) };
          if (valor === null) delete actual[campo];
          else actual[campo] = clone(valor);
          store.set(destino, actual);
        }
      }
    })
  }),
  storage: () => ({
    bucket: () => ({
      deleteFiles: async ({ prefix }) => { store.set(`__storage_borrado/${prefix.replace(/\//g, "|")}`, true); }
    })
  }),
  firestore: Object.assign(() => firestore, {
    FieldValue: {
      serverTimestamp: () => SERVER_TS,
      delete: () => DELETE_SENTINEL
    },
    Timestamp: { now: () => Date.now(), fromDate: (d) => d.toISOString() }
  }),
  app: () => ({ options: { projectId: "cuidale-app" } }),
  initializeApp: () => {},
  auth: () => ({
    getUserByEmail: async (correo) => ({ uid: `auth_${correo}` }),
    updateUser: async (uid, cambios) => { store.set(`__auth/${uid}`, cambios); }
  })
};
// Correos que index.js "envía" (para leer el código en las pruebas).
const correos = [];

const fakes = {
  "firebase-functions/v2/https": { onCall: (_o, h) => h, onRequest: (_o, h) => h, HttpsError },
  "firebase-functions/v2/scheduler": { onSchedule: (_o, h) => h },
  "firebase-functions/v2/firestore": { onDocumentWritten: (_o, h) => h, onDocumentCreated: (_o, h) => h },
  "firebase-functions/v2/database": { onValueWritten: (_o, h) => h },
  "firebase-functions/params": { defineSecret: (n) => ({ value: () => process.env[n] }) },
  "firebase-admin": admin,
  "firebase-functions/v2": { setGlobalOptions: () => {} },
  "nodemailer": { createTransport: () => ({ sendMail: async (m) => { correos.push(m); } }) }
};
const origLoad = Module._load;
Module._load = (req, ...rest) => fakes[req] || origLoad.call(Module, req, ...rest);

function firmar(secret, dataId, requestId, ts) {
  const m = `id:${dataId};request-id:${requestId};ts:${ts};`;
  return `ts=${ts},v1=` + crypto.createHmac("sha256", secret).update(m).digest("hex");
}

module.exports = { store, HttpsError, firmar, correos };
