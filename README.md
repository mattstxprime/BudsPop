<div align="center">

# BudsPop

**Pop-up nativo estilo ColorOS / Apple Intelligence para auriculares Bluetooth en Android 17**

<p>
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Android%2017-API%2037-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 17" />
  <img src="https://img.shields.io/badge/AGSL-120%20FPS%20Shaders-FF4081?style=for-the-badge" alt="AGSL Shaders" />
  <img src="https://img.shields.io/badge/License-MIT-F59E0B?style=for-the-badge" alt="MIT License" />
</p>

<br />

<img src="docs/assets/demo.gif" width="280" alt="BudsPop Demo" />

</div>

---

## ✨ Características

- 👻 **Integración invisible y sin rastros:** Funciona sin `ForegroundService` ni notificaciones persistentes. Se dispara de forma reactiva mediante `BroadcastReceiver` y `NotificationListenerService`, y permanece oculta de Recientes (`excludeFromRecents="true"`).
- 🌈 **Shaders AGSL (`RuntimeShader`) a 120 FPS:** Iluminación perimetral orgánica que cubre los 4 bordes físicos de la pantalla (barra de estado, *punch-hole* y barra de gestos) con despliegue progresivo desde el borde inferior central y una onda de distorsión tipo gota en agua (*Screen Ripple*).
- 🎬 **Tarjeta estilo ColorOS / Liquid Glass:** Soporta **video loop personalizado** (`.mp4` / `.webm`), imagen estática o un shader cinematográfico fluido por defecto, con máscara de degradado vertical y soporte real para **Modo Claro / Oscuro**.
- 🔋 **Lectura de batería inteligente (L / R / Estuche):** Combina el interceptor de `NotificationListenerService` (Google Fast Pair) con `BluetoothDevice.getMetadata()` y caché estable por dispositivo.
- 🔇 **Filtro estricto de altavoces:** Verifica `BluetoothClass` para ignorar automáticamente parlantes inalámbricos, equipos Hi-Fi y audio de auto, con interruptores individuales por dispositivo en Ajustes.

---

## 📸 Capturas

<div align="center">
<table>
  <tr>
    <td align="center"><strong>Modo Oscuro (Aurora + Ripple)</strong></td>
    <td align="center"><strong>Modo Claro</strong></td>
    <td align="center"><strong>Ajustes Material 3</strong></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/overlay-dark.png" width="240" alt="Overlay Modo Oscuro" /></td>
    <td align="center"><img src="docs/assets/overlay-light.png" width="240" alt="Overlay Modo Claro" /></td>
    <td align="center"><img src="docs/assets/settings.png" width="240" alt="Pantalla de Ajustes" /></td>
  </tr>
</table>
</div>

---

## 🚀 Instalación y Despliegue por ADB

```bash
# 1. Compilar el APK Debug
./gradlew assembleDebug

# 2. Instalar en el dispositivo
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 3. Conceder permisos necesarios sin diálogos manuales
adb shell appops set com.matias.budspop SYSTEM_ALERT_WINDOW allow
adb shell pm grant com.matias.budspop android.permission.BLUETOOTH_CONNECT
adb shell pm grant com.matias.budspop android.permission.BLUETOOTH_SCAN
adb shell pm grant com.matias.budspop android.permission.POST_NOTIFICATIONS

# 4. Excluir de optimización de batería (Doze)
adb shell dumpsys deviceidle whitelist +com.matias.budspop

# 5. Probar el pop-up al instante desde ADB
adb shell am broadcast -a com.matias.budspop.ACTION_TEST_POPUP \
  -n com.matias.budspop/.receiver.BluetoothConnectionReceiver \
  --es device_name "Redmi Buds 6 Play" --ei bt_class 1028 --ei left 96 --ei right 94 --ei case 82
```

---

## 🛠️ Arquitectura y Tecnologías

- **Lenguaje y UI:** Kotlin, Jetpack Compose, Material 3 Expressive (`dynamicDarkColorScheme` / `dynamicLightColorScheme`).
- **Motor Gráfico:** AGSL `RuntimeShader` (`ORGANIC_EDGE_GLOW_AGSL` y `CARD_MESH_BG_AGSL`) acelerado por GPU en `Modifier.drawWithCache` + `graphicsLayer` a 120 FPS.
- **Overlay:** `WindowManager` (`TYPE_APPLICATION_OVERLAY`, `MATCH_PARENT`, `fitInsetsTypes = 0`, `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS`).
- **Media:** Media3 `ExoPlayer` + `TextureView` (*center-crop* silencioso en bucle) y `Coil` para imágenes/GIFs.
- **Conectividad y Persistencia:** `BroadcastReceiver`, `NotificationListenerService`, `BluetoothClass` y `SharedPreferences`.

---

## 🎨 Personalización

1. Abre **BudsPop** desde el launcher (permanecerá oculta de Recientes al salir).
2. Pulsa **"Elegir Video de Fondo (.mp4 / .webm) o Imagen"** para cargar tu propio clip en bucle o fondo personalizado.
3. Elige el **Estilo de Iluminación** (*Iridiscente*, *Aurora Cian*, *Neón Rosa*, *Atardecer*), el **Tema** (*Sistema / Claro / Oscuro*), la **Opacidad** y la **Duración**.
4. Activa o desactiva tus dispositivos Bluetooth vinculados y pulsa **"Probar Overlay en Pantalla Completa"** para ver el resultado al instante.

---

## 📄 Licencia

Distribuido bajo la licencia **MIT**. Consulta el archivo [LICENSE](LICENSE) para más información.
