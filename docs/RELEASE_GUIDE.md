# EfAi — Yayın Rehberi

## 1. Backend'i dağıt

1. Bir sunucu/konteyner platformu seç (VPS, Fly.io, Cloud Run, Render…). HTTPS zorunludur
   (release uygulaması düz HTTP'ye bağlanmaz).
2. İmajı oluştur: `docker build -f backend/Dockerfile -t efai-backend .`
3. Ortam değişkenlerini platformun **secret** özelliğiyle ver (`backend/.env.example`'daki adlar):
   en az `GROQ_API_KEY`, `SERVER_SECRET` (≥32 rastgele karakter), `MODELS_FAST` ve diğer rol listeleri.
4. Ters proxy arkasındaysan ve proxy'yi sen yönetiyorsan `TRUST_FORWARDED_FOR=true`.
5. Doğrula: `curl https://SUNUCU/health` → `ok`; `curl https://SUNUCU/v1/status` → `"configured":true`.
6. Tek örnek çalıştır (hız sınırları bellekte; çok örnek için ROADMAP'e bak).

### Yanıt bildirimleri deposu (Vercel proxy, Upstash Redis)

Uygulama içi "Bu yanıtı bildir" kayıtları ve saatlik sayaçlar için bir KV deposu gerekir; yoksa
`/v1/report` 503 `NOT_CONFIGURED` döner.

1. Vercel › proje › **Storage** › **Upstash for Redis** › plan **Free** (500 K komut/ay, 250 MB),
   bölge proxy ile aynı (`iad1`). Prod Pack ve ücretli planlar kapalı kalsın.
2. **Connect a Project** › ortamlar Production (+Preview), **Custom Prefix `KV`** → oluşan
   değişkenler `KV_REST_API_URL` ve `KV_REST_API_TOKEN` (proxy bunları ya da
   `UPSTASH_REDIS_REST_URL`/`TOKEN` adlarını okur).
3. Yeniden dağıt; `GET /v1/status` → `checks.reportsStoreSet: true`.
4. Kayıtlar `efai:reports` listesinde en çok 1000 adet ve 90 gün tutulur. İsteğe bağlı olarak
   `REPORT_WEBHOOK_URL` (https) ile bir moderasyon kanalına da gönderilir.

### Doğal okuma sesi (isteğe bağlı, Azure AI Speech)

1. <https://portal.azure.com> → **Create a resource** → **Speech** (Azure AI services).
   Fiyat katmanı **Free F0** (ayda 0,5 M karakter), bölge örn. **Sweden Central** (`swedencentral`).
   Kart istemeyen **Azure for Students** aboneliğinde yalnızca izinli bölgeler açılır (Policy ›
   "Allowed resource deployment regions"); West/North Europe reddedilebilir, Sweden Central çalıştı.
2. Kaynak › **Keys and Endpoint**: **KEY 1** ve **Location/Region** değerini al.
3. Sunucu ortamına ekle (Vercel: Project › Settings › Environment Variables, Production):
   `AZURE_SPEECH_KEY` = anahtar, `AZURE_SPEECH_REGION` = bölge (küçük harf, örn. `swedencentral`).
   Ardından yeniden dağıt (Vercel: Deployments › Redeploy).
4. Doğrula: `/v1/status` → `"speech":true`, `checks.azureSpeechKeySet: true`.
5. İsteğe bağlı: `SPEECH_DAILY_CHARS` (varsayılan 15000), `SPEECH_CHARS_PER_USER_DAY` (4000),
   ses adını değiştirmek için `VOICE_TR_FEMALE`, `VOICE_TR_MALE` vb.

Anahtar yoksa uygulama sorunsuz çalışır ve telefonun kendi sesini kullanır.

## 2. Uygulamayı sunucuna yönlendir

```bash
./gradlew :app:assembleRelease :app:bundleRelease -Pefai.backendUrl=https://SUNUCU
```

Adres gizli bilgi değildir; yalnızca URL derlemeye girer. Adres verilmezse release uygulaması
"sunucu ayarlanmamış" der ve kullanıcı adresi Ayarlar › Bağlantı'dan girebilir.

## 3. İmzalama

### Yükleme (upload) anahtarı oluştur — senin makinende, bir kez

```bash
keytool -genkeypair -v -keystore efai-upload.jks -alias efai-upload \
  -keyalg RSA -keysize 4096 -validity 10000
```

`efai-upload.jks` dosyasını **depoya koyma** (`.gitignore` `*.jks`'yi zaten dışlar); güvenli
bir yerde yedekle. Kök dizine `keystore.properties` oluştur (git'e girmez):

```properties
storeFile=../anahtarlar/efai-upload.jks
storePassword=...
keyAlias=efai-upload
keyPassword=...
```

`storeFile` yolu depo köküne göredir. Dosya varsa release APK/AAB otomatik imzalanır;
yoksa **imzasız** üretilir (sahte anahtar kullanılmaz).

### Play App Signing

Play Console'da uygulamayı oluştururken Play App Signing'i etkinleştir: Google uygulama imza
anahtarını saklar, sen AAB'yi yükleme anahtarınla imzalarsın. Yükleme anahtarını kaybedersen
Play Console'dan sıfırlama istenebilir.

### İmzasız AAB/APK'yı sonradan imzalama

```bash
# AAB
jarsigner -keystore efai-upload.jks EfAi-0.1.0-release-unsigned.aab efai-upload
# APK
zipalign -p -f 4 EfAi-0.1.0-release-unsigned.apk aligned.apk
apksigner sign --ks efai-upload.jks --out EfAi-0.1.0-release.apk aligned.apk
apksigner verify --print-certs EfAi-0.1.0-release.apk
```

## 4. Sürüm çıkarma kontrol listesi

- [ ] `versionCode`/`versionName` artırıldı (`app/build.gradle.kts`), `CHANGELOG.md` güncellendi.
- [ ] `./gradlew test lintDebug` ve `-Pefai.jvmOnly=true :backend:test` geçti.
- [ ] Gizli bilgi taraması (README/QUALITY_REPORT'taki komut) temiz.
- [ ] En az bir düşük ve bir üst sınıf **gerçek cihazda**: ilk açılış, sohbet, iptal, çevrimdışı,
      4 grafik profili, 10 dk termal test; sonuçlar QUALITY_REPORT'a yazıldı.
- [ ] Ekran görüntüleri gerçek cihazdan alındı (Türkçe karakter, büyük yazı, klavye, kesik).
- [ ] Play Console: veri güvenliği formu PRIVACY_DATA_MAP ile tutarlı (toplanan veri yok;
      mesajlar yanıt üretimi için operatör sunucusu ve Groq'a iletilir, saklanmaz).

## 5. Bu depodaki hazır paketler (`release/`)

| Dosya | Tür | İmza |
|---|---|---|
| `EfAi-0.2.2-release.aab` | release bundle, versionCode 4 | **Yükleme anahtarıyla imzalı** — Play Console'a yüklenecek güncel dosya |
| `EfAi-0.2.2-release.apk` | release, R8 küçültülmüş | Yükleme anahtarıyla imzalı (v2, `apksigner verify` geçti) |
| `EfAi-0.1.0-release.aab` | release bundle, `com.ahmetefe.efai` | **Yükleme anahtarıyla imzalı** — Play Console'a yüklenecek dosya |
| `EfAi-0.1.0-release.apk` | release, R8 küçültülmüş | Yükleme anahtarıyla imzalı (APK Signature Scheme v2) — doğrudan kurulum |
| `EfAi-0.1.0-test.apk` | release, test kopyası | Android debug anahtarı — yalnızca geliştirme testi; imzalı sürümle üst üste kurulamaz |
| `EfAi-0.1.0-debug.apk` | debug, `com.ahmetefe.efai.debug` | Android debug anahtarı (emülatör) |

Release paketleri `-Pefai.backendUrl=https://efai-proxy.vercel.app` ile derlendi.
Yükleme sertifikası: `CN=Ahmet Efe Erzurum, O=EfAi, C=TR`,
SHA-256 `35:01:C0:AF:C6:C3:ED:B0:62:6A:B2:2F:D5:47:A4:DB:79:80:60:E3:7C:43:E5:1D:99:02:C8:A8:8E:47:ED:00`.
Anahtar deponun dışında (`%USERPROFILE%\EfAi-keys\efai-upload.jks`); şifre hiçbir dosyada tutulmaz.
Yeniden imzalı derleme: `powershell -ExecutionPolicy Bypass -File .\scripts\sign-release.ps1`
(şifreyi sorar, önce anahtarla doğrular, sonra APK + AAB üretir).
Debug sürümü emülatör için `http://10.0.2.2:8080` adresine bağlanır.
