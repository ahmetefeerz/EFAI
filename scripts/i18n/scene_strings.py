"""Adds the scene interaction strings (delete + undo) to every locale (idempotent block replace).

Run: python scripts/i18n/scene_strings.py
"""
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parents[2] / "core/designsystem/src/main/res"
KEYS = ["conversation_deleted", "action_undo", "conversation_restored"]
T = {
    "tr": ["Sohbet kara deliğe çekildi", "Geri al", "Sohbet geri getirildi"],
    "en": ["Conversation pulled into the black hole", "Undo", "Conversation restored"],
    "de": ["Unterhaltung ins Schwarze Loch gezogen", "Rückgängig", "Unterhaltung wiederhergestellt"],
    "fr": ["Conversation aspirée par le trou noir", "Annuler", "Conversation restaurée"],
    "es": ["Conversación absorbida por el agujero negro", "Deshacer", "Conversación restaurada"],
    "ar": ["سُحبت المحادثة إلى الثقب الأسود", "تراجع", "استُعيدت المحادثة"],
}
DIRS = {"tr": "values", "en": "values-en", "de": "values-de", "fr": "values-fr", "es": "values-es", "ar": "values-ar"}
BEGIN, END = "    <!-- scene:begin -->", "    <!-- scene:end -->"


def esc(v: str) -> str:
    return v.replace("&", "&amp;").replace("<", "&lt;").replace("'", "\'").replace('"', '\\"')


for lang, values in T.items():
    assert len(values) == len(KEYS), (lang, len(values), len(KEYS))
    f = ROOT / DIRS[lang] / "strings.xml"
    s = f.read_text(encoding="utf-8")
    s = re.sub(re.escape(BEGIN) + r".*?" + re.escape(END) + r"\n", "", s, flags=re.S)
    block = BEGIN + "\n" + "".join(f'    <string name="{k}">{esc(v)}</string>\n' for k, v in zip(KEYS, values)) + END + "\n"
    s = s.replace("</resources>", block + "</resources>")
    f.write_text(s, encoding="utf-8")
    print(lang, "ok", len(values))
