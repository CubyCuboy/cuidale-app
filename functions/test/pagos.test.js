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
const movimientos = (uid) => [...store.entries()].filter(([k]) => k.startsWith(`billetera/${uid}/movimientos/`)).map(([, d]) => d);
const notifs = (docId) => [...store.keys()].filter((k) => k.startsWith(`usuarios/${docId}/notificaciones/`)).map((k) => store.get(k).tipo);

beforeEach(() => {
  store.clear();
  store.set(`usuarios/${REP}`, { uid: REP, rol: "representante", nombre: "Ana" });
  store.set(`usuarios/${CUI}`, { uid: CUI, rol: "cuidador", nombre: "Bruno" });
  store.set(`solicitudes/${SOL}`, { id: SOL, estado: "cerrada", representanteUid: REP, cuidadorUid: CUI, cuidadorNombre: "Bruno", representanteNombre: "Ana", nombrePaciente: "Rosa", pacienteFichaId: "fp1", montoAcordado: 30000, horasAcordadas: 6 });
  store.set(`fichas/${CUI}`, { especializacion: "Adulto mayor" });
  store.set("fichas/fp1", { edad: "85" });
  store.set(`billetera/${REP}`, { uid: REP, saldo: 50000 });
});

test("Término: requiere contraparte y conserva cobros, historial y un turno abierto", async () => {
  const gestionar = (uid, accion, extra = {}) =>
    call(P.iniciarCobroTurno, uid, { solicitudId: SOL, accion, ...extra });
  const hoy = new Intl.DateTimeFormat("en-CA", {
    timeZone: "America/Santiago", year: "numeric", month: "2-digit", day: "2-digit"
  }).format(new Date());
  const jornada = `turnos_en_curso/${SOL}`;
  const contrato = `solicitudes/${SOL}`;
  const propuesta = await gestionar(CUI, "proponer_termino", { fecha: hoy, motivo: "Fin del servicio acordado" });
  await assert.rejects(gestionar(CUI, "aceptar_termino", { propuestaId: propuesta.termino.id }), { code: "failed-precondition" });
  await assert.rejects(gestionar("tercero", "consultar_termino"), { code: "permission-denied" });
  await gestionar(REP, "aceptar_termino", { propuestaId: propuesta.termino.id });
  assert.equal(store.get(contrato).estado, "cerrada");

  const vencido = new Date(Date.now() - 3 * 86400000);
  store.set(contrato, { ...store.get(contrato), fechaFin: vencido });
  store.set(jornada, { fecha: "2000-01-01", cerradoMs: null });
  store.set("cobros/deuda", { solicitudId: SOL, estado: "pendiente", monto: 12000, fechaVencimiento: "2000-01-01" });
  store.set("cobros/revision", { solicitudId: SOL, estado: "en_disputa", monto: 3000 });
  await P.revisarTerminosContrato();
  assert.equal(store.get(contrato).estado, "cerrada");
  store.set(jornada, { ...store.get(jornada), cerradoMs: Date.now() });
  await P.revisarTerminosContrato();
  await P.revisarTerminosContrato();
  assert.equal(store.get(contrato).estado, "finalizada");
  assert.equal(store.get(`historial_servicios/${SOL}`).estadoFinal, "finalizada");
  const resumen = await gestionar(CUI, "consultar_termino");
  assert.equal(resumen.vencido, 12000);
  assert.equal(resumen.enRevision, 3000);
  assert.equal(resumen.termino.causal, "vencimiento");
});

test("C20-51: el cuidador inicia el cobro y queda pendiente para el representante", async () => {
  const r = await call(P.iniciarCobro, CUI, { solicitudId: SOL });
  assert.equal(r.estado, "pendiente");
  assert.equal(r.saldoSuficiente, true);
  assert.equal(store.get(`cobros/${SOL}`).monto, 30000);
  assert.ok(notifs(REP).includes("cobro_recibido"));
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
  assert.equal(store.get(`solicitudes/${SOL}`).estado, "cerrada");
  assert.equal([...store.keys()].some((k) => k.startsWith("historial_servicios/")), false);
  assert.ok(notifs(CUI).includes("pago_realizado"));
  assert.ok(notifs(REP).includes("pago_realizado"));
});

test("C20-56 / C20-58: saldo insuficiente rechaza el pago y avisa a ambos", async () => {
  store.set(`billetera/${REP}`, { uid: REP, saldo: 10000, movimientos: [] });
  await call(P.iniciarCobro, CUI, { solicitudId: SOL });
  await assert.rejects(call(P.pagarCobro, REP, { cobroId: SOL }), /Saldo insuficiente/);
  assert.equal(saldo(REP), 10000);
  assert.equal(saldo(CUI), 0);
  assert.ok(notifs(REP).includes("pago_saldo_insuficiente"));
  assert.ok(notifs(CUI).includes("pago_pendiente"));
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
  assert.ok(notifs(REP).includes("cobro_recibido"));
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
  store.set(`billetera/${REP}`, { uid: REP, saldo: 50000 });
  store.set(`billetera/${REP}/movimientos/r1`, { id: "r1", tipoMovimiento: "recarga", monto: 5000, estado: "pendiente" });
  const r = await call(P.cancelarRecarga, REP, { recargaId: "r1" });
  assert.equal(r.ok, true);
  const mov = movimientos(REP)[0];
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
  store.set(`billetera/${REP}`, { uid: REP, saldo: 50000 });
  store.set(`billetera/${REP}/movimientos/rc1`, { id: "rc1", tipoMovimiento: "recarga", monto: 20000, estado: "pendiente", timestamp: 1 });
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
  store.set(`billetera/${REP}`, { uid: REP, saldo: 50000 });
  store.set(`billetera/${REP}/movimientos/rc2`, { id: "rc2", tipoMovimiento: "recarga", monto: 20000, estado: "pendiente", timestamp: 1 });
  const bad = fakeRes(); await P.webhookMercadoPago(webhookReq("1000", "otra-clave"), bad);
  assert.equal(bad.code, 401);
  global.fetch = async () => ({ ok: true, json: async () => ({ status: "approved", transaction_amount: 1, currency_id: "CLP", external_reference: `${REP}#rc2` }) });
  const r = fakeRes(); await P.webhookMercadoPago(webhookReq("1000", "secreto-webhook"), r);
  assert.equal(movimientos(REP).find((m) => m.id === "rc2").estado, "revision");
  assert.equal(saldo(REP), 50000);
});

test("Webhook: una recarga rechazada repetida genera un solo aviso", async () => {
  store.set(`billetera/${REP}`, { uid: REP, saldo: 50000 });
  store.set(`billetera/${REP}/movimientos/rcRechazada`, { id: "rcRechazada", tipoMovimiento: "recarga", monto: 10000, estado: "pendiente" });
  global.fetch = async () => ({ ok: true, json: async () => ({
    status: "rejected", external_reference: `${REP}#rcRechazada`
  }) });
  await P.webhookMercadoPago(webhookReq("1234", "secreto-webhook"), fakeRes());
  await P.webhookMercadoPago(webhookReq("1234", "secreto-webhook"), fakeRes());
  assert.equal(saldo(REP), 50000);
  assert.equal(notifs(REP).filter((tipo) => tipo === "recarga_rechazada").length, 1);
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
    turnos: [{ dia: hoy, entrada: "00:01", salida: "00:00" }]
  };
  await assert.rejects(call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "iniciar" }), /turno aceptado/);
  await assert.rejects(call(P.iniciarCobroTurno, CUI, programar), { code: "permission-denied" });
  await call(P.iniciarCobroTurno, REP, programar);
  await assert.rejects(call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "iniciar" }), /turno aceptado/);
  const propuestaId = store.get(`horarios_contrato/${SOL}`).propuesta.id;
  await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "responder_horario", propuestaId, acepta: true });
  await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "iniciar" });
  await call(P.iniciarCobroTurno, CUI, { solicitudId: SOL, accion: "iniciar" });
  assert.equal(notifs(REP).filter((tipo) => tipo === "turno_iniciado").length, 1);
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
  await assert.rejects(call(P.iniciarCobroTurno, REP, cerrar), { code: "permission-denied" });
  await assert.rejects(call(P.iniciarCobroTurno, "tercero", cerrar), { code: "permission-denied" });
  const cobro = await call(P.iniciarCobroTurno, CUI, cerrar);
  assert.equal(store.get("informes_servicios/" + cobro.cobroId).representanteUid, REP);
  assert.equal((await call(P.iniciarCobroTurno, CUI, cerrar)).cobroId, cobro.cobroId);
  assert.equal(notifs(REP).filter((tipo) => tipo === "turno_finalizado").length, 1);
  return cobro.cobroId;
}

test("Turno registrado: solo permite iniciar el turno agendado para hoy en Chile", async () => {
  const horario = { representanteUid: REP, cuidadorUid: CUI };
  const turno = { entrada: "00:01", salida: "00:00", tarifaHora: 6000, frecuencia: "turno" };
  const ruta = "horarios_contrato/" + SOL;
  store.set(ruta, { ...horario, turnos: { [masDias(-1)]: turno, [masDias(1)]: turno } });
  assert.equal((await accion(CUI, "consultar")).estado, "sin_turno");
  await assert.rejects(accion(CUI, "iniciar"), /Hoy no tienes un turno/);
  assert.equal(store.has("turnos_en_curso/" + SOL), false);

  store.set(ruta, { ...horario, turnos: { [hoyCL()]: turno } });
  assert.equal((await accion(CUI, "consultar")).estado, "programado");
  await assert.rejects(accion(CUI, "iniciar", { fechaEsperada: masDias(-1) }), /Cambió la fecha/);
  assert.equal((await accion(CUI, "iniciar", { fechaEsperada: hoyCL() })).fecha, hoyCL());
});

test("Turno registrado: vence a la salida local y conserva un turno iniciado", async (t) => {
  t.mock.timers.enable({ apis: ["Date"], now: new Date("2026-12-16T19:14:00Z") });
  const ruta = "horarios_contrato/" + SOL;
  const fecha = hoyCL();
  store.set(ruta, { representanteUid: REP, cuidadorUid: CUI, turnos: {
    [fecha]: { entrada: "08:00", salida: "16:15", tarifaHora: 6000, frecuencia: "turno" }
  } });
  assert.equal((await accion(CUI, "consultar")).estado, "programado");
  t.mock.timers.tick(60_000);
  assert.equal((await accion(CUI, "consultar")).estado, "perdido");
  await assert.rejects(accion(CUI, "iniciar"), /Turno perdido/);
  t.mock.timers.tick(135 * 60_000); // 18:30 en Chile.
  assert.equal((await accion(CUI, "consultar")).estado, "perdido");
  await assert.rejects(accion(CUI, "iniciar"), /Turno perdido/);
  assert.equal(store.has("turnos_en_curso/" + SOL), false);
  store.set("turnos_en_curso/" + SOL, { cuidadorUid: CUI, representanteUid: REP, fecha });
  assert.equal((await accion(CUI, "consultar")).estado, "en_curso");
  assert.equal((await accion(CUI, "iniciar")).estado, "en_curso");
});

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
  assert.ok(notifs(REP).includes("pago_enviado"));
  assert.ok(notifs(CUI).includes("pago_recibido"));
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
  assert.ok(notifs(CUI).includes("disputa_abierta"));
  const propuesta = store.get(`cobros/${cobroId}`).disputa;
  await assert.rejects(call(P.pagarCobro, REP, { cobroId, montoEsperado: 6000 }));
  await assert.rejects(call(P.pagarCobro, CUI, { cobroId, accion: "responder", acepta: true, disputaId: "otra" }));
  await call(P.pagarCobro, CUI, { cobroId, accion: "responder", acepta: false, disputaId: propuesta.id });
  assert.ok(notifs(REP).includes("disputa_rechazada"));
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

test("Cambios: notifica, conserva contrapropuestas y bloquea un hilo cerrado", async () => {
  const proponer = (uid, parentId = null) => call(P.iniciarCobroTurno, uid, {
    solicitudId: SOL, accion: "proponer_cambio_horario",
    propuesta: {
      parentId, tipo: "DIA_PUNTUAL", fechaAfectada: "2099-06-15",
      motivo: "Necesito ajustar el turno", nuevoHorarioEntrada: "10:00", nuevoHorarioSalida: "18:00"
    }
  });
  const responder = (uid, modificacionId, extra = {}) => call(P.iniciarCobroTurno, uid, {
    solicitudId: SOL, accion: "responder_cambio_dia", modificacionId,
    acepta: false, motivoRespuesta: "No tengo disponibilidad", ...extra
  });
  const cambios = () => store.get(`solicitudes/${SOL}/cambios_horario/historial`).modificaciones;
  await proponer(REP);
  const inicial = cambios()[0];
  const aviso = [...store.entries()].find(([ruta]) => ruta.startsWith(`usuarios/${CUI}/notificaciones/`))[1];
  assert.equal(aviso.data.modificacionId, inicial.id);
  const mensajeChat = store.get(`messages/${[REP, CUI].sort().join("_")}/${inicial.id}`);
  assert.equal(mensajeChat.type, "propuesta_cambio_horario");
  assert.equal(mensajeChat.senderId, REP);
  assert.deepEqual(mensajeChat.metadata, { solicitudId: SOL, modificacionId: inicial.id });
  assert.equal(mensajeChat.text.includes(inicial.motivo), false);
  await assert.rejects(responder(REP, inicial.id), { code: "failed-precondition" });
  await assert.rejects(responder("tercero", inicial.id), { code: "permission-denied" });
  await proponer(CUI, inicial.id);
  const contra = cambios()[1];
  assert.equal(cambios()[0].estado, "REEMPLAZADO");
  assert.equal(contra.parentId, inicial.id);
  await responder(REP, contra.id);
  await proponer(REP, contra.id);
  const retoma = cambios()[2];
  await responder(CUI, retoma.id);
  await responder(REP, retoma.id, { cerrarHilo: true, motivoRespuesta: "Prefiero mantener el horario original" });
  assert.equal(cambios()[2].cerradoPorUid, REP);
  assert.ok(cambios()[2].cerradoAt >= cambios()[2].respondidoAt);
  assert.equal(cambios()[2].motivoRespuesta, "No tengo disponibilidad");
  await assert.rejects(proponer(CUI, retoma.id), { code: "failed-precondition" });
  const resumen = store.get(`solicitudes/${SOL}`).modificaciones[2];
  assert.equal(resumen.motivo, undefined);
  assert.equal(resumen.motivoRespuesta, undefined);
  assert.equal(resumen.motivoCierre, undefined);

  await proponer(CUI);
  const independiente = cambios()[3];
  assert.equal(independiente.parentId, null);
  await responder(REP, independiente.id, { acepta: true, motivoRespuesta: "" });
  assert.equal(cambios()[3].estado, "ACEPTADO");
  assert.ok(cambios()[3].respondidoAt >= independiente.createdAt);
  assert.equal(cambios()[3].fechaAfectada, independiente.fechaAfectada);
  assert.equal(store.has(`turnos_en_curso/${SOL}`), false);
  await assert.rejects(proponer(CUI, independiente.id), { code: "failed-precondition" });
});

// ---------------- Término inmediato, extensión y privacidad del chat ----------------
const hoyCL = () => new Intl.DateTimeFormat("en-CA", {
  timeZone: "America/Santiago", year: "numeric", month: "2-digit", day: "2-digit"
}).format(new Date());
const masDias = (n) => {
  const d = new Date(`${hoyCL()}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
};
const accion = (uid, nombre, extra = {}) => call(P.iniciarCobroTurno, uid, { solicitudId: SOL, accion: nombre, ...extra });
const CHAT = [REP, CUI].sort().join("_");

test("Término inmediato: cierra hoy, conserva cobros y elimina solo la multimedia del chat", async () => {
  store.set(`messages/${CHAT}/m1`, { id: "m1", senderId: REP, text: "Hola", type: "text" });
  store.set(`messages/${CHAT}/m2`, { id: "m2", senderId: CUI, text: "", imageUrl: "https://x/foto.jpg", type: "image" });
  store.set(`messages/${CHAT}/m3`, { id: "m3", senderId: CUI, text: "", type: "media_group", metadata: { mediaBatch: "[]", count: "2" } });
  store.set(`usuarios/${REP}/archived_messages/${CHAT}/history/a1`, { id: "a1", senderId: REP, fileUrl: "https://x/doc.pdf", fileName: "doc.pdf" });
  store.set(`usuarios/${CUI}/archived_messages/${CHAT}/history/a1`, { id: "a1", senderId: REP, fileUrl: "https://x/doc.pdf", fileName: "doc.pdf" });
  store.set(`usuarios/otro/archived_messages/${CHAT}/history/a1`, { id: "a1", senderId: REP, fileUrl: "https://x/doc.pdf", fileName: "doc.pdf" });
  store.set("cobros/deuda", { solicitudId: SOL, estado: "pendiente", monto: 9000 });

  const r = await accion(REP, "terminar_inmediato", { motivo: "Cambio de ciudad" });
  assert.equal(r.estado, "finalizada");
  assert.equal(store.get(`solicitudes/${SOL}`).estado, "finalizada");
  assert.equal(store.get("cobros/deuda").estado, "pendiente", "los cobros pendientes se conservan");
  const hist = store.get(`historial_servicios/${SOL}`);
  assert.equal(hist.causalTermino, "unilateral");
  assert.equal(hist.motivoTermino, "Cambio de ciudad");

  assert.equal(store.get(`messages/${CHAT}/m1`).text, "Hola", "el texto del chat se conserva");
  assert.equal(store.get(`messages/${CHAT}/m2`).imageUrl, undefined);
  assert.equal(store.get(`messages/${CHAT}/m2`).metadata.mediaEliminado, "true");
  assert.equal(store.get(`messages/${CHAT}/m3`).metadata.mediaBatch, undefined);
  assert.equal(store.get(`usuarios/${REP}/archived_messages/${CHAT}/history/a1`).fileUrl, null);
  assert.equal(store.get(`usuarios/${CUI}/archived_messages/${CHAT}/history/a1`).fileUrl, null);
  // Solo se limpian las copias de los dos participantes del chat.
  assert.equal(store.get(`usuarios/otro/archived_messages/${CHAT}/history/a1`).fileUrl, "https://x/doc.pdf");
  assert.ok(store.has(`__storage_borrado/chat_media|${CHAT}|`));
  const registro = [...store.entries()].find(([k, v]) => k.startsWith(`messages/${CHAT}/push`) && v.senderId === "system");
  assert.ok(registro, "queda el registro de término en el chat");
  assert.ok(notifs(CUI).includes("horario_contrato"));
});

test("Término inmediato: exige motivo, rechaza a terceros y espera el cierre del turno en curso", async () => {
  await assert.rejects(accion(REP, "terminar_inmediato", { motivo: "" }), { code: "invalid-argument" });
  await assert.rejects(accion("tercero", "terminar_inmediato", { motivo: "No corresponde" }), { code: "permission-denied" });
  store.set(`turnos_en_curso/${SOL}`, { fecha: hoyCL(), cerradoMs: null });
  await assert.rejects(accion(CUI, "terminar_inmediato", { motivo: "Motivos personales" }), /turno en curso/);
  assert.equal(store.get(`solicitudes/${SOL}`).estado, "cerrada");
});

test("Privacidad: si hay otro contrato activo entre ambos, la multimedia se conserva", async () => {
  store.set("solicitudes/sol2", { id: "sol2", estado: "cerrada", representanteUid: REP, cuidadorUid: CUI });
  store.set(`messages/${CHAT}/m2`, { id: "m2", senderId: CUI, imageUrl: "https://x/foto.jpg", type: "image" });
  await accion(CUI, "terminar_inmediato", { motivo: "Termina este paciente", causal: "bloqueo" });
  assert.equal(store.get(`historial_servicios/${SOL}`).causalTermino, "bloqueo");
  assert.equal(store.get(`messages/${CHAT}/m2`).imageUrl, "https://x/foto.jpg");
  assert.equal(store.has(`__storage_borrado/chat_media|${CHAT}|`), false);
});

test("Extensión: la otra parte debe aceptar antes de cambiar la fecha de término", async () => {
  store.set(`solicitudes/${SOL}`, { ...store.get(`solicitudes/${SOL}`), tipoDuracion: "PLAZO_FIJO", fechaFin: `${masDias(5)}T16:00:00.000Z` });
  await assert.rejects(accion(REP, "proponer_extension", { tipo: "fecha", fecha: masDias(3) }), { code: "invalid-argument" });
  const p = await accion(REP, "proponer_extension", { tipo: "fecha", fecha: masDias(40) });
  assert.equal(store.get(`solicitudes/${SOL}`).fechaFin, `${masDias(5)}T16:00:00.000Z`, "sin aceptación no cambia");
  await assert.rejects(accion(REP, "responder_extension", { propuestaId: p.extension.id, acepta: true }), { code: "failed-precondition" });
  await accion(CUI, "responder_extension", { propuestaId: p.extension.id, acepta: true });
  assert.equal(store.get(`solicitudes/${SOL}`).fechaFin, `${masDias(40)}T16:00:00.000Z`);
  assert.ok(notifs(REP).includes("horario_contrato"));

  const q = await accion(CUI, "proponer_extension", { tipo: "indefinido" });
  await accion(REP, "responder_extension", { propuestaId: q.extension.id, acepta: false });
  assert.equal(store.get(`solicitudes/${SOL}`).tipoDuracion, "PLAZO_FIJO");
});

test("Extensión: un contrato eventual suma días respetando el descanso semanal", async () => {
  let lunes = 7;
  while (new Date(`${masDias(lunes)}T00:00:00Z`).getUTCDay() !== 1) lunes++;
  const dias = [0, 1, 2, 3, 4, 5, 6].map((n) => masDias(lunes + n));
  store.set(`solicitudes/${SOL}`, { ...store.get(`solicitudes/${SOL}`), tipoDuracion: "TEMPORAL_CORTO", diasPlanificados: [] });
  await assert.rejects(accion(REP, "proponer_extension", { tipo: "dias", dias }), /Máximo 6 días/);
  const p = await accion(REP, "proponer_extension", { tipo: "dias", dias: dias.slice(0, 3) });
  await accion(CUI, "responder_extension", { propuestaId: p.extension.id, acepta: true });
  assert.deepEqual(store.get(`solicitudes/${SOL}`).diasPlanificados, dias.slice(0, 3));
});

test("La revisión automática de términos queda programada", () => {
  assert.equal(typeof P.revisarTerminosContrato, "function");
});

const notasDe = n => ({ trato: n, puntualidad: n, atencion: n, profesionalismo: n });
test("Solo el representante edita su reseña y cada autor aporta un promedio", async () => {
  await accion(REP, "terminar_inmediato", { motivo: "Fin del servicio" });
  const calificar = (uid, notas) => accion(uid, "calificar_servicio", { notas, comentario: "Muy puntual" });
  for (const notas of [notasDe(6), notasDe(0), notasDe(2.5), { trato: 4 }]) {
    await assert.rejects(calificar(REP, notas), { code: "invalid-argument" });
  }
  for (const uid of [CUI, "tercero"]) await assert.rejects(calificar(uid, notasDe(4)), { code: "permission-denied" });
  const ruta = "fichas/" + CUI;
  store.set(ruta + "/resenas/rep_otro", { autorUid: "otro", calificacion: 3 });
  store.set(ruta + "/resenas/antigua", { autorUid: REP, calificacion: 1 });
  const r = await calificar(REP, { ...notasDe(4), trato: 5 });
  assert.equal(r.calificacion, 4.25);
  assert.equal(store.get(ruta).rating_promedio, 3.63);
  assert.equal(store.has(ruta + "/resenas/antigua"), false);
  const segunda = "otroContrato";
  store.set("historial_servicios/" + segunda, { ...store.get("historial_servicios/" + SOL), solicitudId: segunda });
  store.set("solicitudes/" + segunda, store.get("solicitudes/" + SOL));
  await call(P.iniciarCobroTurno, REP, { solicitudId: segunda, accion: "calificar_servicio", notas: notasDe(5) });
  assert.equal(store.get(ruta).total_resenas, 2);
  assert.equal(store.get(ruta).rating_promedio, 4);
  assert.equal(store.get(ruta + "/resenas/rep_otro").calificacion, 3);
  assert.equal(store.get(ruta + "/resenas/rep_" + REP).notas.trato, 5);
  assert.ok(notifs(CUI).includes("nueva_calificacion"));
});

test("Reseña pendiente solo para el representante; el representante recupera la solicitud sin cuidador", async () => {
  store.set(`solicitudes/${SOL}`, {
    ...store.get(`solicitudes/${SOL}`), tipoDuracion: "PLAZO_FIJO", tarifaHora: 9000,
    fechaInicio: `${masDias(-20)}T16:00:00.000Z`, fechaFin: `${masDias(10)}T16:00:00.000Z`
  });
  await accion(REP, "terminar_inmediato", { motivo: "Fin anticipado" });
  const cerrada = store.get(`solicitudes/${SOL}`);
  assert.ok(cerrada.reabiertaComo);
  assert.equal(store.get(`solicitudes/${cerrada.reabiertaComo}`).fechaFin, cerrada.fechaFin);
  assert.equal(cerrada.resenaPendienteRepresentante, true);
  assert.equal(cerrada.resenaPendienteCuidador, false);

  const calificar = (uid, nota) => call(P.iniciarCobroTurno, uid, { solicitudId: SOL, accion: "calificar_servicio", notas: notasDe(nota) });
  await assert.rejects(calificar(CUI, 5), { code: "permission-denied" });
  const r = await calificar(REP, 4);
  const anterior = store.get(`solicitudes/${SOL}`);
  assert.equal(anterior.resenaPendienteRepresentante, false);
  assert.equal(anterior.reabiertaComo, r.reabiertaId);
  const nueva = store.get(`solicitudes/${r.reabiertaId}`);
  assert.equal(nueva.estado, "abierta");
  assert.equal(nueva.cuidadorUid, null);
  assert.equal(nueva.representanteUid, REP);
  assert.equal(nueva.tipoDuracion, "PLAZO_FIJO");
  assert.equal(nueva.reabiertaDe, SOL);
  assert.equal(r.reabiertaId, cerrada.reabiertaComo);
});

test("Reseña pendiente: un término por bloqueo no deja reseña pendiente ni reabre la solicitud", async () => {
  await accion(REP, "terminar_inmediato", { motivo: "Bloqueo de contacto", causal: "bloqueo" });
  const sol = store.get(`solicitudes/${SOL}`);
  assert.equal(sol.resenaPendienteRepresentante, false);
  assert.equal(sol.resenaPendienteCuidador, false);
  const r = await call(P.iniciarCobroTurno, REP, { solicitudId: SOL, accion: "calificar_servicio", notas: notasDe(2) });
  assert.equal(r.reabiertaId, null);
});

test("Al vencer el plazo hay historial y reseña sin republicar", async () => {
  store.set(`solicitudes/${SOL}`, { ...store.get(`solicitudes/${SOL}`), esIndefinido: false,
    tipoDuracion: "PLAZO_FIJO", fechaFin: masDias(-1) + "T16:00:00.000Z" });
  await accion(REP, "terminar_inmediato", { motivo: "Periodo cumplido" });
  assert.equal(store.get(`historial_servicios/${SOL}`).causalTermino, "vencimiento");
  const r = await accion(REP, "calificar_servicio", { notas: notasDe(5) });
  assert.equal(r.reabiertaId, null);
});

for (const tipo of ["INDEFINIDO", "TEMPORAL_CORTO", "SIN_DIAS"]) {
  test("Reapertura antes de calificar: " + tipo, async () => {
    const futuro = masDias(3);
    const dias = tipo === "SIN_DIAS" ? [masDias(-1)] : [masDias(-1), futuro];
    store.set(`solicitudes/${SOL}`, { ...store.get(`solicitudes/${SOL}`),
      tipoDuracion: tipo === "SIN_DIAS" ? "TEMPORAL_CORTO" : tipo,
      diasPlanificados: dias, esIndefinido: tipo === "INDEFINIDO", fechaFin: null, tarifaHora: 8500 });
    await accion(CUI, "terminar_inmediato", { motivo: "Cambio de horario" });
    const hist = store.get(`historial_servicios/${SOL}`);
    assert.equal(hist.representanteUid, REP);
    assert.equal(hist.cuidadorUid, CUI);
    const id = store.get(`solicitudes/${SOL}`).reabiertaComo;
    if (tipo === "SIN_DIAS") return assert.ok(!id);
    const nueva = store.get(`solicitudes/${id}`);
    assert.equal(nueva.cuidadorUid, null);
    assert.equal(nueva.tarifaHora, 8500);
    assert.deepEqual(nueva.diasPlanificados, [futuro]);
    assert.equal(nueva.esIndefinido, tipo === "INDEFINIDO");
  });
}

test("Una reseña anterior evita otra solicitud de calificación sin impedir la reapertura", async () => {
  store.set("fichas/" + CUI + "/resenas/rep_" + REP, { autorUid: REP, calificacion: 4 });
  store.set("solicitudes/" + SOL, { ...store.get("solicitudes/" + SOL), esIndefinido: true });
  await accion(REP, "terminar_inmediato", { motivo: "Cambio anticipado" });
  const sol = store.get("solicitudes/" + SOL);
  assert.equal(sol.resenaPendienteRepresentante, false);
  assert.ok(sol.reabiertaComo);
  store.set("solicitudes/" + SOL, { ...sol, estado: "cerrada" });
  await assert.rejects(accion(REP, "calificar_servicio", { notas: notasDe(2) }), { code: "failed-precondition" });
});

test("publicarResena edita reseñas antiguas sin usar acciones de turno ni tocar otros autores", async () => {
  await accion(REP, "terminar_inmediato", { motivo: "Fin del contrato" });
  const ruta = "fichas/" + CUI + "/resenas/";
  store.set(ruta + "antigua", { historialId: SOL, calificacion: 2, comentario: "Anterior" });
  store.set(ruta + "previa", { autorId: REP, calificacion: 3 });
  store.set(ruta + "ajena", { autorId: "otro", calificacion: 4 });
  const datos = { historialId: SOL, notas: notasDe(5), comentario: "Actualizada" };
  await assert.rejects(call(P.publicarResena, CUI, datos), { code: "permission-denied" });
  await assert.rejects(call(P.publicarResena, REP, { ...datos, historialId: "a/b" }), { code: "invalid-argument" });
  await call(P.publicarResena, REP, datos);
  assert.equal(store.has(ruta + "antigua"), false);
  assert.equal(store.has(ruta + "previa"), false);
  assert.equal(store.get(ruta + "ajena").calificacion, 4);
  assert.equal(store.get(ruta + "rep_" + REP).comentario, "Actualizada");
  assert.equal(store.get("fichas/" + CUI).rating_promedio, 4.5);
});

// ---------------- Período de prueba ----------------
const PATRON = { diasSemana: [1, 2, 3, 4, 5], horaEntrada: "09:00", horaSalida: "18:00" };
const conPrueba = (cantidad, extra = {}) => store.set(`solicitudes/${SOL}`, {
  ...store.get(`solicitudes/${SOL}`), tipoDuracion: "PLAZO_FIJO", tarifaHora: 9000, fechaInicio: `${hoyCL()}T16:00:00.000Z`,
  fechaFin: `${masDias(60)}T16:00:00.000Z`, patronSemanal: PATRON, horarioStr: "De 09:00 a 18:00",
  periodoPrueba: { activo: true, tipo: "turnos", cantidad, etiqueta: `${cantidad} turnos` }, ...extra
});
const prueba = () => store.get(`solicitudes/${SOL}`).prueba;
const turnoRealizado = (id, fecha, estado = "pendiente_confirmacion_rep") =>
  store.set(`turnos/${id}`, { id, solicitudId: SOL, fecha, estado });
const moverInicioPrueba = (dias) => store.set(`solicitudes/${SOL}`, {
  ...store.get(`solicitudes/${SOL}`), prueba: { ...prueba(), inicio: masDias(dias) }
});

test("Propuesta dirigida: el cuidador acepta el contrato y la prueba de forma atómica", async () => {
  const ruta = `solicitudes/${SOL}`;
  conPrueba(3, {
    estado: "abierta", estadoAcuerdo: "negociando",
    acuerdoAceptadoRepresentante: false, acuerdoAceptadoCuidador: false
  });
  await assert.rejects(accion("tercero", "aceptar_propuesta"), { code: "permission-denied" });
  await assert.rejects(accion(CUI, "aceptar_prueba"), { code: "failed-precondition" });
  await accion(REP, "aceptar_propuesta");
  assert.equal(store.get(ruta).estado, "abierta");

  assert.equal((await accion(CUI, "aceptar_propuesta")).estado, "cerrada");
  assert.equal(store.get(ruta).estadoAcuerdo, "acordado");
  assert.equal(store.get(ruta).propuestaPrecio, 9000);
  assert.equal(store.get(ruta).periodoPrueba.cantidad, 3);
  assert.equal(prueba().estado, "en_curso");
  const aceptada = prueba();
  assert.equal((await accion(CUI, "aceptar_propuesta")).estado, "cerrada");
  assert.deepEqual(prueba(), aceptada);
  assert.equal([...store.keys()].filter((path) => path.startsWith(ruta + "/prueba_eventos/")).length, 1);
});

test("Propuesta: una contraoferta del cuidador espera al representante", async () => {
  const ruta = `solicitudes/${SOL}`;
  conPrueba(3, {
    estado: "abierta", estadoAcuerdo: "negociando",
    acuerdoAceptadoRepresentante: false, acuerdoAceptadoCuidador: true
  });
  assert.equal((await accion(CUI, "aceptar_propuesta")).estado, "abierta");
  assert.equal(store.get(ruta).acuerdoAceptadoRepresentante, false);
  assert.equal(prueba(), undefined);
  await assert.rejects(accion(REP, "aceptar_propuesta", { tarifaEsperada: 8000 }), { code: "failed-precondition" });
  assert.equal((await accion(REP, "aceptar_propuesta", { tarifaEsperada: 9000 })).estado, "cerrada");
  assert.equal(prueba().estado, "en_curso");
});

test("Prueba: el cuidador acepta las condiciones y recién ahí puede iniciar turnos", async () => {
  conPrueba(5);
  await assert.rejects(accion(CUI, "iniciar"), /condiciones del período de prueba/);
  await assert.rejects(accion(REP, "aceptar_prueba"), { code: "permission-denied" });
  store.set(`horarios_contrato/${SOL}`, { turnos: Object.fromEntries([1, 2, 3, 4, 5, 6].map((n) => [masDias(n), {}])) });
  await accion(CUI, "aceptar_prueba");
  assert.equal(prueba().estado, "en_curso");
  assert.equal(prueba().cantidad, 5);
  assert.equal(prueba().realizados, 0);
  assert.equal(prueba().finEstimado, masDias(5), "el último turno estimado sale de la agenda");
  await assert.rejects(accion(CUI, "aceptar_prueba"), { code: "failed-precondition" });
});

test("Prueba: rechazar las condiciones deja la solicitud abierta para otro cuidador", async () => {
  conPrueba(3);
  store.set("postulaciones/p1", { solicitudId: SOL, cuidadorUid: CUI, estado: "aceptada" });
  await assert.rejects(accion(CUI, "rechazar_prueba", { motivo: "" }), { code: "invalid-argument" });
  await accion(CUI, "rechazar_prueba", { motivo: "No me acomodan las fechas" });
  const sol = store.get(`solicitudes/${SOL}`);
  assert.equal(sol.estado, "abierta");
  assert.equal(sol.cuidadorUid, null);
  assert.equal(store.get("postulaciones/p1").estado, "rechazada");
});

test("Prueba: solo cuentan los turnos realizados; al completarlos sin confirmación el contrato termina", async () => {
  conPrueba(3);
  await accion(CUI, "aceptar_prueba");
  moverInicioPrueba(-6);
  // Agenda con 5 días, pero solo 2 turnos se realizaron y uno fue rechazado: no completa la prueba.
  turnoRealizado("t1", masDias(-5));
  turnoRealizado("t2", masDias(-3), "rechazado");
  turnoRealizado("t3", masDias(-2));
  turnoRealizado("t0", masDias(-9), "pagado"); // anterior a la prueba
  await P.revisarTerminosContrato();
  assert.equal(prueba().realizados, 2);
  assert.equal(store.get(`solicitudes/${SOL}`).estado, "cerrada");
  turnoRealizado("t4", masDias(-1));
  await P.revisarTerminosContrato();
  const sol = store.get(`solicitudes/${SOL}`);
  assert.equal(sol.estado, "finalizada");
  assert.equal(sol.causalTermino, "prueba_vencida");
  assert.equal(sol.prueba.estado, "vencida");
  assert.equal(sol.fechaEfectivaTermino, masDias(-1));
  assert.ok(store.get(`solicitudes/${sol.reabiertaComo}`).periodoPrueba.activo, "la solicitud se vuelve a publicar con prueba");
});

test("Prueba: confirmada, el contrato sigue aunque se completen los turnos", async () => {
  conPrueba(3);
  await accion(CUI, "aceptar_prueba");
  await assert.rejects(accion(CUI, "confirmar_prueba"), { code: "permission-denied" });
  await accion(REP, "confirmar_prueba");
  assert.equal(prueba().estado, "superada");
  moverInicioPrueba(-6);
  ["a", "b", "c"].forEach((id, i) => turnoRealizado(id, masDias(-3 + i)));
  await P.revisarTerminosContrato();
  assert.equal(store.get(`solicitudes/${SOL}`).estado, "cerrada");
  assert.ok(notifs(CUI).includes("horario_contrato"));
});

test("Prueba: cancelación inmediata por el representante cierra el contrato y reabre la solicitud", async () => {
  conPrueba(10);
  await accion(CUI, "aceptar_prueba");
  await assert.rejects(accion(CUI, "cancelar_prueba", { causal: "no_cumple_expectativas", momento: "al_terminar_turno" }),
    { code: "invalid-argument" });
  await accion(REP, "cancelar_prueba", { causal: "no_cumple_expectativas", momento: "al_terminar_turno" });
  const sol = store.get(`solicitudes/${SOL}`);
  assert.equal(sol.estado, "finalizada");
  assert.equal(sol.causalTermino, "prueba_cancelada");
  assert.equal(sol.prueba.estado, "cancelada");
  assert.equal(store.get(`historial_servicios/${SOL}`).periodoPrueba.estado, "cancelada");
});

test("Prueba: con un turno en curso, la cancelación espera a que se cierre; el cuidador debe explicar su motivo", async () => {
  conPrueba(10);
  await accion(CUI, "aceptar_prueba");
  store.set(`turnos_en_curso/${SOL}`, { fecha: hoyCL(), cuidadorUid: CUI, cerradoMs: null });
  await assert.rejects(accion(CUI, "cancelar_prueba", { causal: "motivo_cuidador", momento: "al_terminar_turno" }),
    { code: "invalid-argument" });
  await accion(CUI, "cancelar_prueba", { causal: "motivo_cuidador", momento: "al_terminar_turno", motivo: "Cambio de trabajo" });
  assert.equal(store.get(`solicitudes/${SOL}`).estado, "cerrada");
  assert.equal(store.get(`solicitudes/${SOL}/termino_contrato/actual`).estado, "acordado");
  await assert.rejects(accion(REP, "confirmar_prueba"), /cuidador ya pidió terminar/);
});

test("Prueba: cancelar al final del período termina al completar los turnos y cuenta como cancelación", async () => {
  conPrueba(3);
  await accion(CUI, "aceptar_prueba");
  await assert.rejects(accion(REP, "cancelar_prueba", { causal: "no_requerido", momento: "fecha", fecha: masDias(90) }),
    { code: "invalid-argument" });
  await accion(REP, "cancelar_prueba", { causal: "no_requerido", momento: "fin_periodo" });
  assert.equal(store.has(`solicitudes/${SOL}/termino_contrato/actual`), false);
  moverInicioPrueba(-6);
  ["a", "b", "c"].forEach((id, i) => turnoRealizado(id, masDias(-4 + i)));
  await P.revisarTerminosContrato();
  assert.equal(store.get(`solicitudes/${SOL}`).causalTermino, "prueba_cancelada");
  assert.equal(store.get(`solicitudes/${SOL}`).prueba.estado, "cancelada");
});

test("Prueba: la extensión suma turnos, cambia el horario, ajusta la agenda y extiende el contrato", async () => {
  conPrueba(5, { fechaFin: `${masDias(10)}T16:00:00.000Z` });
  store.set(`horarios_contrato/${SOL}`, {
    turnos: Object.fromEntries([1, 2, 3].map((n) => [masDias(n), { dia: masDias(n), entrada: "09:00", salida: "18:00", frecuencia: "semana" }]))
  });
  await accion(CUI, "aceptar_prueba");
  await assert.rejects(accion(REP, "proponer_extension_prueba", { turnos: 2 }), { code: "invalid-argument" });
  const patron = { diasSemana: [1, 3, 5], horaEntrada: "08:00", horaSalida: "14:00" };
  await accion(REP, "proponer_extension_prueba", { turnos: 6, patron, finEstimado: masDias(20) });
  const ext = prueba().extension;
  await assert.rejects(accion(REP, "responder_extension_prueba", { propuestaId: ext.id, acepta: true }), { code: "failed-precondition" });
  await accion(CUI, "responder_extension_prueba", { propuestaId: ext.id, acepta: true });
  const sol = store.get(`solicitudes/${SOL}`);
  assert.equal(sol.prueba.cantidad, 11);
  assert.equal(sol.prueba.extensiones, 1);
  assert.equal(sol.fechaFin, `${masDias(20)}T16:00:00.000Z`, "el contrato se extiende hasta el fin estimado de la prueba");
  assert.deepEqual(sol.patronSemanal.diasSemana, [1, 3, 5]);
  const agenda = store.get(`horarios_contrato/${SOL}`).turnos;
  const futuros = Object.values(agenda);
  assert.ok(futuros.length > 0);
  assert.ok(futuros.every((t) => t.entrada === "08:00" && t.salida === "14:00"), "la agenda futura usa el nuevo horario");
  const dow = (f) => ((new Date(`${f}T00:00:00Z`).getUTCDay() + 6) % 7) + 1;
  assert.ok(Object.keys(agenda).every((f) => [1, 3, 5].includes(dow(f))), "solo los días del nuevo patrón");
});

test("Prueba: un contrato eventual se extiende con días adicionales que cuentan como turnos", async () => {
  conPrueba(3, { tipoDuracion: "TEMPORAL_CORTO", patronSemanal: null, diasPlanificados: [masDias(1), masDias(2), masDias(3)],
    fechaFin: `${masDias(3)}T16:00:00.000Z` });
  await accion(CUI, "aceptar_prueba");
  const diasExtra = [masDias(8), masDias(9), masDias(10)];
  await assert.rejects(accion(CUI, "proponer_extension_prueba", { diasExtra }), { code: "permission-denied" });
  await assert.rejects(accion("tercero", "proponer_extension_prueba", { diasExtra }), { code: "permission-denied" });
  await accion(REP, "proponer_extension_prueba", { diasExtra, finEstimado: masDias(10) });
  await accion(CUI, "responder_extension_prueba", { propuestaId: prueba().extension.id, acepta: true });
  const sol = store.get(`solicitudes/${SOL}`);
  assert.equal(sol.prueba.cantidad, 6);
  assert.deepEqual(sol.diasPlanificados, [masDias(1), masDias(2), masDias(3), ...diasExtra]);
  assert.equal(sol.fechaFin, `${masDias(10)}T16:00:00.000Z`);
});

test("Prueba: avisa cuando queda alrededor de una semana y al iniciar el último turno", async () => {
  conPrueba(8);
  await accion(CUI, "aceptar_prueba");
  moverInicioPrueba(-10);
  ["a", "b", "c"].forEach((id, i) => turnoRealizado(id, masDias(-6 + i)));
  await P.revisarTerminosContrato();
  assert.equal(prueba().realizados, 3);
  assert.deepEqual(prueba().avisos, ["semana"], "quedan 5 turnos, una semana de lunes a viernes");
  ["d", "e", "f", "g"].forEach((id, i) => turnoRealizado(id, masDias(-3 + i)));
  await P._pruebas.sincronizarPrueba(SOL, true);
  assert.deepEqual(prueba().avisos, ["semana", "ultimo"]);
  assert.equal(store.get(`solicitudes/${SOL}`).estado, "cerrada");
});

test("Salud: el cuidador tiene acceso mientras el contrato está activo y lo pierde al terminar", async () => {
  const acceso = `accesos_salud/${REP}_${CUI}`;
  const activa = store.get(`solicitudes/${SOL}`);
  await P.sincronizarAccesoSalud({ data: { before: { exists: false }, after: { exists: true, data: () => activa } } });
  assert.equal(store.get(acceso)?.solicitudId, SOL);

  const abierta = { ...activa, estado: "abierta", cuidadorUid: null };
  store.set(`solicitudes/${SOL}`, abierta);
  await P.sincronizarAccesoSalud({ data: { before: { exists: true, data: () => activa }, after: { exists: true, data: () => abierta } } });
  assert.equal(store.has(acceso), false);
});

test("Salud: otro contrato activo con el mismo cuidador mantiene el acceso", async () => {
  const acceso = `accesos_salud/${REP}_${CUI}`;
  store.set("solicitudes/sol2", { id: "sol2", estado: "cerrada", representanteUid: REP, cuidadorUid: CUI });
  const antes = store.get(`solicitudes/${SOL}`);
  const despues = { ...antes, estado: "finalizada" };
  store.set(`solicitudes/${SOL}`, despues);
  await P._pruebas.sincronizarAccesoSaludSolicitud(antes, despues);
  assert.equal(store.get(acceso)?.solicitudId, "sol2");
  await P.revisarTerminosContrato();
  assert.equal(store.get(acceso)?.cuidadorUid, CUI);
});

test("Chat: al activarse el contrato queda el registro de inicio una sola vez", async () => {
  const chat = [REP, CUI].sort().join("_");
  const clave = `messages/${chat}/inicio_${SOL}`;
  const antes = { ...store.get(`solicitudes/${SOL}`), estado: "abierta", cuidadorUid: CUI, estadoAcuerdo: "negociando" };
  const despues = {
    ...antes, estado: "cerrada", estadoAcuerdo: "acordado", tarifaHora: 2250, horarioStr: "De 05:00 a 11:59",
    frecuenciaPago: "SEMANAL", esIndefinido: true, fechaInicio: "2026-12-10T12:00:00Z",
    periodoPrueba: { activo: true, cantidad: 3, etiqueta: "3 turnos" }
  };
  const evento = { params: { solicitudId: SOL }, data: { before: { exists: true, data: () => antes }, after: { exists: true, data: () => despues } } };
  await P.sincronizarAccesoSalud(evento);
  const registro = store.get(clave);
  assert.equal(registro.senderId, "system");
  assert.equal(registro.metadata.tipoRegistro, "inicio_contrato");
  assert.match(registro.text, /^REGISTRO DE INICIO DE CONTRATO/);
  assert.match(registro.text, /Paciente: Rosa/);
  assert.match(registro.text, /Inicio: 10-12-2026|Inicio: 10\/12\/2026/);
  assert.match(registro.text, /Tarifa: \$2\.250\/hr/);
  assert.match(registro.text, /Período de prueba: 3 turnos/);

  store.set(clave, { ...registro, text: "original" });
  await P.sincronizarAccesoSalud(evento);
  assert.equal(store.get(clave).text, "original");

  // Un cambio dentro del contrato activo no vuelve a registrar el inicio.
  store.delete(clave);
  await P.sincronizarAccesoSalud({ params: { solicitudId: SOL }, data: { before: { exists: true, data: () => despues }, after: { exists: true, data: () => ({ ...despues, horarioStr: "otro" }) } } });
  assert.equal(store.has(clave), false);
});

test("Recargas: la sincronización automática acredita el saldo una sola vez y avisa", async () => {
  const mov = (id, extra) => store.set(`billetera/${REP}/movimientos/${id}`, {
    id, tipoMovimiento: "recarga", estado: "pendiente", monto: 10000, timestamp: Date.now(), ...extra
  });
  mov("r_ok"); mov("r_monto"); mov("r_rechazo"); mov("r_vieja", { timestamp: Date.now() - 2 * 24 * 60 * 60 * 1000 });
  const pagos = {
    r_ok: [{ id: 1, status: "rejected", currency_id: "CLP", transaction_amount: 10000 },
      { id: 2, status: "approved", currency_id: "CLP", transaction_amount: 10000 }],
    r_monto: [{ id: 3, status: "approved", currency_id: "CLP", transaction_amount: 9000 }],
    r_rechazo: [{ id: 4, status: "rejected", currency_id: "CLP", transaction_amount: 10000 }],
    r_vieja: []
  };
  global.fetch = async (url) => {
    const ext = decodeURIComponent(/external_reference=([^&]+)/.exec(url)[1]);
    return { ok: true, json: async () => ({ results: pagos[ext.split("#")[1]] || [] }) };
  };
  const antes = saldo(REP);
  await P.sincronizarRecargasPendientes();
  const estado = (id) => store.get(`billetera/${REP}/movimientos/${id}`);
  assert.equal(saldo(REP), antes + 10000);
  assert.equal(estado("r_ok").estado, "aprobada");
  assert.equal(estado("r_ok").paymentId, "2");
  assert.equal(estado("r_ok").saldoResultante, antes + 10000);
  assert.equal(estado("r_monto").estado, "revision");
  assert.equal(estado("r_rechazo").estado, "rechazada");
  assert.equal(estado("r_vieja").estado, "rechazada");
  assert.ok(notifs("hashRep").includes("recarga_aprobada") || notifs(REP).includes("recarga_aprobada"));

  // Si luego llega el webhook o se vuelve a sincronizar, no se acredita dos veces.
  await P.sincronizarRecargasPendientes();
  await call(P.sincronizarMisRecargas, REP, {});
  assert.equal(saldo(REP), antes + 10000);
});

test("Recargas: el usuario puede sincronizar las suyas y se aplica la misma validación", async () => {
  store.set(`billetera/${REP}/movimientos/r1`, { id: "r1", tipoMovimiento: "recarga", estado: "pendiente", monto: 5000, timestamp: Date.now() });
  global.fetch = async () => ({ ok: true, json: async () => ({ results: [{ id: 9, status: "approved", currency_id: "USD", transaction_amount: 5000 }] }) });
  const antes = saldo(REP);
  const r = await call(P.sincronizarMisRecargas, REP, {});
  assert.equal(r.acreditadas, 0);
  assert.equal(saldo(REP), antes);
  assert.equal(store.get(`billetera/${REP}/movimientos/r1`).estado, "revision");
});
