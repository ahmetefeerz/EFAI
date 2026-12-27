# EfAi Gizlilik Politikası / Privacy Policy

Son güncelleme / Last updated: 2026-12-27 · Uygulama / App: EfAi (`com.ahmetefe.efai`)

[Türkçe](#türkçe) · [English](#english)

## Türkçe

EfAi'de hesap yoktur. Uygulamada reklam, reklam kimliği, analitik veya telemetri SDK'sı bulunmaz.
Verilerinizi satmayız ve paylaşmayız.

### Cihazınızda kalan veriler
- **Sohbetler, kayıtlı nesneler ve hafıza notları** yalnızca telefonunuzda saklanır. Android Keystore
  anahtarıyla AES-256-GCM şifrelenirler. Android yedeklemesine dahil edilmezler.
- **Ayarlar, karakter ve oyun rekorları** da telefonunuzda saklanır.
- **Rastgele bir kurulum kimliği** üretilir. Yalnızca kötüye kullanım sınırları için kullanılır, kimliğinizle
  ilişkilendirilmez.

### Sunucuya giden veriler (yalnızca mesaj gönderdiğinizde)
- Konuşmanın son mesajları, yanıt üretilsin diye EfAi sunucusu üzerinden bir yapay zekâ servisine iletilir:
  **Groq**, **Google Gemini** veya **OpenRouter** (sunucuda etkinleştirilirse Cloudflare ya da NVIDIA).
  Servisi sunucu; hıza, kotaya ve göreve göre her mesajda seçer. Hafıza açıksa hafıza notları da gönderilir.
- **Google Gemini'nin ücretsiz katmanı kullanılır.** Google, bu katmanda gönderilen mesajları ve yanıtları
  ürünlerini geliştirmek için kullanabilir ve insanlar bunları inceleyebilir. Bu yüzden **belge eklenen ya da
  hafıza notu içeren istekler Gemini'ye gönderilmez**. Yine de sohbete hassas veya kişisel bilgi yazmayın.
- OpenRouter'a, istemleri saklayan ya da eğitimde kullanan alt sağlayıcıları kullanmaması bildirilir.
- EfAi sunucusu mesajları ve yanıtları **saklamaz ve loglamaz**. Veriler yalnızca istek süresince
  bellekte tutulur. IP adresi yalnızca hız sınırı için bellekte sayılır.
- **"Doğal ses" ile sesli okuma** açıksa yanıt metni Microsoft Azure AI Speech'e gönderilir. Bunu
  istemiyorsanız Ayarlar › Okuma sesi › "Telefonun sesi"ni seçin.
- **Bir yanıtı bildirdiğinde** seçtiğin neden, yazdığın not ve (seçiliyse) yalnızca o yanıtın metni
  uygulamayı işleten kişiye gönderilir. İnceleme için en fazla 90 gün saklanır. Sohbetin geri kalanı gönderilmez.
- **Mikrofon** yalnızca mikrofon düğmesine bastığınızda kullanılır ve izni ilk kullanımda sorulur. Ses
  tanıma, telefonunuzun ses tanıma servisiyle yapılır. EfAi sesi kendi sunucusuna göndermez ve kaydetmez.

Bu sağlayıcıların kendi gizlilik politikaları geçerlidir:
[Groq](https://groq.com/privacy-policy/), [Google Gemini API](https://ai.google.dev/gemini-api/terms),
[OpenRouter](https://openrouter.ai/privacy), [NVIDIA](https://www.nvidia.com/en-us/about-nvidia/privacy-policy/),
[Cloudflare](https://www.cloudflare.com/privacypolicy/) ve [Microsoft](https://privacy.microsoft.com/).

### İzinler
İnternet, ağ durumu ve isteğe bağlı mikrofon. Konum, kişiler, kamera ve depolama izni istenmez.

### Kontrolünüz
Tek bir sohbeti veya tüm verileri silebilir, ayarları sıfırlayabilir, hafızayı kapatabilir ve
sohbetlerinizi dışa aktarabilirsiniz. Uygulamayı kaldırdığınızda cihazdaki tüm veriler silinir.

### Çocuklar
EfAi 13 yaş altındaki çocuklara yönelik değildir.

### Önemli not
Yapay zekâ yanıtları hatalı olabilir. Sağlık, hukuk veya finans kararlarında bu yanıtlara güvenmeyin.

### İletişim
Sorularınız için: https://github.com/ahmetefeerz/EFAI/issues

## English

EfAi has no accounts. The app contains no ads, advertising ID, analytics or telemetry SDKs. We do not
sell or share your data.

### Data that stays on your device
- **Conversations, saved objects and memory notes** are stored only on your phone. They are encrypted
  with AES-256-GCM using an Android Keystore key and are excluded from Android backup.
- **Settings, your character and game scores** are also stored on your phone.
- **A random install ID** is generated. It is used only for abuse limits and is not linked to your identity.

### Data sent to the server (only when you send a message)
- The latest messages of the conversation are forwarded through the EfAi server to an AI service to
  generate an answer: **Groq**, **Google Gemini** or **OpenRouter** (or Cloudflare or NVIDIA, if enabled on
  the server). The server picks the service for each message by speed, quota and task. If memory is on, your
  memory notes are sent too.
- **The free tier of Google Gemini is used.** Google may use messages and answers sent on this tier to improve
  its products, and people may review them. For this reason **requests with an attached document or memory
  notes are not sent to Gemini**. Even so, do not write sensitive or personal information in the chat.
- OpenRouter is told not to use sub-providers that store prompts or train on them.
- The EfAi server **does not store or log** messages or answers. They are held in memory only while the
  request runs. Your IP address is counted in memory for rate limiting only.
- If **read-aloud with "Natural voice"** is on, the answer text is sent to Microsoft Azure AI Speech. To
  avoid this, choose Settings › Reading voice › "Phone voice".
- **When you report an answer**, the reason you pick, your note and (if selected) the text of that one
  answer are sent to the app's operator. They are kept for review for at most 90 days. The rest of the
  conversation is not sent.
- The **microphone** is used only when you press the mic button, and permission is asked on first use.
  Speech is recognised by your phone's speech service. EfAi does not send audio to its own server or
  record it.

These providers' own privacy policies apply:
[Groq](https://groq.com/privacy-policy/), [Google Gemini API](https://ai.google.dev/gemini-api/terms),
[OpenRouter](https://openrouter.ai/privacy), [NVIDIA](https://www.nvidia.com/en-us/about-nvidia/privacy-policy/),
[Cloudflare](https://www.cloudflare.com/privacypolicy/) and [Microsoft](https://privacy.microsoft.com/).

### Permissions
Internet, network state and optional microphone. No location, contacts, camera or storage permission is
requested.

### Your controls
You can delete one conversation or all data, reset settings, turn memory off and export your
conversations. Uninstalling the app removes all data stored on the device.

### Children
EfAi is not directed at children under 13.

### Important
AI answers can be wrong. Do not rely on them for medical, legal or financial decisions.

### Contact
Questions: https://github.com/ahmetefeerz/EFAI/issues
