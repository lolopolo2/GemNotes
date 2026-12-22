# Ango

**A**genda + **G**emini + n**o**tes: la agenda para Pixel que entiende lo que le escribes o le dictas con **Gemini Nano en el propio móvil** (AICore, vía ML Kit GenAI Prompt API). Antes se llamaba GemNotes.

> [!IMPORTANT]
> **Ango está pensada para móviles con Gemini Nano.** La IA corre dentro del teléfono a través de AICore (ML Kit GenAI Prompt API), y Google solo la ofrece en algunos modelos. Además, la app necesita **Android 16 o superior**.
>
> Sin Gemini Nano sigue funcionando, pero solo con reglas de fechas, horas y repeticiones: separa y titula peor las tareas.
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
- Android solo deja usar Gemini Nano con la app en primer plano, que es justo cuando Ango lo usa: en Planes.

## Qué hace

| | |
|---|---|
| **Hoy** | Una agenda: la semana (o el mes) arriba y el día por horas debajo, con tus tareas y los eventos de Google Calendar. Lo atrasado se pasa a otro momento con dos toques. |
| **Planes** | Escribes o dictas «mandarle un audio a Marta y mañana a las 5 el dentista» y se guarda al momento, con *Deshacer* y retoques de un toque. Sin hora, queda para hoy; también puede ir sin fecha, repetirse o ser una alarma. |
| **An, la mascota** | Una estrella que se expresa solo con los ojos y su forma: mira lo que escribes, piensa, celebra, juega con la pantalla de día y duerme de noche. |
| **Google Calendar** | Ve tus eventos y, si quieres, apunta también ahí tus tareas. Si cambias o borras la tarea, el evento cambia con ella. |
| **Avisos** | Recordatorios o alarmas a pantalla completa. Insisten si los quitas sin hacerlos, y te recuerdan lo pendiente si llevas horas sin mirar la app. |
| **Widget «De un vistazo»** | Lo siguiente, lo pendiente, el tiempo y la lluvia, códigos de verificación (con botón de copiar), banco, llamadas perdidas, paquetes, cumpleaños y festivos. Lo más próximo sale en grande y el resto se pasa deslizando arriba y abajo, con un botón para apuntar; al estirarlo se convierte en lista. Tres diseños a elegir (Píldora, An te lo cuenta y Hoja de calendario), con los colores del fondo de pantalla. |

## Privacidad

- Las tareas se guardan solo en el móvil y la IA corre dentro de él. El dictado usa el reconocedor de voz del propio móvil.
- **Internet solo se usa para el tiempo**, está apagado de serie y manda a [Open-Meteo](https://open-meteo.com) las coordenadas de tu zona redondeadas a unos 10 km (o el nombre de la ciudad, al buscarla).
- De las notificaciones solo se miran las del correo (códigos), bancos, teléfono, tiendas y empresas de reparto, y solo para el widget. Nada de eso se guarda en disco. Las de WhatsApp y otras apps de mensajes no se leen.

| Permiso | Para qué |
|---|---|
| Notificaciones, alarmas exactas y pantalla completa | Que los avisos lleguen a su hora |
| Acceso a notificaciones | Códigos, banco, llamadas y paquetes en el widget (opcional) |
| Calendario | Ver tus eventos y apuntar los que elijas (opcional) |
| Micrófono | Dictar en Planes; solo escucha mientras el botón está encendido (opcional) |
| Internet y ubicación aproximada | El tiempo en el widget (opcional; la ubicación se puede cambiar por el nombre de tu ciudad) |

## Cómo está hecha

Kotlin y Jetpack Compose (Material 3 Expressive), minSdk 36. Todo en `app/src/main/java/com/appnotis/agenda`:

- `ai/` — `TaskExtractor` junta a Gemini Nano (separa y titula) con `HeuristicParser` (las fechas las deciden las reglas), y `VoiceInput` dicta sin conexión.
- `data/` — tareas y ajustes en un JSON privado; `TaskOps` es la única puerta para cambiarlas.
- `calendar/` — leer y escribir en el calendario del móvil.
- `notify/` — recordatorios, alarmas y el aviso de cosas sin hacer.
- `widget/` y `weather/` — el widget, con vistas del sistema (`RemoteViews`), y el tiempo.
- `ui/` — las tres pantallas y An (`ui/components/Mascot.kt`).

```
./gradlew installDebug        # instalar en el móvil conectado
./gradlew testDebugUnitTest   # pruebas de fechas, frases reales y avisos del widget
```
