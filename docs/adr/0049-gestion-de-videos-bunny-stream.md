# ADR-0049: La API gestiona los videos de las lecciones a través de la API de Bunny Stream

**Estado:** Aceptado
**Fecha:** 2026-11-23
**Decisores:** Dueño del proyecto / Arquitectura

## Contexto y Problema

`VirtualLesson.videoId` es una referencia opaca a un video de la biblioteca de Bunny Stream. Lo que existe hoy
es solo la mitad de la integración (ADR-0040): la API firma las URLs del CDN con la clave de firma de tokens
(`app.cdn.bunny-net.security-key`) y las sirve a quien tiene acceso. No hay ningún cliente de la API de gestión
de Bunny, ni una clave para usarla, ni un flujo documentado para subir videos: se suben a mano desde el panel de
Bunny y el administrador copia el identificador en el formulario de la lección (#367). Observado el 2026-11-22
(#832): un admin o un instructor no puede listar, renombrar ni borrar los videos, ni elegirlos de una lista.

Hechos relevantes del repo (verificados al diseñar):

- `videoId` es un texto libre (`VARCHAR(128) NULL`), sin unicidad ni índice, y no tiene relación con el estado
  real del video en Bunny. Varias lecciones pueden compartir un video. Borrar una lección o un curso nunca toca Bunny.
- Una lección es "completa" (y un curso publicable) solo si tiene `videoId` no vacío.
- El dueño de un curso es `VirtualCourse.professorId`; `LessonOwnershipGuard` y `CourseOwnershipGuard` ya
  resuelven la propiedad. Una biblioteca de Bunny no tiene noción de dueño por video.
- La regla "no se puede quitar un video asignado" solo la cumple el BFF. La API trata `null` como "sin cambios",
  pero un `videoId: ""` es un valor presente y vacía el video (deducido del código, no probado contra una API
  levantada; ver #845).
- Los tests evitan la red con dobles por perfil (`LocalBunnyNetSignatureService`); no hay doble de la gestión.

Lo que dice la documentación oficial de Bunny Stream (leída el 2026-11-23):

- Base `https://video.bunnycdn.com`, autenticación con el header `AccessKey` y una clave **por biblioteca** (no
  sirve una clave de cuenta). No hay alcances documentados para esa clave; la biblioteca tiene además una clave de
  solo lectura cuyo alcance no está documentado.
- Listar (`GET /library/{id}/videos`: `page`, `itemsPerPage` 10–1000, `search` por título, `collection`,
  `orderBy`), ver, actualizar (**`POST`**, no `PUT`: `title`, `collectionId`, `chapters`, `moments`, `metaTags`) y
  borrar. El video trae `guid`, `title`, `status`, `length`, `thumbnailUrl`, `hasMP4Fallback`,
  `availableResolutions`, `collectionId` y `metaTags`. El `videoId` que guardamos es el `guid`.
- Borrar un video lo oculta de las consultas enseguida, pero la reproducción puede seguir un tiempo. No está
  documentado si borrar dos veces es idempotente ni si hay un límite de pedidos.
- La subida es crear el video y luego subir el archivo (`PUT` directo, o TUS con una firma que se calcula en el
  servidor, `SHA256(libraryId + apiKey + expiración + videoId)`, para subir desde el navegador sin exponer la clave).
- Las colecciones tienen CRUD y el listado se puede filtrar por colección, pero **borrar una colección borra todos
  sus videos**. No está documentado si el nombre es único ni hay un límite de colecciones.
- `metaTags` se exponen públicamente en el reproductor embebido y no son buscables.
- El CDN sirve `play_720p.mp4`, que solo existe en videos subidos **después** de activar "MP4 Fallback" (ver
  `docs/BUNNY-VIDEO-403-INVESTIGATION.md`).
- Hay webhooks firmados con la clave de solo lectura (incluido el aviso de video borrado).

## Factores Clave (Decision Drivers)

* La clave de la biblioteca es poderosa (crea y borra) y nunca debe llegar al BFF ni al navegador.
* Un instructor no debe ver títulos de lecciones ni cursos ajenos; Bunny no tiene dueño por video. (Desde #861 ve
  toda la biblioteca, pero solo con las lecciones propias.)
* No dejar lecciones apuntando a videos que ya no existen.
* Mantener Clean Architecture: puerto en `application`, adaptador en `infrastructure`, tests sin red.
* Entregar valor en partes chicas (API y BFF en PRs separados) sin bloquear la pantalla de estructura.

## Opciones Consideradas

### Opción 1: la API gestiona los videos con la API de Bunny Stream (elegida)

* **Descripción:** `api/virtual` agrega un puerto de biblioteca de videos y un adaptador con `RestClient` y
  timeouts; la API expone endpoints de gestión y el BFF solo consume la API.
* **Pros:** la credencial queda en el servidor; reutiliza la propiedad y los roles existentes; se prueba con un
  doble en memoria; el BFF no conoce a Bunny.
* **Contras:** un secreto nuevo que operar; dependencia de un servicio externo en las pantallas de gestión.

### Opción 2: gestionar solo los `videoId` ya asociados a lecciones, sin hablar con Bunny

* **Descripción:** el panel lista lo que hay en `virtual_lessons.video_id` y permite editarlo.
* **Pros:** sin credencial nueva ni servicio externo.
* **Contras:** no se puede renombrar ni borrar un video (que era el pedido), no se sabe si el video existe o se
  va a reproducir, y los videos sin lección no aparecen.

### Opción 3: el BFF habla directo con Bunny

* **Pros:** una capa menos.
* **Contras:** pone la clave de la biblioteca en el BFF; rompe el reparto actual (el BFF solo consume la API).
  Descartada.

### Opción 4: status quo (copiar el identificador a mano)

* **Contras:** no resuelve nada de lo pedido.

## Decisión

Elegimos **la Opción 1**, con estas reglas:

1. **Puerto y adaptador** en `api/virtual`: listar, ver, renombrar y borrar. `RestClient` con timeouts de conexión
   y lectura, errores mapeados sin exponer el cuerpo de Bunny. Doble en memoria por perfil para tests, local, demo
   y e2e; el adaptador real se prueba contra un servidor HTTP falso.
2. **Credencial nueva** `app.cdn.bunny-net.api-key`, **distinta** de la clave de firma de tokens, que no se reutiliza
   ni se resetea. Falla al arrancar si falta en un perfil real; nunca se imprime.
3. **Visibilidad:** el ADMIN ve toda la biblioteca. El INSTRUCTOR también ve toda la biblioteca, pero las
   lecciones que se muestran en cada video son solo las de sus propios cursos (se derivan de `findByProfessorId` y
   no se consulta a Bunny); un video que usan solo cursos de otro instructor aparece con `lessons` vacío. Esta es
   una regla **transitoria** (ver la nota de #861): la restricción por instructor se revisará más adelante.
4. **Renombrar:** ADMIN cualquier video; INSTRUCTOR solo los suyos (los que ve).
5. **Borrar: solo ADMIN, y solo si ninguna lección usa el video.** Si alguna lo usa, `409 VIDEO_IN_USE`; nunca se
   desasocia solo. Consecuencia consciente: el borrado es solo del ADMIN, así que el instructor **no puede borrar videos** aunque
   desde #861 los vea todos.
6. **No se agrega "quitar video" a la lección** por ahora (opción A de #832). La API debe rechazar un `videoId` en
   blanco al editar en vez de vaciar el video (#845). Para cambiar un video se elige otro.
7. **Elegir en vez de tipear:** el formulario de lección usa un selector alimentado por el listado (#843).
8. **Estado de reproducción:** el panel muestra el estado de cada video y avisa si no tiene MP4 de respaldo (no se
   va a reproducir con la configuración actual del CDN), y marca las lecciones cuyo video ya no existe.
9. **La subida de videos queda fuera de este alcance** (#844). Allí se decidirá la firma TUS, CORS y CSP, y el dueño
   por colección de Bunny (una por instructor; nunca se expone el borrado de colecciones). El dueño no se guarda en
   `metaTags`.

## Justificación (Rationale)

Es la única opción que mantiene la clave de la biblioteca en el servidor, reutiliza los roles y la propiedad que
ya existen y resuelve lo pedido (listar, renombrar, borrar y elegir). Derivar "mis videos" de las lecciones evita
inventar una noción de dueño que Bunny no tiene y que solo hará falta cuando exista la subida. Rechazar el borrado
de un video en uso evita lecciones rotas, y limitar el borrado al ADMIN es lo más simple y seguro mientras no
exista una forma explícita de quitar un video de una lección; se aceptó que el instructor no pueda borrar.

## Consecuencias

### Positivas

* El BFF no conoce a Bunny ni su clave; la credencial se opera como configuración de la API.
* Los videos sin MP4 o inexistentes se ven antes de que un alumno los encuentre rotos.
* La partición en issues permite entregar API y BFF por separado.

### Negativas / Deuda Técnica

* Una dependencia externa más en las pantallas de gestión: si Bunny no responde, el panel se degrada.
* Un secreto nuevo (`APP_CDN_BUNNYNET_APIKEY`) en producción, a documentar y a rotar si se filtra.
* El instructor no puede borrar videos ni liberarlos (el borrado es solo del ADMIN, aunque lo vea todo); hasta que
  exista la subida, quien sube es quien administra Bunny.
* Desde #861 el instructor ve toda la biblioteca, incluidos los títulos de videos que usa otro instructor o que
  nadie usa; solo se le ocultan las lecciones y cursos ajenos. La restricción por instructor queda diferida.
* No hay un límite de pedidos documentado: el listado debe paginar y se evita pedir un video por cada fila sin
  acotarlo.

### Implicaciones de Costos

* Sin infraestructura nueva. Horas de desarrollo: ver la partición. El uso de la API de Bunny no tiene costo
  adicional documentado; no se leyó la página de precios de Stream.

### Riesgos y Reversibilidad

* **Riesgo Principal:** supuestos sobre Bunny que la documentación no confirma: el filtro `search` junto con la
  paginación, si un video recién creado aparece enseguida en el listado, qué permite la clave de solo lectura y
  la idempotencia del borrado.
* **Plan de Mitigación:** probarlos contra una biblioteca de pruebas (no la de producción) en el primer issue de
  implementación (#840) y corregir este ADR si alguno falla.
* **Reversibilidad:** alta. Es una capacidad nueva y aditiva; se puede apagar quitando la clave y volviendo al
  ingreso manual del identificador.

## Partición en issues

| Issue | Tema | Tamaño |
|---|---|---|
| #840 | API: puerto, adaptador, credencial y listado de videos | M |
| #841 | API: renombrar y borrar (rechazo `VIDEO_IN_USE`) | M |
| #842 | BFF: panel para listar, renombrar y borrar | M |
| #843 | BFF: elegir el video de una lección desde una lista | S |
| #844 | Subida de videos (TUS, colecciones por instructor); empieza con un ADR de seguimiento | L |
| #845 | Bug: `PUT` de lección con `videoId` en blanco vacía el video | S |
| #846 | Docs: corregir ADR-0024 y la tabla `virtual_videos` inexistente | XS |

## Referencias y Decisiones Relacionadas

* #832 (diseño), #840, #841, #842, #843, #844, #845, #846.
* Complementa a: ADR-0040 (firmante local y real de URLs de Bunny; deja la subida fuera de alcance).
* Relacionado: ADR-0021 (Clean Architecture obligatoria), `docs/BUNNY-VIDEO-403-INVESTIGATION.md`.
* Documentación oficial de Bunny Stream consultada: https://bunny.net/docs/stream/ (HTTP API, autenticación, TUS,
  colecciones, webhooks, MP4 fallback) y su especificación OpenAPI
  https://video.bunnycdn.com/openapi/bunnynet-video-api.public.json.

## Nota de seguimiento de #840: supuestos sobre Bunny que siguen sin probarse

Fecha: 2026-11-23. #840 implementó el puerto `VideoLibraryPort`, el adaptador `BunnyStreamVideoLibrary`
(`RestClient`, timeouts de 2 s y 3 s, errores sin el cuerpo de Bunny) y el listado
`GET /api/v1/admin/virtual/videos`. Todo se probó contra un servidor HTTP falso y un doble en memoria; **ningún
supuesto de esta lista se probó contra Bunny**. Hay que probarlos contra una **biblioteca de pruebas** (no la de
producción: crear y borrar videos de prueba allí es seguro) antes de dar #840 por validado, y corregir este ADR si
alguno falla.

Lo que sí dice la especificación OpenAPI pública de Bunny (leída el 2026-11-23, `bunnynet-video-api.public.json`) y
usa el adaptador: `page` desde 1, `itemsPerPage` recortado a 10-1000, `search` es un filtro por título "sin
distinguir mayúsculas, subcadena", `orderBy` acepta `date`, `title`, `size` y `duration` (cualquier otro valor cae
en `date`; `size`/`duration` pueden dar `400` si la biblioteca no los tiene, por eso la API sólo ofrece `date` y
`title`), `status` es un entero 0 a 8, `availableResolutions` es un texto separado por comas, la lista trae
`totalItems`, y un video inexistente responde `404`.

| # | Supuesto | Qué se hizo con él | Cómo probarlo (biblioteca de pruebas) |
|---|---|---|---|
| 1 | **`search` junto con la paginación.** Se supone que `totalItems` cuenta sólo los videos que coinciden, que `page` e `itemsPerPage` se aplican después del filtro y que el orden se conserva entre páginas. | La API pide a Bunny páginas de 1000 con `search` y `orderBy` y pagina ella misma; depende de que `totalItems` y el orden entre páginas sean los supuestos (así corta el recorrido). | Subir 25 videos con títulos `prueba-01`..`prueba-25` y 5 con otro título. `GET .../videos?search=prueba&itemsPerPage=10&page=1..3`: la suma de las páginas debe dar 25 sin repetidos ni faltantes, `totalItems` debe ser 25, y la página 3 debe traer 5. Repetir con `orderBy=title` y con un `search` que no coincide con nada (`totalItems` 0, `items` vacío, no `404`). |
| 2 | **Un video recién creado aparece enseguida en el listado.** No está documentado si el índice de listado tiene demora. | Nada lo espera ni lo reintenta: si hay demora, el video nuevo tarda en verse. Importa para #844 (subida) y para elegir un video recién subido en #843. | `POST /library/{id}/videos` con un título y, **sin esperar**, listar con `search` por ese título y pedir el video por guid. Medir cuántos segundos pasan hasta que aparece en cada uno; probar también que aparece con `status` 0 o 1 (creado/subido), sin `length` ni miniatura. |
| 3 | **Qué permite la clave de sólo lectura.** El ADR no documenta su alcance. La API usa la *API key* de la biblioteca, que puede crear y borrar. | Se pidió la clave completa porque es la única que se sabe que sirve. Si la de sólo lectura alcanza para `GET /videos` y `GET /videos/{id}`, el listado podría usar la de sólo lectura y reducir el daño de una filtración. | Con la *Read-only API key* en el header `AccessKey`: listar, pedir un video, y comprobar que `POST` (crear/renombrar) y `DELETE` responden `401`/`403`. Anotar el resultado. Si el listado funciona, abrir un issue para usarla desde `app.cdn.bunny-net.api-key` en lugar de la clave completa (hoy sólo #841 y #844 necesitan escribir). |
| 4 | Una clave inválida o de otra biblioteca responde `401` (y no, por ejemplo, una lista vacía). | Cualquier estado distinto de `2xx` se traduce a `503 VIDEO_LIBRARY_UNAVAILABLE`; `404` en `GET /videos/{id}` significa "el video no existe". | Pedir con una clave equivocada y con la clave de otra biblioteca; confirmar `401` y que el log de la API diga `status 401` sin la clave. |
| 5 | El `guid` que se guarda en `virtual_lessons.video_id` coincide letra por letra con el `guid` del listado (mayúsculas y minúsculas incluidas). | Se compara con `equals`. Si Bunny devolviera otra capitalización, la lección se marcaría como `missingInLibrary` sin estarlo. | Comparar un `videoId` ya cargado en una lección con el `guid` que devuelve el listado. |
| 6 | No hay límite de pedidos documentado. | Tanto el admin como el instructor recorren la biblioteca entera en cada listado (hasta 10 pedidos de 1000 videos, hasta agotarla; desde #861 el instructor ya no corta al encontrar sus videos) y paginan en memoria. | Observar si Bunny responde `429` con listados repetidos; si pasa, agregar caché corta del listado. |

Resultado de las pruebas: **pendiente** (queda a cargo de quien tenga la biblioteca de pruebas; anotar acá la
fecha y el resultado de cada fila).

## Nota de seguimiento de #841: renombrar y borrar, y los supuestos que usa

Fecha: 2026-11-24. #841 agregó `PUT` y `DELETE /api/v1/admin/virtual/videos/{videoId}` (renombrar: `POST
/library/{libraryId}/videos/{videoId}` con `{"title": ...}`; borrar: `DELETE` sobre la misma ruta). Igual que #840,
se probó **sólo** contra un servidor HTTP falso y el doble en memoria; **ninguno de los supuestos siguientes se
probó contra una biblioteca de pruebas de Bunny**, y hay que hacerlo (con videos de prueba, nunca en la biblioteca
de producción) antes de dar #841 por validado.

Decisiones que no estaban en el ADR: `virtual_video_audit` (V34) es una tabla propia y no `virtual_course_audit`,
porque un video no pertenece a un curso y `course_id` es obligatorio ahí; se agregó el índice
`idx_virtual_lessons_video_id` (V33) porque renombrar y borrar buscan "las lecciones de este `videoId`" y la
columna no tenía índice; el instructor que intenta renombrar un video que no usa ninguna de sus lecciones recibe
`403 VIDEO_NOT_OWNED`, exista o no el video, para no revelar qué hay en la biblioteca; el `videoId` de las rutas de
escritura se limita a letras, dígitos, `-` y `_` (hasta 128) porque termina en la ruta de un pedido que modifica.

| # | Supuesto | Qué se hizo con él | Cómo probarlo (biblioteca de pruebas) |
|---|---|---|---|
| 7 | **Un `DELETE` de un video que no existe responde `404`** (y por eso borrar dos veces no es un error). No está documentado si Bunny borra de forma idempotente. | El adaptador trata `404` al borrar como "ya no existe" y la API responde `204`, igual que si lo hubiera borrado. Cualquier otro estado distinto de `2xx` es `503 VIDEO_LIBRARY_UNAVAILABLE`: si Bunny respondiera `200` o `204` en el segundo borrado, anda igual; si respondiera `400`, `409` o `500`, el segundo borrado daría `503` en vez de `204`. | Crear un video de prueba, borrarlo dos veces seguidas y anotar el estado de cada respuesta. Probar también borrar un guid con formato válido que nunca existió. Si el segundo borrado no es `404` (ni `2xx`), ajustar el adaptador y esta tabla. |
| 8 | **Un `POST` de renombrar a un video que no existe responde `404`.** | `404` al renombrar significa "no existe": la API responde `404 VIDEO_NOT_FOUND`. Antes de renombrar se pide el video (`GET`) para tener el título anterior y confirmar que existe; si desaparece entre los dos pedidos, el `404` del `POST` da el mismo resultado. | Renombrar un guid con formato válido que nunca existió y anotar el estado. |
| 9 | **El cuerpo `{"title": "..."}` de `POST /videos/{id}` sólo cambia el título** (no borra `collectionId`, `chapters`, `moments` ni `metaTags`, que la documentación lista como campos del mismo `POST`) y acepta un título de hasta 255 caracteres con acentos. | Se manda sólo `title`. La API limita el título a 255 caracteres porque son los de los títulos de curso, módulo y lección; el límite de Bunny no está documentado. | Renombrar un video con colección, capítulos y `metaTags` y comprobar que siguen igual; probar un título de 255 caracteres con acentos y uno con comillas. |
| 10 | **El renombrado se ve enseguida** en `GET /videos/{id}` y en el listado, y el `200` del `POST` no depende del cuerpo (la API no lo lee). | La respuesta de la API arma el video con el título nuevo sin volver a pedirlo a Bunny; el listado siguiente depende de lo que Bunny ya indexó (mismo supuesto 2). | Renombrar y, sin esperar, pedir el video y listar con `search` por el título nuevo. |
| 11 | La clave de sólo lectura no sirve para escribir (supuesto 3 de #840). | #841 sigue usando la clave completa de la biblioteca, la misma que el listado. | Ver la fila 3 de la nota de #840. |

Resultado de las pruebas: **pendiente** (anotar acá la fecha y el resultado de cada fila, como en la nota de #840).

## Nota de seguimiento de #861: el instructor lista toda la biblioteca

Fecha: 2026-11-28. La regla de la decisión 3 ("el instructor ve solo los videos usados por lecciones de sus
cursos") resultó demasiado estricta: un instructor no podía elegir para una lección un video nuevo que todavía
ninguna lección usa, y el selector de #843 lo necesita. Por decisión del dueño del proyecto, desde #861
`GET /api/v1/admin/virtual/videos` le devuelve al instructor **toda la biblioteca**, igual que al ADMIN, con una
sola diferencia: las `lessons` de cada video son solo las de sus propios cursos. Un video que usa únicamente otro
instructor aparece con `lessons` vacío (sin títulos de lecciones ni cursos ajenos), y un `videoId` que la biblioteca
ya no tiene solo se marca como `missingInLibrary` si lo usa una lección propia.

Lo que se mantiene: la información de uso se limita a las lecciones propias; **renombrar** sigue siendo solo de los
videos que usa alguna lección propia (si no, `403 VIDEO_NOT_OWNED`); **borrar** sigue siendo solo del ADMIN (`409
VIDEO_IN_USE` si alguna lección lo usa). La restricción por instructor del listado (que cada uno vea solo lo suyo)
queda **diferida**: se retomará más adelante, probablemente junto con la subida de videos y el dueño por colección
(#844). Hasta entonces, cualquier instructor ve los títulos de toda la biblioteca.

## Nota de seguimiento de #864: vista previa de un video de la biblioteca

Fecha: 2026-11-28. Qué: `GET /api/v1/admin/virtual/videos/{videoId}/stream` (ADMIN e INSTRUCTOR) devuelve una URL
firmada y temporal de reproducción de cualquier video de la biblioteca. Por qué: el dueño del proyecto pidió poder
previsualizar los videos desde el listado para decidir cuál va en cada lección; hasta ahora la única forma de ver un
video era la lección del alumno (`GET /lessons/{lessonId}/stream`), que exige que la lección exista, esté publicada
y autorizada, así que el personal no podía ver un video todavía no asignado. Lo usa #865 (vista previa en el BFF).

Decisiones:

- **Quién:** ADMIN e INSTRUCTOR, sobre **cualquier** video de la biblioteca, sin mirar lecciones ni dueños: desde #861
  el instructor ve toda la biblioteca, y la restricción por instructor diferida (decisión 3) no cambia nada acá.
  `SecurityConfig` abre sólo el `GET` de esa ruta a los dos roles (el resto del prefijo sigue siendo de ADMIN).
- **Cuándo se reproduce (regla de "reproducible"):** el video existe, la biblioteca lo terminó de procesar
  (`FINISHED`) **y** tiene copia MP4 (`hasMp4Fallback`), que es lo que sirve el CDN (decisión 8). Es la regla con la
  que la pantalla de gestión ya marca si un video se reproduce. Si no, `409 VIDEO_NOT_PLAYABLE` con un `detail` en
  español que dice por qué (procesando, sin archivo, con error, sin MP4 o estado desconocido). Un video que la
  biblioteca no tiene es `404 VIDEO_NOT_FOUND` y una biblioteca caída es `503 VIDEO_LIBRARY_UNAVAILABLE`; nada de lo
  que dijo Bunny llega a la respuesta.
- **Misma firma y misma vida que la del alumno:** `BunnyNetSignatureService` y el mismo TTL de 4 horas
  (`GetPublicLessonStreamUseCaseImpl.SIGNED_URL_TTL`); el "ahora" sale del puerto `Clock` (ADR-0048). La respuesta
  reutiliza el bloque `stream` del alumno (`url`, `type` constante `HLS`, `expiresAt`), sin `qualities`, y agrega
  `video` (`videoId`, `title`) en lugar de `lesson`.
- **Sin auditoría:** emitir la URL es una lectura y no deja fila en `virtual_video_audit`; renombrar y borrar, que
  modifican la biblioteca, sí se auditan. Si más adelante hace falta saber quién previsualizó qué, se agrega.
- **La URL no se registra ni se guarda:** lleva el token de la CDN. Ni el caso de uso ni el adaptador de firma la
  loguean (éste sólo registra `videoId`, host, archivo y vencimiento), y la vista y el bloque `stream` de la
  respuesta la ocultan en su `toString`. Hay pruebas que capturan los logs del servidor y comprueban que no aparece.
  Quien agregue un filtro de logging de cuerpos de respuesta tiene que excluir esta ruta.
- **Sin red:** el doble en memoria y el firmador local (perfiles `e2e-bunny-net` y `demo` sin claves) alcanzan para
  probar y para trabajar en local; el adaptador real se prueba contra un servidor HTTP falso.

Sin supuestos nuevos sobre Bunny: usa el mismo `GET /library/{id}/videos/{videoId}` y los mismos campos (`status`,
`hasMP4Fallback`) de las notas de #840 y #841. Sigue pendiente probar contra una biblioteca de pruebas que un video
`FINISHED` con `hasMP4Fallback` realmente sirva `play_720p.mp4` con el token (el firmador ya se probó contra el vector
publicado por Bunny, #751), y que `status` pase a `FINISHED` recién cuando termina la copia MP4.

## Nota de seguimiento de #868: miniaturas firmadas

Fecha: 2026-11-29. Qué: `thumbnailUrl` de `GET /api/v1/admin/virtual/videos` y del renombrado deja de ser la URL que
informa Bunny y pasa a ser una URL **firmada y temporal** para el host del CDN configurado. Por qué: con la
autenticación por token del CDN activa, la miniatura que `BunnyStreamVideoLibrary` copiaba tal cual
(`https://<pullzone>/<videoId>/thumbnail.jpg`) no lleva token y el CDN responde `403`, así que todas las miniaturas de
`/gestion/videos` y del selector del formulario de lección eran imágenes rotas; el MP4 sí funcionaba porque lo firma
`BunnyNetSignatureService`. El BFF sólo reenvía `thumbnailUrl`, de modo que el arreglo está en la API.

Decisiones:

- **Se firma un token por archivo, no por directorio.** El puerto `BunnyNetSignatureService` suma
  `generateSignedFileUrl(videoId, fileName, expiración)`, que firma exactamente `/<videoId>/<fileName>` con el mismo
  esquema HS256 que el MP4. No se usa `token_path`: el repositorio no lo documenta ni lo verifica, y un token de
  directorio abriría también el MP4 y cualquier otro archivo del video. `generateSignedUrl` (el MP4) sigue igual y
  delega en el nuevo con el nombre de archivo configurado.
- **Se firma en el caso de uso, después de paginar.** `ListLibraryVideosUseCaseImpl` firma sólo las miniaturas de la
  página que devuelve (a lo sumo 100), nunca las del recorrido de la biblioteca completa, y `RenameLibraryVideoUseCaseImpl`
  la del video que devuelve. `BunnyStreamVideoLibrary` y `VideoLibraryPort` siguen siendo una lectura cruda. Un video que
  una lección usa y la biblioteca ya no tiene (`missingInLibrary`) queda como estaba. El "ahora" sale del puerto `Clock`
  (ADR-0048).
- **El host es siempre el de la pull zone configurada; el nombre de archivo sale de la URL de Bunny.** Se toma el último
  segmento de la ruta de la URL que informa Bunny, decodificado y validado contra `[A-Za-z0-9_-][A-Za-z0-9._-]{0,127}`;
  se ignoran su host y su prefijo de ruta. El `videoId` es el del propio video. Así un host ajeno o una ruta con `..` en
  esa URL nunca llega al navegador. Si no hay URL, no se puede interpretar o el nombre no pasa la validación, la
  miniatura es `null`.
- **Vigencia de 1 hora**, más corta que las 4 horas del video: la miniatura se carga apenas se dibuja la pantalla, un
  listado firma hasta 100 por pedido y cada recarga trae un token nuevo, así que una vida larga sólo ampliaría el tiempo
  en que sirve una URL copiada. Es la constante `VideoThumbnails.THUMBNAIL_TTL`.
- **Una miniatura que no se puede firmar es `null`, nunca un error.** Si el firmador rechaza una (`IllegalArgumentException`
  o `IllegalStateException`), esa miniatura queda `null` y el listado se devuelve igual: una imagen rota no debe romper la
  pantalla. Ningún mensaje, log ni excepción lleva la URL, el token ni la clave.
- **Sin sonda y sin log por miniatura.** `ProbingBunnyNetSignatureService` delega el método nuevo **sin** el `HEAD` de
  diagnóstico (la sonda verifica el MP4, y cien `HEAD` por página serían ruido y carga saliente). El método nuevo no
  registra nada a nivel INFO, a diferencia del MP4, que deja una línea por URL: un listado firma hasta 100 por pedido.
  El firmador local (`e2e-bunny-net`, `demo` sin clave) agrega el archivo a su URL de forma claramente local
  (`<host>/<biblioteca>/<videoId>/<archivo>?exp=..&sig=..`), sin credenciales.

Limitaciones y supuestos:

- **Cada pedido genera un token nuevo**, así que la caché del navegador no ayuda entre recargas del listado: la URL
  cambia aunque la imagen sea la misma. Si más adelante pesa, se puede firmar con una vigencia redondeada (por ejemplo
  al borde de la hora) para que la URL se repita dentro de ese tramo; hoy no se justifica.
- **Una pestaña abierta más de una hora** deja de cargar sus miniaturas (el CDN responde `403`) hasta que se la recarga.
- **La forma real de la miniatura de Bunny sigue verificada sólo por el recorrido manual del 2026-11-29**, en el que
  Bunny envió `https://<pullzone>/<id>/thumbnail.jpg` sin firmar y el CDN respondió `403`. El arreglo no se pudo probar
  contra el CDN real en el desarrollo (no hay claves): las pruebas automáticas usan el vector de Bunny, un servidor HTTP
  falso y el firmador real, y la comprobación contra la biblioteca real queda para el recorrido en el navegador.

## Nota de seguimiento de la validación en producción (#878)

Fecha: 2026-11-29. Qué: tras desplegar `v0.4.0`, la vista previa de un video (#864, #865) falló en producción por dos errores
de configuración del servidor, no del código: `APP_CDN_BUNNYNET_PULLZONEHOSTNAME` con el nombre de la propiedad pegado
delante del valor y, corregido eso, un hostname que no era el del pull zone de la biblioteca. El detalle, el diagnóstico y
el arreglo están en el runbook (`docs/32-VPS-DONWEB-RUNBOOK.md`, sección 2.9, «Incidente del 2026-11-29»).

Qué quedó validado contra la biblioteca real, en producción:

- La URL firmada del MP4 que arma `BunnyNetSignatureService` (HS256, un token por archivo) reproduce un video desde
  `https://mentadance.com`, con la biblioteca en *Block Direct URL File Access* activo, *Allowed domains* `mentadance.com`
  y *Enable direct play* apagado.
- La lectura de un video por su `guid` (`GET /videos/{id}`, que usa la vista previa para comprobar que se puede reproducir)
  respondió con la *API key* de producción: el log de la API no registró ningún error de la biblioteca en esas
  vistas previas. Es evidencia del log, no una prueba dirigida de los supuestos de las notas de #840 y #841.

Qué sigue sin validarse (las tablas de supuestos de #840 y #841 siguen en «pendiente»): la búsqueda junto con la paginación,
la demora del listado tras crear un video, el alcance de la clave de solo lectura, el renombrado y el borrado contra la
biblioteca real, el rol de instructor, la reproducción de una lección por un alumno, y si agregar el dominio a *Allowed
domains* era necesario (se agregó durante el diagnóstico y no se probó sin él).

Lección: la configuración se cargó el 2026-11-09 y no se comprobó contra Bunny hasta el primer uso real, casi tres semanas
después. Además, la validación de arranque de la API (`BunnyNetProperties.requireRealCdnConfiguration`) aceptaba un hostname
con `=`, que no es válido en un host: la API arrancó, firmó URLs inservibles y el único aviso fue una pantalla de «biblioteca
no disponible». #883 endureció esa validación: el hostname del pull zone debe ser un nombre DNS (letras, dígitos, guiones
y puntos), y si no lo es la API falla al arrancar nombrando la propiedad, sin mostrar su valor.
