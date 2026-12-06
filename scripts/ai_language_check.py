"""
EfAi multilingual AI check: runs the same scenarios in every supported answer language against a
live EfAi server (the Vercel proxy by default) and records whether each answer came back, in the
expected language and in the expected shape. Nothing secret is needed: it uses the app's anonymous
session endpoint like the app does.

    python scripts/ai_language_check.py [--base https://efai-proxy.vercel.app] [--out docs/ai-tests]

Writes results.json (all answers, for human review) and REPORT.md (pass/fail table).
Language detection here is a heuristic (script + common-word counts); answers are also kept in full
so a person can read them.
"""
import argparse, json, os, re, sys, time, urllib.request, urllib.error, uuid

LANGS = ['tr', 'en', 'de', 'fr', 'es', 'ar']
NAMES = {'tr': 'Türkçe', 'en': 'English', 'de': 'Deutsch', 'fr': 'Français', 'es': 'Español', 'ar': 'العربية'}

DOC = {
    'tr': ("Su döngüsü, suyun yeryüzü ile atmosfer arasında sürekli dolaşımıdır. Güneş ısısı okyanus, göl ve "
           "nehirlerdeki suyu buharlaştırır; sıcaklık ve rüzgâr arttıkça buharlaşma hızlanır. Yükselen su buharı "
           "soğuyarak yoğunlaşır ve bulutları oluşturur. Bulutlardaki damlacıklar büyüyünce yağmur, kar veya dolu "
           "olarak yere düşer. Yağışın bir kısmı toprağa sızarak yeraltı sularını besler, bir kısmı ise akarsularla "
           "yeniden denizlere ulaşır. Bitkiler de terleme yoluyla atmosfere su buharı verir."),
    'en': ("The water cycle is the continuous movement of water between the Earth's surface and the atmosphere. "
           "Heat from the Sun evaporates water from oceans, lakes and rivers; evaporation speeds up as temperature "
           "and wind increase. Rising water vapour cools, condenses and forms clouds. When the droplets in clouds "
           "grow large enough, they fall as rain, snow or hail. Part of the precipitation soaks into the ground and "
           "refills groundwater, while the rest flows back to the sea through rivers. Plants also release water "
           "vapour into the air through transpiration."),
    'de': ("Der Wasserkreislauf ist die ständige Bewegung des Wassers zwischen der Erdoberfläche und der Atmosphäre. "
           "Die Wärme der Sonne lässt Wasser aus Ozeanen, Seen und Flüssen verdunsten; je höher Temperatur und Wind, "
           "desto schneller verdunstet es. Der aufsteigende Wasserdampf kühlt ab, kondensiert und bildet Wolken. "
           "Werden die Tröpfchen groß genug, fallen sie als Regen, Schnee oder Hagel. Ein Teil des Niederschlags "
           "versickert und füllt das Grundwasser auf, der Rest fließt über Flüsse zurück ins Meer. Auch Pflanzen "
           "geben durch Transpiration Wasserdampf an die Luft ab."),
    'fr': ("Le cycle de l'eau est le mouvement continu de l'eau entre la surface de la Terre et l'atmosphère. "
           "La chaleur du Soleil fait évaporer l'eau des océans, des lacs et des rivières ; l'évaporation s'accélère "
           "quand la température et le vent augmentent. La vapeur d'eau qui monte se refroidit, se condense et forme "
           "des nuages. Lorsque les gouttelettes deviennent assez grosses, elles tombent sous forme de pluie, de neige "
           "ou de grêle. Une partie des précipitations s'infiltre dans le sol et alimente les nappes souterraines, "
           "le reste retourne à la mer par les rivières. Les plantes libèrent aussi de la vapeur d'eau par transpiration."),
    'es': ("El ciclo del agua es el movimiento continuo del agua entre la superficie de la Tierra y la atmósfera. "
           "El calor del Sol evapora el agua de los océanos, lagos y ríos; la evaporación se acelera cuando aumentan "
           "la temperatura y el viento. El vapor de agua que asciende se enfría, se condensa y forma nubes. Cuando las "
           "gotas de las nubes crecen lo suficiente, caen como lluvia, nieve o granizo. Una parte de la precipitación "
           "se filtra en el suelo y recarga las aguas subterráneas, y el resto vuelve al mar por los ríos. Las plantas "
           "también liberan vapor de agua al aire mediante la transpiración."),
    'ar': ("دورة الماء هي الحركة المستمرة للماء بين سطح الأرض والغلاف الجوي. تعمل حرارة الشمس على تبخير الماء من "
           "المحيطات والبحيرات والأنهار، ويزداد التبخر سرعةً كلما ارتفعت درجة الحرارة وازدادت الرياح. يبرد بخار الماء "
           "الصاعد ويتكاثف فيكوّن السحب. وعندما تكبر القطرات في السحب بما يكفي، تسقط على شكل مطر أو ثلج أو برد. "
           "يتسرب جزء من الأمطار إلى التربة فيغذي المياه الجوفية، بينما يعود الباقي إلى البحر عبر الأنهار. كما تطلق "
           "النباتات بخار الماء في الهواء عن طريق النتح."),
}

EXTRA = {
    'tr': ("İklim değişikliği bu döngüyü hızlandırıyor. Daha sıcak bir atmosfer daha fazla nem tutabildiği için bazı "
           "bölgelerde şiddetli yağışlar ve seller artarken, başka bölgelerde kuraklık süreleri uzuyor. Dağlardaki kar "
           "örtüsünün erken erimesi, yaz aylarında nehirlerin daha az su taşımasına yol açıyor. Bu durum tarım, içme "
           "suyu ve enerji üretimi için ciddi planlama gerektiriyor. Uzmanlar suyun verimli kullanımını, yeraltı "
           "sularının korunmasını ve yağmur suyunun toplanmasını önemli uyum yöntemleri olarak görüyor."),
    'en': ("Climate change is speeding up this cycle. Because a warmer atmosphere can hold more moisture, some regions "
           "see more intense rainfall and floods while others face longer droughts. Mountain snow that melts earlier "
           "means rivers carry less water in summer. This calls for careful planning for farming, drinking water and "
           "energy production. Experts see efficient water use, protecting groundwater and harvesting rainwater as "
           "important ways to adapt."),
    'de': ("Der Klimawandel beschleunigt diesen Kreislauf. Weil eine wärmere Atmosphäre mehr Feuchtigkeit aufnehmen kann, "
           "nehmen in manchen Regionen Starkregen und Überschwemmungen zu, während andere längere Dürren erleben. Früh "
           "schmelzender Schnee in den Bergen führt dazu, dass Flüsse im Sommer weniger Wasser führen. Das erfordert "
           "sorgfältige Planung für Landwirtschaft, Trinkwasser und Energieerzeugung. Fachleute sehen sparsamen "
           "Wasserverbrauch, den Schutz des Grundwassers und das Sammeln von Regenwasser als wichtige Anpassungen."),
    'fr': ("Le changement climatique accélère ce cycle. Comme une atmosphère plus chaude retient davantage d'humidité, "
           "certaines régions connaissent des pluies plus intenses et des inondations, tandis que d'autres subissent des "
           "sécheresses plus longues. La neige de montagne qui fond plus tôt fait que les rivières transportent moins "
           "d'eau en été. Cela exige une planification attentive pour l'agriculture, l'eau potable et la production "
           "d'énergie. Les experts considèrent l'usage économe de l'eau, la protection des nappes et la récupération "
           "de l'eau de pluie comme des moyens d'adaptation importants."),
    'es': ("El cambio climático está acelerando este ciclo. Como una atmósfera más cálida puede retener más humedad, en "
           "algunas regiones aumentan las lluvias intensas y las inundaciones, mientras que otras sufren sequías más "
           "largas. La nieve de las montañas que se derrite antes hace que los ríos lleven menos agua en verano. Esto "
           "exige una planificación cuidadosa para la agricultura, el agua potable y la producción de energía. Los "
           "expertos consideran el uso eficiente del agua, la protección de los acuíferos y la recogida de agua de "
           "lluvia como formas importantes de adaptación."),
    'ar': ("يعمل تغير المناخ على تسريع هذه الدورة. فلأن الغلاف الجوي الأكثر دفئًا يستطيع الاحتفاظ بمزيد من الرطوبة، "
           "تشهد بعض المناطق أمطارًا غزيرة وفيضانات أكثر، بينما تعاني مناطق أخرى من فترات جفاف أطول. كما أن ذوبان "
           "الثلوج في الجبال مبكرًا يعني أن الأنهار تحمل كمية أقل من الماء في الصيف. ويتطلب ذلك تخطيطًا دقيقًا للزراعة "
           "ومياه الشرب وإنتاج الطاقة. ويرى الخبراء أن الاستخدام الرشيد للمياه وحماية المياه الجوفية وجمع مياه الأمطار "
           "من أهم وسائل التكيف."),
}

Q = {  # general, doc summary, doc question, academic, simplify, long analysis, cross-language doc question, switch-to-English
    'tr': ["Kara delik nedir? Kısaca açıkla.", "Bu belgeyi üç maddede özetle.", "Belgeye göre buharlaşmayı ne hızlandırır?",
           "Fotosentezi lise düzeyinde, bilimsel terimlerle açıkla.",
           "Bu cümleyi bir çocuğun anlayacağı şekilde sadeleştir: \"Enflasyon, genel fiyat düzeyinin sürekli artması sonucu paranın satın alma gücünün azalmasıdır.\"",
           "Bu metni analiz et: ana fikir, sebep-sonuç ilişkileri ve öneriler neler?", "Bu belge neyi anlatıyor? Türkçe özetle."],
    'en': ["What is a black hole? Explain briefly.", "Summarise this document in three bullet points.", "According to the document, what speeds up evaporation?",
           "Explain photosynthesis at high-school level using scientific terms.",
           "Simplify this sentence so a child can understand it: \"Inflation is the decline in the purchasing power of money resulting from a sustained increase in the general price level.\"",
           "Analyse this text: what are the main idea, the cause-and-effect links and the recommendations?", "What is this document about? Summarise it in English."],
    'de': ["Was ist ein Schwarzes Loch? Erkläre es kurz.", "Fasse dieses Dokument in drei Stichpunkten zusammen.", "Was beschleunigt laut dem Dokument die Verdunstung?",
           "Erkläre die Photosynthese auf Oberstufenniveau mit Fachbegriffen.",
           "Vereinfache diesen Satz, sodass ein Kind ihn versteht: \"Inflation ist der Verlust der Kaufkraft des Geldes infolge eines anhaltenden Anstiegs des allgemeinen Preisniveaus.\"",
           "Analysiere diesen Text: Was sind Hauptgedanke, Ursache-Wirkungs-Zusammenhänge und Empfehlungen?", "Worum geht es in diesem Dokument? Fasse es auf Deutsch zusammen."],
    'fr': ["Qu'est-ce qu'un trou noir ? Explique brièvement.", "Résume ce document en trois points.", "D'après le document, qu'est-ce qui accélère l'évaporation ?",
           "Explique la photosynthèse au niveau lycée avec des termes scientifiques.",
           "Simplifie cette phrase pour qu'un enfant la comprenne : « L'inflation est la baisse du pouvoir d'achat de la monnaie résultant d'une hausse durable du niveau général des prix. »",
           "Analyse ce texte : quelles sont l'idée principale, les relations de cause à effet et les recommandations ?", "De quoi parle ce document ? Résume-le en français."],
    'es': ["¿Qué es un agujero negro? Explícalo brevemente.", "Resume este documento en tres puntos.", "Según el documento, ¿qué acelera la evaporación?",
           "Explica la fotosíntesis a nivel de bachillerato con términos científicos.",
           "Simplifica esta frase para que un niño la entienda: «La inflación es la pérdida del poder adquisitivo del dinero como consecuencia de un aumento sostenido del nivel general de precios».",
           "Analiza este texto: ¿cuáles son la idea principal, las relaciones de causa y efecto y las recomendaciones?", "¿De qué trata este documento? Resúmelo en español."],
    'ar': ["ما هو الثقب الأسود؟ اشرح باختصار.", "لخّص هذه الوثيقة في ثلاث نقاط.", "وفقًا للوثيقة، ما الذي يسرّع التبخر؟",
           "اشرح عملية البناء الضوئي بمستوى المرحلة الثانوية مستخدمًا المصطلحات العلمية.",
           "بسّط هذه الجملة ليفهمها طفل: «التضخم هو انخفاض القوة الشرائية للنقود نتيجة ارتفاع مستمر في المستوى العام للأسعار».",
           "حلّل هذا النص: ما الفكرة الرئيسية، وما علاقات السبب والنتيجة، وما التوصيات؟", "عمّ تتحدث هذه الوثيقة؟ لخّصها باللغة العربية."],
}
TOPIC = {'tr': 'Güneş sistemi', 'en': 'The solar system', 'de': 'Das Sonnensystem', 'fr': 'Le système solaire', 'es': 'El sistema solar', 'ar': 'المجموعة الشمسية'}
# The document used for the cross-language case is in another language than the question.
CROSS_DOC = {'tr': 'en', 'en': 'de', 'de': 'fr', 'fr': 'es', 'es': 'ar', 'ar': 'tr'}
SWITCH_TO = {'tr': 'en', 'en': 'tr', 'de': 'en', 'fr': 'en', 'es': 'en', 'ar': 'en'}
SWITCH_Q = {'en': "Thanks. Now tell me in one sentence why the sky is blue.", 'tr': "Teşekkürler. Şimdi gökyüzünün neden mavi olduğunu tek cümleyle söyle."}

STOP = {
    'tr': set("ve bir bu için ile da de çok ama olarak gibi daha ne mi olan olur ise en kadar sonra veya göre".split()),
    'en': set("the and is of to in you it that for with are this as by be or on which from".split()),
    'de': set("der die und das ist nicht ich mit sie ein eine auf für den des im zu sich von wird".split()),
    'fr': set("le la les et est des une un pour que dans pas vous du en sur qui par au se".split()),
    'es': set("el la los las y es que una para por con del como en se al un lo su".split()),
}

def detect(text):
    t = text[:3000]
    letters = [c for c in t if c.isalpha()]
    if not letters:
        return None
    if sum(1 for c in letters if '؀' <= c <= 'ۿ') / len(letters) > 0.5:
        return 'ar'
    words = re.findall(r"[^\W\d_]+'?", t.lower())
    score = {k: sum(1 for w in words if w in s) for k, s in STOP.items()}
    if any(c in t for c in 'ğışİ'):
        score['tr'] += 5
    best = max(score, key=score.get)
    return best if score[best] >= 2 else None

def strings_of(obj):
    if isinstance(obj, str):
        return [obj]
    if isinstance(obj, dict):
        return [s for v in obj.values() for s in strings_of(v)]
    if isinstance(obj, list):
        return [s for v in obj for s in strings_of(v)]
    return []

class Client:
    def __init__(self, base):
        self.base = base.rstrip('/')
        self.token = None

    def _post(self, path, body, auth=True, stream=False):
        req = urllib.request.Request(self.base + path, data=json.dumps(body).encode('utf-8'), method='POST',
                                     headers={'content-type': 'application/json', 'user-agent': 'efai-language-check'})
        if auth:
            req.add_header('authorization', 'Bearer ' + self.token)
        return urllib.request.urlopen(req, timeout=120)

    def session(self):
        with self._post('/v1/session', {'installId': 'language-check-' + uuid.uuid4().hex[:16]}, auth=False) as r:
            self.token = json.load(r)['token']

    def chat(self, messages, task='chat', attachment=None, language=None, stream=False):
        body = {'messages': messages, 'tier': 'fast', 'task': task, 'stream': stream}
        if attachment:
            body['attachment'] = attachment
        if language:
            body['language'] = language
        t0 = time.time()
        try:
            with self._post('/v1/chat', body, stream=stream) as r:
                if not stream:
                    return json.load(r)['text'], round(time.time() - t0, 1), None, 0
                text, deltas, err = '', 0, None
                event = None
                for raw in r:
                    line = raw.decode('utf-8').rstrip('\n')
                    if line.startswith('event:'):
                        event = line[6:].strip()
                    elif line.startswith('data:'):
                        data = json.loads(line[5:].strip())
                        if event == 'delta':
                            text += data.get('text', ''); deltas += 1
                        elif event == 'error':
                            err = data.get('code')
                return text, round(time.time() - t0, 1), err, deltas
        except urllib.error.HTTPError as e:
            try:
                code = json.load(e).get('code')
            except Exception:
                code = str(e.code)
            return None, round(time.time() - t0, 1), code, 0
        except Exception as e:
            return None, round(time.time() - t0, 1), type(e).__name__, 0

def scenarios(lang):
    q, doc = Q[lang], DOC[lang]
    att = {'name': 'water.txt', 'text': doc}
    yield 'general_qa', dict(messages=[{'role': 'user', 'content': q[0]}]), lang, 'text'
    yield 'doc_summary', dict(messages=[{'role': 'user', 'content': q[1]}], attachment=att), lang, 'text'
    yield 'doc_qa', dict(messages=[{'role': 'user', 'content': q[2]}], attachment=att), lang, 'text'
    yield 'academic', dict(messages=[{'role': 'user', 'content': q[3]}]), lang, 'text'
    yield 'simplify', dict(messages=[{'role': 'user', 'content': q[4]}]), lang, 'text'
    yield 'quiz', dict(messages=[{'role': 'user', 'content': TOPIC[lang]}], task='quiz'), lang, 'quiz'
    yield 'flashcards', dict(messages=[{'role': 'user', 'content': TOPIC[lang]}], task='flashcards'), lang, 'flashcards'
    yield 'long_analysis', dict(messages=[{'role': 'user', 'content': q[5]}], attachment={'name': 'climate.txt', 'text': doc + '\n\n' + EXTRA[lang] + '\n\n' + doc}), lang, 'text'
    other = CROSS_DOC[lang]
    yield 'cross_language_doc', dict(messages=[{'role': 'user', 'content': q[6]}], attachment={'name': 'doc.txt', 'text': DOC[other]}), lang, 'text'
    to = SWITCH_TO[lang]
    yield 'language_switch', dict(messages=[{'role': 'user', 'content': q[0]}, {'role': 'assistant', 'content': '…'},
                                            {'role': 'user', 'content': SWITCH_Q[to]}]), to, 'text'
    yield 'explicit_language', dict(messages=[{'role': 'user', 'content': q[0]}], language='en' if lang != 'en' else 'de'), 'en' if lang != 'en' else 'de', 'text'
    yield 'streaming', dict(messages=[{'role': 'user', 'content': q[0]}], stream=True), lang, 'stream'

def check(kind, text, want):
    if text is None or not text.strip():
        return False, 'empty'
    if kind in ('quiz', 'flashcards'):
        try:
            obj = json.loads(text)
        except Exception:
            return False, 'invalid JSON'
        items = obj.get('questions' if kind == 'quiz' else 'cards')
        if not isinstance(items, list) or not items:
            return False, 'missing items'
        if kind == 'quiz' and not all(isinstance(i.get('options'), list) and 0 <= i.get('answerIndex', -1) < len(i['options']) for i in items):
            return False, 'bad answerIndex'
        got = detect(' '.join(strings_of(obj)))
    else:
        got = detect(text)
    return got == want, f'lang={got}'

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--base', default='https://efai-proxy.vercel.app')
    ap.add_argument('--out', default='docs/ai-tests')
    ap.add_argument('--pause', type=float, default=4.0)
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    c = Client(a.base)
    c.session()
    results = []
    for lang in LANGS:
        for name, kw, want, kind in scenarios(lang):
            text, secs, err, deltas = c.chat(**kw)
            if err in ('UNAUTHORIZED', '401'):
                c.session(); text, secs, err, deltas = c.chat(**kw)
            ok, note = check(kind, text, want) if err is None else (False, f'error={err}')
            if kind == 'stream' and ok and deltas < 2:
                ok, note = False, f'only {deltas} delta'
            results.append({'lang': lang, 'scenario': name, 'expected': want, 'ok': ok, 'note': note,
                            'seconds': secs, 'deltas': deltas, 'answer': text})
            print(f'{lang} {name:20s} {"PASS" if ok else "FAIL"} {note} {secs}s', flush=True)
            time.sleep(a.pause)
    with open(os.path.join(a.out, 'results.json'), 'w', encoding='utf-8') as f:
        json.dump({'base': a.base, 'date': time.strftime('%Y-%m-%d %H:%M'), 'results': results}, f, ensure_ascii=False, indent=1)
    names = [n for n, *_ in scenarios('tr')]
    lines = ['# EfAi multilingual AI check', '', f'Server: `{a.base}` · {time.strftime("%Y-%m-%d %H:%M")} · '
             'script: `scripts/ai_language_check.py`', '',
             '✅ = answered, in the expected language and shape (heuristic check); ❌ = see note. Full answers: `results.json`.', '',
             '| Scenario | ' + ' | '.join(NAMES[l] for l in LANGS) + ' |', '|---|' + '---|' * len(LANGS)]
    for n in names:
        row = []
        for l in LANGS:
            r = next(x for x in results if x['lang'] == l and x['scenario'] == n)
            row.append('✅' if r['ok'] else '❌ ' + r['note'])
        lines.append(f'| {n} | ' + ' | '.join(row) + ' |')
    passed = sum(r['ok'] for r in results)
    lines += ['', f'**{passed}/{len(results)} passed.**']
    with open(os.path.join(a.out, 'REPORT.md'), 'w', encoding='utf-8') as f:
        f.write('\n'.join(lines) + '\n')
    print(f'{passed}/{len(results)} passed')

if __name__ == '__main__':
    sys.exit(main())
