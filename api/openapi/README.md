# Contratos OpenAPI

Contratos HTTP versionados de la API, escritos a mano.

| Archivo | Alcance | Test de contrato |
|---------|---------|------------------|
| `auth-v1.yaml` | Auth v1 (14 rutas): sesión (login, refresh, logout), registro y activación de cuentas, recuperación de contraseña, cuenta propia y administración de usuarios (listado, alta de cuentas de staff y cambio de rol) | `AuthOpenApiContractTest` (`api/auth`) |
| `billing-v1.yaml` | Billing v1 (25 rutas): planes, suscripciones, compras presenciales, precios y cotizaciones, pagos, webhooks y verificación manual de pagos | `BillingOpenApiContractTest` (`api/billing`) |
| `catalog-v1.yaml` | Catalog v1 (2 rutas): catálogo público compuesto de cursos presenciales y virtuales, que vive en `api:app` | `CatalogOpenApiContractTest` (`api/app`) |
| `physical-v1.yaml` | Physical v1 (19 rutas): cursos y sesiones presenciales, agenda y roster, QR, asistencia, check-in y dispositivos de lectura | `PhysicalOpenApiContractTest` (`api/physical`) |
| `virtual-v1.yaml` | Virtual v1 (20 rutas): gestión de cursos, módulos y lecciones, lecciones públicas y progreso del alumno | `VirtualOpenApiContractTest` (`api/virtual`) |

## Por qué a mano y no generado

Se evaluó `springdoc-openapi` y se descartó por dos motivos concretos:

1. **El diff es el artefacto de revisión.** Un contrato escrito se lee en el PR igual
   que la colección Bruno: se ve exactamente qué cambió en una respuesta o en un
   código de error. Un spec generado sólo se puede comparar después de generarlo.
2. **No agrega superficie expuesta.** `springdoc` publica `/v3/api-docs` y
   `/swagger-ui`, y la configuración de seguridad de este API es fail-closed por
   diseño. Sumar endpoints públicos de documentación es una decisión de seguridad
   propia, no un efecto colateral de querer documentar.

El costo aceptado es el mantenimiento manual. La mitigación es doble:

- `AGENTS.md` exige actualizar este contrato en el **mismo cambio** que modifique una
  ruta, método, parámetro, autenticación, respuesta, error o rate limit.
- Un test por contrato (columna de arriba) lee los controllers y los records reales y
  falla si una ruta, un campo, un enum, un código de error o el conjunto de respuestas
  cambian sin el YAML. Corre con el `test` normal de su módulo, p. ej.
  `./gradlew :api:auth:test --tests '*AuthOpenApiContractTest'`. Un contrato nuevo
  necesita su propio test.
- El job `openapi-validation` del workflow de PR corre `redocly lint` sobre los 5
  contratos (`auth`, `billing`, `catalog`, `physical`, `virtual`) y falla ante
  errores estructurales. La lista es explícita: un contrato nuevo se agrega en
  `.github/workflows/pr-develop.yml`, o queda sin validar.

## Vista navegable

La API no sirve Swagger UI; para leer los contratos en el navegador hay un Swagger UI
local y de solo lectura que monta este directorio:

```bash
./scripts/api-docs.sh start   # http://localhost:8090, con selector de contrato
./scripts/api-docs.sh stop
```

Requiere Docker. Es independiente de la API y del BFF, y "Try it out" está
deshabilitado: es un visor, no un cliente. Detalles en
[`docs/24-LOCAL-DEV-SETUP-REQUIREMENTS.md`](../../docs/24-LOCAL-DEV-SETUP-REQUIREMENTS.md).

## Validación local

```bash
docker run --rm -v "$(pwd)/api/openapi:/spec:ro" \
  redocly/cli:2.59.0 lint /spec/auth-v1.yaml /spec/billing-v1.yaml \
  /spec/catalog-v1.yaml /spec/physical-v1.yaml /spec/virtual-v1.yaml
```

Corré este lint **antes de abrir el PR** de cualquier cambio que toque un contrato: es el mismo
chequeo que hace el CI y es más rápido verlo acá que esperar el job.

Los contratos son **OpenAPI 3.1**, no 3.0. La diferencia que más se cuela es la nulabilidad:

| Qué | Correcto (3.1) | Incorrecto (3.0, falla el lint) |
|-----|----------------|---------------------------------|
| Campo que admite `null` | `type: ["string", "null"]` | `type: string` + `nullable: true` |
| Enum que admite `null` | `type: ["string", "null"]` y `enum: [A, B, null]` | `nullable: true` junto al `enum` |

El error se ve como ``Property `nullable` is not expected here``.

Dos warnings son esperados y aceptados:

- `info-license` — el repositorio no declara licencia.
- `no-server-example.com` — el servidor `localhost:8081` es el entorno de desarrollo
  real del proyecto y se documenta a propósito.

## Alcance

Estos archivos describen únicamente endpoints **implementados**. Los endpoints
planificados que figuran en [`docs/03-AUTH-API.md`](../../docs/03-AUTH-API.md)
(`logout-all`, `change-password`, `me/roles`) no aparecen acá hasta que existan: un contrato que promete rutas
inexistentes es peor que no tener contrato.

## Relación con Bruno

[`bruno/`](../../bruno) contiene requests ejecutables contra el API real; este
directorio contiene el contrato declarativo. Ambos deben actualizarse juntos ante
un cambio de endpoint.
