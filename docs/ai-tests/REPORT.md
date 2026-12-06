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
