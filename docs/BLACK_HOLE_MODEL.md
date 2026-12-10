# EfAi kara delik modeli: fizik ve sanatsal yorum

EfAi'nin ana sahnesi **fizikten ilham alan** gerçek zamanlı bir çizim. Bilimsel bir simülasyon değil; gerçek
bir kara deliğin fotoğrafını ya da Event Horizon Telescope görüntüsünü birebir üretmiyor. Bu belge,
`core/scene/src/main/assets/shaders/blackhole.frag` içinde neyin fiziksel modele dayandığını, nerede sanatsal
seçim yapıldığını ve bunların nasıl doğrulandığını açıklıyor.

## Fiziksel modele dayanan kısımlar

| Öğe | Model | Not |
|---|---|---|
| Işık yolu | Schwarzschild boşluğunda foton yörüngesi, `d²x/dt² = −1,5·h²·x/|x|⁵` (Rs = 1) | Bu biçim, Schwarzschild'deki ışık yolunun uzaysal şeklini (Binet denklemi `u'' + u = 3Mu²`) tam olarak veriyor. Parametre fiziksel zaman değil; yalnızca yolun şekli kullanılıyor. |
| Olay ufku gölgesi | Kritik çarpma parametresi `b_c = 3√3/2 Rs ≈ 2,598 Rs` | Bunun altındaki ışınlar yakalanıyor. Kenar, bir piksel ayak izi boyunca yumuşatılıyor (adım bütçesinden bağımsız kenar yumuşatma). |
| Foton halkası | b_c'nin hemen dışında, foton küresini (r = 1,5 Rs) sıyırıp kaçan yüksek dereceli disk görüntüleri | Hiçbir adım bütçesi bu bandı çözemediği için analitik hesaplanıyor. Rengi ve parlaklığı iç diskin kendi ışığı, Doppler ile modüle ediliyor. Genişlik b_c'nin ~%0,6'sı; ekranda en az bir piksel, toplam enerji korunarak. Disk yoksa halka da yok. |
| Merceklenmiş disk | Işınlar diski birden çok kez kesebiliyor. Disk ışığı gölgenin üstünde ve altında kendiliğinden görünüyor. | Ayrıca çizilmiş bir "üst yay" yok. Yaylar ışın izlemenin sonucu. |
| Disk sıcaklığı | Shakura–Sunyaev biçimi `T ∝ r^-3/4 (1 − √(r_in/r))^1/4` | İç kenar r_in = 3 Rs (Schwarzschild ISCO). |
| Dönme | Kepler diferansiyel dönmesi `ω ∝ r^-3/2` | İç halkalar dış halkaları geçiyor. |
| Doppler ışınımı | `D = 1/(γ(1 − β·cos θ))`; yaklaşan taraf parlak ve sıcak | Halka ve disk aynı yönde asimetrik. |
| Kütleçekimsel kırmızıya kayma | `√(1 − Rs/r)` çarpanı | Durağan gözlemci yaklaşımı. |

## Bilinçli sanatsal ve okunabilirlik seçimleri

- **Işınım üssü yumuşatılmış:** Parlaklık `mix(1, g³, 0.72)`. Tam g³–g⁴ asimetrisi diskin bir yarısını
  neredeyse görünmez kılıyordu. Ürün, okunabilir ve dengeli bir siluet istiyor.
- **Hız 0,9 ile ölçeklenmiş:** β = 0,9·√(0,5/r). Gerçek Kepler hızının %90'ı; renk kaymasını yumuşatıyor.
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

- **Olay ufku girişi (keşif modu) kurgusal:** Yakınlaştırmanın sonundaki çekim ve dalış, açılış sinemasının
  yeniden kullanımıdır. Ufkun içinden geçiş ya da geri dönüş fiziksel bir model değildir; merceklenmenin
  güçlenmesi yalnızca vurgu içindir.
- **Sohbet gezegenleri sanatsal:** Yörüngeleri sabittir ve kara deliğin kütleçekimiyle hesaplanmaz.

## Fiziksel karşılığı olmadığı için kaldırılanlar (0.3.0)

- Gölgenin çevresine boyanmış, her yönde aynı parlaklıktaki gri halka (0.2.4).
- Cevap gelince ayrı bir ekran yarıçapında parlayan ikinci halka (0.2.4). Vurgu artık aynı foton
  halkasının parlaklığını geçici olarak artırıyor.

## Doğrulama

- `python scripts/visual/geodesic_check.py`: shader integratörünü, aynı kamerada ince adımlı RK4 referansıyla
  karşılaştırıyor. Velocity Verlet ile merceklenmiş görüntünün medyan yarıçap hatası Ultra 0,008, High
  0,015, Medium 0,032, Low 0,105 Rs. Önceki Euler integratöründe 0,20 / 0,27 / 0,40 / 0,84 Rs idi.
- `scripts/visual/capture.sh` + `compare.py`: deterministik karelerle görsel regresyon ve kademe tutarlılığı.
  Taban çizgisi `docs/visual-baseline/`.
- Kalite profilleri (Ultra/High/Medium/Low) aynı fizik modelini ve aynı geometriyi kullanıyor. Farklar adım
  sayısı, render çözünürlüğü, yıldız katmanı, bloom ve parçacık sayısında.
