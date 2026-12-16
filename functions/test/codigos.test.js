process.env.RUT_HMAC_SECRET = "secreto-de-prueba";
process.env.GMAIL_EMAIL = "app@cuidale.cl";
process.env.GMAIL_PASS = "x";
const { test, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const path = require("path");
const { store, correos } = require("./harness");
const F = require(path.join(__dirname, "..", "index.js"));

const UID = "uid_ana";
const CORREO = "ana@correo.cl";
const call = (fn, data, uid = null) => fn({ auth: uid ? { uid, token: {} } : null, data });
const ultimoCodigo = () => /<b>(\d{6})<\/b>/.exec(correos[correos.length - 1].html)[1];
const otro = (codigo) => String((Number(codigo) + 1) % 1000000).padStart(6, "0").replace(/^0/, "1");

beforeEach(() => {
  store.clear();
  correos.length = 0;
  store.set(`usuarios/${UID}`, {
    uid: UID, correo: CORREO,
    // Restos de la versión anterior, que guardaba el código en el documento público.
    codigos: [{ tipo: "recovery", code_hash: "viejo", expires_at: Date.now() + 60000 }],
    recovery_verified: true
  });
});

test("Códigos: el documento público no guarda nada del código y lo antiguo se limpia", async () => {
  await call(F.sendRecoveryCode, { email: CORREO });
  const publico = store.get(`usuarios/${UID}`);
  assert.deepEqual(publico.codigos, []);
  assert.equal(JSON.stringify(publico).includes("code_hash"), false);
  const privado = store.get(`codigos_verificacion/${UID}_recovery`);
  assert.equal(privado.attempts, 0);
  // Firmado con el secreto: no es el SHA-256 simple del código.
  const sha = require("crypto").createHash("sha256").update(ultimoCodigo()).digest("hex");
  assert.notEqual(privado.code_hash, sha);
});

test("Códigos: sin verificar, la marca antigua recovery_verified ya no permite cambiar la contraseña", async () => {
  await assert.rejects(
    call(F.confirmPasswordReset, { email: CORREO, newPassword: "Segura#123" }),
    { code: "permission-denied" }
  );
  assert.equal(store.has(`__auth/auth_${CORREO}`), false);
});

test("Códigos: recuperación completa, el permiso se usa una sola vez", async () => {
  await call(F.sendRecoveryCode, { email: CORREO });
  await call(F.verifyRecoveryCode, { email: CORREO, code: ultimoCodigo() });
  await call(F.confirmPasswordReset, { email: CORREO, newPassword: "Segura#123" });
  assert.equal(store.get(`__auth/auth_${CORREO}`).password, "Segura#123");
  assert.equal(store.has(`codigos_verificacion/${UID}_recovery`), false);
  await assert.rejects(
    call(F.confirmPasswordReset, { email: CORREO, newPassword: "Otra#12345" }),
    { code: "permission-denied" }
  );
});

test("Códigos: al quinto error se bloquea, incluso si después llega el código correcto", async () => {
  await call(F.sendRecoveryCode, { email: CORREO });
  const bueno = ultimoCodigo();
  for (let i = 1; i <= 4; i++) {
    await assert.rejects(call(F.verifyRecoveryCode, { email: CORREO, code: otro(bueno) }), { code: "permission-denied" });
  }
  await assert.rejects(call(F.verifyRecoveryCode, { email: CORREO, code: otro(bueno) }), { code: "resource-exhausted" });
  await assert.rejects(call(F.verifyRecoveryCode, { email: CORREO, code: bueno }), { code: "resource-exhausted" });
});

test("Códigos: intentos en paralelo no superan el límite", async () => {
  await call(F.sendRecoveryCode, { email: CORREO });
  const malo = otro(ultimoCodigo());
  await Promise.allSettled(Array.from({ length: 20 }, () => call(F.verifyRecoveryCode, { email: CORREO, code: malo })));
  assert.equal(store.get(`codigos_verificacion/${UID}_recovery`).attempts, 5);
});

test("Códigos: el código vencido se rechaza", async () => {
  await call(F.sendVerificationCode, { email: CORREO });
  const ref = `codigos_verificacion/${UID}_verification`;
  store.set(ref, { ...store.get(ref), expires_at: Date.now() - 1 });
  await assert.rejects(call(F.verifyVerificationCode, { email: CORREO, code: ultimoCodigo() }), { code: "failed-precondition" });
});

test("Códigos: verificar el correo marca la cuenta y borra el código", async () => {
  await call(F.sendVerificationCode, { email: CORREO });
  await call(F.verifyVerificationCode, { email: CORREO, code: ultimoCodigo() });
  assert.equal(store.get(`usuarios/${UID}`).verificado, true);
  assert.equal(store.has(`codigos_verificacion/${UID}_verification`), false);
});
