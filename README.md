# GemNotes

Agenda personal para Pixel que usa **Gemini Nano en el propio móvil** (AICore, vía ML Kit GenAI Prompt API) para convertir lo que escribes, tus mensajes y tus capturas en recordatorios. Nada sale del teléfono.

▶️ **Vídeo de presentación:** [GemNotes_promo.mp4](GemNotes_promo.mp4)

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
```

Los datos viven en `files/agenda.json`, dentro del almacenamiento privado de la app.
