# KothaBoard — Feature Checklist

KothaBoard is an original app written from scratch. This checklist tracks
feature parity with the feature list Tasrif uses in Ridmik Keyboard
(verified from its Play Store listing, 2026-12-05) plus KothaBoard's own
extras, so no feature is lost across phases. Nothing here is copied code,
assets, names or dictionaries from any other app.

## Status

- **v0.1.0 (Phase 1) — SHIPPED in this repo:** AI voice dictation app
  (big mic button → Gemini cleans the speech → copy / share / edit +
  local history), BYOK Gemini key in Settings, Bengali error messages.
- **v0.2.0 (Phase 1) — this release:** auto-switch fallback chain so a
  daily quota never stops dictation: Gemini models rotate on 429/quota
  (gemini-2.5-flash-lite → gemini-2.5-flash → gemini-2.0-flash, same
  key), then the Groq backup provider takes over (Whisper
  whisper-large-v3-turbo transcription, language bn + a Groq chat model
  — openai/gpt-oss-20b, fallback openai/gpt-oss-120b — applying the same
  cleanup rules). Settings gains a second, optional free Groq key field
  (console.groq.com, on-device only). The result screen shows which
  engine produced the text ("Gemini" / "Groq backup"). Non-quota errors
  (bad key, network) do NOT rotate — they show their Bengali message at
  once.

## Ridmik feature-parity checklist (from the project plan, §৯)

| # | Feature | Phase |
|---|---------|-------|
| 1 | বাংলা phonetic keyboard (Avro-style) | 2 |
| 2 | National (জাতীয়) + Probhat layout | 2 |
| 3 | পুরো emoji set | 2 |
| 4 | Continuous voice typing | 1 ✅ (app) + 3 (in-keyboard) — ours is AI-cleaned, better |
| 5 | Theme + theme store | 2 (no store — all themes free, built-in) |
| 6 | Next-word suggestion | 2 |
| 7 | Suggestion-এ emoji | 2 |
| 8 | Number pad | 2 |
| 9 | Number row (বড়/ছোট বেছে নেওয়া) | 2 |
| 10 | Clipboard — সম্প্রতি copy করা লেখা + pin করা লেখা | 2 |
| 11 | Quick text editing (cut/copy/paste/select, arrow keys) | 2 |
| 12 | Arabic + Chakma language add-on | end of 2 / 4 |
| 13 | Space key ধরে টেনে cursor সরানো | 2 |
| 14 | Keyboard-এর উচ্চতা portrait/landscape আলাদা করে ঠিক করা | 2 |
| 15 | Spell checker | 2 |
| 16 | Emoji search (বাংলা + English-এ খোঁজা) | 2 |
| 17 | নিজের theme বানানো (theme builder) | end of 2 |
| 18 | GIF / sticker | 4 (needs a free external source) |
| 19 | Settings/theme/clipboard backup | 2 |

## KothaBoard extras (not in Ridmik)

- [x] AI-cleaned dictation — fillers removed, self-corrections resolved
      to the final version, punctuation added automatically (Phase 1)
- [x] User's own free Gemini API key (BYOK) — no weekly dictation limit
      like Typeless, no subscription (Phase 1)
- [x] Auto-switch fallback chain — Gemini model rotation on quota, then
      Groq backup provider (Whisper + chat-model cleanup), engine shown
      on the result screen (Phase 1, v0.2)
- [x] Local dictation history on-device (Phase 1)
- [ ] Voice commands: "নতুন লাইন", "মুছে দাও" (Phase 3)
- [x] No premium lock, no ads, no tracking (all phases)
- [x] Permanent signing keystore — updates install over the old version,
      data survives (from v0.1)

## Phase roadmap

1. **Phase 1 (v0.1):** voice dictation app — this release.
2. **Phase 2:** real Android keyboard (IME) — phonetic + fixed layouts,
   English, emoji, clipboard, suggestions, themes, all free.
3. **Phase 3:** AI voice button inside the keyboard + voice commands.
4. **Phase 4 (only if wanted):** offline voice model, Arabic/Chakma,
   GIF/sticker, Play Store.
