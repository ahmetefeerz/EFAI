# EfAi — Yol Haritası

## Sıradaki (v0.1.x) — doğrulama
- Gerçek cihazlarda (düşük/orta/üst sınıf) shader derleme, görsel inceleme ve 4 profil için
  FPS / kare süresi / 10 dk termal ölçümü; `QualitySettings` değerlerini ölçümle ayarla.
- Gerçek cihaz ekran görüntüleri; TalkBack, büyük yazı, klavye, kesik ve tablet kontrolü.
- Release (R8) yapısını cihazda çalıştırıp keep kurallarını doğrula.
- Gerçek Groq hesabıyla uçtan uca sohbet, kota/429 davranışı.
- Enstrümantasyon testleri (Compose UI testleri cihazda).

## v0.2
- Shader önbelleği / program binary ile ilk kare süresini kısaltma.
- Çok örnekli backend için paylaşılan hız sınırı deposu (Redis) ve isteğe bağlı davetli erişim.
- Yerel mevsimler: tarihe/temaya bağlı sahne varyasyonları (konum takibi yok).
- İkinci arayüz dili (İngilizce `values-en`).
- Konuşma gezegenleri arasında köken bağlantılarının haritada çizgilerle gösterimi.

## Sonra
- Ses: yalnızca hesapta ücretsiz ve gizlilik açısından uygun bir STT/TTS doğrulanırsa, açıkça opsiyonel.
- Cihaz içi küçük model sağlayıcısı (indirilebilir, opsiyonel): çevrimdışı özet/niyet etiketi.
- Filament'e geçiş değerlendirmesi: avatar/gezegenler gerçek PBR mesh'e taşınırsa (DECISIONS D1).
- Ücretli modellere geçiş: yalnızca operatör ayarıyla (`ALLOW_PAID_MODELS`), mimari değişmeden.

## Uygun değil
- Reklam, analitik/telemetri SDK, gizli duygu/psikolojik profil, enerji/seri baskısı, gerçek ödeme.
- LLM çıktısını kod veya shader olarak çalıştırmak.
