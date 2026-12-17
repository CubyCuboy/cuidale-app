const { setGlobalOptions } = require("firebase-functions/v2");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { onDocumentCreated, onDocumentWritten } = require("firebase-functions/v2/firestore");
const { defineSecret } = require("firebase-functions/params");
const admin = require("firebase-admin");
const nodemailer = require("nodemailer");
const crypto = require("crypto");

setGlobalOptions({ region: "southamerica-west1" });
admin.initializeApp();

const GMAIL_EMAIL = defineSecret("GMAIL_EMAIL");
const GMAIL_PASS = defineSecret("GMAIL_APP_PASSWORD");
const RUT_HMAC_SECRET = defineSecret("RUT_HMAC_SECRET");
const db = admin.firestore();
const auth = admin.auth();

const MAX_ATTEMPTS = 5;
const VERIFICATION_TTL_MS = 30 * 60 * 1000;
const RECOVERY_TTL_MS = 5 * 60 * 1000;
const RUN_OPTIONS = { memory: "512MiB", timeoutSeconds: 120 };

const RATE_LIMIT_MIN_INTERVAL_MS = 60 * 1000;
const RATE_LIMIT_HOURLY_CAP = 8;
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const RUT_RE = /^\d{7,8}[0-9K]$/;

async function enforceRateLimit(key, label, allowRenewal = false) {
  const ref = db.collection("rate_limits").doc(key);
  const snap = await ref.get();
  const now = Date.now();
  let timestamps = snap.exists ? (snap.data().timestamps || []) : [];
  timestamps = timestamps.filter((t) => now - t < 60 * 60 * 1000);
  const last = timestamps.length ? Math.max(...timestamps) : 0;
  if (!allowRenewal && now - last < RATE_LIMIT_MIN_INTERVAL_MS) {
    throw new HttpsError("resource-exhausted", `Debes esperar un momento antes de realizar otra ${label}.`);
  }
  if (timestamps.length >= RATE_LIMIT_HOURLY_CAP) {
    throw new HttpsError("resource-exhausted", `Has alcanzado el límite de ${label} por hora. Intenta más tarde.`);
  }
  timestamps.push(now);
  await ref.set({ timestamps });
}

const rutKey = (rut) => {
  const clean = String(rut || "").replace(/\./g, "").replace(/-/g, "").trim().toUpperCase();
  return crypto.createHmac("sha256", RUT_HMAC_SECRET.value()).update(clean).digest("hex");
};
const transporter = (email, pass) => nodemailer.createTransport({ host: "smtp.gmail.com", port: 465, secure: true, auth: { user: email, pass: pass } });

const normalizeProviderId = (providerId) => {
  const key = String(providerId || "").trim().toLowerCase();
  if (key === "google" || key === "google.com") return "google.com";
  if (key === "microsoft" || key === "microsoft.com") return "microsoft.com";
  if (key === "password" || key === "email") return "email";
  return key;
};

const providerDisplayName = (providerId) => {
  const key = normalizeProviderId(providerId);
  if (key === "google.com") return "Google";
  if (key === "microsoft.com") return "Microsoft";
  if (key === "email") return "Correo y Contraseña";
  return providerId;
};

function mergeLinkedAccount(currentList, providerId, providerName, accountName, verificado, timestamp) {
  const cleanId = normalizeProviderId(providerId);
  const cleanName = providerName || providerDisplayName(cleanId);
  const list = Array.isArray(currentList) ? currentList : [];
  const existing = list.find((it) => it.providerId === cleanId);
  const entry = {
    providerId: cleanId,
    providerName: cleanName,
    accountName: accountName || (existing && existing.accountName) || "",
    linkedAt: existing && existing.linkedAt > 0 ? existing.linkedAt : timestamp,
    verificado: verificado || (existing && existing.verificado === true)
  };
  return list.filter((it) => it.providerId !== cleanId).concat(entry).sort((a, b) => (a.linkedAt || 0) - (b.linkedAt || 0));
}

async function findUserDocByEmailOrUid(email, uid) {
  if (uid) {
    const directSnap = await db.collection("usuarios").doc(String(uid)).get();
    if (directSnap.exists) {
      const data = directSnap.data() || {};
      if (!email) return { ref: directSnap.ref, data, id: directSnap.id };
      const normalizedEmail = String(email).trim().toLowerCase();
      const linkedMatches = (Array.isArray(data.linkedAccounts) ? data.linkedAccounts : []).some(
        (it) => String((it && it.accountName) || "").trim().toLowerCase() === normalizedEmail
      );
      if (String(data.correo || "").trim().toLowerCase() === normalizedEmail || linkedMatches) {
        return { ref: directSnap.ref, data, id: directSnap.id };
      }
    }
  }
  if (email) {
    const normalizedEmail = String(email).trim().toLowerCase();
    const userQuery = await db.collection("usuarios").where("correo", "==", normalizedEmail).limit(1).get();
    if (!userQuery.empty) {
      return { ref: userQuery.docs[0].ref, data: userQuery.docs[0].data(), id: userQuery.docs[0].id };
    }
  }
  return null;
}

// Los códigos de verificación y recuperación viven en codigos_verificacion/{usuario}_{tipo}, que solo
// lee el backend (sin regla en firestore.rules = acceso denegado). usuarios/{uid} lo puede leer cualquier
// usuario con sesión, así que ahí no se guarda nada del código.
const RESET_WINDOW_MS = 10 * 60 * 1000;
const codigoRef = (userId, prefix) => db.collection("codigos_verificacion").doc(`${userId}_${prefix}`);

// HMAC con un secreto del backend: aunque alguien viera el valor, no puede probar los 900.000 códigos posibles.
function hashCodigo(userId, prefix, code) {
  return crypto.createHmac("sha256", RUT_HMAC_SECRET.value()).update(`${prefix}:${userId}:${code}`).digest("hex");
}

function buildCodeEntry(userId, prefix, code, now, ttl) {
  return {
    tipo: prefix,
    code_hash: hashCodigo(userId, prefix, code),
    emission_time: now,
    expires_at: now + ttl,
    attempts: 0,
    verificado: false
  };
}

// Quita del documento público los datos de códigos que guardaban versiones anteriores.
function limpiarCodigosLegados(data, prefix) {
  const currentCodigos = Array.isArray(data && data.codigos) ? data.codigos : [];
  return {
    codigos: currentCodigos.filter((it) => it && it.tipo !== prefix),
    ...cleanupCodeFields(prefix)
  };
}

function cleanupCodeFields(prefix) {
  const fields = {};
  fields[`${prefix}_code_hash`] = admin.firestore.FieldValue.delete();
  fields[`${prefix}_emission_time`] = admin.firestore.FieldValue.delete();
  fields[`${prefix}_expires_at`] = admin.firestore.FieldValue.delete();
  fields[`${prefix}_attempts`] = admin.firestore.FieldValue.delete();
  fields[`${prefix}_verified`] = admin.firestore.FieldValue.delete();
  return fields;
}

async function sendEmailCode(email, type, uid) {
  const isRecovery = type === "recovery";
  const normalizedEmail = String(email || "").trim().toLowerCase();
  if (!EMAIL_RE.test(normalizedEmail)) {
    throw new HttpsError("invalid-argument", "Correo electrónico no válido.");
  }
  const ttl = isRecovery ? RECOVERY_TTL_MS : VERIFICATION_TTL_MS;
  const prefix = isRecovery ? "recovery" : "verification";
  const subject = isRecovery ? "Código de recuperación" : "Código de verificación";
  const user = await findUserDocByEmailOrUid(email, uid);
  if (!user) throw new HttpsError("not-found", "Usuario no registrado");

  await enforceRateLimit("code_" + normalizedEmail, "solicitud", false);

  const code = crypto.randomInt(100000, 1000000).toString();
  const now = Date.now();
  await codigoRef(user.id, prefix).set(buildCodeEntry(user.id, prefix, code, now, ttl));
  await user.ref.update(limpiarCodigosLegados(user.data, prefix));

  try {
    await transporter(GMAIL_EMAIL.value(), GMAIL_PASS.value()).sendMail({
      from: `"Cuidale App" <${GMAIL_EMAIL.value()}>`,
      to: email,
      subject: subject,
      text: `Tu código es: ${code}`,
      html: `<p>Tu código es: <b>${code}</b></p>`
    });
  } catch (mailError) {
    console.error("sendEmailCode mail error:", mailError);
    throw new HttpsError("internal", "No se pudo enviar el correo. Intenta nuevamente en unos minutos.");
  }
  return { success: true, expiresAt: now + ttl };
}

async function verifyEmailCode(email, code, type, uid) {
  const prefix = type === "recovery" ? "recovery" : "verification";
  if (!/^\d{6}$/.test(String(code || ""))) {
    throw new HttpsError("invalid-argument", "El código debe tener 6 dígitos.");
  }
  const user = await findUserDocByEmailOrUid(email, uid);
  if (!user) throw new HttpsError("not-found", "Usuario no encontrado");
  const data = user.data;

  // Transacción: varios intentos en paralelo no pueden saltarse el límite de intentos.
  const ref = codigoRef(user.id, prefix);
  const resultado = await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) return "no_solicitado";
    const entry = snap.data();
    if (Date.now() > entry.expires_at) return "expirado";
    if ((entry.attempts || 0) >= MAX_ATTEMPTS) return "agotado";
    const attempts = (entry.attempts || 0) + 1;
    const esperado = Buffer.from(String(entry.code_hash || ""), "hex");
    const recibido = Buffer.from(hashCodigo(user.id, prefix, code), "hex");
    const correcto = esperado.length === recibido.length && crypto.timingSafeEqual(esperado, recibido);
    if (!correcto) {
      tx.update(ref, { attempts });
      return attempts >= MAX_ATTEMPTS ? "agotado" : "incorrecto";
    }
    if (prefix === "recovery") {
      // Queda una ventana corta para cambiar la contraseña con este mismo código.
      tx.update(ref, { verificado: true, attempts, expires_at: Date.now() + RESET_WINDOW_MS });
    } else {
      tx.delete(ref);
    }
    return "ok";
  });
  if (resultado === "no_solicitado") throw new HttpsError("failed-precondition", "No solicitado");
  if (resultado === "expirado") throw new HttpsError("failed-precondition", "Expirado");
  if (resultado === "agotado") throw new HttpsError("resource-exhausted", "Máximo de intentos");
  if (resultado === "incorrecto") throw new HttpsError("permission-denied", "Código incorrecto");

  const now = Date.now();
  const updateSuccess = {
    ...limpiarCodigosLegados(data, prefix),
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  };

  const resolvedEmail = String(email || data.correo || "").trim().toLowerCase();

  if (type === "verification") {
    updateSuccess["verificado"] = true;
    updateSuccess["verification_verified"] = admin.firestore.FieldValue.delete();
    const mergedLinked = mergeLinkedAccount(data.linkedAccounts, "email", "", resolvedEmail, true, now);
    updateSuccess["linkedAccounts"] = mergedLinked;
    await user.ref.update(updateSuccess);
  } else {
    await user.ref.update(updateSuccess);
  }

  if (resolvedEmail) {
    await db.collection("rate_limits").doc("code_" + resolvedEmail).delete().catch(() => {});
  }

  return { success: true };
}

exports.sendRecoveryCode = onCall({ ...RUN_OPTIONS, enforceAppCheck: true, secrets: [GMAIL_EMAIL, GMAIL_PASS, RUT_HMAC_SECRET] }, async (req) => {
  return await sendEmailCode(String((req.data && req.data.email) || ""), "recovery", String((req.data && req.data.uid) || ""));
});
exports.verifyRecoveryCode = onCall({ ...RUN_OPTIONS, enforceAppCheck: true, secrets: [RUT_HMAC_SECRET] }, async (req) => {
  return await verifyEmailCode(req.data.email, req.data.code, "recovery", String(req.data.uid || ""));
});
exports.sendVerificationCode = onCall({ ...RUN_OPTIONS, enforceAppCheck: true, secrets: [GMAIL_EMAIL, GMAIL_PASS, RUT_HMAC_SECRET] }, async (req) => {
  return await sendEmailCode(String((req.data && req.data.email) || ""), "verification", String((req.data && req.data.uid) || ""));
});
exports.verifyVerificationCode = onCall({ ...RUN_OPTIONS, enforceAppCheck: true, secrets: [RUT_HMAC_SECRET] }, async (req) => {
  return await verifyEmailCode(req.data.email, req.data.code, "verification", String(req.data.uid || ""));
});

exports.confirmPasswordReset = onCall({ ...RUN_OPTIONS, enforceAppCheck: true }, async (req) => {
  const { email, newPassword } = req.data || {};
  if (typeof newPassword !== "string" || newPassword.length < 8 ||
      !/[A-Z]/.test(newPassword) || !/[^A-Za-z0-9]/.test(newPassword)) {
    throw new HttpsError("invalid-argument", "La contraseña debe tener al menos 8 caracteres, una mayúscula y un carácter especial.");
  }
  const uid = String((req.data && req.data.uid) || "");
  let targetEmail = String(email || "").trim().toLowerCase();
  const user = await findUserDocByEmailOrUid(targetEmail, uid);
  if (!user) throw new HttpsError("not-found", "Usuario no encontrado");
  if (!targetEmail) {
    targetEmail = String(user.data.correo || "").trim().toLowerCase();
  }
  if (!targetEmail) {
    throw new HttpsError("failed-precondition", "La cuenta no tiene un correo asociado.");
  }
  // El permiso para cambiar la contraseña lo da el código verificado, guardado solo en el backend.
  const ref = codigoRef(user.id, "recovery");
  const permitido = await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists || snap.data().verificado !== true || Date.now() > snap.data().expires_at) return false;
    tx.delete(ref); // se usa una sola vez
    return true;
  });
  if (!permitido) throw new HttpsError("permission-denied", "No verificado");

  const userAuth = await auth.getUserByEmail(targetEmail);
  await auth.updateUser(userAuth.uid, { password: newPassword });

  const updateData = {
    ...limpiarCodigosLegados(user.data, "recovery"),
    recovery_verified: admin.firestore.FieldValue.delete(),
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  };
  await user.ref.update(updateData);
  if (targetEmail) {
    await db.collection("rate_limits").doc("code_" + targetEmail).delete().catch(() => {});
  }
  return { success: true };
});

exports.reservarRut = onCall(
  { ...RUN_OPTIONS, enforceAppCheck: true, secrets: [RUT_HMAC_SECRET] },
  async (req) => {
    if (!req.auth || !req.auth.uid) {
      throw new HttpsError("unauthenticated", "Debes iniciar sesión.");
    }
    const uid = req.auth.uid;
    const rut = String((req.data && req.data.rut) || "");
    const clean = rut.replace(/\./g, "").replace(/-/g, "").trim().toUpperCase();
    if (!RUT_RE.test(clean)) {
      throw new HttpsError("invalid-argument", "RUT no válido.");
    }
    const email = String((req.data && req.data.email) || req.auth.token.email || "").trim().toLowerCase();
    const key = rutKey(clean);
    const indiceRef = db.collection("rut_indice").doc(key);

    await db.runTransaction(async (tx) => {
      const snap = await tx.get(indiceRef);
      if (snap.exists && snap.data().uid !== uid) {
        throw new HttpsError("already-exists", "Este RUT ya está registrado.");
      }
      tx.set(indiceRef, {
        uid,
        correo: email,
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      }, { merge: true });
    });

    return { ok: true, rutKey: key };
  }
);

exports.resolveAccountByRut = onCall(
  { ...RUN_OPTIONS, enforceAppCheck: true, secrets: [RUT_HMAC_SECRET] },
  async (req) => {
    const rut = String((req.data && req.data.rut) || "");
    const clean = rut.replace(/\./g, "").replace(/-/g, "").trim().toUpperCase();
    if (!RUT_RE.test(clean)) {
      throw new HttpsError("invalid-argument", "RUT no válido.");
    }
    await enforceRateLimit("rut_" + clean, "consulta");

    const key = rutKey(clean);
    let doc = null;

    // 1. Búsqueda O(1) en índice dedicado rut_indice/{rutKey}
    const indiceSnap = await db.collection("rut_indice").doc(key).get();
    if (indiceSnap.exists && indiceSnap.data().uid) {
      const userSnap = await db.collection("usuarios").doc(indiceSnap.data().uid).get();
      if (userSnap.exists) doc = userSnap;
    }

    // 2. Fallback por rut_key en usuarios/{uid}
    if (!doc) {
      const query = await db.collection("usuarios").where("rut_key", "==", key).limit(1).get();
      if (!query.empty) {
        doc = query.docs[0];
        await db.collection("rut_indice").doc(key).set({
          uid: doc.id,
          correo: String((doc.data() && doc.data().correo) || "").trim().toLowerCase(),
          updatedAt: admin.firestore.FieldValue.serverTimestamp()
        }, { merge: true }).catch(() => {});
      }
    }

    if (!doc) throw new HttpsError("not-found", "RUT no encontrado.");

    const data = doc.data() || {};
    const email = String(data.correo || "");
    if (!email) throw new HttpsError("not-found", "La cuenta no tiene un correo asociado.");
    let hasPassword = Array.isArray(data.linkedAccounts)
      ? data.linkedAccounts.some((a) => a.providerId === "email")
      : false;

    if (!hasPassword) {
      try {
        const authUser = await auth.getUserByEmail(email);
        hasPassword = authUser.providerData.some(
          (p) => p.providerId === "password" || p.providerId === "email"
        );
      } catch (e) {
        console.error("resolveAccountByRut: al verificar proveedores:", e);
      }
    }

    return {
      ok: true,
      email,
      hasPassword,
      verified: data.verificado === true,
      rutKey: key
    };
  }
);

exports.maintainRutKey = onDocumentWritten(
  { document: "usuarios/{userId}", secrets: [RUT_HMAC_SECRET] },
  async (event) => {
    const after = event.data.after.exists ? event.data.after.data() : null;
    if (!after) return;
    const rut = String(after.rut || "");
    if (!rut) return;
    const key = rutKey(rut);
    if (!after.rut_key) {
      await event.data.after.ref.update({ rut_key: key }).catch(() => {});
    }
    await db.collection("rut_indice").doc(key).set({
      uid: event.params.userId,
      correo: String(after.correo || "").trim().toLowerCase(),
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    }, { merge: true }).catch(() => {});
  }
);

const LOCAL_NOTIFICATION_TYPES = ["recordatorio_tarea", "tarea_atrasada"];

function buildNotificationContent(type, data) {
  const notifData = data || {};
  const title = notifData.title || notifData.titulo;
  const body = notifData.text || notifData.body || notifData.texto;

  const cases = {
    nuevo_mensaje: {
      title: title || (notifData.emisorNombre ? `Mensaje de ${notifData.emisorNombre}` : "Nuevo Mensaje"),
      body: body || (notifData.chatNombre ? `${notifData.chatNombre}: Has recibido un nuevo mensaje.` : "Has recibido un nuevo mensaje."),
      target: "CHAT_DETAIL"
    },
    solicitud_vinculo: {
      title: title || "Nueva Solicitud de Vínculo",
      body: body || "Un usuario desea conectar contigo para coordinar cuidados.",
      target: "NOTIFICATIONS"
    },
    vinculo_aceptado: {
      title: title || "¡Solicitud Aceptada!",
      body: body || "Tu solicitud fue aceptada. Ya puedes chatear.",
      target: "CHATS"
    },
    postulacion_recibida: {
      title: title || "Nueva Postulación Recibida",
      body: body || "Un cuidador se ha postulado a tu solicitud de servicio.",
      target: "NOTIFICATIONS"
    },
    postulacion_aceptada: {
      title: title || "¡Postulación Aceptada!",
      body: body || "Tu postulación de cuidado fue aceptada.",
      target: "SOLICITUDES"
    },
    cuidador_asignado: {
      title: title || "Cuidador asignado",
      body: body || "El cuidador aceptó la solicitud y el contrato ya está activo.",
      target: "SOLICITUDES"
    },
    modificacion_horario_propuesta: {
      title: title || "Cambio de horario propuesto",
      body: body || "Abre Cambios para revisar el hilo.",
      target: "CAMBIOS_HORARIO"
    },
    modificacion_horario_respuesta: {
      title: title || "Respuesta a cambio de horario",
      body: body || "Abre Cambios para revisar el hilo.",
      target: "CAMBIOS_HORARIO"
    },
    servicio_finalizado: {
      title: title || "Servicio Finalizado",
      body: body || "El servicio de cuidado ha sido finalizado.",
      target: "SOLICITUDES"
    },
    tarea_finalizada: {
      title: title || "Tarea Finalizada",
      body: body || "Se ha completado una tarea del servicio.",
      target: "SOLICITUDES"
    },
    tarea_postergada: {
      title: title || "Tarea Postergada",
      body: body || "Se ha postergado una tarea del servicio.",
      target: "SOLICITUDES"
    },
    turno_finalizado: {
      title: title || "Turno Finalizado",
      body: body || "El cuidador ha completado el turno de hoy.",
      target: "SOLICITUDES"
    },
    configuracion_cuenta: {
      title: title || "Gestión de Cuenta",
      body: body || "Se realizó una actualización en la configuración de tu cuenta.",
      target: "NOTIFICATIONS"
    },
    nuevo_usuario_zona: {
      title: title || "Nuevo usuario en tu zona",
      body: body || "Se ha registrado un nuevo usuario cerca de ti.",
      target: "OTHER_FICHA"
    }
  };
  return cases[type] || {
    title: title || "Notificación de CuidaleApp",
    body: body || "Tienes una nueva actualización en la aplicación.",
    target: "MAIN"
  };
}

async function resolveRecipientToken(userId) {
  const userDoc = await db.collection("usuarios").doc(userId).get();
  if (!userDoc.exists) return null;
  return { data: userDoc.data() || {}, ref: userDoc.ref };
}

exports.sendPushNotification = onDocumentCreated(
  { ...RUN_OPTIONS, document: "usuarios/{userId}/notificaciones/{notifId}" },
  async (event) => {
    const notification = (event.data && typeof event.data.data === "function") ? event.data.data() : null;
    const userId = event.params.userId;
    if (!notification) return;

    try {
      const resolved = await resolveRecipientToken(userId);
      if (!resolved || !resolved.data.fcmToken) {
        console.error("sendPushNotification: sin fcmToken para usuario", userId);
        return;
      }
      const fcmToken = resolved.data.fcmToken;

      const type = notification.tipo || "mensaje";
      const emitter = String(notification.emisor || "");
      const receiver = String(notification.receptor || userId || "");
      if (LOCAL_NOTIFICATION_TYPES.includes(type) && (!receiver || !emitter || receiver === emitter)) {
        return;
      }
      const content = buildNotificationContent(type, notification.data || {});
      const receiverUid = String(notification.receptor || userId || "");
      const notifId = String(event.params.notifId || "");

      let senderName = (notification.data || {}).emisorNombre || "";
      let senderPhoto = (notification.data || {}).emisorFoto || "";
      if (notification.emisor && (!senderName || !senderPhoto)) {
        try {
          const senderDoc = await db.collection("usuarios").doc(String(notification.emisor)).get();
          if (senderDoc.exists) {
            const senderData = senderDoc.data() || {};
            if (!senderName) senderName = senderData.nombre || "";
            if (!senderPhoto) senderPhoto = senderData.fotoUrl || "";
          }
        } catch (e) {
          console.error("Error enriqueciendo emisor:", e);
        }
      }

      const dataPayload = {
        tipo: String(type),
        emisor: String(notification.emisor || ""),
        receptor: receiverUid,
        TARGET_SCREEN: content.target,
        click_action: "FLUTTER_NOTIFICATION_CLICK",
        notifId: notifId
      };
      if (senderName) dataPayload.emisorNombre = senderName;
      if (senderPhoto) dataPayload.emisorFoto = senderPhoto;

      const notifData = notification.data || {};
      if (typeof notifData === "object") {
        for (const [key, value] of Object.entries(notifData)) {
          if (value !== undefined && value !== null) {
            dataPayload[key] = String(value);
          }
        }
      }


      const message = {
        token: fcmToken,
        data: dataPayload,
        android: {
          priority: "high"
        }
      };

      await admin.messaging().send(message);
    } catch (error) {
      console.error("Error sending push notification:", error);
    }
  }
);

const NOMBRES_PLACEHOLDER = ["cuidador", "usuario", "representante", "n/a", "sin nombre"];

/**
 * Convierte un campo de fecha de Firestore a milisegundos.
 * @param {*} valor Timestamp, número o string ISO.
 * @return {number} Milisegundos desde epoch, o 0 si no se puede interpretar.
 */
function fechaMs(valor) {
  if (!valor) return 0;
  if (typeof valor === "number") return valor;
  if (typeof valor.toMillis === "function") return valor.toMillis();
  if (valor instanceof Date) return valor.getTime();
  const parsed = Date.parse(String(valor));
  return Number.isNaN(parsed) ? 0 : parsed;
}

/**
 * Avisa a los usuarios de la misma comuna (rol contrario) que un nuevo perfil ya es visible.
 * Solo se notifica a cuentas creadas ANTES del perfil nuevo, y una única vez por perfil
 * (marca `zonaNotificadaAt` en el documento del usuario).
 * @param {string} userId UID del usuario que acaba de volverse visible.
 * @return {Promise<void>} No devuelve nada; los errores se registran en consola.
 */
async function notificarUsuarioVisible(userId) {
  if (!userId) return;

  const userRef = db.collection("usuarios").doc(userId);
  const userSnap = await userRef.get();
  if (!userSnap.exists) return;

  const nuevo = userSnap.data() || {};
  if (!nuevo.rol || !nuevo.comuna) return;
  if (nuevo.zonaNotificadaAt) return;

  const nombre = String(nuevo.nombre || nuevo.nombre_completo || "").trim();
  if (!nombre || NOMBRES_PLACEHOLDER.includes(nombre.toLowerCase())) return;

  if (nuevo.rol === "cuidador") {
    const fotoUrl = String(nuevo.fotoUrl || nuevo.foto || "").trim();
    if (!fotoUrl) return;
  }

  const fichaSnap = await db.collection("fichas").doc(userId).get();
  if (!fichaSnap.exists) return;

  // Se marca antes de enviar, en una transacción: los dos triggers (usuarios y fichas) pueden correr a la vez
  // y solo uno debe enviar los avisos.
  const reclamado = await db.runTransaction(async (tx) => {
    const actual = await tx.get(userRef);
    if (!actual.exists || actual.data().zonaNotificadaAt) return false;
    tx.update(userRef, { zonaNotificadaAt: Date.now() });
    return true;
  }).catch(() => false);
  if (!reclamado) return;

  const creadoNuevo = fechaMs(nuevo.createdAt);
  const targetRol = nuevo.rol === "cuidador" ? "representante" : "cuidador";

  try {
    const matches = await db.collection("usuarios")
      .where("rol", "==", targetRol)
      .where("comuna", "==", nuevo.comuna)
      .limit(50)
      .get();

    const envios = matches.docs.map(async (doc) => {
      const userData = doc.data() || {};
      if (doc.id === userId || userData.uid === nuevo.uid) return null;
      if (!userData.fcmToken) return null;

      // Solo cuentas que ya existían antes de este perfil: nada de retroactivos.
      const creadoDestino = fechaMs(userData.createdAt);
      if (creadoNuevo > 0 && creadoDestino > creadoNuevo) return null;

      const title = targetRol === "cuidador" ? "¡Nuevo Cuidador en tu zona!" : "¡Nueva Familia busca ayuda!";
      const body = `${nombre} se ha unido cerca de ti. Toca para ver su perfil.`;

      const message = {
        token: userData.fcmToken,
        notification: { title, body },
        data: {
          tipo: "nuevo_usuario_zona",
          uid: String(nuevo.uid || userId),
          emisor: String(nuevo.uid || userId),
          TARGET_SCREEN: "OTHER_FICHA"
        },
        android: {
          priority: "high",
          notification: { channelId: "cuidale_alerts", sound: "default" }
        }
      };

      const notifRef = doc.ref.collection("notificaciones").doc();
      await notifRef.set({
        id: notifRef.id,
        tipo: "nuevo_usuario_zona",
        emisor: String(nuevo.uid || userId),
        receptor: doc.id,
        timestamp: Date.now(),
        leida: false,
        data: { title, text: body, uid: String(nuevo.uid || userId) }
      }).catch((e) => console.error("Error guardando notificación in-app:", e));

      return admin.messaging().send(message);
    });

    await Promise.all(envios);
  } catch (error) {
    console.error("Error notificarUsuarioVisible:", error);
  }
}

// Se dispara al crear la cuenta y en cada edición (completar datos, subir foto).
// La marca `zonaNotificadaAt` evita avisos duplicados.
exports.notifyMatchingUsers = onDocumentWritten(
  { ...RUN_OPTIONS, document: "usuarios/{userId}" },
  async (event) => {
    if (!event.data.after.exists) return;
    try {
      await notificarUsuarioVisible(event.params.userId);
    } catch (error) {
      console.error("Error notifyMatchingUsers:", error);
    }
  }
);

// Crear la ficha también vuelve visible al usuario: reintenta el aviso.
exports.notifyMatchingUsersOnFicha = onDocumentWritten(
  { ...RUN_OPTIONS, document: "fichas/{userId}" },
  async (event) => {
    if (!event.data.after.exists) return;
    try {
      await notificarUsuarioVisible(event.params.userId);
    } catch (error) {
      console.error("Error notifyMatchingUsersOnFicha:", error);
    }
  }
);

// ---------------- Perfil público ----------------
// usuarios/{uid} solo lo lee su dueño (tiene RUT, correo, teléfono, token de notificaciones y listas personales).
// Lo que otros usuarios necesitan ver (nombre, foto, rol, comuna, formación, etc.) se copia a perfiles/{uid},
// que la app lee para mostrar perfiles ajenos, buscar cuidadores o pintar el mapa.
const CAMPOS_PRIVADOS_USUARIO = new Set([
  "correo", "rut", "rut_key", "telefono", "fcmToken", "favoritos", "no_deseados", "guardados",
  "linkedAccounts", "accountHistory", "rateLimits", "codigos", "zonaNotificadaAt"
]);
const PREFIJOS_PRIVADOS_USUARIO = ["recovery_", "verification_"];

function perfilPublico(uid, datos) {
  const perfil = {};
  for (const [campo, valor] of Object.entries(datos || {})) {
    if (CAMPOS_PRIVADOS_USUARIO.has(campo)) continue;
    if (PREFIJOS_PRIVADOS_USUARIO.some((prefijo) => campo.startsWith(prefijo))) continue;
    perfil[campo] = valor;
  }
  perfil.uid = uid;
  return perfil;
}

exports.sincronizarPerfilPublico = onDocumentWritten(
  { ...RUN_OPTIONS, document: "usuarios/{userId}" },
  async (event) => {
    const userId = event.params.userId;
    const ref = db.collection("perfiles").doc(userId);
    if (!event.data.after.exists) {
      await ref.delete();
      return;
    }
    await ref.set(perfilPublico(userId, event.data.after.data()));
  }
);

exports.crearBilleteraUsuario = onDocumentCreated(
  { ...RUN_OPTIONS, document: "usuarios/{userId}" },
  async (event) => {
    const userId = event.params.userId;
    if (!userId) return;
    try {
      const billeteraRef = db.collection("billetera").doc(userId);
      const snap = await billeteraRef.get();
      if (!snap.exists) {
        await billeteraRef.set({
          uid: userId,
          saldo: 0,
          actualizadoAt: admin.firestore.FieldValue.serverTimestamp()
        }, { merge: true });
      }
    } catch (error) {
      console.error("Error crearBilleteraUsuario:", error);
    }
  }
);

const {
  iniciarCobroTurno,
  revisarTerminosContrato,
  webhookMercadoPago,
  retornoPago,
  crearRecarga,
  iniciarCobro,
  responderCambiosCobro,
  pagarCobro,
  retirarSaldo,
  registrarCuentaDestino,
  webhookMercadoPagoPayout,
  iniciarOauthMp,
  canjearOauthMp,
  retornoOauthMp,
  desvincularMp,
  cancelarRecarga,
  cancelarOauthMp,
  sincronizarMisRecargas,
  sincronizarRecargasPendientes,
  sincronizarAccesoSalud
} = require("./pagos");

exports.publicarResena = require("./pagos").publicarResena;
exports.revisarMensajeChat = require("./censura").revisarMensajeChat;
exports.iniciarCobroTurno = iniciarCobroTurno;
exports.revisarTerminosContrato = revisarTerminosContrato;
exports.sincronizarAccesoSalud = sincronizarAccesoSalud;
exports.webhookMercadoPago = webhookMercadoPago;
exports.retornoPago = retornoPago;
exports.crearRecarga = crearRecarga;
exports.iniciarCobro = iniciarCobro;
exports.responderCambiosCobro = responderCambiosCobro;
exports.pagarCobro = pagarCobro;
exports.retirarSaldo = retirarSaldo;
exports.registrarCuentaDestino = registrarCuentaDestino;
exports.webhookMercadoPagoPayout = webhookMercadoPagoPayout;
exports.iniciarOauthMp = iniciarOauthMp;
exports.canjearOauthMp = canjearOauthMp;
exports.retornoOauthMp = retornoOauthMp;
exports.desvincularMp = desvincularMp;
exports.cancelarRecarga = cancelarRecarga;
exports.cancelarOauthMp = cancelarOauthMp;
exports.sincronizarMisRecargas = sincronizarMisRecargas;
exports.sincronizarRecargasPendientes = sincronizarRecargasPendientes;
