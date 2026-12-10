# EfAi — Gizlilik ve Veri Haritası

İlke: veri minimizasyonu. Hesap yok, reklam kimliği yok, üçüncü taraf analitik/telemetri SDK yok.

## Cihazda

| Veri | Konum | Koruma | Silme |
|---|---|---|---|
| Konuşma başlıkları, mesaj metinleri, taslaklar | Room `efai.db` | AES-256-GCM, Android Keystore anahtarı (`e1:` önekli şifreli metin) | Tek konuşma: sohbet menüsü / Evrenim. Tümü: Ayarlar › Tüm verileri sil |
| Canlı nesneler (plan/quiz/kart/fikir/hikâye JSON) | Room | Aynı | Nesne ekranında sil / Tüm verileri sil |
| Dünya hafızası notları | Room | Aynı | Hafıza sekmesi / Tüm verileri sil |
| Metadata: zaman damgaları, durum, sabit/arşiv, renk/ikon, mod, orbitSeed, hata kodu | Room | Şifresiz (içerik değil) | Konuşmayla birlikte |
| Gezegen görünümü (ad, boyut modu, renk, yüzey, atmosfer, ışık, halka, stil) | Room `planet_looks` | Ad şifreli (aynı Keystore anahtarı); diğerleri içerik değil | Gezegen düzenleyicide "Otomatiğe dön", konuşmayla birlikte, Tüm verileri sil |
| Ayarlar, avatar, oyun rekorları | DataStore | Şifresiz (hassas değil) | Ayarları sıfırla / Tüm verileri sil |
| Rastgele kurulum kimliği (UUID) | DataStore | Şifresiz | Tüm verileri sil yeni kimlik üretir |
| Paylaşım için geçici görseller (kozmik fotoğraf) | `cache/share/` | Uygulama özel | Sistem önbellek temizliğinde |

- **Yedekleme:** `allowBackup=false`, `dataExtractionRules` tüm alanları hariç tutar (Keystore
  anahtarı cihaza bağlı olduğundan yedekten geri yüklenen şifreli veri zaten okunamazdı).
- **Pano:** Yalnızca kullanıcı "Kopyala"ya bastığında.
- **Paylaşım/dışa aktarma:** Yalnızca kullanıcı başlatır; Markdown metni Android paylaşım
  menüsüne verilir. Kozmik fotoğrafta sohbet içeriği yoktur.
- **Konum, kişiler, kamera, depolama izni:** İstenmez. İzinler: INTERNET, ACCESS_NETWORK_STATE ve yalnızca mikrofon düğmesine ilk basışta sorulan RECORD_AUDIO.

## Ses (isteğe bağlı)

| Veri | Nerede işlenir | Saklama |
|---|---|---|
| Mikrofon sesi (yalnızca mikrofon düğmesine basıldığında; izin ilk kullanımda sorulur) | Cihazda dil paketi varsa Android'in **cihaz içi** tanıyıcısı (ses telefondan çıkmaz). Yoksa sistemin varsayılan tanıyıcısı (çoğu telefonda Google): ses o sağlayıcının sunucularında işlenebilir. EfAi sesi kendi sunucusuna **göndermez** ve kaydetmez. | EfAi'de yok; yalnızca tanınan metin sohbete yazılır |
| Sesli okunan yanıtlar — **Doğal ses** (varsayılan, sunucuda ayarlıysa) | Yanıt **metni** (Markdown'sız, ≤1.500 karakterlik parçalar) EfAi sunucusu üzerinden Microsoft Azure AI Speech'e gider, MP3 olarak döner | EfAi sunucusunda yok (metin/ses loglanmaz). Azure'un kendi veri politikası geçerlidir. Telefonda ses yalnızca çalınırken tek geçici önbellek dosyasında, sonra silinir |
| Sesli okunan yanıtlar — **Telefonun sesi** | Telefonun kendi metin-okuma motoru (TTS); doğal ses kapalı/kullanılamaz olduğunda da | Yok |

Ayarlar › Yapay zekâ › "Yanıtları sesli oku" ile kapatılabilir, "Okuma sesi › Telefonun sesi" ile metnin buluta gitmesi tamamen durdurulur; mikrofon izni sistem ayarlarından geri alınabilir.

## Sunucuya giden (yalnızca kullanıcı mesaj gönderdiğinde)

| Veri | Amaç | Sunucuda saklama |
|---|---|---|
| Konuşmanın son mesajları (sınırlı sayı/uzunluk) | Yanıt üretmek | **Hayır** — yalnızca istek süresince bellekte; Groq'a iletilir |
| Görev türü, Hızlı/Derin, yanıt dili | Model rolü seçmek | Hayır |
| Hafıza notları (yalnızca hafıza açıksa) | Bağlam | Hayır |
| Anonim oturum jetonu | Kötüye kullanım sınırları | Jeton durumsuz (HMAC); sayaçlar bellekte, kurulum kimliğinin hash'i ile |
| İstemci IP | IP başına hız sınırı | Bellekteki sayaç; loglanmaz |
| **Yanıt bildirimi** (yalnızca kullanıcı "Yanıtı bildir"de Gönder'e basınca): neden, not, isteğe bağlı o tek yanıtın metni, model rolü, dil, kurulum kimliği hash'i | Operatörün zararlı yanıtları incelemesi (Play yapay zekâ içerik politikası) | **Evet**: KV'de en fazla 1000 kayıt / 90 gün ve/veya operatör webhook'u. Logda yalnızca kimlik, neden, boyut |

## Backend logları

Yalnızca: HTTP yöntemi, yol, durum kodu; sağlayıcı çağrısı için tür, rol, model, durum, gecikme. **Prompt, yanıt, API
anahtarı, oturum jetonu, IP loglanmaz.** `ServerConfig.toString()` anahtarı yalnızca
"set/missing" olarak yazar.

## Üçüncü taraf: Groq ve yedek ücretsiz sağlayıcılar

Mesajlar yanıt üretimi için Groq API'sine iletilir; Groq'un veri politikası operatörün
hesabına uygulanır. Operatör anahtar eklediyse ve Groq kotası dolduysa aynı istek sıradaki
sağlayıcıya gider: OpenRouter (yalnızca `:free` modeller), NVIDIA NIM veya Cloudflare Workers AI.
İstemleri eğitimde kullanabilen sağlayıcılar (Google Gemini ücretsiz katmanı) `ALLOW_TRAINING_PROVIDERS=true`
olmadan hiç çağrılmaz. Açılırsa `PRIVACY.md` güncellenmelidir. Loglarda yalnızca sağlayıcı adı,
model, durum ve gecikme yazılır. Uygulama Bağlantı ekranında bu veri akışını sade dille gösterir.

## Kullanıcı kontrolleri

Tek konuşmayı sil · Tüm verileri sil · Ayarları sıfırla · Tüm verileri dışa aktar (Markdown) ·
Hafızayı kapat/temizle · Haritada başlıkları gizle · Durum tepkilerini kapat.
