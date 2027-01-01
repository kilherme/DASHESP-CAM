# DashESP-CAM

Aplicativo Android de **dashcam** desenvolvido em **Kotlin** e **Jetpack Compose** com suporte a gravação contínua em loop, proteção automática de eventos críticos via acelerômetro e integração nativa com câmeras **ESP32-CAM** via Wi-Fi (stream MJPEG).

![Android](https://img.shields.io/badge/Android-API%2024%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Material 3](https://img.shields.io/badge/Design-Material%203-1A73E8)
![Local Storage](https://img.shields.io/badge/Armazenamento-100%25%20Local-00B8D4)

---

## Principais Recursos

- **Gravação contínua em loop**
  - Duração configurável por segmento: **30s**, **1m**, **2m** ou **5m** (padrão: `1m`).
  - Sobrescrita automática dos clipes contínuos mais antigos ao atingir a cota configurada (**512 MB** a **8 GB**) ou quando o espaço livre do aparelho cair abaixo da margem de segurança (**150 MB**).
  - Vídeos protegidos nunca são removidos pela limpeza automática.

- **Resolução de captura ajustável**
  - Opções: **480p**, **720p** (padrão), **1080p** e **4K**.
  - Ajuste rápido direto na barra inferior da câmera ou em **Ajustes → Captura**.
  - Fallback inteligente: caso o hardware não suporte a resolução escolhida (ou não exponha `EncoderProfiles`), o app utiliza automaticamente a qualidade mais próxima ou o codificador MP4 via `ImageAnalysis` + `MediaCodec`.

- **Arquitetura Dual-Cam independente**
  - **Câmera Principal (frente do carro):** **Cel. Traseira** ou **ESP32-CAM**.
  - **Câmera Traseira do carro** *(opcional)*: **ESP32-CAM** ou **Cel. Frontal**.
  - Alternância em tela cheia entre **Principal** e **Traseira** direto na tela da câmera.
  - Gravação simultânea em arquivos MP4 separados quando ambas as câmeras estão ativas.

- **Detecção de impactos e freadas bruscas**
  - Leitura em tempo real do **acelerômetro** (`SensorManager`) com compensação de orientação de tela (`DisplayManager`).
  - Gráfico de força G ao vivo e presets de sensibilidade (**Alta**, **Média**, **Baixa**) além de ajuste fino por slider.
  - Proteção automática simultânea dos segmentos em gravação nas câmeras ativas com alerta visual e feedback háptico.
  - Botão de **trava manual** para proteger o vídeo atual com um toque.

- **Integração real com ESP32-CAM (Wi-Fi)**
  - Leitor de stream **MJPEG** via **OkHttp** com reconexão, contagem de FPS e **teste de conexão** embutido.
  - Codificação local para **MP4 (H.264)** usando `MediaCodec` (`createInputSurface`) + `MediaMuxer`.
  - Suporte a URLs independentes para 1 ou 2 placas ESP32-CAM.

- **Galeria, player interno e compartilhamento**
  - Clipes agrupados por data (**Hoje**, **Ontem** e datas anteriores) com miniaturas geradas automaticamente.
  - Filtros rápidos: **Todos**, **Críticos**, **Contínuos**, **Principal** e **Traseira**.
  - Player de vídeo em tela cheia, botão para proteger/liberar clipes, exclusão individual ou limpeza em lote de arquivos não protegidos.
  - Compartilhamento rápido de arquivos MP4 via `FileProvider`.

- **Interface pensada para uso veicular**
  - Tema escuro de alto contraste por padrão (com opções **Sistema** e **Claro**).
  - Tela mantida ligada automaticamente durante a gravação.
  - Layout adaptativo (`NavigationBar` em celulares e `NavigationRail` em telas ≥ 600dp).

---

## Como Conectar 1 ou 2 ESP32-CAM

1. Grave o firmware **`CameraWebServer`** (ou qualquer firmware que exponha stream MJPEG HTTP) em cada placa ESP32-CAM.
2. Conecte o celular à rede Wi-Fi da câmera ou ao mesmo roteador/hotspot utilizado pelas placas.
3. No app, acesse **Ajustes → Câmeras (Principal e Traseira)**:
   - Selecione **ESP32-CAM** na câmera desejada.
   - Informe a URL do stream (ex.: `http://192.168.4.1:81/stream` para a principal e `http://192.168.4.2:81/stream` para a traseira).
   - Toque em **Testar conexão** e depois em **Salvar URL**.

> **Dica para duas câmeras:** para usar duas ESP32-CAM ao mesmo tempo, conecte ambas ao mesmo roteador Wi-Fi ou ponto de acesso do celular com IPs distintos. Em aparelhos Android que suportam `ConcurrentCamera`, também é possível usar as câmeras traseira e frontal do próprio celular simultaneamente.

---

## Arquitetura e Tecnologias

O projeto segue o padrão **MVVM** com estado reativo (`StateFlow` + `collectAsStateWithLifecycle`) e armazenamento 100% local:

- **UI:** Jetpack Compose, Material Design 3, Material Icons Extended, Coil
- **Câmera e Vídeo:** CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-video`, `camera-view`), `MediaCodec` + `MediaMuxer` (`Mp4FrameEncoder`), `MediaMetadataRetriever`
- **Rede (ESP32-CAM):** OkHttp (stream MJPEG)
- **Persistência:** Room (metadados dos vídeos e eventos) + DataStore Preferences (configurações)
- **Sensores:** `SensorManager` (acelerômetro) + `DisplayManager`
- **Concorrência:** Kotlin Coroutines & Flow

### Estrutura de Pastas

```text
app/src/main/java/com/example/
├── MainActivity.kt
├── VigiaCamApplication.kt
├── camera/
│   ├── CameraXRecorderController.kt   # Controle CameraX + fallback ImageAnalysis
│   ├── EspCamStreamClient.kt          # Cliente MJPEG HTTP (OkHttp)
│   └── Mp4FrameEncoder.kt             # Encoder H.264 MP4 (MediaCodec + MediaMuxer)
├── data/
│   ├── local/                         # Room Database, DAO e Entity
│   ├── model/                         # Enums (CameraRole, CaptureResolution, EventType...)
│   ├── preferences/                   # DataStore Preferences (SettingsRepository)
│   ├── repository/                    # VideoRepository e limpeza em loop
│   └── storage/                       # Arquivos MP4, miniaturas e FileProvider
├── sensors/
│   └── AccelerometerMonitor.kt        # Monitoramento G-force e detecção de eventos
└── ui/
    ├── DashcamUiState.kt
    ├── DashcamViewModel.kt
    ├── VigiaCamApp.kt                 # Navegação adaptativa e Scaffold principal
    ├── components/                    # Gráficos de força G, barra de uso e HUD
    ├── screens/                       # CameraScreen, GalleryScreen, VideoPlayerScreen, SettingsScreen
    └── theme/                         # Cores, tipografia e formas Material 3
```

---

## Requisitos e Como Compilar

- **Android Studio** recente (com suporte a Kotlin/Compose e Java 11+)
- **Android SDK** (`minSdk 24` / `targetSdk 37`)

Clone o repositório e gere o APK de debug:

```bash
git clone <url-do-repositorio>
cd <pasta-do-projeto>
./gradlew :app:assembleDebug
```

Para executar testes unitários locais:

```bash
./gradlew :app:testDebugUnitTest
```

---

## Permissões Utilizadas

| Permissão | Finalidade |
| --- | --- |
| `CAMERA` | Captura de vídeo pelas câmeras do celular |
| `RECORD_AUDIO` *(opcional)* | Gravação de áudio do microfone nos vídeos da câmera do celular |
| `INTERNET` / `ACCESS_NETWORK_STATE` | Conexão HTTP local com o stream MJPEG da ESP32-CAM |
| `VIBRATE` | Alerta háptico ao detectar impacto, freada brusca ou trava manual |

> **Privacidade:** todas as gravações, miniaturas e configurações ficam armazenadas localmente no dispositivo. Nenhum vídeo é enviado para servidores externos.

---

## Licença

Defina a licença desejada para o repositório (ex.: MIT, Apache 2.0) adicionando um arquivo `LICENSE`.
