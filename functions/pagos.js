const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { onDocumentWritten } = require("firebase-functions/v2/firestore");
const { defineSecret } = require("firebase-functions/params");
const admin = require("firebase-admin");
const crypto = require("crypto");

const MP_ACCESS_TOKEN = defineSecret("MP_ACCESS_TOKEN");
const MP_PAYOUT_TEST_TOKEN = defineSecret("MP_PAYOUT_TEST_TOKEN");
const MP_WEBHOOK_SECRET = defineSecret("MP_WEBHOOK_SECRET");

const MP_CLIENT_ID = defineSecret("MP_CLIENT_ID");
const MP_USER_ID = defineSecret("MP_USER_ID");
const MP_CLIENT_SECRET = defineSecret("MP_CLIENT_SECRET");

const MP_OAUTH_DEEPLINK = "cuidaleapp://oauthmp";
const OAUTH_ESTADO_TTL_MS = 10 * 60 * 1000;

function mpOauthRedirectUri() {
  return functionUrl("retornoOauthMp");
}

function mpModoPrueba() {
  const forzado = process.env.MP_MODO_PRUEBA;
  if (forzado !== undefined) return String(forzado) === "true";
  const token = String(MP_ACCESS_TOKEN.value() || "");
  return token.startsWith("TEST-") || token.startsWith("APP_USR-");
}

const REGION = "southamerica-west1";
const MP_API = "https://api.mercadopago.com";
const MONTO_MIN_RECARGA = 1000;
const MONTO_MAX_RECARGA = 1000000;
const MONTO_MIN_RETIRO = 1000;
const MONTO_MAX_RETIRO_POR_CARGO = 200000;
const RETIROS_MAX_POR_DIA = 5;
const COMISION_RETIRO_PCT = 0.02;
const COMISION_RETIRO_TOPE = 5000;
const COBRO_ACTIVO = ["pendiente", "requiere_confirmacion"];
const RUN_OPTIONS = { memory: "512MiB", timeoutSeconds: 60 };

const db = () => admin.firestore();
const FieldValue = admin.firestore.FieldValue;
const ahora = () => admin.firestore.Timestamp.now();


function requireAuth(req) {
  if (!req.auth || !req.auth.uid) throw new HttpsError("unauthenticated", "Debes iniciar sesión.");
  return req.auth.uid;
}

function toPesos(value, campo) {
  const n = Number(value);
  if (!Number.isFinite(n) || n <= 0 || Math.round(n) !== n) {
    throw new HttpsError("invalid-argument", `${campo} debe ser un número entero mayor que cero (CLP).`);
  }
  return n;
}

function nuevoMovimientoId() {
  return crypto.randomUUID();
}

function projectId() {
  return process.env.GCLOUD_PROJECT || process.env.GCP_PROJECT || admin.app().options.projectId;
}

function functionUrl(name) {
  return `https://${REGION}-${projectId()}.cloudfunctions.net/${name}`;
}

async function rolDeUsuario(uid) {
  try {
    const snap = await db().collection("usuarios").doc(String(uid)).get();
    return snap.exists ? String(snap.data().rol || "") : "";
  } catch (_) {
    return "";
  }
}

async function notificar(uid, tipo, emisor, data) {
  try {
    const ref = db().collection("usuarios").doc(String(uid)).collection("notificaciones").doc();
    const clean = {};
    for (const [k, v] of Object.entries(data || {})) clean[k] = String(v);
    await ref.set({
      id: ref.id, tipo, emisor: String(emisor || ""), receptor: String(uid),
      timestamp: Date.now(), leida: false, data: clean
    });
  } catch (e) {
    console.error("notificar error:", e);
  }
}

async function leerBilletera(tx, uid) {
  const ref = db().collection("billetera").doc(uid);
  const snap = await tx.get(ref);
  const data = snap.exists ? snap.data() : {};
  return {
    ref,
    saldo: Number(data.saldo || 0)
  };
}

function agregarMovimiento(tx, billetera, mov) {
  tx.set(billetera.ref, {
    uid: billetera.ref.id,
    saldo: billetera.saldo,
    actualizadoAt: FieldValue.serverTimestamp()
  }, { merge: true });
  tx.set(billetera.ref.collection("movimientos").doc(mov.id), mov);
}

function formatoCLP(n) {
  return "$" + Number(n).toLocaleString("es-CL");
}

const BANCOS_CHILE = {
  "001": "Banco de Chile",
  "002": "Banco Internacional",
  "009": "Banco Scotiabank",
  "014": "Banco Itaú",
  "016": "Banco Security",
  "028": "Banco BICE",
  "031": "Banco Santander",
  "037": "Banco BCI",
  "049": "Banco Estado",
  "051": "Banco Falabella",
  "055": "Banco Ripley",
  "057": "Banco Consorcio",
  "065": "Banco Desarrollo",
  "072": "Banco Paris",
  "668": "Coopeuch"
};

function validarRutChileno(rut) {
  const limpio = String(rut || "").replace(/\./g, "").replace(/-/g, "");
  const m = /^(\d{1,8})([0-9kK])$/.exec(limpio);
  if (!m) return false;
  const cuerpo = m[1];
  const dv = m[2].toLowerCase();
  let suma = 0;
  let multiplo = 2;
  for (let i = cuerpo.length - 1; i >= 0; i--) {
    suma += Number(cuerpo[i]) * multiplo;
    multiplo = multiplo === 7 ? 2 : multiplo + 1;
  }
  const esperado = 11 - (suma % 11);
  const dvEsperado = esperado === 11 ? "0" : esperado === 10 ? "k" : String(esperado);
  return dvEsperado === dv;
}

function calcularComisionRetiro(monto) {
  return Math.min(Math.round(monto * COMISION_RETIRO_PCT), COMISION_RETIRO_TOPE);
}

function amigableDetalleRetiro(detalle) {
  const d = String(detalle || "").toLowerCase();
  if (
    d.includes("not_found") || d.includes("not found") ||
    d.includes("does not exist") || d.includes("inexistente") ||
    d.includes("invalid receiver") || d.includes("receiver")
  ) {
    return "Mercado Pago no encontró la cuenta de destino. Verifica que la cuenta vinculada por OAuth pertenezca a la misma aplicación y al mismo entorno (pruebas/producción) que el Access Token de la app, y que esté habilitada para recibir desembolsos.";
  }
  if (
    d.includes("account_not_verified") || d.includes("not verified") ||
    d.includes("verification") || d.includes("no verificada")
  ) {
    return "La cuenta de destino no está verificada. Completa la verificación en Mercado Pago.";
  }
  if (d.includes("unauthorized") || d.includes("polic") || d.includes("forbidden")) {
    return "Mercado Pago rechazó el acceso a Payouts. El equipo de Cuidale debe revisar los permisos y la credencial de prueba de la integración.";
  }
  return String(detalle || "No se pudo procesar el retiro.");
}

async function leerCuentaDestino(uid, cuentaId) {
  if (!cuentaId) return null;
  const ref = db().collection("cuentas_bancarias").doc(String(cuentaId));
  const snap = await ref.get();
  if (!snap.exists) return null;
  const d = snap.data() || {};
  if (d.uid !== uid) return null;
  return { id: snap.id, ...d };
}

function horasDesdeHorario(horarioStr) {
  const m = /de\s*(\d{1,2}):(\d{2})\s*a\s*(\d{1,2}):(\d{2})/i.exec(horarioStr || "");
  if (!m) return null;
  const inicio = parseInt(m[1], 10) * 60 + parseInt(m[2], 10);
  const fin = parseInt(m[3], 10) * 60 + parseInt(m[4], 10);
  let minutos = fin - inicio;
  if (minutos <= 0) minutos += 24 * 60;
  return Math.round((minutos / 60) * 100) / 100;
}

function fechaHoyCL() {
  try {
    const dtf = new Intl.DateTimeFormat("en-CA", {
      timeZone: "America/Santiago", year: "numeric", month: "2-digit", day: "2-digit"
    });
    return dtf.format(new Date());
  } catch (e) {
    return new Date().toISOString().slice(0, 10);
  }
}


async function mpFetch(path, options) {
  const res = await fetch(`${MP_API}${path}`, {
    ...options,
    headers: {
      "Authorization": options?.headers?.Authorization ?? `Bearer ${MP_ACCESS_TOKEN.value()}`,
      "Content-Type": "application/json",
      ...(options && options.headers ? options.headers : {})
    }
  });
  const body = await res.json().catch(() => ({}));
  if (!res.ok) {
    console.error("Mercado Pago error", res.status, JSON.stringify(body));
    throw new Error(`Mercado Pago respondió ${res.status}`);
  }
  return body;
}

function firmaValida(req, secret) {
  const header = String(req.get("x-signature") || "");
  const requestId = String(req.get("x-request-id") || "");
  const partes = Object.fromEntries(header.split(",").map((p) => p.trim().split("=", 2)));
  const ts = partes.ts;
  const v1 = partes.v1;
  let dataId = String((req.query && req.query["data.id"]) || (req.body && req.body.data && req.body.data.id) || "");
  if (/^[a-z0-9]+$/i.test(dataId)) dataId = dataId.toLowerCase();
  if (!ts || !v1 || !dataId) return false;
  let manifest = `id:${dataId};`;
  if (requestId) manifest += `request-id:${requestId};`;
  manifest += `ts:${ts};`;
  const esperado = crypto.createHmac("sha256", secret).update(manifest).digest("hex");
  try {
    return crypto.timingSafeEqual(Buffer.from(esperado, "hex"), Buffer.from(v1, "hex"));
  } catch (e) {
    return false;
  }
}


exports.crearRecarga = onCall({ ...RUN_OPTIONS, enforceAppCheck: true, secrets: [MP_ACCESS_TOKEN, MP_USER_ID] }, async (req) => {
  const uid = requireAuth(req);
  const monto = toPesos(req.data && req.data.monto, "El monto");
  if (monto < MONTO_MIN_RECARGA || monto > MONTO_MAX_RECARGA) {
    throw new HttpsError("invalid-argument", `El monto debe estar entre ${formatoCLP(MONTO_MIN_RECARGA)} y ${formatoCLP(MONTO_MAX_RECARGA)}.`);
  }

  const rol = await rolDeUsuario(uid);
  if (rol !== "representante") {
    throw new HttpsError("permission-denied", "Solo los representantes pueden recargar la billetera.");
  }

  const recargaId = nuevoMovimientoId();
  const retorno = functionUrl("retornoPago");
  const collectorId = String(MP_USER_ID.value() || "").trim();

  const bodyPref = {
    items: [{
      id: "recarga_billetera",
      title: "Recarga de billetera Cuidale App",
      quantity: 1,
      currency_id: "CLP",
      unit_price: monto
    }],
    payment_methods: {
      excluded_payment_methods: [],
      excluded_payment_types: [],
      installments: 12
    },
    external_reference: `${uid}#${recargaId}`,
    notification_url: functionUrl("webhookMercadoPago"),
    back_urls: {
      success: `${retorno}?estado=aprobado&recarga=${uid}%23${recargaId}`,
      pending: `${retorno}?estado=pendiente&recarga=${uid}%23${recargaId}`,
      failure: `${retorno}?estado=rechazado&recarga=${uid}%23${recargaId}`
    },
    auto_return: "approved",
    metadata: { uid, recarga_id: recargaId }
  };

  if (collectorId && /^\d+$/.test(collectorId)) {
    bodyPref.collector_id = Number(collectorId);
  }

  // Primero se crea la preferencia en Mercado Pago. Si MP falla, no queda nada en la billetera.
  const preferencia = await mpFetch("/checkout/preferences", {
    method: "POST",
    headers: { "X-Idempotency-Key": recargaId },
    body: JSON.stringify(bodyPref)
  });

  // Solo cuando MP confirma la preferencia se registra el movimiento pendiente.
  // El saldo no cambia: lo acredita el webhook cuando MP informa el estado del pago.
  await db().runTransaction(async (tx) => {
    const billetera = await leerBilletera(tx, uid);
    agregarMovimiento(tx, billetera, {
      id: recargaId,
      tipoMovimiento: "recarga",
      monto,
      saldoResultante: billetera.saldo,
      referencia: recargaId,
      descripcion: "Recarga con Mercado Pago",
      estado: "pendiente",
      preferenceId: preferencia.id,
      timestamp: ahora()
    });
  });

  const url = mpModoPrueba() && preferencia.sandbox_init_point ? preferencia.sandbox_init_point : preferencia.init_point;
  return { recargaId, url };
});

exports.retornoPago = onRequest({ memory: "256MiB" }, (req, res) => {
  const estado = String(req.query.estado || "pendiente").replace(/[^a-z_]/gi, "");
  const recarga = String(req.query.recarga || "").replace(/[^a-z0-9%23]/gi, "");
  const fallbackHtml = `${functionUrl("retornoPago")}?estado=${estado}&recarga=${recarga}&ui=html`;
  const intent = `intent://pago?estado=${estado}&recarga=${recarga}#Intent;scheme=cuidaleapp;package=com.example.cuidaleapp;S.browser_fallback_url=${encodeURIComponent(fallbackHtml)};end`;
  const ua = String(req.get("user-agent") || "");
  const esChromeAndroid = /Android/i.test(ua) && /Chrome\//i.test(ua);

  if (esChromeAndroid && req.query.ui !== "html") {
    res.set("Cache-Control", "no-store, no-cache, must-revalidate");
    res.redirect(302, intent);
    return;
  }

  const directo = `cuidaleapp://pago?estado=${estado}&recarga=${recarga}`;
  const directoEscapado = directo.replace(/&/g, "&amp;");
  const mensaje = estado === "aprobado" ? "¡Pago aprobado!" : estado === "rechazado" ? "El pago fue rechazado." : "Tu pago está en proceso.";
  const icono = estado === "aprobado" ? "✅" : estado === "rechazado" ? "❌" : "⏳";
  res.set("Content-Type", "text/html; charset=utf-8");
  res.status(200).send(`<!doctype html><html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Cuidale App</title><style>
body{font-family:sans-serif;text-align:center;padding:40px 16px;background:#f4f7fb}
.tarjeta{display:inline-block;max-width:380px;width:100%;background:#fff;border-radius:20px;padding:32px 20px;box-shadow:0 8px 24px rgba(31,78,121,.12)}
.icono{font-size:56px;line-height:1}
h2{margin:14px 0 6px;color:#1F4E79}
p{margin:6px 0;color:#5a6b7d;font-size:15px}
a.btn{display:block;margin-top:22px;padding:14px 20px;background:#1F4E79;color:#fff;border-radius:24px;text-decoration:none;font-weight:bold}
a.link{display:block;margin-top:12px;color:#1F4E79;font-size:14px}
.nota{margin-top:18px;font-size:12px;color:#9aa7b4}
</style></head>
<body><div class="tarjeta"><div class="icono">${icono}</div><h2>${mensaje}</h2><p>Puedes volver a Cuidale App.</p>
<a class="btn" href="${directoEscapado}">Volver a la app</a>
<a class="link" href="${directoEscapado}">Abrir Cuidale App directamente</a>
<p class="nota">Si no se abre automáticamente, toca el botón de arriba.</p>
</div>
<script>
var intent = ${JSON.stringify(intent)};
function lanzar(){ location.href = intent; }
// Se intenta lanzar la app de inmediato y de nuevo tras 1 s por si el navegador
// bloquea la primera navegación programática a esquemas personalizados.
window.addEventListener("load", function(){
  try { lanzar(); } catch(e){}
  setTimeout(function(){ try { lanzar(); } catch(e){} }, 1000);
});
</script></body></html>`);
});

exports.webhookMercadoPago = onRequest({ ...RUN_OPTIONS, secrets: [MP_ACCESS_TOKEN, MP_WEBHOOK_SECRET, MP_PAYOUT_TEST_TOKEN] }, async (req, res) => {
  if (req.method !== "POST") {
    res.status(405).send("Método no permitido");
    return;
  }
  if (!firmaValida(req, MP_WEBHOOK_SECRET.value())) {
    console.warn("Webhook con firma inválida");
    res.status(401).send("Firma inválida");
    return;
  }
  const tipo = String((req.body && req.body.type) || req.query.type || (req.body && req.body.action) || "");
  if (tipo === "payout") {
    return procesarWebhookPayoutLogic(req, res);
  }
  const paymentId = String((req.body && req.body.data && req.body.data.id) || req.query["data.id"] || "");
  if (tipo !== "payment" || !paymentId) {
    res.status(200).send("Ignorado");
    return;
  }

  try {
    const pago = await mpFetch(`/v1/payments/${encodeURIComponent(paymentId)}`, { method: "GET" });
    const ext = String(pago.external_reference || "");

    if (!ext.includes("#")) {
      res.status(200).send("Sin referencia");
      return;
    }
    const [uid, recargaId] = ext.split("#", 2);
    if (!uid || !recargaId) {
      res.status(200).send("Sin referencia");
      return;
    }

    const billeteraRef = db().collection("billetera").doc(uid);
    const movRef = billeteraRef.collection("movimientos").doc(recargaId);

    const recargaRechazada = await db().runTransaction(async (tx) => {
      const billetera = await leerBilletera(tx, uid);
      const movSnap = await tx.get(movRef);
      const mov = movSnap.exists ? movSnap.data() : null;

      const estadoPrevio = mov?.estado;
      const montoRecarga = mov ? Number(mov.monto) : 0;
      if (!montoRecarga) return;

      if (mov && mov.estado === "aprobada") return;

      if (pago.status === "approved") {
        if (Number(pago.transaction_amount) !== montoRecarga || pago.currency_id !== "CLP") {
          tx.update(movRef, {
            estado: "revision", paymentId, detalle: "monto o moneda no coinciden"
          });
          return;
        }
        const nuevoSaldo = billetera.saldo + montoRecarga;
        tx.set(billeteraRef, {
          uid, saldo: nuevoSaldo,
          actualizadoAt: FieldValue.serverTimestamp()
        }, { merge: true });
        tx.set(movRef, {
          ...mov, estado: "aprobada", paymentId,
          saldoResultante: nuevoSaldo, aprobadaAt: ahora()
        }, { merge: true });
      } else if (["rejected", "cancelled", "refunded", "charged_back"].includes(pago.status)) {
        if (estadoPrevio === "rechazada") return;
        tx.update(movRef, {
          estado: "rechazada", paymentId,
          detalle: String(pago.status_detail || pago.status)
        });
        return true;
      } else {
        tx.update(movRef, { paymentId });
      }
    });

    if (recargaRechazada) {
      await notificar(uid, "recarga_rechazada", "sistema", {
        titulo: "Recarga rechazada", texto: "Mercado Pago rechazó la recarga. Revisa el movimiento en tu billetera.",
        recargaId
      });
    }
    const finalMovSnap = await movRef.get();
    if (finalMovSnap.exists) {
      const mov = finalMovSnap.data();
      if (mov && mov.estado === "aprobada" && !mov.notificada) {
        await movRef.update({ notificada: true });
        await notificar(uid, "recarga_aprobada", "sistema", {
          titulo: "Recarga aprobada",
          texto: `Se abonaron ${formatoCLP(mov.monto)} a tu billetera.`
        });
      }
    }
    res.status(200).send("OK");
  } catch (e) {
    console.error("webhookMercadoPago error:", e);
    res.status(500).send("Error");
  }
});


exports.registrarCuentaDestino = onCall({ ...RUN_OPTIONS, enforceAppCheck: true }, async (req) => {
  const uid = requireAuth(req);
  const d = req.data || {};
  const tipoDestino = String(d.tipoDestino || "");
  if (!["banco", "mercado_pago"].includes(tipoDestino)) {
    throw new HttpsError("invalid-argument", "Tipo de destino inválido.");
  }

  const base = { uid, tipoDestino };

  if (tipoDestino === "banco") {
    const banco = String(d.banco || "");
    const tipoCuenta = String(d.tipoCuenta || "").toLowerCase();
    const numeroCuenta = String(d.numeroCuenta || "").replace(/\s+/g, "");
    const titular = String(d.titular || "").trim();
    const rut = String(d.rut || "").trim();
    if (!BANCOS_CHILE[banco]) throw new HttpsError("invalid-argument", "Banco no válido.");
    if (!["corriente", "vista"].includes(tipoCuenta)) throw new HttpsError("invalid-argument", "Tipo de cuenta no válido.");
    if (!/^\d{6,12}$/.test(numeroCuenta)) throw new HttpsError("invalid-argument", "Número de cuenta no válido.");
    if (!titular) throw new HttpsError("invalid-argument", "El titular es obligatorio.");
    if (!validarRutChileno(rut)) throw new HttpsError("invalid-argument", "RUT no válido.");

    base.banco = banco;
    base.bancoNombre = BANCOS_CHILE[banco];
    base.tipoCuenta = tipoCuenta;
    base.numeroCuenta = numeroCuenta;
    base.titular = titular;
    base.rut = rut;
  } else {
    const mpIdentificador = String(d.mpIdentificador || "").trim();
    if (!mpIdentificador) {
      throw new HttpsError("invalid-argument", "Indica el identificador de la cuenta de Mercado Pago.");
    }
    const esEmail = /^[\w.+-]+@[\w-]+\.[\w.]+$/.test(mpIdentificador);
    const esId = /^\d+$/.test(mpIdentificador);
    const esAlfa = /^[A-Za-z0-9_-]{4,}$/.test(mpIdentificador);
    if (!esEmail && !esId && !esAlfa) {
      throw new HttpsError("invalid-argument", "Identificador de Mercado Pago no válido.");
    }
    base.mpIdentificador = mpIdentificador;
  }

  const existentes = await db().collection("cuentas_bancarias")
    .where("uid", "==", uid)
    .get();
  const dup = existentes.docs.find((docSnap) => {
    const x = docSnap.data() || {};
    if (x.tipoDestino !== tipoDestino) return false;
    if (tipoDestino === "banco") {
      return x.banco === base.banco && x.numeroCuenta === base.numeroCuenta;
    }
    return x.mpIdentificador === base.mpIdentificador;
  });

  let id;
  if (dup) {
    id = dup.id;
  } else {
    const ref = db().collection("cuentas_bancarias").doc();
    await ref.set({ ...base, creadaAt: FieldValue.serverTimestamp() });
    id = ref.id;
  }

  const mascara = tipoDestino === "banco"
    ? "•••• " + String(base.numeroCuenta).slice(-4)
    : String(base.mpIdentificador);

  return {
    id,
    tipoDestino,
    mascara,
    ...(tipoDestino === "banco"
      ? { bancoNombre: base.bancoNombre, tipoCuenta: base.tipoCuenta }
      : {})
  };
});

function construirBodyPayout(cuenta, monto, movimientoId) {
  const destino = cuenta.tipoDestino === "banco" ? {
    number: cuenta.numeroCuenta,
    owner_type: "RUT",
    owner_value: cuenta.rut.replace(/[.\s]/g, ""),
    bank_id: cuenta.banco,
    account_type: { corriente: "checking_account", vista: "view_account" }[cuenta.tipoCuenta],
    holder: cuenta.titular
  } : { email: cuenta.mpEmail };
  return {
    external_reference: movimientoId,
    config: { notification_url: functionUrl("webhookMercadoPagoPayout") },
    description: "Retiro Cuidale App",
    transactions: [{ type: "account", account: destino,
      amount: { currency: "CLP", value: monto }, external_reference: movimientoId }]
  };
}

exports.retirarSaldo = onCall({ ...RUN_OPTIONS, enforceAppCheck: true, secrets: [MP_PAYOUT_TEST_TOKEN] }, async (req) => {
  const uid = requireAuth(req);
  const monto = toPesos(req.data && req.data.monto, "El monto");
  const cuentaId = String((req.data && req.data.cuentaId) || "");

  if (monto < MONTO_MIN_RETIRO) {
    throw new HttpsError("invalid-argument", `El retiro mínimo es ${formatoCLP(MONTO_MIN_RETIRO)}.`);
  }
  if (monto > MONTO_MAX_RETIRO_POR_CARGO) {
    throw new HttpsError("invalid-argument", `El retiro máximo por operación es ${formatoCLP(MONTO_MAX_RETIRO_POR_CARGO)}.`);
  }

  const cuenta = await leerCuentaDestino(uid, cuentaId);
  if (!cuenta) {
    throw new HttpsError("failed-precondition", "Debes registrar un destino de retiro.");
  }

  const rol = await rolDeUsuario(uid);
  const aplicaComision = rol !== "representante";
  const comision = aplicaComision ? calcularComisionRetiro(monto) : 0;
  const totalDebito = monto + comision;
  const hoy = fechaHoyCL();

  if (process.env.MP_MODO_PRUEBA === "false") {
    throw new HttpsError("failed-precondition", "Payouts de producción requieren configuración de firma.");
  }
  const payoutToken = valorSecreto(MP_PAYOUT_TEST_TOKEN);
  if (payoutToken === "PAYOUTS_DESACTIVADO" && process.env.FUNCTIONS_EMULATOR === "true") {
    return { estado: "simulado", movimientoId: "", payoutId: "", comision: 0 };
  }
  if (!payoutToken || payoutToken === "PAYOUTS_DESACTIVADO") {
    console.warn("Payout bloqueado antes del envío: falta MP_PAYOUT_TEST_TOKEN");
    throw new HttpsError("failed-precondition", "Los retiros estarán disponibles cuando Mercado Pago habilite Payouts.");
  }
  if (cuenta.tipoDestino === "mercado_pago") {
    const conexion = (await db().collection("mp_conexiones").doc(uid).get()).data();
    if (!conexion || !conexion.access_token || String(conexion.user_id) !== String(cuenta.mpUserId)) {
      throw new HttpsError("failed-precondition", "Vuelve a vincular tu cuenta Mercado Pago.");
    }
    const perfil = await fetch(`${MP_API}/users/me`, { headers: { Authorization: `Bearer ${conexion.access_token}` } });
    const perfilData = await perfil.json();
    if (!perfil.ok || String(perfilData.id) !== String(conexion.user_id) || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(String(perfilData.email || ""))) {
      throw new HttpsError("failed-precondition", "No se pudo verificar el correo de Mercado Pago. Vuelve a vincular tu cuenta.");
    }
    cuenta.mpEmail = perfilData.email;
    cuenta.mpNombre = nombrePerfilMp(perfilData);
  } else if (cuenta.tipoDestino !== "banco" || !/^\d{1,4}$/.test(cuenta.banco) ||
      !/^[a-z0-9]{1,20}$/i.test(cuenta.numeroCuenta) || !validarRutChileno(cuenta.rut) ||
      !["corriente", "vista"].includes(cuenta.tipoCuenta) || !cuenta.titular || cuenta.titular.length > 100) {
    throw new HttpsError("failed-precondition", "Revisa los datos de la cuenta bancaria registrada.");
  }

  const resultado = await db().runTransaction(async (tx) => {
    const billetera = await leerBilletera(tx, uid);
    const cuentaRef = db().collection("cuentas_bancarias").doc(cuentaId);
    const cuentaActual = (await tx.get(cuentaRef)).data();
    if (cuentaActual?.uid !== uid || cuentaActual.tipoDestino !== cuenta.tipoDestino ||
        (cuenta.tipoDestino === "mercado_pago" && cuentaActual.mpUserId !== cuenta.mpUserId) ||
        (cuenta.tipoDestino === "banco" && ["banco", "numeroCuenta", "rut", "tipoCuenta", "titular"]
          .some((campo) => cuentaActual[campo] !== cuenta[campo]))) {
      throw new HttpsError("failed-precondition", "La cuenta de destino cambió. Selecciónala nuevamente.");
    }
    if (billetera.saldo < totalDebito) {
      throw new HttpsError("failed-precondition", "Saldo insuficiente en tu billetera.");
    }
    const retirosHoySnap = await tx.get(
      billetera.ref.collection("movimientos")
        .where("tipoMovimiento", "==", "retiro")
        .where("fechaLocal", "==", hoy)
    );
    const retirosHoy = retirosHoySnap.docs.filter((d) =>
      ["procesando", "aprobada"].includes(d.data().estado)
    );
    if (retirosHoy.length >= RETIROS_MAX_POR_DIA) {
      throw new HttpsError("failed-precondition", `Alcanzaste el límite de ${RETIROS_MAX_POR_DIA} retiros por día.`);
    }

    const nuevoSaldo = billetera.saldo - totalDebito;
    const movimientoId = nuevoMovimientoId();
    billetera.saldo = nuevoSaldo;
    const ultimos4 = cuenta.tipoDestino === "banco"
      ? String(cuenta.numeroCuenta || "").slice(-4)
      : "";

    agregarMovimiento(tx, billetera, {
      id: movimientoId,
      tipoMovimiento: "retiro",
      monto: -totalDebito,
      montoNeto: monto,
      comision,
      saldoResultante: nuevoSaldo,
      referencia: movimientoId,
      descripcion: cuenta.tipoDestino === "banco"
        ? `Retiro a cuenta bancaria ${formatoCLP(monto)}`
        : `Retiro a Mercado Pago ${formatoCLP(monto)}`,
      estado: "procesando",
      metodo: cuenta.tipoDestino,
      cuentaId,
      ultimos4,
      fechaLocal: hoy,
      payoutId: null,
      timestamp: ahora()
    });
    tx.create(db().collection("mp_retiros").doc(movimientoId), {
      uid, monto, destino: cuenta.tipoDestino, estado: "procesando", envio: "iniciado", creadoAt: ahora()
    });
    if (cuenta.tipoDestino === "mercado_pago" &&
        (cuenta.mpEmail !== cuentaActual.mpEmail || cuenta.mpNombre !== cuentaActual.mpNombre)) {
      tx.update(cuentaRef, { mpEmail: cuenta.mpEmail, mpNombre: cuenta.mpNombre });
    }
    return { saldo: nuevoSaldo, movimientoId };
  });

  let payout;
  const body = construirBodyPayout(cuenta, monto, resultado.movimientoId);
  const retiroRef = db().collection("mp_retiros").doc(resultado.movimientoId);
  console.info("Payout solicitud", { movimientoId: resultado.movimientoId, destino: cuenta.tipoDestino });
  let rechazoConfirmado = false;
  let httpPayout = null;
  let mpErrorDetalle = "";
  try {
    const resp = await fetch(`${MP_API}/v1/payouts`, {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${payoutToken}`,
        "Content-Type": "application/json",
        "X-Idempotency-Key": resultado.movimientoId,
        "X-test-token": "true",
        "X-enforce-signature": "false"
      },
      body: JSON.stringify(body)
    });
    httpPayout = resp.status;
    const data = await resp.json().catch(() => ({}));
    if (!resp.ok) {
      console.error("Payout create MP error:", resp.status, resultado.movimientoId);
      rechazoConfirmado = [400, 401, 403, 404, 422].includes(resp.status);
      mpErrorDetalle = String(data.message || data.error || `Mercado Pago respondió ${resp.status}`);
      throw new Error(mpErrorDetalle);
    }
    payout = data;
  } catch (e) {
    console.warn("Payout solicitud sin éxito", { movimientoId: resultado.movimientoId, httpPayout });
    if (!rechazoConfirmado) {
      await retiroRef.update({ envio: "incierto", httpPayout });
      return { estado: "procesando", movimientoId: resultado.movimientoId, payoutId: "", comision };
    }
    const detalle = httpPayout === 401
      ? "Mercado Pago rechazó la credencial de prueba de Payouts. Avisa al equipo de Cuidale."
      : amigableDetalleRetiro(httpPayout === 403 ? "forbidden" : mpErrorDetalle || e.message);
    await db().runTransaction(async (tx) => {
      const billetera = await leerBilletera(tx, uid);
      const movRef = billetera.ref.collection("movimientos").doc(resultado.movimientoId);
      const movSnap = await tx.get(movRef);
      if (movSnap.exists) {
        const mov = movSnap.data();
        if (mov.estado === "procesando") {
          billetera.saldo += totalDebito;
          tx.set(billetera.ref, {
            uid, saldo: billetera.saldo,
            actualizadoAt: FieldValue.serverTimestamp()
          }, { merge: true });
          tx.update(movRef, {
            estado: "rechazada",
            detalle,
            saldoResultante: billetera.saldo
          });
          tx.update(retiroRef, { estado: "rechazada", envio: "rechazado", httpPayout });
        }
      }
    });
    await notificar(uid, "retiro_rechazado", "sistema", {
      titulo: "Retiro rechazado",
      texto: `No se pudo procesar tu retiro de ${formatoCLP(monto)}. ${detalle} Se devolvió el saldo.`
    });
    throw new HttpsError("failed-precondition", detalle);
  }

  const payoutId = String(payout.id || "");
  const transactionId = String(payout.transactions?.[0]?.id || "");
  await db().runTransaction(async tx => {
    const movRef = db().collection("billetera").doc(uid).collection("movimientos").doc(resultado.movimientoId);
    const movSnap = await tx.get(movRef);
    if (!movSnap.exists) return;
    const mov = movSnap.data();
    const ids = {
      payoutId: payoutId || mov.payoutId || "",
      transactionId: transactionId || mov.transactionId || ""
    };
    tx.update(retiroRef, { ...ids, envio: "aceptado", httpPayout });
    tx.update(movRef, ids);
  });
  return { estado: "procesando", movimientoId: resultado.movimientoId, payoutId, comision };
});

async function procesarWebhookPayoutLogic(req, res) {
  const payoutId = String(req.body?.payout?.id || "");
  const transactionId = String(req.body?.id || "");
  if (!/^POP[A-Za-z0-9]+$/.test(payoutId) || !/^TOP[A-Za-z0-9]+$/.test(transactionId)) return res.status(400).send("IDs inválidos");
  try {
    const payoutToken = valorSecreto(MP_PAYOUT_TEST_TOKEN);
    if (!payoutToken || payoutToken === "PAYOUTS_DESACTIVADO") return res.status(503).send("Payouts sin configurar");
    const headers = { "Authorization": `Bearer ${payoutToken}`, "X-test-token": "true" };
    const lote = await mpFetch(`/v1/payouts/${payoutId}`, { headers });
    const t = await mpFetch(`/v1/payouts/${payoutId}/transactions/${transactionId}`, { headers });
    const id = String(lote.external_reference || "");
    if (!/^[a-f0-9-]{36}$/.test(id) || t.external_reference !== id || String(t.id) !== transactionId) return res.status(400).send("Referencia inválida");
    const registro = (await db().collection("mp_retiros").doc(id).get()).data();
    if (!registro || (registro.payoutId && registro.payoutId !== payoutId) || (registro.transactionId && registro.transactionId !== transactionId) || t.amount?.currency !== "CLP" || Number(t.amount?.value) !== registro.monto) return res.status(400).send("Retiro no coincide");
    console.info("Payout webhook verificado", { movimientoId: id, payoutId, transactionId });
    // Mercado Pago también devuelve error/failed cuando no puede consultar el estado.
    const rechazo = ["rejected", "canceled"].includes(t.status);
    const estado = t.status === "success" && t.status_detail === "accredited"
      ? "aprobada"
      : rechazo ? "rechazada" : "procesando";
    const cambioFinal = await db().runTransaction(async tx => {
      const bill = await leerBilletera(tx, registro.uid);
      const movRef = bill.ref.collection("movimientos").doc(id);
      const movSnap = await tx.get(movRef);
      if (!movSnap.exists) return;
      const m = movSnap.data();
      if (m.tipoMovimiento !== "retiro" || m.estado !== "procesando") return;
      if (estado === "rechazada") bill.saldo += Math.abs(m.monto);
      tx.update(bill.ref, { saldo: bill.saldo, actualizadoAt: FieldValue.serverTimestamp() });
      tx.update(movRef, {
        estado, payoutId, transactionId,
        detalle: String(t.status_detail || t.status || ""),
        ...(estado === "rechazada" ? { saldoResultante: bill.saldo } : {}),
        ...(estado === "aprobada" ? { fechaAcreditado: ahora() } : {})
      });
      tx.update(db().collection("mp_retiros").doc(id), {
        estado, payoutId, transactionId, webhookAt: ahora(),
        estadoProveedor: String(t.status || ""), detalleProveedor: String(t.status_detail || "")
      });
      return estado !== "procesando";
    });
    if (cambioFinal) {
      await notificar(registro.uid, `retiro_${estado === "aprobada" ? "aprobado" : "rechazado"}`, "sistema", {
        titulo: estado === "aprobada" ? "Retiro aprobado" : "Retiro rechazado",
        texto: estado === "aprobada"
          ? `Se acreditó tu retiro de ${formatoCLP(registro.monto)}.`
          : `Se devolvió a tu billetera el saldo del retiro de ${formatoCLP(registro.monto)} y su comisión.`
      });
    }
    return res.status(200).send("OK");
  } catch (e) { console.error("Payout consulta:", e.message); return res.status(500).send("Error"); }
}

exports.webhookMercadoPagoPayout = onRequest({ ...RUN_OPTIONS, secrets: [MP_PAYOUT_TEST_TOKEN] }, async (req, res) => {
  if (req.method !== "POST") return res.status(405).send("Método no permitido");
  return procesarWebhookPayoutLogic(req, res);
});


exports.iniciarCobro = onCall({ ...RUN_OPTIONS, enforceAppCheck: true }, async (req) => {
  const uid = requireAuth(req);
  const d = req.data || {};
  const solicitudId = String(d.solicitudId || "");
  if (!solicitudId) throw new HttpsError("invalid-argument", "Falta el servicio a cobrar.");

  const solRef = db().collection("solicitudes").doc(solicitudId);
  const cobroRef = db().collection("cobros").doc(solicitudId);

  const resultado = await db().runTransaction(async (tx) => {
    const solSnap = await tx.get(solRef);
    if (!solSnap.exists || solSnap.data().estado !== "cerrada" || solSnap.data().cuidadorUid !== uid) {
      throw new HttpsError("failed-precondition", "No existe un servicio activo que te vincule con este representante.");
    }
    const sol = solSnap.data();
    const cobroSnap = await tx.get(cobroRef);
    const horario = await tx.get(db().collection("horarios_contrato").doc(solicitudId));
    if (sol.diasPlanificados?.length || horario.exists) {
      throw new HttpsError("failed-precondition", "Este contrato se cobra desde las marcaciones del horario aceptado.");
    }
    if (cobroSnap.exists) {
      const estado = cobroSnap.data().estado;
      if (COBRO_ACTIVO.includes(estado)) throw new HttpsError("already-exists", "Ya existe un proceso de cobro activo para este servicio.");
      if (estado === "pagado") throw new HttpsError("failed-precondition", "Este servicio ya fue pagado.");
    }

    const montoAcordado = Number(sol.montoAcordado || 0);
    const horasAcordadas = Number(sol.horasAcordadas || 0);
    if (!montoAcordado) throw new HttpsError("failed-precondition", "El servicio no tiene un monto acordado registrado.");

    const monto = d.monto != null ? toPesos(d.monto, "El monto") : montoAcordado;
    const horas = d.horas != null ? Number(d.horas) : horasAcordadas;
    if (!Number.isFinite(horas) || horas < 0) throw new HttpsError("invalid-argument", "Horas inválidas.");
    const cambios = monto !== montoAcordado || horas !== horasAcordadas;

    const bill = await leerBilletera(tx, sol.representanteUid);
    const saldoRep = bill.saldo;

    const cobro = {
      id: solicitudId, solicitudId,
      cuidadorUid: uid, cuidadorNombre: String(sol.cuidadorNombre || ""),
      representanteUid: sol.representanteUid, representanteNombre: String(sol.representanteNombre || ""),
      nombrePaciente: String(sol.nombrePaciente || ""),
      montoAcordado, horasAcordadas, monto, horas,
      comentario: String(d.comentario || "").slice(0, 300),
      estado: cambios ? "requiere_confirmacion" : "pendiente",
      saldoSuficiente: saldoRep >= monto,
      createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp()
    };
    tx.set(cobroRef, cobro);
    tx.update(solRef, { cobroEstado: cobro.estado });
    return cobro;
  });

  await notificar(resultado.representanteUid, resultado.estado === "requiere_confirmacion" ? "cobro_con_cambios" : "cobro_recibido", uid, {
    titulo: resultado.estado === "requiere_confirmacion" ? "Cobro con cambios por confirmar" : "Nuevo cobro pendiente",
    texto: `${resultado.cuidadorNombre || "Tu cuidador"} solicitó el pago de ${formatoCLP(resultado.monto)}.`,
    cobroId: resultado.id, solicitudId: resultado.solicitudId
  });
  return { cobroId: resultado.id, estado: resultado.estado, saldoSuficiente: resultado.saldoSuficiente };
});

exports.responderCambiosCobro = onCall({ ...RUN_OPTIONS, enforceAppCheck: true }, async (req) => {
  const uid = requireAuth(req);
  const cobroId = String((req.data && req.data.cobroId) || "");
  const aceptar = req.data && req.data.aceptar === true;
  const ref = db().collection("cobros").doc(cobroId);

  const cobro = await db().runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) throw new HttpsError("not-found", "El cobro no existe.");
    const c = snap.data();
    if (c.representanteUid !== uid) throw new HttpsError("permission-denied", "Este cobro no te corresponde.");
    if (c.estado !== "requiere_confirmacion") throw new HttpsError("failed-precondition", "Este cobro no tiene cambios por confirmar.");
    const estado = aceptar ? "pendiente" : "rechazado";
    tx.update(ref, { estado, updatedAt: FieldValue.serverTimestamp() });
    tx.update(db().collection("solicitudes").doc(c.solicitudId), { cobroEstado: estado });
    return { ...c, estado };
  });

  await notificar(cobro.cuidadorUid, aceptar ? "cobro_cambios_aceptados" : "cobro_rechazado", uid, {
    titulo: aceptar ? "Cambios del cobro aceptados" : "Cobro rechazado",
    texto: aceptar ? "El representante aceptó los cambios; el cobro quedó pendiente de pago." : "El representante rechazó los cambios. Puedes generar un nuevo cobro.",
    cobroId: cobro.id, solicitudId: cobro.solicitudId
  });
  return { estado: cobro.estado };
});

exports.pagarCobro = onCall({ ...RUN_OPTIONS, enforceAppCheck: true }, async (req) => {
  const uid = requireAuth(req);
  const cobroId = String((req.data && req.data.cobroId) || "");
  if (!cobroId || cobroId.includes("/")) throw new HttpsError("invalid-argument", "Falta el cobro.");
  const cobroRef = db().collection("cobros").doc(cobroId);
  const cotizar = req.data.accion === "cotizar_periodo";
  if (req.data.accion && !cotizar) return gestionarDisputaTurno(uid, cobroRef, req.data);

  const r = await db().runTransaction(async (tx) => {
    const snap = await tx.get(cobroRef);
    if (!snap.exists) return { ok: false, motivo: "sin_cobro" };
    const c = snap.data();
    if (c.representanteUid !== uid) throw new HttpsError("permission-denied", "Este cobro no te corresponde.");
    if (c.estado === "pagado") return { ok: false, motivo: "ya_pagado", c };
    if (c.estado === "requiere_confirmacion") throw new HttpsError("failed-precondition", "Primero debes confirmar los cambios del cobro.");
    if (!["pendiente", "pendiente_confirmacion_rep", "acordado"].includes(c.estado)) {
      return { ok: false, motivo: "sin_cobro", c };
    }
    if (!c.cuidadorUid || c.cuidadorUid === c.representanteUid) {
      throw new HttpsError("failed-precondition", "El pago requiere dos cuentas distintas.");
    }
    if (!Number.isSafeInteger(c.monto) || c.monto < 0) throw new HttpsError("failed-precondition", "Monto del cobro inválido.");
    let cobrosPago = [{ ref: cobroRef, data: c }];
    if (c.grupoPago) {
      if (fechaHoyCL() < c.periodoHasta) {
        const sol = (await tx.get(db().collection("solicitudes").doc(c.solicitudId))).data();
        if (sol?.estado !== "finalizada") {
          throw new HttpsError("failed-precondition", `El período se puede pagar desde el ${c.periodoHasta}.`);
        }
      }
      const jornada = (await tx.get(db().collection("turnos_en_curso").doc(c.solicitudId))).data();
      if (jornada && !jornada.cerradoMs && jornada.fecha >= c.periodoDesde && jornada.fecha < c.periodoHasta) {
        throw new HttpsError("failed-precondition", "Todavía hay un turno abierto en este período.");
      }
      const grupo = await tx.get(db().collection("cobros").where("grupoPago", "==", c.grupoPago));
      cobrosPago = grupo.docs.filter((doc) => doc.data().estado !== "pagado").map((doc) => ({
        ref: doc.ref, data: doc.data()
      }));
      if (!cobrosPago.length || cobrosPago.some(({ data }) =>
        data.representanteUid !== uid || data.cuidadorUid !== c.cuidadorUid ||
        data.solicitudId !== c.solicitudId || !data.turnoId || !Number.isSafeInteger(data.monto) ||
        data.monto < 0 || !["pendiente_confirmacion_rep", "acordado"].includes(data.estado))) {
        throw new HttpsError("failed-precondition", "Resuelve las disputas del período antes de pagarlo.");
      }
    }
    const monto = cobrosPago.reduce((suma, item) => suma + item.data.monto, 0);
    if (!Number.isSafeInteger(monto)) throw new HttpsError("failed-precondition", "Monto del período inválido.");
    if (cotizar) return { ok: true, cotizacion: { monto, turnos: cobrosPago.length } };
    if (c.revisionTurno && req.data.montoEsperado !== monto) {
      throw new HttpsError("failed-precondition", "Confirma el monto actualizado del turno antes de pagar.");
    }

    const repBilletera = await leerBilletera(tx, c.representanteUid);
    const cuiBilletera = await leerBilletera(tx, c.cuidadorUid);
    const saldoRep = repBilletera.saldo;
    const saldoCui = cuiBilletera.saldo;

    if (saldoRep < monto) {
      tx.update(cobroRef, { saldoSuficiente: false, updatedAt: FieldValue.serverTimestamp() });
      return { ok: false, motivo: "saldo_insuficiente", c: { ...c, monto }, saldoRep };
    }

    const nuevoRep = saldoRep - monto;
    const nuevoCui = saldoCui + monto;
    const timestamp = ahora();

    const movRep = {
      id: nuevoMovimientoId(),
      tipoMovimiento: "pago",
      monto: -monto,
      saldoResultante: nuevoRep,
      referencia: c.grupoPago || cobroId,
      descripcion: `Pago a ${c.cuidadorNombre || "cuidador"} por el cuidado de ${c.nombrePaciente || "paciente"}`,
      estado: "aprobado",
      emisorUid: c.representanteUid,
      receptorUid: c.cuidadorUid,
      timestamp
    };
    const movCui = {
      id: nuevoMovimientoId(),
      tipoMovimiento: "pago",
      monto,
      saldoResultante: nuevoCui,
      referencia: c.grupoPago || cobroId,
      descripcion: `Pago recibido de ${c.representanteNombre || "representante"}`,
      estado: "aprobado",
      emisorUid: c.representanteUid,
      receptorUid: c.cuidadorUid,
      timestamp
    };

    if (monto > 0) {
      repBilletera.saldo = nuevoRep;
      cuiBilletera.saldo = nuevoCui;
      tx.set(repBilletera.ref, {
        uid: c.representanteUid, saldo: nuevoRep, actualizadoAt: timestamp
      }, { merge: true });
      tx.set(repBilletera.ref.collection("movimientos").doc(movRep.id), movRep);
      tx.set(cuiBilletera.ref, {
        uid: c.cuidadorUid, saldo: nuevoCui, actualizadoAt: timestamp
      }, { merge: true });
      tx.set(cuiBilletera.ref.collection("movimientos").doc(movCui.id), movCui);
    }

    for (const item of cobrosPago) {
      tx.update(item.ref, { estado: "pagado", saldoSuficiente: true, pagadoAt: timestamp, updatedAt: timestamp });
      if (item.data.turnoId) {
        tx.update(db().collection("turnos").doc(item.data.turnoId), { estado: "pagado", updatedAt: timestamp });
      }
    }
    return { ok: true, c: { ...c, monto } };
  });

  if (!r.ok) {
    if (r.motivo === "saldo_insuficiente") {
      await notificar(uid, "pago_saldo_insuficiente", "sistema", {
        titulo: "Saldo insuficiente",
        texto: `Necesitas ${formatoCLP(r.c.monto)} y tienes ${formatoCLP(r.saldoRep)}. Recarga tu billetera para pagar.`,
        cobroId
      });
      await notificar(r.c.cuidadorUid, "pago_pendiente", uid, {
        titulo: "Pago pendiente",
        texto: "El representante debe recargar su billetera para completar tu pago.",
        cobroId
      });
      throw new HttpsError("failed-precondition", "Saldo insuficiente en tu billetera. Recarga para completar el pago.");
    }
    throw new HttpsError("failed-precondition", r.motivo === "ya_pagado" ? "Este servicio ya fue pagado." : "Este servicio ya no tiene un cobro pendiente.");
  }

  if (r.cotizacion) return r.cotizacion;
  const texto = `Pago de ${formatoCLP(r.c.monto)} realizado correctamente.`;
  await notificar(r.c.cuidadorUid, r.c.turnoId ? "pago_recibido" : "pago_realizado", uid, {
    titulo: "¡Pago recibido!", texto, cobroId, solicitudId: r.c.solicitudId
  });
  await notificar(r.c.representanteUid, r.c.turnoId ? "pago_enviado" : "pago_realizado", "sistema", {
    titulo: "Pago enviado", texto, cobroId, solicitudId: r.c.solicitudId
  });
  return { estado: "pagado" };
});

async function gestionarDisputaTurno(uid, cobroRef, datos) {
  const resultado = await db().runTransaction(async (tx) => {
    const c = (await tx.get(cobroRef)).data();
    if (!c?.turnoId || !c.revisionTurno) throw new HttpsError("failed-precondition", "Este turno no tiene una revisión registrada.");
    const abre = datos.accion === "proponer";
    const retira = datos.accion === "retirar";
    if (!abre && !retira && datos.accion !== "responder") throw new HttpsError("invalid-argument", "Acción inválida.");
    if (uid !== (abre || retira ? c.representanteUid : c.cuidadorUid)) {
      throw new HttpsError("permission-denied", "Esta acción no te corresponde.");
    }
    let estado;
    let disputa;
    let monto = c.monto;
    if (abre) {
      const motivo = String(datos.motivo || "").trim();
      const rebaja = datos.rebaja;
      if (c.estado !== "pendiente_confirmacion_rep" || !c.revisionTurno.faltas.length ||
          !motivo || motivo.length > 300 || !Number.isSafeInteger(rebaja) ||
          rebaja < 0 || rebaja > c.revisionTurno.rebajaMaxima) {
        throw new HttpsError("failed-precondition", "La propuesta debe corresponder a las faltas registradas y respetar la rebaja máxima.");
      }
      estado = "en_disputa";
      disputa = { id: nuevoMovimientoId(), motivo, rebaja, estado: "propuesta" };
    } else {
      if (c.estado !== "en_disputa" || (!retira && c.disputa?.estado !== "propuesta")) {
        throw new HttpsError("failed-precondition", "Ya no hay una propuesta pendiente para esta acción.");
      }
      if (datos.disputaId !== c.disputa?.id) {
        throw new HttpsError("failed-precondition", "Revisa la propuesta actualizada antes de responder.");
      }
      const acepta = datos.acepta === true;
      estado = retira ? "pendiente_confirmacion_rep" : acepta ? "acordado" : "en_disputa";
      disputa = { ...c.disputa, estado: retira ? "retirada" : acepta ? "aceptada" : "rechazada" };
      if (!retira && acepta) monto = c.revisionTurno.montoBase - disputa.rebaja;
    }
    const campos = { estado, disputa, updatedAt: FieldValue.serverTimestamp() };
    tx.update(cobroRef, { ...campos, monto });
    tx.update(db().collection("turnos").doc(c.turnoId), { ...campos, montoCalculado: monto });
    return { estado, fase: disputa.estado, receptor: uid === c.cuidadorUid ? c.representanteUid : c.cuidadorUid, solicitudId: c.solicitudId };
  });
  const avisos = {
    propuesta: ["disputa_abierta", "Disputa abierta", "El representante propuso una rebaja. Revisa el cobro del turno."],
    aceptada: ["disputa_aceptada", "Rebaja aceptada", "El cuidador aceptó la rebaja. Ya puedes pagar el monto acordado."],
    rechazada: ["disputa_rechazada", "Rebaja rechazada", "El cuidador rechazó la propuesta. El cobro sigue en revisión."],
    retirada: ["disputa_retirada", "Disputa retirada", "El representante retiró la propuesta. Se mantiene el monto base."]
  };
  const [tipo, titulo, texto] = avisos[resultado.fase];
  await notificar(resultado.receptor, tipo, uid, {
    titulo, texto,
    cobroId: cobroRef.id, solicitudId: resultado.solicitudId
  });
  return { estado: resultado.estado };
}

function fechaFinContrato(sol) {
  if (sol.esIndefinido || sol.tipoDuracion === "INDEFINIDO") return null;
  const valor = sol.fechaFin;
  const fin = typeof valor === "string" && /^\d{4}-\d{2}-\d{2}T/.test(valor)
    ? new Date(valor) : valor?.toDate?.() || valor;
  if (!(fin instanceof Date) || !Number.isFinite(fin.getTime())) return null;
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "America/Santiago", year: "numeric", month: "2-digit", day: "2-digit"
  }).format(fin);
}

function corteContrato(sol, termino) {
  const fin = fechaFinContrato(sol);
  const acordado = ["acordado", "finalizado", "inmediato"].includes(termino?.estado) ? termino.fecha : null;
  // Un período de prueba sin confirmar termina al cerrar su último turno realizado.
  const prueba = sol?.prueba?.estado === "en_curso" ? sol.prueba.ultimoTurnoPrueba || null : null;
  return [fin, acordado, prueba].filter(Boolean).sort()[0] || null;
}

function terminoRef(solRef) {
  return solRef.collection("termino_contrato").doc("actual");
}

function resumenCobrosTermino(cobros, hoy, cerrado) {
  const resumen = { pagado: 0, pendiente: 0, vencido: 0, enRevision: 0, cobros: [] };
  for (const doc of cobros.docs) {
    const c = doc.data();
    if (!Number.isSafeInteger(c.monto) || c.monto < 0) continue;
    const vencimiento = typeof c.fechaVencimiento === "string" && fechaCalendario(c.fechaVencimiento)
      ? c.fechaVencimiento : null;
    let estado;
    if (c.estado === "pagado") estado = "pagado";
    else if (["requiere_confirmacion", "en_disputa", "disputado"].includes(c.estado) ||
        ["presentada", "respondida"].includes(c.disputa?.estado)) estado = "enRevision";
    else if (["pendiente", "pendiente_confirmacion_rep", "acordado"].includes(c.estado)) {
      estado = typeof vencimiento === "string" && vencimiento < hoy ? "vencido" : "pendiente";
    } else continue;
    resumen[estado] += c.monto;
    resumen.cobros.push({
      id: doc.id, monto: c.monto, estado, vencimiento: typeof vencimiento === "string" ? vencimiento : "",
      pagable: estado === "pendiente" || estado === "vencido"
        ? cerrado || !c.grupoPago || c.periodoHasta <= hoy : false
    });
  }
  return resumen;
}

async function gestionarTerminoContrato(uid, solicitudId, datos) {
  const solRef = db().collection("solicitudes").doc(solicitudId);
  const ref = terminoRef(solRef);
  const hoy = fechaHoyCL();
  const resulta = await db().runTransaction(async (tx) => {
    const sol = (await tx.get(solRef)).data();
    if (!sol || !sol.cuidadorUid || ![sol.representanteUid, sol.cuidadorUid].includes(uid)) {
      throw new HttpsError("permission-denied", "Solo las partes pueden consultar el término.");
    }
    const actual = (await tx.get(ref)).data();
    const jornada = (await tx.get(db().collection("turnos_en_curso").doc(solicitudId))).data();
    if (datos.accion === "consultar_termino") {
      const cobros = await tx.get(db().collection("cobros").where("solicitudId", "==", solicitudId));
      const extension = (await tx.get(extensionRef(solRef))).data();
      return {
        extension: extension || null,
        ...resumenCobrosTermino(cobros, hoy, sol.estado === "finalizada"),
        contratoActivo: sol.estado === "cerrada", finPactado: fechaFinContrato(sol),
        turnoEnCurso: Boolean(jornada && !jornada.cerradoMs), termino: actual || null,
        ultimoTurno: jornada?.fecha || "", precioGlobal: sol.frecuenciaPago === "PAGO_TOTAL"
      };
    }
    if (sol.estado !== "cerrada" || ["acordado", "finalizado"].includes(actual?.estado)) {
      throw new HttpsError("failed-precondition", "El término de este contrato ya está acordado o cerrado.");
    }
    const proponiendo = datos.accion === "proponer_termino";
    const motivo = typeof datos.motivo === "string" ? datos.motivo.trim() : "";
    const fin = fechaFinContrato(sol);
    let siguiente;
    if (proponiendo) {
      const fecha = datos.fecha;
      if (!fechaCalendario(fecha) || fecha < hoy || (fin && fecha > fin) || motivo.length < 5 || motivo.length > 300) {
        throw new HttpsError("invalid-argument", "Indica una fecha válida y un motivo de 5 a 300 caracteres.");
      }
      siguiente = {
        id: nuevoMovimientoId(), estado: "propuesto", fecha, motivo, autorUid: uid, creadoMs: Date.now()
      };
    } else {
      if (actual?.estado !== "propuesto" || actual.autorUid === uid || actual.id !== datos.propuestaId) {
        throw new HttpsError("failed-precondition", "Revisa la propuesta vigente de la otra parte.");
      }
      const acepta = datos.accion === "aceptar_termino";
      if (acepta && (actual.fecha < hoy || (fin && actual.fecha > fin))) {
        throw new HttpsError("failed-precondition", "La fecha propuesta ya no está disponible. Envía otra fecha.");
      }
      if (!acepta && (motivo.length < 5 || motivo.length > 300)) {
        throw new HttpsError("invalid-argument", "Explica por qué solicitas una revisión.");
      }
      siguiente = {
        ...actual, estado: acepta ? "acordado" : "en_revision", respondidoUid: uid,
        respondidoMs: Date.now(), motivoRespuesta: motivo
      };
    }
    tx.set(ref, siguiente);
    tx.set(ref.collection("eventos").doc(nuevoMovimientoId()), siguiente);
    return {
      receptor: uid === sol.representanteUid ? sol.cuidadorUid : sol.representanteUid,
      termino: siguiente
    };
  });
  if (resulta.receptor) {
    await notificar(resulta.receptor, "horario_contrato", uid, {
      titulo: resulta.termino.estado === "acordado" ? "Término de contrato acordado" :
        resulta.termino.estado === "en_revision" ? "Término de contrato en revisión" : "Propuesta de término de contrato",
      texto: "Revisa el término y los pagos desde el contrato.",
      solicitudId, abrirTermino: "true"
    });
    if (resulta.termino.estado === "acordado") await cerrarContratoSiCorresponde(solicitudId);
  }
  return resulta;
}

async function cerrarContratoSiCorresponde(solicitudId, ultimoTurnoCerrado = false, pedido = null) {
  const solRef = db().collection("solicitudes").doc(solicitudId);
  const ref = terminoRef(solRef);
  const resultado = await db().runTransaction(async (tx) => {
    const sol = (await tx.get(solRef)).data();
    if (pedido && (!sol?.cuidadorUid || ![sol.representanteUid, sol.cuidadorUid].includes(pedido.autorUid))) {
      throw new HttpsError("permission-denied", "Solo las partes pueden terminar este contrato.");
    }
    if (pedido && sol.estado !== "cerrada") throw new HttpsError("failed-precondition", "El contrato ya no está activo.");
    if (!sol || sol.estado !== "cerrada" || !sol.cuidadorUid) return null;
    const anterior = (await tx.get(ref)).data();
    const termino = pedido ? { ...pedido, fecha: fechaHoyCL(), estadoAnterior: anterior?.estado || null } : anterior;
    const corte = corteContrato(sol, termino);
    if (!corte || corte > fechaHoyCL()) return null;
    const jornada = (await tx.get(db().collection("turnos_en_curso").doc(solicitudId))).data();
    if (pedido && jornada && !jornada.cerradoMs) throw new HttpsError("failed-precondition", "Hay un turno en curso. Debe cerrarse antes de terminar el contrato.");
    if (jornada && !jornada.cerradoMs) return null;
    const mutuoAcuerdo = termino?.estado === "acordado" && termino.fecha === corte;
    const inmediato = termino?.estado === "inmediato" && termino.fecha === corte;
    if (corte === fechaHoyCL() && !inmediato &&
        !(ultimoTurnoCerrado && jornada?.fecha === corte && jornada.cerradoMs)) return null;
    const cobros = await tx.get(db().collection("cobros").where("solicitudId", "==", solicitudId));
    const { pagado } = resumenCobrosTermino(cobros, fechaHoyCL(), true);
    const anteriores = await tx.get(db().collection("fichas").doc(sol.cuidadorUid)
      .collection("resenas").where("autorUid", "==", sol.representanteUid).limit(1));
    const horarioRef = db().collection("horarios_contrato").doc(solicitudId);
    const horario = (await tx.get(horarioRef)).data();
    if (horario) {
      const turnos = Object.fromEntries(Object.entries(horario.turnos || {}).filter(([dia]) => dia <= corte));
      tx.update(horarioRef, { turnos, updatedAt: FieldValue.serverTimestamp() });
    }
    const historico = {
      id: solicitudId, solicitudId, representanteUid: sol.representanteUid,
      representanteNombre: sol.representanteNombre || "", representanteTelefono: sol.representanteTelefono || "",
      cuidadorUid: sol.cuidadorUid, cuidadorNombre: sol.cuidadorNombre || "",
      horarioStr: sol.horarioStr || "", tarifaHora: sol.tarifaHora || 0, frecuenciaPago: sol.frecuenciaPago || "",
      pacienteNombre: sol.nombrePaciente || "", fechaInicio: sol.fechaInicio || null,
      fechaTermino: admin.firestore.Timestamp.now(), fechaEfectivaTermino: corte,
      aceptadoAt: sol.aceptadoAt || null, montoPagado: pagado, estadoFinal: "finalizada",
      eliminadoPorRepresentante: false, eliminadoPorCuidador: false
    };
    const vencePrueba = !mutuoAcuerdo && !inmediato && sol.prueba?.estado === "en_curso" &&
      sol.prueba.ultimoTurnoPrueba === corte;
    // Si se canceló "al final del período", el cierre por completar los turnos cuenta como cancelación.
    const pruebaCancelada = sol.prueba?.estado === "en_curso" && Boolean(sol.prueba.cancelacion);
    const cierre = {
      ...(mutuoAcuerdo || inmediato ? termino : {}), estado: "finalizado", fecha: corte,
      causal: (mutuoAcuerdo || inmediato) && termino.causal ? termino.causal :
        mutuoAcuerdo ? "mutuo_acuerdo" : vencePrueba ? (pruebaCancelada ? "prueba_cancelada" : "prueba_vencida") : "vencimiento",
      cerradoMs: Date.now()
    };
    const estadoPrueba = vencePrueba && !pruebaCancelada ? "vencida" : "cancelada";
    if (sol.prueba?.estado === "en_curso") {
      historico.periodoPrueba = { ...sol.prueba, estado: estadoPrueba };
    }
    historico.causalTermino = cierre.causal;
    historico.motivoTermino = cierre.motivo || "";
    if (pedido) tx.set(ref.collection("eventos").doc(nuevoMovimientoId()), termino);
    tx.set(ref, cierre);
    tx.set(ref.collection("eventos").doc("cierre"), cierre);
    tx.set(db().collection("historial_servicios").doc(solicitudId), historico);
    const resenaPendiente = cierre.causal !== "bloqueo" && !anteriores.docs.length;
    const nuevaRef = db().collection("solicitudes").doc();
    const nueva = cierre.causal !== "bloqueo" && cierre.causal !== "vencimiento" && !sol.reabiertaComo
      ? solicitudReabierta(sol, nuevaRef.id, solicitudId) : null;
    if (nueva) tx.set(nuevaRef, nueva);
    tx.update(solRef, {
      ...(nueva ? { reabiertaComo: nuevaRef.id } : {}),
      ...(sol.prueba?.estado === "en_curso" ?
        { prueba: { ...sol.prueba, estado: estadoPrueba, cerradaMs: Date.now() } } : {}),
      estado: "finalizada", fechaEfectivaTermino: corte, causalTermino: cierre.causal,
      resenaPendienteRepresentante: resenaPendiente, resenaPendienteCuidador: false
    });
    return { sol, cierre, resenaPendiente };
  });
  if (resultado) {
    const { sol, cierre } = resultado;
    await Promise.all([sol.representanteUid, sol.cuidadorUid].map((uid) =>
      notificar(uid, "horario_contrato", "", {
        titulo: "Contrato finalizado",
        texto: uid !== sol.representanteUid || !resultado.resenaPendiente ? "Revisa el resumen de cierre y los pagos." :
          "Revisa el resumen de cierre y los pagos, y deja tu reseña.",
        solicitudId, abrirTermino: "true"
      })));
    await registrarCierreEnChat(sol, solicitudId, cierre);
  }
}

const CAUSALES_TERMINO = {
  mutuo_acuerdo: "Mutuo acuerdo", vencimiento: "Vencimiento del plazo",
  prueba_cancelada: "Cancelación del período de prueba", prueba_vencida: "Vencimiento del período de prueba",
  unilateral: "Término inmediato solicitado por una de las partes", bloqueo: "Bloqueo de contacto"
};
const TEXTO_MEDIA_ELIMINADA = "Archivo multimedia eliminado al finalizar el contrato.";

function tieneMultimedia(m) {
  return Boolean(m && (m.imageUrl || m.videoUrl || m.fileUrl || m.type === "media_group" || m.metadata?.mediaBatch));
}

function mensajeSinMultimedia(m) {
  const metadata = { ...(m.metadata || {}) };
  delete metadata.mediaBatch;
  return {
    imageUrl: null, videoUrl: null, fileUrl: null, fileName: null, type: "text",
    text: TEXTO_MEDIA_ELIMINADA, metadata: { ...metadata, mediaEliminado: "true" }
  };
}

// Elimina fotos, videos y documentos del chat (Storage, mensajes en vivo y archivados).
// El texto de la conversación se conserva como registro.
async function eliminarMultimediaChat(chatId, participantes) {
  const mensajesRef = admin.database().ref(`messages/${chatId}`);
  const snap = await mensajesRef.get();
  const cambios = {};
  snap.forEach((hijo) => {
    const m = hijo.val();
    if (tieneMultimedia(m)) {
      for (const [campo, valor] of Object.entries(mensajeSinMultimedia(m))) cambios[`${hijo.key}/${campo}`] = valor;
    }
  });
  if (Object.keys(cambios).length) await mensajesRef.update(cambios);

  // La copia archivada vive bajo cada participante del chat; no hace falta recorrer todos los usuarios.
  const pathsToClean = participantes.filter(Boolean).map((uid) =>
    db().collection("usuarios").doc(uid).collection("archived_messages").doc(chatId).collection("history"));
  pathsToClean.push(db().collection("archived_messages").doc(chatId).collection("history"));

  for (const colRef of pathsToClean) {
    try {
      const archivados = await colRef.get();
      const conMedia = archivados.docs.filter((d) => tieneMultimedia(d.data()));
      for (let i = 0; i < conMedia.length; i += 400) {
        const batch = db().batch();
        conMedia.slice(i, i + 400).forEach((d) => batch.update(d.ref, mensajeSinMultimedia(d.data())));
        await batch.commit();
      }
    } catch (e) { /* ignore */ }
  }
  await admin.storage().bucket().deleteFiles({ prefix: `chat_media/${chatId}/` });
}

async function registrarCierreEnChat(sol, solicitudId, cierre) {
  if (!sol.representanteUid || !sol.cuidadorUid) return;
  const chatId = [sol.representanteUid, sol.cuidadorUid].sort().join("_");
  try {
    const activos = await db().collection("solicitudes")
      .where("representanteUid", "==", sol.representanteUid)
      .where("cuidadorUid", "==", sol.cuidadorUid)
      .where("estado", "==", "cerrada").get();
    // Si ambas partes mantienen otro contrato activo, la multimedia aún puede ser necesaria.
    const otroActivo = activos.docs.some((d) => d.id !== solicitudId);
    if (!otroActivo) await eliminarMultimediaChat(chatId, [sol.representanteUid, sol.cuidadorUid]);
    const lineas = [
      "REGISTRO DE TÉRMINO DE CONTRATO",
      `Paciente: ${sol.nombrePaciente || "-"}`,
      `Fecha efectiva: ${cierre.fecha}`,
      `Causal: ${CAUSALES_TERMINO[cierre.causal] || cierre.causal}`
    ];
    if (cierre.motivo) lineas.push(`Motivo: ${cierre.motivo}`);
    if (!otroActivo) lineas.push("Por privacidad, se eliminaron las fotos, videos y documentos de esta conversación.");
    const ref = admin.database().ref(`messages/${chatId}`).push();
    await ref.set({
      id: ref.key, senderId: "system", text: lineas.join("\n"), timestamp: Date.now(), type: "text",
      metadata: { tipoRegistro: "termino_contrato", solicitudId, causal: String(cierre.causal || "") },
      readBy: {}
    });
  } catch (error) {
    console.error("No se pudo registrar el cierre en el chat", solicitudId, error);
  }
}

// Término inmediato (unilateral o por bloqueo): conserva cobros e historial, corta la agenda desde hoy.
async function terminarInmediato(uid, solicitudId, datos) {
  const motivo = typeof datos.motivo === "string" ? datos.motivo.trim() : "";
  if (motivo.length < 5 || motivo.length > 300) {
    throw new HttpsError("invalid-argument", "Indica el motivo del término (5 a 300 caracteres).");
  }
  const causal = datos.causal === "bloqueo" ? "bloqueo" : "unilateral";
  await cerrarContratoSiCorresponde(solicitudId, false, {
    id: nuevoMovimientoId(), estado: "inmediato", motivo, causal, autorUid: uid, creadoMs: Date.now()
  });
  return { estado: "finalizada" };
}

// Endpoint independiente de las acciones de marcación de turnos.
exports.publicarResena = onCall({ ...RUN_OPTIONS, enforceAppCheck: true }, async (req) => {
  const uid = requireAuth(req);
  const datos = req.data || {};
  const id = datos.historialId;
  if (typeof id !== "string" || !id.trim() || id.includes("/")) {
    throw new HttpsError("invalid-argument", "Falta el contrato finalizado.");
  }
  return calificarServicio(uid, id, datos);
});

// Una reseña por representante y cuidador, incluso entre contratos distintos.
async function calificarServicio(uid, historialId, datos) {
  const criterios = ["trato", "puntualidad", "atencion", "profesionalismo"];
  const notas = Object.fromEntries(criterios.map(k => [k, datos.notas?.[k]]));
  if (Object.values(notas).some(n => !Number.isInteger(n) || n < 1 || n > 5)) {
    throw new HttpsError("invalid-argument", "Califica los cuatro criterios de 1 a 5 estrellas.");
  }
  const nota = Object.values(notas).reduce((a, b) => a + b, 0) / criterios.length;
  const comentario = typeof datos.comentario === "string" ? datos.comentario.trim().slice(0, 500) : "";
  const histRef = db().collection("historial_servicios").doc(historialId);
  const r = await db().runTransaction(async tx => {
    const h = (await tx.get(histRef)).data();
    if (!h || h.representanteUid !== uid || !h.cuidadorUid || h.cuidadorUid === uid) {
      throw new HttpsError("permission-denied", "Solo el representante del contrato puede calificar.");
    }
    const solRef = db().collection("solicitudes").doc(historialId);
    const sol = (await tx.get(solRef)).data();
    if (h.estadoFinal !== "finalizada" || h.solicitudId !== historialId || sol?.estado !== "finalizada" ||
        sol.representanteUid !== uid || sol.cuidadorUid !== h.cuidadorUid) {
      throw new HttpsError("failed-precondition", "El contrato debe estar finalizado.");
    }
    const usuarioSnap = await tx.get(db().collection("usuarios").doc(uid));
    if (!usuarioSnap.exists || usuarioSnap.data().rol !== "representante") {
      throw new HttpsError("permission-denied", "Solo los representantes pueden publicar reseñas.");
    }
    const destino = h.cuidadorUid;
    const ficha = db().collection("fichas").doc(destino);
    const resenas = ficha.collection("resenas");
    const propia = resenas.doc("rep_" + uid);
    const existentes = await tx.get(resenas);
    // Algunas versiones antiguas solo guardaban historialId. Verificar la autoría
    // contra el historial privado antes de reemplazar esas publicaciones.
    const autores = new Map();
    for (const doc of existentes.docs) {
      const d = doc.data();
      let autor = d.autorUid || d.autorId;
      if (!autor && typeof d.historialId === "string" && d.historialId && !d.historialId.includes("/")) {
        const previo = d.historialId === historialId ? h :
          (await tx.get(db().collection("historial_servicios").doc(d.historialId))).data();
        if (previo?.cuidadorUid === destino) autor = previo.representanteUid;
      }
      autores.set(doc.id, autor);
    }
    const porAutor = new Map();
    for (const doc of existentes.docs) {
      const d = doc.data();
      const autorAnterior = autores.get(doc.id);
      if (doc.id === propia.id && autorAnterior !== uid) throw new HttpsError("permission-denied", "Autor incorrecto.");
      if (autorAnterior === uid) {
        if (doc.id !== propia.id) tx.delete(doc.ref);
        continue;
      }
      if (!(d.calificacion >= 1 && d.calificacion <= 5)) continue;
      const key = autorAnterior || doc.id;
      const fecha = d.fecha?.toMillis?.() || Date.parse(d.fecha) || 0;
      if (!porAutor.has(key) || fecha > porAutor.get(key).fecha) porAutor.set(key, { fecha, nota: Number(d.calificacion) });
    }
    const autor = h.representanteNombre || usuarioSnap.data().nombre || "Representante";
    const total = porAutor.size + 1;
    const suma = [...porAutor.values()].reduce((acc, valor) => acc + valor.nota, nota);
    tx.set(propia, { autorNombre: autor, autorUid: uid, calificacion: nota, notas, comentario,
      fecha: admin.firestore.Timestamp.now(), historialId });
    tx.set(ficha, { total_resenas: total, rating_promedio: Math.round(suma / total * 100) / 100 }, { merge: true });
    tx.update(histRef, { calificacion: nota, observacionCalificacion: comentario, notas });
    tx.update(solRef, { resenaPendienteRepresentante: false, resenaPendienteCuidador: false });
    return { destino, autor, reabiertaId: sol.reabiertaComo || null };
  });
  await notificar(r.destino, "nueva_calificacion", uid, {
    titulo: "Calificación actualizada", body: r.autor + " te calificó con " + nota + " ★", calificacion: String(nota)
  });
  return { calificacion: nota, reabiertaId: r.reabiertaId };
}

// Copia la configuración del contrato terminado en una solicitud nueva, abierta y sin cuidador.
// Se crea un documento nuevo para no mezclar los cobros, turnos y término del contrato anterior.
function solicitudReabierta(sol, nuevoId, anteriorId) {
  const hoy = fechaHoyCL();
  const inicio = fechaDesplazada(hoy, 1);
  const tipo = sol.esIndefinido ? "INDEFINIDO" : (sol.tipoDuracion || "TEMPORAL_CORTO");
  const fin = fechaFinContrato(sol);
  if (fin && fin <= hoy) return null;
  const diasPlanificados = (Array.isArray(sol.diasPlanificados) ? sol.diasPlanificados : [])
    .filter((d) => d > hoy && (!fin || d <= fin)).sort();
  if (tipo === "TEMPORAL_CORTO" && !diasPlanificados.length) return null;
  if (tipo === "PLAZO_FIJO" && !fin) return null;
  const fechaFin = fin ? sol.fechaFin : null;
  const copiar = [
    "representanteUid", "representanteNombre", "representanteRut", "representanteTelefono", "representanteFoto",
    "pacienteFichaId", "nombrePaciente", "fotoPaciente", "horarioStr", "periodos", "horarioAcuerdo", "exigirFotoTareas",
    "tarifaHora", "patronSemanal", "configuracionFeriados", "frecuenciaPago", "periodoPrueba"
  ];
  const base = {};
  for (const campo of copiar) if (sol[campo] !== undefined) base[campo] = sol[campo];
  return {
    ...base,
    id: nuevoId, estado: "abierta", tipoDuracion: tipo, esIndefinido: tipo === "INDEFINIDO",
    fechaInicio: admin.firestore.Timestamp.fromDate(new Date(`${inicio}T16:00:00Z`)), fechaFin, diasPlanificados,
    cuidadorUid: null, cuidadorNombre: "", cuidadorFoto: "", aceptadoAt: null,
    tarifaHoraReferencia: sol.tarifaHora || sol.tarifaHoraReferencia || null,
    estadoAcuerdo: "acordado", acuerdoAceptadoRepresentante: false, acuerdoAceptadoCuidador: false,
    modificaciones: [], frecuenciaPagoPropuesta: null,
    frecuenciaPagoAceptadaRepresentante: true, frecuenciaPagoAceptadaCuidador: false,
    createdAt: admin.firestore.Timestamp.now(), reabiertaDe: anteriorId
  };
}

function extensionRef(solRef) {
  return solRef.collection("extension_contrato").doc("actual");
}

function fechaDesplazada(fecha, dias) {
  const d = fechaCalendario(fecha);
  d.setUTCDate(d.getUTCDate() + dias);
  return d.toISOString().slice(0, 10);
}

// Extensión de contrato: una parte propone y la otra acepta; recién ahí se cambian las fechas.
async function gestionarExtension(uid, solicitudId, datos) {
  const solRef = db().collection("solicitudes").doc(solicitudId);
  const ref = extensionRef(solRef);
  const hoy = fechaHoyCL();
  const r = await db().runTransaction(async (tx) => {
    const sol = (await tx.get(solRef)).data();
    if (!sol || !sol.cuidadorUid || ![sol.representanteUid, sol.cuidadorUid].includes(uid)) {
      throw new HttpsError("permission-denied", "Solo las partes pueden extender este contrato.");
    }
    if (sol.estado !== "cerrada") throw new HttpsError("failed-precondition", "Solo se puede extender un contrato activo.");
    const termino = (await tx.get(terminoRef(solRef))).data();
    if (["acordado", "inmediato", "finalizado"].includes(termino?.estado)) {
      throw new HttpsError("failed-precondition", "El contrato ya tiene un término acordado.");
    }
    const actual = (await tx.get(ref)).data();
    const tipoDur = sol.tipoDuracion || (sol.esIndefinido ? "INDEFINIDO" : "");
    let siguiente;
    if (datos.accion === "proponer_extension") {
      if (actual?.estado === "propuesta") {
        throw new HttpsError("failed-precondition", "Ya hay una propuesta de extensión pendiente.");
      }
      const motivo = typeof datos.motivo === "string" ? datos.motivo.trim().slice(0, 300) : "";
      const tipo = datos.tipo;
      let fecha = null;
      let dias = [];
      if (tipo === "fecha" || tipo === "indefinido") {
        if (tipoDur !== "PLAZO_FIJO") {
          throw new HttpsError("failed-precondition", "Solo los contratos a plazo fijo se extienden por fecha.");
        }
        if (tipo === "fecha") {
          fecha = datos.fecha;
          const finActual = fechaFinContrato(sol) || hoy;
          if (!fechaCalendario(fecha) || fecha <= hoy || fecha <= finActual || fecha > fechaDesplazada(hoy, 730)) {
            throw new HttpsError("invalid-argument", "La nueva fecha debe ser posterior al término actual (máximo 2 años).");
          }
        }
      } else if (tipo === "dias") {
        if (tipoDur !== "TEMPORAL_CORTO") {
          throw new HttpsError("failed-precondition", "Solo los contratos eventuales se extienden por días.");
        }
        dias = Array.isArray(datos.dias) ? [...new Set(datos.dias)] : [];
        const existentes = new Set(sol.diasPlanificados || []);
        if (!dias.length || dias.length > 31 ||
            dias.some((d) => !fechaCalendario(d) || d < hoy || existentes.has(d))) {
          throw new HttpsError("invalid-argument", "Indica de 1 a 31 días nuevos, desde hoy en adelante.");
        }
        const porSemana = {};
        for (const d of [...existentes, ...dias]) {
          const semana = periodoCalendario(d, "semana").desde;
          porSemana[semana] = (porSemana[semana] || 0) + 1;
        }
        if (Object.values(porSemana).some((n) => n > 6)) {
          throw new HttpsError("invalid-argument", "Máximo 6 días de trabajo por semana (1 día de descanso obligatorio).");
        }
        dias.sort();
      } else {
        throw new HttpsError("invalid-argument", "Tipo de extensión inválido.");
      }
      siguiente = { id: nuevoMovimientoId(), estado: "propuesta", tipo, fecha, dias, motivo, autorUid: uid, creadoMs: Date.now() };
    } else {
      if (actual?.estado !== "propuesta" || actual.autorUid === uid || actual.id !== datos.propuestaId) {
        throw new HttpsError("failed-precondition", "Revisa la propuesta vigente de la otra parte.");
      }
      const acepta = datos.acepta === true;
      if (acepta) {
        if (actual.tipo === "fecha") {
          if (actual.fecha <= hoy) throw new HttpsError("failed-precondition", "La fecha propuesta ya pasó.");
          tx.update(solRef, { fechaFin: admin.firestore.Timestamp.fromDate(new Date(`${actual.fecha}T16:00:00Z`)) });
        } else if (actual.tipo === "indefinido") {
          tx.update(solRef, { esIndefinido: true, tipoDuracion: "INDEFINIDO", fechaFin: null });
        } else {
          const vigentes = actual.dias.filter((d) => d >= hoy);
          if (!vigentes.length) throw new HttpsError("failed-precondition", "Los días propuestos ya pasaron.");
          tx.update(solRef, { diasPlanificados: [...new Set([...(sol.diasPlanificados || []), ...vigentes])].sort() });
        }
      }
      siguiente = { ...actual, estado: acepta ? "aceptada" : "rechazada", respondidoUid: uid, respondidoMs: Date.now() };
    }
    tx.set(ref, siguiente);
    tx.set(ref.collection("eventos").doc(nuevoMovimientoId()), siguiente);
    return { receptor: uid === sol.representanteUid ? sol.cuidadorUid : sol.representanteUid, extension: siguiente };
  });
  const titulos = { propuesta: "Propuesta de extensión de contrato", aceptada: "Extensión de contrato aceptada",
    rechazada: "Extensión de contrato rechazada" };
  await notificar(r.receptor, "horario_contrato", uid, {
    titulo: titulos[r.extension.estado], texto: "Revisa la extensión desde el contrato.", solicitudId, abrirTermino: "true"
  });
  return r;
}


// ---------------- Período de prueba ----------------
// Se define al crear la solicitud (periodoPrueba) y parte cuando el cuidador acepta sus condiciones.
// Se mide en turnos REALIZADOS: un día sin turno o un turno que no se hizo no cuenta.
// A diferencia del contrato: cualquiera de las partes la cancela sin acuerdo de la otra, termina sola al
// completar sus turnos, avisa antes y el representante puede confirmar al cuidador en cualquier momento.
const PRUEBA_MIN_TURNOS = 3;
const PRUEBA_MAX_TURNOS = 78; // equivalente a 3 meses con 6 días por semana
const PRUEBA_HORIZONTE_DIAS = 92;
const CAUSALES_PRUEBA_REP = ["no_cumple_expectativas", "no_requerido", "motivo_representante"];
const CAUSALES_PRUEBA_CUI = ["motivo_cuidador"];
const ACCIONES_PRUEBA = [
  "aceptar_prueba", "rechazar_prueba", "cancelar_prueba", "confirmar_prueba",
  "proponer_extension_prueba", "responder_extension_prueba"
];
const TURNO_NO_REALIZADO = ["rechazado", "anulado"];

function configPrueba(sol) {
  const c = sol?.periodoPrueba;
  if (!c || c.activo !== true) return null;
  const cantidad = Number(c.cantidad);
  if (!Number.isInteger(cantidad) || cantidad < PRUEBA_MIN_TURNOS || cantidad > PRUEBA_MAX_TURNOS) return null;
  return { cantidad, etiqueta: typeof c.etiqueta === "string" ? c.etiqueta.slice(0, 40) : "" };
}

function fechaInicioContrato(sol) {
  const valor = sol.fechaInicio;
  const inicio = typeof valor === "string" && /^\d{4}-\d{2}-\d{2}T/.test(valor)
    ? new Date(valor) : valor?.toDate?.() || valor;
  if (!(inicio instanceof Date) || !Number.isFinite(inicio.getTime())) return null;
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "America/Santiago", year: "numeric", month: "2-digit", day: "2-digit"
  }).format(inicio);
}

function horaValida(hora) {
  return typeof hora === "string" && /^([01]\d|2[0-3]):[0-5]\d$/.test(hora);
}

function diaSemanaIso(fecha) {
  return ((fechaCalendario(fecha).getUTCDay() + 6) % 7) + 1; // 1 = lunes ... 7 = domingo
}

// Fechas de los turnos de prueba ya realizados (cerrados por el cuidador), en orden.
function fechasRealizadas(turnosSnap, inicio) {
  return turnosSnap.docs.map((d) => d.data())
    .filter((t) => t.fecha && t.fecha >= inicio && !TURNO_NO_REALIZADO.includes(t.estado))
    .map((t) => t.fecha).sort();
}

// Fecha estimada del último turno de prueba según la agenda aceptada (null si la agenda no alcanza).
function estimarFinPrueba(horario, hoy, realizadas, restantes) {
  if (restantes <= 0) return realizadas[realizadas.length - 1] || null;
  const hechas = new Set(realizadas);
  const futuras = Object.keys(horario?.turnos || {}).filter((d) => d >= hoy && !hechas.has(d)).sort();
  return futuras.length >= restantes ? futuras[restantes - 1] : null;
}

function turnosProximaSemana(sol, horario, hoy) {
  const hasta = fechaDesplazada(hoy, 6);
  const enAgenda = Object.keys(horario?.turnos || {}).filter((d) => d >= hoy && d <= hasta).length;
  if (enAgenda) return enAgenda;
  if (Array.isArray(sol.patronSemanal?.diasSemana) && sol.patronSemanal.diasSemana.length) {
    return sol.patronSemanal.diasSemana.length;
  }
  return (sol.diasPlanificados || []).filter((d) => d >= hoy && d <= hasta).length;
}

// Rehace la agenda futura con el nuevo patrón acordado (desde mañana); respeta feriados sin atención.
function agendaConPatron(turnosActuales, sol, patron, desde, hasta) {
  const turnos = { ...turnosActuales };
  const muestra = Object.values(turnos).find((t) => t && t.frecuencia) || {};
  const frecuencia = muestra.frecuencia || "turno";
  for (const dia of Object.keys(turnos)) if (dia >= desde) delete turnos[dia];
  for (let dia = desde; dia <= hasta; dia = fechaDesplazada(dia, 1)) {
    if (!patron.diasSemana.includes(diaSemanaIso(dia))) continue;
    if (sol.configuracionFeriados?.[dia]?.estadoAtencion === "NO_TRABAJA") continue;
    turnos[dia] = { dia, entrada: patron.horaEntrada, salida: patron.horaSalida, frecuencia, tarifaHora: Number(sol.tarifaHora) };
  }
  return turnos;
}

async function gestionarPrueba(uid, solicitudId, datos) {
  const solRef = db().collection("solicitudes").doc(solicitudId);
  const termRef = terminoRef(solRef);
  const horarioRef = db().collection("horarios_contrato").doc(solicitudId);
  const hoy = fechaHoyCL();
  const motivo = typeof datos.motivo === "string" ? datos.motivo.trim() : "";
  const r = await db().runTransaction(async (tx) => {
    const sol = (await tx.get(solRef)).data();
    if (!sol || !sol.cuidadorUid || ![sol.representanteUid, sol.cuidadorUid].includes(uid)) {
      throw new HttpsError("permission-denied", "Solo las partes pueden gestionar el período de prueba.");
    }
    const config = configPrueba(sol);
    if (!config) throw new HttpsError("failed-precondition", "Este contrato no tiene período de prueba.");
    if (sol.estado !== "cerrada") throw new HttpsError("failed-precondition", "El contrato ya no está activo.");
    const esRep = uid === sol.representanteUid;
    const receptor = esRep ? sol.cuidadorUid : sol.representanteUid;
    const prueba = sol.prueba || null;
    const horario = (await tx.get(horarioRef)).data();
    const jornada = (await tx.get(db().collection("turnos_en_curso").doc(solicitudId))).data();
    const termino = (await tx.get(termRef)).data();
    const postulaciones = datos.accion === "rechazar_prueba"
      ? await tx.get(db().collection("postulaciones").where("solicitudId", "==", solicitudId)) : null;
    const evento = (detalle) => tx.set(solRef.collection("prueba_eventos").doc(nuevoMovimientoId()), {
      ...detalle, accion: datos.accion, autorUid: uid, ms: Date.now()
    });
    const enCurso = () => {
      if (prueba?.estado !== "en_curso") {
        throw new HttpsError("failed-precondition", "El período de prueba no está en curso.");
      }
    };
    const finContrato = fechaFinContrato(sol);

    if (datos.accion === "aceptar_prueba" || datos.accion === "rechazar_prueba") {
      if (esRep) throw new HttpsError("permission-denied", "Solo el cuidador responde las condiciones de la prueba.");
      if (prueba) throw new HttpsError("failed-precondition", "Las condiciones de la prueba ya fueron respondidas.");
      if (datos.accion === "rechazar_prueba") {
        if (motivo.length < 5 || motivo.length > 300) {
          throw new HttpsError("invalid-argument", "Indica por qué no aceptas las condiciones (5 a 300 caracteres).");
        }
        // Aún no hubo turnos: la solicitud vuelve a quedar abierta para otros cuidadores.
        tx.update(solRef, {
          estado: "abierta", cuidadorUid: null, cuidadorNombre: "", cuidadorFoto: "", aceptadoAt: null
        });
        if (horario) tx.delete(horarioRef);
        postulaciones.docs.filter((d) => d.get("cuidadorUid") === uid)
          .forEach((d) => tx.update(d.ref, { estado: "rechazada", motivoRechazo: motivo }));
        evento({ motivo });
        return { receptor, titulo: "Período de prueba rechazado",
          texto: `${sol.cuidadorNombre || "El cuidador"} no aceptó las condiciones de prueba. Tu solicitud volvió a quedar abierta.` };
      }
      const siguiente = crearPruebaAceptada(sol, horario, config, hoy, datos.finEstimado);
      tx.update(solRef, { prueba: siguiente });
      evento({ prueba: siguiente });
      return { receptor, titulo: "Período de prueba aceptado",
        texto: `${sol.cuidadorNombre || "El cuidador"} aceptó el período de prueba de ${config.cantidad} turnos.` };
    }

    if (datos.accion === "cancelar_prueba") {
      enCurso();
      if (prueba.cancelacion) throw new HttpsError("failed-precondition", "La cancelación de la prueba ya está registrada.");
      if (["acordado", "inmediato"].includes(termino?.estado)) {
        throw new HttpsError("failed-precondition", "El contrato ya tiene un término acordado.");
      }
      const causal = datos.causal;
      if (!(esRep ? CAUSALES_PRUEBA_REP : CAUSALES_PRUEBA_CUI).includes(causal)) {
        throw new HttpsError("invalid-argument", "Causal de cancelación inválida.");
      }
      const requiereMotivo = causal.startsWith("motivo_");
      if ((requiereMotivo && motivo.length < 5) || motivo.length > 300) {
        throw new HttpsError("invalid-argument", "Describe el motivo de la cancelación (5 a 300 caracteres).");
      }
      let fecha = null;
      let estado = null;
      if (datos.momento === "al_terminar_turno") {
        estado = jornada && !jornada.cerradoMs ? "acordado" : "inmediato";
        fecha = jornada && !jornada.cerradoMs ? jornada.fecha : hoy;
      } else if (datos.momento === "fecha") {
        fecha = datos.fecha;
        if (!fechaCalendario(fecha) || fecha < hoy || (finContrato && fecha > finContrato)) {
          throw new HttpsError("invalid-argument", "La fecha debe ser desde hoy y dentro del contrato.");
        }
        estado = "acordado";
      } else if (datos.momento !== "fin_periodo") {
        throw new HttpsError("invalid-argument", "Indica cuándo se hace efectiva la cancelación.");
      }
      // "Al final del período": termina al cerrar el último turno de prueba (no hace falta fijar fecha).
      const cancelacion = { causal, momento: datos.momento, fecha: fecha || "", motivo, autorUid: uid, ms: Date.now() };
      if (estado) {
        const nuevoTermino = {
          id: nuevoMovimientoId(), estado, fecha, motivo: motivo || causal, causal: "prueba_cancelada",
          causalPrueba: causal, autorUid: uid, creadoMs: Date.now()
        };
        tx.set(termRef, nuevoTermino);
        tx.set(termRef.collection("eventos").doc(nuevoMovimientoId()), nuevoTermino);
      }
      tx.update(solRef, { prueba: { ...prueba, cancelacion, extension: null } });
      evento({ cancelacion });
      return { receptor, cerrarAhora: estado === "inmediato", titulo: "Período de prueba cancelado",
        texto: estado === "inmediato" ? "La otra parte canceló el período de prueba. El contrato terminó hoy." :
          fecha ? `La otra parte canceló el período de prueba. El contrato termina el ${fecha}.` :
            "La otra parte canceló el período de prueba. El contrato termina al cerrar el último turno de prueba." };
    }

    if (datos.accion === "confirmar_prueba") {
      if (!esRep) throw new HttpsError("permission-denied", "Solo el representante confirma al cuidador.");
      enCurso();
      if (prueba.cancelacion && prueba.cancelacion.autorUid !== uid) {
        throw new HttpsError("failed-precondition", "El cuidador ya pidió terminar la prueba.");
      }
      if (prueba.cancelacion && termino?.causal === "prueba_cancelada" && ["acordado", "inmediato"].includes(termino.estado)) {
        tx.set(termRef, { ...termino, estado: "anulado", anuladoMs: Date.now() });
      }
      const siguiente = { ...prueba, estado: "superada", confirmadaMs: Date.now(), cancelacion: null, extension: null };
      tx.update(solRef, { prueba: siguiente });
      evento({});
      return { receptor, titulo: "¡Período de prueba superado!",
        texto: `${sol.representanteNombre || "El representante"} te confirmó como cuidador. El contrato sigue según lo pactado.` };
    }

    if (datos.accion === "proponer_extension_prueba") {
      if (!esRep) throw new HttpsError("permission-denied", "Solo el representante puede proponer una extensión de prueba.");
      enCurso();
      if (prueba.cancelacion) throw new HttpsError("failed-precondition", "La prueba tiene una cancelación registrada.");
      if (prueba.extension?.estado === "propuesta") {
        throw new HttpsError("failed-precondition", "Ya hay una extensión de prueba pendiente.");
      }
      const tipo = sol.esIndefinido ? "INDEFINIDO" : (sol.tipoDuracion || "TEMPORAL_CORTO");
      let turnos = Number(datos.turnos);
      let patron = null;
      let diasExtra = [];
      if (datos.patron) {
        if (tipo === "TEMPORAL_CORTO") throw new HttpsError("invalid-argument", "Los contratos eventuales se extienden con días.");
        const diasSemana = Array.isArray(datos.patron.diasSemana) ? [...new Set(datos.patron.diasSemana.map(Number))] : [];
        const { horaEntrada, horaSalida } = datos.patron;
        if (!diasSemana.length || diasSemana.length > 6 || diasSemana.some((d) => !Number.isInteger(d) || d < 1 || d > 7) ||
            !horaValida(horaEntrada) || !horaValida(horaSalida) || horaSalida <= horaEntrada) {
          throw new HttpsError("invalid-argument", "El nuevo horario necesita de 1 a 6 días y una salida posterior a la entrada.");
        }
        patron = { diasSemana: diasSemana.sort(), horaEntrada, horaSalida };
      }
      if (tipo === "TEMPORAL_CORTO") {
        diasExtra = Array.isArray(datos.diasExtra) ? [...new Set(datos.diasExtra)].sort() : [];
        const existentes = new Set(sol.diasPlanificados || []);
        if (!diasExtra.length || diasExtra.some((d) => !fechaCalendario(d) || d < hoy || existentes.has(d) ||
            d > fechaDesplazada(hoy, PRUEBA_HORIZONTE_DIAS * 2))) {
          throw new HttpsError("invalid-argument", "Elige los días adicionales de la extensión.");
        }
        const porSemana = {};
        for (const d of [...existentes, ...diasExtra]) {
          const semana = periodoCalendario(d, "semana").desde;
          porSemana[semana] = (porSemana[semana] || 0) + 1;
        }
        if (Object.values(porSemana).some((n) => n > 6)) {
          throw new HttpsError("invalid-argument", "Máximo 6 días de trabajo por semana (1 día de descanso obligatorio).");
        }
        turnos = diasExtra.length;
      }
      if (!Number.isInteger(turnos) || turnos < PRUEBA_MIN_TURNOS || turnos > PRUEBA_MAX_TURNOS) {
        throw new HttpsError("invalid-argument", "La extensión debe ser de 3 turnos a 3 meses.");
      }
      const finEstimado = fechaCalendario(datos.finEstimado) && datos.finEstimado >= hoy &&
        datos.finEstimado <= fechaDesplazada(hoy, PRUEBA_HORIZONTE_DIAS * 2) ? datos.finEstimado : null;
      const extension = {
        id: nuevoMovimientoId(), estado: "propuesta", turnos, finEstimado, patron, diasExtra,
        etiqueta: typeof datos.etiqueta === "string" ? datos.etiqueta.slice(0, 40) : "",
        motivo: motivo.slice(0, 300), autorUid: uid, creadoMs: Date.now()
      };
      tx.update(solRef, { prueba: { ...prueba, extension } });
      evento({ extension });
      return { receptor, titulo: "Propuesta de extensión del período de prueba",
        texto: `Se propone extender la prueba en ${turnos} turnos${patron ? " con un nuevo horario" : ""}.` };
    }

    if (datos.accion === "responder_extension_prueba") {
      enCurso();
      const ext = prueba.extension;
      if (ext?.estado !== "propuesta" || ext.autorUid === uid || ext.id !== datos.propuestaId) {
        throw new HttpsError("failed-precondition", "Revisa la propuesta vigente de la otra parte.");
      }
      const acepta = datos.acepta === true;
      let siguiente = { ...prueba, extension: { ...ext, estado: acepta ? "aceptada" : "rechazada", respondidoMs: Date.now() } };
      if (acepta) {
        const cambios = {};
        // Extender la prueba extiende el contrato hasta la misma fecha si hiciera falta.
        const finNuevo = [ext.finEstimado, ...(ext.diasExtra || [])].filter(Boolean).sort().pop() || null;
        if (finContrato && finNuevo && finNuevo > finContrato) {
          cambios.fechaFin = admin.firestore.Timestamp.fromDate(new Date(`${finNuevo}T16:00:00Z`));
        }
        let turnosAgenda = horario ? { ...(horario.turnos || {}) } : null;
        if (ext.patron) {
          cambios.patronSemanal = { ...(sol.patronSemanal || {}), ...ext.patron };
          cambios.horarioStr = `De ${ext.patron.horaEntrada} a ${ext.patron.horaSalida}`;
          if (turnosAgenda) {
            // La agenda futura se ajusta sola al nuevo horario (ambas partes ya lo aceptaron).
            const ultimoAgenda = Object.keys(turnosAgenda).sort().pop() || hoy;
            let limite = finNuevo && finNuevo > ultimoAgenda ? finNuevo : ultimoAgenda;
            const horizonte = fechaDesplazada(hoy, PRUEBA_HORIZONTE_DIAS);
            if (limite > horizonte) limite = horizonte;
            const finVigente = cambios.fechaFin ? finNuevo : finContrato;
            if (finVigente && finVigente < limite) limite = finVigente;
            turnosAgenda = agendaConPatron(turnosAgenda, sol, ext.patron, fechaDesplazada(hoy, 1), limite);
          }
        }
        if (ext.diasExtra?.length) {
          cambios.diasPlanificados = [...new Set([...(sol.diasPlanificados || []), ...ext.diasExtra])].sort();
          if (turnosAgenda) {
            const muestra = Object.values(turnosAgenda).find((t) => t && t.entrada) || {};
            const [entrada, salida] = muestra.entrada ? [muestra.entrada, muestra.salida] :
              (String(sol.horarioStr || "").match(/\d{2}:\d{2}/g) || ["09:00", "18:00"]);
            for (const dia of ext.diasExtra) {
              turnosAgenda[dia] = { dia, entrada, salida, frecuencia: muestra.frecuencia || "turno", tarifaHora: Number(sol.tarifaHora) };
            }
          }
        }
        if (turnosAgenda) tx.update(horarioRef, { turnos: turnosAgenda, updatedAt: FieldValue.serverTimestamp() });
        siguiente = {
          ...siguiente, cantidad: Number(prueba.cantidad) + Number(ext.turnos),
          extensiones: Number(prueba.extensiones || 0) + 1, avisos: [],
          finEstimado: finNuevo || prueba.finEstimado || null
        };
        tx.update(solRef, { ...cambios, prueba: siguiente });
      } else {
        tx.update(solRef, { prueba: siguiente });
      }
      evento({ acepta });
      return { receptor, sincronizar: acepta, titulo: acepta ? "Extensión de prueba aceptada" : "Extensión de prueba rechazada",
        texto: acepta ? `El período de prueba ahora es de ${Number(prueba.cantidad) + Number(ext.turnos)} turnos.` :
          "La prueba mantiene su duración." };
    }
    throw new HttpsError("invalid-argument", "Acción de prueba inválida.");
  });
  await notificar(r.receptor, "horario_contrato", uid, {
    titulo: r.titulo, texto: r.texto, solicitudId, abrirPrueba: "true"
  });
  if (r.sincronizar) await sincronizarPrueba(solicitudId);
  if (r.cerrarAhora) await cerrarContratoSiCorresponde(solicitudId);
  return { ok: true };
}

// Recuenta los turnos de prueba realizados, estima el último y envía los avisos previos.
// Se ejecuta al cerrar cada turno, al iniciar uno y cada hora.
async function sincronizarPrueba(solicitudId, inicioTurno = false) {
  const solRef = db().collection("solicitudes").doc(solicitudId);
  const hoy = fechaHoyCL();
  const avisos = await db().runTransaction(async (tx) => {
    const sol = (await tx.get(solRef)).data();
    const prueba = sol?.prueba;
    if (sol?.estado !== "cerrada" || prueba?.estado !== "en_curso") return [];
    const horario = (await tx.get(db().collection("horarios_contrato").doc(solicitudId))).data();
    const turnosSnap = await tx.get(db().collection("turnos").where("solicitudId", "==", solicitudId));
    const realizadas = fechasRealizadas(turnosSnap, prueba.inicio);
    const cantidad = Number(prueba.cantidad);
    const realizados = Math.min(realizadas.length, cantidad);
    const restantes = cantidad - realizados;
    const ultimoTurnoPrueba = realizadas.length >= cantidad ? realizadas[cantidad - 1] : null;
    const finEstimado = estimarFinPrueba(horario, hoy, realizadas, restantes) || prueba.finEstimado || null;
    const enviados = Array.isArray(prueba.avisos) ? [...prueba.avisos] : [];
    const nuevos = [];
    const porSemana = turnosProximaSemana(sol, horario, hoy);
    if (!prueba.cancelacion && cantidad > porSemana && restantes > 1 && restantes <= porSemana && !enviados.includes("semana")) {
      nuevos.push({ clave: "semana", titulo: "El período de prueba termina pronto",
        texto: `Quedan ${restantes} turnos de prueba (alrededor de una semana). Confírmala, extiéndela o déjala terminar.` });
    }
    if (!prueba.cancelacion && restantes === 1 && !inicioTurno && !enviados.includes("proximo")) {
      nuevos.push({ clave: "proximo", titulo: "El próximo turno es el último de prueba",
        texto: "Si quieren seguir trabajando juntos, confirma o extiende la prueba antes de que termine." });
    }
    if (!prueba.cancelacion && restantes === 1 && inicioTurno && !enviados.includes("ultimo")) {
      nuevos.push({ clave: "ultimo", titulo: "Comenzó el último turno de prueba",
        texto: "Al cerrarlo, si la prueba no se confirma ni se extiende, el contrato termina." });
    }
    const cambio = realizados !== prueba.realizados || finEstimado !== prueba.finEstimado ||
      ultimoTurnoPrueba !== (prueba.ultimoTurnoPrueba || null) || nuevos.length;
    if (!cambio) return [];
    tx.update(solRef, { prueba: {
      ...prueba, realizados, finEstimado, ultimoTurnoPrueba, avisos: [...enviados, ...nuevos.map((n) => n.clave)]
    } });
    return nuevos.map((n) => ({ ...n, uids: [sol.representanteUid, sol.cuidadorUid] }));
  });
  for (const aviso of avisos) {
    await Promise.all(aviso.uids.map((uid) => notificar(uid, "horario_contrato", "", {
      titulo: aviso.titulo, texto: aviso.texto, solicitudId, abrirPrueba: "true"
    })));
  }
}

// Solo para las pruebas automatizadas del backend.
// ---------------- Acceso a la ficha de salud ----------------
// El cuidador puede leer la ficha de salud privada (y el plan de cuidados) del representante solo
// mientras tenga un contrato activo con él. Las reglas de Firestore consultan accesos_salud/{rep}_{cuidador}.
async function actualizarAccesoSalud(representanteUid, cuidadorUid) {
  if (!representanteUid || !cuidadorUid || representanteUid === cuidadorUid) return;
  const ref = db().collection("accesos_salud").doc(`${representanteUid}_${cuidadorUid}`);
  const activos = await db().collection("solicitudes")
    .where("representanteUid", "==", representanteUid)
    .where("cuidadorUid", "==", cuidadorUid)
    .where("estado", "==", "cerrada")
    .limit(1).get();
  if (activos.empty) {
    await ref.delete();
  } else {
    await ref.set({ representanteUid, cuidadorUid, solicitudId: activos.docs[0].id, actualizadoMs: Date.now() });
  }
}

async function sincronizarAccesoSaludSolicitud(antes, despues) {
  const pares = new Map();
  for (const sol of [antes, despues]) {
    if (sol?.representanteUid && sol?.cuidadorUid) pares.set(`${sol.representanteUid}_${sol.cuidadorUid}`, sol);
  }
  for (const sol of pares.values()) await actualizarAccesoSalud(sol.representanteUid, sol.cuidadorUid);
}

const FRECUENCIAS_PAGO = { SEMANAL: "Semanal", QUINCENAL: "Quincenal", MENSUAL: "Mensual", POR_TURNO: "Por turno" };

function fechaChile(valor) {
  const ms = typeof valor?.toMillis === "function" ? valor.toMillis()
    : valor?.seconds ? valor.seconds * 1000 : valor ? Date.parse(valor) : NaN;
  if (!Number.isFinite(ms)) return "-";
  return new Intl.DateTimeFormat("es-CL", {
    timeZone: "America/Santiago", day: "2-digit", month: "2-digit", year: "numeric"
  }).format(new Date(ms)).replace(/-/g, "/");
}

// Deja en el chat el registro del inicio del contrato, venga de una postulación o de una propuesta dirigida.
async function registrarInicioEnChat(solicitudId, sol) {
  if (!solicitudId || !sol?.representanteUid || !sol?.cuidadorUid) return;
  const chatId = [sol.representanteUid, sol.cuidadorUid].sort().join("_");
  // Clave fija por solicitud: si el trigger se reintenta, no se duplica el registro.
  const ref = admin.database().ref(`messages/${chatId}/inicio_${solicitudId}`);
  if ((await ref.get()).exists()) return;
  const lineas = [
    "REGISTRO DE INICIO DE CONTRATO",
    `Paciente: ${sol.nombrePaciente || "-"}`,
    `Inicio: ${fechaChile(sol.fechaInicio)}`,
    `Término: ${sol.esIndefinido || sol.tipoDuracion === "INDEFINIDO" ? "Indefinido" : fechaChile(sol.fechaFin)}`,
    `Horario: ${sol.horarioStr || "Según agenda"}`,
    `Tarifa: ${formatoCLP(Number(sol.tarifaHora) || 0)}/hr`,
    `Pago: ${FRECUENCIAS_PAGO[sol.frecuenciaPago] || sol.frecuenciaPago || "-"}`
  ];
  const prueba = sol.periodoPrueba;
  if (prueba?.activo) {
    const duracion = prueba.etiqueta && !String(prueba.etiqueta).endsWith("turnos")
      ? `${prueba.etiqueta} (${prueba.cantidad} turnos)` : `${prueba.cantidad} turnos`;
    lineas.push(`Período de prueba: ${duracion}; comienza cuando el cuidador acepta sus condiciones.`);
  }
  await ref.set({
    id: `inicio_${solicitudId}`, senderId: "system", text: lineas.join("\n"), timestamp: Date.now(), type: "text",
    metadata: { tipoRegistro: "inicio_contrato", solicitudId },
    readBy: {}
  });
}

async function procesarCambioSolicitud(solicitudId, antes, despues) {
  await sincronizarAccesoSaludSolicitud(antes, despues);
  const iniciaContrato = despues?.estado === "cerrada" && despues?.cuidadorUid &&
    (antes?.estado !== "cerrada" || antes?.cuidadorUid !== despues.cuidadorUid);
  if (iniciaContrato) {
    try {
      await registrarInicioEnChat(solicitudId, despues);
    } catch (error) {
      console.error("No se pudo registrar el inicio del contrato en el chat", solicitudId, error);
    }
  }
}

exports.sincronizarAccesoSalud = onDocumentWritten(
  { ...RUN_OPTIONS, document: "solicitudes/{solicitudId}" },
  async (event) => {
    const antes = event.data?.before?.exists ? event.data.before.data() : null;
    const despues = event.data?.after?.exists ? event.data.after.data() : null;
    await procesarCambioSolicitud(event.params?.solicitudId || despues?.id || antes?.id, antes, despues);
  }
);

exports._pruebas = { sincronizarPrueba, sincronizarAccesoSaludSolicitud };

async function revisarTerminos() {
  const activos = await db().collection("solicitudes").where("estado", "==", "cerrada").get();
  for (const doc of activos.docs) {
    try {
      await sincronizarPrueba(doc.id);
      await cerrarContratoSiCorresponde(doc.id);
      // Respaldo del trigger: también cubre contratos activos anteriores a este cambio.
      const sol = (await doc.ref.get()).data();
      await actualizarAccesoSalud(sol?.representanteUid, sol?.cuidadorUid);
    } catch (error) {
      console.error("Error al revisar término del contrato", doc.id, error);
    }
  }
}
exports.revisarTerminosContrato = onSchedule(
  { schedule: "every 60 minutes", timeZone: "America/Santiago", region: "southamerica-east1" },
  revisarTerminos
);

function crearPruebaAceptada(sol, horario, config, hoy, fechaEstimada) {
  const inicioContrato = fechaInicioContrato(sol);
  const inicio = inicioContrato && inicioContrato > hoy ? inicioContrato : hoy;
  let finEstimado = estimarFinPrueba(horario, inicio, [], config.cantidad);
  if (!finEstimado && fechaCalendario(fechaEstimada) && fechaEstimada >= inicio &&
      fechaEstimada <= fechaDesplazada(inicio, PRUEBA_HORIZONTE_DIAS)) {
    finEstimado = fechaEstimada;
  }
  return {
    estado: "en_curso", cantidad: config.cantidad, etiqueta: config.etiqueta, realizados: 0, inicio,
    finEstimado: finEstimado || null, ultimoTurnoPrueba: null, aceptadaMs: Date.now(),
    extensiones: 0, avisos: [], cancelacion: null, extension: null
  };
}

async function aceptarPropuestaServicio(uid, solicitudId, tarifaEsperada) {
  const ref = db().collection("solicitudes").doc(solicitudId);
  return db().runTransaction(async (tx) => {
    const sol = (await tx.get(ref)).data();
    if (!sol?.cuidadorUid || ![sol.representanteUid, sol.cuidadorUid].includes(uid)) {
      throw new HttpsError("permission-denied", "Solo las partes de una propuesta dirigida pueden aceptarla.");
    }
    if (sol.estado === "cerrada" && sol.estadoAcuerdo === "acordado") {
      return { aceptada: true, estado: sol.estado };
    }
    if (sol.estado !== "abierta" || sol.estadoAcuerdo !== "negociando") {
      throw new HttpsError("failed-precondition", "Esta propuesta ya no está pendiente de aceptación.");
    }
    const tarifa = sol.tarifaHora;
    if (tarifaEsperada != null && tarifaEsperada !== tarifa) {
      throw new HttpsError("failed-precondition", "La tarifa cambió. Revisa la propuesta actual antes de aceptar.");
    }
    if (!Number.isSafeInteger(tarifa) || tarifa <= 0) {
      throw new HttpsError("failed-precondition", "La propuesta no tiene una tarifa válida.");
    }

    const esRepresentante = uid === sol.representanteUid;
    const esOfertaInicial = !sol.acuerdoAceptadoRepresentante && !sol.acuerdoAceptadoCuidador;
    const representanteAcepta = esRepresentante || sol.acuerdoAceptadoRepresentante === true || esOfertaInicial;
    const cuidadorAcepta = !esRepresentante || sol.acuerdoAceptadoCuidador === true;
    const cambios = {
      acuerdoAceptadoRepresentante: representanteAcepta,
      acuerdoAceptadoCuidador: cuidadorAcepta
    };
    if (representanteAcepta && cuidadorAcepta) {
      const config = configPrueba(sol);
      if (config && !sol.prueba) {
        const horario = (await tx.get(db().collection("horarios_contrato").doc(solicitudId))).data();
        cambios.prueba = crearPruebaAceptada(sol, horario, config, fechaHoyCL());
        tx.set(ref.collection("prueba_eventos").doc(nuevoMovimientoId()), {
          accion: "aceptar_prueba", autorUid: sol.cuidadorUid, ms: Date.now(), prueba: cambios.prueba
        });
      }
      Object.assign(cambios, {
        estado: "cerrada",
        estadoAcuerdo: "acordado",
        propuestaPrecio: tarifa,
        aceptadoAt: admin.firestore.FieldValue.serverTimestamp()
      });
    }
    tx.update(ref, cambios);
    return { aceptada: true, estado: cambios.estado || sol.estado };
  });
}

exports.iniciarCobroTurno = onCall({ ...RUN_OPTIONS, enforceAppCheck: true }, async (req) => {
  const uid = requireAuth(req);
  const d = req.data || {};
  const solicitudId = String(d.solicitudId || "");
  if (!solicitudId || solicitudId.includes("/")) throw new HttpsError("invalid-argument", "Falta el contrato.");
  if (d.accion) {
    if (["consultar_termino", "proponer_termino", "aceptar_termino", "revisar_termino"].includes(d.accion)) {
      return gestionarTerminoContrato(uid, solicitudId, d);
    }
    if (d.accion === "aceptar_propuesta") return aceptarPropuestaServicio(uid, solicitudId, d.tarifaEsperada);
    if (d.accion === "terminar_inmediato") return terminarInmediato(uid, solicitudId, d);
    if (ACCIONES_PRUEBA.includes(d.accion)) return gestionarPrueba(uid, solicitudId, d);
    if (d.accion === "calificar_servicio") return calificarServicio(uid, solicitudId, d);
    if (["proponer_extension", "responder_extension"].includes(d.accion)) return gestionarExtension(uid, solicitudId, d);
    if (d.accion === "detalle_dia") return detalleDiaTurno(uid, solicitudId, d.fecha);
    if (["responder_cambio_dia", "proponer_cambio_horario"].includes(d.accion)) return gestionarCambioHorario(uid, solicitudId, d);
    if (["proponer_horario", "responder_horario"].includes(d.accion)) return gestionarHorario(uid, solicitudId, d);
    if (!["consultar", "iniciar", "cerrar"].includes(d.accion)) {
      throw new HttpsError("invalid-argument", "Acción de turno inválida.");
    }
    return registrarTurno(uid, solicitudId, d);
  }

  const solRef = db().collection("solicitudes").doc(solicitudId);
  const resultado = await db().runTransaction(async (tx) => {
    const solSnap = await tx.get(solRef);
    const sol = solSnap.data();
    if (!solSnap.exists || sol.estado !== "cerrada" || sol.cuidadorUid !== uid) {
      throw new HttpsError("failed-precondition", "No existe un servicio activo que te vincule con este representante.");
    }
    const jornada = (await tx.get(db().collection("turnos_en_curso").doc(solicitudId))).data();
    const horario = await tx.get(db().collection("horarios_contrato").doc(solicitudId));
    if (jornada || sol.diasPlanificados?.length || horario.exists) {
      throw new HttpsError("failed-precondition", "Finaliza el turno programado desde la pantalla del contrato.");
    }
    if (sol.estadoAcuerdo && sol.estadoAcuerdo !== "acordado") {
      throw new HttpsError("failed-precondition", "Hay un acuerdo pendiente entre ambas partes. Resuélvelo antes de iniciar un turno.");
    }
    const tarifa = Number(sol.tarifaHora || 0);
    if (!tarifa || tarifa <= 0) {
      throw new HttpsError("failed-precondition", "El contrato no tiene una tarifa horaria definida.");
    }

    let horas = d.horas != null ? Number(d.horas) : NaN;
    if (!Number.isFinite(horas) || horas <= 0 || horas > 1000 || Math.round(horas * 10) !== horas * 10) {
      const calc = horasDesdeHorario(sol.horarioStr || "");
      if (calc == null) throw new HttpsError("invalid-argument", "Las horas del turno no son válidas.");
      horas = calc;
    }

    const fecha = fechaHoyCL();
    const monto = Math.round(tarifa * horas);
    const bill = await leerBilletera(tx, sol.representanteUid);
    const saldoRep = bill.saldo;

    const existentes = await db().collection("turnos").where("solicitudId", "==", solicitudId).get();
    if (existentes.docs.some((doc) => doc.data().fecha === fecha && doc.data().estado === "pagado")) {
      throw new HttpsError("failed-precondition", "El turno de hoy ya fue pagado.");
    }
    const activoHoy = existentes.docs.find((doc) => {
      const t = doc.data();
      return t.fecha === fecha && !["pagado", "rechazado"].includes(t.estado);
    });
    if (activoHoy) {
      const existente = activoHoy.data();
      if (existente.cuidadorUid !== uid) {
        throw new HttpsError("already-exists", "Ya existe un turno iniciado para hoy.");
      }
      const turnoId = existente.id;
      tx.update(db().collection("turnos").doc(turnoId), {
        horasTrabajadas: horas,
        tarifaUsada: tarifa,
        montoCalculado: monto,
        comentario: String(d.comentario || "").slice(0, 300),
        saldoSuficiente: saldoRep >= monto,
        updatedAt: FieldValue.serverTimestamp()
      });
      tx.update(db().collection("cobros").doc(turnoId), {
        horas, monto, tarifaHora: tarifa,
        comentario: String(d.comentario || "").slice(0, 300),
        saldoSuficiente: saldoRep >= monto,
        updatedAt: FieldValue.serverTimestamp()
      });
      return { turnoId, representanteUid: sol.representanteUid, monto, saldoSuficiente: saldoRep >= monto };
    }

    const turnoRef = db().collection("turnos").doc();
    const turnoId = turnoRef.id;
    const estado = "pendiente_confirmacion_rep";
    const base = {
      id: turnoId, solicitudId,
      cuidadorUid: uid, cuidadorNombre: String(sol.cuidadorNombre || ""),
      representanteUid: sol.representanteUid, representanteNombre: String(sol.representanteNombre || ""),
      nombrePaciente: String(sol.nombrePaciente || ""),
      fecha, horasTrabajadas: horas, tarifaUsada: tarifa, montoCalculado: monto,
      comentario: String(d.comentario || "").slice(0, 300),
      estado, saldoSuficiente: saldoRep >= monto,
      createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp()
    };
    tx.set(turnoRef, {
      ...base,
      confirmaciones: {}, propuestaTarifa: null, propuestaPor: "",
      observaciones: {}, registroInformeId: ""
    });
    tx.set(db().collection("cobros").doc(turnoId), {
      id: turnoId, solicitudId, turnoId,
      cuidadorUid: uid, cuidadorNombre: String(sol.cuidadorNombre || ""),
      representanteUid: sol.representanteUid, representanteNombre: String(sol.representanteNombre || ""),
      nombrePaciente: String(sol.nombrePaciente || ""),
      tarifaHora: tarifa, horas, monto,
      comentario: String(d.comentario || "").slice(0, 300),
      estado, saldoSuficiente: saldoRep >= monto,
      createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp()
    });
    tx.update(solRef, { cobroEstado: estado });
    return { turnoId, representanteUid: sol.representanteUid, monto, saldoSuficiente: base.saldoSuficiente };
  });

  await notificar(resultado.representanteUid, "cobro_recibido", uid, {
    titulo: "Nuevo cobro pendiente",
    texto: `Tu cuidador solicitó el pago de ${formatoCLP(resultado.monto)}.`,
    cobroId: resultado.turnoId, solicitudId, turnoId: resultado.turnoId
  });
  return {
    cobroId: resultado.turnoId,
    turnoId: resultado.turnoId,
    estado: "pendiente_confirmacion_rep",
    saldoSuficiente: resultado.saldoSuficiente
  };
});

function fechaCalendario(fecha) {
  if (typeof fecha !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(fecha)) return null;
  const dia = new Date(`${fecha}T00:00:00Z`);
  return Number.isFinite(dia.getTime()) && dia.toISOString().slice(0, 10) === fecha ? dia : null;
}

function periodoCalendario(fecha, tipo) {
  const inicio = fechaCalendario(fecha);
  const fin = new Date(inicio);
  if (tipo === "semana") {
    inicio.setUTCDate(inicio.getUTCDate() - (inicio.getUTCDay() + 6) % 7);
    fin.setTime(inicio.getTime());
    fin.setUTCDate(fin.getUTCDate() + 7);
  } else if (tipo === "mes") {
    inicio.setUTCDate(1);
    fin.setTime(inicio.getTime());
    fin.setUTCMonth(fin.getUTCMonth() + 1);
  } else {
    fin.setUTCDate(fin.getUTCDate() + 1);
  }
  return { desde: inicio.toISOString().slice(0, 10), hasta: fin.toISOString().slice(0, 10) };
}

function combinarHorario(actual, propuesta, hoy, diaMarcado) {
  const turnos = { ...actual };
  for (const dia of Object.keys(turnos)) {
    if (dia >= hoy && dia >= propuesta.desde && dia < propuesta.hasta && dia !== diaMarcado) delete turnos[dia];
  }
  for (const turno of propuesta.turnos) {
    if (turno.dia !== diaMarcado) turnos[turno.dia] = turno;
  }
  const semanasAfectadas = new Set(propuesta.turnos.map(({ dia }) => periodoCalendario(dia, "semana").desde));
  for (const semana of semanasAfectadas) {
    const { hasta } = periodoCalendario(semana, "semana");
    if (Object.keys(turnos).filter((dia) => dia >= semana && dia < hasta).length > 6) {
      throw new HttpsError("failed-precondition", `Deja al menos un día libre en la semana del ${semana}.`);
    }
  }
  return turnos;
}

async function gestionarHorario(uid, solicitudId, datos) {
  const solRef = db().collection("solicitudes").doc(solicitudId);
  const horarioRef = db().collection("horarios_contrato").doc(solicitudId);
  const jornadaRef = db().collection("turnos_en_curso").doc(solicitudId);
  const hoy = fechaHoyCL();
  const resultado = await db().runTransaction(async (tx) => {
    const sol = (await tx.get(solRef)).data();
    const horario = (await tx.get(horarioRef)).data() || {};
    const jornada = (await tx.get(jornadaRef)).data();
    if (!sol || sol.estado !== "cerrada" || !sol.cuidadorUid || sol.cuidadorUid === sol.representanteUid ||
        (sol.estadoAcuerdo && sol.estadoAcuerdo !== "acordado")) {
      throw new HttpsError("failed-precondition", "El contrato debe estar aceptado y activo.");
    }
    const proponiendo = datos.accion === "proponer_horario";
    if (uid !== (proponiendo ? sol.representanteUid : sol.cuidadorUid)) {
      throw new HttpsError("permission-denied", "Esta acción no te corresponde.");
    }
    let turnos = { ...(horario.turnos || {}) };
    let propuesta;
    if (proponiendo) {
      const { alcance, fecha, frecuencia } = datos;
      const tarifaHora = Number(sol.tarifaHora);
      if (!fechaCalendario(fecha) || !["semana", "mes"].includes(alcance) ||
          !["dia", "semana", "mes", "turno"].includes(frecuencia) ||
          !Number.isSafeInteger(tarifaHora) || tarifaHora <= 0 ||
          !Array.isArray(datos.turnos) || !datos.turnos.length || datos.turnos.length > 31) {
        throw new HttpsError("invalid-argument", "Selecciona un período, una frecuencia de pago y al menos un turno.");
      }
      const periodo = periodoCalendario(fecha, alcance);
      const limite = new Date(fechaCalendario(hoy).getTime() + 366 * 86400000).toISOString().slice(0, 10);
      const fechas = new Set();
      const horaValida = /^(?:[01]\d|2[0-3]):[0-5]\d$/;
      const propuestos = datos.turnos.map((turno) => {
        const { dia, entrada, salida } = turno || {};
        if (!fechaCalendario(dia) || dia < hoy || dia > limite || dia < periodo.desde || dia >= periodo.hasta ||
            fechas.has(dia) || typeof entrada !== "string" || typeof salida !== "string" ||
            !horaValida.test(entrada) || !horaValida.test(salida) || entrada === salida) {
          throw new HttpsError("invalid-argument", "Revisa las fechas y horas. Usa un turno por día y conserva los turnos ya marcados.");
        }
        fechas.add(dia);
        if (dia === jornada?.fecha) {
          const vigente = turnos[dia];
          if (entrada !== vigente?.entrada || salida !== vigente?.salida) {
            throw new HttpsError("failed-precondition", "El horario de un turno ya marcado no se puede cambiar.");
          }
          return vigente;
        }
        return { dia, entrada, salida, frecuencia, tarifaHora };
      }).sort((a, b) => a.dia.localeCompare(b.dia));
      propuesta = { id: nuevoMovimientoId(), alcance, frecuencia, tarifaHora, estado: "pendiente", ...periodo, turnos: propuestos };
      combinarHorario(turnos, propuesta, hoy, jornada?.fecha);
    } else {
      if (typeof datos.acepta !== "boolean" || horario.propuesta?.estado !== "pendiente" ||
          horario.propuesta.id !== datos.propuestaId) {
        throw new HttpsError("failed-precondition", "Revisa la propuesta vigente antes de responder.");
      }
      propuesta = { ...horario.propuesta, estado: datos.acepta ? "aceptada" : "rechazada" };
      if (datos.acepta) {
        if (propuesta.turnos.some((turno) => turno.dia < hoy || (turno.dia === jornada?.fecha &&
            (turno.entrada !== turnos[turno.dia]?.entrada || turno.salida !== turnos[turno.dia]?.salida)))) {
          throw new HttpsError("failed-precondition", "La propuesta incluye un turno vencido o ya iniciado. Pide un horario actualizado.");
        }
        turnos = combinarHorario(turnos, propuesta, hoy, jornada?.fecha);
      }
    }
    const caducidad = new Date(fechaCalendario(hoy).getTime() - 90 * 86400000).toISOString().slice(0, 10);
    for (const dia of Object.keys(turnos)) if (dia < caducidad) delete turnos[dia];
    tx.set(horarioRef, {
      representanteUid: sol.representanteUid, cuidadorUid: sol.cuidadorUid, turnos, propuesta,
      updatedAt: FieldValue.serverTimestamp()
    });
    return { estado: propuesta.estado, receptor: proponiendo ? sol.cuidadorUid : sol.representanteUid };
  });
  await notificar(resultado.receptor, "horario_contrato", uid, {
    titulo: "Horario del contrato",
    texto: "Abre la solicitud contratada para revisar el horario y la frecuencia de pago.",
    solicitudId
  });
  return { estado: resultado.estado };
}

function minutoLocalTurno(ms) {
  const partes = new Intl.DateTimeFormat("en-GB", {
    timeZone: "America/Santiago", hour: "2-digit", minute: "2-digit", hourCycle: "h23"
  }).formatToParts(new Date(ms));
  return Number(partes.find((p) => p.type === "hour").value) * 60 +
    Number(partes.find((p) => p.type === "minute").value);
}

function turnoVencido(turno, ms) {
  if (!horaValida(turno.entrada) || !horaValida(turno.salida) || turno.salida <= turno.entrada) return false;
  const [hora, minuto] = turno.salida.split(":").map(Number);
  return minutoLocalTurno(ms) >= hora * 60 + minuto;
}

function plantillaVigente(doc, fecha) {
  const datos = doc.data();
  return { id: doc.id, datos: datos.vigenteDesde > fecha ? datos.versionAnterior : datos };
}

function tareaProgramadaPara(tarea, fecha) {
  if (!tarea) return false;
  if (tarea.activa === false) return false;
  const dia = new Date(`${fecha}T00:00:00Z`);
  const dias = Array.isArray(tarea.diasSeleccionados) ? tarea.diasSeleccionados : [];
  const meses = Array.isArray(tarea.mesesSeleccionados) ? tarea.mesesSeleccionados : [];
  if (tarea.frecuencia === "UNA_VEZ") return tarea.fechaEspecifica === fecha;
  if (tarea.frecuencia === "SEMANAL") return dias.includes(dia.getUTCDay() || 7);
  if (tarea.frecuencia === "MENSUAL") {
    return dias.includes(dia.getUTCDate()) && (!meses.length || meses.includes(dia.getUTCMonth() + 1));
  }
  return true;
}

async function gestionarCambioHorario(uid, solicitudId, datos) {
  const proponiendo = datos.accion === "proponer_cambio_horario";
  const cerrando = datos.cerrarHilo === true;
  const motivo = typeof datos.motivoRespuesta === "string" ? datos.motivoRespuesta.trim() : "";
  if (!proponiendo && (typeof datos.acepta !== "boolean" || typeof datos.modificacionId !== "string")) {
    throw new HttpsError("invalid-argument", "Selecciona una propuesta válida.");
  }
  if (!proponiendo && !datos.acepta && (motivo.length < 5 || motivo.length > 250)) {
    throw new HttpsError("invalid-argument", "Escribe un motivo de 5 a 250 caracteres.");
  }
  const nueva = proponiendo ? validarPropuestaHorario(datos.propuesta) : null;
  const solRef = db().collection("solicitudes").doc(solicitudId);
  const horarioRef = db().collection("horarios_contrato").doc(solicitudId);
  const jornadaRef = db().collection("turnos_en_curso").doc(solicitudId);
  const respuesta = await db().runTransaction(async (tx) => {
    const sol = (await tx.get(solRef)).data();
    if (!sol || sol.estado !== "cerrada" || ![sol.representanteUid, sol.cuidadorUid].includes(uid)) {
      throw new HttpsError("permission-denied", "La propuesta pertenece a otro contrato.");
    }
    const historialRef = solRef.collection("cambios_horario").doc("historial");
    const historial = (await tx.get(historialRef)).data();
    const cambios = historial?.modificaciones || sol.modificaciones || [];
    const guardarCambios = (modificaciones) => {
      tx.set(historialRef, { modificaciones });
      const resumen = modificaciones.map(({
        motivo: _motivo, motivoRespuesta: _motivoRespuesta, motivoCierre: _motivoCierre, ...mod
      }) => mod);
      tx.update(solRef, { modificaciones: resumen });
    };
    const receptor = uid === sol.representanteUid ? sol.cuidadorUid : sol.representanteUid;
    if (!receptor) throw new HttpsError("failed-precondition", "El contrato aún no tiene contraparte.");
    const id = nueva ? nueva.parentId : datos.modificacionId;
    const cambio = cambios.find((item) => item.id === id);
    if (id && (!cambio || cambio.cerradoPorUid || cambios.some((item) => item.parentId === id))) {
      throw new HttpsError("failed-precondition", "Esta propuesta ya fue reemplazada o el hilo está cerrado.");
    }
    if (nueva) {
      if (cambio && !(cambio.estado === "RECHAZADO" ||
          (cambio.estado === "PENDIENTE" && cambio.solicitadoPorUid === receptor))) {
        throw new HttpsError("failed-precondition", "La propuesta no admite una contrapropuesta.");
      }
      if (cambios.some((item) => item.estado === "PENDIENTE" && item.tipo === nueva.tipo &&
          item.fechaAfectada === nueva.fechaAfectada && item.solicitadoPorUid === uid)) {
        throw new HttpsError("failed-precondition", "Ya enviaste una propuesta pendiente para esa fecha.");
      }
      const propuesta = {
        ...nueva, solicitadoPorUid: uid, estado: "PENDIENTE",
        solicitadoPorRol: uid === sol.representanteUid ? "representante" : "cuidador"
      };
      const anteriores = cambios.map((item) => item.id === id && item.estado === "PENDIENTE"
        ? { ...item, estado: "REEMPLAZADO", respondidoPorUid: uid, respondidoAt: propuesta.createdAt } : item);
      guardarCambios([...anteriores, propuesta]);
      return {
        receptor, propuesta, tipo: "modificacion_horario_propuesta",
        titulo: cambio ? (cambio.estado === "RECHAZADO" ? "Hilo de cambio retomado" : "Contrapropuesta de horario")
          : "Nueva propuesta de horario"
      };
    }
    const puedeResponder = cambio?.estado === "PENDIENTE" && cambio.solicitadoPorUid === receptor;
    const puedeCerrar = cambio?.estado === "RECHAZADO" &&
      (cambio.respondidoPorUid === receptor || (!cambio.respondidoPorUid && cambio.solicitadoPorUid === receptor));
    if (cerrando ? (datos.acepta || !puedeCerrar) : !puedeResponder) {
      throw new HttpsError("failed-precondition", "La propuesta ya no admite esta acción.");
    }
    if (datos.acepta && !fechaCambioVigente(cambio.tipo, cambio.fechaAfectada)) {
      throw new HttpsError("failed-precondition", "La fecha de la propuesta ya pasó.");
    }
    if (datos.acepta && cambio.tipo === "DIA_PUNTUAL") {
      const fecha = cambio.fechaAfectada;
      if (cambio.solicitadoPorUid !== sol.representanteUid && cambios.some((item) =>
        item.estado === "PENDIENTE" && item.solicitadoPorUid === sol.representanteUid && item.fechaAfectada === fecha
      )) {
        throw new HttpsError("failed-precondition", "Primero debe resolverse la propuesta del representante para ese día.");
      }
      const horario = (await tx.get(horarioRef)).data();
      const jornada = (await tx.get(jornadaRef)).data();
      const previos = await tx.get(db().collection("turnos").where("solicitudId", "==", solicitudId));
      if (jornada?.fecha === fecha || previos.docs.some((doc) => doc.data().fecha === fecha)) {
        throw new HttpsError("failed-precondition", "Ese día ya tiene un turno registrado.");
      }
      if (horario?.turnos && (Object.keys(horario.turnos).length || horario.propuesta?.estado === "aceptada")) {
        const vigente = horario.turnos[fecha];
        const entrada = cambio.nuevoHorarioEntrada || vigente?.entrada;
        const salida = cambio.nuevoHorarioSalida || vigente?.salida;
        const horaValida = /^(?:[01]\d|2[0-3]):[0-5]\d$/;
        if (!cambio.cancelaTurno && (!horaValida.test(entrada) || !horaValida.test(salida) || entrada === salida)) {
          throw new HttpsError("failed-precondition", "La propuesta necesita un horario válido.");
        }
        const turnos = { ...horario.turnos };
        if (cambio.cancelaTurno) {
          delete turnos[fecha];
        } else {
          turnos[fecha] = {
            dia: fecha, entrada, salida, frecuencia: vigente?.frecuencia || horario.propuesta?.frecuencia || "turno",
            tarifaHora: vigente?.tarifaHora || horario.propuesta?.tarifaHora || sol.tarifaHora
          };
        }
        const { desde, hasta } = periodoCalendario(fecha, "semana");
        if (Object.keys(turnos).filter((dia) => dia >= desde && dia < hasta).length > 6) {
          throw new HttpsError("failed-precondition", "Debe quedar al menos un día libre esa semana.");
        }
        tx.update(horarioRef, { turnos, updatedAt: FieldValue.serverTimestamp() });
      }
    }
    if (datos.acepta && cambio.tipo !== "DIA_PUNTUAL") {
      await aplicarPatronEnAgenda(tx, { horarioRef, jornadaRef, solicitudId, sol, cambio });
    }
    const esPrioritaria = datos.acepta && cambio.tipo === "DIA_PUNTUAL" && cambio.solicitadoPorUid === sol.representanteUid;
    const fechaRespuesta = Date.now();
    guardarCambios(cambios.map((item) => {
      if (item.id === cambio.id) {
        return cerrando
          ? { ...item, cerradoPorUid: uid, cerradoAt: fechaRespuesta, motivoCierre: motivo }
          : { ...item, estado: datos.acepta ? "ACEPTADO" : "RECHAZADO",
              respondidoPorUid: uid, respondidoAt: fechaRespuesta, motivoRespuesta: motivo || null };
      }
      if (esPrioritaria && item.estado === "PENDIENTE" && item.tipo === "DIA_PUNTUAL" &&
          item.solicitadoPorUid === sol.cuidadorUid && item.fechaAfectada === cambio.fechaAfectada) {
        return { ...item, estado: "RECHAZADO", respondidoPorUid: uid, respondidoAt: fechaRespuesta,
          motivoRespuesta: "Se aplicó el cambio prioritario para ese día." };
      }
      return item;
    }));
    return {
      receptor, propuesta: cambio, tipo: "modificacion_horario_respuesta",
      titulo: cerrando ? "Hilo de cambio cerrado" : datos.acepta ? "Cambio de horario aceptado" : "Propuesta de horario cancelada"
    };
  });
  const enlace = { solicitudId, modificacionId: respuesta.propuesta.id };
  const entregas = [notificar(respuesta.receptor, respuesta.tipo, uid, {
    ...enlace,
    titulo: respuesta.titulo,
    texto: "Abre Cambios para revisar el hilo."
  })];
  if (proponiendo) {
    entregas.push(publicarPropuestaEnChat(uid, respuesta, enlace));
  }
  await Promise.all(entregas);
  return { ok: true };
}

async function publicarPropuestaEnChat(uid, respuesta, enlace) {
  const chatId = [uid, respuesta.receptor].sort().join("_");
  const { id, createdAt, fechaAfectada } = respuesta.propuesta;
  try {
    await admin.database().ref(`messages/${chatId}/${id}`).set({
      id,
      senderId: uid,
      text: `${respuesta.titulo} · ${fechaAfectada}`,
      timestamp: createdAt,
      type: "propuesta_cambio_horario",
      metadata: enlace,
      readBy: { [uid]: true }
    });
  } catch (error) {
    console.error("No se pudo publicar la propuesta de horario en el chat", { id, error });
  }
}

async function aplicarPatronEnAgenda(tx, { horarioRef, jornadaRef, solicitudId, sol, cambio }) {
  const horario = (await tx.get(horarioRef)).data();
  if (!horario?.turnos || !Object.keys(horario.turnos).length) return;

  const hoy = fechaHoyCL();
  const semanal = cambio.tipo === "SEMANA_ESPECIAL";
  const desde = semanal ? periodoCalendario(cambio.fechaAfectada, "semana").desde : cambio.fechaAfectada;
  const hastaSemana = semanal ? periodoCalendario(desde, "semana").hasta : null;
  const fechas = Object.keys(horario.turnos).filter((dia) => fechaCalendario(dia)).sort();
  const semanas = new Set(fechas.map((dia) => periodoCalendario(dia, "semana").desde)
    .filter((lunes) => semanal ? lunes === desde : periodoCalendario(lunes, "semana").hasta > desde));
  if (!semanas.size) return;

  const jornada = (await tx.get(jornadaRef)).data();
  const registros = await tx.get(db().collection("turnos").where("solicitudId", "==", solicitudId));
  const intocables = new Set([jornada?.fecha, ...registros.docs.map((doc) => doc.data().fecha)]);
  const turnos = { ...horario.turnos };
  const finContrato = sol.fechaFin?.toDate?.().toISOString().slice(0, 10);
  const dias = new Set(cambio.diasSemana);
  const tarifaHora = horario.propuesta?.tarifaHora || sol.tarifaHora;
  const frecuencia = horario.propuesta?.frecuencia || "turno";
  for (const lunes of semanas) {
    const inicio = fechaCalendario(lunes);
    for (let offset = 0; offset < 7; offset++) {
      const dia = new Date(inicio.getTime() + offset * 86400000).toISOString().slice(0, 10);
      if (dia < hoy || dia < desde || (hastaSemana && dia >= hastaSemana) ||
          (finContrato && dia > finContrato) || intocables.has(dia)) continue;

      const feriado = sol.configuracionFeriados?.[dia];
      const puntual = (sol.modificaciones || []).some((mod) => mod.tipo === "DIA_PUNTUAL" &&
        mod.estado === "ACEPTADO" && mod.fechaAfectada === dia);
      if (puntual) continue;
      if (!dias.has(offset + 1) || feriado?.estadoAtencion === "NO_TRABAJA") {
        delete turnos[dia];
        continue;
      }
      const vigente = turnos[dia];
      turnos[dia] = {
        dia,
        entrada: feriado?.horaEntradaEspecial || cambio.nuevoHorarioEntrada,
        salida: feriado?.horaSalidaEspecial || cambio.nuevoHorarioSalida,
        frecuencia: vigente?.frecuencia || frecuencia,
        tarifaHora: vigente?.tarifaHora || tarifaHora
      };
    }
    const { hasta } = periodoCalendario(lunes, "semana");
    if (Object.keys(turnos).filter((dia) => dia >= lunes && dia < hasta).length > 6) {
      throw new HttpsError("failed-precondition", "Debe quedar al menos un día libre esa semana.");
    }
  }
  tx.update(horarioRef, { turnos, updatedAt: FieldValue.serverTimestamp() });
}

function fechaCambioVigente(tipo, fecha) {
  const hoy = fechaHoyCL();
  return !!fechaCalendario(fecha) &&
    (fecha >= hoy || (tipo === "SEMANA_ESPECIAL" && hoy < periodoCalendario(fecha, "semana").hasta));
}

function validarPropuestaHorario(propuesta) {
  const { tipo, fechaAfectada, parentId, cancelaTurno, diasSemana,
    nuevoHorarioEntrada, nuevoHorarioSalida } = propuesta || {};
  const motivo = typeof propuesta?.motivo === "string" ? propuesta.motivo.trim() : "";
  const puntual = tipo === "DIA_PUNTUAL";
  const suspende = puntual && cancelaTurno === true;
  const horaValida = /^(?:[01]\d|2[0-3]):[0-5]\d$/;
  if (!["DIA_PUNTUAL", "SEMANA_ESPECIAL", "NUEVO_PATRON_PERMANENTE"].includes(tipo) ||
      !fechaCambioVigente(tipo, fechaAfectada) ||
      motivo.length < 5 || motivo.length > 250 ||
      (parentId != null && (typeof parentId !== "string" || !parentId || parentId.length > 100)) ||
      (!puntual && (!Array.isArray(diasSemana) || diasSemana.length < 1 || diasSemana.length > 6 ||
        new Set(diasSemana).size !== diasSemana.length ||
        diasSemana.some((dia) => !Number.isInteger(dia) || dia < 1 || dia > 7))) ||
      (!suspende && (typeof nuevoHorarioEntrada !== "string" || typeof nuevoHorarioSalida !== "string" ||
        !horaValida.test(nuevoHorarioEntrada) || !horaValida.test(nuevoHorarioSalida) ||
        nuevoHorarioEntrada === nuevoHorarioSalida))) {
    throw new HttpsError("invalid-argument", "Revisa la fecha, el horario y el motivo de la propuesta.");
  }
  return {
    id: crypto.randomUUID(), createdAt: Date.now(), tipo, fechaAfectada, motivo,
    parentId: parentId ?? null, cancelaTurno: suspende, diasSemana: puntual ? [] : diasSemana,
    nuevoHorarioEntrada: suspende ? null : nuevoHorarioEntrada,
    nuevoHorarioSalida: suspende ? null : nuevoHorarioSalida,
    fechaAplicacionNuevoPatron: tipo === "NUEVO_PATRON_PERMANENTE" ? fechaAfectada : null
  };
}

async function detalleDiaTurno(uid, solicitudId, fecha) {
  if (!fechaCalendario(fecha)) throw new HttpsError("invalid-argument", "Selecciona una fecha válida.");
  const solRef = db().collection("solicitudes").doc(solicitudId);
  const sol = (await solRef.get()).data();
  const porSolicitud = (coleccion) => db().collection(coleccion).where("solicitudId", "==", solicitudId);
  const esParte = (item) => [item.representanteUid, item.cuidadorUid].includes(uid);
  const autorizado = sol ? esParte(sol) :
    (await porSolicitud("historial_servicios").get()).docs.some((doc) => esParte(doc.data()));
  if (!autorizado) throw new HttpsError("permission-denied", "El turno pertenece a otro contrato.");

  const [turnos, jornadaDoc, informes, registros, plantillas] = await Promise.all([
    porSolicitud("turnos").get(),
    db().collection("turnos_en_curso").doc(solicitudId).get(),
    porSolicitud("informes_servicios").get(),
    solRef.collection("registros_tareas").where("fecha", "==", fecha).get(),
    solRef.collection("tareas_servicio").get()
  ]);
  const turno = turnos.docs.map((doc) => doc.data()).find((item) => item.fecha === fecha);
  const jornada = jornadaDoc.data();
  const marcacion = jornada?.fecha === fecha ? jornada : null;
  const informesDia = informes.docs.map((doc) => doc.data()).filter((item) => item.fecha === fecha);
  const revision = turno?.revisionTurno;
  const observaciones = [
    turno?.comentario,
    ...Object.values(turno?.observaciones || {}),
    ...informesDia.map((informe) => informe.observacionesGenerales)
  ].filter((texto) => typeof texto === "string" && texto.trim());
  const tareas = new Map();
  for (const informe of informesDia) {
    for (const tarea of informe.resumenTareas || []) tareas.set(tarea.tareaId || tarea.id, tarea);
  }
  for (const doc of registros.docs) {
    const tarea = doc.data();
    tareas.set(tarea.tareaId || doc.id, tarea);
  }
  return {
    realizado: Boolean(turno || marcacion?.cerradoMs || informesDia.length),
    enCurso: Boolean(marcacion && !marcacion.cerradoMs),
    entradaHistorica: "",
    salidaHistorica: "",
    acciones: [],
    inicioMs: revision?.inicioMs || marcacion?.inicioMs || 0,
    cierreMs: revision?.cierreMs || marcacion?.cerradoMs || 0,
    horas: turno?.horasTrabajadas || 0,
    observaciones: [...new Set(observaciones)],
    tareas: [...tareas.values()].map((tarea) => ({
      id: tarea.id || tarea.tareaId || "",
      titulo: tarea.titulo || "Tarea",
      descripcion: tarea.descripcion || "",
      horario: tarea.horarioPrevisto || "",
      notas: tarea.notas || tarea.motivoPostergacion || "",
      observacionCuidador: tarea.observacionCuidador || tarea.notas || "",
      observacionRepresentante: tarea.observacionRepresentante || "",
      estado: tarea.completada ? "Realizada" : tarea.postergada ? "Postergada" : "Pendiente",
      fotoUrl: tarea.fotoUrl || "",
      completadaMs: tarea.fechaCompletado?.toMillis?.() || 0,
      exigirFoto: Boolean(tarea.exigirFoto || sol?.exigirFotoTareas),
      sinEvidenciaFotografica: Boolean(tarea.sinEvidenciaFotografica || (tarea.completada && (tarea.exigirFoto || sol?.exigirFotoTareas) && !tarea.fotoUrl))
    })),
    previstas: plantillas.docs.map(doc => plantillaVigente(doc, fecha))
      .filter(doc => !tareas.has(doc.id) && tareaProgramadaPara(doc.datos, fecha))
      .map((doc) => {
        const tarea = doc.datos;
        return { titulo: tarea.titulo || "Tarea", descripcion: tarea.descripcion || "", horario: tarea.horarioInicio || "" };
      })
  };
}

async function registrarTurno(uid, solicitudId, datos) {
  const solRef = db().collection("solicitudes").doc(solicitudId);
  const jornadaRef = db().collection("turnos_en_curso").doc(solicitudId);
  const momento = Date.now();
  const resultado = await db().runTransaction(async (tx) => {
    const sol = (await tx.get(solRef)).data();
    const jornada = (await tx.get(jornadaRef)).data();
    if (!sol || sol.cuidadorUid !== uid || sol.representanteUid === uid) {
      throw new HttpsError("permission-denied", "Solo el cuidador asignado puede registrar este turno.");
    }
    if (sol.estado !== "cerrada" || !sol.representanteUid ||
        (sol.estadoAcuerdo && sol.estadoAcuerdo !== "acordado")) {
      throw new HttpsError("failed-precondition", "Necesitas un contrato activo con un acuerdo vigente.");
    }
    if (datos.accion === "consultar") {
      const enCurso = jornada?.cuidadorUid === uid && !jornada.cerradoMs;
      const cerradoHoy = jornada?.cuidadorUid === uid && jornada.fecha === fechaHoyCL() && jornada.cerradoMs;
      const contrato = (await tx.get(db().collection("horarios_contrato").doc(solicitudId))).data();
      const aprobado = contrato?.cuidadorUid === uid && contrato.representanteUid === sol.representanteUid &&
        contrato.turnos?.[fechaHoyCL()];
      const perdido = aprobado && turnoVencido(aprobado, momento);
      return {
        estado: enCurso ? "en_curso" : cerradoHoy ? "cerrado" : perdido ? "perdido" : aprobado ? "programado" : "sin_turno",
        fecha: enCurso ? jornada.fecha : fechaHoyCL()
      };
    }
    if (datos.accion === "iniciar") {
      if (jornada?.cuidadorUid === uid && !jornada.cerradoMs) return { estado: "en_curso", fecha: jornada.fecha };
      if (configPrueba(sol) && !sol.prueba) {
        throw new HttpsError("failed-precondition", "Primero acepta las condiciones del período de prueba.");
      }
      const fecha = fechaHoyCL();
      if (datos.fechaEsperada != null && datos.fechaEsperada !== fecha) {
        throw new HttpsError("failed-precondition", "Cambió la fecha. Revisa el turno programado para hoy.");
      }
      const termino = (await tx.get(terminoRef(solRef))).data();
      const corte = corteContrato(sol, termino);
      if (corte && fecha > corte) {
        throw new HttpsError("failed-precondition", "El contrato llegó a su fecha de término.");
      }
      if (jornada?.fecha === fecha) throw new HttpsError("failed-precondition", "El turno de hoy ya se cerró.");
      const previos = await tx.get(db().collection("turnos").where("solicitudId", "==", solicitudId));
      if (previos.docs.some((doc) => doc.data().fecha === fecha && doc.data().estado !== "rechazado")) {
        throw new HttpsError("failed-precondition", "Ya existe un cobro para el turno de hoy.");
      }
      const contrato = (await tx.get(db().collection("horarios_contrato").doc(solicitudId))).data();
      const turno = contrato?.turnos?.[fecha];
      if (!turno || contrato.cuidadorUid !== uid || contrato.representanteUid !== sol.representanteUid) {
        throw new HttpsError("failed-precondition", "Hoy no tienes un turno aceptado. Revisa el horario del contrato.");
      }
      if (turnoVencido(turno, momento)) {
        throw new HttpsError("failed-precondition", "Turno perdido: ya pasó la hora de salida.");
      }
      const aMin = (hora) => Number(hora.slice(0, 2)) * 60 + Number(hora.slice(3));
      const tarifa = Number(turno.tarifaHora ?? sol.tarifaHora);
      if (!Number.isSafeInteger(tarifa) || tarifa <= 0) {
        throw new HttpsError("failed-precondition", "El contrato necesita una tarifa y un horario válidos.");
      }
      const inicio = aMin(turno.entrada);
      const fin = aMin(turno.salida);
      const minutosPrevistos = (fin - inicio + 1440) % 1440;
      if (!minutosPrevistos) throw new HttpsError("failed-precondition", "El horario debe indicar el inicio y término del turno.");
      const minuto = minutoLocalTurno(momento);
      const plantillas = await tx.get(solRef.collection("tareas_servicio"));
      const tareasPrevistas = plantillas.docs.map(doc => plantillaVigente(doc, fecha))
        .filter(doc => tareaProgramadaPara(doc.datos, fecha)).map((doc) => ({
        id: doc.id, titulo: String(doc.datos.titulo || "Tarea").slice(0, 100), exigirFoto: doc.datos.exigirFoto === true
      }));
      tx.set(jornadaRef, {
        turnoId: db().collection("turnos").doc().id,
        cuidadorUid: uid, representanteUid: sol.representanteUid,
        fecha, inicioMs: momento, cerradoMs: null, tarifa, minutosPrevistos, tareasPrevistas,
        frecuenciaPago: turno.frecuencia,
        inicioFacturableMs: minuto < inicio ? momento - momento % 60000 + (inicio - minuto) * 60000 : momento,
        atrasoMinutos: Math.max(0, minuto - inicio)
      });
      return { estado: "en_curso", fecha, receptor: sol.representanteUid };
    }
    if (jornada?.cuidadorUid !== uid || jornada?.representanteUid !== sol.representanteUid) {
      throw new HttpsError("failed-precondition", "Primero registra el inicio del turno.");
    }
    if (jornada.cerradoMs) return { estado: "pendiente_confirmacion_rep", cobroId: jornada.turnoId, fecha: jornada.fecha };
    const minutos = Math.min(jornada.minutosPrevistos, Math.floor((momento - jornada.inicioFacturableMs) / 60000));
    if (minutos <= 0) throw new HttpsError("failed-precondition", "El turno todavía no tiene minutos trabajados para cobrar.");
    const registros = await tx.get(solRef.collection("registros_tareas").where("fecha", "==", jornada.fecha));
    const plantillas = await tx.get(solRef.collection("tareas_servicio"));
    const previstas = new Map((jornada.tareasPrevistas || []).map((tarea) => [tarea.id, tarea]));
    const porId = new Map(plantillas.docs.map(doc => plantillaVigente(doc, jornada.fecha))
      .filter(doc => tareaProgramadaPara(doc.datos, jornada.fecha)).map(doc => [doc.id, doc.datos]));
    for (const [id, tarea] of previstas) porId.set(id, tarea);
    const porTarea = new Map();
    for (const doc of registros.docs) {
      const tarea = doc.data();
      const id = tarea.tareaId || doc.id;
      const previa = porTarea.get(id);
      const completada = tarea.completada && tarea.completadaPor === uid;
      const evidencia = completada && Boolean(String(tarea.fotoUrl || "").trim()) &&
        Boolean(String(tarea.fotoStoragePath || "").trim());
      porTarea.set(id, {
        ...tarea, completada: Boolean(previa?.completada || completada), evidencia: Boolean(previa?.evidencia || evidencia)
      });
      if (!porId.has(id)) porId.set(id, tarea);
    }
    const faltas = [];
    let tareasConFaltas = 0;
    for (const [id, plantilla] of porId) {
      const tarea = porTarea.get(id);
      const nombre = String(plantilla.titulo || "Tarea").slice(0, 100);
      const incompleta = !tarea?.completada;
      const faltaFoto = plantilla.exigirFoto === true && !tarea?.evidencia;
      if (incompleta) faltas.push(`${nombre}: tarea incompleta`);
      if (faltaFoto) faltas.push(`${nombre}: falta la foto requerida`);
      if (incompleta || faltaFoto) tareasConFaltas++;
    }
    if (jornada.atrasoMinutos) {
      const horas = Math.floor(jornada.atrasoMinutos / 60);
      const minutos = jornada.atrasoMinutos % 60;
      const atraso = [horas ? `${horas} h` : "", minutos ? `${minutos} min` : ""].filter(Boolean).join(" ");
      faltas.unshift(`Inicio con ${atraso} de atraso`);
    }
    const monto = Math.round(jornada.tarifa * minutos / 60);
    if (!Number.isSafeInteger(monto) || monto <= 0) throw new HttpsError("failed-precondition", "Monto del turno inválido.");
    const atrasoNoDescontado = Math.max(0, Math.min(jornada.atrasoMinutos, jornada.minutosPrevistos) -
      (jornada.minutosPrevistos - minutos));
    const rebajaAtraso = Math.floor(jornada.tarifa * atrasoNoDescontado / 60);
    const rebajaTareas = porId.size ? Math.floor(monto * (tareasConFaltas / porId.size)) : 0;
    const revisionTurno = {
      montoBase: monto, faltas, minutosTrabajados: minutos, atrasoMinutos: jornada.atrasoMinutos,
      inicioMs: jornada.inicioMs, cierreMs: momento, minutosPrevistos: jornada.minutosPrevistos,
      totalTareas: porId.size, tareasConFaltas,
      rebajaAtraso, rebajaTareas, rebajaMaxima: Math.min(monto, rebajaAtraso + rebajaTareas)
    };
    const turnoId = jornada.turnoId;
    const estado = "pendiente_confirmacion_rep";
    const frecuenciaPago = jornada.frecuenciaPago || "turno";
    const periodo = periodoCalendario(jornada.fecha, frecuenciaPago);
    const agrupado = ["dia", "semana", "mes"].includes(frecuenciaPago);
    const campos = {
      id: turnoId, solicitudId, turnoId, cuidadorUid: uid,
      representanteUid: sol.representanteUid, cuidadorNombre: sol.cuidadorNombre || "",
      representanteNombre: sol.representanteNombre || "", nombrePaciente: sol.nombrePaciente || "",
      tarifaHora: jornada.tarifa, horas: minutos / 60, monto, revisionTurno,
      frecuenciaPago,
      ...(agrupado ? {
        grupoPago: `${solicitudId}_${frecuenciaPago}_${periodo.desde}`,
        periodoDesde: periodo.desde, periodoHasta: periodo.hasta
      } : {}),
      comentario: String(datos.comentario || "").slice(0, 300), estado,
      createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp()
    };
    tx.create(db().collection("cobros").doc(turnoId), campos);
    tx.create(db().collection("turnos").doc(turnoId), {
      ...campos, fecha: jornada.fecha, horasTrabajadas: minutos / 60,
      tarifaUsada: jornada.tarifa, montoCalculado: monto
    });
    tx.set(db().collection("informes_servicios").doc(turnoId), {
      id: turnoId, solicitudId, fecha: jornada.fecha, cuidadorUid: uid,
      representanteUid: sol.representanteUid, resumenTareas: registros.docs.map((doc) => doc.data()),
      observacionesGenerales: campos.comentario, generadoAt: FieldValue.serverTimestamp()
    });
    tx.update(jornadaRef, { cerradoMs: momento });
    tx.update(solRef, { cobroEstado: estado });
    return { estado, cobroId: turnoId, receptor: sol.representanteUid, fecha: jornada.fecha };
  });
  if (resultado.receptor) {
    const iniciado = resultado.estado === "en_curso";
    await notificar(resultado.receptor, iniciado ? "turno_iniciado" : "turno_finalizado", uid, {
      titulo: iniciado ? "Turno iniciado" : "Turno finalizado",
      texto: iniciado ? "El cuidador registró su entrada. Puedes ver el turno en el contrato." :
        "El cuidador registró su salida. Revisa el turno y el monto del cobro.",
      ...(resultado.cobroId ? { cobroId: resultado.cobroId } : {}), solicitudId
    });
  }
  if (["iniciar", "cerrar"].includes(datos.accion)) {
    try {
      await sincronizarPrueba(solicitudId, datos.accion === "iniciar");
    } catch (error) {
      console.error("No se pudo actualizar el período de prueba", solicitudId, error);
    }
  }
  if (datos.accion === "cerrar" && resultado.cobroId) {
    try {
      await cerrarContratoSiCorresponde(solicitudId, true);
    } catch (error) {
      console.error("No se pudo aplicar el término después del turno", solicitudId, error);
    }
  }
  return { estado: resultado.estado, cobroId: resultado.cobroId || "", fecha: resultado.fecha };
}


function valorSecreto(param) {
  try { return String(param.value() || "").trim(); } catch (_) { return ""; }
}

function nombrePerfilMp(perfil) {
  return [perfil.first_name, perfil.last_name]
    .filter((parte) => typeof parte === "string" && parte.trim())
    .map((parte) => parte.trim()).join(" ");
}

function upsertCuentaMp(uid, userId, email, nombre = "") {
  const idResuelto = String(userId || "").trim() || String(email || "").trim();
  if (!idResuelto) return Promise.resolve(null);
  return db().collection("cuentas_bancarias")
    .where("uid", "==", uid)
    .where("tipoDestino", "==", "mercado_pago")
    .limit(1).get()
    .then((cuentasQ) => {
      const ref = cuentasQ.empty
        ? db().collection("cuentas_bancarias").doc()
        : cuentasQ.docs[0].ref;
      const idMp = idResuelto;
      return ref.set({
        id: ref.id,
        uid,
        tipoDestino: "mercado_pago",
        banco: "",
        bancoNombre: "Mercado Pago",
        tipoCuenta: "",
        numeroCuenta: "",
        titular: "",
        rut: "",
        mpIdentificador: idMp,
        mpUserId: userId || "",
        mpEmail: email || "",
        mpNombre: nombre,
        mpAppId: valorSecreto(MP_CLIENT_ID),
        creadaAt: FieldValue.serverTimestamp()
      }, { merge: true });
    });
}

function oauthMpConfigurado() {
  return Boolean(valorSecreto(MP_CLIENT_ID) && valorSecreto(MP_CLIENT_SECRET));
}

function urlAutorizacionMp(state) {
  if (!oauthMpConfigurado()) return "";
  const params = new URLSearchParams({
    client_id: valorSecreto(MP_CLIENT_ID),
    response_type: "code",
    platform_id: "mp",
    redirect_uri: mpOauthRedirectUri(),
    state
  });
  return `https://auth.mercadopago.com/authorization?${params.toString()}`;
}

async function canjearCodeOauthMp(code) {
  const clientId = valorSecreto(MP_CLIENT_ID);
  const clientSecret = valorSecreto(MP_CLIENT_SECRET);
  if (!code || !clientId || !clientSecret) return null;
  const resp = await fetch(`${MP_API}/oauth/token`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      grant_type: "authorization_code",
      client_id: clientId,
      client_secret: clientSecret,
      code,
      redirect_uri: mpOauthRedirectUri()
    })
  });
  const j = await resp.json().catch(() => ({}));
  if (!resp.ok || !j.access_token) {
    console.error("MP oauth/token error:", resp.status, JSON.stringify(j));
    return null;
  }
  const perfil = await fetch(`${MP_API}/users/me`, { headers: { Authorization: `Bearer ${j.access_token}` } });
  const usuario = await perfil.json();
  if (!perfil.ok || String(usuario.id) !== String(j.user_id)) return null;
  return {
    accessToken: String(j.access_token),
    refreshToken: String(j.refresh_token || ""),
    userId: String(j.user_id || ""),
    publicKey: String(j.public_key || ""),
    email: String(usuario.email || ""),
    nombre: nombrePerfilMp(usuario)
  };
}

async function resolverCuentaMpApp() {
  let userId = "";
  let email = "";
  try {
    const resp = await fetch(`${MP_API}/users/me`, {
      headers: { Authorization: `Bearer ${MP_ACCESS_TOKEN.value()}` }
    });
    const j = await resp.json();
    if (resp.ok) {
      userId = String(j.id || "");
      email = String(j.email || "");
    }
  } catch (e) {
    console.error("mp users/me error:", e.message);
  }
  return { userId, email };
}

exports.iniciarOauthMp = onCall(
  { ...RUN_OPTIONS, enforceAppCheck: true, secrets: [MP_CLIENT_ID, MP_CLIENT_SECRET, MP_USER_ID, MP_ACCESS_TOKEN] },
  async (req) => {
    const uid = requireAuth(req);
    if (oauthMpConfigurado()) {
      const expiredSnap = await db().collection("mp_oauth_estados").where("expiraAt", "<", Date.now()).limit(20).get();
      if (!expiredSnap.empty) {
        const batch = db().batch();
        expiredSnap.docs.forEach((d) => batch.delete(d.ref));
        await batch.commit().catch(() => {});
      }

      const state = crypto.randomBytes(24).toString("hex");
      await db().collection("mp_oauth_estados").doc(state).set({
        uid,
        creadoAt: Date.now(),
        expiraAt: Date.now() + OAUTH_ESTADO_TTL_MS
      });
      const authUrl = urlAutorizacionMp(state);
      return { ok: true, authUrl, requiereRedirect: true };
    }
    const { userId, email } = await resolverCuentaMpApp();
    const creada = await upsertCuentaMp(uid, userId, email);
    if (!creada) {
      throw new HttpsError("failed-precondition", "No se pudo resolver una cuenta de Mercado Pago. Ingresa manualmente tu ID numérico de usuario.");
    }
    return { ok: true, email, userId };
  }
);

exports.canjearOauthMp = onCall(
  { ...RUN_OPTIONS, enforceAppCheck: true, secrets: [MP_CLIENT_ID, MP_CLIENT_SECRET, MP_USER_ID, MP_ACCESS_TOKEN] },
  async (req) => {
    const uid = requireAuth(req);
    if (oauthMpConfigurado()) {
      const cuenta = await db().collection("cuentas_bancarias")
        .where("uid", "==", uid)
        .where("tipoDestino", "==", "mercado_pago")
        .limit(1).get();
      if (!cuenta.empty) return { ok: true };
      throw new HttpsError("failed-precondition", "No se completó la vinculación con Mercado Pago. Vuelve a intentarlo desde Cuentas.");
    }

    const { userId, email } = await resolverCuentaMpApp();
    const creadaFallback = await upsertCuentaMp(uid, userId, email);
    if (!creadaFallback) {
      throw new HttpsError("failed-precondition", "No se pudo resolver una cuenta de Mercado Pago. Ingresa manualmente tu ID numérico de usuario.");
    }
    return { ok: true, email, userId };
  }
);

async function guardarConexionMp(uid, conexion) {
  await db().collection("mp_conexiones").doc(uid).set({
    uid,
    user_id: conexion.userId,
    access_token: conexion.accessToken,
    refresh_token: conexion.refreshToken,
    public_key: conexion.publicKey,
    actualizadoAt: Date.now()
  });
  const resultado = await upsertCuentaMp(uid, conexion.userId, conexion.email, conexion.nombre);
  return resultado !== null;
}

function responderRetornoOauth(req, res, estado) {
  const query = `estado=${estado}`;
  const fallbackHtml = `${functionUrl("retornoOauthMp")}?${query}&ui=html`;
  const intent = `intent://oauthmp?${query}#Intent;scheme=cuidaleapp;package=com.example.cuidaleapp;S.browser_fallback_url=${encodeURIComponent(fallbackHtml)};end`;
  const ua = String(req.get("user-agent") || "");
  const esChromeAndroid = /Android/i.test(ua) && /Chrome\//i.test(ua);
  res.set("Cache-Control", "no-store, no-cache, must-revalidate");
  if (esChromeAndroid && req.query.ui !== "html") {
    res.redirect(302, intent);
    return;
  }
  const directo = `${MP_OAUTH_DEEPLINK}?${query}`;
  const ok = estado === "ok";
  const mensaje = ok ? "¡Cuenta de Mercado Pago vinculada!" : estado === "cancelado" ? "Vinculación cancelada." : "No se pudo vincular tu cuenta.";
  const icono = ok ? "✅" : "❌";
  res.set("Content-Type", "text/html; charset=utf-8");
  res.status(200).send(`<!doctype html><html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Cuidale App</title><style>
body{font-family:sans-serif;text-align:center;padding:40px 16px;background:#f4f7fb}
.tarjeta{display:inline-block;max-width:380px;width:100%;background:#fff;border-radius:20px;padding:32px 20px;box-shadow:0 8px 24px rgba(31,78,121,.12)}
.icono{font-size:56px;line-height:1}
h2{margin:14px 0 6px;color:#1F4E79}
p{margin:6px 0;color:#5a6b7d;font-size:15px}
a.btn{display:block;margin-top:22px;padding:14px 20px;background:#1F4E79;color:#fff;border-radius:24px;text-decoration:none;font-weight:bold}
</style></head>
<body><div class="tarjeta"><div class="icono">${icono}</div><h2>${mensaje}</h2><p>Puedes volver a Cuidale App.</p>
<a class="btn" href="${directo}">Volver a la app</a></div></body></html>`);
}

exports.retornoOauthMp = onRequest(
  { ...RUN_OPTIONS, secrets: [MP_CLIENT_ID, MP_CLIENT_SECRET] },
  async (req, res) => {
    if (req.query.ui === "html") {
      const estadoUi = String(req.query.estado || "error").replace(/[^a-z]/gi, "");
      responderRetornoOauth(req, res, estadoUi);
      return;
    }
    const code = String(req.query.code || "");
    const state = String(req.query.state || "").replace(/[^a-f0-9]/gi, "");
    if (req.query.error || !code || !state) {
      responderRetornoOauth(req, res, req.query.error ? "cancelado" : "error");
      return;
    }
    try {
      const estadoRef = db().collection("mp_oauth_estados").doc(state);
      const uid = await db().runTransaction(async (tx) => {
        const snap = await tx.get(estadoRef);
        if (!snap.exists) return null;
        tx.delete(estadoRef);
        const d = snap.data() || {};
        if (!d.uid || Number(d.expiraAt || 0) < Date.now()) return null;
        return String(d.uid);
      });
      if (!uid) {
        console.warn("retornoOauthMp: state inválido o vencido");
        responderRetornoOauth(req, res, "error");
        return;
      }
      const conexion = await canjearCodeOauthMp(code);
      if (!conexion || !(await guardarConexionMp(uid, conexion))) {
        responderRetornoOauth(req, res, "error");
        return;
      }
      responderRetornoOauth(req, res, "ok");
    } catch (e) {
      console.error("retornoOauthMp error:", e.message);
      responderRetornoOauth(req, res, "error");
    }
  }
);

exports.desvincularMp = onCall({ ...RUN_OPTIONS, enforceAppCheck: true }, async (req) => {
  const uid = requireAuth(req);

  const cuentasQ = await db().collection("cuentas_bancarias")
    .where("uid", "==", uid)
    .where("tipoDestino", "==", "mercado_pago")
    .limit(10)
    .get();
  const batch = db().batch();
  for (const doc of cuentasQ.docs) {
    batch.delete(doc.ref);
  }

  batch.delete(db().collection("mp_conexiones").doc(uid));
  batch.set(db().collection("billetera").doc(uid), {
    mp_conexion: admin.firestore.FieldValue.delete()
  }, { merge: true });

  await batch.commit();
  return { ok: true };
});

exports.cancelarOauthMp = onCall({ ...RUN_OPTIONS, enforceAppCheck: true }, async (req) => {
  const uid = requireAuth(req);
  try {
    const states = await db().collection("mp_oauth_estados").where("uid", "==", uid).get();
    const batch = db().batch();
    states.docs.forEach((d) => batch.delete(d.ref));
    await batch.commit();
    return { ok: true };
  } catch (e) {
    console.error("cancelarOauthMp error:", e);
    return { ok: false };
  }
});

exports.cancelarRecarga = onCall({ ...RUN_OPTIONS, enforceAppCheck: true }, async (req) => {
  const uid = requireAuth(req);
  const recargaId = String((req.data && req.data.recargaId) || "");
  if (!recargaId) throw new HttpsError("invalid-argument", "Falta la recarga.");

  const movRef = db().collection("billetera").doc(uid).collection("movimientos").doc(recargaId);
  await db().runTransaction(async (tx) => {
    const snap = await tx.get(movRef);
    if (!snap.exists) return;
    const mov = snap.data();
    if (mov.tipoMovimiento !== "recarga" || mov.estado !== "pendiente") return;
    tx.update(movRef, {
      estado: "rechazada",
      detalle: "Cancelada por el usuario",
      canceladaAt: ahora()
    });
  });
  return { ok: true };
});

// ---------------- Sincronización de recargas pendientes ----------------
// Si el aviso (webhook) de Mercado Pago no llegó, se consulta el pago y se aplica igual que en el webhook:
// el saldo solo sube si el monto y la moneda coinciden, una sola vez, y se avisa al usuario.
const ESTADOS_PAGO_FALLIDO = ["rejected", "cancelled", "refunded", "charged_back"];

async function buscarPagoRecarga(uid, movId) {
  const ext = `${uid}#${movId}`;
  const search = await mpFetch(
    `/v1/payments/search?external_reference=${encodeURIComponent(ext)}&sort=date_created&criteria=desc&limit=10`
  );
  const pagos = search.results || [];
  // Una misma recarga puede tener un intento rechazado y luego uno aprobado: manda el aprobado.
  return pagos.find((p) => p.status === "approved") ||
    pagos.find((p) => ESTADOS_PAGO_FALLIDO.includes(p.status)) || null;
}

async function aplicarPagoRecarga(uid, movId, pago) {
  const billeteraRef = db().collection("billetera").doc(uid);
  const movRef = billeteraRef.collection("movimientos").doc(movId);
  const status = String(pago?.status || "");
  const paymentId = String(pago?.id || "");
  const resultado = await db().runTransaction(async (tx) => {
    const billetera = await leerBilletera(tx, uid);
    const movSnap = await tx.get(movRef);
    if (!movSnap.exists) return null;
    const mov = movSnap.data();
    if (mov.tipoMovimiento !== "recarga" || mov.estado !== "pendiente") return null;
    if (status === "approved") {
      const monto = Number(mov.monto || 0);
      if (!monto || Number(pago.transaction_amount) !== monto || pago.currency_id !== "CLP") {
        tx.update(movRef, { estado: "revision", paymentId, detalle: "monto o moneda no coinciden" });
        return "revision";
      }
      const nuevoSaldo = billetera.saldo + monto;
      tx.set(billeteraRef, { uid, saldo: nuevoSaldo, actualizadoAt: FieldValue.serverTimestamp() }, { merge: true });
      tx.update(movRef, { estado: "aprobada", paymentId, saldoResultante: nuevoSaldo, aprobadaAt: ahora(), notificada: true });
      return { estado: "aprobada", monto };
    }
    if (ESTADOS_PAGO_FALLIDO.includes(status)) {
      tx.update(movRef, { estado: "rechazada", paymentId, detalle: `MP: ${status}`, notificada: true });
      return { estado: "rechazada" };
    }
    return null;
  });
  if (resultado?.estado === "aprobada") {
    await notificar(uid, "recarga_aprobada", "sistema", {
      titulo: "Recarga aprobada", texto: `Se abonaron ${formatoCLP(resultado.monto)} a tu billetera.`
    });
  } else if (resultado?.estado === "rechazada") {
    await notificar(uid, "recarga_rechazada", "sistema", {
      titulo: "Recarga rechazada", texto: "Mercado Pago rechazó la recarga. Revisa el movimiento en tu billetera."
    });
  }
  return resultado?.estado || resultado;
}

// Marca como vencida una recarga sin pago después de 24 horas (no toca el saldo).
async function vencerRecarga(uid, movId) {
  const movRef = db().collection("billetera").doc(uid).collection("movimientos").doc(movId);
  await db().runTransaction(async (tx) => {
    const snap = await tx.get(movRef);
    if (!snap.exists || snap.data().estado !== "pendiente") return;
    tx.update(movRef, { estado: "rechazada", detalle: "Vencida por falta de confirmación" });
  });
}

async function sincronizarRecargaPendiente(uid, mDoc, vencerSinPago) {
  let pago = null;
  try {
    pago = await buscarPagoRecarga(uid, mDoc.id);
  } catch (e) {
    console.error("Error al consultar la recarga en Mercado Pago:", e.message);
    return null;
  }
  if (pago) return aplicarPagoRecarga(uid, mDoc.id, pago);
  const m = mDoc.data();
  const ts = m.timestamp?.toMillis ? m.timestamp.toMillis() : Number(m.timestamp) || 0;
  if (vencerSinPago && ts && Date.now() - ts > 24 * 60 * 60 * 1000) {
    await vencerRecarga(uid, mDoc.id);
    return "vencida";
  }
  return null;
}

exports.sincronizarMisRecargas = onCall(
  { ...RUN_OPTIONS, enforceAppCheck: true, secrets: [MP_ACCESS_TOKEN] },
  async (req) => {
    const uid = requireAuth(req);
    let acreditadas = 0;
    try {
      const pendientes = await db().collection("billetera").doc(uid).collection("movimientos")
        .where("tipoMovimiento", "==", "recarga")
        .where("estado", "==", "pendiente")
        .get();
      for (const mDoc of pendientes.docs) {
        if (await sincronizarRecargaPendiente(uid, mDoc, false) === "aprobada") acreditadas++;
      }
    } catch (e) {
      console.error("sincronizarMisRecargas error:", e.message);
    }
    return { ok: true, acreditadas };
  }
);

async function sincronizarPendientesGlobal() {
  let actualizadas = 0;
  try {
    const snap = await db().collectionGroup("movimientos")
      .where("tipoMovimiento", "==", "recarga")
      .where("estado", "==", "pendiente")
      .limit(400)
      .get();
    for (const doc of snap.docs) {
      const uid = doc.ref.parent.parent ? doc.ref.parent.parent.id : "";
      if (!uid) continue;
      try {
        if (await sincronizarRecargaPendiente(uid, doc, true)) actualizadas++;
      } catch (e) {
        console.error("sincronizarRecargasPendientes error en", doc.ref.path, e.message);
      }
    }
  } catch (e) {
    console.error("sincronizarRecargasPendientes error:", e);
  }
  console.log("recargas sincronizadas:", actualizadas);
  return actualizadas;
}

exports.sincronizarRecargasPendientes = onSchedule(
  {
    schedule: "every 12 hours",
    timeZone: "America/Santiago",
    region: "southamerica-east1",
    timeoutSeconds: 300,
    secrets: [MP_ACCESS_TOKEN]
  },
  sincronizarPendientesGlobal
);

Object.defineProperty(exports, "_test", {
  value: { firmaValida, toPesos, validarRutChileno, calcularComisionRetiro, amigableDetalleRetiro, BANCOS_CHILE },
  enumerable: false
});
