# ADR-0013: Observabilidad con OpenTelemetry y Grafana/Loki

**Estado:** Aceptado

## Decisión

El MVP usa Logback con salida JSON estructurada, OpenTelemetry para trazas y
Grafana/Loki para centralización y consulta. BFF, API e integraciones propagan
un `correlationId`.

## Consecuencias

- Retención mínima de 90 días para errores, auditoría de pagos e incidentes de
  base de datos.
- Se redactan tokens, cookies, contraseñas, secretos y datos de tarjeta.
- Las conciliaciones administrativas usan `correlationId`, proveedor, inbox/outbox
  y auditoría como evidencia.
- No se incorpora RabbitMQ ni servicios por módulo para observabilidad.

## Producción (#591)

En producción no hay `otel-collector`, Loki ni Grafana propios: el VPS (4 GB de RAM) no los
soporta (ADR-0045). Las trazas y los logs de la API y el BFF van por OTLP, con el agente
OpenTelemetry Java incluido en las imágenes (versión fija y checksum SHA-256 verificado en el
build; se activa solo con `JAVA_TOOL_OPTIONS` en el compose de producción), directo a Grafana
Cloud en su plan gratuito, región `sa-east-1`. No hay dependencias nuevas en Gradle ni cambios
de código. El stack local de desarrollo (otel-collector, Loki y Grafana en Compose) no cambia.
Procedimiento, token, muestreo y control de acceso: `docs/32-VPS-DONWEB-RUNBOOK.md`, sección 2.16.

- **Excepción de retención.** El plan gratuito de Grafana Cloud conserva logs y trazas **14 días**
  (https://grafana.com/pricing/, verificado el 2026-12-27), menos de los 90 días que exige este
  ADR para errores, auditoría de pagos e incidentes de base de datos. Mientras no se pase a un
  plan de pago, la evidencia de 90 días **no** puede apoyarse en Grafana Cloud: los pagos y su
  estado persisten en MySQL (con backups diarios, runbook 2.11) y los incidentes se documentan
  en el runbook. Pasar a un plan con más retención, o exportar los logs a otro almacén, es una
  decisión pendiente del dueño del proyecto. La cuota gratuita es de 50 GB al mes para logs y 50 GB para trazas.
- **Redacción.** El agente no captura encabezados ni cuerpos HTTP por defecto. Los valores de
  los parámetros de consulta `token` y los que el agente ya redacta de fábrica se reemplazan por
  `REDACTED`. **Brecha abierta:** el agente no ofrece una opción por variables de entorno para
  redactar la ruta de la URL, así que los tokens que viajan en la ruta (`/activar/{token}`,
  `/restablecer-contrasena/{token}` y `/api/v1/auth/activate/{token}`) salen en `url.path` y
  `url.full`. Opciones y riesgo aceptado en el runbook, sección 2.16.
- **`correlationId`.** Este ADR lo pide, pero hoy el código no lo genera. Con el agente, los
  logs y las trazas se unen por `trace_id`.
