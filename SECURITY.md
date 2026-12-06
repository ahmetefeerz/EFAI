# Güvenlik politikası

## Açık bildirimi

Güvenlik açıklarını herkese açık issue olarak **açmayın**. Depo barındırma platformunun özel
güvenlik bildirimi özelliğini (ör. GitHub "Report a vulnerability") kullanın. Bildirime etki,
yeniden üretme adımları ve etkilenen sürümü ekleyin. İlk yanıt hedefi 7 gündür.

## Kapsam ve tasarım ilkeleri

- Groq API anahtarı yalnızca backend ortam değişkenindedir; istemcide, APK/AAB'de veya git'te bulunmaz.
- Backend: istek boyutu sınırı, jeton/IP/günlük kota sınırları, model allowlist, ücretli
  modellerin varsayılan olarak kapalı olması, zaman aşımı, hata mesajı temizliği.
- Loglarda prompt, yanıt, anahtar veya jeton yoktur.
- Uygulama: release'te yalnızca HTTPS (network security config), `allowBackup=false`,
  içerik alanları Android Keystore anahtarıyla AES-256-GCM şifreli, dışa aktarma ve kozmik fotoğraf yalnızca
  kullanıcı eylemiyle Android paylaşım menüsü üzerinden (görseller `FileProvider` ile, önbellekten).
- LLM çıktısı asla kod/shader olarak çalıştırılmaz; yapısal içerik şema doğrulamasından geçer.

## Bilinen sınırlar

- Anonim oturumlar kötüye kullanımı azaltır, engellemez (bkz. docs/ARCHITECTURE.md).
- Hız sınırları backend örneği başına bellektedir.
- Metadata (zaman damgaları, durum) cihazda şifrelenmeden saklanır.
