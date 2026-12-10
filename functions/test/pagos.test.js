process.env.MP_PAYOUT_TEST_TOKEN = "APP_USR-payout-test";
const { test, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const path = require("path");
const { store, firmar } = require("./harness");

process.env.MP_ACCESS_TOKEN = "TEST-token-de-prueba";
process.env.MP_WEBHOOK_SECRET = "secreto-webhook";
process.env.GCLOUD_PROJECT = "cuidale-app";
const P = require(path.join(__dirname, "..", "pagos.js"));

const REP = "uid_rep";
const CUI = "uid_cui";
const SOL = "sol1";
const call = (fn, uid, data) => fn({ auth: uid ? { uid } : null, data });
const saldo = (uid) => (store.get(`billetera/${uid}`) || {}).saldo || 0;
const movimientos = (uid) => (store.get(`billetera/${uid}`) || {}).movimientos || [];
const notifs = (docId) => [...store.keys()].filter((k) => k.startsWith(`usuarios/${docId}/notificaciones/`)).map((k) => store.get(k).tipo);

beforeEach(() => {
  store.clear();
  store.set("usuarios/hashRep", { uid: REP, rol: "representante", nombre: "Ana" });
  store.set("usuarios/hashCui", { uid: CUI, rol: "cuidador", nombre: "Bruno" });
  store.set(`solicitudes/${SOL}`, { id: SOL, estado: "cerrada", representanteUid: REP, cuidadorUid: CUI, cuidadorNombre: "Bruno", representanteNombre: "Ana", nombrePaciente: "Rosa", pacienteFichaId: "fp1", montoAcordado: 30000, horasAcordadas: 6 });
  store.set(`fichas/${CUI}`, { especializacion: "Adulto mayor" });
  store.set("fichas/fp1", { edad: "85" });
  store.set(`billetera/${REP}`, { uid: REP, saldo: 50000, movimientos: [] });
});

test("C20-51: el cuidador inicia el cobro y queda pendiente para el representante", async () => {
  const r = await call(P.iniciarCobro, CUI, { solicitudId: SOL });
  assert.equal(r.estado, "pendiente");
  assert.equal(r.saldoSuficiente, true);
  assert.equal(store.get(`cobros/${SOL}`).monto, 30000);
  assert.ok(notifs("hashRep").includes("cobro_recibido"));
});

test("C20-52: cambiar monto u horas exige confirmación del representante", async () => {
  const r = await call(P.iniciarCobro, CUI, { solicitudId: SOL, monto: 35000, horas: 7 });
  assert.equal(r.estado, "requiere_confirmacion");
  await assert.rejects(call(P.pagarCobro, REP, { cobroId: SOL }), /confirmar los cambios/);
  await call(P.responderCambiosCobro, REP, { cobroId: SOL, aceptar: true });
  assert.equal(store.get(`cobros/${SOL}`).estado, "pendiente");
});

test("C20-53: no se puede crear un cobro duplicado", async () => {
  await call(P.iniciarCobro, CUI, { solicitudId: SOL });
  await assert.rejects(call(P.iniciarCobro, CUI, { solicitudId: SOL }), (e) => e.code === "already-exists");
});

test("C20-54: no se puede cobrar un servicio inexistente o ajeno", async () => {
  await assert.rejects(call(P.iniciarCobro, CUI, { solicitudId: "no-existe" }), (e) => e.code === "failed-precondition");
  await assert.rejects(call(P.iniciarCobro, "otro_cuidador", { solicitudId: SOL }), (e) => e.code === "failed-precondition");
});

test("C20-55: pago exitoso transfiere el saldo, notifica y finaliza el servicio", async () => {
  await call(P.iniciarCobro, CUI, { solicitudId: SOL });
  await call(P.pagarCobro, REP, { cobroId: SOL });
  assert.equal(saldo(REP), 20000);
  assert.equal(saldo(CUI), 30000);
  assert.equal(saldo(REP) + saldo(CUI), 50000, "la suma de saldos se conserva");
  assert.equal(store.get(`cobros/${SOL}`).estado, "pagado");
  assert.equal(store.has(`solicitudes/${SOL}`), false, "el servicio queda finalizado");
  assert.ok(movimientos(REP).some((m) => m.tipoMovimiento === "pago" && m.monto === -30000));
  assert.ok(movimientos(CUI).some((m) => m.tipoMovimiento === "pago" && m.monto === 30000));
  const hist = [...store.entries()].find(([k]) => k.startsWith("historial_servicios/"))[1];
  assert.equal(hist.montoPagado, 30000);
  assert.ok(notifs("hashCui").includes("pago_realizado"));
  assert.ok(notifs("hashRep").includes("pago_realizado"));
});

test("C20-56 / C20-58: saldo insuficiente rechaza el pago y avisa a ambos", async () => {
  store.set(`billetera/${REP}`, { uid: REP, saldo: 10000, movimientos: [] });
  await call(P.iniciarCobro, CUI, { solicitudId: SOL });
  await assert.rejects(call(P.pagarCobro, REP, { cobroId: SOL }), /Saldo insuficiente/);
  assert.equal(saldo(REP), 10000);
  assert.equal(saldo(CUI), 0);
  assert.ok(notifs("hashRep").includes("pago_saldo_insuficiente"));
  assert.ok(notifs("hashCui").includes("pago_pendiente"));
});

test("C20-57: pagar un servicio ya pagado se rechaza", async () => {
  await call(P.iniciarCobro, CUI, { solicitudId: SOL });
  await call(P.pagarCobro, REP, { cobroId: SOL });
  await assert.rejects(call(P.pagarCobro, REP, { cobroId: SOL }), /ya fue pagado/);
  assert.equal(saldo(REP), 20000);
});

test("Concurrencia: dos pagos simultáneos descuentan una sola vez (CP-20)", async () => {
  await call(P.iniciarCobro, CUI, { solicitudId: SOL });
  const res = await Promise.allSettled([call(P.pagarCobro, REP, { cobroId: SOL }), call(P.pagarCobro, REP, { cobroId: SOL })]);
  assert.equal(res.filter((r) => r.status === "fulfilled").length, 1);
  assert.equal(saldo(REP), 20000);
  assert.equal(saldo(CUI), 30000);
});

test("Seguridad: un tercero no puede pagar ni responder un cobro ajeno", async () => {
  await call(P.iniciarCobro, CUI, { solicitudId: SOL, monto: 40000 });
  await assert.rejects(call(P.pagarCobro, "intruso", { cobroId: SOL }), (e) => e.code === "permission-denied");
  await assert.rejects(call(P.responderCambiosCobro, "intruso", { cobroId: SOL, aceptar: true }), (e) => e.code === "permission-denied");
  await assert.rejects(call(P.iniciarCobro, null, { solicitudId: SOL }), (e) => e.code === "unauthenticated");
});

test("Turno: inicia el cobro del turno con tarifa y notifica al representante", async () => {
  store.set(`solicitudes/${SOL}`, { id: SOL, estado: "cerrada", representanteUid: REP, cuidadorUid: CUI, cuidadorNombre: "Bruno", representanteNombre: "Ana", nombrePaciente: "Rosa", pacienteFichaId: "fp1", tarifaHora: 9000, horarioStr: "De 09:00 a 18:00", estadoAcuerdo: "acordado" });
  store.set(`billetera/${REP}`, { uid: REP, saldo: 100000, movimientos: [] });
  const r = await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL });
  assert.equal(r.estado, "pendiente_confirmacion_rep");
  assert.equal(r.saldoSuficiente, true);
  const turno = store.get(`turnos/${r.turnoId}`);
  assert.equal(turno.montoCalculado, 81000);
  assert.equal(turno.horasTrabajadas, 9);
  assert.equal(store.get(`cobros/${r.turnoId}`).monto, 81000);
  assert.equal(store.get(`solicitudes/${SOL}`).cobroEstado, "pendiente_confirmacion_rep");
  assert.ok(notifs("hashRep").includes("cobro_recibido"));
  assert.equal(store.has(`solicitudes/${SOL}`), true, "el contrato sigue vivo");
});

test("Turno: el mismo cuidador puede reintentar finalizar el turno hoy (idempotente)", async () => {
  store.set(`solicitudes/${SOL}`, { id: SOL, estado: "cerrada", representanteUid: REP, cuidadorUid: CUI, tarifaHora: 9000, horarioStr: "De 09:00 a 18:00", estadoAcuerdo: "acordado" });
  const primero = await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL });
  const segundo = await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL });
  assert.equal(segundo.turnoId, primero.turnoId, "se reutiliza el mismo turno del día");
  assert.equal(segundo.estado, "pendiente_confirmacion_rep");
});

test("Turno: rechaza si el contrato no pertenece al cuidador (incluye turno activo de otro)", async () => {
  store.set(`solicitudes/${SOL}`, { id: SOL, estado: "cerrada", representanteUid: REP, cuidadorUid: CUI, tarifaHora: 9000, horarioStr: "De 09:00 a 18:00", estadoAcuerdo: "acordado" });
  await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL });
  await assert.rejects(call(P.iniciarCobroTurno, "otro_cuidador", { solicitudId: SOL }), (e) => e.code === "failed-precondition");
});

test("Turno: rechaza con acuerdo pendiente o sin tarifa definida", async () => {
  store.set(`solicitudes/${SOL}`, { id: SOL, estado: "cerrada", representanteUid: REP, cuidadorUid: CUI, tarifaHora: 9000, horarioStr: "De 09:00 a 18:00", estadoAcuerdo: "en_negociacion" });
  await assert.rejects(call(P.iniciarCobroTurno, CUI, { solicitudId: SOL }), (e) => e.code === "failed-precondition");
  store.set(`solicitudes/${SOL}`, { id: SOL, estado: "cerrada", representanteUid: REP, cuidadorUid: CUI, tarifaHora: 0, horarioStr: "De 09:00 a 18:00", estadoAcuerdo: "acordado" });
  await assert.rejects(call(P.iniciarCobroTurno, CUI, { solicitudId: SOL }), (e) => e.code === "failed-precondition");
});

test("Turno: rechaza si el contrato no está activo o pertenece a otro cuidador", async () => {
  store.set(`solicitudes/${SOL}`, { id: SOL, estado: "abierta", representanteUid: REP, cuidadorUid: CUI, tarifaHora: 9000, horarioStr: "De 09:00 a 18:00", estadoAcuerdo: "acordado" });
  await assert.rejects(call(P.iniciarCobroTurno, CUI, { solicitudId: SOL }), (e) => e.code === "failed-precondition");
  store.set(`solicitudes/${SOL}`, { id: SOL, estado: "cerrada", representanteUid: REP, cuidadorUid: CUI, tarifaHora: 9000, horarioStr: "De 09:00 a 18:00", estadoAcuerdo: "acordado" });
  await assert.rejects(call(P.iniciarCobroTurno, "otro_cuidador", { solicitudId: SOL }), (e) => e.code === "failed-precondition");
});

test("Recarga: cancelar marca la recarga pendiente como rechazada", async () => {
  store.set(`billetera/${REP}`, { uid: REP, saldo: 50000, movimientos: [{ id: "r1", tipoMovimiento: "recarga", monto: 5000, estado: "pendiente" }] });
  const r = await call(P.cancelarRecarga, REP, { recargaId: "r1" });
  assert.equal(r.ok, true);
  const mov = store.get(`billetera/${REP}`).movimientos[0];
  assert.equal(mov.estado, "rechazada");
});

test("Mercado Pago: desvincula elimina el destino y limpia la conexión", async () => {
  store.set(`billetera/${REP}`, { uid: REP, saldo: 1000, mp_conexion: { access_token: "tok" }, movimientos: [] });
  store.set(`cuentas_bancarias/mp1`, { id: "mp1", uid: REP, tipoDestino: "mercado_pago", mpIdentificador: "x" });
  const r = await call(P.desvincularMp, REP, {});
  assert.equal(r.ok, true);
  assert.equal(store.has(`cuentas_bancarias/mp1`), false, "se elimina el destino MP");
  const billetera = store.get(`billetera/${REP}`);
  assert.equal(billetera.mp_conexion, undefined, "se limpia la conexión MP");
});

test("Registrar destino MP acepta identificadores alfanuméricos (TESTUSER...)", async () => {
  const r = await call(P.registrarCuentaDestino, REP, {
    tipoDestino: "mercado_pago",
    mpIdentificador: "TESTUSER7127016745970402067"
  });
  assert.equal(r.tipoDestino, "mercado_pago");
  const cuenta = store.get(`cuentas_bancarias/${r.id}`);
  assert.equal(cuenta.mpIdentificador, "TESTUSER7127016745970402067");
});

function fakeRes() {
  const r = { code: 0, body: "", headers: {} };
  r.status = (c) => { r.code = c; return r; };
  r.send = (b) => { r.body = b; return r; };
  r.set = (k, v) => { r.headers[k] = v; return r; };
  return r;
}
function webhookReq(paymentId, secret) {
  const ts = "1729600000";
  const reqId = "req-123";
  const headers = { "x-signature": firmar(secret, paymentId, reqId, ts), "x-request-id": reqId };
  return { method: "POST", query: { "data.id": paymentId, "type": "payment" }, body: { type: "payment", data: { id: paymentId } }, get: (h) => headers[h.toLowerCase()] };
}

test("Recarga: crea preferencia en Mercado Pago y devuelve la URL de sandbox", async () => {
  let enviado;
  global.fetch = async (url, opts) => { enviado = { url, body: JSON.parse(opts.body) }; return { ok: true, json: async () => ({ id: "pref1", init_point: "https://mp/init", sandbox_init_point: "https://mp/sandbox" }) }; };
  const r = await call(P.crearRecarga, REP, { monto: 20000 });
  assert.equal(r.url, "https://mp/sandbox");
  assert.equal(enviado.body.items[0].currency_id, "CLP");
  assert.equal(enviado.body.items[0].unit_price, 20000);
  assert.ok(enviado.body.external_reference.startsWith(`${REP}#`), "external_reference lleva uid#recargaId");
  assert.ok(enviado.body.payment_methods, "se envían payment_methods (débito/crédito)");
  assert.equal(enviado.body.payment_methods.installments, 12);
  assert.match(enviado.body.notification_url, /southamerica-west1-cuidale-app\.cloudfunctions\.net\/webhookMercadoPago$/);
  const mov = movimientos(REP).find((m) => m.id === r.recargaId);
  assert.ok(mov, "se crea el movimiento pendiente");
  assert.equal(mov.estado, "pendiente");
  assert.equal(mov.tipoMovimiento, "recarga");
  await assert.rejects(call(P.crearRecarga, REP, { monto: 500 }), (e) => e.code === "invalid-argument");
});

test("Recarga: rechaza a un cuidador (solo representantes cargan saldo)", async () => {
  global.fetch = async () => ({ ok: true, json: async () => ({ id: "prefX", init_point: "https://mp/init", sandbox_init_point: "https://mp/sandbox" }) });
  await assert.rejects(call(P.crearRecarga, CUI, { monto: 20000 }), (e) => e.code === "permission-denied");
});

test("Recarga: con un token de prueba APP_USR- también abre el sandbox", async () => {
  const anterior = process.env.MP_ACCESS_TOKEN;
  process.env.MP_ACCESS_TOKEN = "APP_USR-token-de-prueba";
  global.fetch = async () => ({ ok: true, json: async () => ({ id: "pref2", init_point: "https://mp/init", sandbox_init_point: "https://mp/sandbox" }) });
  const r = await call(P.crearRecarga, REP, { monto: 20000 });
  process.env.MP_ACCESS_TOKEN = anterior;
  assert.equal(r.url, "https://mp/sandbox");
});

test("Webhook: acredita el pago aprobado una sola vez aunque llegue repetido", async () => {
  store.set(`billetera/${REP}`, {
    uid: REP, saldo: 50000,
    movimientos: [{ id: "rc1", tipoMovimiento: "recarga", monto: 20000, estado: "pendiente", timestamp: 1 }]
  });
  global.fetch = async () => ({ ok: true, json: async () => ({ status: "approved", transaction_amount: 20000, currency_id: "CLP", external_reference: `${REP}#rc1` }) });
  const r1 = fakeRes(); await P.webhookMercadoPago(webhookReq("999", "secreto-webhook"), r1);
  const r2 = fakeRes(); await P.webhookMercadoPago(webhookReq("999", "secreto-webhook"), r2);
  assert.equal(r1.code, 200); assert.equal(r2.code, 200);
  assert.equal(saldo(REP), 70000);
  const mov = movimientos(REP).find((m) => m.id === "rc1");
  assert.equal(mov.estado, "aprobada");
  assert.equal(mov.saldoResultante, 70000);
});

test("Webhook: rechaza firmas inválidas y no acredita montos alterados", async () => {
  store.set(`billetera/${REP}`, {
    uid: REP, saldo: 50000,
    movimientos: [{ id: "rc2", tipoMovimiento: "recarga", monto: 20000, estado: "pendiente", timestamp: 1 }]
  });
  const bad = fakeRes(); await P.webhookMercadoPago(webhookReq("1000", "otra-clave"), bad);
  assert.equal(bad.code, 401);
  global.fetch = async () => ({ ok: true, json: async () => ({ status: "approved", transaction_amount: 1, currency_id: "CLP", external_reference: `${REP}#rc2` }) });
  const r = fakeRes(); await P.webhookMercadoPago(webhookReq("1000", "secreto-webhook"), r);
  assert.equal(movimientos(REP).find((m) => m.id === "rc2").estado, "revision");
  assert.equal(saldo(REP), 50000);
});

test("Webhook: una recarga rechazada repetida genera un solo aviso", async () => {
  store.set(`billetera/${REP}`, {
    uid: REP, saldo: 50000,
    movimientos: [{ id: "rcRechazada", tipoMovimiento: "recarga", monto: 10000, estado: "pendiente" }]
  });
  global.fetch = async () => ({ ok: true, json: async () => ({
    status: "rejected", external_reference: `${REP}#rcRechazada`
  }) });
  await P.webhookMercadoPago(webhookReq("1234", "secreto-webhook"), fakeRes());
  await P.webhookMercadoPago(webhookReq("1234", "secreto-webhook"), fakeRes());
  assert.equal(saldo(REP), 50000);
  assert.equal(notifs("hashRep").filter((tipo) => tipo === "recarga_rechazada").length, 1);
});

test("Webhook: acredita y migra una recarga legacy (external_reference sin uid)", async () => {
  store.set("recargas/rcLegacy", { id: "rcLegacy", uid: REP, monto: 15000, estado: "pendiente" });
  global.fetch = async () => ({ ok: true, json: async () => ({ status: "approved", transaction_amount: 15000, currency_id: "CLP", external_reference: "rcLegacy" }) });
  const r = fakeRes(); await P.webhookMercadoPago(webhookReq("1234", "secreto-webhook"), r);
  assert.equal(r.code, 200);
  assert.equal(saldo(REP), 65000, "se acredita el monto legacy");
  assert.ok(movimientos(REP).some((m) => m.id === "rcLegacy" && m.estado === "aprobada"));
  assert.equal(store.get("recargas/rcLegacy").estado, "aprobada");
});

async function cerrarTurnoRegistrado({ atraso = 0, incluirFaltas = false, minutosPrevistos = 1200 } = {}) {
  store.set(`solicitudes/${SOL}`, {
    ...store.get(`solicitudes/${SOL}`), horarioStr: "de 00:00 a 20:00", tarifaHora: 6000
  });
  const hoy = new Intl.DateTimeFormat("en-CA", {
    timeZone: "America/Santiago", year: "numeric", month: "2-digit", day: "2-digit"
  }).format(new Date());
  const programar = {
    solicitudId: SOL, accion: "proponer_horario", fecha: hoy, alcance: "semana", frecuencia: "turno",
    turnos: [{ dia: hoy, entrada: "00:00", salida: "20:00" }]
  };
  await assert.rejects(call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "iniciar" }), /turno aceptado/);
  await assert.rejects(call(P.iniciarCobroTurno, CUI, programar), { code: "permission-denied" });
  await call(P.iniciarCobroTurno, REP, programar);
  await assert.rejects(call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "iniciar" }), /turno aceptado/);
  const propuestaId = store.get(`horarios_contrato/${SOL}`).propuesta.id;
  await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "responder_horario", propuestaId, acepta: true });
  await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "iniciar" });
  await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "iniciar" });
  assert.equal(notifs("hashRep").filter((tipo) => tipo === "turno_iniciado").length, 1);
  const ruta = `turnos_en_curso/${SOL}`;
  const turno = store.get(ruta);
  const inicioMs = Date.now() - 60 * 60000;
  store.set(ruta, { ...turno, inicioMs, inicioFacturableMs: inicioMs, atrasoMinutos: atraso, minutosPrevistos });
  const tareas = `solicitudes/${SOL}/tareas_servicio/`;
  const registros = `solicitudes/${SOL}/registros_tareas/`;
  store.set(tareas + "opcional", { titulo: "Paseo", exigirFoto: false });
  store.set(registros + "a", { tareaId: "opcional", fecha: turno.fecha, completada: true, completadaPor: CUI });
  if (incluirFaltas) {
    store.set(tareas + "obligatoria", { titulo: "Higiene", exigirFoto: true });
    store.set(registros + "b", { tareaId: "obligatoria", fecha: turno.fecha, completada: true, completadaPor: CUI });
  }
  const cerrar = { solicitudId: SOL, accion: "cerrar", horas: 15 };
  const cobro = await call(P.iniciarCobroTurno, CUI, cerrar);
  assert.equal((await call(P.iniciarCobroTurno, CUI, cerrar)).cobroId, cobro.cobroId);
  assert.equal(notifs("hashRep").filter((tipo) => tipo === "turno_finalizado").length, 1);
  return cobro.cobroId;
}

test("Turno registrado: cobra minutos reales y conserva el contrato al pagar", async () => {
  const cobroId = await cerrarTurnoRegistrado();
  const cobro = store.get(`cobros/${cobroId}`);
  assert.equal(cobro.monto, 6000);
  assert.deepEqual(cobro.revisionTurno.faltas, []);
  await assert.rejects(call(P.pagarCobro, REP, { cobroId, accion: "proponer", rebaja: 0, motivo: "Sin falta" }));
  const saldoRep = saldo(REP);
  const saldoCui = saldo(CUI);
  await call(P.pagarCobro, REP, { cobroId, montoEsperado: 6000 });
  assert.equal(saldo(REP), saldoRep - 6000);
  assert.equal(saldo(CUI), saldoCui + 6000);
  assert.ok(notifs("hashRep").includes("pago_enviado"));
  assert.ok(notifs("hashCui").includes("pago_recibido"));
  assert.equal(store.get(`turnos/${cobroId}`).estado, "pagado");
  assert.ok(store.has(`solicitudes/${SOL}`));
});

test("Turno registrado: limita la rebaja por atraso a minutos que no redujeron el monto base", async () => {
  const cobroId = await cerrarTurnoRegistrado({ atraso: 10, minutosPrevistos: 60 });
  const revision = store.get(`cobros/${cobroId}`).revisionTurno;
  assert.equal(revision.montoBase, 6000);
  assert.equal(revision.rebajaAtraso, 1000);
  assert.equal(revision.rebajaMaxima, 1000);
});

test("Turno registrado: solo permite la rebaja proporcional tras aceptación del cuidador", async () => {
  const cobroId = await cerrarTurnoRegistrado({ atraso: 10, incluirFaltas: true });
  const revision = store.get(`cobros/${cobroId}`).revisionTurno;
  assert.deepEqual(revision.faltas, ["Inicio con 10 min de atraso", "Higiene: falta la foto requerida"]);
  assert.equal(revision.rebajaMaxima, 3000);
  const proponer = { cobroId, accion: "proponer", rebaja: 3000, motivo: "Falta la foto de higiene" };
  await assert.rejects(call(P.pagarCobro, REP, { ...proponer, rebaja: 3001 }));
  await call(P.pagarCobro, REP, proponer);
  assert.ok(notifs("hashCui").includes("disputa_abierta"));
  const propuesta = store.get(`cobros/${cobroId}`).disputa;
  await assert.rejects(call(P.pagarCobro, REP, { cobroId, montoEsperado: 6000 }));
  await assert.rejects(call(P.pagarCobro, CUI, { cobroId, accion: "responder", acepta: true, disputaId: "otra" }));
  await call(P.pagarCobro, CUI, { cobroId, accion: "responder", acepta: false, disputaId: propuesta.id });
  assert.ok(notifs("hashRep").includes("disputa_rechazada"));
  assert.equal(store.get(`cobros/${cobroId}`).monto, 6000);
  await call(P.pagarCobro, REP, { cobroId, accion: "retirar", disputaId: propuesta.id });
  await call(P.pagarCobro, REP, proponer);
  const vigente = store.get(`cobros/${cobroId}`).disputa.id;
  await call(P.pagarCobro, CUI, { cobroId, accion: "responder", acepta: true, disputaId: vigente });
  await assert.rejects(call(P.pagarCobro, REP, { cobroId, montoEsperado: 6000 }));
  await call(P.pagarCobro, REP, { cobroId, montoEsperado: 3000 });
  assert.equal(saldo(CUI), 3000);
});

test("Horario: exige descanso semanal incluso cuando el período cruza de mes", async () => {
  store.set(`solicitudes/${SOL}`, { ...store.get(`solicitudes/${SOL}`), tarifaHora: 6000 });
  const referencia = new Date();
  referencia.setUTCDate(1);
  do {
    referencia.setUTCMonth(referencia.getUTCMonth() + 1);
  } while ([0, 1].includes(referencia.getUTCDay()));
  const dia = (delta) => new Date(referencia.getTime() + delta * 86400000).toISOString().slice(0, 10);
  const previos = (referencia.getUTCDay() + 6) % 7;
  const turno = (fecha) => ({ dia: fecha, entrada: "08:00", salida: "16:00", frecuencia: "turno" });
  const existentes = Array.from({ length: previos }, (_, i) => turno(dia(i - previos)));
  store.set(`horarios_contrato/${SOL}`, {
    turnos: Object.fromEntries(existentes.map((t) => [t.dia, t]))
  });
  const datos = { solicitudId: SOL, accion: "proponer_horario", fecha: dia(0), alcance: "mes", frecuencia: "turno" };
  const nuevos = Array.from({ length: 7 - previos }, (_, i) => turno(dia(i)));
  await assert.rejects(call(P.iniciarCobroTurno, REP, { ...datos, turnos: nuevos }), /día libre/);
  const resultado = await call(P.iniciarCobroTurno, REP, { ...datos, turnos: nuevos.slice(0, -1) });
  assert.equal(resultado.estado, "pendiente");
  const propuestaId = store.get(`horarios_contrato/${SOL}`).propuesta.id;
  await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "responder_horario", propuestaId, acepta: true });
  assert.equal(Object.keys(store.get(`horarios_contrato/${SOL}`).turnos).length, 6);
});

test("Pago semanal: cotiza y liquida una sola vez el grupo completo", async () => {
  const frecuencia = { grupoPago: "semana-prueba", periodoDesde: "2020-02-03", periodoHasta: "2020-02-10" };
  const base = { solicitudId: SOL, representanteUid: REP, cuidadorUid: CUI, revisionTurno: {}, ...frecuencia };
  for (const [id, monto, estado] of [["a", 3000, "pendiente_confirmacion_rep"], ["b", 4000, "en_disputa"]]) {
    store.set(`cobros/${id}`, { ...base, id, turnoId: id, monto, estado });
    store.set(`turnos/${id}`, { id, estado });
  }
  await assert.rejects(call(P.pagarCobro, REP, { cobroId: "a", accion: "cotizar_periodo" }), /disputas/);
  store.set("cobros/b", { ...store.get("cobros/b"), estado: "acordado" });
  assert.deepEqual(await call(P.pagarCobro, REP, { cobroId: "a", accion: "cotizar_periodo" }), { monto: 7000, turnos: 2 });
  await assert.rejects(call(P.pagarCobro, REP, { cobroId: "a", montoEsperado: 3000 }), /monto actualizado/);
  const resultados = await Promise.allSettled(["a", "b"].map((cobroId) =>
    call(P.pagarCobro, REP, { cobroId, montoEsperado: 7000 })));
  assert.equal(resultados.filter(({ status }) => status === "fulfilled").length, 1);
  assert.equal(saldo(CUI), 7000);
  assert.equal(store.get("turnos/a").estado, "pagado");
  assert.equal(store.get("turnos/b").estado, "pagado");
});

test("Retiro: valida el mínimo y rechaza saldo insuficiente", async () => {
  await assert.rejects(call(P.retirarSaldo, REP, { monto: 500 }), (e) => e.code === "invalid-argument");
  store.set(`billetera/${REP}`, { uid: REP, saldo: 10000, movimientos: [] });
  await assert.rejects(call(P.retirarSaldo, REP, { monto: 20000 }), (e) => e.code === "failed-precondition");
});

function seedCuentaMp(uid, id) {
  store.set("cuentas_bancarias/" + id, { uid, tipoDestino: "mercado_pago", mpUserId: "123" });
  store.set("mp_conexiones/" + uid, { user_id: "123", access_token: "oauth-token" });
}

function mockPayout(respond) {
  global.fetch = async (url, options) => url.endsWith("/users/me")
    ? { ok: true, json: async () => ({ id: 123, email: "usuario@example.com" }) }
    : respond(url, options);
}

test("Retiro: el representante retira sin comisión", async () => {
  seedCuentaMp(REP, "c1");
  store.set(`billetera/${REP}`, { uid: REP, saldo: 10000, movimientos: [] });
  mockPayout(async () => ({ ok: true, status: 202, json: async () => ({ id: "payout1" }) }));
  const r = await call(P.retirarSaldo, REP, { monto: 3000, cuentaId: "c1" });
  assert.equal(r.estado, "procesando");
  assert.equal(r.comision, 0);
  assert.equal(saldo(REP), 7000);
  const m = movimientos(REP).find((x) => x.id === r.movimientoId);
  assert.equal(m.tipoMovimiento, "retiro");
  assert.equal(m.monto, -3000);
  assert.equal(m.estado, "procesando");
});

test("Retiro: el cuidador paga comisión de 2%", async () => {
  seedCuentaMp(CUI, "c2");
  store.set(`billetera/${CUI}`, { uid: CUI, saldo: 10000, movimientos: [] });
  mockPayout(async () => ({ ok: true, status: 202, json: async () => ({ id: "payout2" }) }));
  const r = await call(P.retirarSaldo, CUI, { monto: 3000, cuentaId: "c2" });
  assert.equal(r.estado, "procesando");
  assert.equal(r.comision, 60);
  assert.equal(saldo(CUI), 6940);
  const m = movimientos(CUI).find((x) => x.id === r.movimientoId);
  assert.equal(m.monto, -3060);
  assert.equal(m.estado, "procesando");
});

test("Retiro: si Mercado Pago rechaza el payout, se revierte el saldo al instante", async () => {
  seedCuentaMp(REP, "c3");
  store.set(`billetera/${REP}`, { uid: REP, saldo: 10000, movimientos: [] });
  mockPayout(async () => ({ ok: false, status: 400, json: async () => ({ message: "account_not_verified" }) }));
  await assert.rejects(call(P.retirarSaldo, REP, { monto: 3000, cuentaId: "c3" }), { code: "failed-precondition" });
  assert.equal(saldo(REP), 10000, "el saldo se revierte por completo");
  const m = movimientos(REP)[0];
  assert.equal(m.estado, "rechazada");
  assert.ok(m.detalle.includes("verificada"), "detalle amigable para cuenta no verificada");
});

test("Cancelar contrato: el representante cancela, queda en historial y se notifica al cuidador", async () => {
  store.set("postulaciones/p1", { solicitudId: SOL, cuidadorUid: CUI });
  store.set(`horarios_contrato/${SOL}`, { turnos: [] });
  store.set("cobros/c_pagado", { solicitudId: SOL, estado: "pagado", monto: 12000 });
  const r = await call(P.iniciarCobroTurno, REP, { solicitudId: SOL, accion: "cancelar_contrato", motivo: "Cambio de ciudad" });
  assert.equal(r.estado, "cancelado");
  assert.equal(store.has(`solicitudes/${SOL}`), false, "la solicitud deja de estar activa");
  assert.equal(store.has("postulaciones/p1"), false);
  assert.equal(store.get(`horarios_contrato/${SOL}`).estado, "cancelado");
  const hist = [...store.entries()].find(([k]) => k.startsWith("historial_servicios/"))[1];
  assert.equal(hist.estadoFinal, "cancelado");
  assert.equal(hist.canceladoPor, "representante");
  assert.equal(hist.motivoCancelacion, "Cambio de ciudad");
  assert.equal(hist.montoPagado, 12000);
  assert.ok(notifs("hashCui").includes("servicio_finalizado"));
});

test("Cancelar contrato: el cuidador también puede cancelar y se notifica al representante", async () => {
  await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "cancelar_contrato", motivo: "Motivos personales" });
  const hist = [...store.entries()].find(([k]) => k.startsWith("historial_servicios/"))[1];
  assert.equal(hist.canceladoPor, "cuidador");
  assert.ok(notifs("hashRep").includes("servicio_finalizado"));
});

test("Cancelar contrato: exige motivo y rechaza a terceros", async () => {
  await assert.rejects(call(P.iniciarCobroTurno, REP, { solicitudId: SOL, accion: "cancelar_contrato", motivo: "" }), (e) => e.code === "invalid-argument");
  await assert.rejects(call(P.iniciarCobroTurno, "otro", { solicitudId: SOL, accion: "cancelar_contrato", motivo: "No me sirve" }), (e) => e.code === "failed-precondition");
  assert.equal(store.has(`solicitudes/${SOL}`), true);
});

test("Cancelar contrato: bloquea con turno en curso o cobros sin resolver", async () => {
  store.set(`turnos_en_curso/${SOL}`, { cuidadorUid: CUI, cerradoMs: null });
  await assert.rejects(call(P.iniciarCobroTurno, REP, { solicitudId: SOL, accion: "cancelar_contrato", motivo: "Cambio de planes" }), /turno en curso/);
  store.delete(`turnos_en_curso/${SOL}`);
  store.set("cobros/c1", { solicitudId: SOL, estado: "pendiente_confirmacion_rep", monto: 9000 });
  await assert.rejects(call(P.iniciarCobroTurno, REP, { solicitudId: SOL, accion: "cancelar_contrato", motivo: "Cambio de planes" }), /cobros de turnos sin resolver/);
  assert.equal(store.has(`solicitudes/${SOL}`), true);
});
