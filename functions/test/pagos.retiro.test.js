process.env.MP_PAYOUT_TEST_TOKEN = "APP_USR-payout-test";
const { test, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const path = require("path");
const { store } = require("./harness");

process.env.MP_ACCESS_TOKEN = "TEST-token-de-prueba";
process.env.MP_WEBHOOK_SECRET = "secreto-webhook";
process.env.GCLOUD_PROJECT = "cuidale-app";
const P = require(path.join(__dirname, "..", "pagos.js"));

const UID = "uid_usuario";
const CUENTA = "c1";

const call = (fn, uid, data) => fn({ auth: uid ? { uid } : null, data });
const saldo = (uid) => (store.get(`billetera/${uid}`) || {}).saldo || 0;
const movimientos = (uid) => [...store.entries()].filter(([k]) => k.startsWith(`billetera/${uid}/movimientos/`)).map(([, d]) => d);
const notifs = (docId) => [...store.keys()].filter((k) => k.startsWith(`usuarios/${docId}/notificaciones/`)).map((k) => store.get(k).tipo);

function seedCuentaMp(uid, id) {
  store.set("cuentas_bancarias/" + id, { uid, tipoDestino: "mercado_pago", mpUserId: "123" });
  store.set("mp_conexiones/" + uid, { user_id: "123", access_token: "oauth-token" });
}

function mockPayout(respond) {
  global.fetch = async (url, options) => url.endsWith("/users/me")
    ? { ok: true, json: async () => ({ id: 123, email: "usuario@example.com" }) }
    : respond(url, options);
}

function seedBilletera(saldoInicial = 50000, movs = []) {
  store.set(`billetera/${UID}`, { uid: UID, saldo: saldoInicial });
  for (const m of movs) {
    store.set(`billetera/${UID}/movimientos/${m.id}`, m);
  }
}

function fetchOk(payload) {
  return async () => ({ ok: true, status: 200, json: async () => payload });
}

function fetchFail() {
  return async () => ({ ok: false, status: 400, json: async () => ({ message: "boom" }) });
}

const resMock = () => {
  const r = { code: 200 };
  r.status = (c) => { r.code = c; return r; };
  r.send = () => r;
  return r;
};

beforeEach(() => {
  store.clear();
  store.set(`usuarios/${UID}`, { uid: UID, rol: "representante", nombre: "Ana" });
  seedBilletera();
  mockPayout(fetchOk({ id: "POP123" }));
});

test("validarRutChileno acepta/rechaza correctamente", () => {
  assert.equal(P._test.validarRutChileno("11.111.111-1"), true);
  assert.equal(P._test.validarRutChileno("12345678-5"), true);
  assert.equal(P._test.validarRutChileno("12345"), false);
  assert.equal(P._test.validarRutChileno("11111111-0"), false);
});

test("calcularComisionRetiro aplica 2% con tope $5.000", () => {
  assert.equal(P._test.calcularComisionRetiro(10000), 200);
  assert.equal(P._test.calcularComisionRetiro(1000), 20);
  assert.equal(P._test.calcularComisionRetiro(500000), 5000);
  assert.equal(P._test.calcularComisionRetiro(100000), 2000);
});

test("registrarCuentaDestino crea cuenta de banco y evita duplicados", async () => {
  const r1 = await call(P.registrarCuentaDestino, UID, {
    tipoDestino: "banco",
    banco: "049",
    tipoCuenta: "corriente",
    numeroCuenta: "12345678",
    titular: "Ana Perez",
    rut: "11111111-1"
  });
  assert.equal(r1.tipoDestino, "banco");
  assert.equal(r1.mascara, "•••• 5678");
  assert.ok(r1.id);
  assert.equal(store.get(`cuentas_bancarias/${r1.id}`).uid, UID);

  const r2 = await call(P.registrarCuentaDestino, UID, {
    tipoDestino: "banco",
    banco: "049",
    tipoCuenta: "corriente",
    numeroCuenta: "12345678",
    titular: "Ana Perez",
    rut: "11111111-1"
  });
  assert.equal(r2.id, r1.id);

  await assert.rejects(
    call(P.registrarCuentaDestino, UID, { tipoDestino: "banco", banco: "999", tipoCuenta: "corriente", numeroCuenta: "12345678", titular: "X", rut: "11111111-1" }),
    (e) => e.code === "invalid-argument"
  );
});

test("registrarCuentaDestino acepta cuenta de Mercado Pago", async () => {
  const r = await call(P.registrarCuentaDestino, UID, {
    tipoDestino: "mercado_pago",
    mpIdentificador: "usuario@test.cl"
  });
  assert.equal(r.tipoDestino, "mercado_pago");
  assert.equal(store.get(`cuentas_bancarias/${r.id}`).mpIdentificador, "usuario@test.cl");
});

test("retirarSaldo descuenta monto + comisión y crea payout", async () => {
  store.set(`usuarios/${UID}`, { uid: UID, rol: "cuidador", nombre: "Ana" });
  seedCuentaMp(UID, CUENTA);
  const r = await call(P.retirarSaldo, UID, { monto: 10000, cuentaId: CUENTA });
    assert.equal(r.estado, "procesando");
  assert.equal(r.comision, 200);
  assert.ok(r.payoutId);
  assert.equal(saldo(UID), 39800);
  const mov = movimientos(UID)[0];
  assert.equal(mov.tipoMovimiento, "retiro");
  assert.equal(mov.estado, "procesando");
  assert.equal(mov.montoNeto, 10000);
  assert.equal(mov.payoutId, "POP123");
});

test("retirarSaldo revierte saldo si el payout falla", async () => {
  seedCuentaMp(UID, CUENTA);
  mockPayout(fetchFail());
  await assert.rejects(
    call(P.retirarSaldo, UID, { monto: 10000, cuentaId: CUENTA }),
    (e) => e.code === "failed-precondition"
  );
  assert.equal(saldo(UID), 50000);
  assert.equal(movimientos(UID)[0].estado, "rechazada");
  assert.ok(notifs(UID).includes("retiro_rechazado"));
});

test("retirarSaldo rechaza sin cuenta registrada", async () => {
  await assert.rejects(
    call(P.retirarSaldo, UID, { monto: 10000, cuentaId: CUENTA }),
    (e) => e.code === "failed-precondition"
  );
});

test("retirarSaldo valida tope por retiro $200.000", async () => {
  seedCuentaMp(UID, CUENTA);
  await assert.rejects(
    call(P.retirarSaldo, UID, { monto: 200001, cuentaId: CUENTA }),
    (e) => e.code === "invalid-argument"
  );
});

test("retirarSaldo limita a 5 retiros por día", async () => {
  seedCuentaMp(UID, CUENTA);
  const hoy = new Intl.DateTimeFormat("en-CA", { timeZone: "America/Santiago", year: "numeric", month: "2-digit", day: "2-digit" }).format(new Date());
  const movs = Array.from({ length: 5 }, (_, idx) => ({
    id: `x_${idx}`,
    tipoMovimiento: "retiro",
    estado: "procesando",
    fechaLocal: hoy,
    monto: -1200
  }));
  seedBilletera(100000, movs);
  await assert.rejects(
    call(P.retirarSaldo, UID, { monto: 10000, cuentaId: CUENTA }),
    (e) => e.code === "failed-precondition" && /límite/.test(e.message)
  );
});

for (const [status, detail, estado, saldoFinal] of [
  ["success", "accredited", "aprobada", 40000],
  ["rejected", "by_bank", "rechazada", 50000],
  ["error", "failed", "procesando", 40000]
]) {
  test("Payout confirma " + status + " sin duplicar saldo ni avisos", async () => {
    seedCuentaMp(UID, CUENTA);
    const iniciado = await call(P.retirarSaldo, UID, { monto: 10000, cuentaId: CUENTA });
    const id = iniciado.movimientoId;
    global.fetch = async (url, options) => {
      assert.equal(options.headers.Authorization, "Bearer APP_USR-payout-test");
      assert.equal(options.headers["X-test-token"], "true");
      return fetchOk(url.endsWith("/POP123") ? { external_reference: id } : {
        id: "TOP123", external_reference: id, amount: { currency: "CLP", value: 10000 },
        status, status_detail: detail
      })();
    };
    const req = { method: "POST", body: { id: "TOP123", payout: { id: "POP123" } } };
    for (let i = 0; i < 2; i++) {
      const res = resMock();
      await P.webhookMercadoPagoPayout(req, res);
      assert.equal(res.code, 200);
    }
    assert.equal(movimientos(UID)[0].estado, estado);
    const retiro = store.get("mp_retiros/" + id);
    assert.equal(retiro.estado, estado);
    assert.equal(retiro.estadoProveedor, status);
    assert.ok(retiro.webhookAt);
    assert.equal(saldo(UID), saldoFinal);
    const avisos = estado === "procesando" ? []
      : [estado === "aprobada" ? "retiro_aprobado" : "retiro_rechazado"];
    assert.deepEqual(notifs(UID), avisos);
  });
}

test("Payout usa correo OAuth, token de prueba y referencia del movimiento", async () => {
  seedCuentaMp(UID, CUENTA);
  let enviado;
  mockPayout(async (url, options) => {
    enviado = { url, headers: options.headers, body: JSON.parse(options.body) };
    return fetchOk({ id: "POP123", transactions: [{ id: "TOP123" }] })();
  });
  const r = await call(P.retirarSaldo, UID, { monto: 5000, cuentaId: CUENTA });
  assert.equal(r.estado, "procesando");
  assert.equal(enviado.url, "https://api.mercadopago.com/v1/payouts");
  assert.equal(enviado.headers.Authorization, "Bearer APP_USR-payout-test");
  assert.equal(enviado.headers["X-test-token"], "true");
  assert.equal(enviado.headers["X-Idempotency-Key"], r.movimientoId);
  assert.equal(store.get("cuentas_bancarias/" + CUENTA).mpEmail, "usuario@example.com");
  assert.deepEqual(enviado.body.transactions, [{
    type: "account", account: { email: "usuario@example.com" },
    amount: { currency: "CLP", value: 5000 }, external_reference: r.movimientoId
  }]);
});

test("Payout rechaza un destino Mercado Pago sin OAuth antes del debito", async () => {
  store.set("cuentas_bancarias/" + CUENTA, { uid: UID, tipoDestino: "mercado_pago" });
  await assert.rejects(call(P.retirarSaldo, UID, { monto: 5000, cuentaId: CUENTA }),
    { code: "failed-precondition" });
  assert.equal(saldo(UID), 50000);
});

test("Payout conserva el retiro pendiente si el proveedor no responde", async () => {
  seedCuentaMp(UID, CUENTA);
  mockPayout(async () => { throw new Error("timeout"); });
  const r = await call(P.retirarSaldo, UID, { monto: 5000, cuentaId: CUENTA });
  assert.equal(r.estado, "procesando");
  assert.equal(saldo(UID), 45000);
});

test("MP: amigableDetalleRetiro traduce el 403 de políticas de desembolsos", () => {
  const m = P._test.amigableDetalleRetiro("PA_UNAUTHORIZED_RESULT_FROM_POLICIES");
  assert.ok(m.includes("Payouts"), "menciona Payouts/Connect");
  assert.ok(m.includes("permisos"), "indica que deben revisarse los permisos");
  assert.equal(P._test.amigableDetalleRetiro("not_found"), "Mercado Pago no encontró la cuenta de destino. Verifica que la cuenta vinculada por OAuth pertenezca a la misma aplicación y al mismo entorno (pruebas/producción) que el Access Token de la app, y que esté habilitada para recibir desembolsos.");
});

test("Payout bancario usa los campos de Chile y registra un rechazo HTTP 403", async () => {
  store.set("cuentas_bancarias/" + CUENTA, {
    uid: UID, tipoDestino: "banco", banco: "049", numeroCuenta: "12345678",
    tipoCuenta: "vista", rut: "11.111.111-1", titular: "Ana Pérez"
  });
  global.fetch = async (url, options) => {
    assert.equal(url, "https://api.mercadopago.com/v1/payouts");
    assert.deepEqual(JSON.parse(options.body).transactions[0].account, {
      number: "12345678", owner_type: "RUT", owner_value: "11111111-1",
      bank_id: "049", account_type: "view_account", holder: "Ana Pérez"
    });
    return { ok: false, status: 403, json: async () => ({ error: "forbidden" }) };
  };
  await assert.rejects(call(P.retirarSaldo, UID, { monto: 5000, cuentaId: CUENTA }), /permisos/);
  const [mov] = movimientos(UID);
  const retiro = store.get("mp_retiros/" + mov.id);
  assert.equal(retiro.httpPayout, 403);
  assert.equal(retiro.envio, "rechazado");
  assert.equal(retiro.estado, "rechazada");
  assert.equal(saldo(UID), 50000);
});

test("La clave de demostración de Payouts nunca envía dinero ni modifica el saldo", async () => {
  const token = process.env.MP_PAYOUT_TEST_TOKEN;
  const emulador = process.env.FUNCTIONS_EMULATOR;
  store.set("cuentas_bancarias/" + CUENTA, {
    uid: UID, tipoDestino: "banco", banco: "049", numeroCuenta: "12345678",
    tipoCuenta: "vista", rut: "11.111.111-1", titular: "Ana Pérez"
  });
  let llamadas = 0;
  global.fetch = async () => { llamadas++; throw new Error("No debe consultar a Mercado Pago"); };
  try {
    process.env.MP_PAYOUT_TEST_TOKEN = "PAYOUTS_DESACTIVADO";
    delete process.env.FUNCTIONS_EMULATOR;
    await assert.rejects(call(P.retirarSaldo, UID, { monto: 5000, cuentaId: CUENTA }), /habilite Payouts/);
    process.env.FUNCTIONS_EMULATOR = "true";
    const retiro = await call(P.retirarSaldo, UID, { monto: 5000, cuentaId: CUENTA });
    assert.equal(retiro.estado, "simulado");
    assert.equal(saldo(UID), 50000);
    assert.equal(llamadas, 0);
  } finally {
    process.env.MP_PAYOUT_TEST_TOKEN = token;
    if (emulador === undefined) delete process.env.FUNCTIONS_EMULATOR;
    else process.env.FUNCTIONS_EMULATOR = emulador;
  }
});
