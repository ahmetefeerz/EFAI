# Changelog

Biçim: [Keep a Changelog](https://keepachangelog.com/), sürümleme: SemVer.

## [Unreleased]

## [0.2.3] — Yayınlanmadı

### Düzeltildi
- **Kara deliğin merkezi tamamen karanlık.** Disk tozu parçacıkları, görünüm çevrilince (kara delik ekran
  merkezinden kayınca) gölgenin üstüne çiziliyordu. Gizleme artık ekran merkezine göre değil, 3D görüş
  çizgisinin deliğe en yakın geçişine göre yapılıyor (ana gölgeyle aynı kriter). Gölge kenarı ile diskin iç
  görüntüsü arasındaki ince mercek bandında yıldızlar ve toz yumuşakça sönüyor.
- **Oyunlarda takılma.** Foton Kanadı, Ufuk Koşusu ve Kuasar Yolu fiziği sabit 120 Hz adımla ilerliyor. 90 ve
  144 Hz ekranlarda karelere 1 ya da 2 adım düzensiz düştüğü için hareket titriyordu. Çizim artık son iki
  adım arasında ara değerle yapılıyor; fizik ve testlerin istediği belirlenimcilik aynı kaldı. Kuasar
  Yolu kamerası kare hızından bağımsız izliyor.
- **Oyun sırasında 3D sahne durduruluyor.** Tam ekran oyunlar opak olduğu halde arkadaki kara delik tam
  hızda çiziliyordu; artık oyun açıkken sahne çizimi duruyor (GPU ve ısı yükü).
- İmzalama betiği: yanlış şifrede artık "anahtarı sil" önermiyor (anahtar Play'de kullanılıyor).

## [0.2.2] — Yayınlanmadı

### Eklendi
- **Yanıtı bildir:** her yapay zekâ yanıtı uygulama içinden bildirilebiliyor. Beş neden, isteğe bağlı not ve
  yanıt metnini ekleme seçeneği var; sohbetin geri kalanı gönderilmez. Sunucuda `POST /v1/report`
  (oturum jetonu, saatte 20, KV deposu ve/veya operatör webhook'u). Google Play yapay zekâ içerik politikası için.
- Gizlilik politikası (`PRIVACY.md`, Türkçe/İngilizce).
- **Sunucu: ek ücretsiz sağlayıcılar.** Groq kotası dolunca istek, anahtarı ayarlıysa OpenRouter (`:free`),
  NVIDIA NIM veya Cloudflare Workers AI'ya geçebiliyor. Roller `sağlayıcı:model` biçiminde yazılıyor.
  İstemleri eğitimde kullanabilen Gemini yalnızca açık izinle çalışıyor. Proxy 1.4.0, Ktor sunucusu 1.4.0.

### Düzeltildi
- Release lint: karakter stüdyosunda yapılandırmaya duyarsız `getString` çağrıları.

## [0.2.1] — Yayınlanmadı

### Eklendi
- **Gerçek 3D gezegenler:** bölüm gezegenleri artık kara deliğin çevresinde 3D uzayda, farklı
  yörünge yarıçapı ve büyüklükte duruyor; gerçek kamera ile perspektif projekte ediliyor. Kara
  deliğin arkasındaki dev gezegenler diskin ışığının *altında* kalıyor; aradakiler diskten arkadan
  aydınlanıp atmosfer kenarı parlıyor. Kamera arkasındaki ve gölgenin arkasındaki cisimler çizilmiyor
  ve dokunulamıyor.
- **Bakış yönü:** ana ekranda sürükleyerek bakış yönünü çevirme (yörünge değişmez); yan tarafta bir
  uydu ve kameranın arkasında bir gaz devi yalnızca o yöne bakınca görünür. Bırakınca 6 sn sonra
  yumuşakça kara deliğe döner; çift dokunuş hemen döndürür. Sinematiklerde ve başka ekranlarda
  otomatik ortalanır.
- **Sohbet silme = kara deliğe çekilme:** silinen sohbet kartı hızlanarak kara deliğe doğru çekilip
  küçülür; sahnede o sohbetin rengindeki cisim spiral çizerek düşer, gelgit etkisiyle uzar ve foton
  halkası bir kez yumuşakça parlar. 6 saniyelik **Geri al**; veri ancak süre dolunca silinir
  (uygulama kapanırsa sohbet silinmemiş kalır). Hareket azaltmada kısa bir solma.

### İyileştirildi
- Telefonda High kademe kare süresi ~20 → ~16,5 ms (aynı ısıda, sıcak cihaz): gezegenler tam ekran
  geçişten çıkarılıp kendi küçük instanced geçişine alındı; gölgeye düşen ışınlar disk iç kenarından
  sonra erken bitiyor; opak diskin arkasındaki yıldızlar hesaplanmıyor.
- Disk dokusu önceden pişirilmiş mipmap'li gürültü dokusundan örnekleniyor (uzak diskte titreme/moiré yok).

### Düzeltildi (stüdyo)
- Karakter stüdyosundan dönünce ana ekranın son karede donup kalması (sahne "örtülü" iken kare hızı 0'a iniyor ve bir daha uyanmıyordu). Kara delik yukarıda, avatar dev boyutta ve gezegenler görünmez kalıyordu.

### Eklendi (stüdyo)
- Stüdyoda tasarlanan 3D karakter artık EfAi'nin ana karakteri olabiliyor: "EfAi karakterim yap". Ana ekranda gerçek 3D model olarak, disk ışığıyla aydınlatılarak ve ruh haline göre (el sallama, düşünme) hareket ederek görünür. Karakter editöründe aktif karakter ve "Klasik figüre dön" seçeneği.

## [0.2.0] — Yayınlanmadı

### Eklendi
- **Logo ve marka:** eğik kara delik işareti; uyarlanabilir simge (arka plan + tek renk katmanı),
  açık/koyu zeminde okunur; ana ekran, ayarlar, avatar tanıtımı ve kozmik fotoğraf filigranında.
- **Oyun merkezi:** üç yeni özgün oyun — Foton Kanadı (uçuş, çekim kuyuları), Kuasar Yolu
  (6 bölümlük platform: çift zıplama, hareketli platform, lazer, dron, düşük yerçekimi), Ufuk Koşusu
  (3 şerit, 5 bölge, kalkan/mıknatıs). Ortak skor/rekor/istatistik, isteğe bağlı günlük görevler,
  başarımlar, kozmetik kilitler, ses/titreşim, duraklat/yeniden başlat. Fizik 120 Hz sabit adımlı
  (kare hızından bağımsız); uygulama arka plana geçince oyun duraklar.
- **3D Karakter Stüdyosu:** cihazda prosedürel üretilen gerçek 3D astronot/robot (kask, vizör, gövde,
  kollar, eldiven, bacak, bot, sırt çantası, aksesuarlar). 360° döndürme, iki parmakla yakınlaştırma,
  çift dokunuşla sıfırlama, 45° döndürme düğmesi; PBR malzeme, 4 ışık ön ayarı, zemin gölgesi.
  Birden fazla karakter kaydı (küçük resimli), silme onayı, rastgele üretim, glTF 2.0 (GLB)
  paylaşma/dosyaya kaydetme.
- **Google Play görselleri** 6 dil için (`docs/play/`): 512 simge, 1024×500 tanıtım görseli,
  gerçek ekranlardan 6 telefon görseli; yuva eşlemesi ve mağaza metinleri.
- Çok dilli AI kontrolü: `scripts/ai_language_check.py`, rapor `docs/ai-tests/REPORT.md` (71/72).

### Düzeltildi
- Arapçada "354 / 1000" gibi sayaçlar ters okunuyordu (bidi); LTR yalıtımı eklendi.
- Stüdyo "Dosyaya kaydet" düğmesi Fransızca/İspanyolcada kırpılıyordu.

## [0.1.0] — 2026-12-06 · GitHub sürümüne giren son eklemeler

### Eklendi
- Ses seçici: 14 doğal ses (4 HD, 8 çok dilli, 2 standart) Kadın / Erkek sekmelerinde; dokununca
  seçilir ve örnek çalar. Tanıtıma "Sesini seç" adımı (4 adım), Ayarlar'da aynı seçici.
  Varsayılan ses Ava HD. Katalog paylaşılan protokolde; Ktor ve Vercel proxy aynı listeyi kabul eder.
- Doğal okuma sesi: yanıtlar Microsoft Azure nöral sesleriyle (Türkçe: Emel / Ahmet) okunur; istek
  EfAi sunucusundaki yeni `/v1/speech` üzerinden geçer, anahtar yalnızca sunucuda. Ayarlar'da
  "Okuma sesi: Doğal / Telefonun sesi" ve "Ses: Kadın / Erkek". Sunucuda anahtar yoksa, kota
  dolarsa veya ağ hatasında telefonun sesi kaldığı yerden devam eder. Günlük karakter sınırları
  ücretsiz katmanı korur. Proxy ve Ktor backend 1.2.0.
- Sesli konuşma: mikrofona dokunup konuş, soru kendiliğinden gönderilir ve yanıt telefonun ses
  motoruyla okunur. Her yanıt için "Sesli oku" düğmesi; Ayarlar'da Kapalı / Sesli sorularda / Her
  zaman seçeneği. Cihaz içi ses tanıma tercih edilir; EfAi sesi kendi sunucusuna göndermez.
- Mesajlaşma tarzı sohbet: balonlar, saat, ✓/✓✓, gün ayırıcıları, yazıyor animasyonu, mikrofon/gönder
  düğmesi.
- Etkileşimli kara delik: uzun açılış sırasında iki parmakla yakınlaştırma, tek parmakla kamera
  yörüngesi (momentum ve sınırlarla). 8 sn dokunulmazsa ana ekrana kendiliğinden geçilir.
- AI yanıtları için Markdown görünümü: başlık, madde, alıntı, kod, tablo; 3+ sütunlu tablolar
  telefonda satır kartları olarak. Ürün denetim raporu: `docs/PRODUCT_AUDIT.md`.
- Vercel proxy (`efai-proxy.vercel.app`) canlıda; release paketleri bu adrese bağlı derlendi.
  `/v1/status` artık yalnızca evet/hayır `checks` alanı (anahtar var mı, sır ≥32 karakter mi) döner;
  hiçbir değer veya uzunluk göstermez.

- Hareketle bakış: telefon eğildiğinde kamera kara deliğin çevresinde hafifçe döner (oyun dönüş
  vektörü sensörü; ~7° yatay, ~4° dikey). Nötr duruş birkaç saniyede kullanıcıya uyar. Ayarlar ›
  Deneyim'den kapatılabilir; hareket azaltma, açılış sineması ve soru geçişi sırasında devre dışı;
  uygulama arka plandayken sensör bırakılır.

### Değişti
- Uzun açılış artık her açılışta (ve 30 sn+ arka plandan dönüşte) oynuyor; dokununca mevcut kısa
  açılışa siyah ekran olmadan, çapraz geçişle devrediyor.
- Proxy/backend prompt'u: yalnızca Markdown, HTML yok, tablolar en fazla 3 kısa sütun.
- İmzalı release paketleri (`EfAi-0.1.0-release.apk/.aab`) kullanıcının yükleme anahtarıyla üretiliyor;
  `scripts/sign-release.ps1` şifreyi yalnızca bellekte tutar ve derlemeden önce doğrular.
- Uygulama kimliği (Play paket adı) `com.ahmetefe.efai` oldu (debug: `com.ahmetefe.efai.debug`).
  Kotlin paketleri/namespace `app.efai` olarak kaldı; Play'de görünmez.

### Düzeltildi
- AI yanıtlarında ham `|` tablo metni ve `<br>` gibi HTML etiketleri görünüyordu.
- Quiz seçenekleri dokunuşa tepki vermiyordu: cevap kaydediliyor ama ekran yenilenmiyordu
  (LazyColumn öğeleri Compose'un izleyemediği düz alanı okuyordu). Oyna ve Benim Evrenim quiz
  ekranları artık Compose durumuyla çalışıyor; telefonda doğrulandı.
- Otomatik yanıt dili: model, soru İngilizce olsa bile Türkçe cevap verebiliyordu. Sistem talimatı
  hem Ktor backend'de hem Vercel proxy'de "son mesajın dilinde yanıt ver" olarak sıkılaştırıldı.
- Açılış sineması: 3 sn'lik gerçek zamanlı kara delik girişi (derin uzay → disk belirişi →
  merceklenme → parçacık girdabı → olay ufku → ana ekrana kesintisiz geçiş). Video değil; ana sahneyi
  çizen aynı renderer ile oynatılır ve karanlık merkez doğrudan gerçek ana ekrana açılır.
- Akıllı açılış politikası: ilk açılış tam (3 sn), sonrakiler kısa (0,9 sn), arka plandan dönüş yok,
  azaltılmış hareket/sinematik kapalı ise 0,45 sn sade geçiş. Dokunarak atlanabilir (TalkBack etiketi
  "Girişi atla", 6 dilde).
- İsteğe bağlı sessiz açılış sesi (cihazda sentezlenir, ek dosya yok); yalnızca ses ayarı açık, zil
  modu normal ve görüşme yokken çalar.
- Android 12+ sistem açılış ekranı siyah ve simgesiz: ikinci bir splash görünmez.

## [0.1.0] — 2026-12-06 · ilk derleme

İlk sürüm. Android emülatöründe doğrulandı; fiziksel cihazda henüz doğrulanmadı (bkz. docs/QUALITY_REPORT.md).

### Düzeltildi (emülatör doğrulaması sırasında)
- Otomatik grafik kademesi kare sınırı altında yükselmiyordu: kare aralığı yerine örneklenen gerçek
  iş süresi (`glFinish`) kullanılıyor.
- Backend, `Accept: text/event-stream` isteklerinde hata yanıtlarını 406'ya çeviriyordu.
- Tanıtım başlığı kontrastı, gölge pusu, avatar parıltı kutusu, kapı etiketi kırpılması,
  Ultra'da kromatik saçak ve disk moiresi.

### Eklendi
- Gerçek zamanlı GLES3 kara delik sahnesi, sinematik soru/yanıt akışı, Otomatik/Ultra/Yüksek/Orta/Düşük
  profiller, termal ve kare süresine göre otomatik ayar, 2D yedek sahne.
- 4 avatar ailesi ve canlı editör; disk paleti, ortam teması, parçacık yoğunluğu.
- Akışlı sohbet, iptal, tekrar deneme, kopyalama, paylaşma, yıldızlama, devam seçenekleri,
  Hızlı/Derin tercihi, Konuş/Keşfet/Üret giriş ekranları.
- Canlı yanıtlar: plan, quiz, bilgi kartları, fikir tahtası, hikâye kartı (şema doğrulamalı).
- Benim Evrenim: galaksi haritası/liste, arama, filtre, sabitleme, arşiv, silme, nesneler, dünya hafızası.
- Oyunlar: Foton Yakala, Yıldız Söndür, Bilgi Görevi (çevrimdışı).
- Sessiz eşlik (odak zamanlayıcı), konuşma tohumları, kozmik fotoğraf.
- Şifreli yerel depolama, Markdown dışa aktarma, tüm veriyi silme, ayarları sıfırlama.
- Ktor Groq proxy backend: anonim oturum, hız sınırı, günlük kota, model allowlist ve
  yönlendirici, yedek model, SSE, log redaksiyonu, Dockerfile.
