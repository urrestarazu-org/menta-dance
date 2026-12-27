# ADR-0050: Lector QR de la puerta con una Raspberry Pi y un módulo GM65

**Estado:** Propuesto
**Fecha:** 2026-12-04
**Decisores:** Arquitectura y equipo de Physical

## Contexto y Problema

La API procesa el check-in por QR desde #266: `POST /api/v1/physical/sessions/{sessionId}/check-ins`
autentica al lector con `deviceId` y `deviceToken` en el cuerpo del request (sin `Authorization` ni
cabeceras nuevas), valida el QR del alumno y registra la asistencia. Los alumnos ya generan ese QR
desde la app Android (pantalla de acceso, #375), que lo renueva antes de que venza.

Falta el eslabón del medio: nadie lee el QR de la pantalla del celular y llama a la API. El issue #357
lo planteó como un «modo lector» dentro de la app Android (cámara con ML Kit o ZXing), con una
alternativa de página web de kiosco.

El lector real que se va a usar es otro: un módulo **GM65** (lector de códigos 1D/2D con salida USB)
conectado por USB a una **Raspberry Pi con conexión a Internet y sin pantalla**. El GM65 decodifica y
entrega el texto leído; no hay ninguna pieza que lo envíe a la API.

La idea de uso es que **la recepcionista no se ocupe de la puerta**: el alumno muestra el QR en su
celular, el lector registra la asistencia contra la API y avisa con un sonido. Hoy **no hay molinete**:
el lector solo hace sonar un zumbador, y el celular del alumno muestra una pantalla de confirmación
cuando el ingreso quedó registrado. Solo cuando el lector tiene un problema técnico, el alumno le pide
el ingreso a la recepcionista, que lo registra a mano desde su PC en `/gestion/recepcion` (check-in
manual, ya existente).

El check-in tiene además una limitación de diseño: la ruta pide el `sessionId`, y ningún endpoint
accesible solo con la credencial de un dispositivo dice cuál es la sesión en curso. El dispositivo
tampoco está atado a un curso o aula: cualquier dispositivo activo puede registrar cualquier sesión.

## Factores Clave (Decision Drivers)

* El hardware del lector ya existe y funciona; la decisión debe aprovecharlo, no reemplazarlo.
* La Pi no tiene pantalla: el aviso en la puerta es solo sonoro (zumbador). El resultado visible lo
  tiene que dar el celular del alumno.
* Un registro nunca se pierde ni se hace en silencio: sin conexión o ante un error, el lector lo avisa
  y no encola nada.
* No se debe cambiar el contrato del check-in ni agregar endpoints para esto (el límite de #357).
* El lector nunca debe recibir tokens de usuario.
* El diseño debe permitir sumar un molinete más adelante sin rehacerlo.
* Estrategia V0: sin compatibilidad hacia atrás, pero el alcance debe ser corto y demostrable en la demo
  de #380.
* El `qrCredentials` actual es un formato provisorio (`qr:<studentId>:<sessionId>:<jti>:<exp>`, sin
  HMAC) que será reemplazado; el cliente no debería depender de más de lo imprescindible.

## Opciones Consideradas

### Opción 1: Modo lector dentro de la app Android (la propuesta original de #357)

* **Descripción:** cámara del celular con ML Kit o ZXing, `deviceId` y `deviceToken` guardados en
  Keystore, sesión elegida por la persona que opera.
* **Pros:**
  * Reutiliza la infraestructura de la app (Hilt, OkHttp, Keystore).
* **Contras:**
  * Ignora el lector físico que ya funciona.
  * La app hoy expulsa a todo usuario que no sea alumno; haría falta un modo y una navegación nuevos.
  * No hay cámara ni escáner en las dependencias, ni permiso `CAMERA`, ni pruebas de UI.
  * Escanear la pantalla de un celular con otro celular es más lento e incómodo que un lector fijo.

### Opción 2: Página de kiosco en el BFF con el GM65 como teclado

* **Descripción:** el GM65 «escribe» el QR en un campo enfocado de una página del BFF, que llama al
  check-in con una credencial de dispositivo guardada en el servidor.
* **Pros:**
  * La sesión sale de la pantalla de recepción.
* **Contras:**
  * Exige una pantalla y un navegador abierto en el equipo donde está el lector (la Pi no tiene), y
    una persona que opere la pantalla: contradice que la recepcionista no se ocupe de la puerta.
  * Lleva el secreto de un dispositivo al servidor web, que es compartido por todas las pantallas.
  * Mezcla en el BFF una responsabilidad de hardware.

### Opción 3: Programa en la Raspberry Pi que lee el GM65 y llama a la API (elegida)

* **Descripción:** un servicio chico en la Pi lee cada escaneo del GM65 y hace el `POST` de check-in
  con la credencial del dispositivo, guardada en la propia Pi. Avisa el resultado con un zumbador.
* **Pros:**
  * Aprovecha el lector real y no necesita pantalla, cámara ni cambios en el BFF.
  * El secreto vive solo en el dispositivo que lo usa; cada lector puede tener el suyo y se revoca por
    separado.
  * La API no cambia.
* **Contras:**
  * Hay que escribir, instalar y mantener un programa fuera de los módulos Gradle.
  * Sin pantalla, el aviso en la puerta se limita a patrones de sonido.

### Cómo elige el programa la sesión controlada

| Variante | Cómo funciona | Contras |
|---|---|---|
| **A. Login del personal** | La recepcionista inicia sesión y elige de la agenda | El lector recibiría un token de usuario (rompe un límite) y no hay pantalla donde elegir |
| **B. `sessionId` fijo por configuración** | Se edita la Pi para cada clase | Insostenible operativamente |
| **C. Endpoint nuevo por dispositivo** | `POST` con la credencial devuelve las sesiones en ventana | Cambia la API, fuera del límite de #357 |
| **D. Tomarlo del QR (elegida)** | El segundo segmento del QR es el `sessionId` | Depende del formato del QR |

### Cómo se entera el celular de que el ingreso se registró

| Variante | Cómo funciona | Contras |
|---|---|---|
| **P. Consulta periódica (elegida)** | Mientras muestra el QR, la app consulta `GET /api/v1/physical/attendance/me` con el rango UTC del día y espera que la sesión mostrada traiga `recordedAt` | Demora de unos segundos; consume pedidos mientras el QR está abierto |
| **Q. Notificación push** | El servidor avisa al celular | Exige FCM y un servicio nuevo en la API |
| **R. Avisar desde el lector al celular** | La Pi llama al celular por la red | No hay canal entre ambos |

## Decisión

Elegimos la **Opción 3** (programa en la Raspberry Pi) con la variante **D** para la sesión y la
variante **P** para el celular. Porque usa el lector que ya existe, no necesita pantalla ni cambios en
la API, mantiene el secreto fuera de usuarios y servidores compartidos, y deja la confirmación visible
en el celular del alumno con los endpoints que ya hay.

El diseño es:

1. **Lectura.** El programa lee cada escaneo del GM65 (que entrega el texto leído terminado en Enter,
   como un teclado USB, o por puerto serie virtual) y toma la cadena tal cual.
2. **Sesión.** Si la cadena empieza con `qr:`, el `sessionId` es su segundo segmento. El programa no
   verifica ni interpreta nada más del QR: lo reenvía completo en `qrCredentials`. El servidor ya exige
   que el `sessionId` de la ruta coincida con el del QR, y sigue validando la ventana horaria, el
   cupo y la firma.
3. **Llamada.** `POST /api/v1/physical/sessions/{sessionId}/check-ins` con
   `{"type":"QR","qrCredentials":"…","deviceId":"…","deviceToken":"…"}`. No se envía ninguna cabecera de
   autenticación y no se usan tokens de usuario.
4. **Respuestas.** `201` (ingreso registrado) y `200` (ya registrado, replay idempotente) se avisan
   como **aceptados**. Cualquier otro resultado es un **rechazo**, y se traduce por su `code`
   (`CAPACITY_ASSIGNMENT_REQUIRED`, `INVALID_QR_CREDENTIAL`, `EXPIRED_QR_CREDENTIAL`,
   `OUTSIDE_CHECK_IN_WINDOW`, `SESSION_CANCELLED`, `INVALID_DEVICE_TOKEN`, `DEVICE_REVOKED`,
   `DEVICE_EXPIRED`) a un mensaje en español en el registro del sistema. `409 ALREADY_PROCESSING` se
   reintenta una vez tras una espera corta; `429` y `503` respetan `Retry-After`. Los topes de
   ADR-0044 (60 pedidos por minuto por `deviceId`) son suficientes para un lector de puerta.
5. **Sin conexión o sin respuesta.** Si la API no responde, el lector lo avisa y **no se encolan**
   check-ins: un check-in tardío cae fuera de la ventana. El alumno le pide el ingreso a la
   recepcionista (check-in manual).
6. **Secreto.** Se registra el lector con `POST /api/v1/admin/physical/devices` (el secreto se muestra
   una sola vez) y se guarda en la Pi en un archivo de configuración con permisos `0600`. No se escribe
   en logs, en la salida estándar ni en el repositorio. Si se pierde o se sospecha, se rota con
   `rotate-secret`; si el dispositivo vence (`DEVICE_EXPIRED`) o se revoca, hay que registrarlo de nuevo.
7. **Aviso en la puerta.** El GM65 pita al leer, pero eso no dice si el ingreso se registró. La Pi
   maneja un **zumbador por GPIO** con tres patrones: un pitido corto si el ingreso fue aceptado, uno
   largo (o dos cortos seguidos) si fue rechazado, y uno distinto si no hay conexión. El motivo exacto
   queda en el registro del sistema (`journalctl`), sin el secreto.
8. **Confirmación en el celular.** Mientras la pantalla de acceso (`AccessQrScreen`) muestra el QR de
   una sesión, la app consulta cada pocos segundos `GET /api/v1/physical/attendance/me` con el rango UTC
   del día de la sesión (ADR-0048). Cuando el ítem de esa sesión trae `recordedAt` (y `kind: QR`), la
   app reemplaza el QR por una **pantalla de confirmación** («Ingreso registrado», con el curso y la
   hora) y deja de consultar. Un rechazo no llega al celular: lo avisa el zumbador y el alumno consulta
   con la recepcionista. La consulta usa el token del alumno y no agrega ningún endpoint.
9. **Respaldo manual.** Si el lector falla, la recepcionista registra el ingreso en `/gestion/recepcion`
   (check-in manual). La recepcionista no opera el lector en el uso normal.
10. **Ubicación.** El programa vive en `infra/qr-reader/` (fuera de los módulos Gradle, sin ArchUnit),
    con su README y la unidad `systemd`. El código que lee el GM65 como teclado HID (`/dev/input`) se
    **copia** dentro de `infra/qr-reader/lib/` desde el repositorio `node-gm65-qr-reader` (MIT, mismo
    autor; se anota el commit de origen), y no se declara como dependencia externa. Motivo: el puente
    depende del contrato del check-in (formato del QR, `code`, `Retry-After`) y un cambio en la API y
    en el puente tiene que revisarse y probarse en el mismo PR y el mismo CI; además el repositorio del
    lector es personal y no pertenece a la organización. La copia son unos 13 archivos con sus tests
    (Node estándar, sin dependencias). Si la librería se estabiliza y se publica, se puede reemplazar
    la copia por una dependencia con versión fija sin cambiar el resto del diseño.
11. **Molinete.** No hay molinete hoy. Si se agrega, el programa podrá accionar un relé por GPIO con
    el resultado aceptado; la regla será que ante cualquier duda (rechazo, error, sin conexión, Pi
    apagada) el paso queda cerrado, y que la salida de emergencia no depende del lector. Antes de
    conectarlo en producción, la firma del QR (HMAC) tiene que estar hecha (ver «Consecuencias»).

## Justificación (Rationale)

La Opción 3 es la única que usa el lector físico ya probado y no obliga a tener pantalla en la puerta.
La Opción 1 resuelve un problema que no existe (leer QR con la cámara) y duplicaría el trabajo del
GM65. La Opción 2 necesita un navegador y lleva un secreto de dispositivo a un servidor compartido.

Para la sesión, la variante D es la única que cumple a la vez los dos límites de #357 («no se agrega
nada a la API» y «el lector solo usa su credencial de dispositivo») sin intervención manual. Se acepta
su costo: acoplar el programa al segundo segmento de un formato que hoy es provisorio. Es un
acoplamiento chico, de una sola línea, y el servidor sigue siendo quien valida todo.

Para la confirmación en el celular, la consulta periódica (P) reutiliza un endpoint ya publicado y ya
consumido por la app (historial de asistencia, #376), y no suma infraestructura. Se acepta una demora
de unos segundos entre el pitido y la pantalla de confirmación.

## Consecuencias

### Positivas

* La demo de punta a punta (celular, lector, confirmación en el celular, `/gestion/recepcion`)
  funciona con el hardware que ya está.
* No cambian la API ni el BFF.
* Cada lector tiene su propia credencial y se puede revocar sin afectar a los demás.

### Negativas / Deuda Técnica

* Un componente más fuera de los módulos Gradle, con su propio despliegue en la Pi.
* El `qrCredentials` firma con un texto determinista sin secreto: cualquiera puede armar un QR para un
  alumno con cupo y marcarle una asistencia que no hizo. Está anotado en el código como pendiente de
  HMAC real. Hoy el daño es de asistencia falsa; sería una brecha de acceso si se conecta un molinete, y
  por eso la firma es condición previa para eso.
* El QR dura 60 segundos y puede mostrarse a otra persona en ese lapso (captura reenviada): el
  lector no distingue quién lo presenta. Es un riesgo aceptado.
* Dependencia del formato `qr:<studentId>:<sessionId>:…`. Si el reemplazo por HMAC oculta el
  `sessionId`, esta decisión se revisa (variante C: un endpoint por dispositivo).
* La confirmación del celular tiene demora (consulta periódica) y solo cubre el caso aceptado.
* No hay forma de saber desde la API que el lector está caído; el aviso es que los alumnos se lo dicen
  a la recepcionista. Un latido o una alerta queda como mejora.
* Cualquier dispositivo activo puede registrar cualquier sesión (el dispositivo no está atado a un aula).

### Implicaciones de Costos

* La Raspberry Pi y el GM65 ya están en poder del equipo; el zumbador cuesta menos de un dólar. No hay
  costo de infraestructura en la nube. Un molinete futuro sumaría el relé y la integración física.

### Riesgos y Reversibilidad

* **Riesgo principal:** que el presupuesto de pedidos por `deviceId` (ADR-0044) se agote si alguien
  conoce el `deviceId` y lo satura, con lo que el lector legítimo recibe `429`.
* **Mitigación:** el programa respeta `Retry-After`, y el `deviceId` no es público; si pasa, se rota o se
  revoca y se registra otro.
* **Reversibilidad:** alta. El programa es independiente: se apaga el servicio y se revoca el
  dispositivo sin tocar la API. La pantalla de confirmación es aditiva en la app.

## Referencias y Decisiones Relacionadas

* Issue #357 (reescrito el 2026-12-04: del cliente lector en Android al puente en la Pi).
* #891: pantalla de confirmación de ingreso en la app Android (punto 8 de la decisión).
* #892: firma HMAC del QR de acceso (condición previa para un molinete).
* `docs/05-PHYSICAL-API.md` (check-in QR, dispositivos e historial de asistencia) y
  `docs/user-stories/US-PHYSICAL-007.md`.
* Complementa a: ADR-0044 (rate limiting y topes del check-in QR) y ADR-0035 (origen de las requests).
* Relacionado con: ADR-0048 (fechas en UTC: el rango del día lo calcula el cliente).
