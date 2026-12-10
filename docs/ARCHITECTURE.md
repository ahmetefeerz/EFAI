# EfAi — Mimari

## Modüller

| Modül | Tür | Sorumluluk |
|---|---|---|
| `shared:protocol` | Kotlin/JVM | İstemci ↔ backend JSON sözleşmesi (ChatRequest, ChatEvent, StatusResponse, ErrorBody, TaskKind, Tier). Her iki taraf aynı sınıfları kullanır. |
| `core:domain` | Kotlin/JVM | Platformdan bağımsız modeller ve kurallar: `CinematicMachine` (saf durum makinesi), `QualityGovernor` (profil/termal/kare süresi + örneklenen iş süresi, bkz. DECISIONS D14), `PortalLayout`, oyun kuralları (`ReflexGame`, `StarPuzzle`, `QuizSession`), yapısal çıktı doğrulayıcısı (`StructuredValidator`), sohbet yardımcıları. |
| `core:designsystem` | Android lib | Renk/tipografi tokenları, `EfAiTheme`, ortak Compose bileşenleri, güvenli Markdown-lite `RichText`, **tüm kullanıcı metinleri** (`res/values/strings.xml`). |
| `core:data` | Android lib | Room (alanlar şifreli), DataStore ayarları, Ktor SSE istemcisi, `ChatRepository`, `ConnectionMonitor`, `DataControls`, `EfAiServices` (elle DI). |
| `core:scene` | Android lib | OpenGL ES 3 renderer (`BlackHoleRenderer`), `SceneView` (GLSurfaceView + Choreographer), `SceneEngine` (thread-safe olay kuyruğu), `DeviceSignals`, 2D `StaticSceneFallback`. |
| `feature:*` | Android lib | Ekranlar + ViewModel'ler: home, chat (+ Konuş/Keşfet/Üret giriş ekranları), universe (galaksi/liste, nesneler, hafıza), games, avatar (+ onboarding), settings. |
| `app` | Android app | `EfAiApplication`, `MainActivity`, navigasyon (`EfAiRoot`), `SceneCoordinator`, kozmik fotoğraf paylaşımı. |
| `backend` | Ktor server | Groq proxy. |

Bağımlılık yönü: `feature → designsystem, data, scene → domain → protocol`. Feature modülleri birbirini görmez; navigasyon `app`'tedir.

## Çalışma zamanı akışı

```
Compose UI ──(ViewModel, coroutines)──► ChatRepository ──► BackendClient ──SSE──► backend ──► Groq
     ▲                                       │
     │ StateFlow (Room Flow)                 │ RequestEvent (Started/FirstToken/Completed/Failed/Cancelled)
     │                                       ▼
     └──────────── SceneCoordinator ──► SceneEngine (olay kuyruğu, @Volatile durum)
                                             │ render thread her karede kuyruğu boşaltır
                                             ▼
                                      CinematicMachine + QualityGovernor ──► BlackHoleRenderer (GLES3)
```

- **Sahne ve sohbet birbirini bloke etmez.** İstek uygulama kapsamındaki coroutine'de yürür;
  sinematik yalnızca olayları dinler. Renderer çökerse/derlenemezse sohbet etkilenmez.
- **Compose her karede yeniden oluşturulmaz.** Renderer kendi GL thread'inde çizer; Compose'a
  yalnızca saniyede ~1 kez `SceneStatus` (etkin tier, ortalama FPS, fallback) yayınlanır.
- **Yaşam döngüsü:** `ON_PAUSE` → `SceneView.stop()` + `Pause` olayı (çizim durur);
  `ON_RESUME` → devam. GL bağlamı kaybolursa `onSurfaceCreated` tekrar çağrılır; renderer
  programları yeniden derler, `RendererLost/Recovered` olayları sinematiği `RECOVERY` üzerinden
  sakin yörüngeye döndürür.
- **Kare hızı:** Choreographer ile `RENDERMODE_WHEN_DIRTY`; tier üst sınırı (30/45/60),
  pil tasarrufunda 30, azaltılmış harekette 15, içerik ekranlarında ve 20 sn boşta 30 FPS,
  sahne tamamen örtülüyken 0.

## Render hattı

1. **Sahne geçişi** (render scale'de FBO): tam ekran üçgen; fragment shader'da Schwarzschild
   benzeri ışın bükme (tier'a göre 34–110 adım), ince akresyon diski (Doppler + kütleçekimsel
   kırmızıya kayma yaklaşıklığı, türbülans oktavları), foton halkası, yıldız katmanları, nebula,
   wormhole tüneli (geçiş anında karıştırılır).
2. **Parçacıklar:** GL_POINTS, akış alanında deterministik yörüngeler (CPU'da simülasyon yok;
   konum shader'da zaman fonksiyonu).
3. **Avatar:** SDF ray-march, 4 aile, materyal/ifade/aksesuar parametreleri.
4. **Bloom:** Kawase aşağı/yukarı örnekleme (Ultra 5, High 4, Medium 3 seviye; Low'da analitik parıltı).
5. **Kompozit:** ACES benzeri ton eşleme, vinyet, (Ultra'da) hafif kromatik sapma, ekran boyutuna büyütme.

Kara delik merkezi her durumda mutlak siyaha yakındır; UI okunabilirliği için içerik
ekranlarında kamera kara deliği ekranın üst kısmına çerçeveler (`SceneFocus`).

## Sinematik durum makinesi

`IDLE_ORBIT → QUESTION_RECEIVED (260 ms) → GRAVITATIONAL_APPROACH (1150 ms) → WORMHOLE_TRANSIT
(≥1500 ms, tek sefer) → ANSWER_EMERGENCE (1250 ms) → NEW_ORBIT`

- İstek gönderimi animasyonu beklemez. Yanıt gecikirse tünel tekrarlanmaz; sahne yeni yörüngede
  sakin bekler, UI "düşünüyor" durumunu gösterir.
- İptal/hata: deterministik olarak sakin yörüngeye dönüş; hata mesajı UI'da.
- `Skip`: aktif geçişi anında bitirir. `CinematicMode.SHORT/OFF` ve azaltılmış hareket
  süreleri kısaltır veya yumuşak anlık geçiş kullanır.
- Yeni yörünge, konuşmanın `orbitSeed` değerinden türetilir (aynı konuşma = aynı manzara).
- Zaman, kare süresi 50 ms ile sınırlanarak ilerler; kare düşüşünde sıçrama olmaz.

## Keşif modu ve sohbet gezegenleri

- `core:domain/scene/Exploration.kt`: `ExplorationPolicy` (sınırlar, histerezis, kritik eşik, pinch/adım),
  `ZoomSpring` (log-zoom kritik sönümlü yay). Saf Kotlin, birim testli.
- `SceneController`: `zoomBy`, `zoomStep`, `endZoom`, `exitExploration`, `setConversationPlanets`,
  `readPlanets`. Durum `SceneStatus.exploration` (ORBIT / EXPLORING / HORIZON_ENTRY) ile UI'ya akar; kare
  başına Compose güncellemesi yok.
- `BlackHoleRenderer.updateExploration()`: yay, mod geçişi, ufuk çekimi ve açılış dalışına devir.
  Gezegen izdüşümleri önceden ayrılmış dizilere yazılır (kare başına ayırma yok).
- `core:domain/scene/PlanetOrbits.kt`: tohumdan yörünge ve seçim. `core:domain/model/Planet.kt`:
  görünüm, istatistik, `PlanetSizing` kademeleri.
- `core:data/repo/PlanetRepository.kt` + Room v2 `planet_looks`. `feature:universe/PlanetEditor.kt`:
  düzenleyici ekranı ve ViewModel (`planet/{id}` rotası).

## Açılış sineması

`IntroPolicy.choose(coldStart, seenBefore, reducedMotion, cinematicOff)` → `FULL (3000 ms) | SHORT
(900 ms) | REDUCED (450 ms) | NONE`. Karar süreç başına bir kez verilir (`EfAiApplication.introDecided`);
`intro_seen` DataStore bayrağı FULL oynatılınca yazılır.

- `IntroSequence` (saf Kotlin, `core:domain`) zamanı `IntroFrame`'e çevirir: kamera uzaklığı (log
  uzayında 95 → 2,6), eğim, azimut, mercek gücü, disk enerjisi, girdap, iz, distorsiyon, kromatik
  sapma, karartma, iris açılışı, UI alfası. Fazlar: `DEEP_SPACE 0–0,4 → EMERGENCE –1,1 → LENSING –1,6 →
  VORTEX –2,2 → EVENT_HORIZON –2,72 → REVEAL –3,0 → DONE`.
- `BlackHoleRenderer` aynı ana sahneyi çizer; giriş sırasında kamera `IntroFrame`'den beslenir, kesim
  tam karanlıkta (2,72 sn) yapılır ve iris doğrudan ana yörüngeye açılır — ayrı bir splash/video yok.
  Saat kare süresi 50 ms ile sınırlanır; kare düşüşünde konum sıçramaz.
- Bekleme noktası: uygulama hazır değilse (`releaseIntro()` gelmeden) sekans olay ufkunda bekler;
  ilk kare 2,5 sn içinde gelmezse giriş atlanır ve UI gösterilir (renderer çökse de sohbet açılır).
- Compose yalnızca faz değişiminde güncellenir (kare başına durum yazımı yok). Seyahat fazlarında UI
  gizlidir; REVEAL'da alfa 0→1 ve ölçek 0,965→1 ile derinlikten gelir.
- Giriş boyunca kare sınırı 60 FPS'e çıkar (pil tasarrufu veya termal durum ≥ 2 değilse); sonra
  kademenin normal sınırına döner. Low kademede kromatik sapma kapalıdır.


- **Room** (`efai.db`, v1, şema `core/data/schemas`): Conversation, Message, LiveObject,
  MemoryNote. Başlık, mesaj metni, nesne JSON'u ve notlar `ContentCipher` ile AES-256-GCM
  (Android Keystore anahtarı, `e1:` önekli) şifrelenir. Metadatalar (zaman, durum, renk) açık.
- **DataStore**: ayarlar, avatar, en iyi skorlar, rastgele kurulum kimliği.
- **BackendClient**: `/v1/session` (anonim jeton), `/v1/status`, `/v1/chat` (SSE: meta/delta/done/error).
  401'de bir kez jeton yeniler; hataları `ChatErrorKind`'a eşler (OFFLINE, RATE_LIMITED,
  QUOTA_EXHAUSTED, NOT_CONFIGURED, SERVER_UNAVAILABLE, TIMEOUT, INTERRUPTED…). Sahte yanıt üretmez.
- **ChatRepository**: mesajı kaydeder, akışı uygulama kapsamında yürütür, parçaları ~90 ms'de
  bir yazar; iptalde kısmi metin `CANCELLED`, hatada `FAILED + errorCode` olarak saklanır,
  taslak korunur. Süreç ölürse açılışta yarım istekler `FAILED(INTERRUPTED)` yapılır.

## Backend

- `POST /v1/session` → HMAC-SHA256 imzalı, süreli jeton (kurulum kimliğinin hash'ine bağlı).
- `GET /v1/status` → yapılandırıldı mı, rol bazında erişilebilirlik (model kimliği sızdırmaz).
- `POST /v1/chat` → doğrulama (boyut, mesaj sayısı, rol), jeton + IP + günlük kota sınırları,
  `ModelRouter` ile allowlist'teki ücretsiz model seçimi, SSE veya JSON yanıt.
- `GET /health`.
- Yönlendirme: Hızlı → `fast`, Derin → `deep`, yapısal görevler → `structured`, hepsi için son
  çare `fallback`. 429'da model retry-after süresince soğutulur ve sıradakine geçilir; 5xx/zaman
  aşımında (çıktı başlamadıysa) üstel geri çekilme + jitter, istek başına en fazla 4 sağlayıcı
  çağrısı; akış başladıktan sonra tekrar yok.
- Loglar: rol, model, durum, gecikme. Prompt, yanıt, anahtar, jeton **loglanmaz**.
- Durum bellekte: hız sınırları örnek başınadır (yatay ölçekte paylaşılmaz — bkz. ROADMAP).

## Dağıtım modeli

Hesap yok; kurulum başına anonim jeton. Bu, kötüye kullanımı *azaltır* ama engellemez:
herkes yeni kurulum kimliği üretebilir; IP başına oturum sınırı ve günlük kota bunu
yavaşlatır. Kamuya açık işletimde operatör sınırları düşük tutmalı veya erişimi ters proxy
kimlik doğrulamasıyla kısıtlamalıdır. Uygulama, bağlantı ekranında bunu sade bir dille anlatır.
