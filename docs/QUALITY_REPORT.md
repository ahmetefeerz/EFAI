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

## 0.2.4 turu: Kütleçekim Sapanı, beklerken oyna — 2026-12-07

Brief (AAA kara delik deneyimi) depoyla karşılaştırıldı. Gezegenli 3D sahne ve kamera arkasındakilerin
gizlenmesi (D26), soru → yaklaşma → solucan deliği → yeni yörünge durum makinesi (D9), geri alınabilir
"kara deliğe çekilme" silmesi, aynı renderer'la açılış sineması (D15/D17) ve Ultra/High/Medium/Low +
Otomatik profiller zaten vardı; bu turda yeniden yazılmadı. Eklenenler: yeni yörünge oyunu ve
yanıt beklerken oyun akışı.

| Kontrol | Komut / ortam | Sonuç |
|---|---|---|
| Birim testleri | `./gradlew testDebugUnitTest :core:domain:test` | 170 test. İlk koşuda 2 hata: `reflexGameStartsOffline` (yeni oyun kartı Foton Yakala'yı listede aşağı itti; test, bulmaca testindeki gibi kaydırarak bulacak şekilde düzeltildi) ve `serverErrorIsShownHonestlyWithRetry` (15 sn zaman aşımı; değişmeyen akış). Düzeltmeden sonra `CriticalFlowsTest` üç ayrı koşuda (ikisi `--rerun-tasks`) 8/8 geçti. |
| Yeni testler | `SlingshotTest` (6), `SlingshotStarsTest` (2) | Geçti. Her bölüm oyunla aynı fizikle çözülebiliyor ve 3 yıldızlık atışı var; bulunan atış 60/90/144 Hz kare akışında da kazanıyor; önizleme gerçek yolla 1e-4 içinde örtüşüyor; ilk bölümde hedefe düz atış kazanmıyor. |
| Zorluk | Nişan ızgarası taraması (37 güç × 180 açı) | Kazanan nişan oranı bölüm başına %0,9–2,7. |
| Lint | `./gradlew :app:lintDebug` | 0 hata. |
| Oyun ekranı | Emülatör `efai36` (1080×2400, 60 Hz) | Bölüm 1 açıldı; sürükleyip bırakma ile atış yapıldı; sonda kara deliğe düştü, gelgit uzaması oynadı, "Tekrar dene" göründü. Mesaj başta hedef işaretin üstüne biniyordu, alta taşındı. |
| Beklerken oyna | Emülatör, gerçek sunucu (Vercel proxy, Groq) | Uzun soru gönderildi → "Beklerken oyna" → Oyna ekranında "Yanıtın hazır · Aç" çıktı → dokununca aynı sohbet açıldı (kopya açılmadı), geri tuşu Konuş ekranına döndü. |
| Ölçülemeyen | — | Fiziksel cihaz yok: 90/120/144 Hz akıcılık, GPU/ısı ve uzun oturum ölçümleri hâlâ yapılmadı (bkz. "Ölçüm planı"). |

## Üretim öncesi denetim: oyun akıcılığı, açılış, skill yönetişimi — 2026-12-07

**Ortam ve sınırlar:** Ölçümler yalnızca emülatörde alındı (`efai36`, Android 16, 1080×2400, 60 Hz, Windows
konağı GPU'su). Gerçek cihaz değil; 90/120 Hz, termal ve pil davranışı **doğrulanmadı**. Ölçümler `benchmark`
derleme türüyle (R8, profillenebilir) yapıldı.

**Başlangıç durumu:** `main`, HEAD `ec91246`; 0.2.4 işi commit'lenmemiş olarak korundu.

**Skiller: ENGELLİ.** Makinede Node.js ve npm yok (`node`, `npm`, `npx` bulunamadı). `npx skiller@latest init`
ve `apply --dry-run` çalıştırılamadı. Mevcut durum: depoda `.claude/skills/efai-blackhole-cinematics/SKILL.md`
var; `.agents/`, `AGENTS.md` ve skill kilit dosyası yok. Node 18+ kurulunca bu iki komutla devam edilebilir.

**Oyunlar, `dumpsys gfxinfo` (her oyun ~20 sn aktif oynanış):**

| Oyun | Kare | Janky | p50 | p90 | p95 | p99 |
|---|---|---|---|---|---|---|
| Foton Kanadı | 1222 | %0,82 | 17 ms | 20 ms | 21 ms | 27 ms |
| Ufuk Koşusu | 1522 | %0,85 | 17 ms | 20 ms | 21 ms | 23 ms |
| Kuasar Yolu | 1332 | %0,23 | 19 ms | 21 ms | 22 ms | 26 ms |
| Kütleçekim Sapanı (bölüm 1) | 2747 | %0,55 | 5 ms | 17 ms | 17 ms | 18 ms |
| Foton Yakala | 184 | %1,63 | 8 ms | 18 ms | — | — |
| Yıldız Söndür | 701 | %0,71 | 17 ms | 18 ms | — | — |

Boşta 10 sn: bulmaca 0 kare, oyun merkezi 0 kare (gereksiz çizim yok). Ana ekran boşta 301 kare, p50 6 ms,
p95 18 ms. Yeni "janky" ölçütü %36 gösteriyor, eski ölçüt %0. Gezegen etiketleri sahneyi izlediği için her
karede çizim var; kare süreleri bütçe içinde. Emülatörde bunun kare kaçırma mı yoksa zamanlama ölçütü mü
olduğu ayrılamadı (**gerçek cihazda bakılmalı**).

**Kök neden analizi (atrace 15 sn, Foton Kanadı ve Kuasar Yolu):**
- Ana iş parçacığı: `Choreographer#doFrame` p50 5,4 ve 6,3 ms. Compose yeniden oluşturma 15 sn'de yalnızca
  4 kez oldu, yani kare başına yeniden oluşturma yok.
- GC: 15 sn'de 0–1 arka plan GC. Kare başına bellek ayırma kaynaklı takılma görülmedi.
- RenderThread: `DrawFrames` p50 15–17 ms; bunun ~10–12 ms'si `dequeueBuffer` beklemesi. Emülatörde darboğaz
  konak GPU'su ve tampon kuyruğu, uygulama kodu değil.
- Oyun sırasında GLThread etkinliği 0: 3D sahne gerçekten duruyor (0.2.3 düzeltmesi doğrulandı).
- ~~Kuasar Yolu'nda bir kez 624 ms'lik kare: emülatör GPU takılması.~~ **Düzeltme (2026-12-10):** bu yorum
  yanlıştı. O iz yalnızca ~3,6 sn tutuyordu; CPU2/3 tamponları tam o karede bitiyordu. 624 ms bir iz kesilme
  artefaktı. Tam kapsamlı yeni izde böyle bir kare yok (aşağıdaki bölüm). Yukarıdaki tablodaki "p50 17 ms"
  değerleri de çoğunlukla `dequeueBuffer` geri basıncı; uygulamanın iş süresi değil.
- **Sonuç:** Emülatörde uygulama kaynaklı takılma bulunmadı. Kullanıcının gerçek cihazda gördüğü titremenin
  en olası nedeni, 0.2.3'te giderilen 90/120 Hz'de düzensiz fizik adımıydı (ara değerle çizim). Bu, 0.2.3
  cihazda denenene kadar **doğrulanmadı**.

**Açılıştaki koyu kuşak (kullanıcı bildirimi):** Açılış kareleri yakalandı; merkezin üstünde dikey piksel
profili alındı (x=540).
- Önce: gölge kenarının hemen dışında 50 piksel boyunca ~(15,30,22) koyu-yeşil, ardından sert biçimde (0,0,0).
- Neden: Low kademenin analitik parıltısı gölge kenarında tepe yapıyor ve gölge içinde sıfıra iniyordu.
- Düzeltme: parıltı b ≥ 1,15·b_c'den başlıyor; b_c'de ince foton halkası var, önündeki disk (1−α)⁴ ile
  gizliyor.
- Sonra: bant ~(6,6,6) temiz koyu, kenarda halka var; halka ön diskin üstünde görünmüyor. Ekran görüntüleriyle
  karşılaştırıldı.
- Bloom'lu kademelerde (Medium/High/Ultra) değişiklik yalnızca foton halkası; bu kademelerin görüntüsü bu
  turda **gözle doğrulanmadı**.

**Yaşam döngüsü:** Uygulama 3 kez arka plana alınıp geri getirildi. Çökme yok, sahne geri geldi, logcat'te
GL hatası yok.

**Kod değişiklikleri:** Kök ve sohbet ekranında sahne durumu `derivedStateOf` ile daraltıldı. "Beklerken oyna"
ayarı akışı `remember` içine alındı; önceden her yeniden oluşturmada yeni akış kuruluyordu.

**Doğrulama:** `testDebugUnitTest`, `:backend:test`, `lintDebug`, `:app:assembleBenchmark`, `:app:assembleDebug`
başarılı; 170 test, 0 hata.
- İlk koşuda `CriticalFlowsTest` bir kez DataStore geçici dosyasını yeniden adlandıramadı (Windows dosya
  kilidi). Ardından 3 koşu temiz geçti.
- Bu turda imzalı APK/AAB üretilmedi, Play'e yüklenmedi.

**Doğrulanmadı:** gerçek cihaz kare süreleri, 90/120 Hz, 10 dk termal, dört grafik profilinin cihazda ölçümü,
sohbet ve Groq hata yolları, silme/geri alma, TalkBack. Bu turda yalnızca birim ve Robolectric testleri
kapsadı; elle uçtan uca denenmedi.

## İkinci geçiş: ham iz doğrulaması, Ufuk Koşusu düzeltmesi, kod kopyalama — 2026-12-07 → 2026-12-10

**Ortam:** emülatör `efai36` (Android 16, 1080×2400, **yalnız 60 Hz**, 4 vCPU, Windows konak GPU'su),
`benchmark` derlemesi (`com.ahmetefe.efai.bench`, R8, profillenebilir), grafik profili Auto (ölçümler sırasında
Low/Medium). Girdi `adb shell input` ile verildi. **Fiziksel cihaz bağlı değildi**; aşağıdaki her sayı emülatör
sayısıdır. Ham veriler: `build/perf-audit-2026-12-07/` (gfxinfo, atrace `.txt.gz`, ekran görüntüleri, betikler;
`build/` git'e girmez).

**Tanımlar.**
- *Kare bütçesi:* 60 Hz = 16,67 ms, 90 Hz = 11,1 ms, 120 Hz = 8,33 ms.
- *Yeni jank* (`dumpsys gfxinfo` "Janky frames"): karenin bitişi FrameDeadline'ı geçti.
- *Eski jank* (legacy): vsync kaçırma sayımı. `input` ile verilen dokunuşlar "High input latency" olarak bunu
  şişiriyor, bu yüzden oyunlarda anlamsız.
- *İş süresi:* framestats'ta bitiş − amaçlanan başlangıç − `dequeueBuffer` beklemesi (son 120 kare). gfxinfo
  kare süresi 60 fps kilidinde normal olan tampon bekleme süresini de içeriyor; iş süresi bunu çıkarıyor.

**1. Kuasar Yolu 623/624 ms karesi — kök neden: iz artefaktı.** Eski `plat_atrace` yalnızca ~3,6 sn tutuyordu;
CPU2/3 tamponları 2656,34'te, tam o karede bitiyordu. Yeni iz `-b 32768` ile 12 sn tam kapsamlı (bölüm
başlangıcı dahil):

| İş parçacığı / dilim | n | p50 | p95 | p99 | maks |
|---|---|---|---|---|---|
| Ana `Choreographer#doFrame` | 1085 | 2,8 ms | 8,4 ms | 10,5 ms | 36,7 ms |
| RenderThread `DrawFrames` | — | 16,4 ms | 18,3 ms | — | 37,4 ms |
| RenderThread `dequeueBuffer` | — | 12,0 ms | — | — | — |

12 sn'de 2 GC; GLThread etkinliği 0 (oyunda 3D sahne duruyor); gerçek `Compose:recompose` 17 kez.

**2. Foton Kanadı "p50 17 / p95 21 ms".** Bu gfxinfo kare süresi, `dequeueBuffer` geri basıncını içeriyor. İş
süresi p50 8,8–9,8 / p95 11,5–11,9 / maks 14,5 ms: 60 Hz bütçesinin içinde. 90 Hz'de (11,1 ms) p95 sınırda,
120 Hz'de (8,33 ms) p50 aşılıyor. **Gerçek cihazda 90/120 Hz ölçülmedi.**

**3. Ana ekran boşta: 307 kare, %36–46 yeni jank / %0 eski jank.** 10 sn'de 303 kare (sahne bilinçli olarak
30 fps). Yeni jank 140 (%46), eski 0, kaçan vsync 0. Geç karelerin hepsi "Slow issue draw". Framestats: uygulama
issue 1,5 ms, swap sonrası GPU 15 ms'ye kadar, dequeue ~0. Gezegen etiketleri 30 fps GL iş parçacığını izliyor;
kareler 1/2/3 vsync aralıkla geliyor ve konak GPU'su kareyi FrameDeadline'dan geç bitiriyor. Görülebilir kare
kaçırma yok (vsync kaçırma 0). Etiket temposunu sahneye sabitlemek ayrı bir iyileştirme (sıradaki işler).

**4. Bulmaca: dokunuşsuz taban ve kontrollü dokunuşlar.** Dokunmadan 10 sn: 0 kare (×2). 8 dokunuş/10 sn:
425 ve 424 kare, %1,88 / %1,89 yeni jank (dokunuş başına 1 geç kare). Geç karelerde UI 0,7–1,9 ms, issue
1,3–4 ms, swap→bitiş 11–14 ms: konak GPU'su, uygulama kodu değil.

**5. Altı oyun, gfxinfo framestats (2 tekrar).**

| Oyun | Tekrar | Kare / süre | fps | Yeni jank | Maks | İş süresi p50/p95/maks |
|---|---|---|---|---|---|---|
| Foton Kanadı | r1 | 568 / 9 sn | 60,6 | 1 (%0,18) | 30 ms | 9,8 / 11,9 / 13,1 |
| Foton Kanadı | r2 | 565 / 9 sn | 60,6 | 0 | 31 ms | 8,8 / 11,5 / 14,5 |
| Kuasar Yolu | r1 | 554 / 9 sn | 59,7 | 1 (%0,18) | 48 ms | 9,3 / 11,3 / 15,9 |
| Kuasar Yolu | r2 | 556 / 9 sn | 59,7 | 2 (%0,36) | 48 ms | 13,6 / 16,6 / 20,9 |
| Kütleçekim Sapanı | r1 | 795 / 13 sn | 59,7 | 2 (%0,25) | 19 ms | — |
| Kütleçekim Sapanı | r2 | 796 / 13 sn | 59,7 | 4 (%0,50) | 31 ms | — |
| Foton Yakala (refleks) | r1 | 567 / 9 sn | 59,7 | 2 (%0,35) | 19 ms | — |
| Foton Yakala (refleks) | r2 | 577 / 10 sn | 59,6 | 4 (%0,69) | 34 ms | — |
| Yıldız Söndür (bulmaca, 8 dokunuş) | r1/r2 | 425 / 424, 10 sn | 41,4 | 8 (%1,9) | 19 ms | — |
| Ufuk Koşusu — önce | r3/r4 | 780 / 771, 15 sn | 50,8 | 9 (%1,15) / 14 (%1,82) | 350 ms | p95 ~35 |
| Ufuk Koşusu — sonra | r1/r2 | 687 / 676, 15 sn | 45,7 | 6 (%0,87) / 12 (%1,78) | 65 ms / tek ≥550 ms | p95 18,9 / 18,1 |
| Ufuk Koşusu — sonra, AOT `speed` | r1/r2 | — | — | 6 (%0,87) / 6 (%0,87) | 42 / 48 ms | p95 18,6 / 18,4 |

Ufuk Koşusu'nda fps farkı senaryo zamanlamasından (yeniden başlatma ekranında çizim yok). Karşılaştırma için
iş süresi ve iz verisi esas.

**6. Ufuk Koşusu darboğazı ve düzeltme.** Önceki izde `doFrame` p50 12,4 / p95 27,4 / p99 38,6 / maks 52,8 ms,
15 sn'de 4 GC; her karede yeni `Brush`, `Path` ve sıralama listeleri ayrılıyordu. `RunnerDrawCache`
(`feature/games/.../RunnerScreen.kt`): fırçalar bölge/boyut/renk değişince yeniden kuruluyor, `Path`'ler
`rewind()` ile yeniden kullanılıyor, derinlik sırası ayırma yapmadan diziyle tutuluyor. Sonra: `doFrame` p50
11,9 / p95 15,0 / p99 21,0 / maks 33,2 ms; `DrawFrames` p95 19,4 / p99 27,6 ms; GC 4 → 1. Görüntü ekran
görüntüsüyle karşılaştırıldı (`screens/runnerFIX_play.png`).
- Kalan uzun kare (32 sn izde 115 ms): RenderThread 113 ms `dequeueBuffer`'da bekledi, CPU'lar boştaydı; aynı
  anda JIT iş parçacığı 114 ms çalıştı ve HwcPresentDisplay vsync başına ~9 ms sürdü. Emülatör kompozitörü ve
  JIT. AOT (`cmd package compile -m speed`) ile maks 42/48 ms'ye indi. Depoda Baseline Profile yok;
  eklenmesi önerilir (sıradaki işler).

**7. Oyun sırasında "canlı sahne".** Oyunlar opak ve `SceneFocus.COVERED` ayarlıyor; sahne görünmüyor ve
GLThread 0. Görünmeyen sahneyi çizmek yalnızca pil ve ısı harcar. Mevcut davranış (duraklat) korundu.

**8. Grafik profilleri (emülatör ekran görüntüleri).** `build/profiles_ultra_high_medium_low.png`. Dördünde de
gölge, foton halkası ve diskin deliğin üstünden/altından geçen görüntüsü var; x=540, y=760/800 pikseli dördünde de
(0,0,0). Medium/Low'da mercek yayında basamaklı kenar var: render ölçeği 0,58/0,44. Önce/sonra koyu kuşak:
`build/blackhole_top_before_after.png`. Renderer durum satırı tüm profillerde "~29 FPS" gösteriyor çünkü ayarlar
açıkken okundu; bu bir ölçüm değil.

**9. Sohbet hata akışı (emülatör, sunucusuz `benchmark`).** Hata hemen görünüyor, "Tekrar dene" var, sahne
sakin. Yaklaşma/solucan deliği/yanıt yörüngesi bu turda gözle **doğrulanmadı** (sunucu gerekiyor).

**10. DataStore test kararsızlığı.** İzole tekrar: 0/300 (6 düzenlemeli 150 koşu %TEMP%'te, 150 `build/tmp`'de).
Tam koşular (`testDebugUnitTest lintDebug --rerun-tasks`): 3 koşudan 1'inde `:app:testDebugUnitTest` 1 test
hatası verdi; rapor sonraki koşuyla üzerine yazıldığı için hangi test olduğu kaydedilemedi. Ardından
`:app:testDebugUnitTest --rerun-tasks` 4 koşu: 4/4 geçti (5. ve 6. koşu benim yarım kalan düzenlememin derleme
hatasıyla düştü; test hatası değil). Kök neden **kanıtlanmadı**; fikstür değiştirilmedi.

**11. Kod blokları ve kopyalama (bu turun kullanıcıya görünen ana işi).** Önce: kod bloklarında kopyala düğmesi
yoktu (yalnızca tüm mesajı ham Markdown olarak kopyalama). Listeye girintili fence'ler girintiyle kopyalanıyordu,
dört ters tırnaklı bir bloğun içindeki üç ters tırnaklı satırlar bloğu erken kapatıyordu, son satırdaki boşluklar siliniyordu,
bağlantılar düz metindi. Pano yazımı başarısız olsa da "Kopyalandı" deniyordu.
- `Markdown.parse`: CommonMark'a yakın fence kuralları. Açılıştan uzun veya eşit, bilgi dizesi olmayan aynı
  karakterli satır kapatır; `~~~` destekleniyor; yalnızca fence'in kendi girintisi çıkarılıyor; içerik başka
  değişmiyor (sekme, sondaki boşluk, boş satır, Unicode).
- `RichText` kod bloğu: dil etiketi ve "Kodu kopyala" düğmesi seçilebilir metnin dışında bir başlıkta. Düğme
  yalnızca kodu kopyalıyor ve 2 sn "Kod kopyalandı" / "Kopyalanamadı" gösteriyor (TalkBack canlı bölge).
  120 satırdan uzun bloklarda önce önizleme var, kopyalama her zaman tamamını alıyor.
- `copyPlainText`: panoya yazıp geri okuyor. Farklı veya eksikse başarısız sayıyor. Mesaj kopyalama da bunu
  kullanıyor.
- Bağlantılar: `[etiket](https://…)` ve çıplak http(s) adresleri dokununca açılan bağlantı oluyor; diğer
  şemalar düz metin.
- Son tamamlanan metin yanıtı için "Yeniden üret" düğmesi eklendi. Nesneye dönüşmüş yanıtlarda yok.
- Testler: `MarkdownTest` (+5), `ChatRepositoryTest.regenerateReplacesOnlyAFinishedTextAnswerWhenAsked`,
  `CriticalFlowsTest.codeBlockCopyIsVerbatim`. Robolectric'te iki bloklu yanıtta düğmeye basılıyor; panodaki
  metnin bloğun içeriğiyle birebir aynı olduğu doğrulanıyor.
- Emülatörde gerçek yanıtla (debug derlemesi, Vercel proxy'si, Fast): kod bloğu dil etiketi ve "Copy code"
  düğmesiyle çiziliyor, uzun satır yatay kayıyor. Düğmeye basınca "Code copied" görünüyor; Android'in pano
  önizlemesi `fun reverseString(input: String): String {` ile başlıyor, fence ve etiket yok.
  `build/perf-audit-2026-12-07/screens/codeblock_chat.png`, `codeblock_copied.png`.

**Son doğrulama (2026-12-10, son düzenlemelerden sonra):**
- `testDebugUnitTest :backend:test lintDebug :app:assembleDebug :app:assembleBenchmark` çıkış kodu 0.
- `--rerun-tasks` ile testler ve `:core:domain:test :shared:protocol:test --rerun`: **177 test, 0 hata** (app 9,
  backend 41, core:data 17, core:domain 99, protocol 11).
- APK'lar: `app/build/outputs/apk/debug/app-debug.apk` (debug imzalı),
  `app/build/outputs/apk/benchmark/app-benchmark.apk` (debug imzalı, profillenebilir). İmzalı sürüm APK/AAB
  **üretilmedi**; commit, push ve yayın yapılmadı.

**Fiziksel cihaz test matrisi (yapılmadı; cihaz gerekiyor):**

| Ekran Hz | Profil | Senaryo | Süre | Ölçüm |
|---|---|---|---|---|
| 60 / 90 / 120 | Low, Medium, High, Ultra | ana ekran boşta, soru → solucan deliği → yanıt | 60 sn × 3 | `dumpsys gfxinfo <paket> framestats` |
| 60 / 90 / 120 | Auto | altı oyunun her biri | 30 sn × 2 | framestats + `atrace -b 32768 -t 15 gfx view sched freq` |
| en yüksek Hz | Ultra, sonra Auto | ana ekran + sohbet döngüsü | 10 dk | `dumpsys thermalservice`, `dumpsys battery`, kare süresi eğilimi |
| — | Auto | arka plan/ön plan ×5, ekran döndürme, TalkBack ile kod kopyalama | — | logcat GL hatası, çökme |

## Üçüncü geçiş: Skiller, sinematik akış, Low/Medium kenar yumuşatma, Baseline Profile — 2026-12-10

**Ortam:** Emülatör `efai36` (Android 16, 60 Hz). Fiziksel cihaz yok; tüm sayılar emülatör sayısı.

**Skiller.** Node.js 26.15.0 (winget `OpenJS.NodeJS.LTS`, hash doğrulandı) ve npm 11.21.3 kuruldu.
- `skiller@0.11.1` (udecode, MIT) paket bilgisi kontrol edildi. `init`, `AGENTS.md` ve `.agents/skiller.toml`
  oluşturdu. `AGENTS.md` proje kurallarıyla dolduruldu; ajanlar `claude-code` ve `codex` ile sınırlandı.
- `apply --dry-run`, `.claude/skills`'i `.gitignore`'a ekleyecekti. `apply --no-gitignore` ise skill
  klasörlerini sembolik bağlantıya çevirdi ve SKILL.md ön bilgisini yeniden yazdı.
- Orijinaller kaynaklarından geri yüklendi: `efai-ascension` 8a76265d…, `efai-blackhole-cinematics`
  6ba06b4f…, ikisi de doğrulandı. `apply` çıktısı tutulmadı (D32).

**Sinematik sohbet akışı (debug derlemesi, gerçek proxy, Fast).** Gönderimden sonraki 14 kare yakalandı:
`build/perf-audit-2026-12-07/screens/flow/flow_sheet.png`.
- Boşta yörünge.
- Yaklaşma: kamera deliğe dalıyor.
- Solucan deliği: radyal ışık izleri.
- Yanıt: yeni yörünge, disk farklı açıda.

Yanıt metni tünel sürerken de okunuyor; "Geçişi atla" ve "Beklerken oyna" görünüyor; durdur düğmesi
yanıt bitince mikrofona dönüyor. Akış takılmadan tamamlandı.

**Low/Medium kenar yumuşatma (D34).** Önce/sonra, aynı derleme ve sahne:
- Low'un mercek yayındaki taramalı moiré ve basamaklı kenar giderildi. Foton halkası en az bir piksel
  genişliğinde.
- Dört profil aynı kompozisyonu koruyor: gölge, halka, diskin üstten ve alttan görüntüsü, alt yay.
- Görüntüler `build/perf-audit-2026-12-07/screens/aa/` (`aa_zoom_low2.png`, `final_profiles.png`).
- Ek GPU maliyeti yok (aynı tek doku okuması); kare süresi ayrıca ölçülmedi.

**Ana ekran etiket temposu.** Etiketler yalnızca GL iş parçacığı yeni bir izdüşüm yayınlayınca yeniden
çiziliyor (30 fps). Emülatördeki "yeni jank" ölçütü konak GPU'sunun bu çizimleri geç bitirmesinden geliyor;
kaçan vsync 0. Uygulamada görünür bir kusur bulunmadı; kod değiştirilmedi. Gerçek cihazda bakılmalı.

**Baseline Profile (D33).** `:app:generateReleaseBaselineProfile` emülatörde çalıştı.
- 28 016 kural; altı oyunun ekranlarını ve ana sahneyi kapsıyor (RunnerScreen 106, SlingshotScreen 137,
  GamesScreens 273, HomeScreen 225 kural).
- Sohbet ekranı kapsanmadı: üretici Compose metin alanına yazamadı.
- APK'da `assets/dexopt/baseline.prof` (11,7 KB).
- Soğuk açılış (`am start -W`, 5 tekrar): profilsiz (JIT) 520/531/547/486/489 ms, profilli 502/519/502/511/466 ms.
  Ortanca 520 → 502 ms (~%3).
- Ufuk Koşusu (14 sn, aynı senaryo): en uzun kare 30 ms profilsiz, 29 ms profilli. Önceki 115 ms'lik JIT
  karesi bu koşuda iki derlemede de oluşmadı; oyun içi fark ölçülemedi. Profilli derlemenin ilk koşusu
  geçersiz (ilk açılış tanıtımı gezinmeyi engelledi).
- Emülatörün hızlı konak CPU'sunda kazanç küçük; gerçek telefonda ölçülmedi.

**Test kararsızlığı: kök neden bulundu ve giderildi.** Tam koşuda yeniden oluştu, bu sefer rapor korundu.
- Test: `CriticalFlowsTest.avatarEditorChangesApplyImmediately`.
- Hata: DataStore'un atomik yeniden adlandırması (`…preferences_pb.tmp` → `…preferences_pb`, %TEMP%) içinde
  `java.nio.file.AccessDeniedException`. Editör art arda yazıyor; Windows, hedef dosya başka bir süreç
  tarafından (örneğin antivirüs taraması) açık tutulurken üzerine yeniden adlandırmaya izin vermiyor.
  Android'deki rename bu duruma düşmüyor; yalnızca test ortamı sorunu.
- Düzeltme: test uygulaması DataStore'u Okio `FakeFileSystem` (bellek içi) üzerinde kuruyor. Disk ve
  antivirüs devreden çıkıyor; DataStore kodu aynı kalıyor.
- Ayrıca başarısız birim testleri artık adlarını ve tam yığın izini derleme günlüğüne yazıyor.
- Doğrulama: `:app:testDebugUnitTest --rerun` art arda 6 koşu, 6/6 temiz. Ardından tam koşu (`--rerun-tasks`):
  `testDebugUnitTest :core:domain:test :shared:protocol:test :backend:test lintDebug :app:assembleDebug
  :app:assembleBenchmark` çıkış 0. **177 test, 0 hata**: app 9, backend 41, core:data 17, core:domain 99,
  protocol 11.

## Keşif modu ve sohbet gezegenleri (0.3.0) — 2026-12-10

**Otomatik kontroller.** `testDebugUnitTest :core:domain:test :shared:protocol:test :backend:test lintDebug
:app:assembleDebug :app:assembleBenchmark` çıkış 0, lint temiz. Ardından eklenen editör testiyle
`:app:testDebugUnitTest` 10/10. **199 test, 0 hata**: app 10, backend 41, core:data 22, core:domain 115,
protocol 11.
- Yeni domain testleri (`ExplorationTest`, `PlanetSizingTest`): zoom sınırları, giriş/çıkış histerezisi,
  kritik eşik ve girişten sonra ORBIT'e dönüş, yayın yumuşaklığı ve 30/60/120 Hz'de aynı sonuca yakınsaması,
  tohumdan sabit yörünge (başka gezegen eklenince kımıldamıyor), ev kamerasında görünürlük, seçim sırası,
  kademeli boyut, elle boyutun otomatik büyümeyle ezilmemesi.
- Yeni veri testleri (`PlanetRepositoryTest`): görünümün kaydedilip okunması (ad şifreli), istatistiklerin
  yalnızca bitmiş mesajlardan sayılması, silmeyle temizlenme, Keystore uzunluk tahmini, v1 → v2 göçü.
- Yeni arayüz testi (`CriticalFlowsTest.planetEditorPersistsManualSizeAndSurface`): sohbet menüsü →
  editör → Elle + Lav → veritabanında ikisi de kayıtlı.
  - **Bu test gerçek bir hata buldu:** art arda iki hızlı düzenlemede ikincisi, veritabanından henüz
    dönmemiş eski değerin üstüne kuruluyor ve ilkini siliyordu. Düzeltme: editör, kaydı bitmemiş son değeri
    tutuyor ve yazmalar sırayla (Mutex) yapılıyor.

**Emülatör (`efai36`, debug APK, gözle).**
- İlk derleme 3D yerine yedek 2D sahneyi açtı: `portal.frag` içinde `vnoise3` iki kez tanımlıydı (shader
  derleme hatası). Ortak tanım kullanıldı; düzeltildi. Yedek sahnenin devreye girmesi, çökme olmadan sohbetin
  çalışmaya devam ettiğini de gösterdi.
- Fransızca kaynak derlenemiyordu (yeni metinlerdeki kesme işareti). Tipografik kesme işaretine geçildi.
- **Yakınlaşma:** + düğmesiyle kamera kara deliğe yaklaşıyor. Eşikte kapılar, etiketler, avatar, parçacıklar,
  sohbet gezegenleri ve yazma alanı yumuşakça kayboluyor; "Keşif modu / Keşiften çık / Daha da yaklaş: olay
  ufku" göstergesi beliriyor. Pinch emülatörde `adb` ile denenemedi (çok parmak yok); kod yolu düğmelerle
  aynı (`zoomBy` ve `zoomStep` aynı yayı sürüyor).
- **Çıkış:** "Keşiften çık" tek dokunuşla başlangıç görünümünü eksiksiz geri getiriyor (kapılar, etiketler,
  avatar, gezegenler, yazma alanı).
- **Olay ufku girişi:** 1/5 hızda kare kare yakalandı (geliştirici bayrağı `EfAiSlowMo`). Sıra: yaklaşma →
  foton halkası vurgusu → ufuk ekranı dolduruyor → açılış dalışı → başlangıç sahnesi, zoom 1. Sert kesme
  görülmedi.
- **Sohbet gezegenleri:** mevcut 5 konuşma kapıların arkasında, diskin üstünde görünüyor, gölgenin arkasına
  düşmüyor. Erişilebilirlik ağacında "Sohbet gezegeni" düğmeleri var. Basılı tutma editörü açıyor.
  Editörde Elle boyut + Lav + Halkalar → ana sahnede gezegen hemen büyüdü, lav yüzeyli ve halkalı.
- **Kalıcılık:** uygulama tamamen kapatılıp açıldı; gezegen aynı yörüngede, aynı görünümle geldi.

**Dört profil (emülatör, `EfAiTier*` ile sabit, Gradle kapalıyken, `EfAiPerf` ~6 sn pencere).**

| Profil | Çözünürlük | Yörünge fps / work p95 | Keşif fps / work p95 |
|---|---|---|---|
| Ultra | 918×2040 | 30.7 / 32.1 ms | 35.6 / 21.3 ms |
| High | 777×1726 | 31.5 / 31.1 ms | 33.1 / 20.7 ms |
| Medium | 625×1391 | 29.5 / 26.6 ms | 29.9 / 17.4 ms |
| Low | 475×1055 | 30.0 / 21.8 ms | 30.0 / 16.9 ms |

- Keşif modu her profilde yörüngeden daha ucuz: gizlenen cisimler çizilmiyor, parçacıklar kapalı.
- Emülatör yazılım/konak GPU'sudur; bu sayılar gerçek telefon performansı değildir, yalnızca göreli karşılaştırma.
  Gerçek cihazda ölçülmedi.

### 0.3.0 imzalı yayın paketleri — 2026-12-11

| Paket | Boyut | SHA-256 | Doğrulama |
|---|---|---|---|
| `release/EfAi-0.3.0-release.apk` | 3,355,218 B | `1ff3c75f…d5524` | `apksigner verify`: v2 imza geçerli; sertifika SHA-256 `3501c0af…47ed00` (upload key) |
| `release/EfAi-0.3.0-release.aab` | 6,906,200 B | `bdff513e…6e2f` | `keytool -printcert -jarfile`: aynı upload key sertifikası |

- `aapt2 dump badging`: `com.ahmetefe.efai`, versionCode 7, versionName 0.3.0, compileSdk 37.
- Komut: `scripts/sign-release.ps1` (şifre kullanıcı tarafından terminale girildi; hiçbir dosyaya yazılmadı), `BUILD SUCCESSFUL in 1m 22s`, R8 + Baseline Profile.
- Emülatör (efai36, API 36): `adb install -r` Success; `am start -W` TotalTime 3376 ms (emülatör, cihaz ölçümü değildir). İlk ekran gerçek 3D sahne ile açıldı (2D fallback değil).
- Play Console (AE Digital Labs, EfAi): Üretim kanalı kilitli — Google koşulu 12 test kullanıcısıyla 14 gün kapalı test; şu an 7 kayıtlı. Kullanıcı onayıyla AAB 7 (0.3.0) Kapalı test - Alpha kanalına yüklendi (önceki sürüm dahil edilmedi), 6 dilde sürüm notu eklendi, tam kullanıma sunma ile 2026-12-11 tarihinde Google incelemesine gönderildi. Tek uyarı: yerel hata ayıklama sembolleri yüklenmedi (engelleyici değil).

## 0.4.0 — Kara delik motoru (Blender laboratuvarı) — 2026-12-14

**Testler ve lint** — `./gradlew --continue test :app:lintRelease`

- **210 test, 0 hata:** domain 126, data 22, backend 41, shared 11, app 10.
  - Yeni testler: `DeviceTieringTest` 8, `CinematicMachineTest` +3 (olay ufku geçişi).
- İlk koşuda `app` akış testlerinin 10'u da düştü. Neden: `PackageManager.getSystemAvailableFeatures()`
  Robolectric'te null döndü ve `DeviceSignals.profile` çöktü. Null güvenli yapıldı, sonra 10/10 geçti.
- **Lint:** 0 hata, 2 uyarı. İkisi de eskiden beri var: targetSdk 36 < 37 ve `mipmap-anydpi-v26`.

**Fizik doğrulaması** (`Pagae_Blender_Lab/PerformanceReports/`)

- **Geodezik tablo ile doğrudan RK4 karşılaştırması** (`verify_lut.py`; 6 kamera uzaklığı, 2,9–95 Rs):
  - kesişim yarıçapı hatası medyan %0,011–0,012, p99 ≤ %0,20, en kötü %0,31;
  - kaçış yönü en kötü 0,03°;
  - kesişim sayısı uyuşmazlığı 0.
  - Logaritmik satır aralığından önce en kötü hata %17'ydi.
- **Gölge yarıçapı** (Blender Cycles OSL referansı, `validate_shadow.py`):
  - 26 Rs'de 315,0 px ölçüldü, kuram 315,1 px (−%0,02);
  - 9 Rs'de 905,2 px ölçüldü, kuram 905,1 px (+%0,02).

**Dört profil, emülatör** (efai36, API 36, konak GPU RTX 4060 Laptop)

- Yöntem: `scripts/visual/tier_bench.sh`, `EfAiTier*` ile sabit profil, sahne dondurulmuş, Gradle kapalı,
  `EfAiPerf` 2 sn pencereler.
- "Önce": aynı oturumda `c78d302` derlemesi.

| Profil | Önce: çözünürlük, work p50 | 0.4.0: çözünürlük, work p50 / p95 | fps |
|---|---|---|---|
| Ultra | 918×2040, 3,4–3,8 ms (ışın yürüyüşü 110 adım) | 972×2160, 2,6–2,9 / 3,6–4,2 ms (tablo, 5 görüntü) | 60 |
| High | 777×1726, ~2,9 ms (80 adım) | 820×1822, 1,9–2,4 / 2,7–3,6 ms (tablo, 4) | 60 |
| Medium | 625×1391, ~2,4 ms (56 adım) | 669×1486, 1,7–2,0 / 4,8–6,8 ms (tablo, 3) | 30 (45 tavan, emülatörde 30'a oturuyor) |
| Low | 475×1055, ~1,9 ms (34 adım) | 518×1151, 1,6–1,9 / 2,8–6,9 ms (tablo, 2) | 30 |

- Daha yüksek çözünürlüğe rağmen Ultra ve High'da p50 yaklaşık %20–30 düştü.
- Her profilin son penceresinde fps 36/40'a iniyor; bu, betiğin ekran görüntüsü aldığı ana denk geliyor.
- Medium/Low'daki p95 sıçramaları emülatördeki zamanlama gürültüsü; p50 kararlı.
- **Sınır:** Bunlar gerçek telefon performansı değil, yalnızca göreli karşılaştırma. Gerçek cihazda
  ölçülmedi: ısı, 90/120 Hz Ultra artısı ve Auto kademe adımları bunlara dahil.

**Görsel ve işlevsel kontroller** (emülatör; kareler `build/visual/`, depoya eklenmedi)

- **Olay ufku girişi:** `+` ile kritik yakınlığa → çekim → solucan deliği tüneli (gezegen ve karakter gizli)
  → çıkış → ana yörünge. 30 karelik ağır çekim dizisinde sıçrama yok.
- **Karakter:** sahne sürüklenince kara delikle birlikte kayıyor.
- **Dört profil:** aynı kompozisyon, yuvarlak gölge, ince foton halkası, gölgenin altındaki merceklenmiş disk.
- **GPU adı:** ilk GL bağlamında `shared_prefs/efai_device.xml` içine yazıldı. Emülatör adı ("Android
  Emulator OpenGL ES Translator …") bilinmeyen GPU sayıldı ve RAM'e göre sınıflandı.
- **Doğrulanamayanlar:**
  - jiroskop paralaksı (emülatörde gerçek sensör yok; açma/kapama ayarı değişmedi);
  - `Surface.setFrameRate` oyu (emülatör 60 Hz).

### 0.4.0 imzalı yayın paketleri — 2026-12-14

| Paket | Boyut | SHA-256 | Doğrulama |
|---|---|---|---|
| `release/EfAi-0.4.0-release.apk` | 3,821,735 B | `b0189ff8…76f7f` | `apksigner verify`: v2 imza geçerli; sertifika SHA-256 `3501c0af…47ed00` (upload key, 0.3.0 ile aynı) |
| `release/EfAi-0.4.0-release.aab` | 7,361,843 B | `5186a7a1…92da4` | `keytool -printcert -jarfile`: aynı upload key sertifikası |

- **Paket bilgisi** (`aapt2 dump badging`): `com.ahmetefe.efai`, versionCode 8, versionName 0.4.0, compileSdk 37.
- **Derleme:** `scripts/sign-release.ps1`, R8 + Baseline Profile, `BUILD SUCCESSFUL in 1m 27s`. Şifreyi
  kullanıcı terminale girdi; hiçbir dosyaya yazılmadı.
- **Emülatör** (efai36): `adb install -r` başarılı. `am start -W` TotalTime 1367 ms; bu emülatör ölçümü,
  cihaz ölçümü değil. Açılış gerçek 3D sahne ile oldu; `FATAL` kaydı yok.
- **Boyut farkı 0.3.0'a göre:** APK +466 KB, AAB +455 KB. Neredeyse tamamı `assets/lab/`: tablo 330 KB,
  gökyüzü 300 KB.
- **Blender karşılaştırması:** `Pagae_Blender_Lab/Renders/Compare/`.
  - Aynı kompozisyon: gölge, üst yay, gölgenin altındaki merceklenmiş görüntü.
  - Uygulama aynı fiziği daha az görüntüyle ve kendi sanat yönüyle (filamentler, solan yüksek dereceli
    görüntüler) çiziyor; bire bir kopya değil.

## 0.5.0 — Tema sistemi ve arayüz sadeleştirmesi — 2026-12-14

Ortam: aynı makine, emülatör AVD `efai36` (1080×2400, 60 Hz), debug APK. Emülatör değerleri yalnızca
işlevsel kanıttır.

| Kontrol | Komut / yöntem | Sonuç |
|---|---|---|
| Birim testleri (tüm modüller) | `./gradlew --continue test :app:lintRelease` | **218 test, 0 hata** (app 10, backend 41, core:data 22, core:designsystem 3, core:domain 129, core:scene 2, shared 11) |
| Lint (release) | aynı komut | **0 hata**, 2 eski uyarı (OldTargetApi, ObsoleteSdkInt) |
| Kontrast | `PaletteContrastTest` | 13 palet (9 tema + 4 gece sürümü) tüm eşikleri geçiyor; en düşük gövde metni 14,4:1, en düşük meta metni yükseltilmiş yüzeyde 4,6:1 |
| Shader kaynağı | `ShaderSourceTest` | Yinelenen fonksiyon/uniform yok |
| Eski ayardan geçiş | `AppThemeTest` | DEEP_SPACE/VIOLET_MIST/GLACIER doğru temaya eşleniyor |
| 9 temada ana ekran, ayarlar, sohbet | emülatör, uiautomator + ekran görüntüsü (`build/visual/themes2/sheet_*.jpg`) | Her temada sahne 3D çiziliyor (yedeğe düşmüyor), gökyüzü havası temaya göre değişiyor, Kar yağışı'nda kar görünüyor, metinler okunaklı |
| Açık temada menü, evren haritası, karakter ekranı, tema seçici | emülatör (`build/visual/themes3/sheet.jpg`) | Sahne üstü öğeler açık, içerik ekranları açık zemin + koyu durum çubuğu ikonları |
| Tablet düzeni | `wm size 1600x2560`, `wm density 320` | Tema seçici 4 sütun, sohbet geniş ekranda bozulmuyor |
| Gece sürümü | `cmd uimode night yes` + ayar açık | Açık temalar koyu sürümlerine geçiyor |
| Gerçek sohbet (Vercel proxy) | Altın saat temasında Kotlin planı sorusu | Yanıt akışla geldi; başlık, kod bloğu, ayraçlı liste okunaklı |

**Bulunan ve düzeltilen hata:** `vnoise3` iki kez tanımlıydı; shader derlenmedi ve sahne 2D yedeğe düştü
(logcat: `function already has a body`). Kaldırıldı, `ShaderSourceTest` eklendi.

**Doğrulanamayan:** Gerçek cihazda tema geçişinin kare maliyeti (geçiş 360 ms boyunca renk okuyan
bileşenleri yeniden çizer); TalkBack ile tema seçicinin sesli gezintisi (anlamsal yapı kodda: her kart
`RadioButton` rolünde, önizleme ekran okuyucudan gizli, adı ve "Seçili" etiketi okunuyor).

### 0.5.0 imzalı paketler

| Dosya | Boyut | SHA-256 | Durum |
|---|---|---|---|
| `release/EfAi-0.5.0-release.apk` | 3 866 843 B | `bee26f2f…68c53fc` | v2 imza doğrulandı (upload sertifikası `3501c0af…47ed00`, 0.3.0/0.4.0 ile aynı); versionCode 9, 0.5.0; emülatöre kuruldu, soğuk açılış 1654 ms, FATAL/shader hatası yok |
| `release/EfAi-0.5.0-release.aab` | 7 478 994 B | `5983075b…f6758309` | upload anahtarıyla imzalı; Play App Signing ile dağıtıma hazır |

Release kurulumunda eski `ambient = GLACIER` ayarı otomatik olarak Okyanus derinliği temasına geçti.
