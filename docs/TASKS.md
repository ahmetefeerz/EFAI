# EfAi — Görev listesi (P0–P3)

Son güncelleme: 2026-12-06 · sürüm 0.2.0 (yayınlanmadı). Durum: ✅ bitti ve doğrulandı ·
🟡 kısmen · ⏳ açık · 🔒 dış bağımlılık (kullanıcı hesabı/parolası/cihaz).
Kanıtlar: `docs/QUALITY_REPORT.md` ("0.2.0 turu" bölümü), `docs/ai-tests/REPORT.md`, `docs/play/README.md`.

## P0 — yayın engeli

| Modül | Görev | Durum | Yapılacak | Tamamlanma ölçütü |
|---|---|---|---|---|
| Yayın | 0.2.0 imzalı APK + AAB | 🔒 | `scripts/sign-release.ps1` ile yükleme anahtarı parolasıyla derle | `apksigner verify` geçer, AAB `jarsigner -verify` geçer, APK emülatöre kurulur |
| Play Console | Gizlilik politikası URL'si | 🔒 | `docs/PRIVACY_DATA_MAP.md`'den kısa politika sayfası yayınla (GitHub Pages vb.) | Herkese açık URL, Play'de "Veri güvenliği" formu dolduruldu |
| Play Console | Uygulama kaydı, içerik derecelendirmesi, yükleme | 🔒 | Geliştirici hesabıyla `docs/play/<dil>/` görsellerini ve AAB'yi yükle | Dahili test kanalında kurulabilir sürüm |
| Sahne | Fiziksel cihazda profil başına FPS / ısı | 🔒 | Cihaz bağlıyken Ultra/High/Medium/Low 10 dk ölçüm (plan: QUALITY_REPORT "Ölçüm planı") | Profil başına p50/p95 kare süresi ve sıcaklık eğrisi raporda |

## P1 — kısa vade

| Modül | Görev | Durum | Yapılacak | Tamamlanma ölçütü |
|---|---|---|---|---|
| Marka | Logo, uyarlanabilir simge, uygulama içi kullanım | ✅ | — | Simge açık/koyu zeminde, 48 px'de okunur; ana ekran/ayarlar/avatar/foto filigranı |
| Oyunlar | 3 yeni özgün oyun + ortak ilerleme sistemi | ✅ | — | 14 ArcadeTest geçer (FPS bağımsızlığı, bölüm erişilebilirliği); emülatörde oynandı |
| Avatar | 3D Karakter Stüdyosu + GLB dışa aktarım | ✅ | — | Gerçek mesh, döndür/yakınlaştır/sıfırla, çoklu kayıt, GLB yapısal kontrolü geçer |
| i18n | Arapça sayaç bidi hatası | ✅ | — | "354 / 1000" doğru sırada (emülatör ekranı) |
| Play | 6 dilde mağaza görselleri ve metinleri | ✅ | — | `docs/play/<dil>/` 8 dosya, Play boyut kurallarına uygun; kısa açıklamalar ≤80 karakter |
| AI | 6 dil × 12 senaryo kontrolü | ✅ | — | 71/72 otomatik; kalan 1 dedektör yanlış negatifi, elle doğrulandı |
| Avatar | GLB'yi Khronos glTF Validator ile doğrula | ⏳ | `npx gltf-validator` (bu oturumda paket kurulumu izinli değildi) | 0 hata raporu |
| Backend | Kalıcı oran sınırı (Upstash/KV) | 🟡 | Kod hazır (`proxy-vercel/lib/core.js`); Vercel projesine KV bağlanmalı | `/v1/status` KV kullanımını gösterir, soğuk başlangıçta sınır korunur |
| Kalite | CI (GitHub Actions: test + lint) | ⏳ | `.github/workflows/ci.yml` ekle | Her push'ta 147 test + lint yeşil |
| Avatar | Stüdyo GL FPS ölçümü | ⏳ | Fiziksel cihazda `gfxinfo`/Perfetto ile | Boşta ≈30 fps, dokunurken ekran hızı, ısı artışı yok |

## P2 — orta vade

| Modül | Görev | Durum | Yapılacak | Tamamlanma ölçütü |
|---|---|---|---|---|
| Sohbet | PDF ekleme (metin katmanı) | ⏳ | `PdfRenderer` metin çıkarmaz; lisansı uygun PDF metin çıkarıcı değerlendir | PDF'den özet/QA, 6 dilde kontrol tekrar koşar |
| Sohbet | Kod bloğu başına kopyala düğmesi | ⏳ | Markdown kod bloğuna ikon | Kopyalanan metin yalnızca blok içeriği |
| Avatar | Doku/normal haritalı GLB, rig'li animasyon | ⏳ | glTF `textures` + `skins` | Blender ve model-viewer'da açılır, animasyon oynar |
| Avatar | Geri al / yinele | ⏳ | Spec geçmiş yığını | 20 adım geri alınabilir |
| Oyunlar | Fiziksel cihazda dokunma gecikmesi | 🔒 | Cihazda p95 dokunma→kare ölçümü | p95 < 100 ms |
| AI testi | Dil dedektörünü kısa metinlere uygun hale getir | ⏳ | Flashcard gibi kısa alanlarda sözlük dışı ipuçları | en flashcards otomatik geçer |
| Play | Tablet ekran görüntüleri | ⏳ | 7"/10" emülatörde aynı akış | Play tablet yuvaları dolu |

## P3 — uzun vade

| Modül | Görev | Durum | Yapılacak | Tamamlanma ölçütü |
|---|---|---|---|---|
| AI | Taranmış belge / görselden metin (OCR) | ⏳ | Cihaz içi OCR seçenekleri, lisans | Ücretsiz ve çevrimdışı çalışan çözüm |
| AI | İsteğe bağlı cihaz içi küçük model | ⏳ | Boyut/ısı ölçümüyle | Uygulama boyutu ve ısı bütçesi aşılmaz |
| AI | Ücretli model yönlendirmesi (operatör ayarı, varsayılan kapalı) | ⏳ | Sunucu yapılandırması | Varsayılan kapalı, açıkça etkinleştirilir |
| Play | Tanıtım videosu | ⏳ | Emülatör/cihaz kaydı | 30 sn, gerçek uygulama görüntüsü |
| UI | Tabletlere özel düzen | ⏳ | İki bölmeli sohbet | 10" emülatörde boşluk sorunu yok |

## Dış bağımlılıklar (yalnızca kullanıcı yapabilir)

1. Yükleme anahtarı parolası → imzalı 0.2.0 APK/AAB.
2. Google Play geliştirici hesabı → kayıt, veri güvenliği formu, yükleme.
3. Gizlilik politikasının yayınlanacağı yer (ör. GitHub Pages) → URL.
4. Fiziksel Android cihaz (USB hata ayıklama) → FPS/ısı/dokunma ölçümleri.
5. Vercel projesinde KV/Upstash bağlantısı → kalıcı oran sınırı.

## Açık teknik işler
- [ ] `CriticalFlowsTest` (Robolectric) kararsız: 9fd5f0d'de de 4 koşunun 3'ünde farklı testler zaman aşımına uğruyor; kök nedeni bul.
- [ ] Yeni 3D gezegenler ve silme animasyonu: fiziksel cihazda ekran görüntüsü + profil başına 10 dk termal ölçüm.
