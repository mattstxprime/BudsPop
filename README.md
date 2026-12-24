<div align="center">

# BudsPop

**Pop-up nativo estilo ColorOS / Apple Intelligence para auriculares Bluetooth en Android 17**

*Native ColorOS / Apple Intelligence-style Bluetooth earbuds popup for Android*

<p>
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Android%2017-API%2037-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 17" />
  <img src="https://img.shields.io/badge/AGSL-120%20FPS%20Shaders-FF4081?style=for-the-badge" alt="AGSL Shaders" />
  <img src="https://img.shields.io/badge/i18n-ES%20%7C%20EN%20%7C%20PT-0EA5E9?style=for-the-badge" alt="Multi-language" />
  <img src="https://img.shields.io/badge/License-MIT-F59E0B?style=for-the-badge" alt="MIT License" />
</p>

<br />

<img src="docs/assets/demo.gif" width="280" alt="BudsPop Demo" />

</div>

---

## ✨ Características (ES)

- ⚡ **Persistencia fiable en Android 17:** `ForegroundService` mínimo de tipo `connectedDevice` (`IMPORTANCE_MIN`) + `NotificationListenerService` + `BootReceiver` para disparar el pop-up siempre tras horas en segundo plano.
- 🌈 **Shaders AGSL (`RuntimeShader`) a 120 FPS:** Iluminación perimetral orgánica que cubre los 4 bordes físicos de la pantalla con despliegue progresivo desde el borde inferior central y onda de distorsión circular (*Screen Ripple*) adaptada a cualquier relación de aspecto.
- 🎨 **Colores e Iluminación Personalizables:** 5 paletas curadas (*Apple Intelligence*, *Aurora Cian/Violeta*, *Atardecer Cálido*, *Esmeralda*, *Monocromático/Cristal*), modo dinámico **Material You** o 3 colores personalizados.
- 🎬 **Tarjeta ColorOS + Modos de Fondo:** Soporta **video loop personalizado** (`.mp4`/`.webm`), imagen estática o shader cinematográfico fluido, con interruptores independientes para **Aura** y **Difuminado progresivo**.
- 🔊 **Enrutamiento inteligente de audio:** Tono de confirmación forzado al **altavoz del teléfono** (`TYPE_BUILTIN_SPEAKER`) y audio opcional del video de fondo **exclusivo para auriculares Bluetooth** (`AudioDeviceCallback`).
- 🔋 **Lectura de batería inteligente (L / R / Estuche):** Combina `NotificationListenerService` (Fast Pair) con polling de `BluetoothDevice.getMetadata()`, caché de respaldo por MAC y filtro estricto de `BluetoothClass` para ignorar altavoces y autos.
- 📱 **Diseño adaptativo y Multi-idioma:** UI escalable para cualquier teléfono, plegable o tablet (`widthIn`, `screenHeightDp`, ripple isotrópico) y selector de idioma integrado (**Español / English / Português**).

---

## 📸 Capturas / Screenshots

<div align="center">
<table>
  <tr>
    <td align="center"><strong>Apple Intelligence (Oscuro)</strong></td>
    <td align="center"><strong>Esmeralda (Oscuro)</strong></td>
    <td align="center"><strong>Modo Claro</strong></td>
    <td align="center"><strong>Ajustes Material 3</strong></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/overlay-dark.png" width="200" alt="Overlay Apple Intelligence" /></td>
    <td align="center"><img src="docs/assets/overlay-emerald.png" width="200" alt="Overlay Emerald" /></td>
    <td align="center"><img src="docs/assets/overlay-light.png" width="200" alt="Overlay Modo Claro" /></td>
    <td align="center"><img src="docs/assets/settings.png" width="200" alt="Pantalla de Ajustes" /></td>
  </tr>
</table>
</div>

---

## 🎨 Personalización / Customization

1. **Colores de iluminación:** Elige entre 5 paletas predefinidas, activa **Material You** para tomar los colores de tu fondo de pantalla o selecciona 3 colores personalizados.
2. **Efectos de fondo:** Activa o desactiva de forma independiente el **Efecto Aura** y el **Difuminado progresivo** (con intensidad configurable).
3. **Tiempos y cierre:** Ajusta la **Velocidad de despliegue** (`300 ms` – `1500 ms`), el **Retraso para mostrar datos** (`0.0 s` – `5.0 s`) y el modo de cierre (*Temporizador* o *Hasta interactuar*).
4. **Video y Audio:** Importa tu propio video `.mp4`/`.webm` o imagen, activa el tono de confirmación en el altavoz del teléfono y decide si el video suena solo en los auriculares.
5. **Idioma y Tema:** Cambia entre *Sistema / Español / English / Português* y *Sistema / Claro / Oscuro* al instante.

---

## 🚀 Instalación y Despliegue por ADB

```bash
# 1. Compilar el APK Debug
./gradlew assembleDebug

# 2. Instalar en el dispositivo
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 3. Conceder permisos necesarios
adb shell appops set com.matias.budspop SYSTEM_ALERT_WINDOW allow
adb shell pm grant com.matias.budspop android.permission.BLUETOOTH_CONNECT
adb shell pm grant com.matias.budspop android.permission.BLUETOOTH_SCAN
adb shell pm grant com.matias.budspop android.permission.POST_NOTIFICATIONS

# 4. Excluir de optimización de batería (Doze)
adb shell dumpsys deviceidle whitelist +com.matias.budspop

# 5. Probar el pop-up desde ADB
adb shell am broadcast -a com.matias.budspop.ACTION_TEST_POPUP \
  -n com.matias.budspop/.receiver.BluetoothConnectionReceiver \
  --es device_name "Redmi Buds 6 Play" --es glow_style APPLE_INTELLIGENCE --ei left 96 --ei right 94 --ei case 82
```

---

## 🌍 English Summary

**BudsPop** replaces Android's basic Bluetooth battery notification with an edge-to-edge **ColorOS / Apple Intelligence-style** popup:

- **120 FPS AGSL Shaders:** Aspect-ratio-aware progressive edge glow and water-drop screen ripple (`RuntimeShader`), supporting Material You dynamic colors, 5 curated presets, or custom RGB swatches.
- **Reliable Background Trigger:** Uses a minimal `connectedDevice` `ForegroundService` (`IMPORTANCE_MIN`) paired with `NotificationListenerService` and `BootReceiver`.
- **Smart Audio & Battery:** Reads L / R / Case percentages via Fast Pair + `BluetoothDevice.getMetadata()` with MAC backup cache, routes the connect chime to the phone speaker, and keeps background video audio strictly on Bluetooth earbuds.
- **Adaptive & Localized:** Scales cleanly across tall foldables, standard phones, and tablets, with built-in **English**, **Spanish**, and **Portuguese** support.

---

## 📄 Licencia / License

Distribuido bajo la licencia **MIT**. Consulta el archivo [LICENSE](LICENSE) para más información.
