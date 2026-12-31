# Accesibilidad del BFF web

Auditoría de accesibilidad de las vistas Thymeleaf del BFF (issue #529). Slice 1:
auditoría y correcciones; slice 2: comprobaciones automáticas en CI; slice 3:
re-auditoría tras el nuevo estilo visual, las fotos, el registro con datos
personales y las páginas legales (#649 a #654); slice 4: resumen de errores de
los formularios (hallazgo 23). El objetivo de referencia es **WCAG 2.1 nivel AA**.

> Este documento registra lo que se midió y lo que se revisó. **No** declara
> conformidad con WCAG ni cumplimiento legal: una herramienta automática detecta
> solo una parte de los problemas posibles y los puntos pendientes figuran abajo.

## Alcance

- **Incluido**: vistas del BFF (`bff/src/main/resources/templates`), el CSS
  compilado con Tailwind (`bff/src/main/frontend/css/input.css`), los fragmentos
  comunes (`fragments/layout.html`, `fragments/components.html`,
  `fragments/site.html`, `fragments/legal.html`), las páginas legales
  (`templates/legal/`) y los recursos estáticos que muestran las vistas (fotos,
  logo y video de marca en `static/images/`).
- **Fuera de alcance**: app Android, contenido de los videos (subtítulos, ver
  más abajo), correos transaccionales y la página de pago de Mercado Pago.
- **Automatización**: las comprobaciones de regresión con Playwright + axe-core
  corren en CI (ver "Comprobaciones automáticas en CI"). Detectan regresiones
  detectables por herramienta; no reemplazan la revisión manual.

## Método

| Técnica | Detalle |
|---|---|
| Automática | axe-core sobre Chromium (Playwright), tags `wcag2a`, `wcag2aa`, `wcag21a`, `wcag21aa`. Se registran *violations* e *incomplete* (revisión manual requerida). Versión: **4.13.0 en CI** (la fija `bff/e2e-a11y/package-lock.json`, que instala `npm ci`); la auditoría inicial usó **4.14.0** (herramienta externa al repositorio). |
| Contraste | Cálculo de la razón de luminancia relativa (fórmula WCAG) para cada par texto/fondo de los tokens, los bordes de componentes y el indicador de foco. En el slice 3 se midió con un script descartable y, además, el cálculo quedó como prueba de build (`StylesheetContrastTest`) sobre el CSS compilado. El texto sobre la foto del hero se midió sobre los píxeles reales de la imagen. Axe `color-contrast` se usó en la auditoría inicial. |
| Foco | Recorrido con Tab en `/login` y `/`, leyendo el estilo computado (`outline`, `box-shadow`, `border-color`) de cada control. |
| Código | Revisión de plantillas: jerarquía de encabezados, `main` único, landmarks, errores de formulario, regiones vivas, nombres accesibles, `<video>`, `<img>` y `<svg>`, `autocomplete` de los campos (1.3.5). |

La auditoría inicial usó herramientas instaladas fuera del repositorio, con
axe-core 4.14.0. Las comprobaciones de regresión viven en `bff/e2e-a11y/` (paquete
npm propio): su lockfile fija `@axe-core/playwright` 4.13.0 y axe-core 4.13.0, y
esa es la versión que corre en CI. Los resultados de la auditoría inicial y los de
CI vienen, por lo tanto, de versiones distintas de axe-core.

### Páginas auditadas

Anónimas: `/`, `/classes`, detalle de clase, `/plans`, `/login` (y con error),
`/registro` (y con errores de validación), `/recuperar-contrasena`,
`/recuperar-contrasena/enviado`, `/restablecer-contrasena/{token}` (token
inválido), `/reenviar-activacion`, `/registro/pendiente`, `/cuenta-activada`,
`/activar/{token}` (token inválido), 404 (`/classes/not-a-uuid`), `/error`,
detalle de curso.
Slice 3 (revisión de código, medición de contraste y pruebas de integración,
**sin** nueva corrida de axe): `/registro` con los campos nuevos (nombre,
apellido, teléfono, fecha de nacimiento) y las siete páginas legales
(`/terminos-condiciones`, `/politica-privacidad`, `/politica-cookies`,
`/politica-devolucion`, `/propiedad-intelectual`, `/accesibilidad`, `/contacto`),
además de la cabecera, el pie, el hero y la página de error con las fotos y el
video de marca.
Con sesión de alumno: `/dashboard`, detalle de clase, detalle de curso, dos
lecciones, cotización (`/classes/{id}/cotizar`) y datos de transferencia
(`/compras/transferencia`).

### Resultado de axe

Corresponde a la auditoría de los slices 1 y 2, sobre las 25 vistas **anteriores**
a #649-#654. En el slice 3 no se levantó el stack ni se volvió a correr axe: los
recorridos nuevos de Playwright están escritos (ver "Comprobaciones automáticas
en CI") y su primer resultado válido es el de CI.

| Estado | Páginas | Violations | Incomplete |
|---|---|---|---|
| Antes de las correcciones | 25 | 0 | 1 (`video-caption`, lección reproducible) |
| Después | 25 | 0 | 1 (`video-caption`, ver "Subtítulos") |

Cero violaciones automáticas **no** implica conformidad: axe no evalúa, por
ejemplo, la calidad de los textos alternativos, el orden lógico real ni el uso
con lector de pantalla. Por eso se hizo además la revisión manual y de código.

## Contraste medido

Medido en el slice 3 sobre la paleta vigente (#653), con la fórmula de luminancia
relativa de WCAG 2.1. Mínimos: 4,5:1 para texto, 3:1 para texto grande y
componentes no textuales (bordes de controles, indicador de foco, íconos).
`StylesheetContrastTest` repite estos cálculos sobre el CSS compilado.

Tokens: `brand-deep #043F2E`, `brand-action #2A6F2B`, `brand-bright #78C51C`,
`brand-light #C8F169`, `brand-surface #EEF2E3`; feedback: error `#9B1C1C` sobre
`#FEF2F2`, éxito `#043F2E` sobre `#E2F5BE`, advertencia `#78350F` sobre `#FEF3C7`.

### Texto (mínimo 4,5:1)

| Par | Razón |
|---|---|
| Texto `#043F2E` sobre `#EEF2E3` (página) / blanco (card) / `#F9FAFB` (campo de cuenta) | 10,51 / 11,96 / 11,45 |
| Link `#2A6F2B` sobre blanco / `#EEF2E3` | 6,16 / 5,41 |
| Link sobre superficies de éxito / error / advertencia | 5,29 / 5,63 / 5,54 |
| `.btn-primary`: blanco sobre `#2A6F2B`; en hover, blanco sobre `#043F2E` | 6,16; 11,96 |
| `.btn-secondary`: `#043F2E` sobre blanco; en hover, sobre `#EEF2E3` | 11,96; 10,51 |
| `.btn-light`: `#043F2E` sobre `#C8F169`; en hover, sobre `#78C51C` | 9,25; 5,58 |
| `.btn-outline-light`: `#C8F169` sobre `#043F2E`; en hover (relleno sólido ahora), `#043F2E` sobre `#C8F169` | 9,25; 9,25 |
| Cabecera y menú: `#EEF2E3` sobre `#043F2E`; hover `#C8F169` | 10,51; 9,25 |
| Pie: texto (`#EEF2E3` al 90 %) / links / títulos `#C8F169`, sobre `#043F2E` | 8,81 / 10,51 / 9,25 |
| Panel de marca de las pantallas de cuenta: blanco sobre `#043F2E` | 11,96 |
| Error sobre `#FEF2F2` (alert, badge) / blanco (campo en card) / `#EEF2E3` | 7,45 / 8,15 / 7,16 |
| Éxito `#043F2E` sobre `#E2F5BE` | 10,27 |
| Advertencia `#78350F` sobre `#FEF3C7` | 8,15 |
| Skip link: `#2A6F2B` sobre blanco | 6,16 |
| Resumen de errores: texto y enlaces `#9B1C1C` sobre `#FEF2F2` | 7,45 |
| Placeholder del plugin de formularios `#6B7280` sobre blanco / `#F9FAFB` | 4,83 / 4,63 |

Notas: ninguna plantilla usa `placeholder` hoy (el valor base de Tailwind,
`#9CA3AF`, mide 2,54:1 sobre blanco y el plugin de formularios lo reemplaza; si
se agrega un placeholder, no debe reemplazar a la etiqueta). Ninguna plantilla
tiene controles `disabled`; los componentes inactivos están exentos de 1.4.3
(para referencia, `.btn-primary` deshabilitado, al 50 % de opacidad, mide 2,22:1).

### Texto sobre la foto del hero

El texto va sobre `salon.jpg` / `salon-960.jpg` con un degradé de `#043F2E`.
Medido pixel a pixel sobre la foto real (caja de 1280x440 px en escritorio y de
390x620 px en móvil; "zona de texto" = tramo central de la caja):

| Degradé | Texto `#EEF2E3`, mínimo (zona de texto) | `#C8F169` (botón de contorno, link), mínimo (zona de texto) |
|---|---|---|
| Antes: 55 % a 85 % | escritorio 2,88 (3,61); móvil 3,49 (4,53) | escritorio 2,54 (3,17); móvil 3,07 (3,99) |
| Ahora: 78 % a 90 % | escritorio 5,49 (6,07); móvil 5,98 (6,76) | escritorio 4,83 (5,34); móvil 5,27 (5,95) |

Caso límite (foto blanca pura bajo el degradé más claro): antes 2,86 / 2,51;
ahora 5,47 / 4,82. El texto grande del `h1` solo exige 3:1; el resto (20 px,
botones de 18 px) exige 4,5:1.

### No textual (mínimo 3:1)

| Par | Razón |
|---|---|
| Foco `#2A6F2B` sobre blanco / `#EEF2E3` / `#F9FAFB` | 6,16 / 5,41 / 5,90 |
| Foco sobre superficies de éxito / error / advertencia | 5,29 / 5,63 / 5,54 |
| Foco sobre `#043F2E` (cabecera, pie, hero, panel de cuenta, skip link): antes `#2A6F2B` | 1,94 (no cumplía) |
| Foco sobre esas mismas superficies, ahora `#C8F169` (skip link: blanco) | 9,25 (11,96) |
| Foco sobre `#043F2E` del reproductor de lecciones (no modificado) | 1,94 (no cumple, hallazgo 8) |
| Borde de campo (`.field-input`) `#043F2E` sobre blanco | 11,96 |
| Borde de campo de las pantallas de cuenta sobre la card blanca: antes `#E5E7EB` | 1,24 (no cumplía; el relleno `#F9FAFB` mide 1,05) |
| Ídem, ahora `brand-deep` al 60 % (contra el blanco / contra el relleno) | 3,71 / 3,55 |
| Borde de campo inválido `#9B1C1C` sobre blanco / `#F9FAFB` | 8,15 / 7,80 |
| Resumen de errores: borde y contorno de foco `#9B1C1C` sobre la card blanca | 8,15 |
| Ícono de beneficios `#2A6F2B` sobre blanco | 6,16 |
| Borde de `alert-success` / `alert-error` sobre su superficie | 5,29 / 7,45 |
| Borde de `alert-info`: antes `brand-deep` al 40 % sobre blanco; ahora al 60 % | 2,24; 3,71 |
| Link `#2A6F2B` frente al texto que lo rodea `#043F2E` (sin subrayado no alcanza 3:1, 1.4.1) | 1,94 |
| Borde de `card` (20 %) y anillo de `badge-neutral` (30 %), decorativos | 1,45 / 1,76 (no exigido: el contenido se identifica por texto y sombra) |

Valores de la paleta: no se modificó ningún token. Los ajustes del slice 3 son
de CSS (degradé del hero, color del foco sobre fondos oscuros, borde de campos y
de `alert-info`, subrayado de links, hover del botón de contorno).

## Hallazgos

Prioridad por impacto en el usuario: **Alta** (bloquea o confunde con
tecnología asistiva), **Media**, **Baja**.

| # | Hallazgo | Criterio WCAG | Prioridad | Estado |
|---|---|---|---|---|
| 1 | Inputs de formulario: `@tailwindcss/forms` reemplazaba el outline por un anillo azul de 1 px (`#2563EB`), fuera de la paleta y más débil que el resto del sitio. Ahora usan el mismo outline de 2 px y borde `brand-action`. | 2.4.7 Foco visible | Media | Resuelto |
| 2 | `<video>` sin nombre accesible ni texto alternativo para navegadores sin soporte. Ahora tiene `aria-label` ("Video de la lección: ...") y texto de respaldo; `preload="metadata"`. | 4.1.2, 1.1.1 | Media | Resuelto |
| 3 | Varios `<nav>` sin nombre (migas de pan en 5 vistas y accesos en `/`). Ahora todos llevan `aria-label`. | 1.3.1, 2.4.1 | Media | Resuelto |
| 4 | Destino del skip link (`<main id="main">`) no enfocable: en algunos navegadores el foco no se movía. Ahora `tabindex="-1"` (sin outline, no es un control). | 2.4.1 Saltar bloques | Media | Resuelto |
| 5 | Página de error en inglés mezclado con español ("Status:", "Error: Not Found", "Go to Home") dentro de `lang="es"`. Ahora en español y sin exponer el mensaje crudo. | 3.1.2 Idioma de las partes, 3.3.x | Baja | Resuelto |
| 6 | Errores de campo vinculados con `aria-invalid` y `aria-describedby` (ya implementado en `components :: field`); se agregó prueba de regresión. | 3.3.1, 1.3.1, 4.1.2 | Alta | Verificado (sin cambios) |
| 7 | Sin subtítulos (`<track>`) en el reproductor. Axe lo marca como *incomplete* (`video-caption`). | 1.2.2 Subtítulos (grabado) | Alta | Conocido, fuera de este slice (ver abajo) |
| 8 | Foco sobre el fondo oscuro del reproductor mide 1,94:1; además el contenedor tiene `overflow-hidden`, que puede recortar el outline. Los controles nativos del navegador dibujan su propio foco. | 1.4.11 Contraste no textual, 2.4.7 | Baja | Conocido |
| 9 | Borde de `alert-info` (2,24:1). El mensaje se entiende por el texto (contraste 11,96:1), el borde no era esencial. En el slice 3 se subió a `brand-deep` al 60 % (3,71:1 contra el blanco). | 1.4.11 | Baja | Resuelto (slice 3) |
| 10 | Texto de 12 px (`text-small`) del tamaño tipográfico de referencia; verificar zoom 200 % y *reflow* 320 px de forma manual. En el slice 3 ninguna plantilla usa `text-small` (el texto más chico es `text-sm`, 14 px), pero el zoom y el *reflow* con el nuevo layout (cabecera con menú móvil, hero, tarjeta de dos paneles) no se probaron. | 1.4.4, 1.4.10 | Media | Pendiente de prueba manual |
| 11 | Modo oscuro (`darkMode`) no habilitado: no hay paleta oscura que medir. Si se habilita, hay que medir contraste en oscuro. | 1.4.3 | Baja | Fuera de alcance |
| 12 | Fondo animado de login/registro de la app de referencia no portado: las pantallas de cuenta usan un fondo verde sólido (`auth-shell`) sin animación. Si se porta una animación, respetar `prefers-reduced-motion` (ya hay una regla global) y medir contraste sobre ella. El degradé del hero sí se midió (hallazgo 15). | 2.3.3, 1.4.3 | Baja | Fuera de alcance |
| 13 | Links subrayados siempre (no se distinguen solo por color). Se rompió con #651 en las pantallas de cuenta (hallazgo 18) y se restituyó en el slice 3. | 1.4.1 Uso del color | Media | Verificado (ver hallazgo 18) |
| 14 | Contraste del botón principal de la app de referencia (~2,1:1): no replicar; el BFF usa `#2A6F2B` con 6,16:1. | 1.4.3 | Media | Verificado (corregir en la app de referencia) |
| 15 | Texto del hero sobre la foto: con el degradé 55 %-85 % el texto `#EEF2E3` medía 2,88:1 como mínimo (3,61:1 en la zona de texto, escritorio) y `#C8F169` (botones de contorno, link) 2,54:1 (3,17:1), bajo el 4,5:1. El degradé pasó a 78 %-90 % (mínimos 5,49:1 y 4,83:1 sobre la foto real; 5,47:1 y 4,82:1 con foto blanca pura). El hover del botón de contorno ahora rellena sólido, en vez de aclarar la foto (9,25:1). Axe suele no poder evaluar texto sobre imágenes de fondo, por eso se cubre con `StylesheetContrastTest`. | 1.4.3 Contraste mínimo | Alta | Resuelto (slice 3) |
| 16 | Foco sobre superficies oscuras (cabecera, pie, hero, panel de marca, skip link sobre la cabecera): el anillo verde `#2A6F2B` medía 1,94:1 contra `#043F2E`. Ahora es `#C8F169` (9,25:1) y blanco en el skip link (11,96:1). Excepción: el reproductor de lecciones (hallazgo 8). | 2.4.7, 1.4.11 | Media | Resuelto (slice 3) |
| 17 | Borde de los campos de login, registro, recuperación y reenvío (`auth-body`): `#E5E7EB` sobre la card blanca medía 1,24:1 y el relleno 1,05:1, así que el campo casi no se distinguía. Ahora el borde es `brand-deep` al 60 % (3,71:1 contra el blanco, 3,55:1 contra el relleno). | 1.4.11 Contraste no textual | Media | Resuelto (slice 3) |
| 18 | Links dentro de las pantallas de cuenta sin subrayado (`no-underline`): el verde de los links frente al texto que los rodea mide 1,94:1 (hace falta 3:1 o un indicador no cromático). Se restituyó el subrayado global. | 1.4.1 Uso del color | Media | Resuelto (slice 3) |
| 19 | Video de marca de la página de error: arrancaba solo, mudo y en bucle (`loop`), sin controles. Un bucle dura más de 5 s y no se podía pausar. Se quitó `loop`: el video dura 4,04 s, se reproduce una vez y queda en el logo final, y con movimiento reducido ya se reemplazaba por la imagen quieta. Una prueba exige que dure 5 s o menos. | 2.2.2 Pausar, detener, ocultar | Media | Resuelto (slice 3) |
| 20 | Registro con datos personales (#652): `autocomplete` correcto en nombre (`given-name`), apellido (`family-name`), teléfono (`tel`, `type="tel"`), fecha de nacimiento (`bday`, `type="date"`) y contraseñas (`new-password`); el email usa `username` (válido en la lista de propósitos de 1.3.5). Etiquetas asociadas y campos obligatorios con `required`; el opcional lo dice en la etiqueta. Se agregaron pruebas de regresión. | 1.3.5, 1.3.1, 3.3.2 | Media | Verificado (sin cambios) |
| 21 | La fecha de nacimiento no explicaba el formato: un navegador sin calendario muestra un campo de texto y el servidor espera `AAAA-MM-DD`. Se agregó una ayuda vinculada con `aria-describedby` (junto con el error, cuando lo hay). | 3.3.2 Etiquetas o instrucciones, 1.3.1 | Media | Resuelto (slice 3) |
| 22 | Imágenes: las cuatro fotos de la home tienen texto alternativo descriptivo (revisado en el código); el logo, los íconos SVG de beneficios y del menú son decorativos (`alt=""` o `aria-hidden="true"`); el video de la página de error es `aria-hidden` y la imagen quieta de respaldo lleva `alt="Menta Dance"`. La pertinencia de los textos alternativos es un juicio editorial y no se verificó con usuarios. | 1.1.1 Contenido no textual | Media | Verificado (revisión de código) |
| 23 | Tras enviar un formulario inválido la página se vuelve a cargar y los errores quedaban solo junto a cada campo, sin resumen y con el foco al comienzo de la página: había que recorrer los campos con Tab para encontrarlos. Ahora los formularios con errores de campo (`/registro`, `/recuperar-contrasena`, `/restablecer-contrasena`, `/reenviar-activacion` y `/activar/{token}` cuando la cuenta debe elegir su contraseña, #378) muestran un resumen de errores (patrón *error summary*): un grupo enfocable con "Hay N errores en el formulario" y un enlace por error que lleva al campo. Un script estático (`/js/error-summary.js`) mueve el foco al resumen al cargar y hace que cada enlace enfoque su campo; sin JavaScript el resumen igual se muestra arriba y los enlaces saltan al campo. El resumen no es una región viva (`role="alert"`): la recarga de la página ya la anuncia el navegador y cada mensaje debe anunciarse una sola vez. El criterio 4.1.3 (mensajes de estado) no aplica: es una recarga completa de la página, no un mensaje de estado dentro de ella. Cubierto por pruebas de integración y un recorrido de Playwright (escrito, no ejecutado localmente). No se probó cómo lo anuncian los lectores de pantalla. | 3.3.1, 3.3.3 (patrón *error summary*) | Media | Resuelto (slice 4); pendiente de prueba manual con lector de pantalla |
| 24 | La contraseña de `/login` se escribe a ciegas (#935): quien duda de lo que tipeó (teclado móvil, mayúsculas, símbolos) no puede comprobarlo y arriesga un bloqueo por intentos. Se agregó el botón «Mostrar contraseña» / «Ocultar contraseña» (`components :: passwordToggle`, ver "Botón «Mostrar contraseña» (#935)" más abajo). Es un `<button type="button">` que nace `hidden` y que un script propio (`/js/password-toggle.js`) muestra: sin JavaScript no aparece y el campo funciona igual. | 1.3.1, 2.1.1, 2.4.7, 4.1.2, 4.1.3 | Media | Resuelto (login); pendiente de prueba manual con lector de pantalla y gestor de contraseñas |

### Revisión de código

- **Encabezados**: un único `h1` por vista; sin saltos de nivel (cubierto por
  `assertHeadingsInOrder` en las pruebas de integración). Los títulos del pie son
  `h2`.
- **Landmarks**: un único `<main>`; `header` y `footer` únicos, por lo que no
  requieren nombre; los `nav` (principal, principal móvil, pie de página e
  información legal) están todos nombrados.
- **Enlace "Gestión"** (#828): solo ADMIN, INSTRUCTOR y RECEPTIONIST lo ven (menú de escritorio y móvil, pie de
  página y botón del panel); su nombre accesible es el texto visible y comparte estilo, foco y contraste con
  "Ir a mi panel". Cubierto por `StaffManagementLinkIntegrationTest`; sin probar con axe ni lector de pantalla.
- **Regiones vivas**: `alert` usa `role="alert"` para errores y `role="status"`
  para el resto; cada mensaje aparece una sola vez. En `/login` el error de
  credenciales se muestra en una única región `role="alert"`.
- **Resumen de errores** (`components :: errorSummary`, hallazgo 23): `div` con
  `tabindex="-1"`, `role="group"` nombrado por su `h2` y `data-error-summary`,
  dentro del `<form>` y después del `h1` (un solo `h1`, sin saltos de nivel). No
  usa `role="alert"` ni `aria-live`; los mensajes por campo tampoco son regiones
  vivas. Los enlaces apuntan al `id` de cada `<input>` en el orden del
  formulario (la plantilla pasa la correspondencia error → campo, por ejemplo
  `passwordConfirmed` → `passwordConfirmation`). Con errores, el primer campo no
  pide `autofocus`, para que el navegador no le quite el foco al resumen. El
  login no lo usa: su único error es el de credenciales, en un `role="alert"`.
- **Formularios de cursos virtuales** (`/gestion/cursos-virtuales/nuevo` y `/{id}/editar`, #367): usan
  `errorSummary` y los fragmentos de campo (`<label for>`, ayuda y error enlazados con `aria-describedby`,
  `aria-invalid`). `checkboxField` (casilla "Curso premium") pone el `<label for>` junto a la casilla y su ayuda en
  `aria-describedby`; `optionalSelectField` deja el `<select>` sin `required` para que "Yo (administrador)" sea una
  opción válida. En la lista, cada "Editar" lleva el título del curso en un texto `sr-only`. Cubierto por
  `ManagementVirtualCourseFormIntegrationTest`; sin probar con lector de pantalla ni en navegador.
- **Estructura y módulos de cursos virtuales** (`/gestion/cursos-virtuales/{id}/estructura` y `/modulos/**`, #367):
  encabezados `h1` (curso) > `h2` (Módulos) > `h3` (cada módulo), módulos en `<ol>` y lecciones en `<ul>`; el estado
  y la gratuidad van como texto, no solo color. Los enlaces y botones "Editar módulo", "Subir" y "Bajar" llevan el título
  del módulo en un texto `sr-only`; "Subir" y "Bajar" son botones de formulario (sin JavaScript) y no se renderizan
  deshabilitados en el borde. El formulario del módulo usa `errorSummary`, `field` y `checkboxField`. Cubierto por
  `ManagementVirtualModuleIntegrationTest`; **no cubierto** por axe ni probado con lector de pantalla ni en navegador.
- **Lecciones de cursos virtuales** (`/gestion/cursos-virtuales/{id}/modulos/{id}/lecciones/**`, #367): en la
  estructura, "Agregar lección" y "Editar" llevan el módulo o el título de la lección en un texto `sr-only`. El formulario
  usa `errorSummary`, `field`/`optionalField`, `limitedTextareaField` y `checkboxField`; el identificador de video y la
  duración tienen su ayuda y su error asociados por `aria-describedby`. Cubierto por
  `ManagementVirtualLessonIntegrationTest`; **no cubierto** por axe ni probado con lector de pantalla ni en navegador.
- **Acciones sobre las lecciones en la estructura** (#831): cada lección es un `<li>` con el título como enlace a su
  edición (nombre accesible "{título}, lección del módulo {módulo}" por un texto `sr-only`), "Editar" y "Borrar" (enlaces,
  con "lección {título}" en `sr-only`) y "Subir" y "Bajar" (botones de formulario, "la lección {título}" en `sr-only`);
  el primero no tiene "Subir" y el último no tiene "Bajar", sin botones deshabilitados. El resultado de mover o borrar
  llega como aviso en `role="status"` tras la redirección, que se anuncia una sola vez. La confirmación de borrado
  (`leccion-borrar.html`) tiene `h1`, el título de la lección en `<strong>` escapado, el efecto escrito ("Se borra también
  el progreso de los alumnos en esta lección. Esta acción no se puede deshacer."), `.btn-danger` con el texto "Sí, borrar
  la lección" (el significado no depende del color) y el enlace "Volver a la estructura"; los errores van en `role="alert"`.
  Cubierto por `ManagementVirtualLessonActionsIntegrationTest`. **No verificado**: axe; lector de pantalla (cómo se lee el
  nombre del enlace del título con el texto `sr-only`, el orden de lectura de la lista con botones dentro de cada
  `<li>` y que el aviso `role="status"` se anuncie tras la redirección, ni hacia dónde queda el foco después de mover o
  borrar); navegador real (con teclado, foco visible, reflujo a 320 px y el contraste de `.btn-danger`, calculado y no
  medido); el efecto de muchas lecciones en la longitud de la página.
- **Publicar, despublicar y borrar cursos virtuales** (`/gestion/cursos-virtuales/{id}/publicar|despublicar|borrar`, #367):
  una plantilla de confirmación (`confirmar.html`) con `h1`, el título del curso en `<strong>` (escapado), el estado como
  texto y un botón de confirmar y el enlace "Volver". Borrar usa `.btn-danger` pero el botón dice "Sí, borrar el curso" y
  la página aclara que no se puede deshacer: el significado no depende del color. Los errores van en un `role="alert"`
  sobre la confirmación y las notas de estado en `role="status"`; en la lista, "Publicar", "Despublicar" y "Borrar" llevan el
  título del curso en un texto `sr-only`. Cubierto por `ManagementVirtualCourseStatusIntegrationTest`; **no cubierto**
  por axe ni probado con lector de pantalla ni en navegador (contraste del botón destructivo calculado, no medido).
- **Imágenes/SVG**: hay fotos (`<img>` con `alt`, tamaño y `srcset`), un logo
  decorativo (`alt=""` junto al nombre visible), íconos SVG con `aria-hidden="true"`
  y un `<video>` decorativo (ver hallazgos 19 y 22).
- **Botones y links**: todos tienen texto visible; los botones "Cotizar solo
  esta clase" se asocian a su sesión con `aria-describedby`. El menú móvil es un
  `<details>` con `<summary aria-label>`.
- **Páginas legales**: encabezados en orden, un `h1`, aviso de revisión pendiente
  como `role="note"`; sin hallazgos adicionales en la revisión de código.

## Subtítulos (hueco conocido)

El reproductor de lecciones (`lesson.html`) **no** ofrece pistas de subtítulos
(`<track kind="captions">`): el contrato de la API de streaming no expone
archivos de subtítulos ni su idioma. Es el principal hueco accesible del
producto y afecta a personas sordas o con dificultad auditiva (criterio 1.2.2).
No se resuelve en este slice porque requiere cambios de contrato y de carga de
contenido; no se declara conformidad con ese criterio. Lo mismo vale para la vista previa de videos de la biblioteca
(#865, `ver.html`): tampoco tiene `<track>`, porque la API de la biblioteca no expone subtítulos; queda atada a la misma
tarea de seguimiento (#568).

### Tarea de seguimiento propuesta

> **Subtítulos para videos de lecciones (WCAG 1.2.2)**
>
> - Definir en la API virtual (módulo `virtual`) el modelo de subtítulos por
>   lección: idioma, etiqueta y URL de un archivo WebVTT, y exponerlos en la
>   respuesta de `GET /api/v1/virtual/lessons/{id}/stream` (o endpoint
>   asociado).
> - Permitir a admin/instructor cargar y reemplazar el archivo WebVTT.
> - En `lesson.html`, renderizar `<track kind="captions" srclang label src>`
>   por cada pista (con `default` para el idioma de la interfaz).
> - Revisar la política CSP (`media-src`, `connect-src`) para el origen de los
>   `.vtt`.
> - Criterio de aceptación: una lección con subtítulos los muestra en el
>   reproductor y axe deja de marcar `video-caption` como *incomplete*; las
>   lecciones sin subtítulos muestran un aviso textual.

## Verificación del slice 3

| Qué | Cómo | Estado |
|---|---|---|
| Contraste de tokens, degradé del hero, foco sobre fondos oscuros, borde de campos, subrayado de links, `alert-info` | `StylesheetContrastTest` (JUnit sobre el CSS compilado) | Cubierto por prueba de build |
| Registro: propósito de los campos, ayuda de fecha de nacimiento, `aria-describedby` válido | `RegistrationIntegrationTest` | Cubierto por prueba de integración |
| Video de la página de error sin bucle y de 5 s o menos | `SiteImagesIntegrationTest` | Cubierto por prueba de integración |
| Skip link con foco blanco | `PageLayoutIntegrationTest` | Cubierto por prueba de integración |
| Recorridos Playwright + axe de las páginas legales y del registro nuevo | `bff/e2e-a11y/tests/journeys.spec.js` | Escritos, **no ejecutados** en este slice |
| Teclado, lector de pantalla, zoom 200 % y *reflow* 320 px | Procedimiento de prueba manual (abajo) | **Pendiente de prueba manual** |
| Subtítulos de lecciones (hallazgo 7, #568) | Fuera de alcance | Conocido |

Nada de esto declara conformidad con WCAG 2.1 AA.

## Verificación del slice 4 (resumen de errores)

| Qué | Cómo | Estado |
|---|---|---|
| Resumen presente con el conteo (singular y plural), enlaces a `<input>` existentes en orden de formulario, en los cuatro formularios con errores de campo; ausente en un GET sin errores; sin `role="alert"` ni `aria-live`; un solo `h1` y encabezados en orden; sin `autofocus` cuando hay resumen; script externo con hash de contenido | `ErrorSummaryIntegrationTest` | Cubierto por prueba de integración |
| Contraste del resumen (texto, enlaces, borde) y contorno de foco propio | `StylesheetContrastTest` | Cubierto por prueba de build |
| Foco en el resumen al cargar y enlaces que enfocan cada campo, en un navegador real | Recorrido `register error summary takes focus...` en `journeys.spec.js` | Escrito, **no ejecutado** localmente (primer resultado válido: CI) |
| Anuncio con lector de pantalla (VoiceOver, NVDA) | Procedimiento de prueba manual (arriba) | **Pendiente de prueba manual** |

Notas: el CSP no se modificó porque ni el BFF ni el NGINX del repositorio envían
`Content-Security-Policy` hoy; el script es un archivo del mismo origen (sin
código en línea), así que también cumple `script-src 'self'`. Como NGINX cachea
`*.js` 30 días como inmutable, el script se sirve con hash de contenido
(`/js/error-summary-<hash>.js`), igual que la hoja de estilos.

## Estructura del curso virtual y componentes de administración (#849)

Rediseño de `/gestion/cursos-virtuales/{id}/estructura` y de las pestañas de gestión según la referencia de
`docs/design/admin/estructura-curso/`. Sin colores nuevos: se usan los tokens de siempre, así que cada par se midió
con la fórmula de WCAG 2.1 (script descartable; `StylesheetContrastTest` repite los pares clave sobre el CSS compilado).
La referencia usa gris claro para textos secundarios y amarillo para advertencias, que no llegan a 4,5:1; se reemplazaron.

### Texto (mínimo 4,5:1)

| Par | Razón |
|---|---|
| Texto secundario `.text-muted` (`brand-deep` al 80 %) sobre blanco / sobre `#EEF2E3` (página) | 6,65 / 6,05 |
| (descartado) `brand-deep` al 70 % sobre blanco / sobre `#EEF2E3` | 4,90 / 4,59 (justo; se subió a 80 %) |
| Pestaña activa `.admin-tab-active`: `#EEF2E3` sobre `#043F2E`; pestaña inactiva y su hover: `#043F2E` sobre blanco / `#EEF2E3` | 10,51; 11,96 / 10,51 |
| Número del módulo seleccionado: blanco sobre `#043F2E`; no seleccionado: `#043F2E` sobre `#EEF2E3` | 11,96; 10,51 |
| "Borrar" `.btn-ghost-danger`: `#9B1C1C` sobre blanco; en hover, sobre `#FEF2F2` | 8,15; 7,45 |
| "Editar" / "Editar módulo" `.btn-ghost`: `#043F2E` sobre blanco; hover (`brand-deep` al 10 %) / sobre el pie de la tarjeta de detalle | 11,96; 10,00 / 9,39 |
| "Agregar lección" `.btn-light`: `#043F2E` sobre `#C8F169`; hover sobre `#78C51C` | 9,25; 5,58 |
| "Crear nuevo módulo" `.btn-dashed`: `#2A6F2B` sobre `#EEF2E3`; hover sobre blanco | 5,41; 6,16 |
| "Subir" / "Bajar" / "Editar módulo" `.btn-secondary`: `#043F2E` sobre blanco | 11,96 |
| Etiqueta "Gratuita", "Con video", "Seleccionado" (`badge-success`) / "Sin video" (`badge-warning`) / "Con suscripción", "Vista previa" (`badge-neutral`) | 10,27 / 8,15 / 10,51 |
| Ícono de lección con video `#2A6F2B` sobre `#E2F5BE` (ícono, texto no) / sin video `#78350F` sobre `#FEF3C7` | 5,29 / 8,15 |
| Título enlazado `.link-title` `#043F2E` sobre blanco; hover `#2A6F2B` | 11,96; 6,16 |
| Aviso con ícono: mismos pares que `alert-*` (éxito 10,27, error 7,45, info 11,96); el ícono usa el color del texto | 10,27 / 7,45 / 11,96 |

### No textual (mínimo 3:1)

| Par | Razón |
|---|---|
| Borde del módulo seleccionado (borde y anillo `#043F2E`) sobre la tarjeta blanca | 11,96 |
| Borde punteado de "Crear nuevo módulo" `#2A6F2B` sobre `#EEF2E3` | 5,41 |
| Foco global `#2A6F2B` sobre blanco / `#EEF2E3` (pestañas, botones y enlaces nuevos: ninguno está sobre fondo oscuro) | 6,16 / 5,41 |
| Borde de las tarjetas (`brand-deep` al 20 %) y anillo del número del módulo (30 %), decorativos | 1,45 / 1,76 (no exigido: cada elemento se identifica por su texto) |

### Revisión de código

- El módulo seleccionado se marca con `aria-current="true"` en el enlace, borde marcado **y** el texto "Seleccionado".
- "Sin video" es una etiqueta con ícono **y** texto; "Con video", "Gratuita" y el estado del curso llevan el texto,
  y el estado tiene además el prefijo `sr-only` "Estado: ". El punto de color es decorativo.
- Todos los SVG son `aria-hidden="true"` y `focusable="false"` (lo comprueba una prueba de integración) y ninguno es el
  único contenido de un enlace o botón. Se conservan los textos `sr-only` de #831 ("Subir la lección X", "Editar
  módulo X", ", lección del módulo Y", "Agregar lección al módulo X").
- Jerarquía de encabezados: `h1` (curso), `h2` ("Módulos"), `h3` (módulos), `h4` (lecciones). Orden de lectura: vínculo
  "Volver", cabecera, aviso, lista de módulos, detalle del seleccionado. La lista de módulos precede al detalle en el DOM.
- Botones de acción de fila (`.btn-sm`): alto de 32 px (`py-1.5` más texto de 14 px), separados al menos 4 px.
- Foco visible: el global `:focus-visible` (2 px `#2A6F2B`, con separación) cubre los elementos nuevos.
- El selector de módulo funciona sin JavaScript (enlaces `?modulo=`).

### Qué se verificó y qué no

- **Verificado**: pruebas de integración (selección, marcas, nombres accesibles, SVG decorativos, escape de títulos,
  sin `th:utext` ni `/api/v1`), cálculo de contraste de la tabla y `StylesheetContrastTest`. Además, una **corrida
  local de axe-core 4.13.0** (tags `wcag2a`, `wcag2aa`, `wcag21a`, `wcag21aa`) y capturas en Chrome a 1280, 1024 y
  390 px sobre el HTML que renderizan las pruebas con el CSS compilado (servido en un puerto aparte, sin levantar el
  BFF ni la API): 0 violaciones y 0 *incomplete* en cinco variantes (módulo por defecto, `?modulo=`, módulo sin
  lecciones, con aviso y curso vacío). **No es** el job `accessibility` de CI, que levanta el stack con `dev.sh`
  (puertos 8080 y 8081) y no corre estas pantallas de gestión (sus recorridos no incluyen `/gestion`).
- **No verificado**: lector de pantalla (VoiceOver, NVDA) sobre las pantallas nuevas, el orden de tabulación real con
  teclado, zoom al 200 % y reflujo a 320 px, otros navegadores, el modo de alto contraste, y el recorrido manual como
  administrador con la API y el BFF reales. Las pestañas de gestión restyleadas afectan a **todas** las pantallas de
  gestión: solo se miró esta.

## Videos de la biblioteca (#842)

Pantallas `/gestion/videos` (listado con búsqueda, renombrar y borrar). Sin colores nuevos: los recuadros de la vista
previa usan pares ya medidos (ver más arriba), y la etiqueta de estado es la de siempre (`dotBadge`).

### Texto (mínimo 4,5:1)

| Par | Razón |
|---|---|
| Recuadro neutro "Sin miniatura" `.preview-box-neutral`: `#043F2E` sobre `#EEF2E3` | 10,51 |
| Recuadro de advertencia `.preview-box-warning`: `#78350F` sobre `#FEF3C7` (lo usa #843 para "Esta lección no tiene video asociado por el momento.") | 8,15 |
| Recuadro "Este video ya no existe en la biblioteca." `.preview-box-danger`: `#9B1C1C` sobre `#FEF2F2` | 7,45 |
| Estado: "Con MP4" (`badge-success`) / "Sin MP4", "Procesando" (`badge-warning`) / "Con error", "Ya no existe" (`badge-danger`) / "Esperando el archivo", "Sin dato" (`badge-neutral`) | 10,27 / 8,15 / 7,45 / 10,51 |
| Enlace "Borrar" `text-feedback-error` sobre blanco | 8,15 |

Son los valores de las tablas de #849; no se volvieron a medir con un script para esta pantalla.

### No textual (mínimo 3:1)

El borde punteado de los recuadros es decorativo (cada recuadro se entiende por su texto), igual que el de las tarjetas.
La imagen de la miniatura no lleva información que no esté en el texto de la fila: `alt=""`.

### Revisión de código

- El estado es siempre texto ("Con MP4", "Sin MP4" con la nota "No se va a reproducir con la configuración actual del CDN.",
  "Procesando", "Con error", "Ya no existe", "Esperando el archivo", "Sin dato"); el punto de color solo lo refuerza.
- Un video que ya no existe lleva un aviso de texto en el lugar de la miniatura, el estado "Ya no existe", su
  identificador en texto y las lecciones que lo usan como enlaces; un video sin miniatura, el texto "Sin miniatura". Ningún
  recuadro vacío.
- Tabla con `<caption>`, `<th scope="col">`, título como `<th scope="row">`, contenedor con `role="region"`, `aria-label`
  y `tabindex="0"` (para el desplazamiento horizontal con teclado). Los enlaces "Renombrar" y "Borrar" llevan el título
  del video en un texto `sr-only`; los de las lecciones dicen "Curso › Módulo › Lección".
- Búsqueda con `role="search"`, etiqueta visible y botón; paginación en `<nav aria-label>` con `aria-current` en la página
  actual y "Anterior"/"Siguiente" deshabilitados con `aria-disabled`. Los avisos usan `role="status"` (éxito) y
  `role="alert"` (error). El formulario de renombrar usa el resumen de errores y `aria-invalid`/`aria-describedby` de
  `fragments/components`.
- Los SVG son decorativos (`aria-hidden`, `focusable="false"`) y ninguno es el único contenido de un enlace o botón.
- Foco visible: el global `:focus-visible`.

### Qué se verificó y qué no

- **Verificado**: pruebas de integración (MockMvc y WireMock) de que el HTML trae el texto de cada estado, la estructura de
  la tabla, los enlaces con nombre accesible, el aviso de "ya no existe", el recuadro "Sin miniatura", que solo se renderiza
  una miniatura `https`, el escape de todo texto de la API, y que no aparece `/api/v1` ni el `detail` de la API.
- **No verificado**: axe (ni local ni el job `accessibility` de CI, que no recorre `/gestion`), lector de pantalla
  (VoiceOver, NVDA), orden de tabulación real, zoom al 200 % y reflujo a 320 px, otros navegadores, alto contraste, que
  los recuadros nuevos se vean bien (no se miró la pantalla renderizada ni el CSS compilado de `.preview-*`), el contraste
  medido con script sobre este CSS (se tomaron los valores de #849), y el recorrido manual como administrador con la API y el
  BFF reales.

## Selector de video de la lección (#843)

Formulario de alta y edición de lección (`leccion-form.html`): `<select>` con la biblioteca, vista previa, aviso y el
identificador pegado en un `<details>`. Colores: `.alert-warning` usa el mismo par que `.preview-box-warning`.

### Texto (mínimo 4,5:1) y no textual (3:1)

| Par | Razón |
|---|---|
| Aviso `.alert-warning` y recuadro `.preview-box-warning`: `#78350F` sobre `#FEF3C7` | 8,15 |
| Recuadro "Sin miniatura" `.preview-box-neutral` y "ya no existe" `.preview-box-danger` | 10,51 / 7,45 |

`StylesheetContrastTest` ahora mide `.alert-warning` y los tres `.preview-box-*` sobre la hoja compilada (antes los recuadros
de #842 no estaban en ella: faltaban en el `safelist` de Tailwind). Se usó la hoja compilada real en la captura de abajo.

### Revisión de código

- Etiqueta visible "Video de la lección (opcional)" ligada con `for`/`id` al `<select>`; el `<select>` apunta con
  `aria-describedby` a su ayuda (`videoId-help`) y al panel de estado (`videoId-status`); `aria-invalid` si tiene error. El
  campo pegado tiene su propia etiqueta, ayuda y errores (`fragments/components`), y su enlace en el resumen de errores.
- El estado y si hay MP4 están **en el texto de cada opción** ("Listo, sin MP4 (no se va a reproducir)"): nunca solo color. Los
  avisos son texto con ícono decorativo (`aria-hidden`) y `role="status"` (`alert('warning', ...)`); la miniatura lleva `alt=""`
  porque el título está al lado; un video sin miniatura o inexistente dice el motivo en un recuadro con texto.
- Si la biblioteca no responde, el aviso explica qué hacer ("pegá el identificador ... o dejalo vacío"), el `<select>` no se
  renderiza y el `<details>` queda abierto, con el campo de texto prellenado en la edición.
- "Pegar un identificador" es un `<details>/<summary>` nativo: funciona con teclado (Enter/Espacio) y sin JavaScript.
- **Sin JavaScript**: todo el formulario guarda sin JavaScript y no se agregó ningún script. Consecuencia conocida: el panel de
  vista previa y el aviso reflejan el video seleccionado **al cargar la página**, no cambian al elegir otra opción
  (el texto de cada opción ya trae el estado).
- Sin búsqueda por texto en el selector: un `<select>` nativo salta por la inicial al tipear. Más de 100 videos: el aviso del
  formulario lo dice y queda el identificador pegado (ver `docs/31-BFF-TAILWIND.md`).
- Foco visible: el global `:focus-visible`.

### Qué se verificó y qué no

- **Verificado**: pruebas de integración (MockMvc y WireMock) del HTML (opciones, avisos, `role="status"`, `aria-describedby`,
  `<details>` cerrado/abierto, escape de títulos, sin `/api/v1`); medición de contraste de la hoja compilada; y una
  **corrida local de axe-core 4.13.0** (`wcag2a`, `wcag2aa`, `wcag21a`, `wcag21aa`) más una captura en Chrome (1280 px) sobre el
  HTML renderizado por las pruebas con el CSS compilado, servido en un puerto aparte (sin levantar el BFF ni la API), en dos
  variantes: edición con un video sin MP4 y edición con la API de videos caída: 0 violaciones y 0 *incomplete*.
- **No verificado**: recorrido manual real como administrador e instructor con la API y el BFF levantados; lector de pantalla
  (VoiceOver, NVDA) con el `<select>`, el panel de estado y el `<details>`; orden de tabulación real; zoom al 200 % y reflujo a
  320 px; otros navegadores; alto contraste; el job `accessibility` de CI (no recorre `/gestion`); alta con errores, el aviso con
  un video inexistente o con más de 100 videos en un navegador.

## Vista previa de un video (#865)

Página `ver.html` (`GET /gestion/videos/{videoId}/ver`, `ADMIN` e `INSTRUCTOR`), el enlace "Ver" de cada fila reproducible de
`/gestion/videos` y el enlace "Ver el video elegido" del formulario de lección. No se agregó ningún color, clase ni script: se
reutilizan las clases del reproductor del alumno (`lesson.html`) y los enlaces comunes, por lo que no hay pares de contraste
nuevos que medir.

### Revisión de código

- **Reproductor**: `<video controls preload="metadata">` nativo, con los controles del navegador (accesibles con teclado y con
  lector de pantalla según cada navegador), dentro del mismo contenedor `aspect-video` que el del alumno. `aria-label="Video:
  {título}"` (título escapado) y un texto de respaldo dentro del `<video>` para quien no puede reproducirlo. **Sin
  `autoplay`**: el video no arranca ni suena solo (WCAG 1.4.2); lo prueba `ManagementVideoPreviewIntegrationTest`.
- **Estructura**: un `<h1>` con el título del video, el reproductor y el enlace "Volver a los videos". Los avisos (video que
  no se puede reproducir, no encontrado, biblioteca caída, sin permiso) usan el mismo componente de aviso que el resto de la
  gestión y llevan siempre el enlace de vuelta; no hay ningún reproductor en esas páginas.
- **Foco**: no hay controles propios, así que el foco visible es el global `:focus-visible` de los enlaces y el que dibuja
  el navegador en los controles del `<video>`.
- **Enlace "Ver" de la lista**: va antes de "Renombrar" y lleva el título del video en un texto `sr-only` ("Ver el video
  Abrazo"), como "Renombrar" y "Borrar", para que no haya varios enlaces "Ver" iguales. Solo aparece en las filas que se
  reproducen; las demás no tienen botón y su estado ya está escrito en texto en la fila.
- **Enlace del formulario de lección**: "Ver el video elegido (se abre en una pestaña nueva)", con `target="_blank"` y
  `rel="noopener"`; el aviso de la pestaña nueva está en el texto del propio enlace (no solo en un ícono) y debajo dice "Lo que
  escribiste en este formulario no se pierde.". El enlace no envía ni recarga el formulario (no se probó en un navegador cómo se mueve el foco al abrir la pestaña). Solo se ofrece si
  el video seleccionado se reproduce, y refleja el video seleccionado **al cargar la página** (la misma limitación del panel
  `#videoId-status`; sin JavaScript no cambia al elegir otra opción). Guardar el formulario funciona sin tocar el enlace y sin
  JavaScript.
- **Sin subtítulos (hueco conocido)**: la API de la biblioteca no expone subtítulos y no hay `<track>`; afecta a personas sordas
  o con dificultad auditiva (WCAG 1.2.2) y sigue atado a #568. No se declara conformidad con ese criterio.
- **CSP**: ni el BFF ni el NGINX del repositorio envían `Content-Security-Policy` hoy (el ejemplo de producción lo tiene
  comentado), así que no se configuró nada. Cuando se active (#844) debe permitir el host de la pull zone en `media-src`, igual
  que para el reproductor del alumno; con `default-src 'self'` la vista previa no reproduciría.

### Qué se verificó y qué no

- **Verificado**: pruebas de integración (MockMvc y WireMock) del HTML: `<video controls preload="metadata">` con la URL como
  `src` y `aria-label` con el título escapado; sin `autoplay` ni `<track>`; `Cache-Control: no-store`; la URL firmada aparece una
  sola vez en toda la página; el enlace "Ver" solo en filas reproducibles y con el texto `sr-only`; el enlace del formulario solo
  para un video seleccionado que se reproduce, con `target="_blank"` y `rel="noopener"`; los avisos por cada `code` de la API; y
  que el token de la URL no llega a los registros.
- **No verificado**: no se hizo ningún recorrido manual ni se reprodujo un video real (ni con una biblioteca de Bunny ni con
  una pull zone reales); no se miró en un navegador ni se corrió axe sobre la página nueva; tampoco se probó con lector de
  pantalla (VoiceOver, NVDA), con el teclado ni con zoom al 200 % y reflujo a 320 px, ni en otros navegadores; el job
  `accessibility` de CI no recorre `/gestion`. Los controles nativos de `<video>` dependen de cada navegador y no se
  comprobaron.

## Botón «Mostrar contraseña» (#935)

Fragmento `components :: passwordToggle(controls)` y `static/js/password-toggle.js`. En esta tarea se aplicó **solo a `/login`**;
no se agregó ningún color nuevo (el botón usa `brand-action` sobre blanco, el mismo par que los enlaces).

### Decisión sobre las demás pantallas

`/registro`, `/activar/{token}` (cuando la cuenta debe elegir su contraseña) y `/restablecer-contrasena` quedan **sin el
botón**. Tienen dos campos (`password` y `passwordConfirmation`): al aplicarlo, el botón debe alternar **los dos a la vez**
(`passwordToggle('password passwordConfirmation')`), porque mostrar uno y dejar el otro oculto haría que la persona compare a
ciegas. Esa pieza (plural en el texto, prueba de cada formulario en un navegador) queda para aplicarlo después.

### Contraste y tamaño

| Par | Resultado |
|---|---|
| `brand-action` sobre blanco (texto del botón) | Igual que los enlaces; lo exige `StylesheetContrastTest` (4,5:1), también en `:hover` (`brand-deep`) |
| Alto del botón | 44 px (`min-h-11`), por encima de los 24 px de 2.5.8 |
| Foco | Regla global `:focus-visible` (contorno de 2 px `brand-action` con separación) |

### Revisión de código

- **Nombre y estado**: el texto del botón es su nombre accesible y cambia entre «Mostrar contraseña» y «Ocultar contraseña».
  **No lleva `aria-pressed`**: un botón que cambia de nombre y de estado presionado a la vez se anuncia mal; el cambio de nombre
  es la alternativa equivalente que acepta el criterio. `aria-controls` apunta al `id` del campo.
- **Anuncio sin mover el foco**: el script nunca llama a `focus()`; el foco queda en el botón. Además escribe «Contraseña
  visible» / «Contraseña oculta» en una región `role="status"` (vacía al cargar, solo para lectores de pantalla). Es una región
  viva a propósito (4.1.3): el cambio ocurre dentro de la página, sin recarga.
- **Teclado**: es un `<button>` nativo, así que Enter y Espacio lo activan y entra en el orden de Tab justo después del campo.
- **Mejora progresiva**: `hidden` en el HTML del servidor; el script lo quita. Sin JavaScript no se ofrece una acción que no
  funciona.
- **Contraseña a la vista**: vuelve a ocultarse al enviar (`submit`), al salir de la página y al restaurarla del historial
  (`pagehide` / `pageshow`, *bfcache*). El servidor nunca la escribe en el HTML: el campo se renderiza con `value=""`, también
  tras un error de login. El script solo cambia el `type` del campo: no lee, guarda ni envía el valor.
- **Gestor de contraseñas**: el campo conserva `id`, `name` y `autocomplete="current-password"`, y vuelve a `type="password"`
  al enviar. Con la contraseña visible se agregan `autocapitalize="none"`, `autocorrect="off"` y `spellcheck="false"`.
- **CSP**: archivo estático del mismo origen, sin código en línea y con hash de contenido (`/js/password-toggle-<hash>.js`),
  igual que `error-summary.js`; cumple `script-src 'self'`. El BFF no envía `Content-Security-Policy` hoy.

### Qué se verificó y qué no

- **Verificado**: `PasswordToggleIntegrationTest` (HTML de `/login`, también con `?error` y `?logout`: un solo botón
  `type="button"`, `hidden`, `aria-controls="password"`, sin `aria-pressed`, textos de los dos estados, región de estado,
  campo con `type="password"`, `autocomplete="current-password"` y sin valor, script externo, diferido y con hash, sin script
  en línea; el script no usa red, almacenamiento ni `.value`; un login fallido no devuelve la contraseña) y
  `StylesheetContrastTest`. En un Chromium de Playwright, con una página mínima armada a mano (no la real del BFF y sin
  la hoja de estilos), se comprobó la lógica del script: el botón aparece al cargar, Enter y Espacio alternan el `type`, el
  nombre y la región de estado, el foco queda en el botón y el campo vuelve a `password` en `submit` y en `pageshow`.
- **Escrito, no ejecutado**: tres recorridos de Playwright en `journeys.spec.js` (alternar con teclado y foco en el botón con
  axe sobre el estado visible; el campo oculto de nuevo tras enviar con error, dentro de `login error state`; sin JavaScript el
  botón no existe). Su primer resultado válido es el de CI (`bff-accessibility`, perfil `demo`).
- **No verificado**: lector de pantalla (VoiceOver, NVDA; en particular que el cambio de nombre y la región de estado no se
  anuncien duplicados), gestores de contraseñas reales, teclados móviles, zoom al 200 % y reflujo a 320 px, otros
  navegadores, y el bfcache real (se simuló el evento `pageshow`, no la navegación con el historial).

## Procedimiento de prueba manual

Hacerlo antes de cada release que cambie plantillas o CSS.

### Teclado (sin mouse)

1. Abrir `/` y presionar Tab: el primer foco es "Saltar al contenido" y es
   visible. Enter debe mover el foco al contenido principal.
2. Seguir con Tab por toda la página: el orden debe seguir el orden visual y
   cada control debe mostrar un indicador de foco claro (outline verde sobre
   fondos claros; claro sobre la cabecera, el pie, el hero y el panel de marca).
3. En `/login` y `/registro`: completar y enviar con teclado; los errores de
   validación deben mostrarse junto al campo y el foco no debe quedar atrapado.
   En `/registro` enviado con datos inválidos, el foco debe quedar en el resumen
   de errores y su contorno debe verse; Tab recorre sus enlaces y Enter en cada
   uno mueve el foco al campo correspondiente, con su etiqueta a la vista.
   En `/login`, Tab desde la contraseña llega a «Mostrar contraseña»; Enter o Espacio muestran el texto, el botón pasa a
   «Ocultar contraseña» y el foco no se mueve; al enviar (también con error) el campo vuelve a mostrarse oculto.
4. En una lección: llegar al reproductor con Tab y operarlo con teclado
   (espacio, flechas).
5. Shift+Tab debe recorrer en sentido inverso sin saltos.

### Lector de pantalla (VoiceOver en macOS o NVDA en Windows)

1. Navegar por landmarks (rotor / lista de regiones): banner, navegación
   nombrada, principal, contenido de pie.
2. Navegar por encabezados: un único nivel 1 y niveles en orden.
3. En formularios: cada campo se anuncia con su etiqueta, "no válido" y el
   mensaje de error / ayuda asociados.
4. Enviar un formulario con error: el mensaje de `role="alert"` se anuncia
   una sola vez.
   Enviar `/registro` con datos inválidos (hallazgo 23): el foco cae en el
   resumen y se anuncia una sola vez (título "Hay N errores en el formulario" y
   su lista de enlaces, sin repetirlo como alerta); cada enlace mueve el foco a
   su campo, que se anuncia con su etiqueta, "no válido" y el mensaje de error.
   Repetir con el JavaScript desactivado: el resumen sigue arriba de la página y
   los enlaces saltan al campo.
   En `/login`, activar «Mostrar contraseña» (#935): se anuncia el cambio de estado (una sola vez) sin salir del botón;
   con el JavaScript desactivado el botón no existe y el campo funciona igual.
5. En una lección: el video se anuncia como "Video de la lección: ...".

### Zoom y ajustes

1. Zoom del navegador al 200 % y ancho 320 px: sin pérdida de contenido ni
   scroll horizontal (1.4.4, 1.4.10).
2. Activar "Reducir movimiento" del sistema: no debe haber animaciones (en la
   página de error se ve el logo quieto en lugar del video). Sin esa opción, el
   video de la página de error se reproduce una vez y se detiene.
3. Probar con contraste alto del sistema operativo.

### Automática (local)

Ver "Comprobaciones automáticas en CI" más abajo: la misma suite se ejecuta
localmente contra el stack de desarrollo.

## Comprobaciones automáticas en CI

Suite: `bff/e2e-a11y/` (Playwright + `@axe-core/playwright`, Chromium, tags
`wcag2a`, `wcag2aa`, `wcag21a`, `wcag21aa`). Es un paquete npm **independiente**
del pipeline de Tailwind (`bff/package.json`), con versiones exactas y
`engines.node` 20.11.1.

| Qué | Detalle |
|---|---|
| Recorridos | Públicos (`/`, `/classes`, detalle de clase, detalle de curso, `/plans`, 404), legales (las siete páginas: términos, privacidad, cookies, devolución, propiedad intelectual, accesibilidad y contacto), autenticación (`/login` y su error (con la contraseña vuelta a ocultar tras enviar), el botón «Mostrar contraseña» del login con teclado y sin JavaScript (#935), `/registro`, errores de validación del registro con nombre, apellido, teléfono y fecha de nacimiento inválida, resumen de errores del registro con foco y enlaces a cada campo (slice 4), propósito de los campos del registro, `/recuperar-contrasena`, `/reenviar-activacion`) y alumno demo (`/dashboard`, `/mis-clases` (#366), una lección). Los recorridos legales y los del registro con los campos nuevos se agregaron en el slice 3, y el del resumen de errores en el slice 4; no se ejecutaron localmente al escribirlos (sin stack ni `.env` disponibles), así que su primer resultado válido es el de CI. El de `/mis-clases` tampoco se ejecutó localmente al agregarlo. |
| No cubierto | El área de gestión (`/gestion/**`, hoy `/gestion/usuarios`, su alta `/gestion/usuarios/nuevo` y el cambio de rol de cada fila, #378, la recepción `/gestion/recepcion` con su roster y el check-in manual, #373, los cursos presenciales `/gestion/cursos-presenciales` con su alta y su edición y sus sesiones, #368, y los pagos `/gestion/pagos` las compras con excepción `/gestion/compras-con-excepcion`, #370, y el listado de cursos virtuales `/gestion/cursos-virtuales`, #367) todavía no tiene recorrido: haría falta iniciar sesión con el administrador demo (docs/26) y no se pudo ejecutar el stack ni Playwright al escribir las pantallas, así que no se agregó a ciegas. La tabla, el formulario de filtros, la paginación, el formulario de alta (etiquetas, `select` de rol, resumen de errores enfocado, `aria-invalid`/`aria-describedby`, confirmación en `role="status"`) y el formulario de cambio de rol de cada fila (`<label class="sr-only">` "Rol de <email>", botón "Cambiar" con texto oculto, éxito en `role="status"` y errores en `role="alert"` sobre la tabla) y, en la recepción, las tablas con `<caption>` y `<th scope>`, el estado de asistencia como texto, la búsqueda (`role="search"`, `<label>`) y el botón "Registrar asistencia" con el alumno en su nombre accesible (texto oculto) y, en los cursos, la tabla con `<caption>` y `<th scope>`, el estado Activo/Inactivo como texto y los formularios con `select`, `textarea` y campos numéricos o de hora (etiqueta, ayuda y error enlazados con `aria-describedby`/`aria-invalid`, resumen de errores enfocado) y, en las sesiones de un curso, la tabla con `<caption>` y `<th scope>`, el estado Programada/Cancelada como texto, los enlaces de acción con el nombre de la sesión en texto oculto, los formularios de alta (una sesión y lote) con el mismo patrón de etiquetas y errores, los avisos en `role="status"` y `role="alert"`, las páginas de confirmación de reprogramar y cancelar (sin modal ni script) y la lista de alumnos de una sesión (tabla con `<caption>` y `<th scope>`, asistencia Presente/Pendiente como texto, búsqueda con `role="search"` y `<label>`) y en los pagos, la tabla con `<caption>` y `<th scope>`, el estado como texto, los formularios de rechazo y corrección con etiqueta, ayuda de 500 caracteres y errores enlazados (`aria-describedby`, `aria-invalid`, resumen de errores enfocado) y el enlace del comprobante que avisa que abre una pestaña nueva y, en las compras con excepción, la tabla con `<caption>` y `<th scope>`, el estado como texto y, en cada fila, un `<details>` con el formulario de resolución (etiquetas con ids únicos por fila, ayuda de 500 caracteres y errores enlazados, resumen de errores enfocado y `details` abierto en la fila con errores) y, en los cursos virtuales, la tabla con `<caption>`, `<th scope>` y región con `tabindex`, y el estado como texto, solo se verificaron con pruebas de integración (estructura HTML), sin axe ni revisión manual con teclado y lector de pantalla. |
| Datos | Perfil `demo` (datos públicos de siembra, docs/26). Alumno `alumno@menta.dance`; no se usan otras credenciales ni secretos. |
| Falla el job | Violaciones de impacto `critical` o `serious`. |
| Solo informa | Violaciones `moderate`/`minor` y resultados `incomplete` no previstos: anotación `::warning` y resumen del job. |
| Lista permitida | `ALLOWED_INCOMPLETE` en `bff/e2e-a11y/tests/axe.js` (único lugar). Hoy: `video-caption`, hueco conocido de subtítulos, issue #568. |
| Workflow | `.github/workflows/bff-accessibility.yml`: en PR a `develop` cuando cambian `bff/**`, `scripts/dev.sh`, este documento o el propio workflow; también `workflow_dispatch`. |
| Si falla | Se sube el artefacto `bff-accessibility-report` (reporte HTML de Playwright, trazas y `.dev-logs/`). |

**Un resultado verde no es una declaración de conformidad.** Axe cubre solo una
parte de WCAG; el procedimiento manual de arriba sigue siendo necesario.

### Ejecución local

```bash
# 1. Levantar el stack con datos demo (requiere .env, ver docs/26)
SPRING_PROFILES_ACTIVE=demo ./scripts/dev.sh start

# 2. Instalar y correr la suite (Node 20.11.1)
cd bff/e2e-a11y
npm ci
npx playwright install chromium     # la primera vez
BASE_URL=http://localhost:8080 npx playwright test   # BASE_URL es opcional

# 3. Detener el stack
cd ../.. && ./scripts/dev.sh stop
```

Sin el perfil `demo` fallan los recorridos que dependen de datos sembrados.
`BASE_URL` por defecto es `http://localhost:8080`.

### Mantenimiento

- Un recorrido nuevo se agrega en `bff/e2e-a11y/tests/journeys.spec.js` con el
  helper `expectNoBlockingViolations`.
- No agregar reglas a `ALLOWED_INCOMPLETE` sin un issue de seguimiento enlazado
  en el comentario.
- Las dependencias de `bff/e2e-a11y/` se actualizan a mano (versión exacta y
  lockfile); Dependabot no vigila ese paquete hoy.
