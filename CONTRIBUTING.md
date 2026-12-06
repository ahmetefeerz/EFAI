# EfAi'ye katkı

Teşekkürler! Başlamadan önce:

1. **Sır yok:** API anahtarı, keystore, `.env`, `keystore.properties` asla commit edilmez.
   Groq anahtarı yalnızca backend ortamındadır; Android koduna anahtar eklemek PR'ın reddi demektir.
2. **Metinler:** Kullanıcıya görünen her metin `core/designsystem/src/main/res/values/strings.xml`
   içinde olmalı (yeni dil eklemek için `values-xx/strings.xml`). Koda gömülü metin eklemeyin.
3. **Mimari:** İş kuralı `core:domain`'de (platformsuz, test edilebilir), veri `core:data`'da,
   ekranlar `feature:*`'da. Renderer her karede Compose state değiştirmez.
4. **Gizlilik:** Telemetri, reklam, analitik SDK eklenmez. Prompt/yanıt loglanmaz.
5. **Erişilebilirlik:** Her etkileşimli öğenin TalkBack etiketi, ≥48dp dokunma hedefi ve 2D
   eşdeğeri olmalı; azaltılmış hareket tercihine uyulmalı.

## Geliştirme

```bash
./gradlew test lintDebug
./gradlew -Pefai.jvmOnly=true :backend:test
```

PR'da: ne değişti, nasıl test edildi (komut + sonuç), ekran görüntüsü (UI değişikliğinde),
gerçek cihazda denendiyse cihaz/Android sürümü. Ölçmediğiniz performansı "iyileşti" diye yazmayın.

Katkılar Apache-2.0 kapsamında kabul edilir.
