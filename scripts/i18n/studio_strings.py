"""Adds the 3D character studio strings to every locale (idempotent block replace).

Run: python scripts/i18n/studio_strings.py
"""
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parents[2] / "core/designsystem/src/main/res"
KEYS = [
    "studio_title", "studio_entry_desc", "studio_honesty", "studio_gestures",
    "studio_tab_type", "studio_tab_suit", "studio_tab_helmet", "studio_tab_gear", "studio_tab_pack", "studio_tab_extras", "studio_tab_light",
    "type_astronaut", "type_robot", "suit_classic", "suit_sleek", "suit_heavy",
    "mat_fabric", "mat_ceramic", "mat_metal", "mat_carbon",
    "studio_primary", "studio_secondary", "studio_visor", "studio_glove_color", "studio_boot_color", "studio_material", "studio_style",
    "helmet_dome", "helmet_band", "helmet_angular", "glove_standard", "glove_armored", "boot_standard", "boot_magnetic",
    "pack_oxygen", "pack_jetpack", "pack_science", "pack_none",
    "acc_antenna", "acc_lamp", "acc_patch", "acc_belt", "acc_lights",
    "light_studio", "light_disk", "light_cold", "light_sunrise",
    "studio_animate", "studio_reset_camera", "studio_random", "studio_new", "studio_save", "studio_saved",
    "studio_export", "studio_save_file", "studio_exported", "studio_name", "studio_default_name",
    "studio_my_characters", "studio_delete", "studio_delete_confirm", "studio_no_gles", "studio_color", "studio_export_failed", "studio_rotate",
    "studio_use", "studio_active", "studio_entry_active", "studio_use_classic",
]

T = {
"tr": [
 "3D Karakter Stüdyosu", "Gerçek 3D astronot ya da robot tasarla, 360° döndür, GLB olarak dışa aktar.",
 "Bu karakter cihazında prosedürel olarak üretilen gerçek bir 3D modeldir (%1$s üçgen). Resim değildir; GLB olarak dışa aktarılabilir.",
 "Sürükle: döndür · İki parmak: yakınlaştır · Çift dokun: sıfırla",
 "Tür", "Kıyafet", "Kask", "Eldiven ve bot", "Sırt", "Aksesuar", "Işık",
 "Astronot", "Robot", "Klasik", "İnce", "Ağır",
 "Kumaş", "Seramik", "Metal", "Karbon",
 "Ana renk", "Vurgu rengi", "Vizör rengi", "Eldiven rengi", "Bot rengi", "Malzeme", "Kesim",
 "Kubbe", "Bant vizör", "Köşeli", "Standart eldiven", "Zırhlı eldiven", "Standart bot", "Manyetik bot",
 "Çift oksijen tankı", "Jetpack", "Bilim modülü", "Yok",
 "Anten", "Omuz lambası", "Görev arması", "Alet kemeri", "Göğüs ışıkları",
 "Stüdyo", "Disk parıltısı", "Soğuk uzay", "Gün doğumu",
 "Hareket", "Kamerayı sıfırla", "Rastgele üret", "Yeni", "Kaydet", "Kaydedildi",
 "GLB paylaş", "Dosyaya kaydet", "%1$s kaydedildi (%2$s)", "Ad", "Kaşif %1$d",
 "Karakterlerim", "Sil", "“%1$s” silinsin mi? Bu geri alınamaz.", "Bu cihaz 3D stüdyo için gereken OpenGL ES 3.0’ı desteklemiyor.", "Renk %1$d", "Dışa aktarılamadı.", "45° döndür",
 "EfAi karakterim yap", "Ana ekrandaki EfAi karakterin bu", "Ana karakter: %1$s", "Klasik figüre dön",
],
"en": [
 "3D Character Studio", "Design a real 3D astronaut or robot, spin it 360° and export it as GLB.",
 "This character is a real 3D model generated procedurally on your device (%1$s triangles). It is not a picture; you can export it as GLB.",
 "Drag: rotate · Pinch: zoom · Double-tap: reset",
 "Type", "Suit", "Helmet", "Gloves & boots", "Back", "Extras", "Light",
 "Astronaut", "Robot", "Classic", "Sleek", "Heavy",
 "Fabric", "Ceramic", "Metal", "Carbon",
 "Main colour", "Accent colour", "Visor colour", "Glove colour", "Boot colour", "Material", "Cut",
 "Dome", "Visor band", "Angular", "Standard gloves", "Armoured gloves", "Standard boots", "Magnetic boots",
 "Twin oxygen tanks", "Jetpack", "Science module", "None",
 "Antenna", "Shoulder lamp", "Mission patch", "Tool belt", "Chest lights",
 "Studio", "Disk glow", "Cold space", "Sunrise",
 "Motion", "Reset camera", "Randomise", "New", "Save", "Saved",
 "Share GLB", "Save to file", "%1$s saved (%2$s)", "Name", "Explorer %1$d",
 "My characters", "Delete", "Delete “%1$s”? This can’t be undone.", "This device doesn’t support OpenGL ES 3.0, which the 3D studio needs.", "Colour %1$d", "Export failed.", "Rotate 45°",
 "Make my EfAi character", "This is your EfAi character on the home screen", "Main character: %1$s", "Back to classic figure",
],
"de": [
 "3D-Charakterstudio", "Gestalte einen echten 3D-Astronauten oder Roboter, dreh ihn um 360° und exportiere ihn als GLB.",
 "Diese Figur ist ein echtes 3D-Modell, das prozedural auf deinem Gerät erzeugt wird (%1$s Dreiecke). Kein Bild – du kannst sie als GLB exportieren.",
 "Ziehen: drehen · Zwei Finger: zoomen · Doppeltippen: zurücksetzen",
 "Typ", "Anzug", "Helm", "Handschuhe & Stiefel", "Rücken", "Extras", "Licht",
 "Astronaut", "Roboter", "Klassisch", "Schlank", "Schwer",
 "Stoff", "Keramik", "Metall", "Carbon",
 "Hauptfarbe", "Akzentfarbe", "Visierfarbe", "Handschuhfarbe", "Stiefelfarbe", "Material", "Schnitt",
 "Kuppel", "Visierband", "Kantig", "Standardhandschuhe", "Panzerhandschuhe", "Standardstiefel", "Magnetstiefel",
 "Doppelte Sauerstofftanks", "Jetpack", "Wissenschaftsmodul", "Keins",
 "Antenne", "Schulterlampe", "Missionsabzeichen", "Werkzeuggürtel", "Brustlichter",
 "Studio", "Scheibenglühen", "Kalter Raum", "Sonnenaufgang",
 "Bewegung", "Kamera zurücksetzen", "Zufällig", "Neu", "Speichern", "Gespeichert",
 "GLB teilen", "Als Datei speichern", "%1$s gespeichert (%2$s)", "Name", "Entdecker %1$d",
 "Meine Figuren", "Löschen", "„%1$s“ löschen? Das kann nicht rückgängig gemacht werden.", "Dieses Gerät unterstützt OpenGL ES 3.0 nicht, das das 3D-Studio braucht.", "Farbe %1$d", "Export fehlgeschlagen.", "Um 45° drehen",
 "Zu meiner EfAi-Figur machen", "Das ist deine EfAi-Figur auf dem Startbildschirm", "Hauptfigur: %1$s", "Zurück zur klassischen Figur",
],
"fr": [
 "Studio de personnage 3D", "Créez un vrai astronaute ou robot 3D, faites-le pivoter à 360° et exportez-le en GLB.",
 "Ce personnage est un véritable modèle 3D généré de façon procédurale sur votre appareil (%1$s triangles). Ce n'est pas une image : vous pouvez l'exporter en GLB.",
 "Glisser : tourner · Pincer : zoomer · Double-toucher : réinitialiser",
 "Type", "Combinaison", "Casque", "Gants et bottes", "Dos", "Accessoires", "Lumière",
 "Astronaute", "Robot", "Classique", "Fine", "Lourde",
 "Tissu", "Céramique", "Métal", "Carbone",
 "Couleur principale", "Couleur d'accent", "Couleur de visière", "Couleur des gants", "Couleur des bottes", "Matière", "Coupe",
 "Dôme", "Bandeau visière", "Anguleux", "Gants standard", "Gants blindés", "Bottes standard", "Bottes magnétiques",
 "Double réservoir d'oxygène", "Jetpack", "Module scientifique", "Aucun",
 "Antenne", "Lampe d'épaule", "Écusson de mission", "Ceinture à outils", "Lumières de poitrine",
 "Studio", "Lueur du disque", "Espace froid", "Lever de soleil",
 "Animation", "Réinitialiser la caméra", "Aléatoire", "Nouveau", "Enregistrer", "Enregistré",
 "Partager le GLB", "Dans un fichier", "%1$s enregistré (%2$s)", "Nom", "Explorateur %1$d",
 "Mes personnages", "Supprimer", "Supprimer « %1$s » ? C'est définitif.", "Cet appareil ne prend pas en charge OpenGL ES 3.0, requis par le studio 3D.", "Couleur %1$d", "Échec de l'export.", "Pivoter de 45°",
 "En faire mon personnage EfAi", "C’est ton personnage EfAi sur l’écran d’accueil", "Personnage principal : %1$s", "Revenir à la figure classique",
],
"es": [
 "Estudio de personajes 3D", "Diseña un astronauta o robot 3D real, gíralo 360° y expórtalo como GLB.",
 "Este personaje es un modelo 3D real generado de forma procedural en tu dispositivo (%1$s triángulos). No es una imagen: puedes exportarlo como GLB.",
 "Arrastra: girar · Pellizca: zoom · Doble toque: restablecer",
 "Tipo", "Traje", "Casco", "Guantes y botas", "Espalda", "Extras", "Luz",
 "Astronauta", "Robot", "Clásico", "Estilizado", "Pesado",
 "Tela", "Cerámica", "Metal", "Carbono",
 "Color principal", "Color de acento", "Color del visor", "Color de guantes", "Color de botas", "Material", "Corte",
 "Cúpula", "Banda de visor", "Anguloso", "Guantes estándar", "Guantes blindados", "Botas estándar", "Botas magnéticas",
 "Doble tanque de oxígeno", "Jetpack", "Módulo científico", "Ninguno",
 "Antena", "Lámpara de hombro", "Parche de misión", "Cinturón de herramientas", "Luces de pecho",
 "Estudio", "Brillo del disco", "Espacio frío", "Amanecer",
 "Movimiento", "Restablecer cámara", "Aleatorio", "Nuevo", "Guardar", "Guardado",
 "Compartir GLB", "Guardar archivo", "%1$s guardado (%2$s)", "Nombre", "Explorador %1$d",
 "Mis personajes", "Eliminar", "¿Eliminar «%1$s»? No se puede deshacer.", "Este dispositivo no admite OpenGL ES 3.0, necesario para el estudio 3D.", "Color %1$d", "No se pudo exportar.", "Girar 45°",
 "Hacerlo mi personaje de EfAi", "Este es tu personaje de EfAi en la pantalla de inicio", "Personaje principal: %1$s", "Volver a la figura clásica",
],
"ar": [
 "استوديو الشخصيات ثلاثية الأبعاد", "صمّم رائد فضاء أو روبوتًا ثلاثي الأبعاد حقيقيًا، وأدِره ٣٦٠°، وصدّره بصيغة GLB.",
 "هذه الشخصية نموذج ثلاثي الأبعاد حقيقي يُولَّد إجرائيًا على جهازك (%1$s مثلث). ليست صورة؛ ويمكنك تصديرها بصيغة GLB.",
 "اسحب: تدوير · بإصبعين: تكبير · نقرتان: إعادة الضبط",
 "النوع", "البدلة", "الخوذة", "القفازات والأحذية", "الظهر", "إضافات", "الإضاءة",
 "رائد فضاء", "روبوت", "كلاسيكي", "رشيق", "ثقيل",
 "قماش", "سيراميك", "معدن", "كربون",
 "اللون الرئيسي", "لون التمييز", "لون الواقي", "لون القفازات", "لون الأحذية", "الخامة", "القَصّة",
 "قبة", "شريط واقٍ", "مُضلَّع", "قفازات عادية", "قفازات مدرّعة", "أحذية عادية", "أحذية مغناطيسية",
 "خزانا أكسجين", "حقيبة نفاثة", "وحدة علمية", "بدون",
 "هوائي", "مصباح الكتف", "شارة المهمة", "حزام الأدوات", "أضواء الصدر",
 "استوديو", "توهّج القرص", "فضاء بارد", "شروق",
 "الحركة", "إعادة ضبط الكاميرا", "توليد عشوائي", "جديد", "حفظ", "تم الحفظ",
 "مشاركة GLB", "حفظ في ملف", "تم حفظ %1$s (%2$s)", "الاسم", "مستكشف %1$d",
 "شخصياتي", "حذف", "هل تريد حذف «%1$s»؟ لا يمكن التراجع عن ذلك.", "هذا الجهاز لا يدعم OpenGL ES 3.0 الذي يحتاجه الاستوديو ثلاثي الأبعاد.", "اللون %1$d", "تعذّر التصدير.", "تدوير 45°",
 "اجعله شخصيتي في EfAi", "هذه شخصيتك في EfAi على الشاشة الرئيسية", "الشخصية الرئيسية: %1$s", "العودة إلى الشكل الكلاسيكي",
],
}

DIRS = {"tr": "values", "en": "values-en", "de": "values-de", "fr": "values-fr", "es": "values-es", "ar": "values-ar"}
BEGIN, END = "    <!-- studio:begin -->", "    <!-- studio:end -->"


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
