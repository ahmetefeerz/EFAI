# EfAi

> English documentation: [README.md](README.md)

> Sadece konuşma; kendi yapay zekâ dünyanı keşfet.

EfAi, merkezinde gerçek zamanlı 3D bir kara delik bulunan, Kotlin ile yazılmış açık kaynak bir
Android yapay zekâ uygulamasıdır. Sohbet etmenin yanında avatarını kişiselleştirebilir,
yanıtları dokunulabilir nesnelere (plan, quiz, kart, fikir tahtası, hikâye) dönüştürebilir,
konuşmalarını bir galaksi haritasında gezebilir ve çevrimdışı mini oyunlar oynayabilirsin.

Yapay zekâ yanıtları Groq üzerinden gelir, ama **Groq anahtarı uygulamada hiçbir zaman yoktur**:
uygulama, bu depodaki küçük Ktor backend'ine (proxy) bağlanır; anahtar yalnızca o sunucunun
ortam değişkenindedir.

## İndir

Hazır paketler [Releases](https://github.com/ahmetefeerz/EFAI/releases) sayfasında:

- **`EfAi-0.5.0-release.apk`**: Android telefona doğrudan kurulur (Android 8.0+). Bilinmeyen
  kaynaklardan kuruluma izin vermen gerekebilir.
- **`EfAi-0.5.0-release.aab`**: Google Play'e yüklenecek paket.
- **Source code (zip)**: bu sürümün kaynak kodu.

Uygulama hazır sunucuya (`efai-proxy.vercel.app`) bağlı gelir; hesap gerekmez.

> **English:** EfAi is an open-source Kotlin Android AI companion built around a real-time,
> ray-marched black hole. Chat (Groq models through a secure proxy, no key in the app), turn answers
> into plans, quizzes, flashcards and stories, explore your conversations as a galaxy, play offline
> mini games, and hear answers in natural voices. Apache-2.0.

## Ekran görüntüleri

Android emülatöründe (API 36, pixel_7 profili) çalışan gerçek uygulamadan alınmıştır — mockup değildir.

| Ana ekran | Wormhole geçişi | Yanıt + devam seçenekleri | Evren haritası |
|---|---|---|---|
| ![Ana ekran](docs/screenshots/03-home.png) | ![Wormhole](docs/screenshots/07-wormhole.png) | ![Yanıt](docs/screenshots/09-answer-continuations.png) | ![Evren](docs/screenshots/11-universe-map.png) |

Tüm görüntüler: [docs/screenshots/](docs/screenshots/). 18–19 gerçek Groq yanıtıyla alındı. **Not:** 06–10 numaralı görüntülerde backend,
Groq yerine yerel bir sahte OpenAI uyumlu test sunucusuna yönlendirildi; yanıt metni gerçek bir
modelden gelmemiştir. Emülatör performans değerleri gerçek telefonu temsil etmez —
ayrıntılar [docs/QUALITY_REPORT.md](docs/QUALITY_REPORT.md).

## Özellikler

- **Yaşayan merkez:** OpenGL ES 3 ile ışın izlemeli (ray-marched) kara delik: kütleçekimsel
  merceklenme, foton halkası, Doppler parlaklığıyla bükülmüş akresyon diski, yıldız derinliği,
  akış alanında hareket eden parçacıklar, bloom.
- **Açılış sineması:** 3 sn'lik gerçek zamanlı kara delik girişi; olay ufkunun karanlığı doğrudan ana
  ekrana açılır. Sonraki açılışlarda 0,9 sn, arka plandan dönüşte yok, dokunarak atlanabilir,
  azaltılmış harekette sade solma; isteğe bağlı sessiz ses (zil sessizdeyse çalmaz).
- **Sinematik akış:** `IDLE_ORBIT → QUESTION_RECEIVED → GRAVITATIONAL_APPROACH → WORMHOLE_TRANSIT → ANSWER_EMERGENCE → NEW_ORBIT`
  (brief'teki ORBIT_IDLE → … → ANSWER_VISIBLE akışının karşılığı);
  iptal, hata ve atlama için deterministik çıkışlar; azaltılmış hareket modunda yumuşak geçişler.
- **Keşif modu:** iki parmakla ya da +/− ile gerçek kamera yakınlaşması; arayüz gizlenir, kamera kara
  deliğe odaklanır, tek dokunuşla çıkılır. Kritik yakınlıkta sanatsal olay ufku girişi ve başlangıca dönüş.
- **Sohbet gezegenleri:** konuşmalar ana sahnede küçük dünyalar; konuşma büyüdükçe kademeli büyür.
  Gezegen düzenleyici: ad, otomatik/elle boyut, renk, yüzey, atmosfer, ışık, halka, stil (kalıcı).
- **Grafik profilleri:** Otomatik / Ultra / Yüksek / Orta / Düşük; kare süresi, ısı ve pil
  tasarrufu sinyalleriyle histerezisli otomatik ayar; yeniden başlatmadan değişir. 3D
  başlatılamazsa 2D statik sahneye düşer, sohbet çalışmaya devam eder.
- **Sesli sohbet ve doğal ses:** mikrofonla sor, yanıtı dinle. 14 doğal Azure sesi (4 HD)
  Kadın / Erkek sekmelerinde; ilk açılışta dinleyip seçilir. Anahtar yalnızca sunucuda; doğal ses
  kullanılamazsa telefonun sesi devreye girer.
- **Avatar:** 4 özgün aile (Puf, Prizma, Çark, Filiz); renk, materyal, ifade, aksesuar ve hareket
  tarzı; gizlenebilir. Kara delik paleti, gökyüzünü de değiştiren 9 uygulama teması (docs/DESIGN_SYSTEM.md), parçacık yoğunluğu ve tepkiler ayarlanır.
- **3D Karakter Stüdyosu:** cihazda prosedürel üretilen gerçek 3D astronot/robot (kask, vizör,
  eldiven, bot, sırt çantası, aksesuarlar); 360° döndürme, yakınlaştırma, PBR ışık ön ayarları,
  birden fazla karakter, glTF 2.0 (GLB) dışa aktarım. Görsel üretim değil, gerçek mesh.
- **Navigasyon:** Kara deliğin etrafında sürüklenebilen 5 kapı (Konuş, Keşfet, Üret, Oyna,
  Benim Evrenim) ve aynı işlevlere erişen erişilebilir 2D menü.
- **Sohbet:** Akış (streaming) yanıt, durdurma, tekrar deneme, kopyalama, paylaşma, yıldızlama,
  yeniden adlandırma, sabitleme, arşivleme, kalıcı silme, Markdown dışa aktarma; Hızlı/Derin tercihi;
  devam seçenekleri (Açıkla, Daha kısa, Örnek ver, Göreve çevir, Mini oyun yap, Gezegen olarak kaydet).
- **Canlı yanıtlar:** Yapısal çıktılar şema doğrulamasından geçip uygulama içi bileşenlere dönüşür:
  işaretlenebilir plan, quiz, bilgi kartları, sürüklenebilir fikir tahtası, hikâye kartı.
  LLM'den kod veya shader çalıştırılmaz.
- **Benim Evrenim:** Konuşmalar galaksi haritası veya liste olarak; arama, filtre; nesneler,
  kaydedilen yanıtlar ve kullanıcının görüp silebildiği "dünya hafızası" notları.
- **Oyunlar (çevrimdışı):** Foton Kanadı (uçuş), Kuasar Yolu (6 bölümlük platform), Ufuk Koşusu
  (3 şeritli koşu), Foton Yakala (refleks), Yıldız Söndür (desen bulmacası, 3 boyut), Bilgi Görevi
  (sohbetten veya hazır içerikten güvenli quiz). Ortak rekorlar, isteğe bağlı günlük görevler,
  başarımlar ve kozmetik kilitler. Reklam, enerji, seri baskısı yok.
- **Ek fikirler:** Düşünce fiziği (yanıt biçimine göre kısa kristal/nebula/takımyıldız ışığı), konuşma tohumları, sessiz eşlik (odak zamanlayıcı), dünya hafızası, basılı tut
  ile anlık dönüşüm, kozmik fotoğraf (sohbet içeriği olmadan sahne paylaşımı).
- **Gizlilik:** Sohbet içeriği cihazda AES-256-GCM (Android Keystore) ile alan düzeyinde şifreli;
  telemetri, reklam ve analitik SDK yok; yedeklemeden hariç; tek dokunuşla tüm veriyi silme.

## Mimari

```
┌──────────────────────── Android (Kotlin) ────────────────────────┐
│ app  ── navigasyon, SceneCoordinator, MainActivity               │
│ feature:home/chat/universe/games/avatar/settings  (Compose, MVVM)│
│ core:designsystem ── tema, bileşenler, tüm metinler (strings.xml)│
│ core:data ── Room (şifreli alanlar), DataStore, Ktor SSE istemci │
│ core:scene ── GLES3 renderer (GLSurfaceView, kendi render thread)│
│ core:domain ── saf Kotlin: modeller, sinematik durum makinesi,   │
│               kalite yöneticisi, oyun kuralları, doğrulayıcılar  │
│ shared:protocol ── istemci ↔ backend JSON sözleşmesi             │
└──────────────────────────────┬───────────────────────────────────┘
                               │ HTTPS, anonim oturum jetonu, SSE
┌──────────────────────────────▼───────────────────────────────────┐
│ backend (Ktor) ── oturum, hız sınırı, model allowlist, yönlendirici│
│                   yedek model, hata eşleme, log redaksiyonu       │
└──────────────────────────────┬───────────────────────────────────┘
                               │ GROQ_API_KEY (yalnızca sunucu ortamı)
                           Groq API
```

Ayrıntılar: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), kararlar: [docs/DECISIONS.md](docs/DECISIONS.md), kara delik fizik modeli ve sanatsal varsayımlar: [docs/BLACK_HOLE_MODEL.md](docs/BLACK_HOLE_MODEL.md). Görsel regresyon: `scripts/visual/`.

## Teknoloji ve lisanslar

| Bileşen | Sürüm | Lisans |
|---|---|---|
| Kotlin | 2.5.0 | Apache-2.0 |
| Android Gradle Plugin | 9.5.3 | Apache-2.0 |
| Jetpack Compose BOM / Material 3 | 2026.11.01 | Apache-2.0 |
| Navigation Compose | 2.10.2 | Apache-2.0 |
| Room / DataStore | 2.8.5 / 1.3.0 | Apache-2.0 |
| Ktor (istemci + sunucu) | 3.6.2 | Apache-2.0 |
| kotlinx.coroutines / serialization | 1.11.0 / 1.13.0 | Apache-2.0 |
| Logback (backend) | 1.6.8 | EPL-1.0 / LGPL-2.1 (çift lisans) |
| OpenGL ES 3.0 | platform | — |

Tam liste: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Proje lisansı: **Apache-2.0**.

## Geliştirme ortamı

- JDK 17+ (Android Studio'nun JBR'si yeterli). Not: JBR'de `jlink` yoksa Java kaynağı derlenemez;
  proje bu yüzden Java kaynağı (BuildConfig dahil) içermez.
- Android SDK: platform **android-37.2** (compileSdk 37.2; Compose 1.13 bunu ister), build-tools 36+.
- minSdk 26, targetSdk 36. OpenGL ES 3.0 destekli cihaz (yoksa 2D sahne kullanılır).

### Android Studio ile açma

1. Depoyu klonla, Android Studio'da **Open** ile kök klasörü aç.
2. `local.properties` içinde `sdk.dir` ayarlı olsun (Studio otomatik yazar).
3. `app` yapılandırmasını çalıştır. Debug sürüm varsayılan olarak emülatörden
   `http://10.0.2.2:8080` adresindeki yerel backend'e bağlanır.

### Backend'i yerelde başlatma

```bash
cp backend/.env.example backend/.env      # sonra gerçek değerleri yalnızca bu dosyaya yaz
# .env'deki değişkenleri ortama yükleyip çalıştır:
set -a; . backend/.env; set +a
./gradlew -Pefai.jvmOnly=true :backend:run
curl http://localhost:8080/health          # "ok"
curl http://localhost:8080/v1/status       # configured=true olmalı
```

Docker ile:

```bash
docker build -f backend/Dockerfile -t efai-backend .
docker run --rm -p 8080:8080 --env-file backend/.env efai-backend
```

### Groq anahtarı (yalnızca backend)

1. <https://console.groq.com> üzerinde ücretsiz hesap aç, bir API anahtarı oluştur.
2. Anahtarı **yalnızca** backend ortamına koy (`GROQ_API_KEY`, `.env` veya secret manager).
   Uygulamaya, `gradle.properties`'e veya git'e asla koyma.
3. Hesabında ücretsiz ve gerçekten erişilebilir modelleri Groq konsolundan kontrol et ve
   `MODELS_FAST`, `MODELS_DEEP`, `MODELS_STRUCTURED`, `MODELS_FALLBACK` değişkenlerine yaz.
   Uygulama model kimliklerini içermez; ücretli modeller `ALLOW_PAID_MODELS=true` olmadan kullanılmaz.
4. Backend açılışta ve periyodik olarak hesabın model listesini okuyup erişilemeyen modelleri atlar.

### Ek ücretsiz sağlayıcılar (isteğe bağlı)

Groq'un ücretsiz kotası dolduğunda istek sıradaki modele geçer. Bu sıraya başka ücretsiz,
OpenAI uyumlu sağlayıcılar eklenebilir: OpenRouter (yalnızca `:free` modeller), NVIDIA NIM,
Cloudflare Workers AI ve Google Gemini. Liste [awesome-free-llm-apis](https://github.com/mnfst/awesome-free-llm-apis)
(CC0) üzerinden seçildi. Kart isteyen, yalnızca ticari olmayan kullanıma izin veren veya anahtarsız
çalışan sağlayıcılar alınmadı.

1. Sağlayıcının anahtarını **yalnızca** sunucu ortamına ekle: `OPENROUTER_API_KEY`, `NVIDIA_API_KEY`,
   `CLOUDFLARE_API_TOKEN` + `CLOUDFLARE_ACCOUNT_ID` veya `GEMINI_API_KEY`.
2. Modeli bir role `sağlayıcı:model` biçiminde yaz, örneğin
   `MODELS_FALLBACK=<groq-modeli>,openrouter:<model>:free`. Öneksiz kimlik Groq demektir.
3. Gemini, ücretsiz katmandaki istemleri ürün geliştirmede kullanabilir. Bu yüzden yalnızca
   `ALLOW_TRAINING_PROVIDERS=true` ile açılır ve açılırsa gizlilik politikasına eklenmelidir.

`/v1/status` → `checks.activeProviders` hangi sağlayıcıların anahtarının ayarlı olduğunu gösterir
(anahtarın kendisini değil).

### Doğal okuma sesi (isteğe bağlı)

Azure AI Speech ücretsiz (F0) kaynağının anahtarını ve bölgesini **yalnızca** sunucu ortamına
`AZURE_SPEECH_KEY` ve `AZURE_SPEECH_REGION` olarak ekle (adımlar: `docs/RELEASE_GUIDE.md`).
Ayarlanmazsa uygulama telefonun kendi sesini kullanır.

### Uygulamayı kendi sunucuna bağlama

- Derleme sırasında: `./gradlew :app:assembleRelease -Pefai.backendUrl=https://ornek-sunucun`
- Veya uygulama içinden: **Ayarlar → Bağlantı → Sunucu adresi**.

## Test ve kalite

```bash
./gradlew test                 # JVM birim testleri + Robolectric akış testleri
./gradlew lintDebug            # Android lint
./gradlew -Pefai.jvmOnly=true :backend:test
```

Gerçek sonuçlar ve ölçülemeyenler: [docs/QUALITY_REPORT.md](docs/QUALITY_REPORT.md).

## APK / AAB üretme ve imzalama

```bash
./gradlew :app:assembleDebug        # debug APK (debug anahtarıyla imzalı)
./gradlew :app:assembleRelease      # release APK
./gradlew :app:bundleRelease        # release AAB
```

Release imzası için depoya **girmeyen** bir `keystore.properties` dosyası gerekir
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Bu dosya yoksa release çıktıları
**imzasız** üretilir. Ayrıntılar ve Play App Signing: [docs/RELEASE_GUIDE.md](docs/RELEASE_GUIDE.md).

## Dağıtım modeli (dürüst not)

EfAi hesap gerektirmez; her kurulum anonim, kısa ömürlü bir oturum jetonu alır. Bu, kurulum
başına hız/kota sınırı uygulamaya yarar ama güçlü bir kimlik değildir. Herkese açık bir
sunucu işletiyorsan Groq kotan senin hesabından harcanır: sınırları düşük tut, gerekiyorsa
sunucuyu davetli kullanıcılara (ör. ters proxy kimlik doğrulaması) kısıtla.

## Sık karşılaşılan sorunlar

| Belirti | Çözüm |
|---|---|
| "Sunucu ayarlanmamış" | Backend'de `GROQ_API_KEY` ve en az bir `MODELS_*` tanımlı mı? `/v1/status` kontrol et. |
| Emülatör backend'e bağlanamıyor | Backend `0.0.0.0:8080`'de mi? Emülatörden adres `http://10.0.2.2:8080`. |
| Gerçek cihaz bağlanamıyor | Release yalnızca HTTPS kabul eder; debug'da bilgisayarın LAN IP'sini Ayarlar → Bağlantı'ya yaz. |
| "Kota doldu" | Groq ücretsiz limitine ulaşıldı; yedek model tanımla veya sonra dene. |
| Sahne siyah/2D | Cihaz GLES3 desteklemiyor veya shader derlenemedi; uygulama 2D sahneye düştü. Ayarlar → Grafik durumunu gösterir. |
| `compileSdk` hatası | SDK Manager'dan Android 37.2 platformunu kur. |
| `jlink` bulunamadı | Tam bir JDK 17+ kullan ya da Java kaynağı ekleme (proje Java içermez). |

## Katkı

[CONTRIBUTING.md](CONTRIBUTING.md), [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md),
güvenlik bildirimi için [SECURITY.md](SECURITY.md).
