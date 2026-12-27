# Lector QR de la puerta (`infra/qr-reader`)

Puente entre el lector GM65 (USB, modo HID) de una Raspberry Pi y el check-in `QR` de la API.
Diseño y decisiones: [ADR-0050](../../docs/adr/0050-lector-qr-raspberry-pi.md) (issue #357).

> **Estado: PR 2 de 3.** Está el núcleo del puente: configuración, extracción del `sessionId`,
> cliente del check-in, traducción de cada respuesta a un mensaje en español y el punto de entrada
> `bin/qr-bridge.js`. Todavía **no** hay zumbador, unidad `systemd` ni rotación de la credencial:
> llegan en el PR 3 de #357. Por ahora el resultado de cada escaneo se escribe en el registro
> (stdout/stderr).

## Cómo funciona

Cada escaneo del GM65 es un texto `qr:<studentId>:<sessionId>:<jti>:<exp>`. El puente:

1. toma el `sessionId` (tercer campo separado por `:`, un UUID); si el texto no tiene esa forma
   responde «QR con formato inválido» y **no** llama a la API;
2. hace `POST {apiBaseUrl}/api/v1/physical/sessions/{sessionId}/check-ins` con
   `{"type":"QR","qrCredentials":"<texto leído, sin tocar>","deviceId":"…","deviceToken":"…"}`.
   No envía ninguna cabecera de autenticación ni usa tokens de usuario;
3. traduce la respuesta a una de tres categorías (`accepted`, `rejected`, `offline`) con un mensaje
   en español, que hoy se escribe en el registro y en el PR 3 hará sonar el zumbador.

El puente **no verifica** la firma, el vencimiento ni ningún otro dato del QR: eso lo hace la API.

Decisiones de comportamiento:

| Tema | Decisión |
|---|---|
| Timeout | 5000 ms por pedido (`requestTimeoutMs`); incluye conexión y respuesta completa |
| Redirecciones | No se siguen: un `3xx` es un rechazo |
| Cuerpo de respuesta | Se lee hasta 16 KiB; un `201`/`200` es aceptado aunque el cuerpo sea más grande |
| `409 ALREADY_PROCESSING` | Se reintenta **una sola vez** tras 500 ms (`conflictRetryDelayMs`); si vuelve a fallar se informa el segundo resultado |
| `429` y `503` | No se reintentan. Se respeta `Retry-After` (segundos o fecha HTTP), acotado a 1 s – 5 min; sin cabecera, 30 s. Mientras dura la espera, los escaneos se responden en local («Demasiados intentos, esperá») sin llamar a la API |
| Sin conexión (red, DNS, timeout) | Se avisa y **no se encola nada**: un check-in tardío cae fuera de la ventana. El alumno pide el ingreso a la recepción (`/gestion/recepcion`) |
| Doble lectura | Un texto idéntico repetido dentro de 2 s del primero (`duplicateWindowMs`), o mientras su pedido sigue en curso, se ignora: sin segunda llamada ni segundo aviso. La ventana es fija desde la primera lectura |
| QR de más de 512 caracteres | «Formato inválido» en local (es el tope que la API ya rechaza con `400`) |

## Configuración

Archivo JSON con permisos `0600`. La ruta se pasa con `--config <ruta>` o con la variable de entorno
`QR_READER_CONFIG` (el argumento gana). Hay un ejemplo con valores de relleno en
[`config.example.json`](config.example.json):

```json
{
  "apiBaseUrl": "https://api.ejemplo.test",
  "deviceId": "00000000-0000-0000-0000-000000000000",
  "deviceToken": "REEMPLAZAR-con-el-valor-que-muestra-el-alta-del-dispositivo"
}
```

```bash
sudo install -d -m 700 /etc/menta-qr-reader          # la ruta es solo una sugerencia
sudo cp config.example.json /etc/menta-qr-reader/config.json
sudo chmod 600 /etc/menta-qr-reader/config.json      # obligatorio
```

| Campo | Obligatorio | Descripción |
|---|---|---|
| `apiBaseUrl` | sí | URL base de la API. Debe ser `https`; `http` solo se acepta para `127.0.0.1`, `localhost` o `::1`. Sin usuario, query ni fragmento |
| `deviceId` | sí | UUID del dispositivo registrado en `POST /api/v1/admin/physical/devices` |
| `deviceToken` | sí | Credencial del dispositivo (se muestra una sola vez al registrarlo o rotarlo) |
| `requestTimeoutMs` | no | Timeout por pedido, 1–60000 (default `5000`) |
| `conflictRetryDelayMs` | no | Espera antes del único reintento por `409`, 0–10000 (default `500`) |
| `duplicateWindowMs` | no | Ventana de doble lectura, 0–60000 (default `2000`; `0` la desactiva) |
| `devicePath` | no | Dispositivo `/dev/input/eventX` del GM65; si se omite se detecta solo |

El programa **se niega a arrancar** si el archivo tiene algún permiso para grupo u otros (aparece
`chmod 600 <ruta>` en el error), si falta un campo obligatorio, si hay un campo desconocido o si la
URL no es `https`. Ningún mensaje de error ni línea de registro incluye la credencial: el objeto de
configuración la guarda como propiedad no enumerable (no sale en `JSON.stringify`, `util.inspect`
ni `String()`) y el registro enmascara cualquier aparición como `[REDACTED]`.

## Ejecutar a mano

```bash
cd infra/qr-reader
node bin/qr-bridge.js --config /etc/menta-qr-reader/config.json
# equivalente: QR_READER_CONFIG=/etc/menta-qr-reader/config.json npm start
```

El usuario necesita leer `/dev/input/event*` (en la Pi: `sudo usermod -aG input <usuario>` y volver
a iniciar sesión). Ctrl+C o `SIGTERM` apagan el programa de forma ordenada, esperando los check-ins
en curso. Códigos de salida: `0` apagado normal, `1` error fatal del lector (p. ej. sin permiso sobre
el dispositivo), `64` opción inválida, `78` configuración inválida.

Cada línea del registro es una sola línea `clave=valor` (apta para `journalctl`):

```
ts=2026-12-27T20:15:30.123Z level=info event=start config=/etc/menta-qr-reader/config.json deviceId=… api=https://… devicePath=auto node=v20.11.0
ts=2026-12-27T20:15:41.870Z level=info event=check_in index=1 session=<uuid> qr=9f2c41ab category=accepted code=CHECKED_IN attempts=1
ts=2026-12-27T20:15:41.871Z level=info event=notify category=accepted code=CHECKED_IN msg="Ingreso registrado"
```

`qr` es una huella corta (8 hex del SHA-256) del texto leído, solo para correlacionar; nunca se
registra el QR completo, el `studentId` ni la credencial. `info` va a stdout; `warn` y `error`, a stderr.

## Resultado de cada respuesta

| Respuesta de la API | `code` | Categoría | Mensaje |
|---|---|---|---|
| `201` | `CHECKED_IN` | `accepted` | Ingreso registrado |
| `200` (replay idempotente) | `ALREADY_CHECKED_IN` | `accepted` | El ingreso ya estaba registrado |
| `403` | `CAPACITY_ASSIGNMENT_REQUIRED` | `rejected` | El alumno no tiene un cupo confirmado para esta clase |
| `400` | `INVALID_QR_CREDENTIAL` | `rejected` | QR inválido: está mal formado o no corresponde a esta clase |
| `410` | `EXPIRED_QR_CREDENTIAL` | `rejected` | QR vencido: el alumno tiene que actualizarlo en la app |
| `403` | `OUTSIDE_CHECK_IN_WINDOW` | `rejected` | Fuera del horario de ingreso de la clase |
| `403` | `SESSION_CANCELLED` | `rejected` | La clase fue cancelada |
| `404` | `SESSION_NOT_FOUND` | `rejected` | La clase no existe |
| `401` | `INVALID_DEVICE_TOKEN` | `rejected` | Credencial del lector inválida: revisá `deviceId` y `deviceToken` de la configuración |
| `401` | `DEVICE_REVOKED` | `rejected` | El lector fue revocado: hay que registrarlo de nuevo |
| `401` | `DEVICE_EXPIRED` | `rejected` | La credencial del lector venció: hay que registrarlo de nuevo |
| `409` (tras el reintento) | `ALREADY_PROCESSING` | `rejected` | El ingreso se está procesando en otro lector: probá de nuevo en unos segundos |
| `400` | `INVALID_REQUEST` | `rejected` | La API rechazó la solicitud por datos inválidos |
| `429` | `CHECK_IN_RATE_LIMITED` | `rejected` | Demasiados intentos, esperá N s antes de volver a escanear |
| `503` | `CHECK_IN_DEGRADED` | `rejected` | Servicio de check-in no disponible por el momento, reintentá en N s |
| Sin respuesta (red, DNS, timeout) | `OFFLINE` | `offline` | Sin conexión con la API: el ingreso NO se registró. Pedí el ingreso a la recepción |
| Cualquier otro estado o código | el `code` de la API, o `HTTP_<estado>` | `rejected` | Respuesta inesperada de la API (HTTP `<estado>`, `<code>`) |
| Texto que no es un QR de ingreso (local) | `INVALID_QR_FORMAT` | `rejected` | QR con formato inválido |
| Dentro de una espera de `Retry-After` (local) | `RATE_LIMITED_LOCAL` | `rejected` | Demasiados intentos, esperá |

Las categorías son las que el zumbador del PR 3 convertirá en tres patrones de sonido (ADR-0050,
decisión 7).

## Qué falta (PR 3 de #357)

- Zumbador por GPIO con tres patrones (aceptado, rechazado, sin conexión), con una implementación
  falsa para los tests. Se enchufa como `notifier` (hoy `createLogNotifier` solo escribe el mensaje).
- Unidad `systemd`, instalación en la Pi y rotación de la credencial (`rotate-secret`).
- Respaldo manual documentado en `/gestion/recepcion` y paso del ADR-0050 a *Aceptado*.

## Origen del código

`lib/` y `test/` se copiaron del repositorio
[`node-gm65-qr-reader`](https://github.com/urrestarazu-alejandro/node-gm65-qr-reader)
(licencia MIT, mismo autor) en el commit `975585f` (merge cuyo árbol es idéntico al de `32868d5`),
según la decisión 10 del ADR-0050.

- Copiados: `lib/keymap.js`, `lib/reader.js`, `lib/domain/*`, `lib/infrastructure/*` y todos los
  archivos de `test/`.
- No copiados: el CLI `gm65.js` (el puente tiene su propio punto de entrada, `bin/qr-bridge.js`),
  su README, `CLAUDE.md`, `.gitignore` y `.idea/`.

**Desde ahora esta copia es la fuente de verdad** dentro de este repositorio: no se sincroniza con
el repositorio externo y los cambios se hacen aquí, junto con el contrato del check-in.

### Divergencias respecto al commit `975585f`

- `test/reader.test.js` y `test/domain/ScanBuffer.test.js` ya no son una copia literal. Varios tests
  dejaban un `bufferTimeout` de 60 s pendiente (agregaban caracteres sin llegar a `flush()`, `clear()`
  ni `stop()`), y ese timer mantenía vivo el proceso: `npm test` tardaba ~60 s. Ahora cada lector y
  cada buffer creado en un test se detiene (`stop()`/`clear()`) en un `afterEach`. `lib/` no cambió: ya
  limpiaba el timer en `stop()` y `clear()`. La suite tarda menos de un segundo.

## Estructura

```
infra/qr-reader/
├── bin/qr-bridge.js    # punto de entrada: configuración → lector GM65 → puente
├── src/                # config, qr, client, outcome, bridge, logger, notifier (sin hardware)
├── lib/                # lector GM65 (copiado, ver «Origen del código»)
└── test/               # un archivo de test por módulo; test/helpers/fakeApi.js simula la API
```

## Tests

```bash
cd infra/qr-reader
npm test
```

Usa el runner nativo de Node (`node --test`, sin dependencias npm; requiere Node 18 o superior).
El cliente se prueba contra un servidor HTTP local, y ningún test necesita el hardware.
El job de CI `qr-reader-tests` lo ejecuta solo cuando cambia algo bajo `infra/qr-reader/`.
