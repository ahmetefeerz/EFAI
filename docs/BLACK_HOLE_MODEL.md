# EfAi kara delik modeli: fizik ve sanatsal yorum

EfAi'nin ana sahnesi **fizikten ilham alan** gerçek zamanlı bir çizim. Bilimsel bir simülasyon değil; gerçek
bir kara deliğin fotoğrafını ya da Event Horizon Telescope görüntüsünü birebir üretmiyor. Bu belge,
`core/scene/src/main/assets/shaders/blackhole.frag` içinde neyin fiziksel modele dayandığını, nerede sanatsal
seçim yapıldığını ve bunların nasıl doğrulandığını açıklıyor.

## Fiziksel modele dayanan kısımlar

| Öğe | Model | Not |
|---|---|---|
| Işık yolu | Schwarzschild boşluğunda foton yörüngesi, `u'' + u = 1,5u²` (Rs = 1) | 0.4.0'dan beri tüm kademelerde Blender laboratuvarında önceden hesaplanmış tam yörünge tablosundan (`assets/lab/geodesic_v2.bin`, 320 b satırı × 256 örnek, kritik b_c çevresinde logaritmik aralık) okunuyor; disk kesişimleri analitik bulunuyor, adım atılmıyor. Doğrudan RK4 integrasyonuna göre kesişim yarıçapı hatası medyan %0,011, en kötü %0,31; kaçış yönü en kötü 0,03°. Eski velocity-Verlet yürüyüşü yalnızca tablo yüklenemezse yedek. |
| Gözlemci | Sonlu uzaklıkta durağan gözlemci | Pikselin yerel yönü yörünge düzlemindeki `(dr/dl, r·dφ/dl)` bileşenlerine çevriliyor (teğet bileşen `√(1 − Rs/r)` ile bölünüyor). Böylece gölge her uzaklıkta doğru boyutta: `sin α = b_c·√(1 − Rs/r)/r`. Blender referansıyla ölçüldü: 26 Rs'de 315,0 px'e karşı kuram 315,1 px (−%0,02); 9 Rs'de +%0,02. Düzeltmesiz model 9 Rs'de gölgeyi %6,6 büyük çiziyordu. |
| Olay ufku gölgesi | Kritik çarpma parametresi `b_c = 3√3/2 Rs ≈ 2,598 Rs` | Bunun altındaki ışınlar yakalanıyor. Kenar, bir piksel ayak izi boyunca yumuşatılıyor (adım bütçesinden bağımsız kenar yumuşatma). |
| Foton halkası | b_c'nin hemen dışında, foton küresini (r = 1,5 Rs) sıyırıp kaçan yüksek dereceli disk görüntüleri | Hiçbir adım bütçesi bu bandı çözemediği için analitik hesaplanıyor. Rengi ve parlaklığı iç diskin kendi ışığı, Doppler ile modüle ediliyor. Genişlik b_c'nin ~%0,6'sı; ekranda en az bir piksel, toplam enerji korunarak. Disk yoksa halka da yok. |
| Merceklenmiş disk | Işınlar diski birden çok kez kesebiliyor. Disk ışığı gölgenin üstünde ve altında kendiliğinden görünüyor. | Ayrıca çizilmiş bir "üst yay" yok. Yaylar ışın izlemenin sonucu. |
| Disk sıcaklığı | Shakura–Sunyaev biçimi `T ∝ r^-3/4 (1 − √(r_in/r))^1/4` | İç kenar r_in = 3 Rs (Schwarzschild ISCO). |
| Dönme | Kepler diferansiyel dönmesi `ω ∝ r^-3/2` | İç halkalar dış halkaları geçiyor. |
| Kırmızıya kayma + Doppler | Dairesel Kepler yörüngesindeki yayıcı için tam ifade: `g = √(1 − 1,5 Rs/r) / (1 − Ω·L_z)`, `Ω = √(0,5/r³)` | Kütleçekimsel kayma, zaman genişlemesi ve Doppler tek çarpanda. Parlaklık `g⁴` (yumuşatma yok). Yaklaşan taraf parlak ve maviye kayık; halka da aynı `g` ile. |

## Bilinçli sanatsal ve okunabilirlik seçimleri

- **Zaman sıkıştırılmış:** Diskin ve tozun dönüşü, gerçek Kepler oranında (`ω ∝ r^-3/2`) ama çok
  hızlandırılmış bir saatle oynuyor (`DISK_OMEGA = 2`). Gerçek ölçekte yıldız kütleli bir kara delik diskini
  insan gözüyle bulanık görürdük; galaktik bir kara deliğinkini ise hareketsiz.
- **Düşen toz:** Parçacıkların %30'u yavaşça içe sarmal çiziyor (yalnızca görsel; açısal momentum kaybı
  modellenmiyor). Çekim hissi için.
- **Yuvarlak siluet:** Tabloda birinci ve daha yüksek dereceli disk görüntüleri tam hesaplanıyor; ancak bunlar
  b_c'nin %3–45 dışındaki bantta gölgeyi kalınlaştırıp siluetin yuvarlaklığını bozuyordu. Bu bantta (yalnız
  ikinci ve sonraki görüntüler) yumuşakça soluyor; foton halkası ve diskin altındaki ana merceklenmiş görüntü
  korunuyor.
- **Disk yapısı:** Filamentler önceden pişirilmiş bir gürültü dokusu (`disk_bake.frag`). Gerçek türbülans
  simülasyonu yok. Doku yörünge yönünde uzatılmış, Kepler hızıyla dönüyor.
- **Renk paleti:** Sıcaklık, ışık değil palet üzerinden renge eşleniyor (beyaz-altın → amber → mor → mavi).
  Gerçek kara cisim rengi değil; tema ve mevsimlerle değişebiliyor.
- **Yıldızlar, gölge ile disk arasındaki karanlık bantta sönükleşiyor.** Fiziksel olarak orada merceklenmiş
  gökyüzü görünür. Seçim okunabilirlik için: merkez tamamen karanlık okunuyor.
- **İnce disk, sabit kalınlık yok:** Disk y = 0 düzleminde sonsuz ince. Kendini gölgeleme yok.
- **Dönme yok (Kerr değil):** Gölge simetrik. Dönen bir kara deliğin D biçimli gölgesi modellenmiyor.
- **Işık yolculuk süresi yok:** Diskin her yeri aynı anda görülüyor.
- **Solucan deliği geçişi tamamen kurgusal:** Sohbet beklemesinin sanatsal anlatımı; fiziksel bir iddia
  taşımıyor. Kamera olay ufkunun içine girmiyor.
- **Avatar ve gezegenler (kapılar)** fiziksel ölçekte değil; navigasyon öğesi.

- **Olay ufku girişi (keşif modu) kurgusal:** Yakınlaştırmanın sonundaki çekim, ardından soru sorarkenki
  solucan deliği geçişi ve ana yörüngeye çıkış (0.4.0). Ufkun içinden geçiş ya da geri dönüş fiziksel bir model değildir; merceklenmenin
  güçlenmesi yalnızca vurgu içindir.
- **Sohbet gezegenleri sanatsal:** Yörüngeleri sabittir ve kara deliğin kütleçekimiyle hesaplanmaz.

## Fiziksel karşılığı olmadığı için kaldırılanlar (0.3.0)

- Gölgenin çevresine boyanmış, her yönde aynı parlaklıktaki gri halka (0.2.4).
- Cevap gelince ayrı bir ekran yarıçapında parlayan ikinci halka (0.2.4). Vurgu artık aynı foton
  halkasının parlaklığını geçici olarak artırıyor.

## Doğrulama

- `Pagae_Blender_Lab/Scripts/verify_lut.py`: uygulamanın tablo dalının Python kopyasını (aynı yarım-kesirli
  tablo, aynı çift doğrusal örnekleme) doğrudan RK4 ile 6 kamera uzaklığında karşılaştırıyor
  (`PerformanceReports/lut_verification.md`).
- `Pagae_Blender_Lab/Scripts/validate_shadow.py`: Blender Cycles'taki OSL geodezik referans renderında gölge
  yarıçapını kuramla karşılaştırıyor (`PerformanceReports/shadow_validation.txt`).
- Eski: `python scripts/visual/geodesic_check.py`: shader integratörünü, aynı kamerada ince adımlı RK4 referansıyla
  karşılaştırıyor. Velocity Verlet ile merceklenmiş görüntünün medyan yarıçap hatası Ultra 0,008, High
  0,015, Medium 0,032, Low 0,105 Rs. Önceki Euler integratöründe 0,20 / 0,27 / 0,40 / 0,84 Rs idi.
- `scripts/visual/capture.sh` + `compare.py`: deterministik karelerle görsel regresyon ve kademe tutarlılığı.
  Taban çizgisi `docs/visual-baseline/`.
- Kalite profilleri (Ultra/High/Medium/Low) aynı fizik modelini, aynı tabloyu ve aynı geometriyi kullanıyor.
  Farklar çizilen merceklenmiş görüntü sayısında (5/4/3/2), render çözünürlüğünde, yıldız katmanında, bloom ve
  parçacık sayısında.
- **Neden kara deliğin GLB/mesh'i yok:** Her piksel geodezikten hesaplanıyor; merceklenmiş görüntünün bir
  mesh'i ancak tek bir bakış açısı için doğru olurdu, yani sahte olurdu.
