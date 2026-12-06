# EfAi — Ürün Denetimi, UI/UX ve Etkileşimli Kara Delik Raporu

Tarih: 2026-12-06 · Sürüm: 0.1.0 (`com.ahmetefe.efai`) · Hazırlayan: geliştirme ajanı

> **Kapsam notu.** Denetim brief'i PDF okuyucu, 3D kitap, Office belgeleri ve "Çalışma Modu"
> modüllerinden söz ediyor. **EfAi'de bu modüller yok.** Bu rapor uydurma modülleri değil,
> EfAi'nin gerçek modüllerini değerlendirir: Sohbet (Konuş/Keşfet/Üret), Benim Evrenim
> (galaksi/liste, canlı nesneler, hafıza), Oyunlar, Avatar, Ayarlar, belge ekleme (yalnızca Hızlı
> modda, metin), kara delik sahnesi ve Groq proxy'si. Brief başka bir uygulama (ör. telefondaki
> "Pagae") için yazıldıysa o uygulama ayrıca denetlenmeli.
>
> **Ölçüm notu.** Aşağıdaki FPS/süre değerleri yalnızca gerçekten ölçülenlerdir. Ölçülmeyenler
> "ölçülmedi" diye işaretlidir; tahmin başarı gibi yazılmamıştır.

---

## 1. Yönetici özeti

EfAi çalışan, imzalı paketleri üretilmiş bir üründür. Sohbet canlı Vercel proxy'si üzerinden
Groq'un ücretsiz modelleriyle konuşur ve istemcide anahtar yoktur. Kara delik sahnesi kendi
OpenGL ES 3 renderer'ında gerçek zamanlı çizilir. Oyunlar ve kayıtlı sohbetler ağsız çalışır.

**Bu turda düzeltilen kritik sorunlar (P0):**

| Sorun | Durum |
|---|---|
| AI yanıtlarında ham Markdown tablo, `|` ve `<br>` görünmesi | ✅ Yeni Markdown ayrıştırıcı + mobil tablo görünümü; proxy'ye "HTML kullanma, tabloyu kısa tut" kuralı |
| Uzun açılış yalnızca ilk kurulumda oynuyordu | ✅ Artık her açılışta ve 30 sn+ arka plandan dönüşte uzun açılış |
| Açılışa dokununca sert atlama | ✅ Dokunuş → mevcut kısa açılışa yumuşak (çapraz geçişli) devir, siyah ekran yok |
| Kara delik açılışta etkileşimsizdi | ✅ Pinch-zoom, tek parmakla yörünge, momentum; pinch asla dokunuş sayılmaz |
| Quiz şıklarına tıklanamıyordu | ✅ (önceki tur) telefonda doğrulandı |

**En büyük kalan riskler:** fiziksel cihazda kare süresi/ısı ölçümünün yapılmamış olması, tek
bir ortak Groq anahtarının kötüye kullanım riski (oran sınırlı ama kalıcı KV yok), Play Store
listesi ve gizlilik politikası URL'sinin henüz yayımlanmamış olması.

---

## 2. Teknik mimari analizi

**Yapı:** `app` + `core:{domain,data,designsystem,scene}` + 6 `feature:*` modülü + `shared:protocol`
+ `backend` (Ktor) + `proxy-vercel` (Node). Feature modülleri birbirini görmez; bağımlılık yönü
tek taraflı. Kotlin kaynağı ~10,5 bin satır (main).

| Alan | Güçlü yan | Zayıf yan / risk |
|---|---|---|
| Katmanlama | Domain saf Kotlin/JVM, birim test edilebilir (`CinematicMachine`, `IntroSequence`, `QualityGovernor`, `Markdown`) | Elle DI (`EfAiServices`): şimdilik yeterli, büyüdükçe dağınıklaşabilir |
| Sahne ↔ UI | Renderer kendi GL thread'inde; Compose'a saniyede ~1 durum; sohbet sahneyi beklemez | `SceneEngine` @Volatile alanlarla paylaşım: basit ama alan sayısı arttı; gözden kaçan yarış riski düşük ama sıfır değil |
| Ağ | Tek protokol modülü iki tarafta; SSE akışı; model rolleri sunucuda | Kalıcı oran sınırı için KV bağlı değil (Vercel'de örnek başına bellek sayacı) |
| Veri | Room alanları Keystore anahtarıyla şifreli; DataStore ayarlar | Şifreli alanlarda arama uygulama tarafında; çok büyük geçmişte yavaşlayabilir (ölçülmedi) |
| Güvenlik | Anahtar yalnız sunucu ortamında; log redaksiyonu; prompt/yanıt loglanmıyor | Anonim oturum = cihaz kimliği; kararlı kötüye kullanıcı yeni kurulumla sınırı aşabilir |
| Derleme | Gradle wrapper, sabit sürümler, imza parolası ortam değişkeninden | CI yok; testler yalnızca yerelde koşuyor |

---

## 3. Modül bazlı analiz

| Modül | Ne yapıyor | Değerlendirme | Öneri |
|---|---|---|---|
| **Sohbet** (Konuş/Keşfet/Üret) | Akışlı yanıt, iptal, tekrar, kopyala, paylaş, devam çipleri, Hızlı/Derin | Çekirdek sağlam; Markdown görünümü bu turda düzeldi | Yanıt içi kod bloğuna "kopyala" düğmesi; uzun yanıtta "başa dön" |
| **Belge ekleme** | Hızlı modda metin dosyası (≤24 bin karakter) sohbete eklenir | Doğru sınırlar ve prompt-injection uyarısı var | PDF/DOCX desteği yok; eklenirse cihazda metne çevirip aynı sınırla gönder |
| **Benim Evrenim** | Galaksi/liste, sabitle/arşivle/sil, canlı nesneler (plan, quiz, kart, fikir, hikâye), hafıza | Liste+harita ikiliği iyi; nesneler şema doğrulamalı | Nesneleri sohbete geri bağlama ("bu plandan devam et") |
| **Oyunlar** | Refleks, yıldız bulmacası, AI'dan quiz/görev | Çevrimdışı, streak baskısı yok; quiz hatası giderildi | Bulmacaya zorluk seviyeleri; oyun sonu özet kartı |
| **Avatar** | 4 aile, renk/materyal/ifade/aksesuar/hareket, AI ile tarif | Canlı önizleme çalışıyor | Avatarın sohbet durumuna (düşünüyor/yanıtlıyor) daha belirgin tepkisi |
| **Ayarlar** | Grafik profili, hareket azaltma, sinematik, ses, dil, gizlilik, veri silme/dışa aktarma, eğimle bakış | Kapsamlı | Ayar arama veya gruplamayı sadeleştirme |
| **Kara delik sahnesi** | Işın bükme, disk, foton halkası, bloom, wormhole, 4 profil + Auto, eğim paralaksı, açılış | Ürünün imzası; bu turda etkileşimli oldu | Fiziksel cihazda profil başına FPS/ısı ölçümü (P0 kanıt eksiği) |
| **Proxy (Vercel) / backend (Ktor)** | Oturum, oran sınırı, model allowlist, yedek model, akış | Canlı ve doğrulandı | Upstash KV bağlayıp kalıcı oran sınırı |

---

## 4. UI/UX denetimi

**İyi olanlar:** ilk ekran sade (3–5 gezegen + yazma alanı), 2D erişilebilir menü var, metin
kartları sahnenin üstünde yüksek kontrastlı, Türkçe karakterler ve 6 dil kaynak dosyalarında.

**Bulunan ve düzeltilenler (bu tur):**
- Ham tablo/HTML → okunabilir başlık, madde, alıntı, kod ve tablo blokları.
- 3+ sütunlu tablolar telefonda yatay kaydırma yerine **satır başına kart** olarak gösteriliyor
  (ilk hücre altın başlık, diğerleri "Başlık: değer"). 2 sütuna kadar çerçeveli tablo.
- Başlıklar ekran okuyucuya "başlık" olarak bildiriliyor.

**Kalan UX önerileri:**
1. Uzun yanıtlarda sabit "son mesaja in" düğmesi.
2. Kod bloklarında tek dokunuşla kopyalama ve yatay kaydırma.
3. Onboarding son sayfasında grafik profili ve hareket tercihini doğrudan seçtirme.
4. Bağlantı çipine dokununca kısa durum açıklaması (zaten Bağlantı ekranı var; kısayol eklenebilir).
5. Büyük yazı tipi (200%) ile tüm ekranların cihazda gözden geçirilmesi (emülatörde kısmen yapıldı).

---

## 5. Kara delik deneyimi

**Uygulanan davranış (bu tur):**

| Gereksinim | Uygulama |
|---|---|
| Her açılışta uzun açılış | Yeni etkinlik (`savedInstanceState == null`) veya ≥30 sn arka plandan dönüş = "açılış". Kısa geçişler (başka uygulamadan kopyala-yapıştır) kaldığı yerden devam eder. Ekran döndürme/yeniden oluşturma açılışı tekrar oynatmaz. |
| Otomatik kısalmasın | "Bir kez görüldü" kaydı kaldırıldı; uzun açılış asla kendiliğinden kısalmaz. |
| Tek dokunuş → mevcut kısa açılış | Yeni animasyon yazılmadı; mevcut SHORT dizisine, kameranın o anki mesafesine en yakın noktadan girilir ve 350 ms çapraz geçişle devralınır. Siyah flaş yok. 2,2 sn'den sonra dokunuş, uzun açılışın kendi açılma anına yumuşak geçişle atlar. |
| Pinch-to-zoom | Kara deliğe merkezli; mesafe 3,2–90 birim arasında sınırlı. |
| Tek parmakla sürükleme | Kamera yörüngesi (yatay = azimut, dikey = eğim, ±80°/sahne sınırı −35°…60°), parmak bırakılınca momentum ve yumuşak duruş. |
| Pinch dokunuş sayılmasın | İkinci parmak bir kez değdiyse veya hareket dokunma eşiğini aştıysa jest asla dokunuş olarak yorumlanmaz; dokunuş ayrıca <400 ms olmalı. |
| Minimal ekran | İnceleme sırasında hiçbir UI/menü/yazı yok; disk, parçacıklar ve merceklenme dönmeye devam eder. |
| Takılı kalmama | İncelemede 8 sn dokunulmazsa aynı yumuşak devirle ana ekrana geçilir. TalkBack'te katman "Atla" eylemi olarak okunur. |
| Pil | İnceleme sırasında tier üst sınırı; 4 sn hareketsizlikte 30 FPS'e iner. |

**Doğrulama:** emülatörde (AVD `efai36`) ekran görüntüsü serileriyle: her açılışta uzun açılış ✓,
erken dokunuş → kısa açılış ✓, sürükleme → donma + kamera açısı değişimi ✓, 8 sn sonra otomatik
geçiş ✓, 5 sn arka plan → açılış yok ✓, 32 sn arka plan → uzun açılış ✓. **Pinch** emülatörde
adb ile çoklu dokunuş üretilemediği için test edilmedi; telefonda kullanıcı testine bırakıldı.

**Bilinen sınır:** uzun açılış ~3,2 sn sürer; inceleme yalnızca ilk ~2,2 sn içinde başlatılabilir
(sonrasında kamera karanlık çekirdeğe dalıyor). Daha uzun etkileşim istenirse açılışa bir "yörüngede
bekle" durağı eklenebilir (yol haritası P2-3).

---

## 6. AI çıktı kalitesi

| Konu | Önce | Şimdi |
|---|---|---|
| HTML etiketleri (`<br>`, `<b>`) | Ham görünüyordu | İstemci temizler (`<br>`→satır sonu, `<b>`→kalın, diğerleri silinir, entity çözülür); prompt HTML'i yasaklar. Canlı testte HTML yok. |
| Markdown tablo | Ham `|` metni | Ayrıştırılıp tablo/kart olarak çiziliyor; hizalama satırı (`:-:`) ve kaçışlı `\|` destekli |
| Başlık/madde/alıntı/kod | Kısmi | Tam blok desteği; kod blokları dokunulmadan |
| Dil | Auto'da İngilizce soruya Türkçe yanıt | Mesaj diliyle yanıt (EN/DE/TR canlı doğrulandı) |
| Kimlik | — | "EfAi, Ahmet Efe Erzurum tarafından geliştirildi"; başka ürün adı kullanmaz |

Model hâlâ zaman zaman 4 sütunlu tablo üretebiliyor (canlı testte görüldü); istemci bunu kart
görünümüyle okunur kılıyor. Testler: `MarkdownTest` (6 test, ekran görüntüsündeki tablo dahil).

---

## 7. Yeni özellik önerileri

| # | Özellik | Neden |
|---|---|---|
| 1 | Kod bloğu kopyala + dil etiketi | Üret alanının en sık eylemi |
| 2 | "Yanıttan gezegen" kısayolu uzun basışta | Brief'teki evrensel anlık geçişi tamamlar |
| 3 | Sesli giriş (cihaz içi `SpeechRecognizer`) | Ücretsiz, sunucu gerektirmez; isteğe bağlı |
| 4 | Odak zamanlayıcısı + sessiz eşlik | Sohbetsiz kullanım nedeni; ağ gerektirmez |
| 5 | Kara delik "fotoğraf modu" (inceleme + paylaş) | Yeni etkileşimli kamera ile doğal uyum |
| 6 | PDF'den metin çıkarıp ekleme | Belge eklemeyi genişletir (sınırlar korunarak) |
| 7 | Mevsimsel sahne paletleri | Konum takibi olmadan çeşitlilik |

---

## 8. Rakip analizi (genel, yayımlanmış ürün bilgisine dayalı)

| Ürün | Güçlü yanı | EfAi'nin farkı / açığı |
|---|---|---|
| ChatGPT, Gemini, Claude uygulamaları | Güçlü modeller, ses, dosya/görsel, senkron hesap | EfAi: hesap gerektirmez, yerel şifreli geçmiş, sinematik dünya, çevrimdışı oyunlar. Açık: model gücü (ücretsiz katman), ses ve dosya türleri |
| Character.AI, Replika | Karakter/arkadaşlık odaklı | EfAi avatarı ikincil yüz; manipülatif seri/ödeme yok. Açık: karakter derinliği |
| Pi ve benzeri "sakin asistan"lar | Ton ve sadelik | EfAi benzer sakin ton + görsel kimlik |

Ayırt edici değer: **gerçek zamanlı kara delik + sohbetten doğan nesneler + reklamsız/hesapsız
gizlilik**. Sürdürülebilir rekabet için model gücünden çok deneyim ve gizlilik öne çıkarılmalı.

---

## 9. Performans ve güvenlik

**Ölçülenler:**
- Paket boyutu: release APK 2,6 MB, AAB 5,9 MB (R8 açık); debug APK 25 MB.
- Birim testleri: 116 test, 0 hata (bu turdaki derleme).
- Fiziksel cihaz (Xiaomi 2602DPT53G, Android 16): kurulum, bağlantı, sohbet, quiz, sensör
  kaydı/bırakılması doğrulandı.

**Ölçülmeyenler (açıkça):** fiziksel cihazda profil başına kare süresi/FPS, 10 dk termal
kararlılık, soğuk başlangıç süresi p50/p95, pil tüketimi. Ölçüm planı `QUALITY_REPORT.md`'de.

**Güvenlik:** istemcide anahtar yok; imza anahtarı repo dışında, parola diske yazılmıyor; prompt
ve yanıt loglanmıyor; telemetri yok. Risk: kalıcı KV olmadan sunucusuz örnekler arası oran sınırı
gevşek → Upstash bağlanması önerilir (P1).

---

## 10. Önceliklendirilmiş yol haritası

Ölçek: Fayda/Zorluk/Maliyet/Risk = Düşük·Orta·Yüksek. Maliyet = geliştirme süresi + para.

### P0 — hemen (yayın engeli veya bozuk deneyim)

| Madde | Fayda | Zorluk | Maliyet | Risk | Beklenen sonuç | Durum |
|---|---|---|---|---|---|---|
| Markdown/HTML/tablo görünümü | Yüksek | Orta | Düşük | Düşük | Okunur yanıtlar | ✅ Bitti |
| Her açılışta uzun açılış + dokun→kısa | Yüksek | Orta | Düşük | Düşük | Brief'e uygun açılış | ✅ Bitti |
| Etkileşimli kara delik (pinch/sürükle) | Yüksek | Orta | Düşük | Orta | İmza deneyim | ✅ Bitti (pinch telefonda test bekliyor) |
| İmzalı paketleri yeni kodla yeniden üret | Yüksek | Düşük | Düşük | Düşük | Mağazaya güncel AAB | ⏳ Kullanıcının parolası gerekli |
| Gizlilik politikası URL'si | Yüksek | Düşük | Düşük | Düşük | Play zorunluluğu | ⏳ Yapılacak |

### P1 — kısa vade

| Madde | Fayda | Zorluk | Maliyet | Risk | Beklenen sonuç |
|---|---|---|---|---|---|
| Fiziksel cihazda FPS/termal ölçümü | Yüksek | Orta | Düşük | Düşük | Kanıtlı profil ayarı |
| Upstash KV ile kalıcı oran sınırı | Yüksek | Düşük | Düşük (ücretsiz katman) | Düşük | Kötüye kullanıma direnç |
| Play listesi (6 dil) + ekran görüntüleri | Yüksek | Orta | Düşük | Düşük | Yayın |
| Kod bloğu kopyala | Orta | Düşük | Düşük | Düşük | Üret alanında hız |
| CI (GitHub Actions: test + lint) | Orta | Düşük | Düşük | Düşük | Gerilemeleri yakalama |

### P2 — orta vade

| Madde | Fayda | Zorluk | Maliyet | Risk | Beklenen sonuç |
|---|---|---|---|---|---|
| Sesli giriş (cihaz içi) | Orta | Orta | Düşük | Orta (cihaz desteği) | Erişilebilirlik |
| PDF metin ekleme | Orta | Orta | Düşük | Orta (lisans, boyut) | Belge kullanım alanı |
| Açılışta "yörüngede bekle" durağı | Orta | Orta | Düşük | Düşük | Daha uzun keşif |
| Fotoğraf modu | Orta | Düşük | Düşük | Düşük | Paylaşım |

### P3 — uzun vade

| Madde | Fayda | Zorluk | Maliyet | Risk | Beklenen sonuç |
|---|---|---|---|---|---|
| İsteğe bağlı cihaz içi küçük model (intent/özet) | Orta | Yüksek | Orta | Yüksek (boyut, ısı) | Daha zengin çevrimdışı |
| Ücretli model yönlendirmesi (operatör ayarı) | Orta | Düşük | Yüksek (API ücreti) | Orta | Daha güçlü yanıtlar |
| Tablet için özel düzen | Düşük | Orta | Düşük | Düşük | Geniş ekran deneyimi |

### İlk 10

1. ✅ Markdown/HTML/tablo görünümü
2. ✅ Her açılışta uzun açılış, dokununca kısa açılış
3. ✅ Etkileşimli kara delik (pinch, yörünge, momentum)
4. İmzalı APK/AAB'yi yeni kodla yeniden üretmek (kullanıcı parolası)
5. Gizlilik politikası URL'si
6. Fiziksel cihazda profil başına FPS/termal ölçüm
7. Upstash KV ile kalıcı oran sınırı
8. Play listesi ve 6 dilde mağaza metinleri
9. Kod bloğu kopyala düğmesi
10. CI ile otomatik test

---

## Tamamlanan / tamamlanmayan

**Tamamlanan (bu tur, doğrulanmış):** Markdown ayrıştırıcı + mobil tablo, proxy biçim kuralı
(canlı), her açılışta uzun açılış, dokun→kısa devir, sürükleyerek yörünge + momentum, otomatik
devam, arka plan dönüş kuralı, testler (116/0).

**Tamamlanmayan:** pinch'in fiziksel cihazda denenmesi, imzalı paketlerin yeniden üretimi,
fiziksel cihaz performans ölçümü, mağaza listesi ve gizlilik politikası, P1–P3 maddeleri.
