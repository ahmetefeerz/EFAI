# Changelog

Biçim: [Keep a Changelog](https://keepachangelog.com/), sürümleme: SemVer.

## [Unreleased]

### Eklendi — çok sağlayıcılı yapay zekâ yönlendirici (proxy 1.5.0)
- Sağlayıcı başına ayrı bağdaştırıcı (`proxy-vercel/lib/providers/`): Groq, Gemini, OpenRouter, Cloudflare, NVIDIA.
- `proxy-vercel/lib/router/`: model kaydı, sağlık, kota, yedekleme ve seçim. Model; role, ölçülen gecikmeye, hata
  oranına, kotaya ve isteğin gizliliğine göre seçilir. Durum KV üzerinden sunucu örnekleri arasında paylaşılır.
- Yedek modele yalnızca ilk kelimeden önce geçilir. Yarıda kesilen yanıt `done` yerine `error` ile biter.
- Aynı isteğin aynı anda iki kez gönderilmesi ikinci bir model çağrısı yapmaz; istemci kapanınca çağrı durur.
- `GET /v1/router`: yalnızca `ROUTER_ADMIN_TOKEN` ile açılan durum görünümü. Örnek ayarlar: `proxy-vercel/.env.example`.
- İstemci sözleşmesi (protokol v1) değişmedi; APK değişmedi.

### Değişti — sunucu istemi
- **EfAi kendini, Pagae'yi ve geliştiricisini tanıyor:** sistem istemine doğrulanmış bir bilgi bölümü eklendi
  (EfAi ve Pagae'nin ne olduğu, Ahmet Efe Erzurum'un eğitimi, deneyimi, projeleri ve bağlantıları). Model
  listede olmayan ayrıntı uydurmaz, kullanıcıyı geliştirici sanmaz. Uygulama ve efeerzurum.com.tr sohbeti
  aynı proxy'yi kullandığı için ikisi de etkilenir; APK değişmedi.

## [0.5.0] — 2026-12-14

### Eklendi — temalar
- **9 tema:** Olay ufku (varsayılan), Gece yarısı, Altın saat, Kiraz kırmızısı, Kar yağışı, Espresso,
  Okyanus derinliği, Lavanta sisi, Orman. Tema tüm arayüzü ve gökyüzünün havasını birlikte değiştiriyor;
  Kar yağışı'nda sahnede kar yağıyor, Gece yarısı neredeyse tek renkli.
- **Tema seçici** (Ayarlar › Görünüm): her kart o temada çizilmiş küçük, gerçek bir sohbet ekranı. Seçim
  anında uygulanır, renkler yumuşakça geçer (azaltılmış harekette anında). "Varsayılana dön" var.
- **Gece sürümü:** Açık temalar, sistem koyu moddayken koyu sürümlerine geçebilir (isteğe bağlı).

### Değişti — arayüz
- Tüm ekranlar ortak renk rolleriyle çiziliyor; ekranlarda sabit renk kalmadı. Kontrast her tema için
  testle güvencede (gövde metni ≥ 7:1).
- Daha sakin tipografi (ağırlık ≤ 500), cümle düzeninde bölüm başlıkları, cevaplarda iç içe kartlar yerine
  ayraçlı düz listeler, düz vurgu halkalı EfAi simgesi, "Üret" için kalem ikonu.
- Açık temada içerik ekranlarında koyu durum çubuğu ikonları; galaksi haritası her temada koyu pencerede.

### Düzeltildi
- Ortam teması sahnede neredeyse görünmüyordu; artık sis, renk ve doygunluk belirgin.

## [0.4.0] — 2026-12-14

### Değişti — kara delik motoru (Blender laboratuvarı)
- **Tam geodezik tablo:** Işınlar artık tüm profillerde Blender laboratuvarında önceden hesaplanmış tam
  Schwarzschild yörüngelerinden izleniyor. Gölgenin altındaki merceklenmiş disk görüntüsü ve Einstein halkası
  her profilde var; doğrudan integrasyona göre en kötü hata %0,31.
- **Doğru gölge boyutu ve renk kayması:** Sonlu uzaklıkta durağan gözlemci; tam kütleçekimsel + Doppler
  kayması (`g⁴`). Yaklaşan taraf belirgin şekilde parlak.
- **Gökyüzü:** Laboratuvarda üretilen galaktik bant ve nebula dokusu, merceklenmiş yönden okunuyor.
- **Çekim hissi:** Daha hızlı yörünge ve disk dönüşü, içe sarmal çizen toz. Siluet yine tam yuvarlak.
- **Karakter sahneye bağlı:** Kara delikle birlikte hareket ediyor, telefon eğilince hafif paralaks.
- **Olay ufku girişi:** Yakınlaştırarak girince soru sorarkenki solucan deliği geçişi oynuyor ve ana
  ekrana çıkılıyor.

### Değişti — performans profilleri
- **Akıllı ilk profil:** GPU modeli, RAM, Vulkan desteği ve medya performans sınıfına göre. Otomatik asla
  Ultra'da başlamaz; ısınınca kademe düşer.
- **90/120 Hz:** Ultra, uygun ekranlarda soğukken ekran hızında çiziyor.
- Daha yüksek render çözünürlüğü (tüm profiller).

### Eklendi (geliştirici)
- `Pagae_Blender_Lab/` (ayrı klasör): tekrar üretilebilir sahne, render, tablo, doğrulama ve dışa aktarma
  betikleri.

## [0.3.0] — 2026-12-10

0.2.4 hiç yayınlanmadı; değişiklikleri bu sürümde.

### Eklendi — Keşif modu ve sohbet gezegenleri
- **Kara deliği keşfet:** İki parmakla ya da +/− düğmeleriyle gerçek kamera yakınlaşması. Belli bir
  yakınlıktan sonra keşif modu: arayüz ve gezegenler yumuşakça gizlenir, kamera kara deliğe odaklanır, tek
  parmakla etrafında dönülür. Tek dokunuşla çıkış her şeyi geri getirir.
- **Olay ufku girişi:** Kritik yakınlıkta kısa bir çekim, güçlenen foton halkası ve açılış dalışı; ardından
  başlangıç sahnesi. Sanatsal bir geçiş; atlanabilir; azaltılmış harekette sade hali.
- **Sohbet gezegenleri:** Konuşmalar ana sahnede küçük dünyalar olarak görünür, konuşma büyüdükçe kademeli
  büyür. Dokununca açılır, basılı tutunca düzenlenir.
- **Gezegen düzenleyici:** ad, otomatik/elle boyut, renk, beş yüzey, atmosfer, ışık, halka, stil. Kalıcı
  (Room v2, ad şifreli); otomatik büyüme elle seçilen boyutu asla ezmez.

### Değişti — kara delik görsel restorasyonu
- **Foton halkası fiziksel:** Gölgenin çevresine boyanmış, her yönde aynı parlaklıktaki gri halka ve cevap
  anındaki ikinci halka kaldırıldı. Yerine, iç diskin kendi ışığından gelen, yaklaşan tarafta parlak, çok
  ince, öndeki diskin örttüğü tek halka geldi.
- **Daha doğru merceklenme:** Işın integratörü velocity Verlet'e geçti (aynı maliyet). Merceklenmiş disk
  görüntüsünün konum hatası ~20 kat azaldı. Alt yaydaki testere dişi kenar giderildi. Dört kalite profili
  artık aynı geometriyi gösteriyor.
- **0.2.3'ün disk netliği geri geldi:** Doğrudan disk görüntüsündeki gereksiz yumuşatma kaldırıldı.
  Low/Medium filamentleri keskin, moiré yok.
- Sohbet ekranında 3D avatar artık üst çubuğun arkasına binmiyor; bu görünümde gizleniyor.
- 3D desteklenmeyen cihazlardaki yedek sahnede foton halkası da ince ve soluk.

### Eklendi (geliştirici)
- Görsel regresyon: `scripts/visual/` (deterministik kare yakalama, eşikli karşılaştırma, integratör
  doğruluk testi) ve `docs/visual-baseline/`.
- `docs/BLACK_HOLE_MODEL.md`: neyin fiziksel, neyin sanatsal yorum olduğu.
- Baseline Profile artık sohbet, konuşma listesi ve ayarları da kapsıyor.


### Eklendi
- **Kütleçekim Sapanı** (yeni mini oyun, 8 bölüm): sonda bir kez fırlatılıyor; kara delik ve gezegenler
  (bazıları yörüngede dönüyor) rotayı büküyor. Geri çekip bırakarak veya erişilebilir açı/güç düğmeleriyle
  nişan alınıyor. Yolun ilk kısmı noktalarla gösteriliyor; yardımlı modda daha uzun gösteriliyor. Olay
  ufkuna düşen sonda ani yok olmak yerine gelgitle uzayıp halkaya karışıyor. Bölüm yıldızları (1 + toplanan
  parça) cihazda saklanıyor; "Yörünge ustası" başarımı eklendi. Her bölümün çözülebilir olduğu ve 3 yıldızlık
  atışın bulunduğu, oyunla aynı fizikle birim testinde doğrulanıyor.
- **Beklerken oyna:** yanıt yazılırken sohbette "Beklerken oyna" düğmesi görünüyor (oyunlar açıksa). İstek
  uygulama kapsamında sürüyor; yanıt gelince oyunun üstünde "Yanıtın hazır · Aç" işareti 10 sn görünüyor
  (TalkBack'e duyuruluyor), oyunu durdurmuyor ve kontrolleri kapatmıyor.
- `efai-blackhole-cinematics` skill dosyası depoda (`.claude/skills/`), ekip aynı sahne kurallarını kullansın.
- `benchmark` derleme türü (R8'li, profillenebilir, debug imzalı; paket `com.ahmetefe.efai.bench`): sürüm
  derlemesine yakın koşullarda ölçüm için. Mağazaya gitmez.
- **Kodu kopyala:** her kod bloğunun başlığında dil etiketi ve "Kodu kopyala" düğmesi var. Düğme yalnızca kodu
  kopyalıyor; fence ve etiket kopyalanmıyor, girinti, sekme, boş satır ve Unicode aynen kalıyor. Pano geri
  okunuyor; kopyalama başarısızsa "Kopyalanamadı" deniyor. 120 satırdan uzun bloklar önce önizleme olarak
  gösteriliyor.
- Yanıtlardaki `[etiket](https://…)` ve çıplak http(s) adresleri dokununca açılan bağlantı.
- Son yanıt için **Yeniden üret** düğmesi (nesneye dönüşmüş yanıtlar hariç).
- **Baseline Profile:** açılış, ana sahne ve altı oyun önceden derlenmiş geliyor (`profileinstaller` Play dışı kurulumda
  da uyguluyor).
- `AGENTS.md` ve Skiller yapılandırması (`.agents/skiller.toml`): ajanlar için ortak proje kuralları.

### Düzeltildi
- **Açılışta kara deliğin üstündeki koyu kuşak.** Low kademede (bloom yok) eklenen analitik parıltı tam gölge
  kenarında en parlak başlıyor, gölgenin içinde ise sıfıra iniyordu. Merkezin üstünde bulanık koyu-yeşil bir
  halka oluşuyordu. Parıltı artık koyu bandın dışından başlıyor. Gölge kenarına ince bir foton halkası
  eklendi; halka ön diskin arkasında kalıyor.
- Kod blokları: listeye girintili blok artık liste girintisi olmadan; dört ters tırnaklı blok içindeki ``` satırları
  bloğu kapatmıyor; `~~~` fence'i tanınıyor; son satırdaki boşluklar silinmiyor.
- **Low/Medium görüntü:** mercek yayındaki moiré ve basamaklı kenar giderildi; foton halkası düşük çözünürlükte
  kesik görünmüyor.
- Mesaj kopyalama başarısız olduğunda da "Kopyalandı" diyordu; artık sonucu doğru bildiriyor.
- **Ufuk Koşusu akıcılığı:** her karede yeni fırça, yol ve liste ayrılıyordu. Önbellekle ana iş parçacığı kare
  süresi p95 27,4 → 15,0 ms, p99 38,6 → 21,0 ms; 15 sn'de GC 4 → 1 (emülatör, benchmark derlemesi).
- Kök ekran ve sohbet ekranı sahne durumunu (saniyede bir yeniden yayınlanıyor) bütünüyle izliyordu. Artık
  yalnızca okudukları alanlar değişince yeniden çiziliyorlar.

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
