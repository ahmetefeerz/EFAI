# EfAi — Ürün Tanımı (v0.1.0)

**Çalışma sloganı:** Sadece konuşma; kendi yapay zekâ dünyanı keşfet.

EfAi, bir yapay zekâ ile konuşulan, avatarın kişiselleştirildiği, fikirlerin keşfedilebilir
nesnelere dönüştüğü ve kısa oyunların oynandığı yaşayan bir dijital dünyadır. Merkezinde
gerçek zamanlı 3D bir kara delik vardır; dekor değil, uygulamanın yüzü ve navigasyon metaforudur.

## Hedef his

Merak uyandıran, sıcak, hafif gizemli, kaliteli. Çocuk oyuncağı, kripto, neon dashboard veya
yapay zekâ klişesi değil. Sahne dikkat çeker ama metni okumayı asla zorlaştırmaz.

## Ana akışlar

### 1. Açılış
- Hafif Compose UI hemen kullanılabilir; 3D sahne arkada yüklenir. GLES3 yoksa veya shader
  derlenemezse aynı kompozisyonda 2D sahne gösterilir.
- İlk açılışta 3 adımlı, atlanabilir tanıtım: EfAi nedir, yol arkadaşı (avatar) seçimi veya yalnızca
  kara delik, veri/gizlilik özeti.

### 2. Ana ekran (yaşayan merkez)
- Tam ekran kara delik; üstte avatar düğmesi, bağlantı durumu, ayarlar; altta yarı saydam yazma alanı.
- Kara deliğin etrafında 5 kapı: **Konuş, Keşfet, Üret, Oyna, Benim Evrenim**. Halka sürüklenerek
  döndürülür, dokununca açılır. Her kapı TalkBack ile odaklanabilir düğmedir.
- "Menü" düğmesi aynı işlevleri 2D alt panelde listeler (+ sessiz eşlik, kozmik fotoğraf, avatar, ayarlar).
- Sahneye dokunmak kara delikte küçük bir tepki (ışık dalgası) üretir.
- **Keşif modu:** İki parmakla ya da sağ üstteki +/− ile yakınlaşılır. Belli bir yakınlıktan sonra kapılar,
  etiketler, avatar ve parçacıklar yumuşakça gizlenir, kamera kara deliğe odaklanır; tek parmak etrafında
  döndürür. "Keşiften çık" her şeyi geri getirir. Daha da yaklaşınca olay ufku girişi (açılış dalışının kısa
  hali, sanatsal) oynar ve başlangıç sahnesine dönülür.
- **Sohbet gezegenleri:** Konuşmalar kapıların arkasında, diskin üstünde küçük dünyalar olarak görünür.
  Konuşma büyüdükçe kademeli büyür. Dokununca konuşma açılır, basılı tutunca Gezegen düzenleyici.

### 3. Sohbet
- Ana ekrandan veya Konuş'tan soru gönderilir → sinematik yaklaşma + wormhole → yeni yörünge;
  yanıt kara deliğin altında okunaklı panelde akar.
- Mesaj başına: kopyala, paylaş, yıldızla, tekrar dene; basılı tut → anlık dönüşüm menüsü.
- Yanıt altında devam seçenekleri: Açıkla, Daha kısa, Örnek ver, Bunu göreve çevir, Mini oyun yap,
  Bu konuşmayı gezegen olarak kaydet.
- Durumlar dürüsttür: düşünüyor, durduruldu (kısmi metin korunur), başarısız (neden + tekrar dene),
  çevrimdışı (taslak korunur, gönderim kullanıcı kontrolünde).
- Üst menü: yeniden adlandır, sabitle, gezegen yap, dışa aktar, kalıcı sil. Hızlı/Derin seçici.

### 4. Keşfet / Üret
- Keşfet: öneri konuları, son keşifler; sorular öğrenme odaklı sistem talimatıyla gider.
- Üret: şablonlar (yazı, plan, fikir, kod, hikâye); yapısal şablonlar canlı nesne üretir.

### 5. Canlı yanıtlar
Plan (işaretlenebilir/düzenlenebilir görevler), Quiz, Bilgi kartları, Fikir tahtası (sürükle-bırak,
erişilebilir özel eylemler), Hikâye kartı. Hepsi önizlenir, düzenlenir, silinir; şema doğrulaması
başarısızsa yanıt düz metin kalır.

### 6. Benim Evrenim
- **Gezegenler:** konuşmalar galaksi haritasında (yakınlaştır/dokun) veya listede; arama,
  filtre (Tümü / Sabitlenenler / Gezegenler / Arşiv), yeniden adlandır, sabitle, arşivle, sil.
  "Haritada başlıkları gizle" açıksa haritada başlıklar gösterilmez.
- **Gezegen düzenleyici:** ad, boyut (Otomatik/Elle), renk (konudan ya da elle), yüzey, atmosfer, ışık
  yoğunluğu, halka, stil. Değişiklikler kaydedilir ve ana sahnede hemen görünür. Ana sahneden, sohbet
  menüsünden ve Evrenim listesinden açılır.
- **Nesneler**, **Kaydedilenler** (yıldızlı yanıtlar), **Hafıza** (kullanıcının elle eklediği
  notlar; aç/kapa, sil, temizle).

### 7. Oyna (çevrimdışı)
- **Foton Yakala:** halkada dönen fotonu hedef bölgede yakalama (refleks). Rahat mod, yardımlı mod.
- **Yıldız Söndür:** 3×3 / 4×4 / 5×5 ışık bulmacası, ipucu, hamle sayacı.
- **Bilgi Görevi:** sohbetten üretilen veya hazır içerikli quiz.
- Reklam, enerji, zorunlu seri, ödül baskısı yok. En iyi skor yalnızca cihazda. Oyunlar ayarlardan kapatılabilir.

### 8. Avatar ve dünya
4 aile (Puf, Prizma, Çark, Filiz) × renk × materyal (mat/parlak/metal/ışıltı) × ifade × aksesuar
(yok/hale/aylar/vizör) × hareket (süzül/zıpla/yörünge). Avatar gizlenebilir. Disk paleti
(Altın Ufuk, Soğuk Nebula, Kızıl Dev, Aurora), uygulama teması (9 tema; arayüz + gökyüzü), parçacık yoğunluğu, durum
tepkilerini aç/kapa. Değişiklikler sahnede anında görünür.

### 9. Ayarlar
Grafik profili, otomatik ayar, güç modu, animasyon azaltma (sistem/açık/kapalı), sinematik
(tam/kısa/kapalı), yanıt dili, varsayılan Hızlı/Derin, oyunlar, ses, titreşim, haritada
başlıkları gizle, hafıza, dışa aktarma, tüm veriyi silme, ayarları sıfırlama, bağlantı/veri akışı ekranı,
gizlilik, lisanslar, tanıtımı yeniden oynat.

## Durum tepkileri (kara delik + avatar)

| Durum | Tepki |
|---|---|
| Sakin bekleme | Yavaş yörünge, disk dönüşü, avatar süzülür |
| Fark etme | Dokunuşta ışık dalgası, avatar döner |
| Dinleme | Yazma alanı odaktayken disk hafif parlar |
| Düşünüyor | Disk hızlanır, avatar düşünceli ifade |
| Yanıtlıyor | Akış sırasında halka nabzı |
| Başarı/merak | Yanıt bitince halka yumuşakça genişler |
| Hata/çevrimdışı | Soğuk renk, sakin yörünge; olay ufku hata mesajını örtmez |
| Oyun | Avatar oyun ifadesi |

Kullanıcı tepkileri kapatabilir. Tepkiler mesajın duygusunu yorumlamaz.

## Kapsam dışı (v0.1.0)

Hesap/senkronizasyon, ses (TTS/STT), cihaz içi LLM, bildirimler (ölçülü olması için hiç
gönderilmez), çoklu dil arayüzü (mimari hazır, yalnızca Türkçe metin var).
