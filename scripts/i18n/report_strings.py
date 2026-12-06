"""Adds the AI-answer report strings to every locale (idempotent block replace).

Run: python scripts/i18n/report_strings.py
"""
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parents[2] / "core/designsystem/src/main/res"
KEYS = ["report_answer", "report_title", "report_body", "report_reason_offensive", "report_reason_harmful",
        "report_reason_sexual", "report_reason_misleading", "report_reason_other", "report_note_hint",
        "report_include_answer", "report_send", "report_sent", "report_failed"]
T = {
    "tr": ["Yanıtı bildir", "Yanıtı bildir", "Bu yanıtta ne sorun var? Bildirimin uygulamayı işletene gider; sohbetin geri kalanı gönderilmez.",
           "Saldırgan veya nefret içeriyor", "Zararlı veya tehlikeli", "Cinsel içerik", "Yanlış veya yanıltıcı", "Başka bir sorun",
           "Not (isteğe bağlı)", "Bu yanıtın metnini ekle", "Gönder", "Teşekkürler, bildirimin gönderildi",
           "Bildirim şu an gönderilemedi. Bağlantını kontrol edip tekrar dene."],
    "en": ["Report answer", "Report this answer", "What's wrong with this answer? Your report goes to the app's operator; the rest of the conversation is not sent.",
           "Offensive or hateful", "Harmful or dangerous", "Sexual content", "Wrong or misleading", "Something else",
           "Note (optional)", "Include the text of this answer", "Send", "Thanks, your report was sent",
           "The report couldn't be sent right now. Check your connection and try again."],
    "de": ["Antwort melden", "Diese Antwort melden", "Was stimmt mit dieser Antwort nicht? Deine Meldung geht an den Betreiber der App; der Rest des Gesprächs wird nicht gesendet.",
           "Beleidigend oder hasserfüllt", "Schädlich oder gefährlich", "Sexuelle Inhalte", "Falsch oder irreführend", "Etwas anderes",
           "Notiz (optional)", "Text dieser Antwort mitsenden", "Senden", "Danke, deine Meldung wurde gesendet",
           "Die Meldung konnte gerade nicht gesendet werden. Prüfe deine Verbindung und versuche es erneut."],
    "fr": ["Signaler la réponse", "Signaler cette réponse", "Quel est le problème ? Ton signalement est envoyé à l'opérateur de l'app ; le reste de la conversation n'est pas envoyé.",
           "Offensant ou haineux", "Nuisible ou dangereux", "Contenu sexuel", "Faux ou trompeur", "Autre chose",
           "Note (facultatif)", "Joindre le texte de cette réponse", "Envoyer", "Merci, ton signalement a été envoyé",
           "Le signalement n'a pas pu être envoyé. Vérifie ta connexion et réessaie."],
    "es": ["Denunciar respuesta", "Denunciar esta respuesta", "¿Qué problema tiene esta respuesta? Tu denuncia llega al operador de la app; el resto de la conversación no se envía.",
           "Ofensiva o de odio", "Dañina o peligrosa", "Contenido sexual", "Incorrecta o engañosa", "Otra cosa",
           "Nota (opcional)", "Incluir el texto de esta respuesta", "Enviar", "Gracias, tu denuncia se envió",
           "No se pudo enviar la denuncia ahora. Revisa tu conexión e inténtalo de nuevo."],
    "ar": ["الإبلاغ عن الإجابة", "الإبلاغ عن هذه الإجابة", "ما المشكلة في هذه الإجابة؟ يصل بلاغك إلى مشغّل التطبيق، ولا تُرسل بقية المحادثة.",
           "مسيء أو يحض على الكراهية", "ضار أو خطير", "محتوى جنسي", "خاطئ أو مضلل", "شيء آخر",
           "ملاحظة (اختيارية)", "تضمين نص هذه الإجابة", "إرسال", "شكرًا، تم إرسال بلاغك",
           "تعذّر إرسال البلاغ الآن. تحقق من اتصالك وحاول مرة أخرى."],
}
DIRS = {"tr": "values", "en": "values-en", "de": "values-de", "fr": "values-fr", "es": "values-es", "ar": "values-ar"}
BEGIN, END = "    <!-- report:begin -->", "    <!-- report:end -->"


def esc(v: str) -> str:
    return v.replace("&", "&amp;").replace("<", "&lt;").replace("'", "\\'").replace('"', '\\"')


for lang, values in T.items():
    assert len(values) == len(KEYS), (lang, len(values), len(KEYS))
    f = ROOT / DIRS[lang] / "strings.xml"
    s = f.read_text(encoding="utf-8")
    s = re.sub(re.escape(BEGIN) + r".*?" + re.escape(END) + r"\n", "", s, flags=re.S)
    block = BEGIN + "\n" + "".join(f'    <string name="{k}">{esc(v)}</string>\n' for k, v in zip(KEYS, values)) + END + "\n"
    s = s.replace("</resources>", block + "</resources>")
    f.write_text(s, encoding="utf-8")
    print(lang, "ok", len(values))
