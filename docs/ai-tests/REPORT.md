# EfAi multilingual AI check

Server: `https://efai-proxy.vercel.app` · 2026-12-06 20:38 · script: `scripts/ai_language_check.py`

✅ = answered, in the expected language and shape (heuristic check); ❌ = see note. Full answers: `results.json`.

| Scenario | Türkçe | English | Deutsch | Français | Español | العربية |
|---|---|---|---|---|---|---|
| general_qa | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| doc_summary | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| doc_qa | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| academic | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| simplify | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| quiz | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| flashcards | ✅ | ❌ lang=None | ✅ | ✅ | ✅ | ✅ |
| long_analysis | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| cross_language_doc | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| language_switch | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| explicit_language | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| streaming | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |

**71/72 passed.**

## Notes (manual review)

- **English · flashcards ❌ is a detector false negative, not a model failure.** The answer is valid flashcard JSON in English (`"Sun" → "Star at center"`, `"Mars" → "Red planet"` …). Card texts are 2–3 words, so the stop-word heuristic finds fewer than two English stop-words and returns `None`. The automated score above is left as recorded (71/72); by manual review the answer is correct.
- **What "doc_summary / doc_qa / cross_language_doc" cover:** these send the document *text* with the question. In the app, the chat attach button reads TXT, Markdown, CSV, JSON and DOCX files (up to 4 MB, long text is truncated) and sends their text the same way. **PDF and scanned images (OCR) are not supported and were not tested**; this is listed in `docs/TASKS.md`.
- **Scope of the check:** one run per cell against the deployed proxy on the free Groq tier; language and output shape are checked heuristically, factual accuracy is spot-checked only. Results can vary between runs and model versions; re-run with `python scripts/ai_language_check.py`.
- **Not tested:** voice input/transcription per language, very long documents beyond the request size limit, and rate-limit behaviour under concurrent users.
