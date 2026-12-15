# GemNotes

Agenda personal para Pixel que usa **Gemini Nano en el propio móvil** (AICore, vía ML Kit GenAI Prompt API) para convertir lo que escribes, tus mensajes y tus capturas en recordatorios. Nada sale del teléfono.

▶️ **Vídeo de presentación:** [GemNotes_promo.mp4](GemNotes_promo.mp4)

> [!IMPORTANT]
> **GemNotes solo funciona en móviles con Gemini Nano.** La IA corre dentro del teléfono a través de AICore (ML Kit GenAI Prompt API), y Google solo la ofrece en algunos modelos. Además, la app necesita **Android 16 o superior**.
>
> Sin Gemini Nano la app no puede entender tus mensajes ni lo que escribes como en el vídeo: solo quedarían unas reglas básicas de fechas y horas.
>
> La app se ha desarrollado y probado en un **Google Pixel 10 Pro**.

### 📱 Móviles compatibles

Lista oficial de Google de dispositivos con la Prompt API de Gemini Nano ([fuente](https://developers.google.com/ml-kit/genai), consultada en diciembre de 2026). Google la va ampliando, así que conviene revisarla si tu móvil no aparece.

| Marca | Modelos |
|---|---|
| **Google** | Pixel 9, 9 Pro, 9 Pro XL, 9 Pro Fold · Pixel 10, 10 Pro, 10 Pro XL, 10 Pro Fold · Pixel 11, 11 Pro, 11 Pro XL, 11 Pro Fold |
| **Samsung** | Galaxy S25, S25+, S25 Edge, S25 Ultra · Galaxy S26, S26+, S26 FE, S26 Ultra · Galaxy Z Flip7, Z Flip8 · Galaxy Z Fold7, Z Fold8, Z Fold8 Ultra · Galaxy Z TriFold · Galaxy Tab S12+, Tab S12 Ultra |
| **Xiaomi** | Xiaomi 15, 15T, 15T Pro, 15 Ultra · Xiaomi 17, 17T, 17T Pro, 17 Ultra · Leitzphone powered by Xiaomi · Xiaomi Pad Mini |
| **POCO / Redmi** | POCO F7 Ultra, F8 Pro, F8 Ultra, F9 Pro · POCO X7 Pro, X8 Pro, X8 Pro Max · Redmi Turbo 5 |
| **OnePlus** | OnePlus 13, 13s, 15, 15R · OnePlus Pad 3 |
| **OPPO** | Find N5, N6 · Find X8, X8 Pro · Find X9, X9 Pro, X9s, X9 Ultra · Find X10, X10 Pro Max · Reno 14 Pro 5G · Reno 15 Pro 5G, 15 Pro Mini 5G, 15 Pro Max 5G · Reno 16 Pro 5G |
| **vivo / iQOO** | vivo X200, X200 Pro, X200T, X200 FE · vivo X300, X300 FE, X300 Pro, X300 Ultra · vivo X500 Pro, X500 Pro Max · vivo X Fold3 Pro, X Fold5, X Fold6 · vivo T4 Ultra · iQOO 13, iQOO 15 |
| **Honor** | Honor 600 Pro · Magic 7, Magic 7 Pro, Porsche Design Magic 7 RSR · Magic 8 Pro · Magic V5, Magic V6 · MagicPad 4 |
| **Motorola** | Edge 70 Pro, Edge 70 Pro+ · Razr 60 Ultra, Razr Ultra 2025, Razr Fold · Signature |
| **realme** | realme GT 7, GT 7T, GT 7 Pro · realme GT 8 Pro |
| **Lenovo** (tablets) | Idea Tab Pro Gen 2 · Legion Tab Gen 5 (8.8") · Yoga Tab Plus Gen 2 |
| **Sony** | Xperia 1 VIII |
| **Sharp** | AQUOS R11 |

**Para que funcione, además:**
- Tu móvil tiene que tener **Android 16 o superior**.
- El modelo de Gemini Nano tiene que estar descargado. La app lo comprueba y te deja descargarlo desde *Ajustes → Gemini Nano*.
- Según Google, el modelo disponible puede variar con la RAM, la versión de Android y las actualizaciones de AICore de cada móvil. Los móviles con **Gemini Nano 4** (Pixel 10 y 11, Galaxy S25 y S26, OnePlus 13 y 15…) tienen la versión más reciente del modelo; los Pixel 9 llevan Gemini Nano 3 y algunos Xiaomi, POCO y vivo, Gemini Nano 2.
- Android solo deja usar Gemini Nano con la app en primer plano. Por eso, en segundo plano GemNotes usa reglas locales y Gemini repasa la propuesta al tocar la píldora.

## Qué hace

| Función | Cómo |
|---|---|
| **Escribir y que lo entienda** | "Mañana llamar al dentista a las 17:30 y comprar pan a las 7" → Nano separa las tareas, pone día, hora y aviso. Tú revisas y guardas. |
| **Planes en tus mensajes** | Un `NotificationListenerService` lee en local las notificaciones de WhatsApp, Telegram, Mensajes, Gmail… Si ve un plan, te propone un recordatorio con *Crear / Ignorar*. |
| **Tarjeta flotante** | Al tocar la propuesta se abre una tarjeta sobre lo que estés haciendo; ahí Nano revisa el mensaje y corrige la propuesta. |
| **Capturas inteligentes** | Cada captura de pantalla nueva pasa por OCR local (ML Kit) y Nano (multimodal): título, resumen, categoría, búsqueda por contenido y recordatorio si hay fecha. |
| **Avisos que suenan** | Alarmas exactas (`USE_EXACT_ALARM`) por el canal de alarma, con *Hecho* y *Posponer*. Se reprograman al reiniciar. |
| **Live Update** | Al completar algo o al saltar un aviso aparece un rato una barra de progreso del día (`Notification.ProgressStyle` promocionada): chip en la barra de estado y tarjeta en la pantalla de bloqueo. |
| **Compartir** | "Compartir → Analizar con AppNotis" desde cualquier chat (texto) o imagen. |

## Limitación importante de Android

AICore **solo permite usar Gemini Nano con la app visible** (error `BACKGROUND_USE_BLOCKED`, ni siquiera con un *foreground service*). Por eso:

1. En segundo plano, unas reglas locales en español (`HeuristicParser`) detectan fechas, horas y planes al instante y lanzan la propuesta.
2. Cuando tocas la propuesta (tarjeta flotante) o abres la app, Nano la revisa y la corrige.
3. Nano también se equivoca contando días de la semana; se le da un calendario explícito y las reglas locales validan la fecha.

## Píldora en pantalla (accesibilidad)

Con el servicio **AppNotis · planes en pantalla** activo (Ajustes > Accesibilidad), cuando llega un plan aparece una píldora flotante encima de lo que estés usando, también dentro de la conversación de WhatsApp (ahí no llega notificación):

- El servicio solo recibe eventos de las apps de mensajería elegidas y solo analiza los mensajes **nuevos** que entran por abajo; al abrir un chat o desplazarte por el historial no analiza nada.
- La píldora (`overlay/PlanPill.kt`) es una ventana `TYPE_ACCESSIBILITY_OVERLAY`: no necesita el permiso "mostrar sobre otras apps" y solo ocupa su tamaño. Tócala para desplegarla, usa el botón de alarma para crearla directamente o deslízala hacia abajo para dejarla para luego (queda en *Planes* con una notificación silenciosa). Se retira sola a los 9 s.
- Al desplegarla se abre un instante `NanoBridgeActivity`, una actividad invisible y que no recibe toques, para que Gemini Nano pueda revisar la propuesta (unos 1 s) y se cierra sola.
- Si el servicio está apagado o el móvil está bloqueado, se usa la notificación de siempre.
- La notificación y la pantalla comparten la clave de "ya visto" (solo el texto), así que el mismo mensaje no se propone dos veces.

## Widget inteligente (en desarrollo)

Un widget de pantalla de inicio que sustituye al Now Brief de Google: en cada momento enseña **lo único que necesitas saber** y deja fuera el ruido. Solo aparece en la pantalla de inicio, nunca en la de bloqueo, y usa siempre los colores del sistema (Material You).

**Dos widgets:**

- **Widget inteligente (4×3, redimensionable).** Cambia de contenido según lo que más importe ahora mismo, de más a menos urgente:

  | Estado | Cuándo | Qué enseña |
  |---|---|---|
  | **Código urgente** | Llega un código de verificación | El código en grande, cuánto falta para que caduque y un botón para copiarlo |
  | **Mención** | Te mencionan con @ en WhatsApp o llega algo que la IA considera vital | El mensaje, el plan que detecta y botones para guardarlo o abrir el chat |
  | **Al despertar** | Primer desbloqueo de la mañana | «Mientras dormías»: lo importante que llegó por la noche y tu primera tarea |
  | **Lo siguiente** | Hay tareas pendientes hoy | La tarea que toca, cuándo y dónde, una pista útil sacada de tus avisos y lo que viene después |
  | **Día cerrado** | No queda nada hoy | Lo de mañana y los planes que quedan por revisar |

  Al cambiar de contenido, lo anterior se desvanece y lo nuevo se recompone por partes.

- **Progreso (2×2).** Un anillo con las tareas hechas hoy (por ejemplo `2/5`) y la hora de la siguiente.

**Dos estilos a elegir.** El estilo del widget se podrá cambiar en Ajustes de la app:

- **Refinado:** cristal translúcido, un único color de acento, botón principal en píldora de alto contraste y un desenfoque de color que se mueve despacio.
- **Material 3 Expressive:** como un widget de Google en un Pixel: superficies sólidas, bloques de color tonal, formas Expressive (galleta, trébol) que giran despacio y animaciones con rebote.

El diseño completo, con vistas previas que se abren en el navegador, está en [`docs/widget/`](docs/widget/). El encargo para programarlo es [`docs/widget/README.md`](docs/widget/README.md).

## Compilar e instalar

Requisitos: Android Studio (JDK incluido), Android SDK con plataforma 37.2 (Gradle la descarga sola) y un Pixel con Gemini Nano.

```powershell
.\gradlew.bat installDebug
```

O abre la carpeta en Android Studio y pulsa ▶ con el Pixel conectado.

En el primer arranque, la pestaña **Ajustes** muestra qué permisos faltan (leer notificaciones, notificaciones, Live Updates, alarmas exactas y fotos) y el estado de Gemini Nano.

En builds de depuración también se analizan las notificaciones de `adb shell cmd notification post`, útil para probar:

```powershell
adb shell "cmd notification post -S messaging --conversation 'Lucía' --message 'Lucía:¿Quedamos mañana a las 5 en la biblioteca?' t1 msg"
```

## Estructura

```
app/src/main/java/com/appnotis/agenda/
  ai/        NanoEngine (Gemini Nano), TaskExtractor (prompts + JSON), HeuristicParser (reglas), Analyzer
  data/      Modelos, Store (JSON local), TaskOps (acciones reales)
  listen/    NotisListenerService, ScreenshotWatcher
  notify/    Canales, alarmas exactas, receivers, LiveProgress
  ui/        Tema Gemini (aurora, bordes con brillo, cristal), pantallas
  MainActivity, QuickConfirmActivity
docs/widget/  Diseño del widget: especificación, vistas previas de los dos estilos y formas
```

Los datos viven en `files/agenda.json`, dentro del almacenamiento privado de la app.
