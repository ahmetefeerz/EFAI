// Natural read-aloud through Azure AI Speech (neural voices). Optional: without AZURE_SPEECH_KEY the
// endpoint answers NOT_CONFIGURED and the app keeps using the phone's own voice.
//
// The key lives only in Vercel environment variables. Text is sent to Azure to be spoken and is never
// logged or stored here. Character budgets keep usage inside the free (F0) tier by default.
'use strict';

const env = (k, d) => (process.env[k] === undefined || process.env[k] === '' ? d : process.env[k]);

const SPEECH = {
  key: env('AZURE_SPEECH_KEY', ''),
  region: env('AZURE_SPEECH_REGION', ''),
  // F0 gives 0.5M characters a month; ~15k a day stays under it with headroom.
  dailyChars: +env('SPEECH_DAILY_CHARS', '15000'),
  perUserDayChars: +env('SPEECH_CHARS_PER_USER_DAY', '4000'),
  perMinute: +env('SPEECH_RATE_PER_MINUTE', '30'),
  maxChars: 1500,
  timeoutMs: +env('SPEECH_TIMEOUT_MS', '20000'),
};

// Default neural voices per app language; each can be overridden, e.g. VOICE_TR_FEMALE=tr-TR-EmelNeural.
const DEFAULT_VOICES = {
  tr: { female: 'tr-TR-EmelNeural', male: 'tr-TR-AhmetNeural', locale: 'tr-TR' },
  en: { female: 'en-US-JennyNeural', male: 'en-US-GuyNeural', locale: 'en-US' },
  de: { female: 'de-DE-KatjaNeural', male: 'de-DE-ConradNeural', locale: 'de-DE' },
  fr: { female: 'fr-FR-DeniseNeural', male: 'fr-FR-HenriNeural', locale: 'fr-FR' },
  es: { female: 'es-ES-ElviraNeural', male: 'es-ES-AlvaroNeural', locale: 'es-ES' },
  ar: { female: 'ar-SA-ZariyahNeural', male: 'ar-SA-HamedNeural', locale: 'ar-SA' },
};

// Extra voices the app may ask for by key. Multilingual voices speak any supported language (the text is
// wrapped in <lang>); HD ("Dragon") voices are the most natural but may not exist in every region.
const CATALOG = {
  ava: { name: 'en-US-AvaMultilingualNeural', multi: true },
  andrew: { name: 'en-US-AndrewMultilingualNeural', multi: true },
  emma: { name: 'en-US-EmmaMultilingualNeural', multi: true },
  brian: { name: 'en-US-BrianMultilingualNeural', multi: true },
  seraphina: { name: 'de-DE-SeraphinaMultilingualNeural', multi: true },
  florian: { name: 'de-DE-FlorianMultilingualNeural', multi: true },
  vivienne: { name: 'fr-FR-VivienneMultilingualNeural', multi: true },
  remy: { name: 'fr-FR-RemyMultilingualNeural', multi: true },
  'ava-hd': { name: 'en-US-Ava:DragonHDLatestNeural', multi: true },
  'andrew-hd': { name: 'en-US-Andrew:DragonHDLatestNeural', multi: true },
  'emma-hd': { name: 'en-US-Emma:DragonHDLatestNeural', multi: true },
  'brian-hd': { name: 'en-US-Brian:DragonHDLatestNeural', multi: true },
};

const speechConfigured = () => !!SPEECH.key && /^[a-z0-9]+$/.test(SPEECH.region);

function voiceFor(language, voice) {
  const v = DEFAULT_VOICES[language];
  if (!v) return null;
  if (CATALOG[voice]) return { name: CATALOG[voice].name, locale: v.locale, multi: CATALOG[voice].multi };
  const g = voice === 'male' ? 'male' : 'female';
  return { name: env(`VOICE_${language.toUpperCase()}_${g.toUpperCase()}`, v[g]), locale: v.locale };
}

const escapeXml = (s) => s
  .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
  .replace(/"/g, '&quot;').replace(/'/g, '&apos;');

/** Returns an error string, or null when the request is acceptable. */
function validateSpeech(b) {
  if (!b || typeof b !== 'object' || typeof b.text !== 'string') return 'Malformed request';
  if (!b.text.trim()) return 'Nothing to speak';
  if (b.text.length > SPEECH.maxChars) return 'Text too long';
  if (!DEFAULT_VOICES[b.language]) return 'Unsupported language';
  if (b.voice != null && b.voice !== 'female' && b.voice !== 'male' && !CATALOG[b.voice]) return 'Unknown voice';
  return null;
}

function ssml(text, v) {
  // Strip control characters Azure rejects; the text is already plain (markdown removed on the phone).
  const clean = text.replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, ' ');
  return `<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='${v.locale}'>` +
    `<voice name='${escapeXml(v.name)}'>` +
    (v.multi ? `<lang xml:lang='${v.locale}'>${escapeXml(clean)}</lang>` : escapeXml(clean)) +
    '</voice></speak>';
}

async function synthesize(text, v, signal) {
  return fetch(`https://${SPEECH.region}.tts.speech.microsoft.com/cognitiveservices/v1`, {
    method: 'POST',
    headers: {
      'Ocp-Apim-Subscription-Key': SPEECH.key,
      'Content-Type': 'application/ssml+xml',
      'X-Microsoft-OutputFormat': 'audio-24khz-48kbitrate-mono-mp3',
      'User-Agent': 'efai-proxy',
    },
    body: ssml(text, v),
    signal,
  });
}

module.exports = { SPEECH, DEFAULT_VOICES, CATALOG, speechConfigured, voiceFor, escapeXml, validateSpeech, ssml, synthesize };
