# EfAi — Karar Kayıtları

Her kayıt: karar, gerekçe, değerlendirilen alternatifler, durum. Tarihler 2026-12.

## D1 — Renderer: Kotlin + özel OpenGL ES 3 ray-march renderer

**Karar:** Kara delik sahnesi `core:scene` modülünde, kendi GL thread'inde çalışan özel bir
OpenGL ES 3.0 renderer ile çizilir (tam ekran fragment shader'da ışın bükme + parçacık + SDF
avatar + bloom). Uygulama kabuğu, durum ve iş mantığı Kotlin'dedir; renderer'a dar bir arayüz
(`SceneEngine` olayları) ile bağlanır.

**Gerekçe:** Bu sahnenin görsel değeri neredeyse tamamen *ekran uzayında hesaplanan* etkilerden
gelir: bükülmüş ışık yolları, diskin üstte/altta görünmesi, foton halkası, wormhole tüneli.
Bunlar üçgen tabanlı PBR sahne grafiği değil, piksel başına geodezik integrasyondur. Sahne
grafiği motorlarının (Filament, Unity, Godot, Unreal) güçlü olduğu alanlar (mesh, PBR, gölge
haritası) burada ikincildir; yine de bu motorlarda da aynı etki özel bir tam ekran shader ile
yazılmak zorunda kalınırdı.

| Seçenek | Görsel hedefe uygunluk | APK boyutu (tahmini ek) | Açılış / bellek | Android/Kotlin entegrasyonu | Lisans | Değerlendirme |
|---|---|---|---|---|---|---|
| **Özel GLES3 (seçildi)** | Ray-march doğrudan; tier başına shader varyantı | ~0 (shader metinleri KB) | En düşük; ilk kare yalnızca shader derlemesi | Doğal: GLSurfaceView, lifecycle, Compose ile yan yana | Kendi kodumuz (Apache-2.0) | Seçildi |
| Filament | Özel materyal ile tam ekran shader mümkün; PBR/IBL hazır | +3–5 MB/ABI | Düşük-orta | İyi (Kotlin API) | Apache-2.0 | Uygun ikinci aday; avatar/gezegenler gerçek mesh'e geçerse yeniden değerlendirilecek |
| Vulkan (native) | En yüksek kontrol, compute ile LUT | Küçük ama C++/NDK | Düşük | JNI köprüsü, cihaz parçalanması, daha uzun geliştirme | — | Şimdilik gereksiz risk; GLES3 cihaz kapsamı daha geniş |
| Unity (UaaL) | Güçlü araçlar; shader yine elle | +20–40 MB | Yüksek açılış, ayrı süreç/aktivite yönetimi | "Unity as a Library" lifecycle köprüsü karmaşık | Ticari lisans şartları | Kotlin-first hedefle ve boyut/ısı bütçesiyle uyumsuz |
| Unreal | AAA araçlar | +80 MB+ | Çok yüksek | Zayıf gömme desteği | Gelir payı | Uygun değil |
| Godot | Açık kaynak, iyi 2D/3D | +25–35 MB | Orta-yüksek | Android'e gömme (library mode) olgunlaşmamış | MIT | Boyut/entegrasyon maliyeti kazancından büyük |

**Risk ve doğrulama:** Bu ortamda GPU'lu Android cihaz/emülatör yoktu; shader'lar **gerçek bir
GPU'da henüz derlenip ölçülmedi** (bkz. QUALITY_REPORT). Güvenlik ağı: tier derlenemezse bir
alt tier denenir, o da olmazsa 2D statik sahne; sohbet her durumda çalışır.

## D2 — Ana uygulama: Kotlin, Jetpack Compose, Material 3, elle DI

Hilt/Koin yerine `EfAiServices` (tek nesne, lazy alanlar, testlerde override) seçildi:
tek kişilik/küçük ekip projesinde kod üretimi ve ek derleme süresi gereksiz. Feature modülleri
birbirini görmez; navigasyon `app`'te. ViewModel + StateFlow; tek seferlik efektler Channel ile.

## D3 — Backend: Ktor (CIO), durumsuz bellek içi sınırlar

Kotlin ekosistemini korumak için Ktor. Sohbet içeriği sunucuda saklanmaz. Hız sınırı ve
günlük kota bellekte (tek örnek için yeterli); çok örnekli dağıtımda Redis gibi paylaşılan
bir depo gerekir (ROADMAP). Oturum: hesap yok, HMAC imzalı anonim jeton.

## D4 — Model seçimi sunucu yapılandırmasında

Hiçbir model kimliği uygulamaya veya backend koduna gömülmez. Operatör, kendi Groq hesabında
ücretsiz ve erişilebilir olanları `MODELS_FAST/DEEP/STRUCTURED/FALLBACK` ile verir; backend
hesabın model listesini periyodik okuyup erişilemeyenleri atlar. Ücretli modeller
`ALLOW_PAID_MODELS=false` (varsayılan) iken asla kullanılmaz. Kullanıcı yalnızca "Hızlı / Derin"
görür. **Gerekçe:** Groq'un ücretsiz katmanı ve model kataloğu değişkendir; kod içinde sabit
kimlik yanlış/ücretli modele gitme riski taşır.

## D5 — Yerel şifreleme: alan düzeyinde AES-GCM (Keystore)

SQLCipher yerine içerik alanları uygulama katmanında şifrelendi: ek native kütüphane yok,
APK küçük, Room ile uyumlu. **Sınır:** metadata (zaman damgaları, durum, renk/ikon, sabitleme)
açıktır; arama şifre çözülmüş veriler üzerinde bellekte yapılır (yüzlerce konuşma için yeterli).
Root'lu cihazda çalışan uygulama sürecinden koruma sağlamaz. `allowBackup=false`.

## D6 — Yapısal "canlı yanıtlar" şema doğrulamalı, kod çalıştırmasız

Plan/quiz/kart/fikir/hikâye için model JSON üretir; `StructuredValidator` alan sayısı, uzunluk
ve tipleri doğrular, geçersizse ham metin gösterilir. LLM'den gelen kod veya shader asla
çalıştırılmaz; mini görevler önceden tanımlı quiz mekaniğiyle oynanır.

## D7 — compileSdk 37.2, targetSdk 36, minSdk 26

Compose BOM 2026.11.01'in AAR metadata'sı compileSdk 37.1+ istiyor; bu yüzden
`release(37) { minorApiLevel = 2 }`. targetSdk 36 tutuldu çünkü API 37 davranış değişiklikleri
gerçek cihazda test edilmedi (lint `OldTargetApi` uyarısı bilinçli). minSdk 26: adaptive icon,
GLES3 yaygınlığı, Keystore AES-GCM.

## D8 — Java kaynağı yok, configuration cache kapalı

Geliştirme ortamındaki JBR 25'te `jlink` yok; AGP'nin Java derlemesi için JDK image üretmesi
başarısız oluyordu. `BuildConfig` kapatıldı, backend adresi `resValue` ile verildi; configuration
cache de aynı nedenle kapatıldı. Tam JDK kullanan bir geliştirici ikisini de açabilir.

## D9 — Sinematik zamanlama UI'dan bağımsız

İstek hemen gönderilir; sinematik olayları izler. Tünel tek sefer oynar (≥1.5 sn), yanıt
gecikirse tekrar etmez. Toplam tam akış ~4.2 sn; "Kısa" modda ~1.5 sn; "Kapalı" veya azaltılmış
harekette anlık yumuşak geçiş. Kullanıcı her an "Geçişi atla" diyebilir.

## D10 — Ses (TTS/STT) bu sürümde yok — *D21 ile değişti*

Groq'un ses modellerinin ücretsiz katmanda bu hesapta erişilebilirliği doğrulanmadı ve ses
verisinin sunucuya gönderilmesi ek gizlilik kararı gerektirir. Sahte düğme bırakılmadı; oyun
efektleri cihazda sentezlenen kısa tonlardır (kapatılabilir). ROADMAP'te.

## D11 — Yaratıcı eklemeler (şimdi / sonra / uygun değil)

| Fikir | Karar | Not |
|---|---|---|
| Konuşma tohumları | **Şimdi** | Mesajdan yeni dal; köken bağlantısı (`seedFrom`) saklanır. |
| Sessiz eşlik | **Şimdi** | Odak zamanlayıcısı; avatar sessiz eşlik eder, bildirim yağdırmaz. |
| Dünya hafızası | **Şimdi** | Kullanıcının elle eklediği ≤20 not; görünür, düzenlenebilir, kapatılabilir, sıfırlanabilir. Otomatik profil çıkarımı yok. |
| Evrensel anlık geçiş | **Şimdi** | Mesaja basılı tut → göreve çevir / oyunlaştır / kart / fikir / hikâye / gezegen. |
| Kozmik fotoğraf | **Şimdi** | Sahne karesi + isteğe bağlı başlık; sohbet içeriği eklenmez. |
| Düşünce fiziği | **Şimdi** | Yanıt bitince metnin biçimine göre (kod → kristal, madde listesi veya yapısal nesne → takımyıldız, uzun anlatı → nebula) sahnede ~5 sn süren hafif bir ışık katmanı. Yalnızca görsel metafor; doğruluk göstergesi değil. Azaltılmış harekette kapalı. |
| Yerel mevsimler | **Sonra** | Tema seçimi var; tarihe bağlı otomatik varyasyon sonraki sürüm. Konum takibi asla. |
| Cihaz içi küçük LLM | **Sonra** | İlk sürümde gerekmiyor; ayrı, indirilebilir sağlayıcı olarak tasarlanacak. |

## D12 — Lisans: Apache-2.0

İzin verici, patent hükmü içeren, Android ekosistemiyle uyumlu. Tüm görsel varlıklar
prosedürel/kodla üretildi; üçüncü taraf görsel, font, ses veya 3D model yok. Referans
görseller depoya alınmadı ve kopyalanmadı.

## D13 — Referans görsellere erişim

Kaynak makinedeki iki referans yolu oturumda erişilebilir değildi/kullanılmadı; sanat yönü
brief'teki yazılı çözümlemeye göre uygulandı: parlak bükülmüş disk + üstte/altta görünen ışık
(1. referans), radyal yıldız akışı/tünel (2. referans). İmza/yazı/watermark kopyalanmadı.

## D14 — Otomatik kalite: kare aralığı değil, örneklenen iş süresi

**Sorun (emülatörde bulundu):** Kare hızı sınırlıyken (ör. Düşük = 30 FPS) ardışık kareler arası süre
her zaman bütçeye eşittir; yalnızca aralığa bakan yönetici "rahat" olduğunu hiç göremez ve hiç
yükselmez. Elle Ultra 60 FPS çalışırken Otomatik 3+ dk Düşük'te kaldı.

**Karar:** Renderer her 20 karede bir karenin sonunda `glFinish()` çağırıp kare başından itibaren
geçen gerçek CPU+GPU süresini `QualityGovernor.onWorkSample` ile bildirir. En az 6 örnek varsa
yükseltme ve düşürme kararı bu sürenin p90'ıyla verilir; yoksa eski aralık p90'ı kullanılır.
Histerezis (25 sn rahatlık, 3 sn aşım, 8 sn bekleme) aynen korunur.

**Alternatifler:** GPU timer query (`EXT_disjoint_timer_query`) — her cihazda yok, sonuçlar
gecikmeli ve kaybolabilir; ileride varsa tercih edilebilir. Her karede `glFinish` — boru hattını
sürekli boşaltır, maliyetli. Sınırı geçici olarak kaldırıp ölçmek — görünür kare hızı değişimi.

**Bedel:** 20 karede bir kısa boru hattı boşaltması (emülatörde ölçülebilir kare kaybı yok).
**Ek not:** Orta kademenin 45 FPS sınırı 60 Hz ekranda vsync nedeniyle fiilen 30 FPS'e iner;
90/120 Hz ekranlarda 45 tutturulabilir. Boşta (etkileşimsiz) sahne tasarım gereği 30 FPS'tir.

## D15 — Açılış sineması: video değil, aynı renderer

**Karar:** Giriş, ana sahneyi çizen GLES renderer'da saf Kotlin bir zaman çizelgesiyle (`IntroSequence`)
oynatılır. Kesim tam karanlıkta yapılır; iris gerçek ana ekrana açılır.

**Gerekçe:** Video veya Lottie ikinci bir splash gibi görünür, ana sahneye "morph" edemez, APK'yı
büyütür ve kalite kademelerine uyum sağlamaz. Aynı renderer shader'ları zaten derlediği için giriş ek
shader derlemesi gerektirmez; ilk karede derlenen program ana ekranda da kullanılır.

**Alternatifler:** MP4 video (sabit çözünürlük, 90/120 Hz'de takılma, ana sahneyle dikiş yeri);
Android 12 `SplashScreen` animasyonlu simgesi (1 sn sınırı, 3D yok); Compose Canvas (gerçek
merceklenme yok).

**Politika (D17 ile değişti):** İlk açılış 3 sn, sonrakiler 0,9 sn (brief 0,5–1 sn istiyor), arka plandan dönüşte yok,
azaltılmış hareket/sinematik kapalı ise 0,45 sn solma. Ses varsayılan açık ama zil sessiz/titreşim
veya görüşme sırasında çalmaz; ses cihazda sentezlenir (lisans gerektiren dosya yok).

## D16 — Hareketle bakış (telefon eğimi)

**Karar:** `TYPE_GAME_ROTATION_VECTOR` (yoksa `TYPE_ROTATION_VECTOR`) ile eğim okunur; kamera
azimutuna en fazla ~7°, eğimine ~4° eklenir. Nötr açı ~3 sn zaman sabitiyle kullanıcıyı izler.
**Gerekçe:** Pusulasız sensör manyetik kayma yapmaz; kamerayı döndürmek ekranda kaydırılan bir
katmandan farklı olarak merceklenmiş diske ve yıldızlara gerçek 3D paralaks verir. Yavaş merkezleme,
yatarken ya da eğik tutarken sahnenin kenara kaymasını önler.
**Sınırlar:** Varsayılan açık, Ayarlar'dan kapatılabilir. Hareket azaltma, açılış sineması ve
yaklaşma/solucan deliği geçişinde etkisiz. Sensör yalnızca sahne çizilirken kayıtlıdır; veri
saklanmaz veya gönderilmez. Ek kare maliyeti yoktur (boşta 30 fps sınırı aynen geçerli).
**Alternatifler:** İvmeölçer tek başına (titrek, döndürmede yanlış), ekranı kaydıran 2D paralaks
(kara deliğin 3D hissini vermez) — reddedildi.

## D17 — Uzun açılış her açılışta; dokununca mevcut kısa açılışa devir

**Karar:** "Açılış" = yeni etkinlik (`savedInstanceState == null`) veya ≥30 sn arka plandan dönüş.
Her açılışta uzun (FULL) dizi oynar; "bir kez görüldü" kaydı kaldırıldı. Döndürme/yeniden oluşturma
ve kısa arka plan gezileri açılış sayılmaz. Uzun açılışın ilk 2,2 sn'sinde tek dokunuş, mevcut kısa
(SHORT) diziye kameranın o anki mesafesine en yakın noktadan girer ve 350 ms boyunca ekrandaki
kareden çapraz geçişle devralınır (kamera log-mesafe, açılar en kısa yoldan). Daha geç dokunuş uzun
açılışın kendi açılma anına aynı yumuşak geçişle atlar.
**Gerekçe:** Denetim brief'i her açılışta uzun açılış ve "yeni animasyon yazmadan" kesintisiz kısa
geçiş istiyor. Zaman çizelgesi saf Kotlin olduğu için devir birim test edilebilir.
**Alternatifler:** Süreç başına bir kez (eski davranış; brief'e aykırı); dokununca sert atlama
(görünür kesik); kısa açılışı baştan oynatmak (kamera geri sıçrar) — reddedildi.

## D18 — Açılış sırasında kara deliği inceleme (pinch / sürükleme)

**Karar:** Uzun açılışın erken bölümünde iki parmak = kara deliğe merkezli yakınlaştırma (3,2–90),
tek parmak dokunma eşiğini aşınca = yörünge (yatay azimut, dikey eğim −35°…60°), bırakınca momentum.
İnceleme sırasında açılış saati durur, efektler 600 ms'de temiz değerlere iner, UI gizli kalır; disk,
parçacıklar ve merceklenme sürer. 8 sn dokunulmazsa D17'deki devirle ana ekrana geçilir.
**Pinch ≠ dokunuş:** jestte ikinci parmak bir kez belirdiyse veya hareket eşiği aşıldıysa dokunuş
sayılmaz; dokunuş ayrıca <400 ms olmalı.
**Pil:** inceleme sırasında tier sınırı, 4 sn hareketsizlikte 30 FPS.
**Sınır:** inceleme yalnızca ilk ~2,2 sn içinde başlar (sonrasında kamera karanlık çekirdeğe dalar).

## D19 — AI yanıtları: güvenli Markdown alt kümesi, HTML yok

**Karar:** `core:domain` içinde bağımlılıksız bir ayrıştırıcı (`Markdown.parse`): paragraf, başlık,
madde, kod bloğu, alıntı, tablo, ayırıcı. HTML asla çizilmez: `<br>` satır sonuna, `<b>/<i>/<code>`
Markdown'a çevrilir, diğer etiketler silinir, entity'ler çözülür; kod blokları olduğu gibi kalır.
Telefonda 2 sütuna kadar tablo çerçeveli ızgara, 3+ sütun satır başına kart. Proxy/backend prompt'u
HTML'i yasaklar ve tabloları ≤3 kısa sütuna sınırlar.
**Alternatifler:** WebView/HTML (güvenlik, performans, tema uyumsuzluğu); üçüncü taraf Markdown
kütüphanesi (boyut, HTML desteği kapatılması gereken yüzey) — reddedildi.

## D20 — Sohbet görünümü: mesajlaşma uygulaması hissi

**Karar:** İlk test kullanıcıları ChatGPT/Gemini'deki "WhatsApp gibi konuşma" hissini bulamadı.
Yanıtlar tam genişlikte panel yerine sol tarafta EfAi'nin küçük kara delik yüzüyle balon oldu;
kullanıcı mesajı sağda kuyruklu balon. Her balonda saat; kullanıcı balonunda ✓ (gönderildi) / altın
✓✓ (yanıtlandı). Gün ayırıcıları (Bugün/Dün/tarih), aynı kişinin ardışık mesajları gruplanır,
"düşünüyor" metni yerine üç noktalı yazıyor animasyonu (TalkBack'e metin olarak okunur).
Kopyala/paylaş/sesli oku yalnızca son yanıtın altında; eski mesajlarda uzun basma menüsünde.
Yazma alanı hap biçiminde; tek yuvarlak düğme boşken mikrofon, metin varken gönder, yanıt gelirken
durdur.
**Alternatif:** Panel görünümünü koruyup yalnızca renk değiştirmek — kullanıcı geri bildirimini
çözmüyordu.

## D21 — Sesli konuşma: cihazın kendi STT/TTS motorları

**Karar:** Mikrofona dokun → konuş → metin otomatik gönderilir → yanıt bitince telefonun TTS
motoruyla sesli okunur. Ayar: "Yanıtları sesli oku" = Kapalı / Sesli sorularda (varsayılan) / Her
zaman. Tanıma dili seçili yanıt dili, yoksa telefon dili; okuma dili yanıt metninden tahmin edilir
(`Speech.guessLanguage`). Markdown okunmaz: tablolar "Başlık: değer" cümlelerine çevrilir, kod
blokları atlanır. Okuma arka plana geçince ve konuşmadan çıkınca durur; yeni soru okumayı keser.
**Gizlilik:** Android 12+ cihaz içi tanıyıcı varsa o kullanılır (dil yoksa sistem tanıyıcısına bir
kez düşülür). EfAi sesi kendi sunucusuna göndermez. Sistem tanıyıcısı sesi sağlayıcısında
işleyebilir; PRIVACY_DATA_MAP'te açıkça yazıldı.
**Alternatifler:** Groq Whisper (sesi sunucumuza taşır, ücretsiz kota ve ek gizlilik yükü);
uygulama içi model (boyut/ısı) — şimdilik reddedildi. Eller serbest sürekli sesli mod (cevap bitince
mikrofonu kendiliğinden açmak) sonraki adım olarak bırakıldı.

## D22 — Doğal okuma sesi: Azure AI Speech (sunucu üzerinden), telefon sesi yedek

**Sorun:** Telefonların yerleşik Türkçe TTS sesi robotik; test kullanıcısı "profesyonel" ses istedi.
**Karar:** Yanıtlar varsayılan olarak Microsoft Azure AI Speech nöral sesleriyle okunur
(tr-TR-EmelNeural / tr-TR-AhmetNeural; EN/DE/FR/ES/AR için eşdeğerleri). İstek uygulamadan doğrudan
Azure'a değil, EfAi sunucusunun `/v1/speech` uç noktasına gider; Azure anahtarı yalnızca sunucu
ortamındadır (`AZURE_SPEECH_KEY`, `AZURE_SPEECH_REGION`). Uygulama metni 400 karakterlik parçalara
böler, ilk parça çalarken sonrakini indirir (ilk ses hızlı başlar). Anahtar yoksa, kota dolarsa
veya ağ hatasında okuma **telefonun kendi sesiyle kaldığı yerden** sürer; "ayarlanmamış" cevabında
10 dk, kota cevabında `Retry-After` kadar bulut sesi denenmez.
**Ücretsiz katman koruması:** Azure F0 ayda 0,5 M karakter verir. Sunucu varsayılanı günlük toplam
15.000, kullanıcı başı 4.000 karakter (`SPEECH_DAILY_CHARS`, `SPEECH_CHARS_PER_USER_DAY`); aşılınca
`QUOTA_EXHAUSTED` ve telefon sesi. Metin SSML'e XML-kaçışlı yazılır (enjeksiyon testli), en fazla
1.500 karakter, metin ve ses loglanmaz/saklanmaz; telefonda ses yalnızca çalınırken tek bir geçici
önbellek dosyasında durur.
**Ayarlar:** Okuma sesi = Doğal / Telefonun sesi. `/v1/status` → `speech`.
**Ses kataloğu (güncelleme):** Kullanıcı Emel'i yeterince doğal bulmadı. 14 ses örneklenip dinletildi;
karar: hepsi seçilebilir, **Kadın / Erkek** sekmelerinde gruplanır. Katalog `shared/protocol`
`VoiceCatalog` içinde (Ktor ve Vercel aynı anahtarları kabul eder; `BackendTest` iki listeyi
karşılaştırır): Ava HD, Emma HD, Andrew HD, Brian HD (Azure "Dragon HD", en doğal), çok dilli
Ava/Emma/Andrew/Brian/Seraphina/Florian/Vivienne/Remy (`<lang xml:lang>` ile hedef dili konuşur,
hafif aksan olabilir) ve "Standart" (yanıt dilinin yerel sesi, ör. Emel/Ahmet). Varsayılan Ava HD;
eski "Erkek" ayarı Andrew HD'ye taşınır. Tanıtıma 3. adım olarak **"Sesini seç"** eklendi: sese
dokunmak seçer ve kısa bir örnek çalar; Ayarlar'da aynı seçici var. Örnek dinleme telefon sesine
düşmez (yanıltıcı olurdu), doğal ses yoksa bunu açıkça söyler. Örnek ~50 karakterdir, aynı günlük
karakter bütçesinden düşer.
**Alternatifler:** ElevenLabs (en doğal, ama ücretsiz kota çok küçük ve ticari kullanım kısıtlı);
Google Cloud TTS (benzer kalite, kart zorunlu); cihaz içi nöral TTS modeli (APK boyutu/ısı) — reddedildi.
Sağlayıcı `SpeechSynth` arayüzünün arkasında; değiştirmek uygulamayı etkilemez.

## D23 — Oyunlar: Compose Canvas + sabit adımlı fizik, motor yok

**Karar:** Foton Kanadı, Kuasar Yolu ve Ufuk Koşusu saf Kotlin domain mantığı (`core/domain/.../games/arcade`)
ve Compose `Canvas` ile çizilir. Fizik 120 Hz sabit adımla ilerler (`FixedStep`, en fazla 0,1 sn
yakalama); kare hızı değişse de sonuç aynıdır, bu birim testle doğrulanır. İlham alınan türler
(platform, uçuş, sonsuz koşu) özgün mekaniklerle yorumlandı: çekim kuyuları, ufka doğru bölgeler,
çöken bloklar; karakter, görsel ve ses kopyası yok.
**Neden:** Oyunlar kısa oturumludur; ayrı bir motor (Unity/Godot) APK'yı onlarca MB büyütür ve
yaşam döngüsü köprüsü ister. Mantığın domain'de olması bölüm erişilebilirliği (BFS) ve
deterministik görev testlerini mümkün kıldı.
**Alternatifler:** GLES sahnesini oyunlar için yeniden kullanmak (gereksiz karmaşıklık), oyun motoru — reddedildi.

## D24 — 3D Karakter Stüdyosu: prosedürel mesh + GLES3, AI yok

**Karar:** Karakter bir `CharacterSpec`'ten cihazda üretilir: süper-elipsoid, küre dilimi ve torus
parçalarından oluşan, düğüm hiyerarşili gerçek bir mesh (≈9–12 bin üçgen). Önizleme ayrı bir
GLES3 `GLSurfaceView` (GGX PBR, 3 ışık, ACES, stencil'li zemin gölgesi); boşta 30 fps, dokunurken
tam hız, azaltılmış harekette yalnızca değişince çizim. Dışa aktarım glTF 2.0 ikili (GLB), malzemeler
doku yerine faktör (≈200 KB).
**Neden:** "Gerçek 3D model" iddiası ancak gerçek geometriyle dürüst olur; yapay zekâ görsel üretimi
3D model değildir ve uygulamada öyle sunulmaz (ekranda üçgen sayısıyla açıklama var). Ücretsiz Groq
katmanında 3D üretim modeli de yoktur. Prosedürel yaklaşım çevrimdışı çalışır, boyutu küçüktür.
**Alternatifler:** Filament ile glTF yükleme (hazır model dosyaları gerekir, lisans/varlık yükü),
AI ile 2D görsel (3D değil) — reddedildi. Sonra: doku/normal haritası, rig'li animasyon dışa aktarımı.

## D25 — Play görselleri: gerçek ekran + çerçeve, Pillow ile

**Karar:** Mağaza görselleri her dilde emülatördeki gerçek uygulamadan alınan ekranlara başlık ve
arka plan eklenerek üretilir (`scripts/play/make_store_assets.py`). Ekran içeriği değiştirilmez;
başlıklar yalnızca uygulamada bulunan özellikleri anlatır. Arapça, Pillow'da libraqm olmadığı için
betik içinde sunum biçimleriyle şekillendirilir.
**Neden:** Play kuralları ve dürüstlük: tasarım mockup'ı uygulama ekranı gibi gösterilmez. Ham ekranlar
20:9 olduğundan (Play sınırı 2:1) 1080×1920 tuvale yerleştirilir.

## D26 — Gezegenler 3D uzayda; bakış yönü; silmede geri alma penceresi

**Karar.** Bölüm gezegenleri ekran düzlemindeki halkadan çıkarılıp dünya uzayında (kara delik merkezli,
disk düzlemi y = 0) sabit yörüngelere kondu (`PortalLayout.bodies`, saf Kotlin, birim testli).
Renderer her karede gerçek kamerayla (bakış yönü dahil) projekte edip sonucu yayımlıyor; Compose
dokunma hedeflerini ve etiketleri bu sayılardan *layout/draw* aşamasında yerleştiriyor
(her karede recomposition yok; yalnızca görünür gezegen kümesi değişince).

- **Neden yörünge değil bakış yönü?** Portre görüş alanı dar (yatayda ≈ ±13°). Kamerayı kara delik
  etrafında döndürmek yakın gezegenleri 20°'de ekrandan atıyordu (paralaks). Brief "bakış yönünü
  değiştirmek / kamerayı o yöne yöneltmek" diyor: kamera yerinde dönüyor, kara delik ekrandan
  kayabiliyor, 6 sn sonra (ya da çift dokunuşla) geri dönüyor.
- **Derinlik doğruluğu:** sahne geçişi alfa kanalına disk+gölge örtüsünü yazıyor; kara deliğin
  arkasındaki cisimler `ONE_MINUS_DST_ALPHA, ONE` ile diskin ışığının altına çiziliyor. Ön taraftakiler
  normal premultiplied. Cisimler disk ışığıyla gerçek 3D yönden aydınlatılıyor (geniş alan ışığı için
  sarmalanmış diffuse + gözlemci tarafında soğuk bir uzak yıldız).
- **Mercekleme yok:** gezegenler ışın izlenmiyor (maliyet); gölge arkasındakiler analitik olarak
  gizleniyor. Bu, fizik ilkelerinden esinlenmiş bir gösterimdir, bilimsel simülasyon değildir.
- **Silme:** `UndoWindow` (uygulama kapsamı) öğeyi hemen gizliyor, gerçek silmeyi 6 sn sonra yapıyor.
  Animasyon veri katmanını hiç sürmüyor; animasyon kesilse veya süreç ölse bile veri tutarlı (en kötü
  durumda sohbet silinmemiş kalır). Onay diyaloğu kaldırıldı: geri alma + animasyon daha az sürtünmeli.
  Sohbet ekranının kendi "kalıcı olarak sil" akışı (onaylı) değişmedi.
- **Alternatifler:** gezegenleri ray-march içinde merceklemek (her piksel × 7 cisim, telefonda ~5 ms ölçüldü:
  reddedildi); Compose'un kamerayı kopyalaması (yörünge kayması/yeni yörünge yüzünden ayrışıyor: reddedildi).


## D27 — Yapay zekâ yanıtını uygulama içinden bildirme

- **Neden:** Google Play'in yapay zekâ ile üretilen içerik politikası, kullanıcının saldırgan veya
  zararlı bir yanıtı uygulamadan çıkmadan bildirebilmesini istiyor.
- **Karar:** Her yanıtta (son yanıtın hızlı eylemlerinde ve uzun basma menüsünde) "Yanıtı bildir" var.
  Pencerede beş neden, isteğe bağlı not ve varsayılan olarak açık "Bu yanıtın metnini ekle" seçeneği
  bulunuyor. Yalnızca neden, not ve (seçiliyse) o tek yanıt gönderilir; sohbetin geri kalanı gönderilmez.
  `POST /v1/report` oturum jetonu ister, saatte 20 bildirimle sınırlıdır, boyutlar protokolde doğrulanır.
- **Saklama:** Bildirim, kullanıcının bilerek gönderdiği içeriktir. Vercel proxy'de KV deposunda
  (`efai:reports`, en fazla 1000 kayıt, 90 gün) ve/veya operatörün `REPORT_WEBHOOK_URL` adresinde
  (Discord/Slack) tutulur. Hiçbiri ayarlı değilse sunucu `NOT_CONFIGURED` döner ve uygulama
  "gönderilemedi" der. Bildirimi kaybedip "gönderildi" demek dürüst olmaz. Ktor sunucusu
  bildirimleri bellekte tutar (son 500). Fonksiyon logunda yalnızca kimlik, neden ve boyutlar yazılır;
  içerik yazılmaz.
- **Alternatifler:** e-posta taslağı açmak (uygulamadan çıkarır, politikayı karşılamaz: reddedildi);
  içeriği log'a yazmak (log saklama süresi kısa ve "içerik loglanmaz" ilkesine aykırı: reddedildi);
  bildirimi yalnızca cihazda işaretlemek (operatöre ulaşmaz: reddedildi).

## D28 — Groq'a ek ücretsiz sağlayıcılar (yedek zincir)

- **Neden:** Tek bir ücretsiz kota dolunca bütün kullanıcılar "kota doldu" görüyordu. Kullanıcı
  [awesome-free-llm-apis](https://github.com/mnfst/awesome-free-llm-apis) (CC0) listesinin kullanılmasını istedi.
- **Karar:** Liste bir kütüphane değil, sağlayıcı kataloğu. Bu yüzden "kurulum", sunucuya küçük bir
  sağlayıcı kataloğu eklemek demek (`proxy-vercel/lib/providers/`, `backend/.../Providers.kt`):
  Groq, OpenRouter, NVIDIA NIM, Cloudflare Workers AI ve Google Gemini. Hepsi OpenAI uyumlu.
  Model rolleri `sağlayıcı:model` biçiminde yazılıyor ve var olan model sırası sağlayıcılar arasında da
  çalışıyor: 429/5xx alınınca sıradaki adaya geçiliyor. Uygulama (APK) değişmedi.
- **Kurallar:** Yalnızca anahtarı ayarlı sağlayıcı kullanılır. Ücretsiz katman kuralı korunur:
  OpenRouter'da yalnızca `:free`, `PAID_MODELS` hariç. İstemleri eğitimde kullanabilen sağlayıcı
  (Gemini) varsayılan olarak kapalı (`ALLOW_TRAINING_PROVIDERS`). Model kimlikleri koda gömülmez.
- **Alınmayanlar:** Cohere (yalnızca ticari olmayan kullanım), kart doğrulaması isteyenler
  (Aion Labs, AxForge), anahtarsız/anonim uç noktalar (kötüye kullanım kontrolü yok; Kilo, LLM7, OVH),
  kimlik doğrulaması isteyen Çin sağlayıcıları (ModelScope, SiliconFlow), Z AI (veri yerleşimi belirsiz).

## D29 — Kütleçekim Sapanı: el yapımı bölümler, testle kanıtlanan çözülebilirlik

- **Karar:** Yörünge temalı yeni oyun olarak "Kütleçekim Sapanı" seçildi (brief'teki Yörünge Ustası /
  Sapan / Gelgitten Kaçış / Diskin Mimarı adayları arasından). Tek atışlık bir bulmaca; hassas, sürekli
  dokunmatik kontrol istemiyor, TalkBack ile düğmelerden oynanabiliyor ve var olan Compose Canvas +
  sabit adımlı fizik düzenine (D23) yeni çerçeve eklemeden oturuyor.
- **Fizik:** 120 Hz sabit adım, her adım iki yarım adımlı simplektik Euler; yumuşatılmış Newton çekimi.
  Gezegen konumları zamanın saf fonksiyonu, bu yüzden bir atışın sonucu yalnızca nişan ve atış anına
  bağlı. Önizleme, oyunla aynı integratörü kullanıyor (ayrı "yaklaşık" yol yok); çizim son iki adım
  arasında ara değerle yapılıyor (90/144 Hz'de takılmasın diye, 0.2.3'teki düzeltmeyle aynı yöntem).
- **Bölümler:** Prosedürel üretim yerine 8 el yapımı bölüm. Birim testi her bölümde kazanan ve 3 yıldızlık
  bir atış arıyor; parçalar, sağlam (komşu nişanları da kazanan) bir atışın yolu üzerine yerleştirildi.
  Kazanma oranı nişan ızgarasının %1–3'ü; önizleme olmadan zor, önizlemeyle adil.
- **Pil:** Hareketsiz bölümlerde nişan alırken kare döngüsü durur, yalnızca dokunuşta yeniden çizilir.
  Oyun açıkken 3D kara delik sahnesi çizilmez (`SceneFocus.COVERED`).
- **Alınmayanlar:** Günlük görev havuzuna eklenmedi (mevcut günlerin görev listesini değiştirirdi);
  gezegenlerin ana sahnede kendiliğinden yörüngeden çıkıp diske düşmesi eklenmedi: ana ekranda dikkat
  dağıtır, aynı anlatım sohbet silmede (D26) ve bu oyunda zaten var.

## D30 — Beklerken oyna

- **Karar:** İstekler `EfAiServices` uygulama kapsamında yürüdüğü için ekrandan çıkınca iptal olmuyor.
  Sohbette istek sürerken "Beklerken oyna" gösteriliyor; oyun ekranlarındayken tamamlanan yanıt için
  kökte küçük bir işaret çıkıyor. Bildirim (notification) kullanılmadı: uygulama zaten önde, izin
  gerekmesin ve sohbet içeriği bildirime düşmesin.


## D31 — Kod blokları: kopyalama, bağlantılar, yeniden üretme

- **Karar:** Kod blokları kendi başlığında dil etiketi ve "Kodu kopyala" düğmesiyle çiziliyor. Başlık seçilebilir
  metnin dışında. Düğme fence'ler arasındaki metni olduğu gibi panoya yazıyor ve pano geri okunarak doğrulanıyor.
  120 satırdan uzun bloklar önce önizleme olarak gösteriliyor.
- **Neden:** Kod, sohbetin ana kullanımlarından biri. Ham Markdown'ı kopyalamak, ters tırnakları ve liste
  girintisini de kopyalıyordu.
- **Alternatifler:** Sözdizimi renklendirme. Eklenmedi: bağımlılık ve bakım yükü getiriyor, kopyalama
  güvenilirliğine katkısı yok. Dosya olarak indirme: izin ve depolama akışı gerektiriyor, sonraya bırakıldı.
- **Yeniden üret:** Son metin yanıtını siler ve yenisini ister. Eski sürümler saklanmıyor; sürüm geçmişi
  sonraya. Nesneye dönüşmüş yanıtlar yeniden üretilmiyor, kaydedilmiş nesne sahipsiz kalmasın.

## D32 — Skiller

- **Karar:** `npx skiller@0.11.1 init` ile `AGENTS.md` ve `.agents/skiller.toml` eklendi; ajanlar
  `claude-code` ve `codex` ile sınırlandı. `skiller apply` sonucu **tutulmadı**.
- **Neden:** `apply`, `.claude/skills/*` klasörlerini `.agents/skills`'e sembolik bağlantıya çevirdi ve
  SKILL.md ön bilgisini yeniden yazdı. Bu, SHA-256 ile doğrulanmış `efai-ascension` dosyasını değiştirdi.
  Windows'ta git sembolik bağlantıları düz metin olarak çıkarıyor. Ayrıca `--dry-run`, `.claude/skills`'i
  `.gitignore`'a eklemeyi öneriyordu. Orijinal dosyalar kaynaklarından geri yüklendi; SHA-256 değerleri tuttu.
- **Sonra:** Skiller sembolik bağlantısız (kopya) kipi sunarsa yeniden değerlendirilecek.

## D33 — Baseline Profile

- **Karar:** `:baselineprofile` modülü (androidx.benchmark 1.5.0) açılış, ana sahne, sohbet ekranı ve altı
  oyunun ilk saniyelerini kaydediyor. Profil `app/src/release/generated/baselineProfiles` altında depoda
  tutuluyor; derleme yalnızca dosyayı okuyor (`automaticGenerationDuringBuild = false`). `profileinstaller`,
  Play dışı kurulumlarda da profili uyguluyor.
- **Neden:** Emülatör izinde ilk oyun karelerindeki 115 ms'lik karenin nedeni JIT'ti; AOT ile 42–48 ms'ye indi.
- **Maliyet:** `profileinstaller` ~30 KB. Profil, uygulama akışı değişince yeniden üretilmeli.

## D34 — Low/Medium disk dokusu kenar yumuşatma

- **Karar:** Disk gürültü dokusunun mip seviyesine kademe başına sapma eklendi (Low +1,0, Medium +0,5,
  High/Ultra 0). Diski ikinci kez kesen, yani kara deliğin çevresinden dolaşan ışığa +0,75 eklendi.
  Filament kontrast eğrisi kaba mip'lerde gevşiyor. Foton halkası en az bir piksel genişliğinde, toplam
  enerjisi aynı.
- **Neden:** Low (render ölçeği 0,44) ve Medium (0,58) kademelerinde mercek yayında moiré ve basamaklı
  kenar vardı. Ek maliyet yok: aynı tek doku okuması.
- **Alternatif:** Kompozit geçişinde bikübik büyütme. Tam ekran ek örnek gerektiriyor; Low'un amacına aykırı.

## D35 — 0.3.0 görsel restorasyon: 0.2.3 karakteri, yapay halka yok

- **Bulgu (ölçümle):** Aynı dondurulmuş kare (`scripts/visual/capture.sh`) 0.2.3 ve 0.2.4 shader'larıyla
  karşılaştırıldı. 0.2.4'te gölgenin çevresinde her yönde aynı parlaklıkta, gri, yumuşak kenarlı bir çember
  vardı. Cevap gelince parlayan halka da ayrı bir ekran yarıçapında çiziliyordu. İkisi de diskten bağımsız
  boyanmış şekillerdi. Ayrıca D34'ün kontrast gevşetmesi High/Ultra'da bile doğrudan disk görüntüsünü
  yumuşatıyordu.
- **Karar:**
  1. Boyanmış iki halka kaldırıldı. Foton halkası artık `photonRing()` içinde fiziksel olarak hesaplanıyor:
     ışık, foton küresini (r = 1,5 Rs) sıyırıp kaçan, iç diskin kendi ışığı. Diskin hareketine göre Doppler
     ile parlıyor (yaklaşan taraf ~2 kat parlak; diskin kendisiyle aynı yön). Kritik çarpma parametresinin
     hemen dışında, b_c'nin ~%0,6'sı genişliğinde ince bir bant. Öndeki disk onu örtüyor. Disk enerjisi
     sıfırsa halka da yok. Cevap anındaki vurgu aynı halkanın parlaklığını en fazla 1,6 katına çıkarıyor;
     ikinci bir halka çizilmiyor.
  2. Doğrudan görüntüde kontrast gevşetmesi ve kademe mip sapması kaldırıldı. 0.2.3'ün filament netliği
     geri geldi. Gevşetme yalnızca merceklenmiş görüntülerde (k > 0) kaldı; moiré yalnızca orada görülmüştü.
  3. 0.2.3'teki Low'un çamurlu kahverengi halesi geri gelmedi (D34'teki ışıma düzeltmesi korundu).
- **Doğrulama:** Bağımsız iki yakalama arasındaki ortalama fark ≤ 0,24/255 (deterministik). Kademe
  tutarlılığı (Ultra'ya göre ortalama fark): Low 11,54 → 5,83, Medium 5,55 → 2,13, High 2,86 → 1,71.
  Görsel: `docs/visual-baseline/compare_0.2.3_vs_0.3.0.png`.

## D36 — Işın integratörü: velocity Verlet ve yumuşak adım

- **Bulgu (ölçümle):** `scripts/visual/geodesic_check.py`, shader'ın integratörünü aynı kamerada ince adımlı
  bir RK4 referansıyla karşılaştırıyor. Yarı-örtük Euler, merceklenmiş görüntüyü (diskin altından dolaşan
  ışık) belirgin biçimde yanlış yere koyuyordu: medyan yarıçap hatası Ultra 0,20, High 0,27, Medium 0,40,
  Low 0,84 Rs. Kademeler arası "şekil farkı" fizik değil, sayısal hataydı. r = 4 ve 9'da sıçrayan adım
  katsayısı ise komşu piksellerin hatasını sıçratıyor, alt yayda testere dişi kenar oluşturuyordu.
- **Karar:** Kick-drift-kick velocity Verlet (ikinci derece, adım başına yine tek ivme hesabı; bir önceki
  ivme saklanıyor) ve smoothstep ile sürekli adım katsayısı.
- **Sonuç:** Medyan merceklenmiş yarıçap hatası Ultra 0,008, High 0,015, Medium 0,032, Low 0,105 Rs (~20 kat
  daha az). Doğrudan görüntü p95 hatası High 0,19 → 0,019. Testere dişi kenar kalktı. Denenip bırakılanlar:
  Hermite kesişim interpolasyonu (ölçülebilir fark yok) ve kesişimde 4 alt adım (Verlet ile gereksiz).
- **Maliyet:** Adım başına ivme hesabı sayısı aynı, döngüde bir vec3 fazla. Emülatörün GPU zamanlaması
  farkı ölçemeyecek kadar gürültülü; gerçek cihazda ölçülmedi.

## D37 — Sohbet görünümünde 3D avatar gizleniyor

- **Bulgu:** Sohbet ekranında (CONTENT odağı) avatar üst çubuğun arkasında kalıyor, "Fast" düğmesi ve
  menünün üstüne biniyordu.
- **Karar:** Avatar CONTENT odağında yumuşakça kayboluyor. Yanıt satırında avatarın rozeti zaten var. Ana
  ekran ve avatar düzenleyicide değişiklik yok. Avatar çizilmediği için SDF geçişi de atlanıyor (sohbette
  daha az GPU işi).

## D38 — Görsel regresyon araçları

- **Karar:** Yalnızca geliştirici derlemesinde, sistem özelliğiyle açılan `EfAiFreeze` bayrağı. Sahne
  zamanını, disk fazını ve yörünge kaymasını sabitliyor; kamera parametrelerini log'a yazıyor. Araçlar:
  `scripts/visual/capture.sh` (her kademeyi sabitleyip ekran görüntüsü), `compare.py` (taban çizgisine ve
  Ultra'ya göre eşikli karşılaştırma, çıkış kodu 1 = değişti), `geodesic_check.py` (integratör doğruluğu).
  Taban çizgisi `docs/visual-baseline/`.
- **Neden:** Görsel değişikliklerin öznel değerlendirmeyle kabul edilmemesi için.
- **Sınır:** Emülatör görüntüsü ile karşılaştırılıyor. Başka bir GPU ya da çözünürlükte taban çizgisi
  yeniden alınmalı. Bayrak release kullanıcısı için etkisiz: ancak `adb setprop` ile açılıyor ve `EfAiPerf`
  ile birlikte çalışıyor.

## D39 — Keşif modu: gerçek kamera yakınlaşması, histerezisli eşik

- **Karar:** Yakınlaştırma görüntü ölçeklemesi değil; kamera mesafesi `26 / zoom`. Sınırlar 0.75–4.4.
  Keşif moduna 1.6'da girilir, 1.4'ün altında çıkılır (eşikte titreme yok). Yakınlaştıkça kamera +9°'ye
  kadar yükselir; diskin üstünden bakış merkezi siyah bir duvara dönüştürmüyor.
- **Yumuşaklık:** Log-zoom uzayında kritik sönümlü yay (`ZoomSpring`, sertlik 9). Kare hızından bağımsız
  (testte 30/60/120 Hz aynı sonuca yakınsıyor). Hızlanma ve yavaşlama yayın kendisinden geliyor.
- **Gizleme:** Kapılar, etiketler, avatar, parçacıklar ve sohbet gezegenleri `exploreMix` ile sönüyor;
  silinmiyor, durumları korunuyor, alfa 0 iken hiç çizilmiyor. Üst çubuk ve yazma alanı gizleniyor; yerine
  tek satırlık keşif göstergesi (canlı bölge) ve "Keşiften çık" düğmesi geliyor.
- **Girdi:** Tek parmak keşifte kara deliğin etrafında döner (yaw/pitch, ±28°), iki parmak pinch. Ayrıca
  +/− düğmeleri (44 dp, TalkBack etiketli) pinch yapamayanlar için eşdeğer.
- **Alternatif:** Zoom'u Compose `graphicsLayer` ölçeğiyle yapmak. Reddedildi: merceklenme ve parallax
  değişmez, piksel bulanıklaşır.

## D40 — Olay ufku girişi: mevcut açılış dalışının yeniden kullanımı

- **Karar:** Zoom kritik eşiği (3.9) geçince 900 ms'lik bir "çekim" başlar: zoom 5'e hızlanır, merceklenme
  %25'e kadar güçlenir, foton halkası vurgulanır. Ardından mevcut açılış sinemasının SHORT varyantı, kameranın
  o anki mesafesine en yakın kareden (`shortStartFor`) 350 ms çapraz geçişle devralır. Kesme anında zoom 1'e,
  mod ORBIT'e döner; kullanıcı başlangıç sahnesinde kalır. Azaltılmış harekette REDUCED varyantı kullanılır.
- **Neden:** Yeni bir sinema yazmak yerine test edilmiş, kare hızından bağımsız akışı yeniden kullanmak.
  Sert kesme yok.
- **Kurgu:** Ufkun "içine girme" sanatsal bir geçiştir; fiziksel bir iddia değildir (BLACK_HOLE_MODEL).
- **Güvenlik:** Giriş sırasında zoom/look/çıkış komutları yok sayılır; dokunma geçişi atlar.

## D41 — Sohbet gezegenleri: tohumdan yörünge, eşikli boyut

- **Yörünge:** Yalnızca konuşmanın `orbitSeed` değerinden (SplitMix64). Kapıların karşı tarafında 180±10°,
  yarıçap 31–38, diskin üstünde 3–10.5 birim yükseklik. Başka bir gezegen eklenince ya da silinince diğerleri
  kımıldamaz. En fazla 8 gezegen (önce sabitlenenler, sonra en yeniler).
- **Boyut:** Hacim = karakter + 160 × mesaj. Beş kademe (0/1500/5000/16000/50000), yarıçap 0.32–1.15.
  Gezegen yalnızca kademe atlayınca büyür; renderer yarıçapı saniyede 1.8 katsayıyla yumuşakça yaklaştırır.
  Elle boyut seçildiyse otomatik büyüme onu asla ezmez.
- **Görünüm:** Beş yüzey (bantlı, kayalık, buz, okyanus, lav), atmosfer, ışık, halka, üç stil. Renk varsayılan
  olarak konudan (`contentHue`). Shader dizileri 12 → 24 örneğe büyüdü; ek uniform tek `vec4` dizisi.
- **Alternatif:** Sürekli (kademesiz) büyüme. Reddedildi: her mesajda titreyen boyut göz yoruyor.

## D42 — Gezegen görünümü kalıcılığı: Room v2

- **Karar:** Yeni `planet_looks` tablosu, `MIGRATION_1_2` ile (mevcut veriler korunuyor). Kullanıcı adı
  şifreli (`ContentCipher`), diğer alanlar içerik olmayan görünüm ayarları. İstatistikler ayrı saklanmıyor:
  SQL `COUNT` ve `SUM(LENGTH(content))` ile tamamlanmış/iptal edilmiş mesajlardan hesaplanıyor.
  Keystore şifreli metinde uzunluk, base64 ve IV/etiket payı çıkarılarak tahmin ediliyor (değer başına
  ±2 karakter).
- **Silme:** Konuşma silinince ve "Tüm verileri sil"de görünüm de siliniyor.

## D43 — Kara delik laboratuvarı: Blender'da referans, uygulamada önceden hesaplanmış geodezik tablo

- **Karar:** `Pagae_Blender_Lab/` ayrı, tekrar üretilebilir bir üretim laboratuvarı. Blender 5.3 Cycles'ta OSL
  ile tam Schwarzschild geodezik referansı (4 profil, 4 bakış, yaklaşma/yörünge/disk animasyonları, 4K Ultra)
  ve uygulamanın tükettiği veriler orada üretiliyor: `geodesic_v2.bin` (foton yörüngesi tablosu) ve
  `sky_band.png` (galaktik bant + nebula). `Scripts/export_android.py` bunları `core/scene/src/main/assets/lab/`
  altına kopyalıyor, her profil için `Exports/<Profil>/manifest.json` yazıyor.
- **Neden tablo:** Telefonda ışını adım adım yürütmek ya pahalı (Ultra 110 adım) ya da kaba (Low 34 adım,
  gölge altındaki merceklenmiş "bacakları" kaçırıyordu). Tablo ile her disk kesişimi tek doku okumasıyla
  bulunuyor: hem daha doğru (RK4'e göre en kötü %0,31) hem emülatörde Medium/Low'da ~%20–30 daha ucuz.
- **Satır aralığı:** Kritik b_c çevresinde logaritmik. Doğrusal aralıkta b_c yakınındaki hata %17'ye
  çıkıyordu.
- **Alternatifler:** GLB mesh (reddedildi: merceklenmiş görüntü tek bakış açısında doğru olur), video/doku
  (reddedildi: simülasyon gibi sunulamaz), Vulkan compute (gereksiz; GLES3 dokusu yetiyor).
- **Lisans:** İncelenen referans projelerden (ör. GPL'li kara delik stüdyoları) kod alınmadı; yalnız kamuya
  açık fizik. Tüm laboratuvar varlıkları bu projede üretildi.

## D44 — Durağan gözlemci ve tam kırmızıya kayma

- **Karar:** Kamera sonlu uzaklıkta durağan gözlemci. Teğet yön `√(1 − Rs/r)` ile düzeltiliyor; disk
  parlaklığı tam `g⁴`, `g = √(1 − 1,5/r)/(1 − Ω L_z)`. 0.3.0'daki yumuşatılmış üs ve 0,9 hız çarpanı kaldırıldı.
- **Neden:** Düzeltmesiz model gölgeyi yakın kamerada %6,6 büyük çiziyordu. Ölçülen hata artık ±%0,02.

## D45 — Çekim hissi, yuvarlak siluet, karakterin sahneye bağlanması (kullanıcı geri bildirimi)

- **Geri bildirim:** "Dönme hissini, çekim gücünü hissedemiyorum; önceki tam yuvarlaklık daha iyi" ve
  "hareket ettirmeme rağmen karakter aynı yerde kalıyor".
- **Karar:** Boşta yörünge hızı 0,018 → 0,05 rad/s; disk ve toz dönüş saati 0,9 → 2; parçacıkların %30'u
  içe sarmal çiziyor (azaltılmış harekette kapalı). İkinci ve sonraki merceklenmiş görüntüler b_c'nin hemen
  dışındaki bantta soluyor (siluet yuvarlak). Karakter, kara deliğin ekran konumunu izliyor ve telefon
  eğildiğinde ön plan paralaksıyla hafifçe kayıp dönüyor.

## D46 — Olay ufku girişi soru geçişini oynatıyor

- **Kullanıcı isteği:** "Kara deliğin içine girdiğimizde soru sorduğumuzdaki o içine girme animasyonu
  canlansın ve öyle ana ekrana atsın."
- **Karar:** Yeni `CinematicEvent.HorizonEntry`. Zoom çekimi yaklaşma aşaması sayılıyor; ardından aynı
  `WORMHOLE_TRANSIT` (1,5 s) ve `ANSWER_EMERGENCE` (1,25 s), iniş ev yörüngesinde (`IDLE_ORBIT`). Zoom'dan
  tünele 600 ms'lik devirde kamera uzaklığı korunuyor (sıçrama yok); geçiş boyunca gezegenler ve karakter
  gizli. Atla → ev yörüngesi. Bir soru sinemasının ortasında yok sayılıyor; azaltılmış harekette doğrudan
  ev. Açılış dalışı yalnızca azaltılmış hareket için yedek.

## D47 — Akıllı ilk profil ve yüksek yenileme hızı

- **Karar:** `DeviceTiering` (domain, birim testli) GPU ailesini GL_RENDERER'dan sınıflandırıyor (Adreno,
  Mali/Immortalis, Xclipse, PowerVR, Maleoon), RAM ile tavanlıyor; GPU bilinmiyorsa RAM + medya performans
  sınıfı, HIGH için Vulkan 1.1 donanım desteği aranıyor. GPU adı ilk GL bağlamında okunup saklanıyor; o ana
  kadar ölçüm kademeyi değiştirmediyse başlangıç kademesi düzeltiliyor. AUTO asla Ultra'da başlamaz.
- **Yüksek yenileme:** Ultra, 90/120 Hz ekranlarda soğukken, pil tasarrufu kapalıyken ve bütçe tutuyorsa
  ekran hızında çiziyor (API 31+ `Surface.setFrameRate`, yalnızca kesintisiz geçiş). Bütçe 1,5 s kaçarsa önce
  bu artı bırakılıyor (5 dk), kademe sonra düşüyor.
- **Render ölçekleri** (tablo ucuz olduğu için yükseltildi): Ultra 0,90/1440, High 0,76/1152, Medium
  0,62/900, Low 0,48/680.
- **Sınır:** Sınıflandırma sezgisel; çalışan kademeyi asıl belirleyen ölçülen kare süresi, ısı ve pil.
  Gerçek cihazda doğrulanmadı (yalnız emülatör).

## D48 — Tek tema seçimi: arayüz + gökyüzü

- **Karar:** Eski sahneye özel "ortam teması" kaldırıldı; yerine `AppTheme` geldi. Tek seçim hem Compose
  arayüzünün tüm renklerini hem sahnenin sisini, renk düzeltmesini, doygunluğunu ve (Kar yağışı'nda) karı
  değiştiriyor. 9 tema: Olay ufku (varsayılan, eski görünüm), Gece yarısı, Altın saat, Kiraz kırmızısı,
  Kar yağışı, Espresso, Okyanus derinliği, Lavanta sisi, Orman.
- **Gerekçe:** İki ayrı tema seçeneği kullanıcıyı uyumsuz eşleşmelere (ör. açık arayüz + kızıl sis) itiyordu.
  Eski ortam teması da galaktik banda çok sönük bir renk veriyordu; neredeyse görünmüyordu (kullanıcı
  geri bildirimi). Artık sis gökyüzü dokusunun parlaklığına ve gürültüye bağlı, renk düzeltmesi tüm kareye
  uygulanıyor.
- **Alternatifler:** Arayüz ve sahne temasını ayrı tutmak (reddedildi: karmaşık, uyumsuz); her temanın açık
  ve koyu sürümü (yalnızca açık temalara "gece sürümü" eklendi; koyu temalar doğası gereği koyu).

## D49 — Token mimarisi: CompositionLocal palet + illüstrasyon renkleri ayrı

- **Karar:** `EfAiPalette` (rollerle adlandırılmış renkler) `LocalEfAiPalette` ile sağlanıyor; `EfAiColors`
  alanları artık bu paletten okuyan `@Composable` getter. MaterialTheme renk şeması aynı paletten
  üretiliyor. Oyun çizimleri ve gezegen renkleri `ArtColors`'a taşındı (temayla değişmez).
- **Gerekçe:** Önizlemeler farklı bir temayı alt ağaçta gerçek bileşenlerle çizebiliyor; tema geçişi tek
  yerden animasyonlu. Global değişken yaklaşımı önizlemeleri imkânsız kılardı.
- **Sonuç:** Ekran kodunda sabit arayüz rengi kalmadı (grep ile denetlendi). Sahne üstündeki rotalar
  `OnScene` ile açık içerik rengi kullanıyor; paneller kendi metin rengini veriyor.

## D50 — Unslop uygulaması

- **Karar:** heydamir/unslop (commit 896748a, CC BY 4.0) değiştirilmeden `.claude/skills/unslop/` altına
  kopyalandı; `claude plugin install` CLI'si bu makinede yoktu (README'nin desteklediği kopyalama yolu).
  Geçişler elle uygulandı: tek nötr rampa + tek vurgu, üç metin rolü, büyük harfli bölüm başlıkları yerine
  cümle düzeni, ağırlık 600 üstü yok, iç içe yuvarlak kartlar yerine ayraçlı düz listeler (cevaptaki geniş
  tablolar, alıntılar), gökkuşağı gradyanlı avatar halkası yerine düz vurgu halkası, yapay zekâ için ✨
  ikonu yerine kalem ikonu, tek hareket eğrisi.
- **Korunan:** Kara delik sahnesi, logo ve ürünün ses tonu; yalnızca arayüz katmanı sadeleştirildi.

## D51 — Shader kaynak testi

- **Karar:** `ShaderSourceTest` (core:scene, JVM) `common.glsl` ile her fragment shader'da aynı imzalı
  fonksiyonun ve her shader'da aynı uniform'un iki kez tanımlanmasını yakalıyor.
- **Gerekçe:** Tema işinde `vnoise3` hem `common.glsl`'de hem `blackhole.frag`'da tanımlanmıştı; cihazda
  derleme hatası uygulamayı 2D yedek sahneye düşürdü. Emülatörde fark edildi, düzeltildi ve test eklendi.

## D52 — Duruma göre seçen yapay zekâ yönlendirici (D28'in devamı, yalnızca `proxy-vercel`)

- **Karar:** Sabit yedek sırası yerine puanlama: rol uygunluğu, hız ya da nitelik, Türkçe, ölçülen gecikme, hata oranı
  ve kota. Engelleme yalnızca sağlayıcının bildirdiği ("doğrulanmış") kota ile yapılır; tahminler sırayı düşürür.
- **Ücret:** `ALLOW_PAID_MODELS=true` olmadan ücretli model seçilemez. Gemini anahtarının faturalı olup olmadığı
  anlaşılamadığı için `GEMINI_TIER` açıkça yazılmadan Gemini kapalıdır. NVIDIA ücretli sayılır.
- **Gizlilik:** Belge ya da kişisel not içeren istek, ücretsiz katmanda istemleri kullanabilen sağlayıcıya gitmez.
  OpenRouter'a `data_collection: deny` gönderilir. Kayıtlara ve KV'ye istem, yanıt ya da anahtar yazılmaz.
- **2026-12-27:** Gemini ve OpenRouter sunucu sahibi tarafından açıldı; `PRIVACY.md` buna göre güncellendi.
- **Kapsam dışı:** Ktor `backend/` eski zinciri kullanır.
