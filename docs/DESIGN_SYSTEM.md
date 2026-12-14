# EfAi tasarım sistemi ve temalar

Bu belge arayüz renklerini, tipografiyi, şekilleri ve hareketi tanımlar. Kaynak:
`core/designsystem/src/main/kotlin/app/efai/core/designsystem/{Palettes.kt, Theme.kt, Components.kt}`.
Kurallar [unslop](https://github.com/heydamir/unslop) (Damir Sokolovsky, CC BY 4.0) yaklaşımından
uyarlanmıştır; beceri dosyaları değiştirilmeden `.claude/skills/unslop/` altında duruyor.

## Yön (beş satır)

- **Ürün:** Yapay zekâyla konuşulan, fikirlerin gezegene dönüştüğü, cebe sığan bir evren.
- **Karakter:** Sakin, meraklı, sıcak; hafif gizemli ama hiç gürültülü değil.
- **Dünya:** Gerçek zamanlı kara delik. Renk ve hareket sahnede; arayüz okunaklı, sessiz bir katman.
- **Anlar:** Soru gönderince yaklaşma ve solucan deliği; cevap yeni yörüngede, rahat okunan bir panelde.
- **İmza:** Olay ufku + tek vurgu rengi. Tema değişince gökyüzünün havası da değişir.

## Tema modeli

`AppTheme` (domain) tek seçimdir; hem arayüzü hem sahneyi sürer. Ayarda adıyla saklanır (`theme`).
Eski `ambient` anahtarı bir kez okunup en yakın temaya çevrilir (`AppTheme.fromLegacyAmbient`).

| Tema | Tür | Vurgu | Sahne havası |
|---|---|---|---|
| Olay ufku (varsayılan) | Koyu | Şampanya | Mavi sis, nötr renk |
| Gece yarısı | Koyu | Kırık beyaz | Neredeyse tek renkli gökyüzü |
| Altın saat | Açık (gece sürümü var) | Kehribar | Sıcak renk, kehribar sis |
| Kiraz kırmızısı | Koyu | Kiraz | Kızıl sis, sıcak renk |
| Kar yağışı | Açık (gece sürümü var) | Buz mavisi | Soğuk renk, yağan kar |
| Espresso | Koyu | Bronz | Kahve sisi, düşük doygunluk |
| Okyanus derinliği | Koyu | Sönük camgöbeği | Camgöbeği sis, soğuk renk |
| Lavanta sisi | Açık (gece sürümü var) | Tozlu mor | Mor sis |
| Orman | Açık (gece sürümü var) | Orman yeşili | Yeşil sis, düşük doygunluk |

"Gece sürümü" seçeneği açıksa açık temalar, sistem koyu moddayken kendi koyu sürümlerine geçer.

## Token rolleri (`EfAiPalette`)

| Rol | Kullanım |
|---|---|
| `background` | Pencere arka planı (sahne çizilmeden önce) |
| `veil`, `veilStrong` | İçerik ekranlarında sahnenin üstüne serilen örtü |
| `surface`, `surfaceSolid` | Paneller (yarı saydam / opak) |
| `surfaceRaised` | Girdi alanı, kullanıcı mesajı, seçili satır |
| `surfaceSunken` | Kod blokları |
| `hairline` | Kenarlık ve ayraçlar (metnin %10–12'si) |
| `text`, `textSecondary`, `textMuted` | Üç metin rolü: gövde, açıklama, yalnızca meta |
| `accent`, `onAccent` | Birincil eylem dolgusu ve üstündeki metin |
| `accentInk` | Vurgu rengi metin/ikon olarak (bağlantılar, seçili etiket) |
| `accentContainer`, `onAccentContainer` | Seçili çip ve anahtarlar |
| `success`, `warning`, `danger` | Durumlar |
| `onScene`, `onSceneMuted` | Doğrudan sahnenin üstündeki metin (her temada uzay) |

Bileşenler renkleri `EfAiColors.*` (CompositionLocal'den okur) veya MaterialTheme üzerinden alır; ekran
kodunda sabit renk yoktur. İstisna: oyun çizimleri, gezegen renkleri ve küçük kara delik gibi
**illüstrasyon** renkleri `ArtColors` içindedir ve temayla değişmez.

Yeni tema eklemek: `AppTheme`'e bir değer, `EfAiPalettes`'e bir palet, `ScenePalettes.ambient/nebula`'ya
sahne havası, `themeName` ve 6 dilde `theme_*` metni. `PaletteContrastTest` kontrastı otomatik denetler.

## Erişilebilirlik (testle güvencede)

`PaletteContrastTest` her palet ve gece sürümü için WCAG oranlarını doğrular:

- gövde ve açıklama metni yüzeyde ≥ 7:1; meta metni yüzeyde ve yükseltilmiş yüzeyde ≥ 4,5:1
- vurgu dolgusu üstündeki metin, vurgu mürekkebi, seçili çip metni, hata ve başarı rengi ≥ 4,5:1
- sahne üstü metin uzay zemininde ≥ 7:1

## Tipografi, şekil, aralık

- Ağırlıklar 400 ve 500; hiyerarşi boyut ve renkle. Bölüm başlıkları cümle düzeninde, büyük harf yok.
- Editoryal temalarda (Altın saat, Kiraz, Espresso) büyük başlıklar serif.
- Köşe yarıçapları: kontrol 8–10, kart 12–16, panel 14–20; iç içe yarıçap = dış − iç boşluk.
- Aralıklar 4 px ızgarasında.

## Hareket

- Tek eğri: `cubic-bezier(0.22, 1, 0.36, 1)` (`EfAiEasing`).
- Tema değişimi tüm renkleri 360 ms'de çapraz geçirir (`EfAiTheme`); azaltılmış harekette anında değişir.
  Ayarlar ilk yüklenirken geçiş oynatılmaz.
- Süreklilik yalnızca canlı durumlarda (yazıyor göstergesi, sahne).

## Durum çubuğu

Sahne üstündeki rotalarda (ana ekran, karşılama, karakter, stüdyo, oyun) açık ikonlar; açık temada içerik
ekranlarında koyu ikonlar (`SystemBarsForRoute`).
