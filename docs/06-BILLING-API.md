# API de Facturación y Pagos

Billing es dueño de planes, precios, suscripciones, quotes, compras, pagos,
webhooks y conciliación. Physical conserva sesiones/cupos; Virtual conserva
contenido/progreso.

## Rutas canónicas

```text
GET  /api/v1/billing/plans
GET  /api/v1/billing/plans/{planId}
POST /api/v1/billing/subscriptions
GET  /api/v1/billing/subscriptions/me
GET  /api/v1/billing/subscriptions/me/history
GET  /api/v1/billing/payments/me
GET  /api/v1/billing/payments/{paymentId}
POST /api/v1/billing/physical/quotes
POST /api/v1/billing/physical/purchases
GET  /api/v1/billing/physical/courses/{courseId}/pricing
PUT  /api/v1/billing/physical/courses/{courseId}/pricing
POST /api/v1/billing/payments/mercadopago/webhook
GET  /api/v1/billing/admin/reconciliation                       # planificada, no implementada
POST /api/v1/billing/admin/reconciliation/{paymentId}/resolve   # planificada, no implementada
GET  /api/v1/admin/billing/payments
GET  /api/v1/admin/billing/payments/{paymentId}
POST /api/v1/admin/billing/payments/{paymentId}/approve
POST /api/v1/admin/billing/payments/{paymentId}/reject
POST /api/v1/admin/billing/payments/{paymentId}/corrections
POST /api/v1/admin/billing/plans
GET  /api/v1/admin/billing/subscriptions?userId={userId}
POST /api/v1/admin/billing/subscriptions/trial
DELETE /api/v1/admin/billing/subscriptions/{subscriptionId}
POST /api/v1/billing/payments/{paymentId}/proof
```

Las rutas `/me` y `/payments/...` (salvo el webhook) son autoservicio del alumno; las de conciliación
son exclusivas de `ADMIN`. Los errores usan `application/problem+json`.

> Las dos rutas de conciliación están **planificadas, no implementadas**: no existe ningún controller
> y tampoco figuran en `api/openapi/billing-v1.yaml`. Hoy un pago en `RECONCILIATION_REQUIRED` se
> resuelve con `POST /api/v1/admin/billing/payments/{paymentId}/corrections`.

## Contrato HTTP implementado (v1)

| Endpoint | Autenticación de entrada | Respuesta exitosa |
| --- | --- | --- |
| `GET /plans` | Ninguna (público) | `200` con `{ plans: [...] }`, `[]` si no hay planes activos |
| `GET /plans/{planId}` | Ninguna (público) | `200` con el detalle completo del plan |
| `POST /subscriptions` | Access token válido | `201` con la suscripción pendiente y la URL de Checkout Pro |
| `GET /subscriptions/me` | Access token válido | `200` con la suscripción vigente y su `type`; `404 NO_SUBSCRIPTION` si no tiene |
| `GET /subscriptions/me/history` | Access token válido | `200` con todas las suscripciones propias y su `type`, de la más nueva a la más vieja; `[]` si no hay |
| `GET /payments/me` | Access token válido | `200` con los pagos propios, del más nuevo al más viejo; `[]` si no hay |
| `POST /api/v1/admin/billing/plans` | Access token con rol `ADMIN` | `201` con el plan creado, mismo contrato que `GET /plans/{planId}` |
| `GET /api/v1/admin/billing/subscriptions?userId=` | Access token con rol `ADMIN` | `200` con todas las suscripciones del usuario, de la más nueva a la más vieja; `[]` si no hay |

`GET /plans` sólo devuelve planes con `status = ACTIVE`, ordenados por precio
ascendente; el destacado se indica con el campo `featured`, no con el orden.
`GET /plans/{planId}` responde `404 PLAN_NOT_FOUND` tanto para un id
inexistente como para uno inactivo — el motivo real nunca es distinguible
desde afuera. Ambos endpoints comparten un presupuesto de 60 solicitudes por
minuto por IP (`429 PLAN_RATE_LIMITED` al agotarse); si el limitador no puede
alcanzar Redis, responden `503 BILLING_DEGRADED` en vez de dejar pasar
tráfico sin límite.

`billing_plan_courses` referencia cursos de Virtual/Physical por `course_id`
sin FK ni JOIN (`docs/25-ARCHITECTURE-RULES.md`). El nombre de cada curso se
resuelve vía `CourseCatalogPort` (#108): `api:app` consulta Virtual y Physical
en una sola búsqueda por módulo por solicitud, sin importar cuántos planes o
cursos tenga la respuesta. `courses[].name` es el título del curso cuando es un
curso virtual `PUBLISHED` o un curso presencial `ACTIVE`; si el mismo id
existe en ambos módulos gana el virtual (Physical sólo se consulta por los ids
que Virtual no resolvió).

Cualquier otro caso — id inexistente, curso virtual `DRAFT` o `ARCHIVED`,
curso presencial inactivo o un id que no es un UUID — devuelve `name: null`
con el `id` guardado: el curso no se quita de `courses` y la respuesta sigue
siendo `200` con el plan completo. Si un módulo falla, sólo se degradan a
`null` los cursos que ese módulo habría respondido (se registra un `WARN` con
el módulo y los ids afectados); el otro módulo conserva sus nombres.

## Alta de planes (`POST /api/v1/admin/billing/plans`, #762)

Un `ADMIN` crea un plan con `name`, `description`, `price` y `currency` (mismo par
monto/moneda que el detalle público), `durationDays`, `featured`, `status` (`ACTIVE` o
`INACTIVE`), `termsAndConditions`, `cancellationPolicy`, `paymentMethods`
(`MERCADO_PAGO` y/o `BANK_TRANSFER`) y `courseIds`. Todos los campos son obligatorios;
`courseIds` puede ser una lista vacía. El `id` lo genera el servidor (UUID) y la respuesta
`201` tiene exactamente el contrato del detalle público, con los nombres de los cursos
resueltos igual que en `GET /plans`.

Un plan `ACTIVE` aparece desde ese momento en `GET /plans` y `GET /plans/{planId}`; uno
`INACTIVE` se guarda pero nunca se muestra públicamente (`404 PLAN_NOT_FOUND` en el
detalle). Los `courseIds` se toman por valor: Billing no valida que existan en Virtual ni
en Physical, y un curso que no se puede resolver se devuelve con `name: null`.

Cualquier dato inválido responde `400 INVALID_REQUEST` y no crea nada: campo ausente o
JSON ilegible, precio cero o negativo (a diferencia de un plan ya guardado, que puede leerse
con precio cero), más de dos decimales u ocho dígitos enteros, moneda que no es un código
ISO-4217, `durationDays` cero o negativo, `status` o medio de pago desconocidos, sin medios
de pago, o un `courseId` en blanco o de más de 64 caracteres. Sin token responde `401`;
con un rol que no es `ADMIN`, `403` (regla genérica `/api/v1/admin/**` de `SecurityConfig`).

No hay tabla de auditoría para planes: el alta queda registrada en el log de la API con el
id del plan y el del admin. La request de Bruno es `bruno/API - Direct/billing/admin/Create
Plan.bru`.

## Suscripción propia (`GET /api/v1/billing/subscriptions/me` y `/me/history`)

Requieren un access token válido; el usuario sale del token, nunca de un parámetro
(US-BILLING-004).

`GET /me` resuelve un único estado: la suscripción `PENDING` o `ACTIVE` que ocupa el lugar del
alumno y, si no tiene ninguna, la `EXPIRED` más reciente. Una `CANCELLED` nunca se resuelve aquí,
aunque todavía otorgue acceso: el cliente la lee desde el historial. Sin ninguna de esas responde
`404 NO_SUBSCRIPTION` con `plansUrl`.

```json
{
  "subscriptionId": "…",
  "planId": "…",
  "status": "ACTIVE",
  "startDate": "2026-11-10T12:00:00Z",
  "endDate": "2026-11-17T12:00:00Z",
  "daysRemaining": 7,
  "expiringSoon": true,
  "checkoutUrl": null,
  "plansUrl": null,
  "type": "TRIAL"
}
```

- Todos los campos están siempre presentes; los que no aplican al estado van en `null`. `ACTIVE`
  trae fechas, `daysRemaining` y `expiringSoon` (7 días o menos); `EXPIRED` trae fechas y
  `plansUrl`; `PENDING` sólo `checkoutUrl`.
- `GET /me/history` devuelve `[{ id, planId, status, startDate, endDate, type }]`, de la más
  nueva a la más vieja por fecha de creación, en cualquier estado (`PENDING`, `ACTIVE`, `EXPIRED`,
  `CANCELLED`). Las fechas van en `null` mientras está `PENDING`. Sin suscripciones responde
  `200 []`; nunca incluye los cursos.
- `type` (#766) es `TRIAL` para una prueba asignada por un admin
  (`POST /api/v1/admin/billing/subscriptions/trial`) y `PAID` para una suscripción pagada. Es
  descriptivo: una prueba da el mismo acceso que una pagada. Se agregó sin cambiar ningún otro
  campo, así que un cliente que lo ignora sigue funcionando.
- El contrato vive en `api/openapi/billing-v1.yaml` y `OwnSubscriptionContractTest` falla si los
  records, los enums del dominio y el YAML divergen. Las requests de Bruno son
  `bruno/API - Direct/billing/Get Own Subscription.bru` y `List Own Subscription History.bru`.

## Suscripciones de un usuario para administración (`GET /api/v1/admin/billing/subscriptions`, #371)

Un `ADMIN` lee las suscripciones de otro usuario con `?userId={uuid}` para elegir cuál anular
(`DELETE /api/v1/admin/billing/subscriptions/{subscriptionId}`) o ver si se le puede asignar una
prueba (`POST .../trial`). Es la misma lectura que `/me/history` — mismo orden (la más nueva
primero por fecha de creación), todos los estados y fechas en `null` mientras está `PENDING` —,
con tres diferencias: el id se llama `subscriptionId`, como en las otras respuestas de
administración, y se agregan `planName` y `cancellable`.

```json
[{ "subscriptionId": "…", "planId": "…", "planName": "Plan Mensual", "type": "TRIAL",
   "status": "ACTIVE", "startDate": "2026-11-10T12:00:00Z", "endDate": "2026-11-17T12:00:00Z",
   "cancellable": true }]
```

- `planName` se resuelve aunque el plan esté `INACTIVE`; es `null` sólo si el plan ya no existe.
- `cancellable` es `true` sólo para `ACTIVE`, el único estado que acepta la cancelación
  administrativa (cualquier otro responde `404 SUBSCRIPTION_NOT_FOUND` en esa ruta).
- Nunca incluye datos de pago, cursos ni el motivo de la asignación o de la cancelación.
- Billing no es dueño de los usuarios y esta lectura no verifica que el `userId` exista: uno
  inexistente responde `200 []`, igual que un usuario sin suscripciones.
- `userId` ausente o que no es un UUID responde `400 INVALID_REQUEST`; sin token, `401`; con un
  rol que no es `ADMIN`, `403` (regla genérica `/api/v1/admin/**`).
- Bruno: `bruno/API - Direct/billing/List User Subscriptions (Admin).bru`.

La asignación de una prueba (`POST /api/v1/admin/billing/subscriptions/trial`) acepta de 1 a 180
días (`TrialGrant.MAX_TRIAL_DAYS`, #371); más días responde `422 TRIAL_DURATION_EXCEEDED` con
`maxDays` y no crea nada. La regla sólo aplica a asignaciones nuevas: una prueba asignada antes con
más días sigue cargando igual.

## Pagos propios (`GET /api/v1/billing/payments/me`)

Requiere un access token válido y devuelve los pagos del propio usuario (#767), del más nuevo al
más viejo. El usuario sale del token: no hay parámetro de usuario, así que un alumno nunca ve el
pago de otro.

```json
[
  {
    "paymentId": "…",
    "status": "COMPLETED",
    "amount": 15000.00,
    "currency": "ARS",
    "paymentMethod": "MERCADO_PAGO",
    "createdAt": "2026-11-10T12:00:00Z",
    "item": { "type": "SUBSCRIPTION", "id": "<planId>", "name": "Plan Mensual" }
  }
]
```

- `limit` es opcional: por defecto 20, entre 1 y 100. Fuera de rango o no numérico responde
  `400 INVALID_REQUEST`. Sin pagos responde `200 []`.
- El orden es por fecha de creación descendente y, ante el mismo instante, por `paymentId`
  descendente, así que es estable entre llamadas.
- `status` es el mismo vocabulario de `GET /payments/{paymentId}`: `AWAITING_PROVIDER`,
  `AWAITING_MANUAL_VERIFICATION`, `RECONCILIATION_REQUIRED`, `COMPLETED`, `REJECTED`,
  `CANCELLED` y `EXPIRED`.
- `paymentMethod` es `MERCADO_PAGO` o `BANK_TRANSFER`. Es el medio con el que se creó el pago:
  `billing_payments.payment_method` lo guarda el checkout (V32, #771) y la lectura lo devuelve
  tal cual, sin deducirlo de la referencia externa ni de la suscripción. La migración rellenó
  los pagos anteriores con la regla que antes se aplicaba al leer.
- `item.type` es `SUBSCRIPTION` (el `id` es el plan y `name` su nombre) o `PHYSICAL_COURSE` (el
  `id` es el curso presencial de la cotización y `name` es siempre `null`: el nombre vive en
  Physical y no se consulta).
- Nunca expone el comprobante ni su archivo, identificadores ni respuestas del proveedor, la
  referencia externa, la cuenta de cobro ni el motivo de una conciliación.
- Es una sola consulta acotada por `limit`, sin una consulta por pago: el plan y la cotización
  salen de `LEFT JOIN` en la misma sentencia. La sirve `idx_billing_payments_user_created
  (user_id, created_at)` (V31), que reemplaza al índice simple sobre `user_id`.
- El contrato vive en `api/openapi/billing-v1.yaml` y `OwnPaymentsContractTest` falla si el
  record, los enums del dominio y el YAML divergen. La request de Bruno es
  `bruno/API - Direct/billing/List Own Payments.bru`.

## Estado de un pago propio (`GET /api/v1/billing/payments/{paymentId}`)

Requiere un access token válido y devuelve el estado de un pago del propio
usuario:

```json
{ "status": "COMPLETED", "createdAt": "...", "updatedAt": "...", "fulfillment": "EXCEPTION" }
```

`fulfillment` (#559) es el estado de la compra asociada al pago, o `null`:

| Valor | Significado |
| --- | --- |
| `PENDING_FULFILLMENT` | La compra existe y todavía se están asignando los lugares |
| `ASSIGNED` | Los lugares quedaron asignados |
| `EXCEPTION` | No se pudieron asignar los lugares; el equipo debe resolverlo |
| `RESOLVED` | El equipo cerró la excepción (reembolso o compensación) |
| `null` | El pago no tiene compra: es una suscripción, o el pago está `COMPLETED` y el outbox todavía no creó la compra |

Reglas:

- El campo siempre se serializa; `null` es un valor, no una ausencia. Un cliente
  debe tratar `null` y cualquier valor que no reconozca como "sin información
  de cumplimiento".
- Sólo se expone el nombre del estado. El motivo de la excepción, el tipo de
  resolución y la nota administrativa nunca forman parte de esta respuesta.
- La compra se consulta recién después de verificar que el pago pertenece al
  usuario. Un pago ajeno y uno inexistente responden el mismo
  `404 PAYMENT_NOT_FOUND`; nunca `403`.
- El contrato vive en `api/openapi/billing-v1.yaml` y
  `PaymentStatusContractTest` falla si el record, el enum y el YAML divergen.

## Checkout de suscripción virtual (US-BILLING-010)

`POST /api/v1/billing/subscriptions` inicia un checkout para el usuario del
access token. El body es `{ "planId": UUID, "paymentMethod": "MERCADO_PAGO",
"idempotencyKey": string }`; no acepta `userId`. La clave tiene un máximo de
128 caracteres y una repetición con el mismo usuario devuelve el checkout ya
creado, sin abrir otro cobro.

Este endpoint implementa exclusivamente Checkout Pro: `BANK_TRANSFER` es
inválido aquí (`400 INVALID_REQUEST`) hasta que US-BILLING-003 incorpore su
flujo propio de datos bancarios y comprobantes. Nunca se transforma una
transferencia en una preferencia de Mercado Pago.

La respuesta `201` es `{ subscriptionId, paymentId, planId, status,
providerPreferenceId, externalReference, checkoutUrl }`. `status` comienza en
`PENDING`; `providerPreferenceId` identifica la preferencia de Checkout Pro y
`checkoutUrl` es la URL a la que el cliente debe redirigir al alumno.
`paymentId`, `providerPreferenceId` y `externalReference` son identificadores
distintos. El `providerPaymentId` todavía no existe y nunca se expone aquí.

Errores: `400 INVALID_REQUEST` para un body inválido, `401` sin autenticación,
`409 SUBSCRIPTION_ALREADY_ACTIVE` si el usuario ya tiene un checkout pendiente
o una suscripción activa, `422 PLAN_NOT_AVAILABLE` para un plan inexistente o
inactivo y `422 PAYMENT_METHOD_NOT_ACCEPTED` (incluye
`acceptedPaymentMethods`). Si Mercado Pago no puede crear la preferencia,
responde `503 PAYMENT_PREFERENCE_UNAVAILABLE`; la transacción local se revierte
y no se reintenta automáticamente.

La URL de retorno de Mercado Pago sólo devuelve navegación al cliente. La fuente
de verdad es el webhook firmado: Billing consulta el pago, lo correlaciona con
`externalReference`, valida cuenta, importe y moneda, y recién entonces activa
la suscripción y congela su snapshot de cursos.

## Estados e idempotencia

`Payment` usa un estado principal y, cuando está pendiente, un subestado.
Estados principales: `PENDING`, `COMPLETED`, `REJECTED`, `CANCELLED` y `EXPIRED`;
los últimos cuatro son terminales. Subestados de `PENDING`:
`AWAITING_PROVIDER`, `AWAITING_MANUAL_VERIFICATION` y
`RECONCILIATION_REQUIRED`. Transferencia inicia como
`PENDING/AWAITING_MANUAL_VERIFICATION`; un rechazo del proveedor o de ADMIN
termina en `REJECTED`, una cancelación explícita en `CANCELLED` y un deadline sin
confirmación en `EXPIRED`. La respuesta del proveedor se mapea así: `approved` a
`COMPLETED`, `rejected` a `REJECTED`, `cancelled` a `CANCELLED`, `expired` a
`EXPIRED` y `pending`/`in_process` a `PENDING/AWAITING_PROVIDER`.
`RECONCILIATION_REQUIRED` sólo representa mismatch, resultado desconocido o falla
al consultar al proveedor. Un pago confirmado que no logra asignar capacidad queda
`COMPLETED` porque representa liquidación financiera. Su Purchase inicia
`PENDING_FULFILLMENT` y sólo luego pasa a `ASSIGNED` o `EXCEPTION`; no se habilita
asistencia hasta `ASSIGNED`. Desde `EXCEPTION` sólo se sale a `RESOLVED` (terminal, sin
asistencia) por resolución administrativa. `EXPIRED` no habilita suscripción ni asigna cupo.

Cuando una Purchase presencial pasa a `EXCEPTION`, el evento `billing.PurchaseExceptioned`
(y la notificación operativa) lleva el campo `reason` con el motivo codificado:
`CAPACITY_BELOW_ASSIGNED` (la capacidad real de una sesión no alcanza para asignar al
alumno), `ALREADY_ASSIGNED` (el alumno ya tiene confirmada una de las sesiones a asignar,
aunque sobre cupo; lo detecta la unicidad `(session_id, student_id)`), `HOLD_EXPIRED`,
`COVERAGE_CHANGED`, `TARGET_NOT_SCHEDULED`, `QUOTE_NOT_FOUND` (el quote de la compra ya no
existe al confirmar el pago, por lo que no se puede resolver el tipo de asignación) y
`UNIQUE_COLLISION`. Quien investiga una compra en `EXCEPTION` debe usar ese motivo:
`ALREADY_ASSIGNED` no indica falta de capacidad.

Para decidir, el `ADMIN` consulta el detalle de sólo lectura (#924):
`GET /api/v1/admin/billing/purchases/{purchaseId}`. Devuelve el comprador (`buyerName`, `buyerEmail`),
qué compró (`purchaseType`, `courseId`, `itemName`), el pago (monto, medio, `paymentStatus`,
`providerPaymentId`, `hasProof`) y las clases que quedaron sin asistencia (`sessions`, con curso y fecha
en UTC). Responde `404 PURCHASE_NOT_FOUND` si la compra no existe **o ya no está en `EXCEPTION`**, y no
expone datos sensibles del medio de pago (ni la cuenta del comercio, ni la referencia externa, ni el
contenido del comprobante). El nombre y el email del comprador, el curso o plan y las sesiones se
resuelven por lote a través de puertos (`UserIdentityPort` de `shared`, `CourseCatalogPort` y
`PhysicalSessionLookupPort` de billing, implementados en `api:app`), nunca una consulta por clase. El
listado `GET ...?status=EXCEPTION` trae `buyerName` y `buyerEmail` con una sola consulta por página.

**Limitación conocida:** el motivo de la excepción (`reason`) **no se persiste** en la Purchase; sólo
viaja en el evento `billing.PurchaseExceptioned` del outbox. Por eso el detalle no lo incluye;
persistirlo requiere una columna nueva y queda fuera de #924.

Una Purchase en `EXCEPTION` sale de ese estado únicamente por una resolución administrativa
(#539): `POST /api/v1/admin/billing/purchases/{purchaseId}/resolution` con `resolution`
(`REFUNDED` o `COMPENSATED`) y una `note` obligatoria de hasta 500 caracteres; requiere `ADMIN`.
La Purchase pasa al estado terminal `RESOLVED`, guarda quién la cerró, cuándo y por qué, y se
publica `billing.PurchaseResolved` (sin la nota) en la misma transacción. El Payment no cambia,
no se asigna ninguna sesión y no se habilita asistencia: la resolución registra que el dinero
se devolvió o compensó fuera de la plataforma, no lo ejecuta. Es idempotente para la misma
decisión y nota; una decisión o nota distinta sobre una compra ya resuelta responde `409
PURCHASE_ALREADY_RESOLVED`, y una compra que no está en `EXCEPTION`, `409
ILLEGAL_PURCHASE_STATE_TRANSITION`. Ver `api/openapi/billing-v1.yaml`.

Las transiciones originadas por proveedor son monotónicas: un webhook tardío o
duplicado nunca puede retroceder ni reemplazar un estado ya aplicado. Sólo
`POST /api/v1/admin/billing/payments/{paymentId}/corrections` puede aplicar una
corrección excepcional; requiere `ADMIN`, motivo, evidencia y auditoría
append-only.

La creación de un pago externo **nunca** se reintenta automáticamente. Ante
incertidumbre se persiste la clave de idempotencia, correlación del proveedor,
request seguro redactado y estado `PENDING/RECONCILIATION_REQUIRED`; se consulta al
proveedor y un administrador resuelve el caso. Al recibir un webhook,
Billing verifica HMAC-SHA256 de `x-signature` para el manifiesto que incluye
`data.id`, `x-request-id` y timestamp mediante comparación timing-safe, y rechaza
timestamps con más de cinco minutos. Inmediatamente después persiste y deduplica
la notificación validada como `RECEIVED` en `billing_webhook_inbox`; un duplicado
responde `200 OK` sólo tras comprobar ese inbox durable. Un worker consulta el
pago en Mercado Pago usando `data.id` y exige, para **todo** estado del proveedor,
coincidencia exacta con la compra esperada: referencia externa, cuenta/merchant,
importe y moneda. Luego mapea el estado recibido según la tabla anterior. Los
fallos de consulta quedan retenidos en inbox para reintento; una discrepancia crea
`PENDING/RECONCILIATION_REQUIRED` sin aplicar efectos. Sólo una verificación
exitosa y la transición monotónica se aplican transaccionalmente.
El inbox conserva `attempt_count` y `next_attempt_at`: al agotar los reintentos,
el pago asociado pasa a `PENDING/RECONCILIATION_REQUIRED` y se crea una tarea
administrativa; si no existe pago local asociado, la tarea referencia el inbox y
el evento del proveedor. Redis puede acelerar protección contra replay, pero no
es la fuente de verdad.

## Incidentes de base de datos

No se promete RPO 0 financiero. Después de un incidente de BD, un administrador
reconcilia manualmente pagos contra Mercado Pago usando `providerPaymentId`,
correlation IDs, inbox/outbox y auditoría. Se retienen por 90 días logs
estructurados y redactados, auditoría de pagos e incidentes.

## Pagos presenciales

La fórmula, snapshots, capacidad y casos de borde están definidos en
[28-PHYSICAL-CLASS-PAYMENTS.md](28-PHYSICAL-CLASS-PAYMENTS.md). Billing coordina
con Physical mediante puertos/eventos internos; no hay HTTP ni broker interno.
El quote expone una proyección informativa de disponibilidad, sin reserva. Antes
de crear un `Payment` o iniciar el proveedor, `api:app` solicita a Physical un
`CapacityHold` atómico. Si no hay cupo, responde `409 CAPACITY_UNAVAILABLE` y no
se crea pago. El hold reduce, pero no elimina, la excepción posterior si la
cobertura mensual calculada al confirmar cambia o el hold expira. La cobertura
mensual saltea las sesiones donde el alumno ya tiene asignación confirmada y se
extiende hacia adelante (hasta 120 días) para completar las N sesiones compradas.
Si el alumno ya tiene **todas** las sesiones que la mensualidad cubriría, el checkout
(Mercado Pago o transferencia) responde `409 NO_NEW_SESSIONS` antes de crear hold o
`Payment`, igual que la cotización (#541). Lo mismo para una compra `INDIVIDUAL` de una
sesión que el alumno ya tiene asignada (#545): mismo código, mensaje "Ya tenés lugar en
esta sesión."

## Pricing presencial

`GET /billing/physical/courses/{courseId}/pricing` consulta la configuración
vigente. `PUT /billing/physical/courses/{courseId}/pricing` permite a `PROFESOR`
propietario o `ADMIN` cambiar `monthlyPrice` e `individualSurchargePercent` con
motivo. Billing valida ownership mediante puerto, versiona el pricing y registra
una revisión append-only; los quotes existentes no cambian.

## Cotización de curso presencial (US-BILLING-006)

`POST /billing/physical/quotes` requiere cualquier usuario autenticado (sin
restricción de rol) y crea un quote inmutable, válido durante **una hora**.
Body: `{ "courseId": string, "purchaseType": "MONTHLY" | "INDIVIDUAL",
"selectedSessionId": string | null }`. `selectedSessionId` es obligatorio para
`INDIVIDUAL` y no debe enviarse para `MONTHLY` (`422
SELECTED_SESSION_REQUIRED` / `422 SELECTED_SESSION_NOT_ALLOWED`).

El período cotizado es siempre un mes calendario según el reloj del servidor
(`ZoneOffset.UTC`, sin campo de fecha en el request): para `MONTHLY` es el mes
calendario "actual"; para `INDIVIDUAL` es el mes calendario que contiene el
`scheduledAt` de la sesión elegida (no necesariamente el mes "actual" cerca de
un cambio de mes).

Respuesta (`201`): `{ id, courseId, purchaseType, scheduledSessionCount,
selectedSessionId, amount, currency, availability, pricingVersion, createdAt,
expiresAt }`. `MONTHLY` no fija `selectedSessionId` ni cobertura — sólo el
importe mensual snapshot y una proyección informativa de `availability`.
`INDIVIDUAL` divide el precio mensual entre `scheduledSessionCount` con alta
precisión, aplica el recargo y redondea `HALF_UP` a dos decimales; si el
resultado no supera por al menos un centavo el precio por sesión sin recargo,
responde `422 INDIVIDUAL_SURCHARGE_TOO_SMALL` y no persiste nada.

Errores: `404 PHYSICAL_COURSE_PRICING_NOT_FOUND` (sin pricing publicado),
`404 PHYSICAL_SESSION_NOT_FOUND` (`selectedSessionId` fuera del período),
`422 NO_SCHEDULED_SESSIONS` (sin sesiones `SCHEDULED` en el período),
`409 NO_NEW_SESSIONS` (el alumno autenticado ya tiene asignación confirmada en todas las
sesiones que la mensualidad cubriría, o en la `selectedSessionId` de un `INDIVIDUAL`, #545;
no persiste el quote).
La disponibilidad (`AVAILABLE`/`UNAVAILABLE`) es sólo informativa para la UI — el
checkout (fuera de esta historia) es quien reserva o rechaza cupo de verdad.

## Cotizar y pagar clases presenciales desde la web (BFF, #365)

Un alumno autenticado cotiza y paga desde el BFF (plantillas Thymeleaf, sin JavaScript):

1. `/classes/{courseId}` consulta el precio con `GET /api/v1/billing/physical/courses/{courseId}/pricing`
   (público: no envía token y no se cachea, porque el precio es por curso y un admin puede
   editarlo) y muestra el precio mensual en es-AR con su moneda ("$ 25.000,00 por mes"). No
   muestra un precio individual: depende de las sesiones del período y lo calcula Billing al
   cotizar. Con precio publicado, el alumno ve "Cotizar clases del mes" y, por cada sesión con
   lugares, "Cotizar solo esta clase" (una sesión llena no tiene botón); un visitante anónimo ve
   el enlace "Ingresá para comprar" hacia `/login`. Sin precio publicado (`404
   PHYSICAL_COURSE_PRICING_NOT_FOUND`) la página se muestra igual con el aviso "Todavía no hay un
   precio publicado para esta clase." y sin botones de cotizar (tampoco "Ingresá para comprar");
   si el precio no se puede consultar (`429`, `5xx`, cuerpo ilegible o error de red) se muestra
   un aviso breve, también sin botones. En ningún caso se rompe el detalle ni se muestra el
   cuerpo del error de Billing.

   Para un alumno con sesión, la página consulta además `GET /api/v1/physical/sessions/me` (#542)
   con su token y marca "Ya tenés lugar" las sesiones listadas donde ya tiene lugar confirmado
   (se cruza por `sessionId`); esas sesiones no ofrecen "Cotizar solo esta clase". La ventana de
   sesiones es el rango `from`/`to` UTC (a lo sumo 92 días) que manda el cliente y la API no tiene una
   ventana propia (#729; el ajuste del BFF a ese rango es la parte 3), el visitante
   anónimo no dispara la consulta y, si falla (timeout, `401`, `403`, `404`, `5xx` o cuerpo
   ilegible), la ficha se muestra igual sin marcas. Esa respuesta ahora incluye `assignmentType`
   (`MONTHLY` o `INDIVIDUAL`) por sesión; la web todavía no lo consume.
2. `POST /classes/{courseId}/cotizar` (`purchaseType`, y `selectedSessionId` si es individual)
   llama a `POST /api/v1/billing/physical/quotes` con el access token del alumno y muestra la
   cotización: importe en formato es-AR, sesiones del período y vencimiento (zona
   `menta.classes.display-zone`). Si `availability` es `UNAVAILABLE` muestra "Sin lugares
   disponibles" y no hay botón de pago; si hay lugares, el botón "Pagar con Mercado Pago".
   `422 NO_SCHEDULED_SESSIONS`, `409 NO_NEW_SESSIONS` ("Ya tenés estas clases", no se cobró
   nada), los `404` de precio o sesión, los `400` y los errores de servicio se muestran como
   avisos en español con el enlace de vuelta al detalle.
3. `POST /compras` (`quoteId`, `courseId` y un `idempotencyKey` UUID que el servidor genera al
   renderizar la cotización) llama a `POST /api/v1/billing/physical/purchases` con
   `MERCADO_PAGO`. `409 NO_NEW_SESSIONS` ("Ya tenés estas clases", no se creó ningún pago),
   `409 CAPACITY_UNAVAILABLE` ("Ya no hay lugares", no se creó ningún pago) y
   `410 PHYSICAL_COURSE_QUOTE_EXPIRED` ("La cotización venció, pedí una nueva") tienen aviso
   propio; `400`, `429` y `5xx` se muestran con un mensaje genérico. Repetir la misma
   `idempotencyKey` devuelve el checkout original.
4. El BFF **guarda el `paymentId` en la sesión del servidor (Redis/Spring Session)** y redirige
   (302) a `checkoutUrl`.
5. Mercado Pago devuelve al alumno a `GET /compras/retorno`. El BFF lee el `paymentId` **de la
   sesión** (nunca de la URL), consulta `GET /api/v1/billing/payments/{paymentId}` con el token
   del alumno y muestra el estado: `COMPLETED` con "¡Pago confirmado! Estamos asignando tus
   lugares" mientras la lista está vacía (no afirma que las sesiones ya estén asignadas) o
   "¡Pago confirmado! Ya tenés lugar en las sesiones de abajo" cuando hay sesiones y, debajo,
   la lista "Tus próximas sesiones" con nombre de la clase y fecha/hora en la zona de la
   academia, tomada de
   `GET /api/v1/physical/sessions/me` con el token del alumno (solo se consulta con el pago
   `COMPLETED`; si la consulta falla, la página se muestra igual sin la lista, y como la
   asignación puede demorar, la lista puede no incluir aún las sesiones recién compradas);
   `AWAITING_PROVIDER`,
   `AWAITING_MANUAL_VERIFICATION`, `RECONCILIATION_REQUIRED` o cualquier estado desconocido
   "Estamos confirmando tu pago" con el enlace "Actualizar" a la misma URL (un estado
   desconocido nunca se muestra como éxito); `REJECTED`, `CANCELLED` y `EXPIRED` con mensajes
   propios y enlace a `/classes`. Un estado final borra el `paymentId` de la sesión; uno
   pendiente lo conserva. Sin `paymentId` en la sesión se redirige a `/classes`, y un `5xx` o
   `429` de la API muestra un aviso en español sin tocar la sesión. Las respuestas llevan
   `Cache-Control: no-store`.

   Con el pago `COMPLETED`, la página de clases también lee `fulfillment` (#559) del mismo
   `GET /payments/{paymentId}`:

   | `fulfillment` | Título | Mensaje | Sesiones |
   |---|---|---|---|
   | `EXCEPTION` | "Pago recibido" | "Recibimos tu pago, pero no pudimos asignarte los lugares. El equipo lo está revisando y te va a contactar." | no se consultan |
   | `RESOLVED` | "Compra resuelta" | "Tu compra ya fue resuelta por el equipo." | no se consultan |
   | `ASSIGNED`, `PENDING_FULFILLMENT`, `null` o desconocido | "Pago confirmado" (texto de arriba) | según haya o no sesiones | se consultan |

   Ambos avisos son informativos y sin enlace de contacto. Un `fulfillment` ausente, `null` o
   desconocido se comporta como hasta ahora, y un estado de pago que no es `COMPLETED` lo ignora.

Decisiones:

- **Sesión en vez de `state` firmado.** El BFF ya custodia una sesión de servidor por alumno,
  así que el vínculo "este navegador pagó este id" no necesita un parámetro firmado en la URL.
  El retorno **nunca decide el pago**: solo navega y muestra lo que informa la API, e ignora
  `status`, `payment_id` y cualquier otro parámetro que agregue Mercado Pago (la confirmación
  real llega por el webhook). El control de propiedad lo da la API: pedir el pago de otro
  usuario responde siempre 404 (nunca 403); el BFF entonces limpia la sesión y redirige a
  `/classes`. Limitación: una sola
  compra en curso por sesión; iniciar otra reemplaza el `paymentId` guardado.
- **Política de `checkoutUrl`.** El navegador se redirige a lo que informe la API, así que solo
  se sigue una URL absoluta `https` con host, o `http` si el host es `localhost`, `127.0.0.1`
  o `[::1]` (simulador local). Cualquier otra se rechaza como servicio no disponible y no se
  guarda nada en la sesión.
- El access token viaja solo en el header `Authorization` y nunca se registra en logs.

Configuración: `billing.mercadopago.checkout-back-url` (variable
`BILLING_MERCADOPAGO_CHECKOUT_BACK_URL`) debe apuntar a `/compras/retorno` del BFF; en local
`http://localhost:8080/compras/retorno` (ver `.env.example`). Vacía, la preferencia no lleva
`back_urls`. En producción debe ser el origen público `https` del BFF.

### Suscribirse a un plan desde la web (BFF, #361)

Un alumno autenticado (rol `STUDENT`) se suscribe desde `/plans`; el flujo reutiliza el retorno
de la compra de clases:

1. `GET /plans` es público, pero para un alumno consulta `GET /api/v1/billing/subscriptions/me`
   con su token y muestra el estado: `ACTIVE` ("Ya tenés una suscripción activa hasta el
   {fecha}", sin botón), `PENDING` (aviso de pago pendiente con el id de la suscripción en un
   `<code>` para compartir con soporte, sin botón), `EXPIRED` (fecha de vencimiento y botón
   "Suscribirme") o sin suscripción (`404 NO_SUBSCRIPTION`, botón "Suscribirme"). Cualquier
   otro resultado de la API (404 con otro código, 401, 429, 5xx, cuerpo incompleto) es un
   error: ante la duda no se ofrece iniciar un pago. La respuesta personalizada lleva
   `Cache-Control: no-store`.
2. Un visitante anónimo ve "Suscribirme" como enlace a `GET /plans/suscribirme`; tras iniciar
   sesión vuelve a `/plans` (solo esa ruta guarda la petición; cualquier otro login va a
   `/dashboard`).
3. `POST /suscripciones` (`planId` e `idempotencyKey`, renderizada una por plan en cada vista)
   exige CSRF y rol `STUDENT` (otro rol recibe 403). Llama a `POST /api/v1/billing/subscriptions`
   con `paymentMethod = MERCADO_PAGO`, guarda `paymentId` y el tipo de compra `SUBSCRIPTION` en
   la sesión del servidor y redirige (302) a `checkoutUrl`, que debe pasar la misma política que
   la compra de clases.
4. Errores, sin exponer detalles de la API: `409 SUBSCRIPTION_ALREADY_ACTIVE` ("Ya tenés una
   suscripción vigente", con la fecha si la API la informa), `409 SUBSCRIPTION_CONFLICT` (copy
   distinto: la suscripción cambió, volvé a Planes), `422` ("Este plan no está disponible"),
   `400` y `5xx` con las frases genéricas del BFF.
5. `GET /compras/retorno` se despacha por el tipo guardado en la sesión (ausente = compra de
   clases, comportamiento sin cambios). Para `SUBSCRIPTION`: `COMPLETED` dice "¡Pago confirmado!
   Tu suscripción se está activando." (un pago `COMPLETED` todavía no es una suscripción activa,
   ADR-0039); `PENDING` y desconocidos, "Estamos confirmando tu pago"; `REJECTED`, `CANCELLED` y
   `EXPIRED` con mensajes propios y enlace a `/plans`. Si la sesión guarda el tipo
   `SUBSCRIPTION` y la API responde `404` (o no hay `paymentId`), se muestra un aviso con enlace a
   `/plans`. Si la sesión no guarda ningún tipo, la ruta se comporta como la de la compra de
   clases y redirige a `/classes`: un navegador sin estado no se distingue de un comprador de clases.

Desvío de diseño (D1): el `paymentId` viaja en la **sesión del servidor** y no en un parámetro
`state` firmado de la URL de retorno. Motivo: `billing.mercadopago.checkout-back-url` es una
propiedad **global** de la API, no una URL por petición, así que el BFF no puede añadirle un
`state` por checkout; el vínculo "este navegador pagó este id" lo da la sesión y la propiedad
del pago la verifica la API con `GET /api/v1/billing/payments/{paymentId}` (404 para un pago
ajeno). El retorno ignora `status`, `payment_id` y cualquier parámetro de la URL. Limitación: un
solo pago en curso por sesión; el último checkout iniciado (de clase o de suscripción) reemplaza
al anterior, `paymentId` y tipo incluidos.

Un pago `REJECTED`, `CANCELLED` o `EXPIRED` libera el cupo de suscripción del alumno (la
suscripción pasa a `CANCELLED`, escenario 6 de US-BILLING-010), así que puede volver a Planes y
reintentar.

### Pago por transferencia bancaria desde la web (BFF, #553)

La página de cotización ofrece, junto a "Pagar con Mercado Pago", "Pagar por transferencia bancaria"
(es el último criterio funcional de #384). Es otro formulario con CSRF y su propia clave de
idempotencia (la del botón de Mercado Pago más `-transfer`), generada al renderizar la cotización:

1. `POST /compras/transferencia` llama a `POST /api/v1/billing/physical/purchases` con
   `paymentMethod: BANK_TRANSFER` y guarda en la sesión del servidor las instrucciones del último
   pago (`bankTransferInstructions`: `cbu`, `alias`, `holder`, `cuit`, `amount` y `reference`).
   Responde con una redirección a `GET /compras/transferencia`, que muestra CBU, alias, titular,
   CUIT, importe y referencia, y aclara que el lugar se confirma después de verificar el pago.
   Sin transferencia en la sesión redirige a `/classes`. Los errores (`409 NO_NEW_SESSIONS`,
   `409` sin lugar, `410`, `400`, `5xx`) usan los mismos avisos en español que el pago con
   Mercado Pago y nunca muestran códigos ni cuerpos de la API.
2. `POST /compras/transferencia/comprobante` (multipart, campo `file` y `paymentId`) reenvía el
   archivo a `POST /api/v1/billing/payments/{paymentId}/proof` con el token del alumno. La API
   acepta PNG, JPG/JPEG o PDF de hasta 5 MB y permite 3 subidas por pago cada 72 horas; el BFF
   configura el mismo límite de 5 MB (`spring.servlet.multipart`) y rechaza sin llamar a la API un
   archivo vacío, ausente o con un `paymentId` que no es un UUID. `400` es "Comprobante
   inválido", `429` "Demasiados comprobantes", `404` "Pago no encontrado" (el pago no es del
   alumno o ya no espera comprobante) y `5xx` "Servicio no disponible". El éxito dice "Recibimos
   tu comprobante y lo vamos a verificar".
3. El BFF nunca decide la acreditación: un administrador aprueba o rechaza el pago
   (ver "Transferencias bancarias"). Ni el contenido del archivo ni el token se registran en logs.

Fuera de este corte: mostrar las sesiones asignadas tras la acreditación de una transferencia
(la página de retorno solo contempla el `paymentId` de Mercado Pago).

## Transferencias bancarias

Una transferencia crea `PENDING/AWAITING_MANUAL_VERIFICATION` y recibe un comprobante privado.
Sólo `ADMIN` puede listar, ver detalle, aprobar o rechazar estos pagos; las
decisiones son idempotentes y auditadas. Aprobar habilita los efectos de compra;
rechazar requiere motivo y no habilita acceso ni cupo.
