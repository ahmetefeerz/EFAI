# EfAi — Kalite Raporu (v0.1.0, 2026-12-06)

Bu rapor yalnızca **gerçekten çalıştırılan** kontrolleri "geçti" olarak listeler. Yapılamayanlar
nedenleriyle ayrı bölümdedir.

## Ortam

| Öğe | Değer |
|---|---|
| İşletim sistemi | Windows 11 Pro 10.0.26200 |
| JDK | IntelliJ IDEA 2026.2.3 içindeki JBR 25 (jlink yok — bkz. DECISIONS D8) |
| Gradle / AGP / Kotlin | 9.9.3 / 9.5.3 / 2.5.0 |
| Android SDK | platforms android-36, 37.0, 37.2; build-tools 36.0.0, 37.0.0 |
| Android emülatörü | Emulator 37.3.10, AVD `efai36` (pixel_7 profili, 1080×2400, 60 Hz), sistem imajı android-36 google_apis x86_64, WHPX, `-gpu host` |
| Fiziksel Android cihaz | **Yok** |

> **Emülatör uyarısı:** Emülatördeki GPU, ana bilgisayar GPU'sunun çeviri katmanıdır. Aşağıdaki FPS/süre
> değerleri yalnızca *işlevsel* kanıttır (shader derlenir, akış çalışır, kare temposu tutarlıdır);
> gerçek telefon performansını, ısınmayı veya pil tüketimini **temsil etmez**.

## Geçen kontroller

| Kontrol | Komut | Sonuç |
|---|---|---|
| Tüm modüllerin derlenmesi + birim testleri | `./gradlew test lintDebug` | **91/91 test geçti, 0 hata** |
| — `shared:protocol` | | 8 test (JSON sözleşmesi, ileri uyumluluk) |
| — `core:domain` | | 38 test (CinematicMachine, QualityGovernor — kare sınırı altında iş süresiyle yükseltme/düşürme dahil, oyun kuralları, StructuredValidator, sohbet mantığı) |
| — `backend` | | 21 test (oturum/jeton, hız sınırı, günlük kota, model allowlist, ücretli model engeli, yönlendirme/yedek, 429/5xx/zaman aşımı, SSE, NOT_CONFIGURED, istek boyutu) |
| — `core:data` (Robolectric) | | 16 test (SSE istemcisi, hata eşleme, 401 yenileme, çevrimdışı; ChatRepository: gönder, iptal, hata kaydı, tekrar dene, silme, taslak, yapısal görev) |
| — `app` akış testleri (Robolectric + Compose) | `./gradlew :app:testDebugUnitTest` | 8 test: ilk açılış + atlanabilir tanıtım; ana ekrandan soru → akışlı yanıt + devam seçenekleri (mock sunucu); sunucu hatası dürüstçe gösterilir + tekrar dene; konuşmayı kalıcı silme; bulmaca oynanabilir + oyunları kapatma; refleks oyunu çevrimdışı başlar; grafik profili kalıcı; avatar değişikliği anında kaydedilir |
| Android lint | `./gradlew lintDebug` | **0 hata.** Kalan uyarılar aşağıda |
| Debug APK | `./gradlew :app:assembleDebug` | Üretildi, 24.396.136 bayt |
| Release APK (R8 + kaynak küçültme) | `./gradlew :app:assembleRelease` | Üretildi, 2.438.249 bayt, **imzasız** (keystore.properties yok) |
| Release AAB | `./gradlew :app:bundleRelease` | Üretildi, 5.738.660 bayt, **imzasız** (META-INF imza dosyası yok) |
| APK imza doğrulama | `apksigner verify --print-certs -v` | Debug APK: **Verifies**, v2 şeması, 1 imzalayan (Android debug anahtarı). Release APK: doğrulama başarısız (beklenen: imzasız) |
| Paket meta verisi | `aapt2 dump badging` | `com.ahmetefe.efai`, versionCode 1, versionName 0.1.0, minSdk 26, targetSdk 36, compileSdk 37 |
| Backend fat JAR | `./gradlew -Pefai.jvmOnly=true :backend:buildFatJar` | `efai-backend.jar` 17,5 MB |
| Backend duman testi (anahtarsız) | `java -jar efai-backend.jar` + curl | `/health` → `ok`; `/v1/status` → `configured:false`, tüm roller false; `/v1/session` → jeton; jetonsuz `/v1/chat` → 401. Başlangıç logunda anahtar yalnızca `groqKey=missing` olarak görünür, prompt/yanıt logu yok |
| Gizli bilgi taraması (son paketler dahil) | `grep` (gsk_/sk-/AKIA/özel anahtar/ghp_/AIza kalıpları; .jks/.keystore/.env/keystore.properties dosyaları; APK dex+arsc içinde `gsk_` ve `api.groq.com`) | Temiz. Tek eşleşme `backend/.env.example` içindeki sahte yer tutucu `gsk_replace_me_with_your_own_key` |
| Lisans kontrolü | Bağımlılık listesinin elle incelenmesi (THIRD_PARTY_NOTICES.md) | Hepsi Apache-2.0/MIT/EPL uyumlu; üçüncü taraf görsel/font/ses/model yok |

SHA-256 özetleri: `release/SHA256SUMS.txt`.

### Kalan lint uyarıları (bilinçli)

- `OldTargetApi` — targetSdk 36 (API 37 davranışları gerçek cihazda test edilmeden yükseltilmedi).
- `ObsoleteSdkInt` — `mipmap-anydpi-v26` klasörü (ad değiştirince AAPT simgeyi bulamadı; zararsız).
- `Typos` (2) — Türkçe "adres", "adım adım" İngilizce sözlükle yanlış pozitif.
- `PluralsCandidate` (4) — Türkçede sayıdan sonra isim tekil kalır; çoğul kaynağı gerekmez.
- `UseKtx` (1) — `Bitmap.createBitmap` yerine KTX önerisi, işlevsel değil.

## Emülatörde doğrulananlar (AVD `efai36`)

| Kontrol | Yöntem | Sonuç |
|---|---|---|
| Debug APK kurulumu ve açılış | `adb install -r` + başlatıcı | Kuruldu, açıldı, çökme yok |
| Shader derlemesi — 4 kademe | Ayarlar › Grafik'te Ultra/Yüksek/Orta/Düşük seçimi + `logcat` | Dördü de derlendi; `ShaderException` veya 2D'ye düşüş yok |
| Sinematik akış | Yerel sahte sağlayıcı ile soru gönderme (aşağıya bkz.) | ORBIT → APPROACH → WORMHOLE → ARRIVAL → ANSWER gözle izlendi; akışlı yanıt, devam seçenekleri, canlı plan (işaretlenebilir) çalıştı |
| Dürüst hata | Backend anahtarsız (`NOT_CONFIGURED`) | Sahte yanıt yok; "sunucu yapılandırılmamış" mesajı + tekrar dene + taslak korundu |
| Evren haritası, oyunlar, avatar editörü, ayarlar | Elle gezinme (`uiautomator` ile dokunma) | Hepsi açıldı ve çalıştı; refleks ve bulmaca oynandı |
| Kare temposu — elle seçilen kademe, etkileşim sırasında | `dumpsys SurfaceFlinger --timestats` (present→present), 15 sn | Ultra 61,85 FPS (p50 16 / p95 19 ms); Yüksek 61,88 FPS; Orta 30,45 FPS (45 sınırı 60 Hz ekranda 30'a iner); Düşük 30,45 FPS (p50 33 / p95 34 ms) |
| Otomatik kademe | Taze kurulum, ana ekranda bekleme, Ayarlar'daki "Şu an" satırı | Düşük → Orta → Yüksek'e tırmandı (dengeli modun tavanı), salınım yok. Yüksek'te etkileşim sırasında 61,92 FPS (p50 16 / p95 18 ms), boşta tasarım gereği 30 FPS |
| 3 dk kararlılık (Otomatik) | Ana ekran, sürekli sahne | Çökme/ANR yok; PSS ≈ 131 MB |
| Soğuk başlangıç (`am start -W -S`, 10 tekrar) | TotalTime | 1052, 1068, 1097, 1097, 1098, 1111, 1167, 1211, 1240, 2140 ms → p50 ≈ 1105 ms, p90 1240 ms, en kötü 2140 ms (hedef <2,5 sn; yalnızca emülatör) |
| Release (R8 + küçültme) çalışma zamanı | İmzasız release APK'nın geçici kopyası scratchpad'de yerel **debug** anahtarıyla imzalanıp kuruldu (kopya sonra silindi; `release/` içindeki dosya imzasız kaldı) | Açıldı (TotalTime 688 ms); tanıtım, oyunlar, Benim Evrenim, ayarlar çalıştı; yeniden başlatmada tercihler korundu; FATAL/serileştirme hatası yok. Release yalnızca HTTPS kabul ettiğinden sohbet bu yapıda yerel backend ile denenmedi |
| Bellek (açılıştan 20 sn sonra) | `dumpsys meminfo` | TOTAL PSS 132.485 KB, RSS 230.332 KB |

### Gerçek Groq ile uçtan uca test (2026-12-06)

Backend, kullanıcının Groq anahtarıyla yalnızca ortam değişkeninden (`backend/.env`, git'e girmez)
çalıştırıldı. Anahtarın gördüğü 11 modelden backend 3 sohbet modelini kullanılabilir buldu
(`Model list refreshed: 3 usable of 11 visible`). Rol ataması: Hızlı `openai/gpt-oss-20b`,
Derin ve yapısal `openai/gpt-oss-120b`, yedek `qwen/qwen3.8-27b`.

| Kontrol | Sonuç |
|---|---|
| `/v1/status` | `configured:true`, dört rol de `true`, ücretli yönlendirme kapalı |
| curl: Hızlı (akışsız) | HTTP 200, 0,69 sn, Türkçe yanıt |
| curl: Derin (akışsız) | HTTP 200, 0,45 sn, Türkçe yanıt |
| curl: SSE akışı | `meta` olayı sonra parça parça `delta` olayları; HTTP 200 |
| Emülatörde uygulama: soru gönder | Akışlı gerçek yanıt (üst akış 562 ms); sinematik geçiş sürerken metin okunabilir; kopyala/paylaş/kaydet ve 6 devam seçeneği göründü (ekran 18) |
| "Bunu göreve çevir" (yapısal çıktı) | `structured` rolü, gpt-oss-120b, 1,58 sn; şema doğrulamasından geçen 5 adımlı işaretlenebilir plan (ekran 19) |
| Log gizliliği | Backend logunda yalnızca rol/model/durum/süre var; prompt ve yanıt metni yok (içerik kelimeleriyle grep: 0 eşleşme) |

Gözlem: Testte bir akış yanıtı uydurma bir bilgi içerdi. Bu model davranışıdır; uygulamadaki
"yapay zekâ hata yapabilir" bilgilendirmesi bu yüzden var. Ücretsiz katman kotası/limitleri bu kısa
testte aşılmadı; 429 yolu birim testlerle doğrulandı, gerçek kotayla denenmedi.

### Emülatörde bulunup düzeltilen hatalar

| Hata | Düzeltme |
|---|---|
| `Accept: text/event-stream` isteğinde backend hataları 406 dönüyor, gerçek hata kodu kayboluyordu | Hata ve akışsız yanıtlar açıkça JSON `respondText`; regresyon testi eklendi |
| Otomatik kademe kare sınırı altında hiç yükselmiyordu (aralık hep bütçeye eşit) | `QualityGovernor.onWorkSample`: her 20 karede `glFinish` ile gerçek iş süresi ölçülür; yükseltme/düşürme bununla karar verir; 3 regresyon testi |
| Tanıtım başlığı koyu panelde siyah görünüyordu | Temada `LocalContentColor` varsayılanı |
| Gölge bölgesinde kahverengi pus | Analitik parıltı yakalanan ışınlarda sıfırlandı |
| Avatar parıltısında kare kutu kenarı | Kenar sönümlemesi |
| Kapı etiketi ekran kenarında kırpılıyordu | Konum sınırlandı, 2 satır izin |
| Ultra'da gökkuşağı yıldız saçakları ve disk moiresi | Kromatik sapma 0,0035 → 0,0012; filament gürültü frekansı düşürüldü |

### Ekran görüntüleri (`docs/screenshots/`, hepsi emülatördeki gerçek uygulamadan)

01–02 tanıtım, 03 ana ekran (son shader'lar, Otomatik/Yüksek), 04 yazarken, 05 anahtarsız backend hatası,
06–10 sinematik akış ve canlı plan, 11 evren haritası, 12 ayarlar, 13 Ultra, 14–16 oyunlar, 17 avatar editörü, **18–19 gerçek Groq yanıtı ve yapısal plan**.

**06–10 yerel sahte sağlayıcıyla alındı:** backend gerçek koduyla çalıştı ancak `GROQ_BASE_URL` yerel bir
OpenAI uyumlu test sunucusuna (`127.0.0.1:9099`, sabit metin akıtır) yönlendirildi. Bu görüntülerdeki
yanıt metni Groq modelinden **gelmemiştir**; amaç sahne ve arayüz akışını göstermektir.

## Açılış sineması (emülatör `efai36`, debug APK, Auto → Low kademe)

| Kontrol | Komut / yöntem | Sonuç |
|---|---|---|
| Birim testleri | `./gradlew test` | 107 test, 0 hata (`IntroSequenceTest` 7/7) |
| Lint | `./gradlew lintDebug` | 0 hata; 2 uyarı (targetSdk 36 < 37, `mipmap-anydpi-v26` — AAPT, PNG yedeği olmadığından `-v26` olmadan uyarlanabilir simgeyi kabul etmiyor) |
| FULL kare hızı | SurfaceFlinger timestats, `pm clear` sonrası soğuk açılış, 5 ölçüm | ort. 55,6–59,8 FPS, p50 16 ms, p95 18–22 ms; en kötü kare 86–134 ms (ilk kare/yüzey oluşumu) |
| SHORT kare hızı | aynı, ikinci açılış, 3 ölçüm | ort. 49,8–52,4 FPS, p50 16 ms, p95 26–38 ms (pencere 30 FPS ana ekran sınırına geçişi de içerir) |
| Soğuk başlangıç | `am start -W -S` | TotalTime 1184 ms |
| Bellek / CPU (giriş sonrası ana ekran) | `dumpsys meminfo`, `top` | TOTAL PSS 128 MB (Java 17 MB, Native 14 MB); CPU %4 |
| Görsel zaman çizelgesi | `screencap` 1,5 / 1,9 / 2,2 / 2,4 / 2,55 / 2,85 sn | Merceklenmiş kara delik → yaklaşma → gölge ekranı kaplar → karanlık → iris ana ekrana açılır. Beyaz flaş yok |
| Sonraki açılış | `pm clear` olmadan açılış | 0,9 sn kısa giriş, ardından ana ekran |
| Arka plandan dönüş | HOME → yeniden açma, 0,15 sn sonra görüntü | Giriş yok, ana ekran doğrudan |
| Azaltılmış hareket | `animator_duration_scale 0` | Kamera yolculuğu yok; 0,45 sn solma |
| Atla | giriş sırasında dokunma | ~1,15 sn'de ana ekran; dokunuş alttaki UI'ya geçmedi |
| Ses / sessiz mod | `dumpsys audio` olay günlüğü | Normal zil modunda `AudioTrack` (USAGE_GAME) açılışta oluşturuldu, ~3,07 sn sonra serbest bırakıldı. `SILENT` modda hiç oluşturulmadı. Emülatör `-no-audio` ile çalıştığı için ses kulakla dinlenmedi |

**Düzeltilenler:** (1) Low kademede (34 ışın adımı) uzak kamerada merceklenmiş arka disk görüntüsü
yırtık görünüyordu — uzak bölgede adım büyütüldü ve bütçesi biten, içe düşen ışınlar gölgeye sayıldı.
(2) Olay ufku sahnesinde kamera diskin içinde kaldığından alt yarıyı parlak bir plazma duvarı
kaplıyordu — son uzaklık 4,2 → 2,6, disk enerjisi ve pozlama ufukta düşürüldü, dalış ekran merkezine
hizalandı. (3) Giriş, Low kademenin 30 FPS sınırında oynuyordu — giriş süresince 60 FPS.

**Doğrulanamayanlar:** 90/120 Hz ekran, gerçek mobil GPU, düşük/orta/üst sınıf cihaz ayrımı, pil ve
GPU yükü ölçümü — fiziksel cihaz gerekir. Kod 90/120 Hz'de zaman tabanlıdır (kareye değil saate
bağlı), ancak bu ölçülmedi. Robolectric testleri arada bir yoğun paralel yük altında (lint + tüm
modüller) Windows'ta DataStore geçici dosya yeniden adlandırma ve zaman aşımı hatası verdi; tekrar
çalıştırmalarda (2/2) geçti.

## Canlı Vercel proxy (2026-12-06)

| Kontrol | Sonuç |
|---|---|
| `GET https://efai-proxy.vercel.app/v1/status` | `configured:true`, 4 rol açık, `paidRoutingEnabled:false` |
| `POST /v1/session` + akışlı `POST /v1/chat` (curl) | HTTP 200, ilk bayt 0,73 sn, toplam 0,86 sn; olaylar `meta → delta → done`, rol `fast` |
| Kimlik | "Ben EfAi, Ahmet Efe Erzurum tarafından geliştirilen…" (TR); EN ve DE sorularına aynı dilde doğru kimlik |
| Release APK (`-Pefai.backendUrl=https://efai-proxy.vercel.app`, R8 açık), emülatörde | Durum "Connected"; EN soruya EN akışlı yanıt, devam seçenekleri görünür |
| `:backend:test` | Geçti |
| Proxy `node --test` | **Çalıştırılmadı**: bu makinede Node kurulu değil; değişiklik canlı istekle doğrulandı |
| Doğal ses — `:backend:test` (6 yeni test: ses/ses seçimi, NOT_CONFIGURED, doğrulama, günlük karakter bütçesi, sağlayıcı hata eşlemesi, SSML kaçışı) | Geçti (backend toplam 44) |
| Doğal ses — tüm birim testleri (`testDebugUnitTest :backend:test :core:domain:test`) | 127 test, 0 hata |
| Doğal ses — canlı proxy 1.2.0 (`dpl_7GTYLQUJ3EMTELbfEryNyvHYMREK`) | `/v1/status` `speech:false` (anahtar henüz yok); `/v1/speech` jetonsuz → 401, geçersiz dil → 400, anahtarsız → 503 NOT_CONFIGURED; sohbet akışı çalışıyor |
| Doğal ses — canlı Azure (Azure for Students, F0, `swedencentral`) | `/v1/status` `speech:true`; `/v1/speech` TR cümle → 200 `audio/mpeg`, 31 KB, 1,1 sn |
| Doğal ses — telefon (8H9XXONZVGUODM65) | Yanıtta "Sesli oku" → uygulamanın MediaPlayer'ı `USAGE_MEDIA/CONTENT_TYPE_SPEECH`, 24 kHz (Azure MP3) ile `started`; telefon TTS'ine düşme logu yok. Sesin kulakla kalite değerlendirmesi kullanıcıda |
| Ses kataloğu — canlı proxy (`dpl_FYFAangYsRvPAfo5TjHrUatLvgoi`) | 14 sesin hepsi TR cümleyle 200 `audio/mpeg` (39–63 KB); HD sesler `swedencentral` F0'da çalışıyor |
| Ses kataloğu — testler (`test assembleDebug`) | 128 test, 0 hata; `catalogVoicesAreMultilingualAndMatchTheVercelProxy` Ktor/Vercel kataloğunu karşılaştırır |
| Ses kataloğu — telefon (8H9XXONZVGUODM65) | Ayarlar: Kadın/Erkek sekmeleri, eski ayar Ava HD'ye taşındı; Andrew HD'ye dokununca seçildi + örnek çaldı (durdur simgesi, 24 kHz MEDIA çıkışı). Tanıtım 4 adım, 3. adım "Sesini seç" çalışıyor |
| Yayın 0.1.0 — imza ve GitHub | Release APK: apksigner v2 doğrulandı (CN=Ahmet Efe Erzurum, `com.ahmetefe.efai` 0.1.0); AAB: META-INF/EFAI-UPL imzası var. GitHub Release v0.1.0 yayında, varlık SHA-256 değerleri yereldekiyle aynı. Release APK bu sürümde telefona kurulamadı (cihaz bağlı değildi); aynı kodun debug sürümü telefonda doğrulandı |

Not: emülatör testi için release APK'nin bir kopyası **debug anahtarıyla** imzalandı (yalnızca test). `release/` altındaki paketler imzasızdır; yayın imzası kullanıcı keystore'u ile yapılacak.

## Fiziksel cihaz: Xiaomi 2602DPT53G (Android 16, 1268×2756, USB) — 2026-12-06

| Kontrol | Sonuç |
|---|---|
| Release APK (proxy'ye bağlı, test imzalı) güncelleme kurulumu | Başarılı; mevcut veriler korundu |
| Ana ekran | "Bağlı" durumu, kara delik + 5 gezegen düzgün çiziliyor |
| Oyna › Mini Quiz (sohbetten üretilen) | Dokunuş çalışıyor: doğru cevap yeşil + "Doğru!", yanlış kırmızı + doğru şık yeşil, "İleri" sonraki soruya geçiyor |
| Hareketle bakış sensörü | `dumpsys sensorservice`: uygulama süreci game_rotvec'i 20 ms ile kaydediyor; ana ekrandan çıkınca kayıt siliniyor |
| Eğim hissi | Kullanıcı gözlemi bekleniyor (eğme fiziksel olarak test edilemedi) |
| İmzalı release APK (yükleme anahtarı) | Telefonda Dosyalar uygulamasıyla kuruldu (USB kurulumu MIUI'da "USB üzerinden yükle" kapalı olduğu için reddedildi); kurulu `base.apk` SHA-256 = `release/EfAi-0.1.0-release.apk`; açılış "Bağlı", Türkçe akışlı yanıt ve doğru kimlik |

Not: bu cihazda `uiautomator dump` sessizce eski dosyayı döndürüyor; inceleme ekran görüntüleriyle yapıldı.

## Açılış etkileşimi ve Markdown (emülatör `efai36`, debug APK, proxy'ye bağlı) — 2026-12-06

| Kontrol | Sonuç |
|---|---|
| Soğuk başlatmada uzun açılış | ✓ ~0,4 sn siyah → uzun dizi (~3,2 sn) → ana ekran (ekran görüntüsü serisi) |
| Erken tek dokunuş | ✓ kısa diziye geçti, ~1 sn içinde ana ekran; siyah flaş görülmedi |
| Tek parmakla sürükleme (`input swipe`) | ✓ açılış dondu, kamera eğimi değişti (disk kenardan görünüyor); UI gizli |
| 8 sn hareketsizlik | ✓ kendiliğinden ana ekrana geçti |
| 5 sn arka plan → dönüş | ✓ açılış yok |
| 32 sn arka plan → dönüş | ✓ uzun açılış oynadı |
| Pinch | **Test edilmedi** (adb tek parmak üretebiliyor); telefonda kullanıcı testi bekliyor |
| 4 sütunlu karşılaştırma yanıtı | ✓ satır kartları; başlıklar kalın, ham `|`/`**` yok |
| Canlı proxy, yeni prompt | ✓ karşılaştırma yanıtında HTML etiketi yok (model yine de 4 sütun üretebiliyor; istemci kartlarla gösteriyor) |
| Birim testleri | 116 test, 0 hata (`testDebugUnitTest :core:domain:test :backend:test`) |

FPS/kare süresi bu turda ölçülmedi.

## Mesajlaşma görünümü ve ses (emülatör `efai36`) — 2026-12-06

| Kontrol | Sonuç |
|---|---|
| Balonlar, saat, ✓✓, yazıyor noktaları, boşken mikrofon / yazınca gönder | ✓ ekran görüntüsü |
| Sesli oku | ✓ Google TTS bağlandı, okuma başladı (düğme "durdur" oldu) ve bitince sıfırlandı. Ses duyulmadı: emülatör `-no-audio` |
| Mikrofon | ✓ izin penceresi, "Dinliyorum…", sistem tanıyıcısı başladı (logcat `onStartListening`, en-US); sessizlikte kapandı. **Gerçek konuşmayla tanıma test edilmedi** (emülatörde mikrofon yok) |
| Birim testleri | 121 test, 0 hata (yeni `SpeechTest`: Markdown→konuşma metni, tablo cümleleri, parçalama, dil tahmini, ayar) |

## 0.2.0 turu: oyunlar, 3D stüdyo, Play görselleri — 2026-12-06

Ortam: emülatör `efai36` (Android 16, 1080×2400, `-gpu host`), debug APK, proxy `efai-proxy.vercel.app`.
Fiziksel cihaz bu turda bağlı değildi; aşağıdaki performans değerleri **emülatör + debug** değerleridir,
cihaz sonucu değildir.

**Testler** — `./gradlew --continue test :app:lintRelease`: 147 test, 0 hata (domain 78: ArcadeTest 14 ·
CharacterTest 5 · GamesTest 7 · sahne/metin/ses 52; backend 34; data 16; protocol 11; Robolectric kritik akış 8).
Yeni hub düzeni `gamesCanBeDisabledInSettingsAndPuzzleIsPlayable` testini kırdı (bulmaca kartı ekran
dışında kaldı); test kaydırarak bulacak şekilde güncellendi. Lint: 0 hata, 2 bilinen uyarı.
`assembleRelease`/`bundleRelease` imza parolası olmadan `validateSigningRelease`'de durur (beklenen;
`scripts/sign-release.ps1` parolayı kullanıcıdan alır).

**Elle doğrulananlar (emülatör):**
- Oyun merkezi: günlük görevler, 3 arcade + 3 klasik oyun; Foton Kanadı bitiş ekranı, Kuasar Yolu
  1. bölüm hareket/parça toplama, Ufuk Koşusu oynanış ve "Yeni kişisel rekor"; ilerleme DataStore'da kalıcı.
- 3D Stüdyo: mesh çizimi (astronot 10.984–12.160, robot 9.544 üçgen), sürükleyerek döndürme, robot
  türü, kaydet + küçük resim, uygulama yeniden açılınca kayıt duruyor, uzun basış → onay → silme
  (küçük resim dosyası da siliniyor), "Dosyaya kaydet" ile `Explorer 1.glb` (214.968 bayt).
- GLB yapısal kontrol (Python): glTF 2.0 başlık/JSON/BIN, 17 düğüm, 16 mesh, 8 malzeme, tüm accessor'lar
  sınır içinde, indeksler köşe sayısının altında, POSITION min/max var; üçgen sayısı ekrandakiyle aynı (9.544).
  Khronos glTF Validator çalıştırılamadı (paket kurulumu bu oturumda izinli değildi) — yapılmadı olarak işaretli.
- 6 dilde (tr/en/de/fr/es/ar) 6 ekran: hepsi yerelleştirilmiş, sohbet yanıtları canlı ve doğru dilde.
  Arapça RTL yerleşim doğru; bulunan hata: "354 / 1000" sayaçları ters → LTR yalıtımı ile düzeltildi,
  yeniden çekimle doğrulandı. Fransızca/İspanyolca stüdyo düğmesi kırpılması kısaltılarak düzeltildi.

**Performans (emülatör, debug, ölçüm sırasında Gradle de çalışıyordu):**

| Ölçüm | Değer |
|---|---|
| Soğuk açılış `am start -W` TotalTime (3 deneme) | 2088 / 1616 / 1458 ms |
| Bellek, ana ekran (TOTAL PSS) | 134,6 MB |
| Bellek, 3D stüdyo açıkken | 151,7 MB |
| Oyna hub'ı kaydırma, `gfxinfo` (616 kare) | %4,2 janky · p50 24 ms · p95 34 ms · p99 48 ms |
| GLB boyutu (astronot/robot) | ≈210 KB |

Stüdyo GL yüzeyinin FPS'i emülatörde `SurfaceFlinger --latency` ile okunamadı (kare zaman damgası dönmedi);
ölçülmedi olarak bırakıldı. Fiziksel cihazda profil başına FPS/ısı ölçümü hâlâ açık (bkz. `docs/TASKS.md`).

## Grafik turu: gezegen geçişi, 3D cisimler, bakış yönü, silme animasyonu — 2026-12-06

**Fiziksel cihaz:** Xiaomi 2602DPT53G (Android 16, 1268×2756), USB'den beslenirken, **debug APK**.
Ölçüm aracı: yalnızca `setprop log.tag.EfAiPerf DEBUG` ile açılan yerel logcat sayacı (her kare
`glFinish` ile CPU+GPU iş süresi; p50/p95 her 2 sn). Telemetri yok. Cihazda `GL_EXT_disjoint_timer_query`
yok, bu yüzden geçiş başına GPU süresi ablasyonla (geçişi kapatıp farkı ölçerek) bulundu.
Koşullar: ana ekran, IDLE_ORBIT, karakter görünür, her koşu 20 sn (uzun süreli/termal ölçüm **değil**).
Pil 42,7–44,1 °C, termal durum 0. Isı kayması aynı kodda ±3 ms oynatıyor; karşılaştırmalar art arda yapıldı.

| Durum (High, 912×1982) | iş p50 | iş p95 | FPS |
|---|---|---|---|
| Önce (gezegenler tam ekran shader'da), 43 °C | ~20,3 ms | ~23 ms | ~46 |
| Gezegenler ayrı instanced geçişte + opak disk arkası yıldız yok, 43,7 °C | 17,3 ms | 20,1 ms | ~54 |
| + gölgeye düşen ışınlarda erken çıkış, 44,1 °C | 16,3–16,8 ms | 18,9–19,2 ms | ~55 |

Ablasyon (önce, sıcak cihaz, High taban ~21 ms): ışın yürütme ≈10 ms, yıldız alanı ≈4 ms, gezegenler ≈5 ms
(tam ekran döngü). Ayrı geçişte gezegenler ölçüm gürültüsü içinde (≈0).
Ultra (1077×2340, 110 adım) bu cihazda 25–30 ms / 32–42 FPS: 60 FPS hedefini **karşılamıyor**; Auto
bu cihazda High seçiyor. Ultra elle seçilebilir kalıyor.

**Emülatörde elle doğrulananlar (`efai36`, debug):**
- Ana ekran: 5 bölüm gezegeni 3D konumlarında; uzak devler diskin ışığının altında, yakınlar arkadan
  aydınlanmış. TalkBack düğümleri gezegenlerin tam üstünde (`uiautomator` ile sınırlar doğrulandı).
- Sürükleyerek bakış: sağa dönünce yandaki uydu görünüyor; tam arkaya dönünce bölüm gezegenleri
  kamera arkasında kalıp kayboluyor; bırakınca ~6 sn sonra kara deliğe dönüyor. Kara delik ekrandan
  çıkınca ekran ortasında kalan hale (bulunan hata) düzeltildi: halka/hale artık projekte edilen
  delik konumunu izliyor.
- Soru → yaklaşma → solucan deliği (yanıt metni geçiş sırasında okunuyor) → yeni yörünge.
- Silme: kart kara deliğe çekiliyor, "Sohbet kara deliğe çekildi · Geri al" çıkıyor; geri alınmazsa
  6 sn sonra kalıcı siliniyor (iki deneme), Geri al'a basınca sohbet pencere dolduktan sonra da duruyor.
- **Testler:** domain + data + protocol + backend birim testleri geçiyor (yeni: `PortalLayoutTest` 3,
  `UndoWindowTest` 4). Robolectric kritik akış testleri (`CriticalFlowsTest`, 8 test) **kararsız**:
  bu değişiklikle 5 koşunun 1'i tamamen geçti, diğerlerinde her seferinde farklı 1–3 test zaman aşımına
  uğradı. Aynı testler değişiklik öncesi commit'te (9fd5f0d, ayrı worktree) 4 koşunun 3'ünde aynı
  biçimde düştü: kararsızlık bu değişiklikten önce de var. Bu turda bulunan gerçek iki sorun düzeltildi
  (renderer yokken sonsuz kare döngüsü → Compose hiç boşta kalmıyordu; gezegen adları semantik ağaçta
  bulunamıyordu). Kararsızlığın kök nedeni açık iş olarak `docs/TASKS.md`'de.
- Gezegen gölgelendirmesi gerçek cihazda **ekran görüntüsüyle henüz incelenmedi** (telefon o sırada
  kullanılıyordu; uygulama ön plana getirilmedi).

**Emülatör profil karşılaştırması (2026-12-07, `efai36`, 1080×2400, masaüstü GPU çevirisi — telefonu temsil etmez):**

| Profil (zorlanmış) | Render çözünürlüğü | Kare hızı sınırı | iş p50 (emülatör) |
|---|---|---|---|
| Ultra | 918×2040 | 60 | 3,2 ms |
| High | 777×1726 | 60 | — (60 FPS'te sabit) |
| Medium | 625×1391 | 30 | — (30 FPS'te sabit) |
| Low | 475×1055 | 30 | — (30 FPS'te sabit) |

Dört profil de aynı kompozisyonu koruyor (gölge, foton halkası, bükülmüş disk, gezegenler):
[`screenshots/20-tiers-emulator.jpg`](screenshots/20-tiers-emulator.jpg).
Silme akışı (animasyonlar 4× yavaşlatılarak yakalandı): menü → kart kara deliğe doğru çekilip
küçülüyor → boş liste + "Geri al" çubuğu: [`screenshots/21-delete-blackhole.jpg`](screenshots/21-delete-blackhole.jpg).

## 0.2.2 turu: yanıt bildirme, ek ücretsiz sağlayıcılar, KV deposu — 2026-12-07

| Kontrol | Sonuç |
|---|---|
| Release 0.2.2 imzası | `apksigner verify --print-certs EfAi-0.2.2-release.apk` → v2 imzalayan `CN=Ahmet Efe Erzurum, O=EfAi, C=TR`, sertifika SHA-256 `3501c0af…8e47ed00` (yükleme anahtarı). AAB: `keytool -printcert -jarfile` aynı sertifika. Dosya özetleri `release/SHA256SUMS.txt` |
| Canlı proxy (Vercel, `iad1`, commit `9878dd0`) | `/health` 200; `/v1/status` → `serverVersion 1.4.0`, `configured:true`, dört rol açık, `paidRoutingEnabled:false`, `reportsStoreSet:true`, `activeProviders:["groq"]` |
| Canlı `/v1/report` | Oturum belirteciyle `POST` → **200** `{"id":"b419cafb1b9a"}` (operatör testi kaydı); belirteçsiz 401; depo yokken 503 `NOT_CONFIGURED` (KV bağlanmadan önce görüldü) |
| KV deposu | Upstash Redis **Free** planı, `iad1`, Prod Pack kapalı; Vercel'e `KV_` önekiyle bağlı |
| Dağıtım notu | Git kaynaklı dağıtımda `projectSettings.rootDirectory = proxy-vercel` verilmezse depo kökü derlenip tüm yollar 404 döndü; kök dizinle yeniden dağıtılınca düzeldi |

## Yapılamayanlar (gerçek engeller)

| Gereken | Durum | Neden / gereken girdi |
|---|---|---|
| Mobil GPU'da (Adreno/Mali) shader derlemesi ve görsel inceleme | **Yapılmadı** | Yalnızca emülatörün masaüstü GPU çevirisinde doğrulandı; mobil sürücüler farklı davranabilir |
| Ultra/High/Medium/Low için gerçek cihaz FPS, GPU süresi, 10 dk termal test, pil | **Ölçülmedi** | Fiziksel cihaz gerekli. Emülatör değerleri gerçek telefonu temsil etmez |
| Gerçek cihazda soğuk başlangıç, ilk 3D kare (<4 sn hedef), dokunma p95 | **Ölçülmedi** | Cihaz gerekli (emülatör soğuk başlangıcı yukarıda) |
| TalkBack, büyük yazı, kesik, tablet düzeni | **Elle test edilmedi** | Klavye açılışı emülatörde görüldü (04); geri kalanı cihaz gerektirir. Kodda içerik açıklamaları, ≥48dp hedefler, 2D menü, inset yönetimi var |
| Android cihaz üzerinde enstrümantasyon testleri | **Yapılmadı** | Cihaz gerekli; kritik akışlar bunun yerine Robolectric'te çalıştırıldı |

## Ölçüm planı (cihaz geldiğinde)

1. `adb install release/EfAi-0.1.0-debug.apk`; backend'i `10.0.2.2:8080` veya LAN adresinde çalıştır.
2. Ayarlar › Grafik'te her profil için 2 dk idle + 5 soru akışı; `adb shell dumpsys gfxinfo com.ahmetefe.efai.debug framestats`
   ve Perfetto izi (`android-profiler` becerisi) ile kare süresi p50/p95, GPU süresi.
3. 10 dk sürekli sahnede `adb shell dumpsys thermalservice` ve FPS; Auto'nun düşüş/yükselişini kaydet.
4. Soğuk başlangıç: `adb shell am start -W -S com.ahmetefe.efai.debug/app.efai.MainActivity` (TotalTime), 10 tekrar p50/p95.
5. Sonuçları cihaz modeli, Android sürümü, ekran yenileme hızı ile bu tabloya ekle.

## 0.2.3 turu: kara delik merkezi ve oyun akıcılığı — 2026-12-07

| Kontrol | Komut / ortam | Sonuç |
|---|---|---|
| Birim testleri | `./gradlew testDebugUnitTest :core:domain:test` | Hepsi geçti. `avatarEditorChangesApplyImmediately` bir kez 5 sn zaman aşımına düştü; değişmeyen ekran, `--rerun-tasks` ile iki tekrarda geçti (zamanlama kaynaklı dalgalanma). |
| Yeni testler | `ArcadeTest`: `runnerRenderDistanceAdvancesEvenlyAt90And144Hz`, `gliderRenderShiftAdvancesEvenlyAt90Hz` | Geçti. Ham tik ilerlemesi 90/144 Hz'de düzensiz (test önkoşulu); çizilen ilerleme kareler arasında %5'ten az sapıyor. |
| Lint | `./gradlew :app:lintDebug` | 0 hata. |
| Kara delik gölgesi | Emülatör `efai36` (1080×2400, 60 Hz, Low profil), görünüm sürüklenip delik ekran kenarına getirildi | Önce: gölge kenarındaki mercek bandında toz ve yıldız noktaları. Sonra: merkez ve bant karanlık. |
| Oyun kare istatistiği | `dumpsys gfxinfo`, Ufuk Koşusu ~12 sn, aynı girdiler | 0.2.2: %0,56 takılan kare; 0.2.3: %1,6. İkisi de gürültü seviyesinde. Emülatör 60 Hz olduğu ve gfxinfo GL yüzeyini ölçmediği için 90/144 Hz titremesini burada göstermek mümkün değil; gerçek cihaz doğrulaması bekliyor. |
| İmza | `apksigner verify --print-certs` | v2, sertifika SHA-256 `3501c0af…8e47ed00` (Play'e yüklenen upload anahtarıyla aynı). |
| Güncelleme kurulumu | `adb install -r EfAi-0.2.3-release.apk` 0.2.2 üzerine | Başarılı, versionName 0.2.3, versionCode 5. |
