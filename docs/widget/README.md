# Widget inteligente de GemNotes · diseño

Diseño cerrado el 15 de diciembre de 2026 para el widget de pantalla de inicio de la rama `feature/widget`.
Este documento es el encargo para la sesión que lo programe: qué se ve, en qué momento, con qué colores y con qué movimiento.

## En esta carpeta

| Archivo | Qué es |
|---|---|
| `preview-refinado.html` | Vista previa del estilo **Refinado**. Ábrela en el navegador: tiene los 5 estados, los 2×2, la transición en marcha y un selector de color del sistema y claro/oscuro. |
| `preview-expressive.html` | Lo mismo para el estilo **Material 3 Expressive**. |
| `formas/*.svg` | Las formas Expressive (galleta de 9 lóbulos, trébol de 4, sol de 12) en un lienzo de 60×60. Se pasan a vector drawable tal cual. |
| `lienzo/` | El código de las maquetas del lienzo de diseño (formato `.dc.html`). Solo sirve como referencia: los valores exactos de cada estado están ahí. |

El lienzo original con todas las propuestas está en https://claude.ai/artifact/GmnpfcRANraGqaQ56jbY8B (privado, solo lo ve David).

## Qué es el widget

Sustituye al Now Brief de Google. En cada momento enseña **una sola cosa importante** y algo de contexto, y deja fuera el ruido. Sale solo en la pantalla de inicio, nunca en la de bloqueo. Hay dos widgets:

- **Widget inteligente, 4×3** (380×300 dp de referencia, redimensionable): el brief en tiempo real.
- **Progreso, 2×2** (182×182 dp): anillo con las tareas de hoy (`2/5`) y la hora de la siguiente. También hay un 2×2 de **código**, opcional.

## Dos estilos, a elegir en Ajustes

David quiere los dos. Propuesta: un ajuste nuevo en `Settings` (`data/Models.kt`), por ejemplo `widgetStyle: String = "refinado"` con los valores `"refinado"` y `"expressive"`, y una fila en `SettingsScreen` («Estilo del widget»). `WidgetModel` no cambia: solo cambia cómo se dibuja (ya está separado así a propósito).

| | Refinado | Material 3 Expressive |
|---|---|---|
| Fondo del widget | Cristal: `surfaceContainer` al 78 % (oscuro) u 82 % (claro), borde de 1 dp con `onSurface` al 9 % | Sólido: `surfaceContainer` |
| Lo importante | Texto grande sobre el fondo, sin caja | Dentro de un bloque tonal: `primaryContainer` (tarea, código), `tertiaryContainer` (mención) |
| Botón principal | Píldora de alto contraste: `inverseSurface` con texto `inverseOnSurface` (blanca en oscuro, negra en claro) | Píldora `primary` / `onPrimary` y, al lado, un botón más cuadrado en `secondaryContainer` (grupo de botones) |
| Botón secundario | Solo contorno, `onSurface` al 30 % | Tonal, `secondaryContainer` |
| Separadores | Línea de 1 dp (`onSurface` al 9 %) encima de los botones | Ninguno; listas segmentadas (esquinas de 20 dp solo en los extremos, 6 dp en medio, 2 dp de hueco) |
| Icono del estado | Punto de 8 dp en `primary` | Icono dentro de una forma Expressive (`formas/`) en un contenedor tonal |
| Movimiento continuo | Mancha de `primary` muy desenfocada que se desplaza | La forma del icono gira muy despacio |
| Transición entre estados | Desvanecer con desenfoque y recomponer en cascada | Encoger y entrar en cascada con rebote |

Lo que comparten los dos:

- **Colores**: siempre los del sistema (Material You) de `GlanceTheme.colors` o los `@android:color/system_*`. Nunca colores fijos. Las cuatro paletas de las vistas previas son solo aproximaciones para probar.
- **Fuente**: la del sistema (Google Sans en un Pixel). Nada de fuentes propias ni con serifa. Títulos en negrita (unos 650–700) con el interletrado algo cerrado.
- **Acento**: un único color, `primary`. Se usa en las horas, la barra, el anillo, el botón de hecho y la etiqueta del estado.
- **Esquinas del widget**: `android.R.dimen.system_app_widget_background_radius` (unos 28 dp).

## Los 5 estados del widget 4×3

El estado lo decide la prioridad (de más a menos importante). La IA marca la importancia y el widget lo traduce en cuánto destaca: en el Refinado, la velocidad y la intensidad de la mancha; en Expressive, el contenedor tonal.

| Prioridad | Estado | Cuándo | Qué enseña | Acciones |
|---|---|---|---|---|
| 1 | **Código urgente** | Llega un código de verificación (Gmail, SMS) | Etiqueta «Urgente · Gmail · hace 10 s», «Código para iniciar sesión», el código enorme (54–56 sp, cifras tabulares) y una barra de caducidad con «Caduca en 4:32» | Copiar código · Ya está |
| 2 | **Mención** | Mención con @ en WhatsApp o un mensaje que la IA considera vital | Grupo, la burbuja con el mensaje y «Plan detectado: jueves 19:30» si lo hay | Guardar plan · Abrir chat |
| 3 | **Al despertar** | Primer desbloqueo tras 6 h sin usar el móvil (o la alarma) | «Mientras dormías» y 3 cosas importantes con la app de origen; abajo «Primero: 09:00 Gimnasio» | Hecho (en la primera tarea) |
| 4 | **Lo siguiente** | Hay tareas pendientes hoy (estado normal) | Título de la tarea, «17:30 · Correos de la plaza · en 25 min», una línea de contexto de Gemini («Cierra a las 20:00. Lleva el DNI») y las dos siguientes | Hecho |
| 5 | **Día cerrado** | No queda nada hoy | «Día completo / Todo listo por hoy», lo de mañana (marcando lo que se movió) y «2 planes por revisar» | Revisar |

Notas:

- El código caduca solo. Cuando se pulsa «Ya está» o pasa el tiempo, no se guarda en ningún sitio y el widget vuelve al estado anterior.
- La línea de contexto de Gemini y el resumen «Mientras dormías» dependen de Gemini Nano, que solo funciona con la app visible (`BACKGROUND_USE_BLOCKED`). En segundo plano hay que usar la versión de reglas (`ai/HeuristicParser.kt`) o guardar lo generado la última vez que se abrió la app. Si no hay nada, esa línea no aparece.
- Los textos de las maquetas son de ejemplo.

### Medidas del 4×3 (dp)

- Margen interior: 18 en el Refinado y 16 en Expressive.
- Cabecera (etiqueta + texto a la derecha): 13–14 sp. En Expressive el icono va dentro de una forma de 36 dp.
- Título: 22–26 sp, en negrita.
- Texto normal: 14 sp. Textos secundarios: 12–13 sp en `onSurfaceVariant`.
- Botones: 42 dp de alto en el Refinado y 48–52 dp en Expressive. El de hecho es redondo de 40–56 dp; en Expressive tiene la forma de galleta.
- Bloques tonales (Expressive): esquinas de 24–28 dp. La burbuja de la mención es de 8/24/24/24.

### 2×2 de progreso

- Anillo ondulado (onda de 14 lóbulos, radio 40 en un lienzo de 100, grosor 5–7) en `primary`, sobre una pista de `primary` u `onSurface` al 12–25 %.
- Dentro va «2/5» en negrita. En Expressive va dentro de una galleta `primaryContainer` de 74 dp que gira.
- Debajo: «Siguiente · 17:30» en `onSurfaceVariant`.
- Animación: el anillo se dibuja desde 0 hasta el progreso en 1,6 s al actualizarse.

## Movimiento

| | Refinado | Expressive |
|---|---|---|
| Continuo | Mancha de `primary` (55 % de opacidad en oscuro, 50 % en claro), del 80 % del ancho, desenfocada 46–56 dp, que se desplaza en un ciclo de 16 s (7 s si hay algo urgente). El punto de «Urgente» late cada 2 s. | La forma del icono gira una vuelta cada 24 s. |
| Salida | 0,5 s: opacidad 0, desenfoque 12, escala 0,96 | 0,35 s, acelerando: opacidad 0, escala 0,9 |
| Entrada | Cascada de arriba abajo con 70 ms entre partes. Cada parte sube 12 dp y pasa de desenfocada a nítida en 0,7 s (`cubic-bezier(.2,.8,.2,1)`). | Cascada con 60 ms entre partes. Cada parte sube 16 dp desde escala 0,94 con rebote en 0,65 s (`cubic-bezier(.34,1.45,.64,1)`). |
| Código | La barra se acorta y «Caduca en» cuenta hacia atrás cada segundo. | Igual, con la barra ondulada. |

Respetar la opción de reducir animaciones del sistema: sin movimiento continuo y cambio directo de contenido.

## Cómo hacerlo en Android (para la sesión de código)

- **Glance** dibuja bien los dos estilos estáticos, pero **no anima**. Con Glance, el único cambio visible entre estados es el fundido que hace el launcher al actualizar.
- **RemoteCompose** (`androidx.compose.remote`, ya probado en esta rama con el Android 17 del Pixel) sí puede hacer:
  - el desplazamiento de la mancha y el giro de las formas, con expresiones de tiempo;
  - la salida y la entrada en cascada;
  - la cuenta atrás.
  Hay que respetar sus límites: 20.000 operaciones por fotograma, 32 términos por expresión y unos 10 fps de media. Propuesta: RemoteCompose para el 4×3 y Glance para el 2×2, que solo necesita dibujar el anillo.
- **Transparencia con colores del sistema** (Refinado): Glance no aplica transparencia a un color dinámico. Hay que definirlo como recurso de color con alfa, por ejemplo `res/color/widget_glass.xml` con `<item android:color="@android:color/system_neutral1_900" android:alpha="0.78"/>` (y el equivalente `system_neutral1_50` en `values-night`/claro), y usarlo como `ColorProvider(R.color.widget_glass)`.
- **Blur**: un widget no puede difuminar el fondo de pantalla que tiene detrás. El efecto cristal se consigue solo con la transparencia del punto anterior, y en un fondo real queda casi igual que en la vista previa.
- **Formas Expressive**: los SVG de `formas/` se pasan a vector drawable. Se tiñen con `ColorFilter.tint(...)` en Glance, o se dibujan como trazado en RemoteCompose si tienen que girar.
- **Anillo ondulado**: Glance no lo tiene. Hay que hacerlo con un bitmap generado al actualizar o con un trazado en RemoteCompose. La fórmula está en las maquetas: radio `40 + 2,2·sin(14·t)`.
- **Privacidad del código**: no guardarlo en el Store, que caduque solo y no enseñarlo con la pantalla bloqueada (el widget ya es solo de pantalla de inicio).

## Pendiente de decidir

- Si el 2×2 de código se ofrece como widget aparte o solo aparece dentro del 4×3.
- El texto exacto cuando no hay nada que contar (día libre sin tareas).
- Qué estilo sale por defecto. Propuesta: Refinado.
